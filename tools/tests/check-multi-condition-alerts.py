#!/usr/bin/env python3
"""Guard for multi-condition post-touch alerts (MSS, FVG, IFVG, RSI, 5M confluence & timeframes)."""
from __future__ import annotations

import json
import shutil
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]


def read(rel: str) -> str:
    return (ROOT / rel).read_text(encoding="utf-8")


ms = read("app/src/main/java/com/pricealert/dossier/alert/MarketStructure.kt")
codec = read("app/src/main/java/com/pricealert/dossier/alert/StructureCodec.kt")
engine = read("app/src/main/java/com/pricealert/dossier/alert/AlertEngine.kt")
picker = read("app/src/main/java/com/pricealert/dossier/ui/alerts/AlertConditionPicker.kt")
web_cond = read("app/src/main/assets/remote/js/alert-condition.js")
web_alerts = read("app/src/main/assets/remote/js/views/alerts.js")
web_markets = read("app/src/main/assets/remote/js/views/markets.js")

# 1. StructureConfirmationConfig + PostTouchConditionEvaluator + StructureCodec round-trip fields.
for field_name in (
    "enableMss",
    "mssTimeframe",
    "requireDisplacement",
    "requireMss5m",
    "requireFvg5m",
    "enableFvg",
    "fvgTimeframe",
    "enableIfvg",
    "ifvgTimeframe",
    "enableRsi",
    "rsiTimeframe",
    "rsiLength",
    "rsiBullLevel",
    "rsiBearLevel",
):
    assert f"val {field_name}:" in ms, f"Missing {field_name} in StructureConfirmationConfig"
    assert f'"{field_name}"' in codec, f"Missing {field_name} in StructureCodec"

assert "object PostTouchConditionEvaluator" in ms
assert "if (bucketStart + stepMs > newestClosedEnd) continue" in ms, "Unclosed HTF candles must never fire early"
assert "fun detectFvg(" in ms and "fun detectIfvg(" in ms and "fun detectRsi(" in ms
assert "PostTouchConditionEvaluator.evaluateAll(" in engine

# 2. Top-level conditions & compact tooltip-driven UI on both Phone and Web.
assert "Confirm after level touch" not in picker, "FVG/IFVG must be top-level, not nested under 'Confirm after level touch'"
assert "Confirm after target touch" not in web_cond, "Web conditions must be top-level, not nested under 'Confirm after target touch'"

for phrase in (
    "Market structure shift",
    "Fair Value Gap (FVG)",
    "Inverse FVG (IFVG)",
    "Require FVG for shift?",
    "Also confirm 5M MSS?",
    "Require 5M FVG?",
    "Require RSI cross?",
):
    assert phrase in picker, f"Phone picker missing compact label: {phrase}"
    assert phrase in web_cond, f"Web picker missing compact label: {phrase}"

assert "InfoTip(" in picker, "Phone picker must use compact InfoTip tooltips"
assert "data-tip" in web_cond, "Web picker must use compact data-tip tooltips"
assert "buildConfirmationFields(" in web_alerts
assert "buildConfirmationFields(" in web_markets

# 3. Execute Node check on confirmationSummary & multi-condition combinations when Node is present.
node = shutil.which("node")
if node:
    cond_url = (ROOT / "app/src/main/assets/remote/js/alert-condition.js").as_uri()
    script = f"""
import {{ confirmationSummary }} from {json.dumps(cond_url)};

if (confirmationSummary({{}}) !== '1m MSS') {{
  throw new Error('Default summary must stay 1m MSS, got ' + confirmationSummary({{}}));
}}
const combo = confirmationSummary({{
  enableMss: true,
  mssTimeframe: 1,
  requireDisplacement: false,
  requireMss5m: true,
  requireFvg5m: true,
  enableFvg: true,
  fvgTimeframe: 15,
  enableIfvg: true,
  ifvgTimeframe: 5,
  enableRsi: true,
  rsiTimeframe: 5,
  rsiLength: 14,
}});
const expected = '1m MSS (no FVG) + 5m MSS + 5m FVG + 15m FVG + 5m IFVG + 5m RSI(14)';
if (combo !== expected) {{
  throw new Error('Unexpected combo summary: ' + combo + ' !== ' + expected);
}}
const fvgOnly = confirmationSummary({{
  enableMss: false,
  enableFvg: true,
  fvgTimeframe: 5,
}});
if (fvgOnly !== '5m FVG') {{
  throw new Error('Expected 5m FVG for FVG-only setup, got ' + fvgOnly);
}}
const ifvgOnly = confirmationSummary({{
  enableMss: false,
  enableIfvg: true,
  ifvgTimeframe: 15,
}});
if (ifvgOnly !== '15m IFVG') {{
  throw new Error('Expected 15m IFVG for IFVG-only setup, got ' + ifvgOnly);
}}
console.log('MULTI_CONDITION_JS_OK');
"""
    res = subprocess.run(
        [node, "--input-type=module", "-e", script],
        capture_output=True,
        text=True,
        timeout=30,
        cwd=ROOT,
    )
    assert res.returncode == 0 and "MULTI_CONDITION_JS_OK" in res.stdout, res.stdout + res.stderr

print("OK — Multi-condition post-touch alerts (MSS, FVG, IFVG, RSI, 5M confluence & selectable timeframes) verified")
