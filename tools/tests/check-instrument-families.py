#!/usr/bin/env python3
"""Both web pickers group the merged catalog by family, on the real page.

`check-tracked-catalog-parity.py` pins the two Kotlin lists to each other; this
guard boots the actual view in jsdom and proves the browser half: the classic
`<select>` renders one `<optgroup>` per family in the watchlist order, the Bento
sheet renders one labelled section per family, and no market is dropped by the
grouping — which is what keeps ~100 instruments navigable.

Usage: python3 tools/tests/check-instrument-families.py
"""
from __future__ import annotations

import shutil
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]

node = shutil.which("node")
if not node:
    print("SKIP — node is not installed; the jsdom half cannot run")
    sys.exit(0)

done = subprocess.run(
    [node, "--experimental-default-type=module", "tools/tests/instrument-families.mjs"],
    cwd=ROOT, capture_output=True, text=True,
)
if done.returncode != 0:
    if "Cannot find package 'jsdom'" in (done.stderr or ""):
        print("SKIP — jsdom is not installed (npm install --no-save --package-lock=false jsdom)")
        sys.exit(0)
    print(done.stdout)
    print(done.stderr)
    sys.exit(1)
print(done.stdout.strip())
