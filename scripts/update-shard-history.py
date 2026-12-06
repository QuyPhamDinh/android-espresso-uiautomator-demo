#!/usr/bin/env python3
"""Copy the current run's JUnit XML into the shard-timing history cache.

The ``test-report`` job restores the previous history, merges this run's
artifacts into it, and saves the result.  Keeping only the latest run per
artifact bounds the cache size while preserving API levels that were not part
of the current run.
"""

from __future__ import annotations

import argparse
import shutil
from pathlib import Path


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
    args = parser.parse_args()

    if not args.artifacts.is_dir():
        print(f"warning: artifacts directory not found: {args.artifacts}")
        return 0

    copied = 0
    for artifact in sorted(args.artifacts.glob("android-espresso-results-*")):
        if not artifact.is_dir():
            continue
        xml_files = sorted(artifact.rglob("TEST-*.xml"))
        if not xml_files:
            # Keep the previous history for this shard if the run produced no
            # XML (for example an emulator that failed to boot).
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
