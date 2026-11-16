#!/usr/bin/env python3
"""Bento icons must keep contrast ink against their tile in every theme.

Two reported failures are pinned here:

* a flower painted with the action (or its dark on-action ink) used a literal
  dark glyph colour, so the glyph vanished on lime/cyan/amber flowers and on
  the dark on-action flower;
* a violet circle button / outlined chip used the accent for both its icon
  and its ground-adjacent surface, which went invisible on Day's paper page.

Shared chart tools deliberately keep the Classic line set; this guard only
covers the Bento chrome around that chart.
"""
from __future__ import annotations

from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "app/src/main/assets/remote"


def web(relative: str) -> str:
    return (ASSETS / relative).read_text(encoding="utf-8")


icons = web("js/bento/icons.js")
alerts = web("js/bento/views/alerts.js")
ai = web("js/bento/views/ai.js")
css = web("styles/bento.css")
surface = web("js/bento/classic-chart-surface.js")
kit = (ROOT / "app/src/main/java/com/pricealert/dossier/ui/components/BentoKit.kt").read_text(encoding="utf-8")

# The flower's fallback glyph ink follows the action token, not a fixed hex.
assert "opts.glyphColor || 'var(--on-accent)'" in icons
assert "#0b0a10" not in icons, "the literal dark glyph ink is gone"

# A flower painted with the dark on-action ink must use the light action ink.
for name, view in (("alerts", alerts), ("ai", ai)):
    assert "color: 'var(--on-accent)'" in view, f"{name} lost the dark flower tile"
    assert "glyphColor: 'var(--accent)'" in view, f"{name} glyph is invisible on its flower"

# Icon-bearing controls use their tile's own contrast ink.
import re

circle = re.search(r"\.b-circle--violet\s*\{[^}]*\}", css)
assert circle and "background: var(--violet)" in circle.group(0)
assert circle and "color: var(--on-violet)" in circle.group(0)
outline = re.search(r"\.b-chip--outline\s*\{[^}]*\}", css)
assert outline and "color: var(--ink)" in outline.group(0)

# The instrument picker is Bento chrome; tools inside the plot stay Classic.
assert ":scope .chart-card .chart-instrument select" in surface
assert "background: var(--violet)" in surface and "color: var(--on-violet)" in surface

# Native flower follows the same rule.
assert "tint = glyphColor ?: Dossier.bento.onAccent" in kit

print("OK — Bento icon glyphs keep contrast ink; chart tools stay Classic, instrument picker is Bento")
