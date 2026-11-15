#!/usr/bin/env python3
"""The app icon is the approved sheet's, everywhere, and it is one artwork.

Screen 11 of the design bundle ("App icon") replaces the old bolt-on-white: the
original's heavy rounded bolt keeps the app recognisable, and the Bento scalloped
flower, the lime and the soft lower edge dress it as the kit's badge. Variant A
(the badge) is the mark inside the app and the web icons; variant B (the Night
squircle) is the launcher and the iOS touch icon.

That only holds if the four copies of the artwork agree — the browser module, the
phone composable, the launcher vector and the standalone SVG — so this guard
compares their path data, their tones and their transforms, then checks the files
that ship them:

  * favicons and the PWA icon are the A mark at the right sizes (read from the
    PNG header, so the guard needs nothing installed);
  * the iOS touch icon is the opaque Night squircle (iOS masks its own corners);
  * the Android icon is an adaptive vector pair — Night gradient background, B
    foreground scaled into the 66dp safe zone — with no legacy bitmap left over
    (minSdk is 26, so every launcher reads the vector);
  * both HTML documents ask for the SVG favicon as well as the PNGs;
  * the brand sites on both sides wear the icon, not a flower.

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


# ------------------------------------------------- the four copies of the artwork
web = read(remote / "js/bento/app-icon.js")
phone = read(main / "java/com/pricealert/dossier/ui/bento/BentoDesign.kt")
launcher = read(res / "drawable/ic_app_adaptive_foreground.xml")
svg = read(remote / "images/app-icon.svg")

for name, text in [("js/bento/app-icon.js", web), ("BentoDesign.kt", phone),
                   ("ic_app_adaptive_foreground.xml", launcher), ("app-icon.svg", svg)]:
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
launcher_tones = launcher.lower()
for colour in ("#c8f43c", "#221b30", "#c2563a"):
    assert colour in launcher_tones, f"the launcher is not B · Night: missing {colour}"
assert ".26" in web and "0.26f" in phone, "the bolt's shadow is 26 % on both sides"
assert 'fillalpha="0.7"' in launcher.lower(), "B · Night prints its rust shadow at 70 %"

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

for doc in ("bento.html", "index.html"):
    html = read(remote / doc)
    assert 'type="image/svg+xml" href="/images/app-icon.svg"' in html, (
        f"{doc} does not offer the vector favicon"
    )
    for asset in ("favicon-32.png", "favicon-192.png", "apple-touch-icon.png"):
        assert f"/images/{asset}" in html, f"{doc} lost {asset}"

# --------------------------------------------------------------- adaptive icon
background = ET.parse(res / "drawable/ic_launcher_background.xml").getroot()
gradient = background.find("gradient")
assert gradient is not None, "the launcher background is the Night wash, not a flat colour"
assert gradient.get(ns + "startColor").lower() == "#241c33"
assert gradient.get(ns + "endColor").lower() == "#0f0b16"
assert gradient.get(ns + "angle") == "315", "the wash runs corner to corner, as the sheet's does"

foreground = ET.parse(res / "drawable/ic_app_adaptive_foreground.xml").getroot()
assert foreground.tag == "vector", "the launcher foreground is vector artwork"
assert foreground.find(f".//bitmap") is None, "no bitmap belongs in the launcher foreground"
outer = foreground.find("group")
assert outer is not None, "the artwork is scaled as a group"
scale = float(outer.get(ns + "scaleX"))
translate = float(outer.get(ns + "translateX"))
assert abs(scale - 66 / 420) < 1e-6, f"the mark must fit the 66dp safe zone, got {scale}"
assert abs(translate - (54 - 256 * scale)) < 1e-6, "the mark sits centred in the safe zone"
assert float(outer.get(ns + "scaleY")) == scale
assert float(outer.get(ns + "translateY")) == translate

for name in ("ic_launcher", "ic_launcher_round"):
    adaptive = ET.parse(res / f"mipmap-anydpi-v26/{name}.xml").getroot()
    assert adaptive.find("background").get(ns + "drawable") == "@drawable/ic_launcher_background"
    assert adaptive.find("foreground").get(ns + "drawable") == "@drawable/ic_app_adaptive_foreground"

gradle = read(root / "app/build.gradle.kts")
min_sdk = int(re.search(r"minSdk\s*=\s*(\d+)", gradle).group(1))
assert min_sdk >= 26, f"minSdk {min_sdk} would need legacy launcher bitmaps"
legacy = list(res.glob("drawable-*dpi/ic_app_launcher_art.png"))
assert not legacy, f"the adaptive vector replaced these bitmaps: {[p.name for p in legacy]}"
assert not list(res.glob("mipmap-*dpi")), "an adaptive icon needs no density mipmaps"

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

print("OK — one app icon from the sheet: A · Badge inside the app and in the favicons, "
      "B · Night on the launcher, the same path data on the web, the phone and the vector")
