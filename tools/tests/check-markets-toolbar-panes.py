#!/usr/bin/env python3
"""The live markets view boots its chart-body rail and split panes in jsdom.

`check-split-pane-parity.py` pins the source wiring; this guard boots the actual
view against a stubbed phone API and verifies the rendered behavior: the drawing
rail occupies the chart body's left column, each split pane's canvas paints a
bare instrument code even when its provider-qualified feed symbol is different,
and the pane's own indicators button opens a dialog scoped to that pane.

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
