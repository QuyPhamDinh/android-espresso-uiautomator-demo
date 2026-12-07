#!/usr/bin/env python3
"""List runnable JUnit test classes from an instrumentation APK.

The shard planner needs the *current* class list, not just classes that appear
in historical XML; otherwise a newly added test class would never be scheduled.

The APK is scanned directly (no device or Gradle task needed).  The minimal dex
reader below reads class access flags and annotations so the list contains only
concrete classes that JUnit can run: a class is included when it is not
abstract and either it (or a superclass) declares a method annotated
``@org.junit.Test`` or the class (or a superclass) is annotated
``@org.junit.runner.RunWith``.  JUnit3 ``TestCase`` subclasses are included as
well.  The old ``*Test``/``*Tests`` name heuristic is kept as a fallback for
APKs the reader cannot parse.
"""

from __future__ import annotations

import argparse
import re
import sys
import zipfile
from dataclasses import dataclass
from pathlib import Path

DEFAULT_PREFIX = "com.wdiodemoapp.tests."
TEST_CLASS_RE = re.compile(r"Tests?$")

ACC_INTERFACE = 0x0200
ACC_ABSTRACT = 0x0400

TEST_ANNOTATION = "Lorg/junit/Test;"
RUNWITH_ANNOTATION = "Lorg/junit/runner/RunWith;"
JUNIT3_TESTCASE = "Ljunit/framework/TestCase;"


def _descriptor_to_name(descriptor: str | None) -> str | None:
    if not descriptor or not descriptor.startswith("L") or not descriptor.endswith(";"):
        return None
    return descriptor[1:-1].replace("/", ".")


@dataclass(frozen=True)
class ClassInfo:
    descriptor: str
    access: int
    superclass: str | None
    class_annotations: frozenset[str]
    method_annotations: frozenset[str]


class DexFile:
    """Read the class definitions and annotations from one dex file."""

    def __init__(self, data: bytes) -> None:
        if len(data) < 0x70 or data[:4] != b"dex\n":
            raise ValueError("not a dex file")
        self.data = data
        self.string_ids_size = self._u4(0x38)
        self.string_ids_off = self._u4(0x3C)
        self.type_ids_size = self._u4(0x40)
        self.type_ids_off = self._u4(0x44)
        self.class_defs_size = self._u4(0x60)
        self.class_defs_off = self._u4(0x64)

    def _u4(self, offset: int) -> int:
        if offset < 0 or offset + 4 > len(self.data):
            raise ValueError(f"dex offset out of range: {offset:#x}")
        return int.from_bytes(self.data[offset : offset + 4], "little")

    def _uleb128(self, offset: int) -> tuple[int, int]:
        value = 0
        shift = 0
        while True:
            if offset >= len(self.data):
                raise ValueError("truncated uleb128")
            byte = self.data[offset]
            offset += 1
            value |= (byte & 0x7F) << shift
            if byte & 0x80 == 0:
                return value, offset
            shift += 7
            if shift > 35:
                raise ValueError("invalid uleb128")

    def _string(self, index: int) -> str:
        if index >= self.string_ids_size:
            raise ValueError(f"string index out of range: {index}")
        offset = self._u4(self.string_ids_off + index * 4)
        _, offset = self._uleb128(offset)  # utf16 length
        end = self.data.find(b"\x00", offset)
        if end < 0:
            raise ValueError("unterminated dex string")
        return self.data[offset:end].decode("utf-8", "replace")

    def _type(self, index: int) -> str | None:
        if index == 0xFFFFFFFF or index >= self.type_ids_size:
            return None
        return self._string(self._u4(self.type_ids_off + index * 4))

    def _annotation_set_types(self, offset: int) -> set[str]:
        if not offset:
            return set()
        size = self._u4(offset)
        types: set[str] = set()
        for index in range(size):
            item_offset = self._u4(offset + 4 + index * 4)
            type_index, _ = self._uleb128(item_offset + 1)  # skip visibility byte
            name = self._type(type_index)
            if name:
                types.add(name)
        return types

    def _class_annotations(self, annotations_off: int) -> set[str]:
        if not annotations_off:
            return set()
        return self._annotation_set_types(self._u4(annotations_off))

    def _method_annotations(self, annotations_off: int) -> set[str]:
        if not annotations_off:
            return set()
        class_off = self._u4(annotations_off)
        fields_size = self._u4(annotations_off + 4)
        methods_size = self._u4(annotations_off + 8)

        types = self._annotation_set_types(class_off)
        # annotations_directory_item: four u4 header fields (class offset,
        # fields, methods, parameters), then the field annotation entries.
        offset = annotations_off + 16 + fields_size * 8
        for _ in range(methods_size):
            annotations = self._u4(offset + 4)
            types |= self._annotation_set_types(annotations)
            offset += 8
        return types

    def classes(self) -> dict[str, ClassInfo]:
        classes: dict[str, ClassInfo] = {}
        for index in range(self.class_defs_size):
            base = self.class_defs_off + index * 32
            class_index = self._u4(base)
            access = self._u4(base + 4)
            superclass_index = self._u4(base + 8)
            annotations_off = self._u4(base + 20)

            descriptor = self._type(class_index)
            if descriptor is None:
                continue
            classes[descriptor] = ClassInfo(
                descriptor=descriptor,
                access=access,
                superclass=self._type(superclass_index),
                class_annotations=frozenset(self._class_annotations(annotations_off)),
                method_annotations=frozenset(self._method_annotations(annotations_off)),
            )
        return classes


def _is_runnable(info: ClassInfo, classes: dict[str, ClassInfo]) -> bool:
    if info.access & (ACC_ABSTRACT | ACC_INTERFACE):
        return False

    seen: set[str] = set()
    current: ClassInfo | None = info
    while current is not None and current.descriptor not in seen:
        seen.add(current.descriptor)
        if TEST_ANNOTATION in current.method_annotations:
            return True
        if RUNWITH_ANNOTATION in current.class_annotations:
            return True
        if current.superclass == JUNIT3_TESTCASE:
            return True
        current = classes.get(current.superclass) if current.superclass else None
    return False


def _legacy_test_classes(apk: Path, package_prefix: str) -> list[str]:
    descriptor = package_prefix.replace(".", "/")
    pattern = re.compile(rb"L(" + re.escape(descriptor.encode()) + rb"[A-Za-z0-9_$/]+);")
    names: set[str] = set()

    with zipfile.ZipFile(apk) as archive:
        for entry in archive.namelist():
            if not entry.endswith(".dex"):
                continue
            data = archive.read(entry)
            for match in pattern.finditer(data):
                classname = match.group(1).decode("ascii").replace("/", ".")
                if "$" in classname:
                    continue
                if not TEST_CLASS_RE.search(classname):
                    continue
                names.add(classname)

    return sorted(names)


def test_classes(apk: Path, package_prefix: str) -> list[str]:
    prefix_descriptor = "L" + package_prefix.replace(".", "/")
    try:
        classes: dict[str, ClassInfo] = {}
        with zipfile.ZipFile(apk) as archive:
            for entry in archive.namelist():
                if entry.endswith(".dex"):
                    classes.update(DexFile(archive.read(entry)).classes())

        selected = sorted(
            name
            for descriptor, info in classes.items()
            if descriptor.startswith(prefix_descriptor)
            and (name := _descriptor_to_name(descriptor)) is not None
            and _is_runnable(info, classes)
        )
        if selected:
            return selected
    except (OSError, ValueError, IndexError, KeyError, zipfile.BadZipFile) as error:
        print(
            f"warning: dex annotation scan failed ({error}); "
            "falling back to class-name matching",
            file=sys.stderr,
        )

    return _legacy_test_classes(apk, package_prefix)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path, help="Instrumentation test APK.")
    parser.add_argument(
        "--package-prefix",
        default=DEFAULT_PREFIX,
        help=f"Only list classes under this package (default: {DEFAULT_PREFIX}).",
    )
    parser.add_argument("--output", type=Path, help="Write the class list here (default: stdout).")
    args = parser.parse_args()

    if not args.apk.is_file():
        print(f"error: APK not found: {args.apk}", file=sys.stderr)
        return 1

    classes = test_classes(args.apk, args.package_prefix)
    if not classes:
        print(f"error: no test classes found in {args.apk}", file=sys.stderr)
        return 1

    text = "\n".join(classes) + "\n"
    if args.output:
        args.output.parent.mkdir(parents=True, exist_ok=True)
        args.output.write_text(text, encoding="utf-8")
    else:
        sys.stdout.write(text)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
