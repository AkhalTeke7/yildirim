#!/usr/bin/env python3
"""Guard the active native-only fallback for the journal snapshot preview.

The phone's visible chart is captured first. If that crop is unavailable, the
same candle/drawing/style snapshot is rendered natively; a live quote tick must
not restart the fallback, and its temporary PNG is decoded and deleted inline.
The older offscreen-WebView capture path is no longer part of this preview.
"""
from __future__ import annotations

import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / "app/src/main/java/com/pricealert/dossier"
WEB = ROOT / "app/src/main/assets/remote/js"

sheet = (JAVA / "ui/journal/SendToJournalSheet.kt").read_text(encoding="utf-8")
preview = (JAVA / "ui/journal/JournalSnapshotPreview.kt").read_text(encoding="utf-8")
web_sheet = (WEB / "views/send-to-journal.js").read_text(encoding="utf-8")
runner = (ROOT / "tools/tests/run-native-journal-preview.sh").read_text(encoding="utf-8")


def strip_comments(source: str) -> str:
    """Kotlin without comments, so prose about an old bug is not mistaken for code."""
    source = re.sub(r"/\*.*?\*/", "", source, flags=re.S)
    return re.sub(r"(?m)//.*$", "", source)


code = strip_comments(preview)

# A live update changes the current candle list, not the captured chart identity.
EFFECT = re.compile(r"\b(LaunchedEffect|DisposableEffect|produceState)\s*(?:<[^>(]*>)?\s*\(([^)]*)\)")
for name, source in (("SendToJournalSheet.kt", sheet), ("JournalSnapshotPreview.kt", preview)):
    for kind, keys in EFFECT.findall(strip_comments(source)):
        assert "candles" not in keys, (
            f"{name}: `{kind}({keys.strip()})` is keyed on candles; a live tick would restart it"
        )
assert "rememberSnapshotPreview(" in sheet, "the send sheet must use the shared preview state"
assert "previewPathState" not in sheet and "captureOrFallback" not in sheet, (
    "the send sheet must not grow a second preview pipeline"
)

key = re.search(r"internal data class SnapshotPreviewKey\((.*?)\n\)", code, re.S)
assert key, "SnapshotPreviewKey is gone — preview restart inputs need one explicit contract"
fields = dict(re.findall(r"val (\w+): ([^,\n]+)", key.group(1)))
assert fields, "could not read SnapshotPreviewKey fields"
for field, kind in fields.items():
    assert "Candle" not in kind, f"SnapshotPreviewKey.{field} holds candles and would restart on every tick"
assert fields.get("drawable", "").strip() == "Boolean", "the key must notice when enough bars first arrive"
assert "drawings" in fields and "replay" in fields and "style" in fields
assert re.search(r"LaunchedEffect\(key\)", code), "the preview effect must use SnapshotPreviewKey alone"

# Current behavior is native and self-contained; an unused WebView exporter must
# not be mistaken for part of the active fallback again.
assert 'attempt("native")' in code
assert 'attempt("web")' not in code
assert "JournalWebExporter" not in code
assert "JournalChartRenderer.render(" in code
assert "?.let(::decodeAndDiscard)" in code, "the native fallback's rendered PNG is decoded immediately"
assert re.search(r"finally\s*\{\s*JournalChartRenderer\.discard\(path\)\s*\}", code), (
    "temporary preview PNGs must be discarded even when decoding fails"
)
assert "currentCoroutineContext().ensureActive()" in code, (
    "a superseded pass must not paint over the newer preview"
)

SENTENCE = "The chart is not paintable right now — the note alone will be filed."
assert SENTENCE in web_sheet, "the web sheet's fallback sentence is shared with the phone"
assert re.search(r"if \(preview\.settled\) \"" + re.escape(SENTENCE) + r"\"\s*else \"Rendering…\"", sheet), (
    "the SNAPSHOT card must distinguish a failed pass from one still rendering"
)
assert "app/src/main/java/com/pricealert/dossier/ui/journal/JournalSnapshotPreview.kt" in runner, (
    "the harness must compile the production preview file"
)
assert (ROOT / "tools/tests/native-journal-preview/SnapshotPreviewTest.kt").is_file(), (
    "the native preview scenarios are missing"
)

print("OK — snapshot preview ignores live candle churn, renders natively and always discards its temporary PNG")
