#!/usr/bin/env python3
"""The chart's action bar, mono, for the handset — eight drawings, one grid.

The browser's Bento strip wears the supplied seals, and Classic keeps the line
glyphs it was designed with. The phone's strip is neither: it is a compact row of
small marks inside a pill, and it takes the mono form in **both** modes, so a
trader moving between Classic and Bento on the handset sees the same eight
shapes.

Five of them are the supplied drawings' own glyphs — the seal is a badge plus a
mark, and the mark is what belongs on the phone. The other three (`undo`, `redo`,
the pencil) have no supplied drawing at all, so they are authored here on the
same grid the arriving mono set uses: a 48-unit box, a 3.4 stroke, round caps and
joins, `currentColor` for ink. Nothing here is a re-trace of a supplied file; the
supplied ones are not in this project's archives at all.

The output is Android vector drawables, one per mark, with the drawing wrapped in
a group that shifts the set's 8…56 box onto a 0…48 viewport, so the path data
stays exactly as authored. They are tinted at draw time (`ColorFilter.tint`), so
one file serves Classic's muted ink, Bento's soft ink and the button's active
colour without three copies.

Run:  python3 tools/build-chart-bar-art.py          (rewrite the drawables)
      python3 tools/build-chart-bar-art.py --check  (exit 1 when stale)
"""

from __future__ import annotations

import argparse
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "app/src/main/res/drawable"

SVG_NS = "{http://www.w3.org/2000/svg}"

#: One drawing per mark, in the order the strip reads them. Keys are the names
#: the chart code already asks for ("sliders", "columns", "image", "expand"),
#: because a second vocabulary is how two faces drift apart.
MARKS: dict[str, str] = {
    # Two rails with a ring on each: chart appearance.
    "settings": (
        '<svg xmlns="http://www.w3.org/2000/svg" viewBox="8 8 48 48" fill="none" '
        'stroke="currentColor" stroke-width="3.4" stroke-linecap="round" stroke-linejoin="round">'
        '<path d="M11 19h7M26 19h11"/><circle cx="22" cy="19" r="4"/>'
        '<path d="M11 34h19M38 34h7"/><circle cx="34" cy="34" r="4"/></svg>'
    ),
    # Axes with the trend and its head: indicators.
    "indicators": (
        '<svg xmlns="http://www.w3.org/2000/svg" viewBox="8 8 48 48" fill="none" '
        'stroke="currentColor" stroke-width="3.4" stroke-linecap="round" stroke-linejoin="round">'
        '<path d="M13 12v28h30"/><path d="M18 33l8-10 6 6 8-11"/><path d="M33 21h7v7"/></svg>'
    ),
    # The two history arrows, drawn as the loop the strip shows.
    "undo": (
        '<svg xmlns="http://www.w3.org/2000/svg" viewBox="8 8 48 48" fill="none" '
        'stroke="currentColor" stroke-width="3.4" stroke-linecap="round" stroke-linejoin="round">'
        '<path d="M19 21h15a9 9 0 0 1 0 22H24"/><path d="M26 14l-7 7 7 7"/></svg>'
    ),
    "redo": (
        '<svg xmlns="http://www.w3.org/2000/svg" viewBox="8 8 48 48" fill="none" '
        'stroke="currentColor" stroke-width="3.4" stroke-linecap="round" stroke-linejoin="round">'
        '<path d="M45 21H30a9 9 0 0 0 0 22h10"/><path d="M38 14l7 7-7 7"/></svg>'
    ),
    # The pen nib that opens the tool rail. Drawn as an outlined nib — a body
    # tapering to a point with the slit between — because the rail's own mark and
    # the tool family behind it are a *pen*, not a pencil: a pencil with a
    # ferrule band was read as a different tool at this size.
    "draw": (
        '<svg xmlns="http://www.w3.org/2000/svg" viewBox="8 8 48 48" fill="none" '
        'stroke="currentColor" stroke-width="3.4" stroke-linecap="round" stroke-linejoin="round">'
        '<path d="M18 42l3.6-10.4 11.4-11.6a5 5 0 0 1 7 7L28.6 38.4Z"/>'
        '<path d="M21.6 31.6l6.8 6.8"/></svg>'
    ),
    # One chart, split in two, the left pane held in the accent shape.
    "layout": (
        '<svg xmlns="http://www.w3.org/2000/svg" viewBox="8 8 48 48" fill="none" '
        'stroke="currentColor" stroke-width="3.4" stroke-linecap="round" stroke-linejoin="round">'
        '<path fill="currentColor" fill-opacity=".22" stroke="none" '
        'd="M14 12h8v32h-8a2 2 0 0 1-2-2V14a2 2 0 0 1 2-2z"/>'
        '<rect x="12" y="12" width="32" height="32" rx="4"/><path d="M28 12v32"/></svg>'
    ),
    # The picture frame: send it to the journal.
    "journal": (
        '<svg xmlns="http://www.w3.org/2000/svg" viewBox="8 8 48 48" fill="none" '
        'stroke="currentColor" stroke-width="3.4" stroke-linecap="round" stroke-linejoin="round">'
        '<rect x="12" y="12" width="32" height="32" rx="5"/>'
        '<path d="M13.5 36.5l8-8 6.5 6.5 4-4 10 10"/><circle cx="35" cy="22" r="2.5"/></svg>'
    ),
    # The four corners: full screen.
    "fullscreen": (
        '<svg xmlns="http://www.w3.org/2000/svg" viewBox="8 8 48 48" fill="none" '
        'stroke="currentColor" stroke-width="3.4" stroke-linecap="round" stroke-linejoin="round">'
        '<path d="M12 21v-5a4 4 0 0 1 4-4h5"/><path d="M35 12h5a4 4 0 0 1 4 4v5"/>'
        '<path d="M44 35v5a4 4 0 0 1-4 4h-5"/><path d="M21 44h-5a4 4 0 0 1-4-4v-5"/></svg>'
    ),
}

#: `android:width/height` is a suggestion — Compose sizes the painter itself.
BASE_DP = "24"


def num(value: str) -> float:
    return float(value)


def fmt(value: float) -> str:
    """Short, stable numbers: `22`, `22.5`, never `22.000000`."""
    text = f"{value:.3f}".rstrip("0").rstrip(".")
    return text if text else "0"


def circle_path(cx: float, cy: float, r: float) -> str:
    return (f"M{fmt(cx - r)} {fmt(cy)}"
            f"a{fmt(r)} {fmt(r)} 0 1 0 {fmt(2 * r)} 0"
            f"a{fmt(r)} {fmt(r)} 0 1 0 {fmt(-2 * r)} 0Z")


def rect_path(x: float, y: float, w: float, h: float, rx: float) -> str:
    r = min(rx, w / 2, h / 2)
    if r <= 0:
        return f"M{fmt(x)} {fmt(y)}h{fmt(w)}v{fmt(h)}h{fmt(-w)}Z"
    return (
        f"M{fmt(x + r)} {fmt(y)}h{fmt(w - 2 * r)}a{fmt(r)} {fmt(r)} 0 0 1 {fmt(r)} {fmt(r)}"
        f"v{fmt(h - 2 * r)}a{fmt(r)} {fmt(r)} 0 0 1 {fmt(-r)} {fmt(r)}"
        f"h{fmt(-(w - 2 * r))}a{fmt(r)} {fmt(r)} 0 0 1 {fmt(-r)} {fmt(-r)}"
        f"v{fmt(-(h - 2 * r))}a{fmt(r)} {fmt(r)} 0 0 1 {fmt(r)} {fmt(-r)}Z"
    )


def ink(value: str | None) -> str | None:
    """`currentColor` becomes the white the tint replaces; `none` stays absent."""
    if value is None or value == "none":
        return None
    return "#FFFFFFFF"


def drawable(key: str, markup: str) -> str:
    root = ET.fromstring(markup)
    view_box = root.attrib["viewBox"].split()
    min_x, min_y, width, height = (num(part) for part in view_box)
    if (min_x, min_y, width, height) != (8, 8, 48, 48):
        raise SystemExit(f"{key}: the marks share one 8 8 48 48 box, found {root.attrib['viewBox']}")
    lines = [
        '<?xml version="1.0" encoding="utf-8"?>',
        f"<!-- Generated by tools/build-chart-bar-art.py from the chart bar's own drawing, "
        f"mark '{key}'. -->",
        '<vector xmlns:android="http://schemas.android.com/apk/res/android"',
        f'    android:width="{BASE_DP}dp"',
        f'    android:height="{BASE_DP}dp"',
        '    android:viewportWidth="48"',
        '    android:viewportHeight="48">',
        f'    <group android:translateX="{fmt(-min_x)}" android:translateY="{fmt(-min_y)}">',
    ]
    # Presentation attributes live on the root <svg> and are inherited; the
    # drawable has no inheritance, so each path carries what it needs.
    inherited = {
        name: root.attrib[name]
        for name in ("fill", "stroke", "stroke-width", "stroke-linecap", "stroke-linejoin")
        if name in root.attrib
    }
    for child in root:
        style = {**inherited, **{k: v for k, v in child.attrib.items() if k != "d"}}
        tag = child.tag.replace(SVG_NS, "")
        if tag == "path":
            data = child.attrib["d"]
        elif tag == "circle":
            data = circle_path(num(child.attrib["cx"]), num(child.attrib["cy"]), num(child.attrib["r"]))
        elif tag == "rect":
            data = rect_path(
                num(child.attrib["x"]), num(child.attrib["y"]),
                num(child.attrib["width"]), num(child.attrib["height"]),
                num(child.attrib.get("rx", "0")),
            )
        elif tag in ("g", "defs"):
            raise SystemExit(f"{key}: the marks are flat — no {tag} elements")
        else:
            raise SystemExit(f"{key}: unsupported element <{tag}>")
        attrs = [f'android:pathData="{data}"']
        fill = ink(style.get("fill"))
        stroke = ink(style.get("stroke"))
        attrs.append(f'android:fillColor="{fill or "@android:color/transparent"}"')
        if style.get("fill-opacity"):
            attrs.append(f'android:fillAlpha="{style["fill-opacity"]}"')
        if stroke:
            attrs.append(f'android:strokeColor="{stroke}"')
            attrs.append(f'android:strokeWidth="{style["stroke-width"]}"')
            attrs.append('android:strokeLineCap="round"')
            attrs.append('android:strokeLineJoin="round"')
        lines.append("        <path " + " ".join(attrs) + " />")
    lines += ["    </group>", "</vector>", ""]
    return "\n".join(lines)


def render() -> dict[Path, str]:
    files: dict[Path, str] = {}
    for key, markup in MARKS.items():
        files[OUT / f"ic_chart_bar_{key}.xml"] = drawable(key, markup)
    return files


def main() -> int:
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--check", action="store_true", help="fail instead of rewriting when stale")
    args = cli.parse_args()
    stale: list[str] = []
    for path, text in render().items():
        current = path.read_text(encoding="utf-8") if path.exists() else ""
        if current == text:
            continue
        if args.check:
            stale.append(str(path.relative_to(ROOT)))
            continue
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text, encoding="utf-8")
        print(f"wrote {path.relative_to(ROOT)}")
    if args.check:
        if stale:
            print("stale drawables — run python3 tools/build-chart-bar-art.py:\n  " + "\n  ".join(stale),
                  file=sys.stderr)
            return 1
        print("the chart bar's drawables are current")
        return 0
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
