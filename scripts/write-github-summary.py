#!/usr/bin/env python3
"""Render JUnit XML instrumentation results into a GitHub Actions step summary."""

from __future__ import annotations

import glob
import os
import sys
from pathlib import Path

from junit_results import parse_xml_file


def parse_xml_reports(results_root: Path) -> list[dict]:
    """Parse all JUnit TEST-*.xml files grouped by module and suite."""
    pattern = str(results_root / "**" / "xml" / "**" / "TEST-*.xml")
    xml_files = sorted(glob.glob(pattern, recursive=True))
    suites: list[dict] = []

    for xml_path in xml_files:
        path = Path(xml_path)
        # Path shape: build/device-test-results/<run_id>/<module>/xml/.../TEST-*.xml
        rel_parts = path.relative_to(results_root).parts
        module = rel_parts[1] if len(rel_parts) > 1 else "unknown"
        suites.extend(parse_xml_file(path, module))

    return suites


def render_markdown(suites: list[dict], api_level: str, shard_index: str = "", num_shards: str = "") -> str:
    """Format parsed test suites into a Markdown report for $GITHUB_STEP_SUMMARY."""
    details: list[str] = []
    if api_level:
        details.append(f"API {api_level}")
    if num_shards.isdigit() and int(num_shards) > 1 and shard_index:
        details.append(f"Shard {shard_index} of {num_shards}")
    heading = f"### Instrumentation Test Results ({', '.join(details)})" if details else "### Instrumentation Test Results"
    lines = [heading, ""]

    if not suites:
        lines.append("No JUnit XML test reports were generated for this run.")
        lines.append("")
        return "\n".join(lines)

    total_passed = sum(s["passed"] for s in suites)
    total_failed = sum(s["failed"] for s in suites)
    total_skipped = sum(s["skipped"] for s in suites)
    total_retried = sum(s.get("retried", 0) for s in suites)
    total_tests = total_passed + total_failed + total_skipped
    total_time = sum(s["time"] for s in suites)
    status_badge = "PASS" if total_failed == 0 else "FAIL"

    lines.append(
        f"**Status:** {status_badge} | **Total:** {total_tests} | "
        f"**Passed:** {total_passed} | **Failed:** {total_failed} | "
        f"**Skipped:** {total_skipped} | **Retried:** {total_retried} | "
        f"**Duration:** {total_time:.1f}s"
    )
    lines.append("")
    lines.append("| Module | Test Class | Passed | Failed | Skipped | Retried | Time |")
    lines.append("| :--- | :--- | ---: | ---: | ---: | ---: | ---: |")
    for s in suites:
        lines.append(
            f"| `{s['module']}` | `{s['suite']}` | {s['passed']} | {s['failed']} | "
            f"{s['skipped']} | {s.get('retried', 0)} | {s['time']:.1f}s |"
        )
    lines.append("")

    all_failures = [f for s in suites for f in s["failures"]]
    if all_failures:
        lines.append("#### Failed Tests")
        for failure in all_failures:
            msg = failure["summary"].replace("`", "'")
            lines.append(f"- `{failure['test']}` — `{msg}`")
        lines.append("")

    all_skipped = [c for s in suites for c in s["skipped_cases"]]
    if all_skipped:
        lines.append("#### Skipped Tests")
        for skipped_case in all_skipped:
            lines.append(f"- `{skipped_case}`")
        lines.append("")

    return "\n".join(lines)


def main() -> int:
    results_dir = Path(sys.argv[1] if len(sys.argv) > 1 else "build/device-test-results")
    api_level = os.environ.get("API_LEVEL", "")
    shard_index = os.environ.get("SHARD_INDEX", "")
    num_shards = os.environ.get("NUM_SHARDS", "")
    suites = parse_xml_reports(results_dir) if results_dir.exists() else []
    markdown = render_markdown(suites, api_level, shard_index, num_shards)

    summary_path = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary_path:
        with open(summary_path, "a", encoding="utf-8") as fh:
            fh.write(markdown)
    else:
        print(markdown)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
