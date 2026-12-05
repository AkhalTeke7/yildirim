#!/usr/bin/env python3
"""The Classic analysis hero wears the shared equity nodes, on the real page.

Round five put one node per trade on the phone's Classic hero and round eight
on the Classic web page; the source needles in `check-analysis.py` pin the
shape, and this guard boots the actual view in jsdom against a stubbed
`/api/journal/*` and proves the behaviour: seven trades paint seven nodes
(squares for losses, circles for wins and undecided records), and tapping one
opens that day's dossier cards — the same sheet the calendar cut opens.

Usage: python3 tools/tests/check-classic-equity-nodes.py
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
    [node, "--experimental-default-type=module", "tools/tests/classic-equity-nodes.mjs"],
    cwd=ROOT, capture_output=True, text=True,
)
output = (done.stdout + done.stderr).strip()
if done.returncode != 0:
    print("1 problem(s):")
    print(f"  classic-equity-nodes.mjs failed:\n{output[-1500:]}")
    sys.exit(1)

print(output.splitlines()[-1] if output else "OK — classic equity nodes")
