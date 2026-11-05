#!/usr/bin/env python3
"""Guards responsiveness: layout boxes scale with the window instead of one constant.

The complaint this answers is concrete: "when the page gets a bit bigger
everything falls apart".  A box whose height/width is a single pixel number
looks fine at the size it was drawn at and breaks on the next device.  Every
layout-level box must therefore be proportional -- clamp()/min()/minmax()/fr/
%/vw/vh/calc() -- and a fixed pixel may only cap it.

jsdom has no layout engine, so this is a static reading of the stylesheets:
it parses each declaration together with its selector and media context, then
checks the structural boxes.  Icon glyph sizes (a 7px dot, a 38px avatar button)
are deliberately out of scope -- they are meant to be absolute.

Companion: tools/tests/run-native-chart-sizing.sh covers the Kotlin side.

Run: python3 tools/tests/check-responsive-sizing.py
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
STYLES = ROOT / "app/src/main/assets/remote/styles"

problems: list[str] = []


def fail(message: str) -> None:
    problems.append(message)


# --------------------------------------------------------------------------
# a small CSS reader: declarations with their selector and at-rule context
# --------------------------------------------------------------------------

def strip_comments(text: str) -> str:
    return re.sub(r"/\*.*?\*/", "", text, flags=re.S)


def parse(path: Path) -> list[dict]:
    """Return [{selector, prop, value, media, line}] for every declaration."""
    text = strip_comments(path.read_text(encoding="utf-8"))
    out: list[dict] = []
    stack: list[str] = []
    buffer = ""
    line = 1
    for char in text:
        if char == "{":
            head = buffer.strip()
            stack.append(head)
            buffer = ""
        elif char == "}":
            if stack:
                stack.pop()
            buffer = ""
        elif char == ";":
            decl = buffer.strip()
            buffer = ""
            if decl and stack and ":" in decl:
                selector = stack[-1]
                media = " ".join(s for s in stack[:-1] if s.startswith("@"))
                # a rule nested under another rule (lopsided but legal authoring)
                if not selector.startswith("@") and ":" in selector:
                    selector = selector.split("{")[0]
                prop, _, value = decl.partition(":")
                out.append(
                    {
                        "selector": " ".join(selector.split()),
                        "prop": prop.strip().lower(),
                        "value": " ".join(value.split()),
                        "media": media,
                        "line": line,
                        "file": path.name,
                    }
                )
        else:
            if char == "\n":
                line += 1
            buffer += char
    return out


FLUID_TOKENS = (
    "clamp(",
    "min(",
    "max(",
    "minmax(",
    "calc(",
    "fr",
    "%",
    "vw",
    "vh",
    "dvh",
    "svh",
    "auto",
    "inherit",
    "var(",
)


def is_fluid(value: str) -> bool:
    low = value.replace(" ", "").lower()
    return any(token in low for token in FLUID_TOKENS)


def bare_px(value: str) -> int | None:
    """The number of pixels when the whole value is a single `NNNpx`."""
    match = re.fullmatch(r"(-?\d+(?:\.\d+)?)px", value.strip())
    return None if match is None else int(float(match.group(1)))


def contains_px(value: str) -> bool:
    return re.search(r"\d(?:\.\d+)?px", value) is not None


# --------------------------------------------------------------------------
# the structural boxes that must scale
# --------------------------------------------------------------------------

# The layout boxes whose own width/height must follow the window.  Matching is
# on the *simplified compound* selector, so `.chart` never matches
# `.chart-card__head` and a 34px icon button is not mistaken for a page box.
# A box may name a pixel only as a bound inside clamp()/min().
WATCHED: dict[str, tuple[str, ...]] = {
    ".view": ("width", "height"),
    ".chart": ("height",),
    ".chart-body": ("height",),
    ".chart-card": ("height",),
    ".qr": ("width", "height"),
    ".ai-rail": ("width",),
    ".nav": ("width",),
}


def compounds(selector: str) -> list[str]:
    """Split a selector into simplified compounds, dropping pseudo classes."""
    parts = re.split(r"[,\s>+~]+", selector)
    out = []
    for part in parts:
        part = part.strip()
        if not part:
            continue
        out.append(re.sub(r":{1,2}[\w-]+(?:\([^)]*\))?", "", part))
    return out


def main() -> int:
    files = sorted(STYLES.glob("*.css"))
    if not files:
        fail("no stylesheets found under assets/remote/styles")

    decls: list[dict] = []
    for path in files:
        decls.extend(parse(path))

    if not decls:
        fail("the CSS parser found no declarations at all")
        print("\n".join(problems))
        return 1

    # 1. every watched box is proportional, and a pixel only appears as a bound
    for decl in decls:
        # the *subject* of the selector is the last compound: `.chart-card .button`
        # sizes a button, not the card
        parts = compounds(decl["selector"])
        subject = parts[-1] if parts else ""
        if decl["prop"] not in WATCHED.get(subject, ()):
            continue
        value = decl["value"]
        if value in ("0", "none", "auto", "inherit", "100%"):
            continue
        px = bare_px(value)
        if px is not None:
            fail(
                f"{decl['file']}:{decl['line']} {decl['selector']} {{ {decl['prop']}: {value} }} "
                f"is one fixed number -- a bigger window will not follow it"
            )
        elif not is_fluid(value):
            fail(
                f"{decl['file']}:{decl['line']} {decl['selector']} {{ {decl['prop']}: {value} }} "
                f"is not proportional to the window"
            )

    # 2. multi-pane rows are proportional, never a pinned row height
    for decl in decls:
        if decl["prop"] != "grid-template-rows":
            continue
        if "chart-grid" not in decl["selector"]:
            continue
        value = decl["value"]
        if contains_px(value) and not is_fluid(value):
            fail(
                f"{decl['file']}:{decl['line']} {decl['selector']} rows are pinned: {value}"
            )
        # `repeat(2, 340px)` style bare tracks
        for track in re.findall(r"repeat\(\s*\d+\s*,\s*([^)]+(?:\)[^)]*)?)\)", value):
            if bare_px(track.strip()):
                fail(
                    f"{decl['file']}:{decl['line']} {decl['selector']} pins a row track: {track.strip()}"
                )

    # 3. a min-width wider than its own row is the thing that overflows sideways;
    #    a min-height cannot overflow (the page scrolls), so it is left alone
    for decl in decls:
        if decl["prop"] != "min-width":
            continue
        px = bare_px(decl["value"])
        if px is None or px < 160:
            continue
        fail(
            f"{decl['file']}:{decl['line']} {decl['selector']} {{ {decl['prop']}: {decl['value']} }} "
            f"overflows a row narrower than {px}px -- use min({px}px, 100%)"
        )

    # 4. the page column is centred, not pinned to the start of a wide window
    views = [d for d in decls if d["selector"] == ".view" and d["prop"] == "max-width"]
    if not views:
        fail(".view has no max-width: the column is unbounded on a wide window")
    margin = [
        d for d in decls
        if d["selector"] == ".view" and d["prop"] in ("margin-inline", "margin")
    ]
    if not any("auto" in d["value"] for d in margin):
        fail(".view is capped but not centred -- add margin-inline: auto")

    # 5. on a phone, a 3-across grid of 6/9 panes must fold to two columns
    folds = [
        d for d in decls
        if d["prop"] == "grid-template-columns"
        and "nine" in d["selector"] + d["media"]
        and "700px" in d["media"]
    ]
    if not folds:
        fail("the 6/9-pane grids never fold below 700px -- three panes across is a phone sliver")

    # 6. a square image box keeps its shape without two fixed sides
    qr = [d for d in decls if d["selector"] == ".qr" and d["prop"] == "aspect-ratio"]
    if not qr:
        fail(".qr sets a width and height but no aspect-ratio")

    # 7. the phone screen asks the rule instead of carrying its own constant.
    #    The maths itself is compiled and exercised by run-native-chart-sizing.sh;
    #    this only proves the screen is still wired to it.
    markets = (ROOT / "app/src/main/java/com/pricealert/dossier/ui/markets/MarketsScreen.kt").read_text(encoding="utf-8")
    if "chartHeightDp(" not in markets:
        fail("MarketsScreen no longer asks chartHeightDp for the chart height")
    # a spacer or an icon may be a flat number; a chart-sized box may not
    flat = re.search(r"\.height\(\s*(?:if\s*\(landscape\)\s*)?([2-9]\d{2}|\d{4,})\.dp\s*\)", markets)
    if flat:
        fail(f"MarketsScreen sizes a box with one flat number again: {flat.group(0)}")
    if "336.dp" in markets or "300.dp" in markets:
        fail("MarketsScreen still carries the old flat chart height")

    # 8. the phone viewport still declares a scalable meta tag
    html = (ROOT / "app/src/main/assets/remote/index.html").read_text(encoding="utf-8")
    if "width=device-width" not in html or "initial-scale=1" not in html:
        fail("index.html lost its device-width viewport meta")

    if problems:
        print(f"FAILED - {len(problems)} responsive sizing problems:\n")
        for problem in problems:
            print(f"  - {problem}")
        return 1

    print(
        f"OK - {len(decls)} declarations: every structural box is proportional, "
        "each pixel is only a bound, and the phone keeps its shape"
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
