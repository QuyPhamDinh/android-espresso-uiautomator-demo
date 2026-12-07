#!/usr/bin/env python3
"""Convert raw ``adb shell am instrument -r`` output into JUnit XML.

The prebuilt-APK CI path installs the instrumentation APKs directly and runs
``am instrument`` without Gradle.  The rest of the pipeline (step summaries and
the merged report) consumes JUnit XML, so this script reconstructs the same
``<testsuites>/<testsuite>/<testcase>`` shape that AGP writes.

Exit status is 0 when XML was written (even when tests failed) and 1 when the
instrumentation process failed before producing a usable result.
"""

from __future__ import annotations

import argparse
import json
import re
import sys
import time
import xml.etree.ElementTree as ET
from dataclasses import dataclass, field
from pathlib import Path

STATUS_PREFIX = "INSTRUMENTATION_STATUS: "
STATUS_CODE_PREFIX = "INSTRUMENTATION_STATUS_CODE:"
RESULT_PREFIX = "INSTRUMENTATION_RESULT: "
CODE_PREFIX = "INSTRUMENTATION_CODE:"
RETRY_RE = re.compile(r"Retrying\s+(\S+)#(\S+)\s+\((\d+)/(\d+)\)")

CRASH_MARKERS = (
    "INSTRUMENTATION_FAILED:",
    "INSTRUMENTATION_ABORTED:",
    "Process crashed",
    "shortMsg=",
)


@dataclass
class TestCase:
    classname: str
    name: str
    time: float = 0.0
    status: str = "passed"  # passed | failure | error | skipped
    message: str = ""
    detail: str = ""
    retries: int = 0


@dataclass
class ParseState:
    record: dict[str, str] = field(default_factory=dict)
    current_key: str | None = None
    started_at: dict[tuple[str, str], float] = field(default_factory=dict)
    timings: dict[tuple[str, str], float] = field(default_factory=dict)
    retries: dict[tuple[str, str], int] = field(default_factory=dict)
    cases: list[TestCase] = field(default_factory=list)
    result_stream: list[str] = field(default_factory=list)
    in_result_stream: bool = False
    instrumentation_code: str | None = None


def _finish_record(state: ParseState, code: int) -> None:
    record = state.record
    classname = (record.get("class") or record.get("classname") or "").strip()
    name = (record.get("test") or record.get("method") or "").strip()
    state.record = {}
    state.current_key = None

    if not name:
        return
    if not classname:
        classname = "com.wdiodemoapp.tests.Unknown"

    key = (classname, name)
    state.started_at.pop(key, None)
    # Raw ``am instrument`` output carries no per-test duration.  Use the
    # listener's timing when available; otherwise leave 0 so the wall-clock
    # fallback in apply_total_time can fill it.
    elapsed = max(0.0, state.timings[key]) if key in state.timings else 0.0

    stack = record.get("stack", "").strip()
    message = stack.splitlines()[0] if stack else ""

    if code == 0:
        state.cases.append(TestCase(classname, name, elapsed, "passed", retries=state.retries.get(key, 0)))
    elif code == -2:
        state.cases.append(TestCase(classname, name, elapsed, "failure", message, stack, retries=state.retries.get(key, 0)))
    elif code == -1:
        state.cases.append(TestCase(classname, name, elapsed, "error", message, stack, retries=state.retries.get(key, 0)))
    elif code in (-3, -4):
        state.cases.append(TestCase(classname, name, elapsed, "skipped", message, stack, retries=state.retries.get(key, 0)))
    # code 1 (start) is recorded by the caller, not finalized here.


def load_timings(path: Path) -> dict[tuple[str, str], float]:
    """Read the JSON-lines file written by TimingRunListener."""
    timings: dict[tuple[str, str], float] = {}
    try:
        lines = path.read_text(encoding="utf-8", errors="replace").splitlines()
    except OSError:
        return timings

    for line in lines:
        if not line.strip():
            continue
        try:
            record = json.loads(line)
            key = (str(record["classname"]), str(record["name"]))
            # The orchestrator also runs the listener during its test-collection
            # pass, which reports near-zero durations.  Keep the largest value
            # so the real execution wins.
            value = max(0.0, float(record["time"]))
            timings[key] = max(timings.get(key, 0.0), value)
        except (KeyError, TypeError, ValueError, json.JSONDecodeError):
            continue
    return timings


def load_retries(path: Path) -> dict[tuple[str, str], int]:
    """Count retry attempts logged by ``FlakeRule`` for each test."""
    retries: dict[tuple[str, str], int] = {}
    try:
        lines = path.read_text(encoding="utf-8", errors="replace").splitlines()
    except OSError:
        return retries

    for line in lines:
        match = RETRY_RE.search(line)
        if not match:
            continue
        key = (match.group(1), match.group(2))
        # A test logs (1/N), (2/N), ... so the highest attempt is the retry
        # count that matters for the report.
        retries[key] = max(retries.get(key, 0), int(match.group(3)))
    return retries


def apply_total_time(state: ParseState, total_time: float) -> None:
    """Fill missing timings by sharing the measured wall-clock time.

    This is a fallback for runs where the listener was not installed (for
    example a process crash before the listener loaded).  Known per-test
    timings are kept; the remaining wall-clock time is split across the tests
    that have no timing.
    """
    if total_time <= 0 or not state.cases:
        return
    known = sum(case.time for case in state.cases)
    missing = [case for case in state.cases if case.time <= 0]
    if not missing:
        return
    share = max(total_time - known, 0.0) / len(missing)
    if share <= 0:
        share = total_time / len(state.cases)
    for case in missing:
        case.time = share


def parse(
    raw: str,
    timings: dict[tuple[str, str], float] | None = None,
    retries: dict[tuple[str, str], int] | None = None,
) -> ParseState:
    state = ParseState(timings=dict(timings or {}), retries=dict(retries or {}))

    for raw_line in raw.splitlines():
        line = raw_line.rstrip("\r")

        if line.startswith(STATUS_PREFIX):
            state.in_result_stream = False
            payload = line[len(STATUS_PREFIX):]
            key, separator, value = payload.partition("=")
            if not separator:
                continue
            state.record[key] = value
            state.current_key = key
            continue

        if line.startswith(STATUS_CODE_PREFIX):
            state.in_result_stream = False
            value = line[len(STATUS_CODE_PREFIX):].strip()
            try:
                code = int(value)
            except ValueError:
                continue
            if code == 1:
                classname = (state.record.get("class") or "").strip()
                name = (state.record.get("test") or "").strip()
                if classname and name:
                    state.started_at[(classname, name)] = time.monotonic()
                state.current_key = None
            else:
                _finish_record(state, code)
            continue

        if line.startswith(RESULT_PREFIX):
            payload = line[len(RESULT_PREFIX):]
            key, separator, value = payload.partition("=")
            if separator and key == "stream":
                state.result_stream.append(value)
                state.in_result_stream = True
            else:
                state.in_result_stream = False
            state.current_key = None
            continue

        if line.startswith(CODE_PREFIX):
            state.in_result_stream = False
            state.instrumentation_code = line[len(CODE_PREFIX):].strip()
            state.current_key = None
            continue

        if line.startswith(("INSTRUMENTATION_FAILED:", "INSTRUMENTATION_ABORTED:")):
            state.result_stream.append(line)
            state.in_result_stream = False
            state.current_key = None
            continue

        # Continuation line for a multi-line status value (usually a stack) or
        # for the final result stream when the runner puts it on its own line.
        if state.in_result_stream:
            state.result_stream.append(line)
        elif state.current_key is not None:
            state.record[state.current_key] += "\n" + line

    return state


def _failed_to_finish(state: ParseState) -> list[TestCase]:
    """Report tests that started but never received a result (process crash)."""
    cases: list[TestCase] = []
    for (classname, name) in sorted(state.started_at):
        cases.append(
            TestCase(
                classname,
                name,
                status="error",
                message="Instrumentation ended before the test reported a result",
                retries=state.retries.get((classname, name), 0),
            )
        )
    return cases


def build_xml(state: ParseState, device: str = "") -> ET.ElementTree:
    cases = list(state.cases)
    cases.extend(_failed_to_finish(state))

    combined_stream = "\n".join(state.result_stream)
    crashed = any(marker in combined_stream for marker in CRASH_MARKERS)
    if crashed and not any(case.status in ("failure", "error") for case in cases):
        cases.append(
            TestCase(
                "com.wdiodemoapp.instrumentation",
                "instrumentationCrashed",
                status="error",
                message="Instrumentation process failed before reporting a test result",
                detail=combined_stream,
            )
        )

    grouped: dict[str, list[TestCase]] = {}
    for case in cases:
        grouped.setdefault(case.classname, []).append(case)

    root = ET.Element("testsuites")
    for classname in sorted(grouped):
        class_cases = grouped[classname]
        suite = ET.SubElement(
            root,
            "testsuite",
            {
                "name": classname,
                "tests": str(len(class_cases)),
                "failures": str(sum(1 for case in class_cases if case.status == "failure")),
                "errors": str(sum(1 for case in class_cases if case.status == "error")),
                "skipped": str(sum(1 for case in class_cases if case.status == "skipped")),
                "time": f"{sum(case.time for case in class_cases):.3f}",
            },
        )
        if device:
            suite.set("hostname", device)
        for case in class_cases:
            node = ET.SubElement(
                suite,
                "testcase",
                {
                    "classname": case.classname,
                    "name": case.name,
                    "time": f"{case.time:.3f}",
                },
            )
            if case.status in ("failure", "error"):
                detail = ET.SubElement(
                    node,
                    "failure" if case.status == "failure" else "error",
                    {"message": case.message or case.status},
                )
                detail.text = case.detail or case.message
            elif case.status == "skipped":
                ET.SubElement(node, "skipped", {"message": case.message or "skipped"})
            if case.retries > 0:
                ET.SubElement(node, "system-out").text = (
                    f"Retried {case.retries} time(s) before this result"
                )

    total_failures = sum(1 for case in cases if case.status == "failure")
    total_errors = sum(1 for case in cases if case.status == "error")
    total_skipped = sum(1 for case in cases if case.status == "skipped")
    root.set("tests", str(len(cases)))
    root.set("failures", str(total_failures))
    root.set("errors", str(total_errors))
    root.set("skipped", str(total_skipped))
    root.set("time", f"{sum(case.time for case in cases):.3f}")

    tree = ET.ElementTree(root)
    ET.indent(tree, space="  ")
    return tree


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--input", type=Path, help="Raw am instrument output (default: stdin).")
    parser.add_argument("--output", type=Path, required=True, help="JUnit XML output path.")
    parser.add_argument("--device", default="", help="Optional device serial recorded on each suite.")
    parser.add_argument(
        "--timings",
        type=Path,
        help="JSON-lines file written by com.wdiodemoapp.testshared.TimingRunListener.",
    )
    parser.add_argument(
        "--retries",
        type=Path,
        help="Logcat capture of com.wdiodemoapp.testshared.FlakeRule retry lines.",
    )
    parser.add_argument(
        "--total-time",
        type=float,
        default=0.0,
        help="Measured wall-clock seconds for the run, used when per-test timings are missing.",
    )
    args = parser.parse_args()

    if args.input:
        raw = args.input.read_text(encoding="utf-8", errors="replace")
    else:
        raw = sys.stdin.read()

    timings = load_timings(args.timings) if args.timings else {}
    retries = load_retries(args.retries) if args.retries else {}
    state = parse(raw, timings, retries)
    apply_total_time(state, args.total_time)
    tree = build_xml(state, args.device)
    args.output.parent.mkdir(parents=True, exist_ok=True)
    tree.write(args.output, encoding="utf-8", xml_declaration=True)

    has_results = (
        bool(state.cases)
        or bool(state.result_stream)
        # A shard can legitimately select zero tests (for example a filtered
        # count-based shard).  A normal instrumentation completion (-1) still
        # counts as a result, so the caller writes a valid empty JUnit XML
        # instead of failing the shard.
        or state.instrumentation_code == "-1"
    )
    if not has_results:
        print(
            "error: no instrumentation results were found in the am instrument output",
            file=sys.stderr,
        )
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
