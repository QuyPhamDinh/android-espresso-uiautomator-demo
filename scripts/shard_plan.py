#!/usr/bin/env python3
"""Build a duration-balanced instrumentation shard plan from JUnit XML history.

``AndroidJUnitRunner``'s ``numShards``/``shardIndex`` arguments split tests by
*count*, so slow classes (for example DragAndDropTests, WebViewTests, and
FormsFontScaleTests) can all land on one shard.  This script reads historical
JUnit XML reports, estimates a duration per test class, and greedily packs the
classes into shards (longest-processing-time first).

Two modes are supported:

* ``--history DIR --num-shards N --output build/shard-plan.json`` writes a plan
  containing every shard.
* ``--plan build/shard-plan.json --shard-index I`` prints the comma-separated
  class list for one shard, which is what the Makefile passes to Gradle.

Exit codes: 0 success, 2 no timing history was found, 3 the requested shard has
no classes (the caller should fall back to count-based sharding).
"""

from __future__ import annotations

import argparse
import json
import re
import statistics
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

PLAN_VERSION = 1


def _matches(path: Path, module: str | None, api_level: str | None) -> bool:
    parts = path.parts
    if module and module not in parts:
        return False
    if api_level:
        marker = f"api-{api_level}-"
        if not any(marker in part for part in parts):
            return False
    return True


API_TAG_RE = re.compile(r"api-\d+-")


def _has_api_tag(path: Path) -> bool:
    """True when the path is tagged with a CI artifact API level."""
    return any(API_TAG_RE.search(part) for part in path.parts)


def _iter_xml(history: Path, module: str | None, api_level: str | None):
    if not history.is_dir():
        return
    for path in sorted(history.rglob("TEST-*.xml")):
        if _matches(path, module, api_level):
            yield path


def _class_totals(path: Path) -> dict[str, float]:
    """Return ``{classname: total seconds}`` for one JUnit XML file."""
    root = ET.parse(path).getroot()
    suites = [root] if root.tag == "testsuite" else root.findall(".//testsuite")
    totals: dict[str, float] = {}

    for suite in suites:
        suite_name = suite.attrib.get("name", "")
        for case in suite.findall("testcase"):
            classname = case.attrib.get("classname") or suite_name
            if not classname:
                continue
            # Some runners put ``Class#method`` in classname.
            classname = classname.split("#", 1)[0]
            try:
                duration = float(case.attrib.get("time", "0") or 0)
            except ValueError:
                duration = 0.0
            totals[classname] = totals.get(classname, 0.0) + max(duration, 0.0)

    return totals


def collect_durations(history: Path, module: str | None, api_level: str | None) -> dict[str, float]:
    """Estimate each class duration using the slowest observed run.

    Using the maximum (instead of the mean) is deliberately conservative: a
    class that occasionally takes much longer still receives enough shard time.
    """
    durations: dict[str, float] = {}
    files = list(_iter_xml(history, module, api_level))
    if not files and api_level:
        # Local ``build/device-test-results`` runs have no ``api-<level>-``
        # segment.  Fall back to untagged results so SHARD_API_LEVEL=36 also
        # works against a local history directory.
        files = [path for path in _iter_xml(history, module, None) if not _has_api_tag(path)]
        if files:
            print(
                f"warning: no api-{api_level} history found; using untagged local results",
                file=sys.stderr,
            )
    for path in files:
        try:
            totals = _class_totals(path)
        except (ET.ParseError, OSError) as error:
            print(f"warning: skipping {path}: {error}", file=sys.stderr)
            continue
        for classname, seconds in totals.items():
            durations[classname] = max(durations.get(classname, 0.0), seconds)

    if not files:
        print(f"warning: no JUnit XML history found under {history}", file=sys.stderr)
    return durations


def build_plan(durations: dict[str, float], num_shards: int) -> dict:
    if num_shards < 1:
        raise ValueError("num_shards must be >= 1")

    # Longest-processing-time first, assigned to the least-loaded shard.
    shard_loads = [0.0] * num_shards
    shard_classes: list[list[str]] = [[] for _ in range(num_shards)]
    for classname, seconds in sorted(durations.items(), key=lambda item: (-item[1], item[0])):
        index = min(range(num_shards), key=lambda candidate: (shard_loads[candidate], candidate))
        shard_classes[index].append(classname)
        shard_loads[index] += seconds

    return {
        "version": PLAN_VERSION,
        "strategy": "duration-balanced",
        "num_shards": num_shards,
        "shards": [
            {
                "index": index,
                "classes": sorted(shard_classes[index]),
                "estimated_seconds": round(shard_loads[index], 3),
            }
            for index in range(num_shards)
        ],
    }


def read_class_list(path: Path) -> list[str]:
    return sorted(
        line.strip()
        for line in path.read_text(encoding="utf-8").splitlines()
        if line.strip()
    )


def apply_class_list(
    durations: dict[str, float],
    classes: list[str],
    default_duration: float,
) -> dict[str, float]:
    """Keep only current classes and give new classes a conservative estimate."""
    known = [seconds for classname, seconds in durations.items() if classname in classes and seconds > 0]
    fallback = statistics.median(known) if known else default_duration
    return {classname: durations.get(classname) or fallback for classname in classes}


def load_plan(path: Path) -> dict:
    with path.open(encoding="utf-8") as handle:
        plan = json.load(handle)
    if plan.get("version") != PLAN_VERSION:
        raise ValueError(f"unsupported shard plan version: {plan.get('version')!r}")
    return plan


def shard_classes(plan: dict, shard_index: int) -> list[str]:
    shards = plan.get("shards") or []
    if shard_index < 0 or shard_index >= len(shards):
        raise IndexError(f"shard index {shard_index} is outside plan with {len(shards)} shard(s)")
    return list(shards[shard_index].get("classes") or [])


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--history", type=Path, help="Directory containing historical JUnit XML reports.")
    parser.add_argument("--module", help="Only use XML under this Gradle module path segment (for example app).")
    parser.add_argument("--api-level", help="Only use XML from artifacts tagged api-<level>.")
    parser.add_argument(
        "--classes-file",
        type=Path,
        help="Current test-class list from scripts/list-test-classes.py; new classes get a default duration.",
    )
    parser.add_argument(
        "--default-duration",
        type=float,
        default=5.0,
        help="Duration in seconds for classes with no history (default: 5).",
    )
    parser.add_argument("--num-shards", type=int, help="Number of shards to create.")
    parser.add_argument("--output", type=Path, help="Write the complete plan JSON to this path.")
    parser.add_argument("--plan", type=Path, help="Read an existing plan and print one shard's class list.")
    parser.add_argument("--shard-index", type=int, help="Shard index to print when --plan is used.")
    parser.add_argument("--summary", action="store_true", help="Print a human-readable plan summary to stderr.")
    args = parser.parse_args()

    if args.plan is not None:
        if args.shard_index is None:
            parser.error("--shard-index is required with --plan")
        try:
            plan = load_plan(args.plan)
        except (OSError, ValueError) as error:
            print(f"error: {error}", file=sys.stderr)
            return 3
        if args.num_shards is not None and plan.get("num_shards") != args.num_shards:
            print(
                f"error: plan was built for {plan.get('num_shards')} shard(s), "
                f"not {args.num_shards}",
                file=sys.stderr,
            )
            return 3
        try:
            classes = shard_classes(plan, args.shard_index)
        except (ValueError, IndexError, KeyError) as error:
            print(f"error: {error}", file=sys.stderr)
            return 3
        if not classes:
            return 3
        print(",".join(classes))
        return 0

    if args.history is None or args.num_shards is None:
        parser.error("--history and --num-shards are required unless --plan is used")
    if args.num_shards < 1:
        parser.error("--num-shards must be >= 1")

    durations = collect_durations(args.history, args.module, args.api_level)
    if not durations:
        print(
            "error: no historical test durations found; falling back to count-based sharding",
            file=sys.stderr,
        )
        return 2
    if args.classes_file:
        try:
            current_classes = read_class_list(args.classes_file)
        except OSError as error:
            print(f"error: cannot read class list: {error}", file=sys.stderr)
            return 2
        if not current_classes:
            print(f"error: class list is empty: {args.classes_file}", file=sys.stderr)
            return 2
        durations = apply_class_list(durations, current_classes, args.default_duration)

    plan = build_plan(durations, args.num_shards)
    if args.output:
        args.output.parent.mkdir(parents=True, exist_ok=True)
        with args.output.open("w", encoding="utf-8") as handle:
            json.dump(plan, handle, indent=2, sort_keys=True)
            handle.write("\n")
    else:
        json.dump(plan, sys.stdout, indent=2, sort_keys=True)
        sys.stdout.write("\n")

    if args.summary:
        for shard in plan["shards"]:
            classes = ", ".join(shard["classes"]) or "<empty>"
            print(
                f"shard {shard['index']}: {shard['estimated_seconds']:.1f}s — {classes}",
                file=sys.stderr,
            )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
