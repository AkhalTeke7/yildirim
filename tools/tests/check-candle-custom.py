#!/usr/bin/env python3
"""A customised candle pair is never repainted by Bento's automatic one.

The rule is one sentence — Bento's lime/rose pair stands in for "nothing chosen
yet" and for nothing else — but it is decided in four places, and the regression
that prompted this guard was the fourth disagreeing with the first three:

  * the model records the choice (`CandleAppearance.custom`), because Ink is both
    a preset and the Classic defaults, so the six colours cannot say whether the
    trader picked them;
  * one function answers "is this automatic?" (`automaticBentoCandles`), and every
    surface that paints candles asks it instead of comparing two colours by hand;
  * every write that is a choice marks itself: both pickers, both preset grids and
    the remote endpoint;
  * the appearance model, the remote payload and the browser all carry the flag.

Run: python3 tools/tests/check-candle-custom.py
"""
from __future__ import annotations

import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
DATA = ROOT / "app/src/main/java/com/pricealert/dossier/data/CandleAppearance.kt"
STYLE = ROOT / "app/src/main/java/com/pricealert/dossier/ui/markets/ChartStyle.kt"
CHART = ROOT / "app/src/main/java/com/pricealert/dossier/ui/markets/PriceChart.kt"
MARKETS = ROOT / "app/src/main/java/com/pricealert/dossier/ui/markets/MarketsScreen.kt"
TOOLS = ROOT / "app/src/main/java/com/pricealert/dossier/ui/bento/BentoToolScreens.kt"
REMOTE_JSON = ROOT / "app/src/main/java/com/pricealert/dossier/remote/RemoteJson.kt"
ROUTES = ROOT / "app/src/main/java/com/pricealert/dossier/remote/FeatureRoutes.kt"

FAILS: list[str] = []


def read(path: Path) -> str:
    if not path.exists():
        FAILS.append(f"{path.relative_to(ROOT)} is missing")
        return ""
    return path.read_text(encoding="utf-8")


def check(condition: bool, problem: str) -> None:
    if not condition:
        FAILS.append(problem)


data = read(DATA)
style = read(STYLE)
chart = read(CHART)
markets = read(MARKETS)
tools = read(TOOLS)
remote_json = read(REMOTE_JSON)
routes = read(ROUTES)

# ------------------------------------------------------------------ the model
check("val custom: Boolean = false," in data,
      "CandleAppearance must carry the explicit `custom` marker, defaulting to false")
check('.put("custom", custom)' in data, "the marker must be persisted with the appearance")
check('o.optBoolean("custom", false)' in data,
      "an appearance written before the marker existed must decode as not-yet-chosen")

# ------------------------------------------------------------- the one rule
rule = style.split("fun automaticBentoCandles(", 1)[-1].split("\n}", 1)[0]
check("fun automaticBentoCandles(appearance: CandleAppearance): Boolean" in style,
      "the automatic/custom decision must live in one named function")
check("!appearance.custom" in rule,
      "the explicit marker decides first; colours alone cannot")
check("DEFAULT_CANDLE_BULL" in rule and "DEFAULT_CANDLE_BEAR" in rule,
      "the legacy colour comparison stays as the fallback for old payloads")
check("fun resolvedCandleAppearance(appearance: CandleAppearance?)" in style,
      "surfaces must ask one resolver instead of re-deriving the pair")
check("BENTO_CANDLE_THEME.applyTo(saved)" in style,
      "the stand-in is Bento's own pair, applied to the saved appearance")

# -------------------------------------------------- every surface asks the rule
check("resolvedCandleAppearance(savedAppearance)" in chart,
      "the chart must paint through the resolver")
check("val bull = Color(candleStyle.bodyUp)" in chart,
      "the legend and price tag follow the same resolved pair as the bodies")
check("resolvedCandleAppearance(settings.candleAppearance)" in markets,
      "renderer-only captures must use the same resolved pair as the screen")
check("resolvedCandleAppearance(settings.candleAppearance)" in tools,
      "the Bento preview must paint the pair the chart actually shows")
for name, text in (("PriceChart", chart), ("MarketsScreen", markets), ("BentoToolScreens", tools)):
    check("candleBull == DEFAULT_CANDLE_BULL" not in text,
          f"{name} must not compare candle colors by hand any more")

# ------------------------------------------------------- every choice marks itself
check("custom = true" in markets, "the Classic picker and preset grid must record a choice")
picker = markets.split('ColorPickerDialog(value = value, onDismiss = { editingColor = null }, onPick = { color ->', 1)
swatches = picker[1].split("editingColor = null", 1)[0] if len(picker) == 2 else ""
check(swatches.count("current.copy(") == swatches.count("custom = true") == 6,
      "each of the six Classic swatches marks the appearance as chosen")
check("theme.applyTo(it).copy(custom = true)" in markets,
      "picking a Classic preset is a choice")
check("preset.applyTo(current).copy(custom = true)" in tools,
      "picking a Bento preset is a choice")
check(tools.count("custom = true") >= 6,
      "each of the six Bento swatches marks the appearance as chosen")
check("custom = true," in routes,
      "PUT /api/markets/candles is always a choice, even when it repeats the defaults")

# ---------------------------------------------------------------- the payload
check('.put("custom", a.custom)' in remote_json,
      "the browser needs the flag to decide whether Bento's pair may stand in")
check("candleAppearanceJson" in routes,
      "the candle endpoints keep sending the appearance the browser paints")

# The detector's own history: the deleted hand-written comparisons.
for path, text in (("ChartStyle", style),):
    check(text.count("fun automaticBentoCandles(") == 1,
          f"{path} must define the rule exactly once")

if FAILS:
    print(f"{len(FAILS)} problem(s):")
    for problem in FAILS:
        print(f"  {problem}")
    sys.exit(1)
print("OK — Bento's automatic candle pair is a stand-in for an untouched install, "
      "and every picker, preset and remote write records the choice that outranks it")
