#!/usr/bin/env python3
"""Merge per-shard JUnit XML artifacts into one GitHub Actions summary.

The workflow downloads every ``android-espresso-results-*`` artifact without
merging, so the tree is::

    artifacts/android-espresso-results-api-36-shard-0/<run_id>/app/xml/.../TEST-*.xml

Rows are grouped by (artifact, module, test class), which collapses multiple
XML files for the same class and keeps each shard's numbers visible.
"""

from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path

from junit_results import parse_xml_file

ARTIFACT_RE = re.compile(r"api-(?P<api>\d+)-shard-(?P<shard>\d+)$")


def artifact_label(name: str) -> str:
    """Return ``API 36 · Shard 0`` for a shard artifact directory name."""
    match = ARTIFACT_RE.search(name)
    if not match:
        return name
    return f"API {match.group('api')} · Shard {match.group('shard')}"


def artifact_order(name: str) -> tuple[int, int, str]:
    match = ARTIFACT_RE.search(name)
    if not match:
        return (sys.maxsize, sys.maxsize, name)
    return (int(match.group("api")), int(match.group("shard")), name)


def module_for(path: Path, artifact_dir: Path) -> str:
    """Derive the Gradle module from ``<module>/xml/...`` in the artifact."""
    try:
        parts = path.relative_to(artifact_dir).parts
    except ValueError:
        return "unknown"
    if "xml" in parts:
        index = parts.index("xml")
        if index > 0:
            return parts[index - 1]
    return "unknown"


def collect_rows(artifacts_root: Path) -> tuple[list[dict], int]:
    """Parse every artifact and aggregate rows by (artifact, module, class)."""
    rows: dict[tuple[str, str, str], dict] = {}
    artifact_count = 0

    for artifact_dir in sorted(
        (path for path in artifacts_root.iterdir() if path.is_dir()),
        key=lambda path: artifact_order(path.name),
    ):
        xml_files = sorted(artifact_dir.glob("**/xml/**/TEST-*.xml"))
        if not xml_files:
            print(f"warning: no JUnit XML in {artifact_dir}", file=sys.stderr)
            continue
        artifact_count += 1
        label = artifact_label(artifact_dir.name)

        for xml_path in xml_files:
            module = module_for(xml_path, artifact_dir)
            for suite in parse_xml_file(xml_path, module):
                key = (artifact_dir.name, module, suite["suite"])
                row = rows.get(key)
                if row is None:
                    row = rows[key] = {
                        "artifact": label,
                        "artifact_name": artifact_dir.name,
                        "module": module,
                        "suite": suite["suite"],
                        "passed": 0,
                        "failed": 0,
                        "skipped": 0,
                        "retried": 0,
                        "time": 0.0,
                        "failures": [],
                        "skipped_cases": [],
                    }
                row["passed"] += suite["passed"]
                row["failed"] += suite["failed"]
                row["skipped"] += suite["skipped"]
                row["retried"] += suite.get("retried", 0)
                row["time"] += suite["time"]
                row["failures"].extend(suite["failures"])
                row["skipped_cases"].extend(suite["skipped_cases"])

    ordered = sorted(
        rows.values(),
        key=lambda row: (
            artifact_order(row["artifact_name"]),
            row["module"],
            row["suite"],
        ),
    )
    return ordered, artifact_count


def render_markdown(rows: list[dict], artifact_count: int) -> str:
    total_passed = sum(row["passed"] for row in rows)
    total_failed = sum(row["failed"] for row in rows)
    total_skipped = sum(row["skipped"] for row in rows)
    total_retried = sum(row["retried"] for row in rows)
    total_tests = total_passed + total_failed + total_skipped
    total_time = sum(row["time"] for row in rows)
    status = "PASS" if total_failed == 0 else "FAIL"

    lines = [
        "### Instrumentation Test Results (all shards)",
        "",
        f"**Status:** {status} | **Total:** {total_tests} | "
        f"**Passed:** {total_passed} | **Failed:** {total_failed} | "
        f"**Skipped:** {total_skipped} | **Retried:** {total_retried} | "
        f"**Test time:** {total_time:.1f}s | "
        f"**Shards:** {artifact_count}",
        "",
    ]

    if not rows:
        lines.append("No JUnit XML test reports were generated for this run.")
        lines.append("")
        return "\n".join(lines)

    lines.append("| API / Shard | Module | Test Class | Passed | Failed | Skipped | Retried | Time |")
    lines.append("| :--- | :--- | :--- | ---: | ---: | ---: | ---: | ---: |")
    for row in rows:
        lines.append(
            f"| {row['artifact']} | `{row['module']}` | `{row['suite']}` | "
            f"{row['passed']} | {row['failed']} | {row['skipped']} | "
            f"{row['retried']} | {row['time']:.1f}s |"
        )
    lines.append("")

    failures = [
        (row, failure)
        for row in rows
        for failure in row["failures"]
    ]
    if failures:
        lines.append("#### Failed Tests")
        for row, failure in failures:
            message = failure["summary"].replace("`", "'")
            lines.append(
                f"- `[{row['artifact']}] {row['module']} › {failure['test']}` — `{message}`"
            )
        lines.append("")

    skipped = [
        (row, case)
        for row in rows
        for case in row["skipped_cases"]
    ]
    if skipped:
        lines.append("#### Skipped Tests")
        for row, case in skipped:
            lines.append(f"- `[{row['artifact']}] {row['module']} › {case}`")
        lines.append("")

    return "\n".join(lines)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "artifacts",
        type=Path,
        help="Directory containing the downloaded per-shard artifacts.",
    )
    parser.add_argument(
        "--summary",
        type=Path,
        help="Append the markdown to this file (for example $GITHUB_STEP_SUMMARY).",
    )
    args = parser.parse_args()

    if not args.artifacts.is_dir():
        print(f"error: artifacts directory not found: {args.artifacts}", file=sys.stderr)
        return 1

    rows, artifact_count = collect_rows(args.artifacts)
    markdown = render_markdown(rows, artifact_count)
    print(markdown)

    if args.summary:
        with args.summary.open("a", encoding="utf-8") as summary:
            summary.write(markdown + "\n")

    total_failed = sum(row["failed"] for row in rows)
    if not rows:
        print("error: no test results to merge", file=sys.stderr)
        return 1
    if total_failed:
        print(f"error: {total_failed} test(s) failed", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
