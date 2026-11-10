#!/usr/bin/env python3
"""The send sheet's SNAPSHOT box must draw, and the capture behind it must not stall.

What was reported: on the phone, the SNAPSHOT box of "Send to journal" said
"Rendering…" and never showed the chart. Two things were wrong, and this guard
holds both down.

  1. The preview was an effect keyed on the sheet's `candles`. On a live chart
     that list changes with every tick, so the effect was cancelled and restarted
     several times a second and never reached the line that sets the picture.
     No effect that draws the preview may be keyed on the candles.

  2. The picture was asked of an offscreen web view first, and that page can only
     be the pairing gate: every dashboard route needs a token, and nothing pairs
     the app's own web view. The capture script polled for a hook that could not
     appear and gave up after twelve seconds — per preview, and again on SEND.
     The script must tell an unpaired web view apart and answer at once, and the
     key it looks under must be the one the dashboard stores its token under.

The behaviour itself is run, not read, by `run-native-journal-preview.sh`: it
compiles the real JournalSnapshotPreview.kt and drives it through live ticks. It
needs kotlinc, which the guard job does not have, so the checks below are the
floor that always runs. The capture script is plain JavaScript and is executed
here whenever `node` is on the path.
"""
from __future__ import annotations

import json
import re
import shutil
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / "app/src/main/java/com/pricealert/dossier"
WEB = ROOT / "app/src/main/assets/remote/js"

sheet = (JAVA / "ui/journal/SendToJournalSheet.kt").read_text(encoding="utf-8")
preview = (JAVA / "ui/journal/JournalSnapshotPreview.kt").read_text(encoding="utf-8")
exporter = (JAVA / "journal/JournalWebExporter.kt").read_text(encoding="utf-8")
web_api = (WEB / "api.js").read_text(encoding="utf-8")
web_sheet = (WEB / "views/send-to-journal.js").read_text(encoding="utf-8")
runner = (ROOT / "tools/tests/run-native-journal-preview.sh").read_text(encoding="utf-8")


def strip_comments(source: str) -> str:
    """Kotlin without its comments, so prose about the old bug is not mistaken for it."""
    source = re.sub(r"/\*.*?\*/", "", source, flags=re.S)
    return re.sub(r"(?m)//.*$", "", source)


# --------------------------------------------------- 1. no effect keyed on candles

EFFECT = re.compile(r"\b(LaunchedEffect|DisposableEffect|produceState)\s*(?:<[^>(]*>)?\s*\(([^)]*)\)")

for name, source in (("SendToJournalSheet.kt", sheet), ("JournalSnapshotPreview.kt", preview)):
    for kind, keys in EFFECT.findall(strip_comments(source)):
        assert "candles" not in keys, (
            f"{name}: `{kind}({keys.strip()})` is keyed on the candles. A live tick changes "
            "them, so this effect restarts several times a second and the preview never draws."
        )

assert "rememberSnapshotPreview(" in sheet, "the send sheet must take its preview from rememberSnapshotPreview"
assert "previewPathState" not in sheet and "captureOrFallback" not in sheet, (
    "the send sheet grew a second preview pipeline; the one in JournalSnapshotPreview.kt is the only one"
)

code = strip_comments(preview)
key = re.search(r"internal data class SnapshotPreviewKey\((.*?)\n\)", code, re.S)
assert key, "SnapshotPreviewKey is gone — what restarts the preview must stay in one readable place"
fields = dict(re.findall(r"val (\w+): ([^,\n]+)", key.group(1)))
assert fields, "could not read the fields of SnapshotPreviewKey"
for field, kind in fields.items():
    assert "Candle" not in kind, (
        f"SnapshotPreviewKey.{field} holds candles: the key would change with every tick"
    )
assert fields.get("drawable", "").strip() == "Boolean", (
    "the key must still say whether there are bars to draw, or a chart that was loading "
    "when the sheet opened never gets its picture"
)
assert "drawings" in fields and "replay" in fields, "a new drawing or a replay send is a different picture"
assert re.search(r"LaunchedEffect\(key\)", code), "the preview effect must be keyed on SnapshotPreviewKey alone"

# The native picture goes up before the web capture is even asked.
native_at = code.index('attempt("native")')
web_at = code.index('attempt("web")')
assert native_at < web_at, "the native picture must be shown first; the web capture can take its whole timeout"
assert re.search(r"if \(!replay\) \{\s*attempt\(\"web\"\)", code), (
    "a replay must not ask the web capture: the loopback page paints the live feed"
)

# The PNGs are by-products of the preview: decoded, then deleted, whatever happens.
assert re.search(r"finally \{\s*JournalChartRenderer\.discard\(path\)\s*\}", code), (
    "a preview PNG must be deleted in a `finally`, or every preview leaves a file in files/journal/"
)
assert "withContext(NonCancellable + Dispatchers.IO) { decodeAndDiscard(path) }" in code, (
    "the web picture must be decoded and deleted even when the sheet closed while the page painted"
)
assert "currentCoroutineContext().ensureActive()" in code, (
    "a superseded pass must stop before it shows its picture over the newer one"
)

# "Rendering…" is a promise; a pass that ended without a picture says so, in the web sheet's words.
SENTENCE = "The chart is not paintable right now — the note alone will be filed."
assert SENTENCE in web_sheet, "the web sheet's sentence changed; keep the phone's in step with it"
assert re.search(r"if \(preview\.settled\) \"" + re.escape(SENTENCE) + r"\"\s*else \"Rendering…\"", sheet), (
    "the SNAPSHOT box must tell a pass that is still drawing from one that ended with nothing to draw"
)

# The harness compiles the production file itself, not a copy of it.
assert "app/src/main/java/com/pricealert/dossier/ui/journal/JournalSnapshotPreview.kt" in runner, (
    "run-native-journal-preview.sh must compile the production JournalSnapshotPreview.kt, not a copy"
)
assert (ROOT / "tools/tests/native-journal-preview/SnapshotPreviewTest.kt").is_file(), (
    "the scenarios run-native-journal-preview.sh drives are gone"
)

# ------------------------------------------------ 2. the capture script and pairing

capture = re.search(r'private const val CAPTURE_JS = """(.*?)"""', exporter, re.S)
assert capture, "JournalWebExporter.CAPTURE_JS is gone"
capture_js = capture.group(1)
assert "$" not in capture_js, "a `$` inside the raw string is a Kotlin template"

token_key = re.search(r"const TOKEN_KEY = '([^']+)'", web_api)
assert token_key, "js/api.js no longer declares TOKEN_KEY"
probed = re.findall(r"localStorage\.getItem\('([^']+)'\)", capture_js)
assert probed == [token_key.group(1)], (
    f"the capture script looks for the pairing token under {probed}, the dashboard keeps it under "
    f"'{token_key.group(1)}' — an unpaired web view would be polled for twelve seconds again"
)
assert capture_js.index("localStorage.getItem") < capture_js.index("setInterval"), (
    "the pairing check must come before the poll, not after it"
)

node = shutil.which("node")
if node:
    script = r"""
const source = JSON.parse(process.argv[1]);
const settle = () => new Promise((resolve) => setImmediate(resolve));

function page({ token, hook, storageThrows }) {
  const calls = [];
  const timers = [];
  let next = 1;
  const window = {
    localStorage: {
      getItem(key) {
        if (storageThrows) throw new Error('storage is unavailable');
        return key === 'yildirim.remote.token' ? token : null;
      },
    },
    JournalCapture: { ready(url) { calls.push(url); } },
  };
  if (hook) window.yildirimJournalSnapshot = hook;
  const setInterval = (fn, ms) => { timers.push({ id: next, fn, ms }); return next++; };
  const clearInterval = (id) => { const at = timers.findIndex((t) => t.id === id); if (at >= 0) timers.splice(at, 1); };
  new Function('window', 'setInterval', 'clearInterval', source)(window, setInterval, clearInterval);
  return { window, calls, timers, tick() { for (const timer of [...timers]) timer.fn(); } };
}

(async () => {
  const out = {};
  const picture = 'data:image/png;base64,AAAA';

  for (const [name, token] of [['null', null], ['empty', '']]) {
    const unpaired = page({ token });
    out['unpaired_' + name] = { calls: unpaired.calls.slice(), timers: unpaired.timers.length };
  }

  const scales = [];
  const paired = page({ token: 't'.repeat(43), hook: (scale) => { scales.push(scale); return Promise.resolve(picture); } });
  out.paired_before_tick = paired.calls.slice();
  out.paired_interval = paired.timers.map((t) => t.ms);
  paired.tick(); await settle();
  out.paired = { calls: paired.calls.slice(), timers: paired.timers.length, scales };

  const late = page({ token: 't'.repeat(43) });
  for (let i = 0; i < 9; i += 1) late.tick();
  late.window.yildirimJournalSnapshot = () => picture;
  late.tick(); await settle();
  out.late_hook = { calls: late.calls.slice(), timers: late.timers.length };

  const never = page({ token: 't'.repeat(43) });
  for (let i = 0; i < 48; i += 1) never.tick();
  out.never_after_48 = never.calls.slice();
  never.tick();
  out.never_after_49 = { calls: never.calls.slice(), timers: never.timers.length };

  const failing = page({ token: 't'.repeat(43), hook: () => Promise.reject(new Error('canvas tainted')) });
  failing.tick(); await settle();
  out.rejected = failing.calls.slice();

  const blind = page({ storageThrows: true, hook: () => picture });
  out.blind_before_tick = blind.calls.slice();
  blind.tick(); await settle();
  out.blind = blind.calls.slice();

  console.log(JSON.stringify(out));
})().catch((error) => { console.error(error); process.exit(1); });
"""
    done = subprocess.run([node, "-e", script, json.dumps(capture_js)], capture_output=True, text=True, timeout=60)
    assert done.returncode == 0, f"the capture script did not run:\n{done.stdout}{done.stderr}"
    seen = json.loads(done.stdout.strip().splitlines()[-1])
    picture = "data:image/png;base64,AAAA"

    for name in ("unpaired_null", "unpaired_empty"):
        assert seen[name] == {"calls": [None], "timers": 0}, (
            f"an unpaired web view must report null at once and never start the poll, got {seen[name]}"
        )
    assert seen["paired_before_tick"] == [] and seen["paired_interval"] == [250], (
        "a paired page is polled by one 250 ms timer and reports nothing before the hook answers, "
        f"got calls {seen['paired_before_tick']} and timers {seen['paired_interval']}"
    )
    assert seen["paired"] == {"calls": [picture], "timers": 0, "scales": [2.5]}, (
        f"a paired page must hand over the chart's own picture exactly once, got {seen['paired']}"
    )
    assert seen["late_hook"] == {"calls": [picture], "timers": 0}, (
        f"a hook that appears while the page is still booting must be picked up, got {seen['late_hook']}"
    )
    assert seen["never_after_48"] == [], (
        "the poll gave up before 12 s: a paired page that is slow to boot would lose its picture"
    )
    assert seen["never_after_49"] == {"calls": [None], "timers": 0}, (
        f"a hook that never appears must end in one null and a stopped timer, got {seen['never_after_49']}"
    )
    assert seen["rejected"] == [None], f"a failed snapshot must be reported as null, got {seen['rejected']}"
    assert seen["blind_before_tick"] == [] and seen["blind"] == [picture], (
        "unreadable storage is not proof of an unpaired page: the poll must still decide"
    )
    ran = "capture script executed under node"
else:
    ran = "node not found, capture script checked by reading only"

print(f"OK — the journal snapshot preview is not keyed on live candles and an unpaired web view answers at once ({ran})")
