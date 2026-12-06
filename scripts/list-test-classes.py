#!/usr/bin/env python3
"""List JUnit test classes from an instrumentation APK's dex files.

The shard planner needs the *current* class list, not just classes that appear
in historical XML; otherwise a newly added test class would never be scheduled.
Dex type descriptors are plain strings, so a small regex over ``classes*.dex``
is enough for this repository's test package.
"""

from __future__ import annotations

import argparse
import re
import sys
import zipfile
from pathlib import Path

DEFAULT_PREFIX = "com.wdiodemoapp.tests."
TEST_CLASS_RE = re.compile(r"Tests?$")


def test_classes(apk: Path, package_prefix: str) -> list[str]:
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
