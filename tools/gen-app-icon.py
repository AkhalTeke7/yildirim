#!/usr/bin/env python3
"""Draws the app icon from the approved sheet (screen 11, "App icon").

The sheet prints the Yildirim bolt twice — kept from the original app icon, with
its offset shadow — over the Bento scalloped flower, in three dressings:

    A · Badge      lime scallop (a darker copy peeking at the bottom) + ink bolt
                   → the Bento mark, the favicons, the PWA icon
    B · Night      the Night gradient squircle, a dark scallop, the bolt in lime
                   with its rust shadow → the iOS touch icon
    C · Violet     the violet squircle and a bone bolt

Only A and B are shipped, but all three are drawn here so the geometry lives in
one place. Android's launcher stays the original adaptive bolt-on-white icon;
Classic's web header also receives a byte-identical copy of that original mark.

    python3 tools/gen-app-icon.py            # write every asset
    python3 tools/gen-app-icon.py --preview  # also write captures/app-icon.png

Requires Pillow (`pip install pillow`); nothing else in `tools/` does, so this is
a by-hand tool, not part of `tools/tests/run-guards.py`. Its output is committed,
and `tools/tests/check-brand-assets.py` holds the files and the same path data in
the web and Kotlin copies of the mark.
"""
from __future__ import annotations

import argparse
import math
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
REMOTE = ROOT / "app/src/main/assets/remote"
IMAGES = REMOTE / "images"
RES = ROOT / "app/src/main/res"
CAPTURES = ROOT / "captures"

# ---------------------------------------------------------------- the artwork
# Straight from the sheet: the scalloped flower is a 100-unit path, the bolt a
# 512-unit one. Both are used unmodified at every size — that is the whole point
# of the sheet being vector.
SCAL = ("M50 3c6 0 9 6 14 8s12-1 16 4 1 11 3 16 8 8 8 14-6 9-8 14 1 12-4 16-11 1-16 3"
        "-8 8-14 8-9-6-14-8-12 1-16-4-1-11-3-16-8-8-8-14 6-9 8-14-1-12 4-16 11-1 16-3"
        " 8-8 14-8z")
BOLT = "M292 102 150 275H236L206 408 366 218H282z"

LIME = "#c8f43c"
LIME_DEEP = "#7f9c14"
INK = "#17210a"
NIGHT_FROM, NIGHT_TO = "#241c33", "#0f0b16"
NIGHT_SCALLOP = "#221b30"
RUST = "#c2563a"
VIOLET_FROM, VIOLET_TO = "#5a45c9", "#2d2170"
GLOW = "#ffffff"                 # the sheet's faint glow on the violet squircle
BONE = "#f2eefc"
BOLT_STROKE = 24.0


# --------------------------------------------------------------- path flattening
def tokenize(d: str):
    out, buf = [], ""

    def flush():
        nonlocal buf
        if buf:
            out.append(float(buf))
            buf = ""

    for c in d:
        if c.isalpha():
            flush(); out.append(c)
        elif c in " ,\n\t":
            flush()
        elif c in "-+" and buf:
            flush(); buf = c
        elif c == "." and "." in buf:
            flush(); buf = "."
        else:
            buf += c
    flush()
    return out


def arc_points(x1, y1, rx, ry, phi, fa, fs, x2, y2, steps=24):
    if rx == 0 or ry == 0:
        return [(x2, y2)]
    phi = math.radians(phi)
    dx, dy = (x1 - x2) / 2, (y1 - y2) / 2
    x1p = math.cos(phi) * dx + math.sin(phi) * dy
    y1p = -math.sin(phi) * dx + math.cos(phi) * dy
    rx, ry = abs(rx), abs(ry)
    lam = x1p ** 2 / rx ** 2 + y1p ** 2 / ry ** 2
    if lam > 1:
        scale = math.sqrt(lam)
        rx, ry = rx * scale, ry * scale
    sign = -1 if fa == fs else 1
    num = rx ** 2 * ry ** 2 - rx ** 2 * y1p ** 2 - ry ** 2 * x1p ** 2
    den = rx ** 2 * y1p ** 2 + ry ** 2 * x1p ** 2
    co = sign * math.sqrt(max(0.0, num / den)) if den else 0.0
    cxp = co * rx * y1p / ry
    cyp = -co * ry * x1p / rx
    cx = math.cos(phi) * cxp - math.sin(phi) * cyp + (x1 + x2) / 2
    cy = math.sin(phi) * cxp + math.cos(phi) * cyp + (y1 + y2) / 2

    def angle(ux, uy, vx, vy):
        dot = ux * vx + uy * vy
        length = math.hypot(ux, uy) * math.hypot(vx, vy)
        a = math.acos(max(-1.0, min(1.0, dot / length))) if length else 0.0
        return -a if ux * vy - uy * vx < 0 else a

    t1 = angle(1, 0, (x1p - cxp) / rx, (y1p - cyp) / ry)
    dt = angle((x1p - cxp) / rx, (y1p - cyp) / ry, (-x1p - cxp) / rx, (-y1p - cyp) / ry)
    if not fs and dt > 0:
        dt -= 2 * math.pi
    elif fs and dt < 0:
        dt += 2 * math.pi
    return [(math.cos(phi) * rx * math.cos(t1 + dt * k / steps) - math.sin(phi) * ry * math.sin(t1 + dt * k / steps) + cx,
             math.sin(phi) * rx * math.cos(t1 + dt * k / steps) + math.cos(phi) * ry * math.sin(t1 + dt * k / steps) + cy)
            for k in range(1, steps + 1)]


def subpaths(d: str, steps=28):
    tokens = tokenize(d)
    i, cmd, cur, start = 0, None, (0.0, 0.0), (0.0, 0.0)
    points, out, previous = [], [], None
    while i < len(tokens):
        if isinstance(tokens[i], str):
            cmd = tokens[i]
            i += 1
        if cmd is None:
            break
        rel, letter = cmd.islower(), cmd.upper()

        def take(n):
            nonlocal i
            values = tokens[i:i + n]
            i += n
            return values

        if letter == "M":
            x, y = take(2)
            cur = (cur[0] + x, cur[1] + y) if rel else (x, y)
            start = cur
            if points:
                out.append(points)
            points = [cur]
            cmd = "l" if rel else "L"
        elif letter == "L":
            x, y = take(2)
            cur = (cur[0] + x, cur[1] + y) if rel else (x, y)
            points.append(cur)
        elif letter == "H":
            (x,) = take(1)
            cur = (cur[0] + x if rel else x, cur[1])
            points.append(cur)
        elif letter == "V":
            (y,) = take(1)
            cur = (cur[0], cur[1] + y if rel else y)
            points.append(cur)
        elif letter in "CS":
            if letter == "C":
                x1, y1, x2, y2, x, y = take(6)
                p1 = (cur[0] + x1, cur[1] + y1) if rel else (x1, y1)
                p2 = (cur[0] + x2, cur[1] + y2) if rel else (x2, y2)
            else:
                x2, y2, x, y = take(4)
                p2 = (cur[0] + x2, cur[1] + y2) if rel else (x2, y2)
                p1 = (2 * cur[0] - previous[0], 2 * cur[1] - previous[1]) if previous else cur
            end = (cur[0] + x, cur[1] + y) if rel else (x, y)
            for k in range(1, steps + 1):
                s, m = k / steps, 1 - k / steps
                points.append((m ** 3 * cur[0] + 3 * m * m * s * p1[0] + 3 * m * s * s * p2[0] + s ** 3 * end[0],
                               m ** 3 * cur[1] + 3 * m * m * s * p1[1] + 3 * m * s * s * p2[1] + s ** 3 * end[1]))
            previous, cur = p2, end
        elif letter in "QT":
            if letter == "Q":
                x1, y1, x, y = take(4)
                p1 = (cur[0] + x1, cur[1] + y1) if rel else (x1, y1)
            else:
                x, y = take(2)
                p1 = (2 * cur[0] - previous[0], 2 * cur[1] - previous[1]) if previous else cur
            end = (cur[0] + x, cur[1] + y) if rel else (x, y)
            for k in range(1, steps + 1):
                s, m = k / steps, 1 - k / steps
                points.append((m * m * cur[0] + 2 * m * s * p1[0] + s * s * end[0],
                               m * m * cur[1] + 2 * m * s * p1[1] + s * s * end[1]))
            previous, cur = p1, end
        elif letter == "A":
            rx, ry, rot, fa, fs, x, y = take(7)
            end = (cur[0] + x, cur[1] + y) if rel else (x, y)
            points.extend(arc_points(cur[0], cur[1], rx, ry, rot, int(fa), int(fs), end[0], end[1]))
            cur = end
        elif letter == "Z":
            if points:
                points.append(start)
                out.append(points)
                points = []
            cur = start
        else:
            raise ValueError(f"unknown path command {cmd}")
        if letter not in "CS":
            previous = None
    if points:
        out.append(points)
    return out


# ------------------------------------------------------------------- rasterising
def shape_mask(size, paths, scale, tx=0.0, ty=0.0, stroke=0.0):
    """Fill plus an SVG-style stroke: round joins and round caps, built from edge
    quads and vertex discs so no rasteriser joint artefact reaches the icon."""
    mask = Image.new("L", (size, size), 0)
    draw = ImageDraw.Draw(mask)
    radius = stroke * scale / 2.0
    for points in paths:
        mapped = [(x * scale + tx, y * scale + ty) for x, y in points]
        if stroke:
            for a, b in zip(mapped, mapped[1:]):
                dx, dy = b[0] - a[0], b[1] - a[1]
                length = math.hypot(dx, dy)
                if length < 1e-9:
                    continue
                nx, ny = -dy / length * radius, dx / length * radius
                draw.polygon([(a[0] + nx, a[1] + ny), (b[0] + nx, b[1] + ny),
                              (b[0] - nx, b[1] - ny), (a[0] - nx, a[1] - ny)], fill=255)
            for x, y in mapped:
                draw.ellipse([x - radius, y - radius, x + radius, y + radius], fill=255)
        draw.polygon(mapped, fill=255)
    return mask


def linear_gradient(size, start, end):
    image = Image.new("RGBA", (size, size))
    pixels = image.load()
    a = tuple(int(start[i:i + 2], 16) for i in (1, 3, 5))
    b = tuple(int(end[i:i + 2], 16) for i in (1, 3, 5))
    span = 2 * (size - 1) if size > 1 else 1
    for y in range(size):
        for x in range(size):
            t = (x + y) / span
            pixels[x, y] = tuple(round(a[i] + (b[i] - a[i]) * t) for i in range(3)) + (255,)
    return image


def squircle_mask(size, radius=130.0, rounded=True):
    mask = Image.new("L", (size, size), 0)
    if not rounded:
        mask.paste(255, (0, 0, size, size))
        return mask
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, size - 1, size - 1], radius=round(radius / 512 * size), fill=255)
    return mask


def paste(base, mask, color, alpha=1.0):
    """Composite `color` through `mask` at `alpha` — source-over, not replace, so a
    26 % shadow darkens what is under it instead of punching a hole in it."""
    rgb = tuple(int(color[i:i + 2], 16) for i in (1, 3, 5))
    layer = Image.new("RGBA", base.size, rgb + (255,))
    layer.putalpha(mask.point(lambda value: round(value * alpha)))
    base.alpha_composite(layer)
    return base


def scaled(size, ss):
    return size * ss, (size * ss) / 512.0


# ----------------------------------------------------------------- the variants
def badge(size, ss=4):
    """A · Badge — the primary mark: a lime scallop over its own shadow and the
    original's heavy bolt, offset shadow first."""
    px, k = scaled(size, ss)
    image = Image.new("RGBA", (px, px), (0, 0, 0, 0))
    scallop = subpaths(SCAL)
    bolt = subpaths(BOLT)
    paste(image, shape_mask(px, scallop, 5.12 * k, 0, 6 * k), LIME_DEEP)
    paste(image, shape_mask(px, scallop, 5.12 * k, 0, -3 * k), LIME)
    paste(image, shape_mask(px, bolt, k, 8 * k, -2 * k, stroke=BOLT_STROKE * k), INK, 0.26)
    paste(image, shape_mask(px, bolt, k, -8 * k, -20 * k, stroke=BOLT_STROKE * k), INK)
    return image.resize((size, size), Image.LANCZOS)


def night(size, ss=4, rounded=True):
    """B · Night — the home-screen squircle: the Night wash, a dark scallop, the
    bolt in lime over its rust shadow."""
    px, k = scaled(size, ss)
    image = Image.new("RGBA", (px, px), (0, 0, 0, 0))
    image.paste(linear_gradient(px, NIGHT_FROM, NIGHT_TO), (0, 0), squircle_mask(px, rounded=rounded))
    paste(image, shape_mask(px, subpaths(SCAL), 4.2 * k, 46 * k, 46 * k), NIGHT_SCALLOP)
    paste(image, shape_mask(px, subpaths(BOLT), k, 8 * k, -2 * k, stroke=BOLT_STROKE * k), RUST, 0.7)
    paste(image, shape_mask(px, subpaths(BOLT), k, -8 * k, -20 * k, stroke=BOLT_STROKE * k), LIME)
    return image.resize((size, size), Image.LANCZOS)


def violet(size, ss=4):
    """C · Violet — the same bolt on the violet squircle, with the sheet's glow."""
    px, k = scaled(size, ss)
    image = Image.new("RGBA", (px, px), (0, 0, 0, 0))
    image.paste(linear_gradient(px, VIOLET_FROM, VIOLET_TO), (0, 0), squircle_mask(px))
    glow = Image.new("L", (px, px), 0)
    ImageDraw.Draw(glow).ellipse([(400 - 150) * k, (112 - 150) * k, (400 + 150) * k, (112 + 150) * k],
                                 fill=round(255 * 0.06))
    paste(image, glow, GLOW)
    paste(image, shape_mask(px, subpaths(BOLT), k, 8 * k, -2 * k, stroke=BOLT_STROKE * k), "#1b1426", 0.5)
    paste(image, shape_mask(px, subpaths(BOLT), k, -8 * k, -20 * k, stroke=BOLT_STROKE * k), BONE)
    return image.resize((size, size), Image.LANCZOS)


# ------------------------------------------------------------------- the vector
def svg_mark(size=None, indent="  "):
    """The A mark as standalone SVG — the same four layers, in the sheet's order."""
    head = (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 512 512"'
            + (f' width="{size}" height="{size}"' if size else "") + '>')
    lines = [
        head,
        f'{indent}<!-- A · Badge: the sheet\'s primary app icon (screen 11). -->',
        f'{indent}<g transform="translate(0 6) scale(5.12)"><path d="{SCAL}" fill="{LIME_DEEP}"/></g>',
        f'{indent}<g transform="translate(0 -3) scale(5.12)"><path d="{SCAL}" fill="{LIME}"/></g>',
        (f'{indent}<g transform="translate(8 -2)"><path d="{BOLT}" fill="{INK}" fill-opacity=".26" '
         f'stroke="{INK}" stroke-width="24" stroke-linejoin="round"/></g>'),
        (f'{indent}<g transform="translate(-8 -20)"><path d="{BOLT}" fill="{INK}" '
         f'stroke="{INK}" stroke-width="24" stroke-linejoin="round"/></g>'),
        "</svg>",
    ]
    return "\n".join(lines) + "\n"


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--preview", action="store_true", help="write captures/app-icon.png too")
    args = parser.parse_args(argv)

    (IMAGES / "app-icon.svg").write_text(svg_mark(), encoding="utf-8")
    badge(512).save(IMAGES / "app-icon.png")
    badge(192).save(IMAGES / "favicon-192.png")
    badge(32).save(IMAGES / "favicon-32.png")
    # iOS masks the corners itself, so the touch icon is the Night wash full bleed.
    night(180, rounded=False).convert("RGB").save(IMAGES / "apple-touch-icon.png")
    # Keep the standalone Bento badge raster; Classic now uses the launcher mark.
    badge(1024).save(RES / "drawable-nodpi/ic_app_logo.png")
    # The web server can only serve assets/remote, so publish the exact source
    # of Android's launcher artwork rather than a hand-drawn approximation.
    (IMAGES / "launcher-mark.png").write_bytes((RES / "drawable-nodpi/ic_brand_mark.png").read_bytes())

    if args.preview:
        CAPTURES.mkdir(exist_ok=True)
        board = Image.new("RGB", (1240, 520), "#0c0912")
        for index, image in enumerate([badge(360), night(360), violet(360)]):
            board.paste(image, (60 + index * 400, 60), image)
        x = 90
        for size in [128, 80, 56, 40, 28, 20]:
            small = badge(size)
            board.paste(small, (x, 440), small)
            x += size + 30
        board.save(CAPTURES / "app-icon.png")

    print("wrote app-icon.svg, app-icon.png, favicon-32.png, favicon-192.png, "
          "apple-touch-icon.png, ic_app_logo.png, launcher-mark.png")


if __name__ == "__main__":
    main()
