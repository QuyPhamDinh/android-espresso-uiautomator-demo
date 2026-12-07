#!/usr/bin/env python3
"""Parse AndroidJUnitRunner JUnit XML into the rows used by CI reports."""

from __future__ import annotations

import re
import xml.etree.ElementTree as ET
from pathlib import Path

RETRY_RE = re.compile(r"Retried\s+(\d+)\s+time")


def failure_summary(detail: ET.Element | None) -> str:
    """Return the first line of a failure/error message, capped for a table cell."""
    if detail is None:
        return "Test failed"
    message = detail.attrib.get("message") or ""
    text = (detail.text or "").strip()
    raw = message or (text.splitlines()[0] if text else "")
    return (raw or "Test failed").splitlines()[0][:200]


def parse_xml_file(path: Path, module: str) -> list[dict]:
    """Parse one JUnit XML file into one row per testsuite.

    AGP writes a ``<testsuites>`` root with one ``<testsuite>`` per test class.
    When a suite has no ``testcase`` nodes (for example a crashed run), fall
    back to the suite attributes so the counts still add up.
    """
    root = ET.parse(path).getroot()
    suite_nodes = [root] if root.tag == "testsuite" else root.findall(".//testsuite")

    rows: list[dict] = []
    for suite_node in suite_nodes:
        suite_name = suite_node.attrib.get("name", path.stem)
        short_name = suite_name.rsplit(".", 1)[-1]
        duration = float(suite_node.attrib.get("time", "0") or 0)

        passed = 0
        failed = 0
        skipped = 0
        retried = 0
        failures: list[dict] = []
        skipped_cases: list[str] = []

        testcases = suite_node.findall("testcase")
        if testcases:
            for case in testcases:
                case_name = case.attrib.get("name", "unknown")
                failure_node = case.find("failure")
                error_node = case.find("error")
                skipped_node = case.find("skipped")
                output_node = case.find("system-out")
                if output_node is not None and output_node.text:
                    match = RETRY_RE.search(output_node.text)
                    if match:
                        retried += int(match.group(1))

                if failure_node is not None or error_node is not None:
                    failed += 1
                    detail = failure_node if failure_node is not None else error_node
                    failures.append(
                        {
                            "test": f"{short_name}#{case_name}",
                            "summary": failure_summary(detail),
                        }
                    )
                elif skipped_node is not None:
                    skipped += 1
                    skipped_cases.append(f"{short_name}#{case_name}")
                else:
                    passed += 1
        else:
            total = int(suite_node.attrib.get("tests", "0") or 0)
            failed = int(suite_node.attrib.get("failures", "0") or 0) + int(
                suite_node.attrib.get("errors", "0") or 0
            )
            skipped = int(suite_node.attrib.get("skipped", "0") or 0)
            passed = max(0, total - failed - skipped)
            if failed:
                failures.append(
                    {
                        "test": short_name,
                        "summary": f"suite reported {failed} failure(s) without testcase details",
                    }
                )

        rows.append(
            {
                "module": module,
                "suite": short_name,
                "passed": passed,
                "failed": failed,
                "skipped": skipped,
                "retried": retried,
                "time": duration,
                "failures": failures,
                "skipped_cases": skipped_cases,
            }
        )

    return rows
