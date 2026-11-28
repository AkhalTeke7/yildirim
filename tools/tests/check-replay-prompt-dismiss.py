#!/usr/bin/env python3
"""A prompt that refuses to close leaves the screen covered and dead.

Reported as "while a download is running, dragging the sheet down freezes the
whole app". The sheet is a Material `ModalBottomSheet`, and it was composed like
this:

    BentoSheet("Historical replay", state.instrumentTitle,
               { if (!state.downloading && !state.busy) onDismiss() }) { ... }

Refusing was deliberate — the download was launched on the *sheet's*
`rememberCoroutineScope()`, so closing the sheet would have killed it. But a modal
sheet that is asked to close and does not is not still open: Material has already
animated it to the hidden anchor and still draws its scrim. Hit-testing ignores
alpha, so every tap — on the chart, on the tabs, on anything — landed on an
in-memory scrim, and the app looked frozen with no visible cause. The download kept
running underneath, which is why the freeze only ever happened mid-download and only
after the sheet was dragged.

The fix is ownership, not a gesture hack: a download belongs to the state
(`ChartReplayState.workScope`), which outlives the prompt, so every surface can
always honour a dismiss. This file pins both halves of that:

  1. **dismissal is unconditional** on both phone prompts — the sheet's host
     handler, the classic `Dialog`'s `onDismissRequest`, and the `MarketsScreen`
     call site that actually removes the prompt from composition;
  2. **the download does not take the caller's scope** — `toggleDownload()` and
     `startDownload()` have no scope parameter, the job is launched on
     `workScope`, and `workScope` is cancelled where the other jobs are, in
     `dispose()`;
  3. both prompts say closing is safe, so the new behaviour is stated rather than
     discovered.

Run: python3 tools/tests/check-replay-prompt-dismiss.py
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
FAILS: list[str] = []


def read(path: str) -> str:
    return (ROOT / path).read_text(encoding="utf-8")


def check(condition: bool, message: str) -> None:
    if not condition:
        FAILS.append(message)


def block(text: str, start: str, end: str) -> str:
    if start not in text:
        FAILS.append(f"expected `{start.strip()[:60]}` to exist")
        return ""
    rest = text.split(start, 1)[1]
    if end not in rest:
        return rest
    return rest.split(end, 1)[0]


STATE = "app/src/main/java/com/pricealert/dossier/ui/markets/ChartReplay.kt"
BENTO_PHONE = "app/src/main/java/com/pricealert/dossier/ui/markets/BentoReplayStartSheet.kt"
CLASSIC_PHONE = "app/src/main/java/com/pricealert/dossier/ui/markets/ReplayOverlay.kt"
SCREEN = "app/src/main/java/com/pricealert/dossier/ui/markets/MarketsScreen.kt"

state = read(STATE)
bento = read(BENTO_PHONE)
classic = read(CLASSIC_PHONE)
screen = read(SCREEN)

# ------------------------------------------------ 1. dismissal is unconditional
check(
    'BentoSheet("Historical replay", state.instrumentTitle, onDismiss)' in bento,
    "the bento sheet must pass `onDismiss` itself, not a guard around it",
)
check("onDismissRequest = onDismiss" in classic,
    "the classic dialog must honour every dismiss request")
for path, text in ((BENTO_PHONE, bento), (CLASSIC_PHONE, classic)):
    check("if (!state.downloading && !state.busy) onDismiss()" not in text,
          f"{path} still refuses to close while a download runs — that is the freeze")
    check(not re.search(r"onDismissRequest\s*=\s*\{\s*if\s*\(", text),
          f"{path} must not decide inside onDismissRequest whether to close")

# The chain has to end somewhere that actually removes the prompt from the tree.
call_site = re.findall(r"BentoReplayStartSheet\(([^)]*)\)", screen)
check(call_site == ["replay, onDismiss = { replayPrompt = false }"],
      "MarketsScreen must hand the sheet a plain `replayPrompt = false`")
check(re.search(r"ReplayStartDialog\(replay, onDismiss = \{ replayPrompt = false \}\)", screen) is not None,
      "MarketsScreen must hand the dialog a plain `replayPrompt = false`")

# --------------------------------------- 2. the download outlives the prompt
check("private val workScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)" in state,
      "the state must own a scope for the download (SupervisorJob on the main dispatcher)")
check("import kotlinx.coroutines.SupervisorJob" in state, "SupervisorJob must be imported")
check("import kotlinx.coroutines.cancel" in state, "the scope is cancelled, so `cancel` must be imported")
check("fun toggleDownload()" in state, "toggleDownload must not take the caller's scope")
check("private fun startDownload()" in state, "startDownload must not take the caller's scope")
check("downloadJob = workScope.launch(" in state, "the download must be launched on the state's own scope")
download = block(state, "private fun startDownload()", "fun stopDownload()")
check("scope" not in download, "startDownload must not reach for a caller scope")
check("state.toggleDownload()" in bento and "state.toggleDownload()" in classic,
      "both phone prompts must start the download without handing over their scope")
dispose = block(state, "fun dispose()", "fun ")
check("workScope.cancel()" in dispose, "dispose must cancel the download scope with the other jobs")
if "downloadJob?.cancel(); downloadJob = null" in dispose and "workScope.cancel()" in dispose:
    check(dispose.index("downloadJob?.cancel()") < dispose.index("workScope.cancel()"),
          "the job is cancelled before the scope that owns it")

# ------------------------------------------- 3. the prompts say closing is safe
for path, text in ((BENTO_PHONE, bento), (CLASSIC_PHONE, classic)):
    check("keeps running if you close" in text,
          f"{path} must tell the trader that closing does not stop the download")
    check("reopen it to watch progress" in text,
          f"{path} must say where the progress is after closing")

if FAILS:
    print(f"{len(FAILS)} problem(s):")
    for problem in FAILS:
        print(f"  {problem}")
    sys.exit(1)

print("OK — every prompt closes when asked, and the download waits for nobody: "
      "it belongs to the state, not to the sheet that started it")
