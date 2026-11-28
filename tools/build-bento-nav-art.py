#!/usr/bin/env python3
"""The destinations' seals, for the handset.

`sidebar-icons.zip` is the set the browser's navigation wears: a gradient badge,
a silhouette (circle, squircle, seal) and the mark in the sheet's deep ink. The
web reads them through `js/icon-art.js`; the phone cannot, so this script turns
the same thirteen files into Android vector drawables — the artwork unchanged,
including the gradient the badge is painted with.

Mapping rules, and nothing else:

  * presentation attributes are inherited down the SVG tree (the `<g>` holds
    `fill="none" stroke="#1a1426" stroke-width="3.4"`, and a nested `<g>` may
    change only the fill), which is exactly what a drawable has no notion of;
  * `url(#g-nav-…)` becomes an `aapt` linear gradient on that path, because
    VectorDrawable has no `<defs>` to point at;
  * `circle` and `rect rx` become path data, since a drawable path is all a
    vector has;
  * `fill-opacity` becomes `fillAlpha`.

Nothing is re-drawn and nothing is re-coloured: these are fixed pastel badges on
both platforms, so the supplied hexes ship as they are.

Run:  python3 tools/build-bento-nav-art.py          (rewrite the drawables)
      python3 tools/build-bento-nav-art.py --check  (exit 1 when stale)
"""

from __future__ import annotations

import argparse
import re
import sys
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ARCHIVE = ROOT / "icons/sidebar-icons.zip"
OUT = ROOT / "app/src/main/res/drawable"
SVG_NS = "{http://www.w3.org/2000/svg}"

#: The drawable each navigation seal becomes. Keys are the archive's own names
#: without the `nav-` prefix, so the web and the phone cannot grow two spellings.
SEALS = [
    "markets", "alerts", "analyze", "checklist", "sessions", "news", "ai-console",
    "settings", "inbox", "feedback", "desktop", "endpoints", "journal",
]

GRADIENT_RE = re.compile(r"url\(#([\w-]+)\)")
INHERITED = ("fill", "stroke", "stroke-width", "stroke-linecap", "stroke-linejoin", "fill-opacity")


def fmt(value: float) -> str:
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


def android_color(value: str) -> str:
    """`#RRGGBB` gains its alpha; an eight-digit colour is already complete."""
    return f"#FF{value[1:].upper()}" if len(value) == 7 else value.upper()


def gradients(root: ET.Element) -> dict[str, dict[str, str]]:
    """`id -> the linear gradient a badge is painted with`."""
    found: dict[str, dict[str, str]] = {}
    for element in root.iter(f"{SVG_NS}linearGradient"):
        stops = list(element) if element.tag == f"{SVG_NS}linearGradient" else []
        stop_colours = [child.attrib["stop-color"] for child in stops if child.tag == f"{SVG_NS}stop"]
        if len(stop_colours) < 2:
            raise SystemExit(f"gradient {element.attrib.get('id')}: fewer than two stops")
        found[element.attrib["id"]] = {
            "x1": element.attrib.get("x1", "0"), "y1": element.attrib.get("y1", "0"),
            "x2": element.attrib.get("x2", "0"), "y2": element.attrib.get("y2", "0"),
            "start": android_color(stop_colours[0]), "end": android_color(stop_colours[-1]),
        }
    return found


def paths_of(element: ET.Element, inherited: dict[str, str], palette: dict) -> list[tuple[str, dict[str, str]]]:
    """Every drawing under `element`, with its presentation attributes resolved."""
    out: list[tuple[str, dict[str, str]]] = []
    for child in element:
        tag = child.tag.replace(SVG_NS, "")
        style = {**inherited, **{k: v for k, v in child.attrib.items() if k in INHERITED}}
        if tag in ("defs",):
            continue
        if tag == "g":
            out.extend(paths_of(child, style, palette))
            continue
        if tag == "path":
            data = child.attrib["d"]
        elif tag == "circle":
            data = circle_path(float(child.attrib["cx"]), float(child.attrib["cy"]), float(child.attrib["r"]))
        elif tag == "rect":
            data = rect_path(float(child.attrib["x"]), float(child.attrib["y"]),
                             float(child.attrib["width"]), float(child.attrib["height"]),
                             float(child.attrib.get("rx", "0")))
        elif tag == "ellipse":
            cx, cy = float(child.attrib["cx"]), float(child.attrib["cy"])
            rx, ry = float(child.attrib["rx"]), float(child.attrib["ry"])
            data = (f"M{fmt(cx - rx)} {fmt(cy)}a{fmt(rx)} {fmt(ry)} 0 1 0 {fmt(2 * rx)} 0"
                    f"a{fmt(rx)} {fmt(ry)} 0 1 0 {fmt(-2 * rx)} 0Z")
        else:
            raise SystemExit(f"unsupported element <{tag}>")
        out.append((data, style))
    return out


def drawable(key: str, markup: str) -> str:
    root = ET.fromstring(markup)
    view_box = root.attrib["viewBox"].split()
    width, height = view_box[2], view_box[3]
    palette = gradients(root)
    lines = [
        '<?xml version="1.0" encoding="utf-8"?>',
        f"<!-- Generated by tools/build-bento-nav-art.py from icons/sidebar-icons.zip "
        f"(nav-{key}). -->",
        '<vector xmlns:android="http://schemas.android.com/apk/res/android"',
        '    xmlns:aapt="http://schemas.android.com/aapt"',
        f'    android:width="{fmt(float(width))}dp"',
        f'    android:height="{fmt(float(height))}dp"',
        f'    android:viewportWidth="{fmt(float(width))}"',
        f'    android:viewportHeight="{fmt(float(height))}">',
    ]
    for data, style in paths_of(root, {}, palette):
        # A path may carry up to two paints, and either of them can be the
        # badge's gradient — `nav-news` and `nav-feedback` draw their badge as a
        # gradient fill *and* an eight-unit gradient stroke, which together give
        # the outline its thickness. Both become `aapt` gradients; dropping the
        # stroke would shrink those two badges by four units all round.
        scalar = [f'android:pathData="{data}"']
        painted: list[str] = []

        def paint(attribute: str, value: str | None) -> None:
            if value in (None, "none"):
                if attribute == "fillColor":
                    scalar.append('android:fillColor="@android:color/transparent"')
                return
            reference = GRADIENT_RE.search(value)
            if not reference:
                scalar.append(f'android:{attribute}="{android_color(value)}"')
                return
            spec = palette.get(reference.group(1))
            if not spec:
                raise SystemExit(f"{key}: no gradient named {reference.group(1)}")
            painted.append(
                f'        <aapt:attr name="android:{attribute}">\n'
                '            <gradient android:type="linear"'
                f' android:startX="{spec["x1"]}" android:startY="{spec["y1"]}"'
                f' android:endX="{spec["x2"]}" android:endY="{spec["y2"]}"'
                f' android:startColor="{spec["start"]}" android:endColor="{spec["end"]}" />\n'
                "        </aapt:attr>"
            )

        paint("fillColor", style.get("fill"))
        if style.get("fill-opacity"):
            scalar.append(f'android:fillAlpha="{style["fill-opacity"]}"')
        paint("strokeColor", style.get("stroke"))
        if style.get("stroke") not in (None, "none"):
            if style.get("stroke-width"):
                scalar.append(f'android:strokeWidth="{fmt(float(style["stroke-width"]))}"')
            for source, target in (("stroke-linecap", "strokeLineCap"),
                                   ("stroke-linejoin", "strokeLineJoin")):
                if style.get(source):
                    scalar.append(f'android:{target}="{style[source]}"')
        if painted:
            lines.append("    <path " + " ".join(scalar) + ">")
            lines.extend(painted)
            lines.append("    </path>")
        else:
            lines.append("    <path " + " ".join(scalar) + " />")
    lines += ["</vector>", ""]
    return "\n".join(lines)


def render() -> dict[Path, str]:
    files: dict[Path, str] = {}
    with zipfile.ZipFile(ARCHIVE) as zf:
        for key in SEALS:
            name = f"nav-{key}.svg"
            if name not in zf.namelist():
                raise SystemExit(f"{ARCHIVE}: {name} is missing")
            drawable_key = key.replace("-", "_")
            files[OUT / f"ic_nav_{drawable_key}.xml"] = drawable(key, zf.read(name).decode("utf-8"))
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
            print("stale drawables — run python3 tools/build-bento-nav-art.py:\n  " + "\n  ".join(stale),
                  file=sys.stderr)
            return 1
        print("the destination seals are current")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
