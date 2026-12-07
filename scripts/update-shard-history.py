#!/usr/bin/env python3
"""Copy the current run's JUnit XML into the shard-timing history cache.

The ``test-report`` job restores the previous history, merges this run's
artifacts into it, and saves the result.  Keeping only the latest run per
artifact bounds the cache size while preserving API levels that were not part
of the current run.

The workflow only calls this for full-suite runs.  Filtered ``workflow_dispatch``
runs (``suite=smoke`` and friends) must not replace the full-run history with
their subset.  When the shard count changes, shard directories that no longer
exist are pruned for the API levels present in this run; a run with a missing
shard artifact is treated as partial and leaves that API level untouched.
"""

from __future__ import annotations

import argparse
import re
import shutil
import xml.etree.ElementTree as ET
from pathlib import Path

ARTIFACT_RE = re.compile(r"android-espresso-results-api-(?P<api>\d+)-shard-(?P<shard>\d+)$")


def _shards_by_api(present: set[str]) -> dict[str, set[int]]:
    shards_by_api: dict[str, set[int]] = {}
    for name in present:
        match = ARTIFACT_RE.fullmatch(name)
        if match:
            shards_by_api.setdefault(match.group("api"), set()).add(int(match.group("shard")))
    return shards_by_api


def _incomplete_apis(present: set[str], num_shards: int | None) -> set[str]:
    """API levels whose shard artifacts do not cover the whole run."""
    if num_shards is None:
        return set()
    expected = set(range(num_shards))
    return {
        api
        for api, shards in _shards_by_api(present).items()
        if not expected.issubset(shards)
    }


def prune_stale_shards(history: Path, present: set[str], num_shards: int | None) -> int:
    """Remove history directories for shards this run no longer produces."""
    if num_shards is None:
        # Without the expected shard count we cannot distinguish a deleted
        # shard from a shard whose upload failed; keep everything.
        return 0

    incomplete = _incomplete_apis(present, num_shards)
    run_apis = set(_shards_by_api(present))
    removed = 0
    # Materialise the listing: removing entries while iterating a directory can
    # skip siblings on some filesystems.
    for child in list(history.iterdir()):
        if not child.is_dir():
            continue
        match = ARTIFACT_RE.fullmatch(child.name)
        if not match:
            continue
        api = match.group("api")
        if api not in run_apis or api in incomplete:
            # API levels outside this run keep their history; a missing shard
            # artifact (for example the job failed) makes the run partial, so
            # leave that API level's history untouched.
            continue
        if child.name not in present:
            shutil.rmtree(child)
            removed += 1
    return removed


def _has_tests(xml_files: list[Path]) -> bool:
    """True when the artifact contains at least one reported test."""
    for xml in xml_files:
        try:
            root = ET.parse(xml).getroot()
        except (ET.ParseError, OSError):
            # A malformed report is not evidence of a good run; keep the old
            # history and let the failed test job surface the problem.
            return False
        suites = [root] if root.tag == "testsuite" else root.findall(".//testsuite")
        for suite in suites:
            testcases = suite.findall("testcase")
            if testcases:
                return True
            try:
                if int(suite.attrib.get("tests", "0") or 0) > 0:
                    return True
            except ValueError:
                continue
    return False


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "artifacts",
        type=Path,
        nargs="?",
        default=Path("artifacts"),
        help="Directory containing downloaded android-espresso-results-* artifacts.",
    )
    parser.add_argument(
        "history",
        type=Path,
        nargs="?",
        default=Path("build/shard-history"),
        help="Destination timing-history directory.",
    )
    parser.add_argument(
        "--num-shards",
        type=int,
        help="Shard count for this run; enables pruning of stale shard directories.",
    )
    args = parser.parse_args()

    if not args.artifacts.is_dir():
        print(f"warning: artifacts directory not found: {args.artifacts}")
        return 0

    artifacts = [
        artifact
        for artifact in sorted(args.artifacts.glob("android-espresso-results-*"))
        if artifact.is_dir()
    ]
    present = {artifact.name for artifact in artifacts}

    args.history.mkdir(parents=True, exist_ok=True)
    removed = prune_stale_shards(args.history, present, args.num_shards)
    if removed:
        print(f"pruned {removed} stale shard director(ies)")

    incomplete = _incomplete_apis(present, args.num_shards)
    copied = 0
    for artifact in artifacts:
        match = ARTIFACT_RE.fullmatch(artifact.name)
        if match and match.group("api") in incomplete:
            # Never replace good history with a partial run's subset.
            continue

        xml_files = sorted(artifact.rglob("TEST-*.xml"))
        if not xml_files:
            # Keep the previous history for this shard if the run produced no
            # XML (for example an emulator that failed to boot).
            continue
        if not _has_tests(xml_files):
            # A zero-test shard (filter/plan mismatch or a crashed run) must
            # not erase the durations collected by a good run.
            continue

        destination = args.history / artifact.name
        if destination.exists():
            shutil.rmtree(destination)
        destination.mkdir(parents=True, exist_ok=True)

        for xml in xml_files:
            relative = xml.relative_to(artifact)
            target = destination / relative
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(xml, target)
            copied += 1

    print(f"updated shard timing history with {copied} JUnit XML file(s)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
