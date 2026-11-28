#!/usr/bin/env python3
"""The AI answer's marks are drawn in the answer's ink, not the page's.

The answer renders on a tinted bubble — `.b-ai-bubble`, the teal gradient tile —
so a quote, a table or a code plate inside it has to take the bubble's own
`currentColor`. Two blocks in `bento.css` styled exactly those elements and
disagreed: the bubble-aware one mixed `--on-teal`, and a later, generic one
overrode it with page tokens (`--ink-dim`, `--accent`, `--hairline`, `--ghost`).
Equal specificity, later wins, so on a coloured tile the page's greys were drawn
on the tile's ink — the demo channel's closing line

    > Risk note: this channel is a static sample, not market advice.

was dim grey-green on green, i.e. unreadable, while the body text a row above it
was fine. The same mechanism would have caught table cells and the lime link
colour that was picked for a dark page.

This file scans every `.b-ai-message .markdown` rule for page tokens, pins the
quote and the link to `currentColor`/`inherit`, checks the phone's mirror does
the same through `MarkdownTone`, and runs `tools/tests/ai-bubble-ink.mjs`, which
renders the demo answer.

Run: python3 tools/tests/check-ai-bubble-ink.py
"""
from __future__ import annotations

import re
import shutil
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
STYLE = ROOT / "app/src/main/assets/remote/styles/bento.css"
PHONE = ROOT / "app/src/main/java/com/pricealert/dossier/ui/bento/BentoAiMotion.kt"
MARKDOWN = ROOT / "app/src/main/java/com/pricealert/dossier/ui/ai/MarkdownContent.kt"
FAILS: list[str] = []

#: Tokens that belong to the page, not to a tile. `--on-teal` is *not* one of
#: them: the answer bubble is the teal tile on both platforms, and the phone says
#: so too (`ink = onTeal`). Anything grey here was drawn for an untinted surface.
PAGE_TOKENS = (
    "--ink", "--ink-soft", "--ink-dim", "--hairline", "--hairline-strong",
    "--ghost", "--surface", "--surface-2", "--accent", "--accent-deep", "--page",
)


def check(condition: bool, message: str) -> None:
    if not condition:
        FAILS.append(message)


css = STYLE.read_text(encoding="utf-8")
phone = PHONE.read_text(encoding="utf-8")
markdown = MARKDOWN.read_text(encoding="utf-8")

# Innermost CSS blocks: comments out, then no braces inside, so a rule and a rule
# inside @media both match. Selector lists are split, so "a" means `a` and not
# "the previous rule's body happens to contain the letter".
css = re.sub(r"/\*.*?\*/", "", css, flags=re.S)
RULES = [(sel, body) for sel, body in re.findall(r"([^{}]*)\{([^{}]*)\}", css)]
bubble = [
    (selector, body)
    for sel, body in RULES
    for selector in (part.strip() for part in sel.split(","))
    if selector.startswith(".b-ai-message .markdown")
]

check(bool(bubble), "bento.css must still style the answer's markdown")

# ------------------------------------------------------- no page tokens inside
for selector, body in bubble:
    for token in PAGE_TOKENS:
        if f"var({token})" in body or f"var({token}," in body:
            check(False, f"`{selector}` reads the page token {token}; the answer must use currentColor")
            break

# --------------------------------------------------------------- the quote
# A mark may be described twice — geometry in the typography block, ink in the
# "coloured answer bubble" block — but only one of those two may speak about
# colour. Two colour opinions is exactly how `--ink-dim` came to override
# `--on-teal`, so the rule is: one ink rule per mark.
def ink_rules(element: str, property_names: tuple[str, ...]) -> list[tuple[str, str]]:
    found = []
    for selector, body in bubble:
        if not selector.endswith(f" {element}"):
            continue
        if any(re.search(rf"(^|;)\s*{name}\s*:", body) for name in property_names):
            found.append((selector, body))
    return found


quotes = ink_rules("blockquote", ("color",))
check(len(quotes) == 1,
      f"exactly one rule gives the answer's quote its ink (found {len(quotes)} — a second opinion "
      f"is how the page tokens came back)")
if quotes:
    selector, body = quotes[0]
    colour = re.search(r"(^|;)\s*color\s*:([^;}]*)", body)
    value = (colour.group(2) if colour else "").strip()
    check("currentColor" in value, f"`{selector}`: the quote's ink is currentColor, i.e. the bubble's")
    check("--ink" not in value and "--accent" not in value, f"`{selector}`: and not a page token")
    percent = re.search(r"currentColor\s+(\d+)%", value)
    check(percent is not None and int(percent.group(1)) >= 75,
          f"`{selector}`: the quote keeps at least three-quarters of the answer's ink")
    border = re.search(r"border-inline-start\s*:([^;}]*)", body)
    check(border is not None and "currentColor" in border.group(1),
          f"`{selector}`: the quote's rule is drawn from the same ink, not from --accent")

# ------------------------------------------------------------ links and code
links = ink_rules("a", ("color",))
check(len(links) == 1, f"exactly one rule gives the answer's links their ink (found {len(links)})")
for selector, body in links:
    check("color: inherit" in body, f"`{selector}`: a link keeps the answer's ink")
    check("underline" in body, f"`{selector}`: and is marked by an underline instead of a fixed hue")

code = ink_rules("pre", ("background", "color"))
check(len(code) == 1, f"exactly one rule gives the answer's code plate its surface (found {len(code)})")
for selector, body in code:
    check("rgba(0, 0, 0" in body or "#000" in body,
          f"`{selector}`: the code plate is its own dark surface")
    check("color: #fff" in body or "color: #ffffff" in body,
          f"`{selector}`: with white text, which reads on every theme's tile")

# ------------------------------------------------------------ the phone's mirror
check("LocalMarkdownTone provides MarkdownTone(" in phone,
      "the phone's answer tile publishes its own markdown tone")
check("ink = onTeal" in phone,
      "and that tone is the tile's ink, so a quote inherits the bubble rather than the page")
check("color = mdInk" in markdown,
      "the phone's callout paints its body text with the tone's ink")

# ------------------------------------------------------------------- execution
node = shutil.which("node")
if node:
    done = subprocess.run([node, "tools/tests/ai-bubble-ink.mjs"],
                          capture_output=True, text=True, timeout=180, cwd=ROOT)
    check(done.returncode == 0 and "the answer's own ink" in done.stdout,
          "ai-bubble-ink.mjs failed:\n" + (done.stdout + done.stderr).strip())
else:
    check(False, "node is required to render the answer")

if FAILS:
    print(f"{len(FAILS)} problem(s):")
    for problem in FAILS:
        print(f"  {problem}")
    sys.exit(1)
print("OK — the AI answer's quote, table, links and code take the bubble's ink; "
      "no page token reaches inside it, on either platform")
