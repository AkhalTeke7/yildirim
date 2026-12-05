#!/usr/bin/env python3
"""The live markets view boots with round eight's layout, on the real page.

`check-split-pane-parity.py` pins the source needles; this guard boots the
actual view in jsdom against a stubbed phone API and proves the behaviour the
user asked for: the drawing toolbar sits in the top command row between the
bars-count select and the chart-settings group (both web skins share this view),
the body keeps no rail column, a split pane labels itself with the bare
instrument even when its feed answers under another broker's prefix, and the
pane's own indicators button opens a dialog scoped to that pane.

Usage: python3 tools/tests/check-markets-toolbar-panes.py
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
    [node, "--experimental-default-type=module", "tools/tests/markets-toolbar-panes.mjs"],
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
