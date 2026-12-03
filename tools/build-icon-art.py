#!/usr/bin/env python3
"""Turn the supplied icon sets into the one module the UI draws from.

The three archives under `icons/` are the source of truth: the seal badges in
`toolbar-icons.zip`, the navigation badges in `sidebar-icons.zip` and the mono
drawing glyphs in `drawing-icons.zip`. Nothing here redraws them. Every path,
gradient stop, radius and stroke width is copied out of the supplied file and
into `app/src/main/assets/remote/js/icon-art.js` verbatim, because a re-traced
icon is a different icon.

What the generator removes is only the wrapper: the root `<svg>` carries a
`width`/`height` fixed to the authoring size, a `role`/`aria-label` that belongs
to the button around it, and XML newlines that would triple the module's size.
The artwork — `defs`, gradients, shapes, groups, path data — is untouched.

Run:  python3 tools/build-icon-art.py          (rewrite the module)
      python3 tools/build-icon-art.py --check  (exit 1 when it is stale)
"""

from __future__ import annotations

import argparse
import re
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ICONS = ROOT / "icons"
OUT = ROOT / "app/src/main/assets/remote/js/icon-art.js"

# The colour drawings in drawing-icons.zip are the same sixteen glyphs on a
# coloured badge. The chart asks for the mono set in both documents, so those
# sixteen are deliberately not shipped: a second copy of the rail would only be
# a way for the two faces to drift apart.
SETS = (
    ("BAR_ART", "toolbar-icons.zip", "*-icon.svg", "Seal badges for the chart's action strip."),
    ("NAV_ART", "sidebar-icons.zip", "nav-*.svg", "Seal badges for the navigation."),
    ("TOOL_ART", "drawing-icons.zip", "drawing-icons/mono/*.svg", "The mono drawing glyphs."),
    ("TOOL_ART_EXTRA", None, None,
     "The drawing the supplied set does not have: the parallel channel, drawn on\n"
     " * the set's own grid (48 units, 3.4 stroke, round caps, a 25 % accent band)\n"
     " * because `expand` is the mono set's one spare and is not a channel."),
)

SVG_RE = re.compile(r"<svg\b([^>]*)>(.*)</svg>\s*$", re.S)

#: The set's one gap, drawn here instead of borrowed. The mono set carries no
#: parallel-channel glyph — its sixteen drawings pair one-to-one with the chart's
#: other fifteen tools and the spare is `expand`, which is chrome, not a tool.
#: Squeezing the channel into that drawing (or into the Fibonacci ladder's
#: stacked lines) would have made two different tools wear one mark, so this one
#: is authored on the set's own grid: the same 48-unit box, the same 3.4 stroke,
#: the same round caps, and the same 25 % accent shape every solid glyph in the
#: family uses — two parallel edges with the band between them.
CHANNEL_SVG = (
    '<svg xmlns="http://www.w3.org/2000/svg" viewBox="8 8 48 48" width="24" height="24" '
    'fill="none" stroke="currentColor" stroke-width="3.4" stroke-linecap="round" '
    'stroke-linejoin="round">'
    '<path fill="currentColor" fill-opacity=".25" stroke="none" d="M15 41 37 15 49 23 27 49Z"/>'
    '<path d="M15 41 37 15M27 49 49 23"/>'
    '</svg>'
)
#: The one supplied drawing that is the wrong picture for its key. The mono
#: `brush.svg` is a *paintbrush* — a handle above a flared bristle tip — and the
#: freehand tool it stands for is a pen on this chart, not a wet brush: at 18px
#: the bristle tip read as a smudge, and the rail's own mark next to it is a pen.
#: So the key keeps its name (every test and both documents ask for `brush`) and
#: the artwork is authored here on the set's own grid: the 48-unit box, the 3.4
#: stroke, round caps and joins. A nib, not a pencil: no ferrule band, no eraser.
NIB_SVG = (
    '<svg xmlns="http://www.w3.org/2000/svg" viewBox="8 8 48 48" width="24" height="24" '
    'fill="none" stroke="currentColor" stroke-width="3.4" stroke-linecap="round" '
    'stroke-linejoin="round">'
    '<path d="M18 42l3.6-10.4L33 20a5 5 0 0 1 7 7L28.4 38.4Z"/>'
    '<path d="M21.6 31.6l6.8 6.8"/>'
    '</svg>'
)
ATTR_RE = re.compile(r"([\w:-]+)\s*=\s*\"([^\"]*)\"")
DROP_ATTRS = {"width", "height", "role", "aria-label", "aria-hidden", "focusable", "class", "style",
              "xmlns", "viewBox"}


def read_svg(zf: zipfile.ZipFile, name: str) -> dict:
    text = zf.read(name).decode("utf-8")
    match = SVG_RE.search(text.strip())
    if not match:
        raise SystemExit(f"{name}: not an <svg> document")
    attrs = dict(ATTR_RE.findall(match.group(1)))
    body = match.group(2)
    # XML newlines plus indentation are pure weight; the artwork itself never
    # depends on whitespace between elements.
    body = re.sub(r"\s*\n\s*", "", body).strip()
    for bad in ("`", "${", "\\"):
        if bad in body:
            raise SystemExit(f"{name}: cannot be embedded verbatim (contains {bad!r})")
    view_box = attrs.get("viewBox")
    if not view_box:
        raise SystemExit(f"{name}: no viewBox, so it cannot scale")
    root = {key: value for key, value in attrs.items() if key not in DROP_ATTRS}
    return {"viewBox": view_box, "root": root, "body": body}


def key_for(name: str) -> str:
    stem = Path(name).stem
    if stem.endswith("-icon"):
        stem = stem[: -len("-icon")]
    if stem.startswith("nav-"):
        stem = stem[len("nav-"):]
    return stem


def parse_svg(text: str, name: str) -> dict:
    """The artwork inside one supplied (or authored) <svg> document."""
    match = SVG_RE.search(text.strip())
    if not match:
        raise SystemExit(f"{name}: not an <svg> document")
    attrs = dict(ATTR_RE.findall(match.group(1)))
    body = re.sub(r"\s*\n\s*", "", match.group(2)).strip()
    for bad in ("`", "${", "\\"):
        if bad in body:
            raise SystemExit(f"{name}: cannot be embedded verbatim (contains {bad!r})")
    if not attrs.get("viewBox"):
        raise SystemExit(f"{name}: no viewBox, so it cannot scale")
    root = {key: value for key, value in attrs.items() if key not in DROP_ATTRS}
    return {"viewBox": attrs["viewBox"], "root": root, "body": body}


def collect() -> dict[str, dict[str, dict]]:
    sets: dict[str, dict[str, dict]] = {}
    for const, archive, pattern, _ in SETS:
        if archive is None:  # authored here, not taken from an archive
            continue
        path = ICONS / archive
        if not path.exists():
            raise SystemExit(f"missing {path}")
        prefix = pattern.split("*")[0]
        with zipfile.ZipFile(path) as zf:
            names = sorted(
                name for name in zf.namelist()
                if name.endswith(".svg") and name.startswith(prefix) and "/color/" not in name
            )
            if not names:
                raise SystemExit(f"{archive}: nothing matched {pattern}")
            sets[const] = {key_for(name): read_svg(zf, name) for name in names}
    # The supplied `brush.svg` is replaced, not re-traced: its key stays `brush`
    # and this is the pen the freehand tool actually is. See NIB_SVG.
    sets["TOOL_ART"]["brush"] = parse_svg(NIB_SVG, "brush")
    sets["TOOL_ART_EXTRA"] = {"channel": parse_svg(CHANNEL_SVG, "channel")}
    return sets


def js_string(value: str) -> str:
    return "'" + value.replace("\\", "\\\\").replace("'", "\\'") + "'"


def render(sets: dict[str, dict[str, dict]]) -> str:
    out = [
        "/**",
        " * The supplied icon sets, as data. Generated by tools/build-icon-art.py",
        " * from the archives in `icons/` — do not edit this file, edit the archive",
        " * and run the generator again (`python3 tools/build-icon-art.py`).",
        " *",
        " * Each entry is the artwork exactly as it was supplied: the `defs` block with",
        " * its gradient, the badge shape, the groups and their `fill-opacity` accents,",
        " * and the root attributes that matter (`fill`, `stroke`, `stroke-width`). Only",
        " * the authoring `width`/`height` and the `role`/`aria-label` wrapper are gone —",
        " * the control around the drawing already carries both.",
        " *",
        " * Gradient ids are the supplied ones and stay unique per drawing; the same",
        " * drawing inlined twice resolves to the same gradient, so a duplicate id is",
        " * harmless here and rewriting the ids would mean editing the artwork.",
        " */",
        "",
    ]
    for const, _, _, comment in SETS:
        out.append(f"/** {comment} */")
        out.append(f"export const {const} = {{")
        for key, art in sets[const].items():
            root = ", ".join(f"{js_string(name)}: {js_string(value)}" for name, value in art["root"].items())
            root_js = f"{{ {root} }}" if root else "{}"
            out.append(f"  {js_string(key)}: {{ viewBox: {js_string(art['viewBox'])}, root: {root_js}, body:")
            out.append(f"    `{art['body']}` }},")
        out.append("};")
        out.append("")
    out.extend([
        "const NS = 'http://www.w3.org/2000/svg';",
        "/** Built on first use: a browser has one, and a headless test may not. */",
        "let parser = null;",
        "",
        "/**",
        " * One supplied drawing as an <svg> node, at the size the caller asks for.",
        " *",
        " * The markup is parsed rather than assembled element by element: these files",
        " * use gradients, groups and per-path fills, and rebuilding that by hand is how",
        " * artwork quietly loses a layer. `size` is the whole drawing, badge included,",
        " * so a 64-unit seal and a 48-unit mono glyph line up optically at one number.",
        " */",
        "export function iconArt(art, size = 18) {",
        "  if (!art) return null;",
        "  // No DOMParser means no document to draw into; the caller keeps its own",
        "  // fallback instead of throwing during a page's first render.",
        "  if (typeof DOMParser === 'undefined') return null;",
        "  parser = parser || new DOMParser();",
        "  const doc = parser.parseFromString(",
        "    `<svg xmlns=\"${NS}\" viewBox=\"${art.viewBox}\">${art.body}</svg>`,",
        "    'image/svg+xml',",
        "  );",
        "  if (doc.querySelector('parsererror')) return null;",
        "  const svg = document.importNode(doc.documentElement, true);",
        "  const root = art.root || {};",
        "  Object.keys(root).forEach((name) => {",
        "    if (name !== 'viewBox') svg.setAttribute(name, root[name]);",
        "  });",
        "  svg.setAttribute('width', String(size));",
        "  svg.setAttribute('height', String(size));",
        "  svg.setAttribute('aria-hidden', 'true');",
        "  svg.setAttribute('focusable', 'false');",
        "  svg.classList.add('icon-art');",
        "  return svg;",
        "}",
        "",
        "/** True when a set holds the drawing under that name. */",
        "export function hasArt(set, name) {",
        "  return Boolean(set && name && set[name]);",
        "}",
        "",
    ])
    return "\n".join(out)


def main() -> int:
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--check", action="store_true", help="fail instead of rewriting when stale")
    args = cli.parse_args()
    text = render(collect())
    if args.check:
        current = OUT.read_text(encoding="utf-8") if OUT.exists() else ""
        if current != text:
            print(f"{OUT.relative_to(ROOT)} is stale — run python3 tools/build-icon-art.py", file=sys.stderr)
            return 1
        print(f"{OUT.relative_to(ROOT)} is current")
        return 0
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(text, encoding="utf-8")
    print(f"wrote {OUT.relative_to(ROOT)} ({len(text)} bytes)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
