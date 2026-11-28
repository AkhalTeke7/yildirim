#!/usr/bin/env python3
"""The news calendar draws every design Bento has, each in its own place.

Two regressions are easy to reintroduce and invisible in a screenshot of one card:

  * the calendar was dealt from a reduced pool — the classic circle/flower/cloud
    marks plus the Orkhon line art, "never the Journal/Dossier motifs" — so the
    24 botanical leaf marks (the plants) and the ten geometric marks every other
    tile draws never appeared in it;
  * the Orkhon ornaments were pinned to one fixed bottom-right box (84% × 90%,
    `right: -10%; bottom: -13%`) with a fixed −6° tilt, so on a column of
    equal-height news rows every mark landed on the same invisible line.

`tools/tests/bento-news-art.mjs` executes the pool and the placement; this file
pins the source and runs it.

Run: python3 tools/tests/check-bento-news-art.py
"""
from __future__ import annotations

import shutil
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
KIT = ROOT / "app/src/main/assets/remote/js/bento/kit.js"
FAILS: list[str] = []


def check(condition: bool, message: str) -> None:
    if not condition:
        FAILS.append(message)


source = KIT.read_text(encoding="utf-8")

# One pool, and it is the full one.
check("const MOTIF_POOL = [...EXTENDED_CARD_MOTIFS, ...ORKHON_MOTIF_NAMES];" in source,
      "the motif pool must join the geometric/leaf marks with the Orkhon ornaments")
check("const CARD_ART_POOL = [...CARD_PATTERNS, ...MOTIF_POOL];" in source,
      "every card must deal from the same full pool")
check("NEWS_CARD_ART" not in source,
      "the calendar must not keep a reduced art pool of its own")
check("CARD_ART_POOL[(ART_SEED + seat) % CARD_ART_POOL.length]" in source,
      "art() must deal from the shared pool")
check("LEAF_MOTIF_MARKUP.map((_, index) => `leaf-${String(index + 1).padStart(2, '0')}`)" in source,
      "the 24 leaf marks must stay in the pool")

# No ornament may be pinned: the Orkhon branch used to hard-code its box and tilt.
check("right: '-10%', bottom: '-13%'" not in source,
      "Orkhon must not be pinned to one bottom-right box")
check("rotate(-6deg)" not in source, "Orkhon must not keep one fixed tilt")
check("isOrkhon\n    ? { ...anchors[corner]" in source,
      "Orkhon must take its corner from the same seeded draw as every other motif")

node = shutil.which("node")
if node:
    done = subprocess.run([node, "--experimental-default-type=module", "tools/tests/bento-news-art.mjs"],
                          capture_output=True, text=True, timeout=180, cwd=ROOT)
    check(done.returncode == 0 and "news art draws the whole pool" in done.stdout,
          "bento-news-art.mjs failed:\n" + (done.stdout + done.stderr).strip())
else:
    check(False, "node is required to prove the pool and the placement")

if FAILS:
    print(f"{len(FAILS)} problem(s):")
    for problem in FAILS:
        print(f"  {problem}")
    sys.exit(1)
print("OK — news art: the whole pool (plants, Orkhon, geometric) on every card, each placed by its own draw")
