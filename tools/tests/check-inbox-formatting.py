#!/usr/bin/env python3
"""A message reads the same on all four surfaces — and each keeps its own skin.

What was wrong in the lists, not in the article:

  * the body was printed as stored, so `**bold**` and `[label](url)` appeared as
    characters in a preview that was meant to be scannable;
  * the excerpt was a hard cut (`slice(0, 160)`, `item.body.take(160)`) that split
    words and left punctuation dangling before the ellipsis;
  * severity was only a border colour in Classic and nothing at all in Bento, so
    "Critical" was invisible until the message was opened;
  * the stamp was an absolute date, which answers "when" before "is this new?";
  * and a Persian message inherited the English screen's direction, so it sat
    left-aligned with its punctuation on the wrong side.

The rules live once per platform — `js/inbox-format.js` and
`ui/admin/InboxFormat.kt` — and every list calls them.
`tools/tests/inbox-format.mjs` executes the two browser lists; this file pins the
sources and runs it.

Run: python3 tools/tests/check-inbox-formatting.py
"""
from __future__ import annotations

import shutil
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
WEB_FORMAT = ROOT / "app/src/main/assets/remote/js/inbox-format.js"
CLASSIC_WEB = ROOT / "app/src/main/assets/remote/js/views/inbox.js"
BENTO_WEB = ROOT / "app/src/main/assets/remote/js/bento/views/inbox.js"
KOTLIN_FORMAT = ROOT / "app/src/main/java/com/pricealert/dossier/ui/admin/InboxFormat.kt"
CLASSIC_PHONE = ROOT / "app/src/main/java/com/pricealert/dossier/ui/admin/InboxScreen.kt"
BENTO_PHONE = ROOT / "app/src/main/java/com/pricealert/dossier/ui/bento/BentoSystemScreens.kt"
FAILS: list[str] = []


def check(condition: bool, message: str) -> None:
    if not condition:
        FAILS.append(message)


web = WEB_FORMAT.read_text(encoding="utf-8")
classic_web = CLASSIC_WEB.read_text(encoding="utf-8")
bento_web = BENTO_WEB.read_text(encoding="utf-8")
kotlin = KOTLIN_FORMAT.read_text(encoding="utf-8")
classic_phone = CLASSIC_PHONE.read_text(encoding="utf-8")
bento_phone = BENTO_PHONE.read_text(encoding="utf-8")
styles = (ROOT / "app/src/main/assets/remote/styles/bento.css").read_text(encoding="utf-8")
dossier = (ROOT / "app/src/main/assets/remote/styles/dossier.css").read_text(encoding="utf-8")

# ------------------------------------------------------------------ one grammar
for name in ("excerpt", "levelLabel", "levelTone", "ago", "stamp", "timeText", "direction"):
    check(f"export function {name}" in web, f"js/inbox-format.js must export `{name}`")
for name in ("excerpt", "levelLabel", "ago", "stamp", "metaLine", "isRtl"):
    check(f"fun {name}(" in kotlin, f"ui/admin/InboxFormat.kt must expose `{name}`")
check("val inboxTextDirection" in kotlin and "fun inboxTextAlignFor" in kotlin,
      "InboxFormat must carry the per-message direction, not leave it to the screen")

# --------------------------------------------------------------- web surfaces
check("from '../inbox-format.js'" in classic_web, "the Classic inbox must use the shared formatting")
check("from '../../inbox-format.js'" in bento_web, "the Bento inbox must use the shared formatting")
check("text: item.body" not in classic_web, "the Classic card must not print the raw body")
check(".slice(0, 160)" not in bento_web, "the Bento excerpt must not be a hard 160-character cut")
check("excerpt(" in bento_web and "levelLabel(" in bento_web,
      "the Bento card must use the shared excerpt and level word")
check("b-inbox-card__level" in bento_web and "b-inbox-card__ago" in bento_web,
      "the Bento card carries a level chip and a relative stamp")
check("inbox-card__flag" in classic_web and "inbox-card__ago" in classic_web,
      "the Classic card carries a level chip and a relative stamp")
check("dir: direction(" in classic_web and "dir: direction(" in bento_web,
      "both web lists declare each message's own direction")

# ------------------------------------------------------------- phone surfaces
check("InboxFormat.excerpt" in classic_phone, "the Classic phone card must use the shared excerpt")
check("InboxFormat.metaLine" in classic_phone, "the Classic phone card must use the shared meta line")
check("inboxTextDirection" in classic_phone and "inboxTextAlignFor" in classic_phone,
      "the Classic phone card must resolve each message's direction")
check("item.body.take(160)" not in bento_phone, "the Bento phone excerpt must not be a hard cut")
check("InboxFormat.excerpt" in bento_phone and "InboxFormat.metaLine" in bento_phone,
      "the Bento phone card must use the shared formatting")
check("inboxTextDirection" in bento_phone and "inboxTextAlignFor" in bento_phone,
      "the Bento phone card must resolve each message's direction")
check("InboxFormat.hasLevel" in bento_phone and "InboxFormat.hasLevel" in classic_phone,
      "severity is a word on both phone lists, not only a border colour")

# -------------------------------------------------------------------- the look
check("-webkit-line-clamp: 2" in dossier and "-webkit-line-clamp: 2" in styles,
      "a card shows two lines of excerpt, not a wall of text")
check(".b-inbox-card__ago" in styles and ".inbox-card__meta" in dossier,
      "the relative stamp has its own row on both lists")
check(".b-inbox-card__title" in styles and "overflow: hidden" in styles,
      "a long title is clamped instead of pushing the card")

# ---------------------------------------------------------------- the execution
node = shutil.which("node")
if node:
    done = subprocess.run([node, "tools/tests/inbox-format.mjs"],
                          capture_output=True, text=True, timeout=180, cwd=ROOT)
    check(done.returncode == 0 and "inbox messages read the same" in done.stdout,
          "inbox-format.mjs failed:\n" + (done.stdout + done.stderr).strip())
else:
    check(False, "node is required to prove the list formatting")

if FAILS:
    print(f"{len(FAILS)} problem(s):")
    for problem in FAILS:
        print(f"  {problem}")
    sys.exit(1)
print("OK — one message grammar on four surfaces: severity in words, markdown-free excerpts, "
      "relative time, per-message direction, each list in its own skin")
