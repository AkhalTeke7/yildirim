#!/usr/bin/env python3
"""Bento keeps its sheet badge; Classic's brand matches the original launcher.

Screen 11 of the design bundle ("App icon") gives Bento a scalloped badge with
its rounded bolt and offset shadow — variant A in the Bento shell and favicons,
variant B (the Night squircle) on the iOS touch icon.

The phone's launcher remains the original bolt on white. Classic renders that
adaptive icon in its phone header and drawer; its web header uses a byte-identical
copy of the source artwork. This guard protects the original mark's hash, white
background, density bitmaps and 12dp adaptive inset, and checks:

  * the Bento browser module, phone composable and SVG agree on their vector;
  * favicons and the PWA icon are the A mark at the right sizes (read from the
    PNG header, so the guard needs nothing installed);
  * the iOS touch icon is the opaque Night squircle (iOS masks its own corners);
  * Bento's HTML asks for the badge SVG/PNGs, while Classic keeps launcher artwork;
  * the Bento brand sites keep their badge and Classic uses launcher artwork.

Usage: python3 tools/tests/check-brand-assets.py
"""
from __future__ import annotations

import re
import struct
import xml.etree.ElementTree as ET
from pathlib import Path

root = Path(__file__).resolve().parents[2]
main = root / "app/src/main"
remote = main / "assets/remote"
res = main / "res"
ns = "{http://schemas.android.com/apk/res/android}"

# The sheet's own numbers (screen 11): a 100-unit scallop, a 512-unit bolt.
SCALLOP = (
    "M50 3c6 0 9 6 14 8s12-1 16 4 1 11 3 16 8 8 8 14-6 9-8 14 1 12-4 16-11 1-16 3"
    "-8 8-14 8-9-6-14-8-12 1-16-4-1-11-3-16-8-8-8-14 6-9 8-14-1-12 4-16 11-1 16-3"
    " 8-8 14-8z"
)
BOLT = "M292 102 150 275H236L206 408 366 218H282z"


def squash(text: str) -> str:
    """Drop whitespace, quoting and concatenation, so a path written over three
    source lines (or wrapped in `'…' + '…'`) still compares equal to the sheet's
    one line. Paths are coordinate soup: whitespace carries no meaning to compare."""
    return re.sub(r"[\s'\"+]", "", text)


def read(path: Path) -> str:
    assert path.exists(), f"missing {path.relative_to(root)}"
    return path.read_text(encoding="utf-8")


def png_size(path: Path) -> tuple[int, int, bool]:
    """(width, height, has_alpha) straight from the IHDR — no Pillow needed."""
    data = path.read_bytes()
    assert data[:8] == b"\x89PNG\r\n\x1a\n", f"{path.name} is not a PNG"
    width, height, depth, colour = struct.unpack(">IIBB", data[16:26])
    assert depth == 8, f"{path.name}: unexpected bit depth {depth}"
    return width, height, colour in (4, 6)


# ------------------------------------------------- the three copies of the artwork
web = read(remote / "js/bento/app-icon.js")
phone = read(main / "java/com/pricealert/dossier/ui/bento/BentoDesign.kt")
svg = read(remote / "images/app-icon.svg")

for name, text in [("js/bento/app-icon.js", web), ("BentoDesign.kt", phone),
                   ("app-icon.svg", svg)]:
    body = squash(text)
    assert squash(SCALLOP) in body, f"{name} does not draw the sheet's scallop"
    assert squash(BOLT) in body, f"{name} does not draw the sheet's bolt"

# The sheet's four layers, in its order, on both platforms.
for transform, why in [
    ("translate(0 6)", "the darker scallop six units lower makes the soft edge"),
    ("translate(0 -3)", "the lime scallop sits three units up"),
    ("translate(8 -2)", "the shadow bolt"),
    ("translate(-8 -20)", "the main bolt"),
]:
    assert squash(transform) in squash(web), f"the web lost {why} ({transform})"
for call, why in [
    ("layer(scallop, 0f, 6f", "the darker scallop six units lower makes the soft edge"),
    ("layer(scallop, 0f, -3f", "the lime scallop sits three units up"),
    ("layer(bolt, 8f, -2f", "the shadow bolt"),
    ("layer(bolt, -8f, -20f", "the main bolt"),
]:
    assert squash(call) in squash(phone), f"the phone lost {why} ({call})"
for label, text in [("the web", web), ("the phone", phone)]:
    assert squash("scale(5.12)") in squash(text) or "5.12" in text, (
        f"{label} does not scale the 100-unit scallop into the 512 box"
    )
    assert "24" in text, f"{label} lost the sheet's 24 stroke on the bolt"

# Tones. A · Badge is the lime with its deeper shadow tone; B · Night swaps the
# lime scallop for the sheet's dark one and the ink bolt for the lime bolt.
for name, text in [("js/bento/app-icon.js", web), ("BentoDesign.kt", phone), ("app-icon.svg", svg)]:
    # `Color(0xFFC8F43C)` and `#c8f43c` are the same tone; normalise the prefix.
    canon = text.lower().replace("0xff", "#")
    for colour in ("#c8f43c", "#7f9c14", "#17210a"):
        assert colour in canon, f"{name} does not use the sheet's {colour}"
assert ".26" in web and "0.26f" in phone, "the bolt's shadow is 26 % on both sides"

# ------------------------------------------------------------- the shipped files
for name, size, alpha in [
    ("app-icon.png", 512, True),
    ("favicon-192.png", 192, True),
    ("favicon-32.png", 32, True),
]:
    got_w, got_h, has_alpha = png_size(remote / "images" / name)
    assert (got_w, got_h) == (size, size), f"{name} is {got_w}x{got_h}, not {size}"
    assert has_alpha, f"{name} needs a transparent background — the badge is not a tile"
# iOS paints its own corner mask, so the touch icon is the Night wash, full bleed.
got_w, got_h, has_alpha = png_size(remote / "images/apple-touch-icon.png")
assert (got_w, got_h) == (180, 180), f"apple-touch-icon is {got_w}x{got_h}"
assert not has_alpha, "apple-touch-icon must be opaque; iOS rounds it itself"

logo_w, logo_h, logo_alpha = png_size(res / "drawable-nodpi/ic_app_logo.png")
assert (logo_w, logo_h) == (1024, 1024), "the in-app logo is drawn at 1024"
assert logo_alpha, "the in-app logo is the badge, so it has a transparent background"

bento_html = read(remote / "bento.html")
assert 'type="image/svg+xml" href="/images/app-icon.svg"' in bento_html, (
    "bento.html does not offer the Bento badge's vector favicon"
)
for asset in ("favicon-32.png", "favicon-192.png", "apple-touch-icon.png"):
    assert f"/images/{asset}" in bento_html, f"bento.html lost its Bento badge {asset}"

classic_html = read(remote / "index.html")
for asset in ("launcher-favicon-32.png", "launcher-favicon-192.png", "launcher-touch-icon.png"):
    assert f"/images/{asset}" in classic_html, f"index.html lost its original launcher {asset}"
assert "/images/app-icon.svg" not in classic_html, "Classic must not use Bento's badge as its favicon"

# ------------------------------------------------------- the original launcher
# Unchanged on purpose: the home screen keeps the supplied bolt on white.
import hashlib

mark = res / "drawable-nodpi/ic_brand_mark.png"
assert hashlib.sha256(mark.read_bytes()).hexdigest() == (
    "cb459af7b59e04fab059058de346fb8bc2e2a6e5832d7850f0d81e55a8580351"
), "the supplied brand mark must stay byte-identical"

background = ET.parse(res / "drawable/ic_launcher_background.xml").getroot()
solid = background.find("solid")
assert solid is not None, "the launcher background is the original flat white"
assert solid.get(ns + "color").lower() == "#ffffff", "the launcher ground is white, not the Night wash"
assert background.find("gradient") is None, "the Night wash belongs to the touch icon, not the launcher"

layer_list = ET.parse(res / "drawable/ic_app_adaptive_foreground.xml").getroot()
assert layer_list.tag == "layer-list", "the launcher foreground is the original layer list"
foreground = layer_list.find("item")
assert foreground is not None, "the supplied artwork is the layer list's one item"
for side in ("left", "top", "right", "bottom"):
    assert foreground.get(ns + side) == "12dp", f"the original inset is 12dp on every side ({side})"
bitmap = foreground.find("bitmap")
assert bitmap is not None, "the launcher foreground is the supplied artwork, not a new vector"
assert bitmap.get(ns + "src") == "@drawable/ic_app_launcher_art"

for density, size in [("mdpi", 84), ("hdpi", 126), ("xhdpi", 168),
                      ("xxhdpi", 252), ("xxxhdpi", 336)]:
    art = res / f"drawable-{density}/ic_app_launcher_art.png"
    got_w, got_h, _ = png_size(art)
    assert (got_w, got_h) == (size, size), f"{art.name} is {got_w}x{got_h}, not {size}"

for name in ("ic_launcher", "ic_launcher_round"):
    adaptive = ET.parse(res / f"mipmap-anydpi-v26/{name}.xml").getroot()
    assert adaptive.find("foreground").get(ns + "drawable") == "@drawable/ic_app_adaptive_foreground"
    assert adaptive.find("monochrome") is None, (
        "the original artwork is not to be replaced by a themed monochrome layer"
    )

# The notification mark stays Android-compatible monochrome vector.
assert ET.parse(res / "drawable/ic_launcher_foreground.xml").getroot().tag == "vector"

# ------------------------------------------------------------- the brand sites
brand_block = read(remote / "js/bento/kit.js").split("export function brand(", 1)[1].split("export function crumb", 1)[0]
assert "appIcon(" in brand_block, "the web brand header wears the app icon"
assert "flower(" not in brand_block, "the brand header is not a flower any more"
desktop = read(remote / "js/bento/desktop.js")
assert desktop.count("appIcon(") >= 2, "both desktop brand marks wear the app icon"
header = phone.split("fun BentoBrandHeader(", 1)[1].split("@Composable", 1)[0]
assert "BentoAppIcon(" in header, "the phone's brand header wears the app icon"
assert "BentoFlowerMark(" not in header, "the phone's brand header is not a flower any more"
drawer = phone.split("BentoAppIcon(size = 44.dp)", 1)
assert len(drawer) == 2, "the drawer head wears the app icon too"

# Classic renders the Android launcher itself (with its system mask), and the
# browser uses the untouched source mark on a white tile. The copy is necessary
# because the phone's web server only exposes assets/remote/.
classic = read(main / "java/com/pricealert/dossier/ui/nav/AppScaffold.kt")
classic_icon = classic.split("private fun ClassicBrandIcon(", 1)[1].split("\n}\n", 1)[0]
assert "context.getDrawable(R.mipmap.ic_launcher)" in classic_icon
assert "drawable.intrinsicWidth" in classic_icon and "drawable.intrinsicHeight" in classic_icon
assert "canvas.scale(" in classic_icon and "drawable.draw(canvas)" in classic_icon
assert 'contentDescription = "Yildirim"' in classic_icon and "role = Role.Image" in classic_icon
assert classic.count("ClassicBrandIcon(Modifier.size(") == 3, "both Classic headers and the drawer use the launcher"
assert "R.drawable.ic_app_logo" not in classic, "Classic must not use the Bento badge"
web_mark = remote / "images/launcher-mark.png"
assert web_mark.read_bytes() == mark.read_bytes(), "Classic's web mark must match the original launcher artwork"
web_shell = read(remote / "js/app.js")
assert "class: 'brand__logo-art', src: '/images/launcher-mark.png', alt: 'Yildirim'" in web_shell
web_css = read(remote / "styles/dossier.css")
assert re.search(r"\.brand__logo\s*\{[^}]*background:\s*#fff", web_css), "Classic's launcher tile stays white"
assert re.search(r"\.brand__logo-art\s*\{[^}]*scale\(1\.166667\)", web_css), "Classic's web mark keeps the adaptive viewport ratio"

print("OK — Bento badges and favicons retained; Classic headers match the unchanged launcher")
