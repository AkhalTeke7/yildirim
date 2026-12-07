#!/usr/bin/env python3
"""The supplied icons are used as supplied — in every place each one belongs.

Three archives arrived in `icons/` and they are the artwork, not a reference:
`toolbar-icons.zip` (eight seals for the chart's action strip), `sidebar-icons.zip`
(thirteen seals for the destinations) and `drawing-icons.zip` (sixteen mono
glyphs for the drawing tools). `tools/build-icon-art.py` copies them into
`js/icon-art.js` byte for byte, and this guard exists so the copy stays a copy
and the wiring stays complete:

  * the generated module is current (re-run the generator and compare);
  * all thirty-seven drawings are there, and the drawing set's sixteen mono
    glyphs are a one-to-one pairing with the sixteen tools the chart offers —
    a tool that falls back to a Classic line in a document that is meant to wear
    the mono set is exactly the kind of half-done change this catches;
  * the mono set is `currentColor`, so it is one drawing in Classic and in
    Bento's card instead of two;
  * only Bento's action strip wears the coloured seals: `chartBarIcon` must hand
    Classic its own line glyph, because Classic's toolbar is not being changed;
  * every destination that has a supplied seal uses it (sidebar, drawer, bottom
    bar, command menu), and no destination asks for one that does not exist.

Run: python3 tools/tests/check-icon-art.py
"""
from __future__ import annotations

import re
import zipfile
import shutil
import subprocess
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
ART_JS = ROOT / "app/src/main/assets/remote/js/icon-art.js"
UI_JS = ROOT / "app/src/main/assets/remote/js/ui.js"
CHART_JS = ROOT / "app/src/main/assets/remote/js/chart.js"
MARKETS_JS = ROOT / "app/src/main/assets/remote/js/views/markets.js"
ICONS_JS = ROOT / "app/src/main/assets/remote/js/bento/icons.js"
APP_JS = ROOT / "app/src/main/assets/remote/js/bento/app.js"
DESKTOP_JS = ROOT / "app/src/main/assets/remote/js/bento/desktop.js"
KIT_JS = ROOT / "app/src/main/assets/remote/js/bento/kit.js"
FLOWS_JS = ROOT / "app/src/main/assets/remote/js/bento/flows.js"
BENTO_CSS = ROOT / "app/src/main/assets/remote/styles/bento.css"
NAV_BUILD = ROOT / "tools/build-bento-nav-art.py"
NAV_KT = ROOT / "app/src/main/java/com/pricealert/dossier/ui/bento/BentoNavSeals.kt"
DESIGN_KT = ROOT / "app/src/main/java/com/pricealert/dossier/ui/bento/BentoDesign.kt"
DRAWABLES = ROOT / "app/src/main/res/drawable"
BUILD = ROOT / "tools/build-icon-art.py"
ICONS = ROOT / "icons"

FAILS: list[str] = []


def read(path: Path) -> str:
    if not path.exists():
        FAILS.append(f"{path.relative_to(ROOT)} is missing")
        return ""
    return path.read_text(encoding="utf-8")


def check(condition: bool, problem: str) -> None:
    if not condition:
        FAILS.append(problem)


def archive_names(archive: str, prefix: str = "", skip: str | None = None) -> list[str]:
    with zipfile.ZipFile(ICONS / archive) as zf:
        return sorted(
            name for name in zf.namelist()
            if name.endswith(".svg") and name.startswith(prefix) and (skip is None or skip not in name)
        )


def block(text: str, name: str) -> str:
    """The object literal assigned to `export const NAME = { … };`."""
    match = re.search(rf"export const {name} = \{{(.*?)\n\}};", text, re.S)
    if not match:
        FAILS.append(f"icon-art.js must export `{name}`")
        return ""
    return match.group(1)


def keys(object_block: str) -> list[str]:
    return re.findall(r"^  '([^']+)': \{", object_block, re.M)


def entry(object_block: str, name: str) -> str:
    """One drawing's source, from its key to the next one."""
    match = re.search(rf"^  '{re.escape(name)}': \{{(.*?)(?=\n  '|\Z)", object_block, re.S | re.M)
    return match.group(0) if match else ""


# ------------------------------------------------------- the generator is current
done = subprocess.run([sys.executable, str(BUILD), "--check"], capture_output=True, text=True, cwd=ROOT)
check(done.returncode == 0,
      "icon-art.js is stale — the icons in `icons/` changed: run python3 tools/build-icon-art.py\n"
      + (done.stdout + done.stderr).strip())

art = read(ART_JS)
bar = block(art, "BAR_ART")
nav = block(art, "NAV_ART")
tool = block(art, "TOOL_ART")
extra = block(art, "TOOL_ART_EXTRA")

# --------------------------------------------------------------- every drawing
check(len(keys(bar)) == len(archive_names("toolbar-icons.zip")) == 8,
      "the strip set is the eight supplied seals")
check(len(keys(nav)) == len(archive_names("sidebar-icons.zip")) == 13,
      "the navigation set is the thirteen supplied seals")
mono = archive_names("drawing-icons.zip", skip="/color/")
check(len(keys(tool)) == len(mono) == 16, "the drawing set is the sixteen supplied mono glyphs")
check(len(keys(bar)) + len(keys(nav)) + len(keys(tool)) == 37, "37 supplied drawings, nothing dropped and nothing invented")
check(keys(extra) == ["channel"],
      "the only authored drawing is the parallel channel — the set's one gap, not a second icon set")
check("gradientUnits=\\\"userSpaceOnUse\\\"" in art or "gradientUnits=\"userSpaceOnUse\"" in art,
      "the supplied seals keep their gradients")
check("stop-color" in art, "the supplied gradient stops survive the copy")
check('fill-opacity' in art or "fill-opacity" in art,
      "the mono glyphs keep the 25 % accent shape that makes them read as solid")
# The colour drawings are deliberately not shipped; the chart wants the mono set.
check("g-draw" not in art, "the coloured drawing badges are not part of the mono tool set")
check("export const TOOL_ART_EXTRA = {" in art,
      "the channel is authored on the set's grid, next to the supplied drawings")

# ------------------------------------------------- the mono set is one drawing
for name in keys(tool) + keys(extra):
    source = entry(tool, name) or entry(extra, name)
    check(source != "", f"tool glyph '{name}' is unreadable")
    check("'stroke': 'currentColor'" in source,
          f"tool glyph '{name}' must stroke currentColor so Classic and Bento share one drawing")
    check("'stroke-width': '3.4'" in source, f"tool glyph '{name}' keeps the set's 3.4 stroke")
    check("'stroke-linecap': 'round'" in source, f"tool glyph '{name}' keeps the set's round caps")
    check("viewBox: '8 8 48 48'" in source, f"tool glyph '{name}' keeps the set's 48-unit box")
check(entry(extra, "channel").count('fill-opacity') == 1,
      "the authored channel keeps the family's 25 % accent shape")

# ------------------------------------- sixteen tools, sixteen glyphs, one each
chart = read(CHART_JS)
wiring = re.search(r"const TOOL_ART_NAMES = \{(.*?)\n\};", read(UI_JS), re.S)
check(wiring is not None, "ui.js must map the chart's tool names onto the mono set (`TOOL_ART_NAMES`)")
pairs = re.findall(r"(\w+):\s*'([\w-]+)'", wiring.group(1)) if wiring else []
mapped = dict(pairs)
check(len(mapped) == 16, f"all sixteen tools need a glyph, found {len(mapped)}")
check(len(set(mapped.values())) == len(mapped), "two tools must not share one drawing")
available = set(keys(tool)) | set(keys(extra))
check(set(mapped.values()) <= available,
      f"the tools ask for drawings that do not exist: {sorted(set(mapped.values()) - available)}")
check(set(keys(tool)) - set(mapped.values()) == {"expand"},
      "the mono set's one spare is `expand` (chrome, not a tool): "
      f"unused {sorted(set(keys(tool)) - set(mapped.values()))}")
tools_offered = re.findall(r"\{ id: '([\w]+)', label: '[^']+', icon: '([\w]+)'", chart)
check(len(tools_offered) == 16, f"chart.js offers sixteen tools, found {len(tools_offered)}")
for tool_id, icon_name in tools_offered:
    check(icon_name in mapped, f"tool '{tool_id}' asks for '{icon_name}', which has no supplied glyph")

check('export function toolIcon(name, size = 18) {' in read(UI_JS),
      "the tools must be drawn by one function (`toolIcon`)")
markets = read(MARKETS_JS)
check("toolIcon(entry.icon, 18)" in markets, "the pinned palette must wear the mono set")
check("toolIcon(tools[0].icon, 18)" in markets, "the rail's family buttons must wear the mono set")
check("toolIcon(entry.icon, 17)" in markets, "the tool flyout must wear the mono set")
check(not re.search(r"[^l]icon\((?:entry|tools\[0\])\.icon", markets),
      "no tool icon may still be drawn by the Classic line set")

# ------------------------------------------ the strip: Bento seals, Classic lines
ui = read(UI_JS)
check('const BAR_ART_NAMES = {' in ui, "ui.js must map the strip's controls onto the supplied seals")
check("if (isBentoDocument()) return iconArt(BAR_ART[BAR_ART_NAMES[name]], size) || classicIcon(name, size);" in ui,
      "chartBarIcon must wear the seal in Bento and fall back to Classic's line")
check("  return classicIcon(name, size);\n}" in ui.split("export function chartBarIcon", 1)[-1],
      "Classic's action strip keeps the glyphs it was designed with")
strip = re.search(r"const BAR_ART_NAMES = \{(.*?)\n\};", ui, re.S)
strip_keys = dict(re.findall(r"(\w+):\s*'([\w-]+)'", strip.group(1))) if strip else {}
check(set(strip_keys.values()) <= set(keys(bar)),
      "the strip must ask only for supplied seals: "
      f"{sorted(set(strip_keys.values()) - set(keys(bar)))} are not in the archive")
for control in ("'sliders'", "'function'", "'columns'", "'expand'", "'rewind'", "'image'", "'alert'", "'refresh'"):
    check(control.strip("'") in strip_keys, f"strip control {control} has no supplied seal")
check("iconFactory: chartBarIcon" in markets, "the chart's action buttons must use the strip mapping")
check(markets.count("iconFactory: chartBarIcon") == 4,
      "the three labelled strip buttons and iconButton must all use the strip mapping")
check("const iconButton = (name, options = {}) => sharedIconButton(name, { ...options, iconFactory: chartBarIcon });" in markets,
      "the icon button factory is the strip's drawing, and unknown names still fall back to Classic")

# ------------------------------------------------- the destinations and their seals
app = read(APP_JS)
routes = re.findall(r"\{ (?:menu: false, )?id: '([\w-]+)', [^}]*art: '([\w-]+)'\s*\}", app)
route_arts = {route_id: art_key for route_id, art_key in routes}
check(len(route_arts) == 13, f"the thirteen destinations carry a supplied seal, found {len(route_arts)}")
check(set(route_arts.values()) == set(keys(nav)),
      "every supplied navigation seal must be used, and only supplied ones")
check(set(route_arts.values()) <= set(keys(nav)), "no destination may ask for a seal the set does not have")
check("icon(route.icon, 30, { seal: route.art })" in app, "the drawer must draw the destination's seal")
check("art: 'ai-console'" in app, "the AI console destination wears the supplied AI seal")
check("ICON_BY_ID" not in app, "the drawer now reads the route itself; the icon table is dead weight")
desktop = read(DESKTOP_JS)
check("art: route.art" in desktop, "the desktop sidebar must draw the destination's seal")
check("icon(route.icon, 24, { ...(route.id === 'checklist' ? { tone: 'mi' } : {}), seal: route.art })" in desktop,
      "the desktop sidebar keeps its checklist tint and adds the seal")
check("icon: route.icon, art: route.art" in desktop, "the command menu must draw the same seals")
kit = read(KIT_JS)
check("art: 'markets'" in kit and "art: 'ai-console'" in kit,
      "the bottom bar's four destinations must wear their seals")
check("icon(tab.icon, 19, { seal: tab.art })" in kit, "the bottom bar must draw the seal at its own size")
icons_js = read(ICONS_JS)
check("const supplied = iconArt(NAV_ART[seal], size);" in icons_js,
      "Bento's icon kit must hand a named seal straight to the drawing, before any badge")
check(icons_js.index("if (seal)") < icons_js.index("return iconBadge"),
      "a supplied seal must never be wrapped in the kit's own badge")

# ---------------------------------------- the same seals, on the handset
done = subprocess.run([sys.executable, str(NAV_BUILD), "--check"],
                      capture_output=True, text=True, cwd=ROOT)
check(done.returncode == 0,
      "the destination seals are stale — run python3 tools/build-bento-nav-art.py\n"
      + (done.stdout + done.stderr).strip())

seals = sorted(path.stem.replace("ic_nav_", "") for path in DRAWABLES.glob("ic_nav_*.xml"))
check(len(seals) == 13, f"thirteen destination drawables, found {len(seals)}")
seal_sources = {}
with zipfile.ZipFile(ROOT / "icons/sidebar-icons.zip") as archive:
    for name in archive.namelist():
        if name.startswith("nav-") and name.endswith(".svg"):
            seal_sources[name[:-4]] = archive.read(name).decode("utf-8")
check(len(seal_sources) == 13, f"the archive holds thirteen destination seals, found {len(seal_sources)}")
for path in sorted(DRAWABLES.glob("ic_nav_*.xml")):
    xml = path.read_text(encoding="utf-8")
    key = "nav-" + path.stem.replace("ic_nav_", "").replace("ai_console", "ai-console")
    svg = seal_sources.get(key, "")
    check(bool(svg), f"{path.name}: no supplied seal named {key}")
    check('<aapt:attr name="android:fillColor">' in xml and "<gradient" in xml,
          f"{path.name}: the supplied badge is a gradient and the drawable must keep it")
    # A drawable has no <defs>: every gradient the seal paints with — as a fill,
    # as a stroke, or inherited from a group — must be inlined on the paths that
    # use it, stops and all. `nav-news` and `nav-feedback` stroke their badge
    # with the same gradient to give the outline its thickness.
    check("url(#" not in xml, f"{path.name}: a url(#…) paint cannot survive into a drawable")
    check(xml.count("<aapt:attr") == xml.count("</aapt:attr>"),
          f"{path.name}: unbalanced aapt gradient")
    for reference in set(re.findall(r"url\(#([\w-]+)\)", svg)):
        stops = re.search(rf'id="{re.escape(reference)}"[^>]*>(.*?)</linearGradient>', svg, re.S)
        check(bool(stops), f"{path.name}: {reference} is referenced but not defined")
        for colour in re.findall(r'stop-color="(#[0-9A-Fa-f]{6})"', stops.group(1) if stops else ""):
            check(f"#FF{colour[1:].upper()}" in xml,
                  f"{path.name}: the gradient's {colour} stop was lost")
    check(xml.count('<aapt:attr name="android:strokeColor">') == svg.count('stroke="url('),
          f"{path.name}: a gradient stroke must survive as a gradient stroke")
    check('android:strokeColor="#FF1A1426"' in xml,
          f"{path.name}: the mark is printed in the sheet's deep ink")
    check('android:viewportWidth="64"' in xml, f"{path.name}: the set's own 64-unit box")

nav_kt = read(NAV_KT)
rows = re.findall(r'"(\w+)" to R\.drawable\.ic_nav_(\w+)', nav_kt)
mapped_nav = dict(rows)
check(len(rows) == len(mapped_nav) == 13, f"the phone's table holds thirteen seals, found {len(rows)}")
check(set(mapped_nav.values()) == set(seals), "every drawable must be in the table, and only drawables")
check("painterResource(drawable)" in nav_kt and "colorFilter" not in nav_kt,
      "a supplied seal is painted as drawn — tinting it would be a second artwork")
design = read(DESIGN_KT)
routes = re.findall(r'BentoRoute\("([\w-]+)", "[^"]*", "[^"]*", "[^"]*", "[\w]+"(, menu = false)?\)', design)
menu_routes = {route_id for route_id, hidden in routes if not hidden}
check(len(menu_routes) == len(mapped_nav), f"the drawer lists {len(menu_routes)} destinations, the table {len(mapped_nav)}")
check(menu_routes <= set(mapped_nav), f"destinations without a seal: {sorted(menu_routes - set(mapped_nav))}")
check("if (hasNavSeal(route.id)) {\n                                            BentoNavSeal(route.id, size = 30.dp)" in design,
      "the drawer must draw the destination's own seal")
check("if (hasNavSeal(tab.id)) {" in design and "BentoNavSeal(tab.id," in design,
      "the bottom bar must draw the same seals")
tabs = re.findall(r'BentoRoute\("([\w-]+)", "[^"]*", "", "", "[\w]+"\)', design)
check(tabs and set(tabs) <= set(mapped_nav), f"a bottom-bar tab has no seal: {sorted(set(tabs) - set(mapped_nav))}")

# ---------------------------------- the send sheet wears the phone's badge
flows = read(FLOWS_JS)
check("const sendBadge = (glyph) => icon(glyph, 34, { tone: 'quiet' });" in flows,
      "the send sheet's cards wear the handset's badge, at the phone's own size")
check("shape: 'flower'" not in flows,
      "the silhouette belongs to the drawing; forcing one shape would be a different set")
check(flows.count("sendBadge(glyph)") == 1,
      "the capture card builder uses its local badge helper")
check(flows.count("icon(glyph, 34, { tone: 'quiet' })") == 2,
      "capture and manual-trade card builders render the same flower badge")
check("icon(glyph, 22, { bare: true })" not in flows,
      "the bare glyph on a rounded square is the drawing this replaced")
css = read(BENTO_CSS)
check(".b-send-card__badge .b-icon-badge { --i-badge-fill: #f4f6ff; --i-badge-ink: #2d2350; }" in css,
      "the badge's flower pair is the phone's, fixed rather than themed")
check(".b-send-card--ink .b-send-card__badge .b-icon-badge { --i-badge-fill: #101014; --i-badge-ink: #c9f53a; }" in css.replace("\n", " "),
      "the dark cards invert the pair exactly as the handset does")

# ------------------------------------------------------------------ execution
node = shutil.which("node")
if node:
    available = subprocess.run([node, "-e", "require.resolve('jsdom')"], capture_output=True, cwd=ROOT)
    if available.returncode == 0:
        done = subprocess.run([node, "tools/tests/icon-art.mjs"],
                              capture_output=True, text=True, timeout=300, cwd=ROOT)
        check(done.returncode == 0 and "the supplied sets are wired" in done.stdout,
              "icon-art.mjs failed:\n" + (done.stdout + done.stderr).strip())
    else:
        print("note: jsdom is not installed, so the rendering test was skipped "
              "(npm install --no-save --package-lock=false jsdom@24)")
else:
    print("note: node is not installed, so the rendering test was skipped")

# ---------------------------------------------------------------- report
if FAILS:
    print(f"{len(FAILS)} problem(s):")
    for problem in FAILS:
        print(f"  {problem}")
    sys.exit(1)
print("OK — the supplied sets are used as supplied: 8 seals on Bento's action strip, "
      "16 mono glyphs on the drawing tools of both documents (the channel drawn on the "
      "set's own grid, its one gap), 13 seals on the destinations of both faces, and the "
      "send sheet's cards wearing the handset's badge")
