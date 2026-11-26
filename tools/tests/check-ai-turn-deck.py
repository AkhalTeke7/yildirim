#!/usr/bin/env python3
"""Static guard for the AI turn deck (Bento AI Motion board).

The native screen and the Bento web console must keep the same four-phase
contract: one card per phase, newest card covers the previous ones, the deck is
compact, and it unmounts back to plain Bento chat when the turn ends. This does
not render anything — `tools/tests/bento-ai-motion.mjs` does that in jsdom.
"""
from __future__ import annotations

import pathlib
import sys

ROOT = pathlib.Path(__file__).resolve().parents[2]

failures: list[str] = []


def expect(path: str, tokens: list[str]) -> None:
    file = ROOT / path
    text = file.read_text(encoding="utf-8", errors="replace")
    for token in tokens:
        if token not in text:
            failures.append(f"{path}: missing {token!r}")


def forbid(path: str, tokens: list[str]) -> None:
    file = ROOT / path
    text = file.read_text(encoding="utf-8", errors="replace")
    for token in tokens:
        if token in text:
            failures.append(f"{path}: must not contain {token!r} (fabricated reference-export figure)")


# --- native -----------------------------------------------------------------
expect("app/src/main/java/com/pricealert/dossier/ui/ai/AiScreen.kt", [
    "val tools: List<String> = emptyList()",
    "val turnId: Long = 0L",
    "copy(sending = true, text = \"\", tool = null)",          # Round keeps tools
    "tools = _stream.value.tools + event.name",                # Tool records real names
])
expect("app/src/main/java/com/pricealert/dossier/ui/bento/BentoAiMotion.kt", [
    "internal enum class AiTurnPhase",
    "THINKING, PROCESSING, TOOL, RESPONDING",
    "internal fun aiTurnPhase(stream: StreamUi): AiTurnPhase?",
    "fun AiPhaseDeck(phase: AiTurnPhase, stream: StreamUi)",
    "private fun ProcessingCard(stream: StreamUi)",
    "stream.tools.takeLast(2).forEach { name ->",              # real tools, not demo steps
    "01 · Thinking",
    "02 · Processing",
    "03 · Tool call",
    "04 · Responding",
    "internal fun BentoAiAnswerTile(content: @Composable () -> Unit)",
    "BentoAiDeckHeight",
])
expect("app/src/main/java/com/pricealert/dossier/ui/bento/BentoToolScreens.kt", [
    "val turnPhase = aiTurnPhase(stream)",
    "item(key = \"ai-deck\")",
    "visible = turnPhase != null",                             # unmounts when the turn ends
    "key(stream.turnId) { AiPhaseDeck(",
    "BentoAiAnswerTile { MarkdownContent(message.content) }", # plain teal answer tile
    ".background(b.violetSoft)",                               # board's user bubble
])
expect("app/src/main/java/com/pricealert/dossier/ui/ai/MarkdownContent.kt", [
    "LocalMarkdownTone",
    "MarkdownTone",
])

# --- Bento web ----------------------------------------------------------------
expect("app/src/main/assets/remote/js/bento/views/ai.js", [
    "function turnPhase()",
    "b-ai-deck",
    "deckForStreaming",
    "is-covered",
    "tools: []",
    "'ai.round'",
    "tools: streaming?.tools || []",                           # tools survive model rounds
])
expect("app/src/main/assets/remote/styles/bento.css", [
    ".b-ai-deck__card--thinking",
    ".b-ai-deck__card--processing",
    ".b-ai-deck__card--tool",
    ".b-ai-deck__card--responding",
    "@keyframes b-ai-over",
    "--violet-soft-ink:",                                      # user-bubble ink per theme
])

# Classic must not have been pulled into this redesign.
forbid("app/src/main/assets/remote/js/views/ai.js", ["b-ai-deck"])
forbid("app/src/main/assets/remote/styles/bento.css", ["3,577", "3,562.58", "240 candles"])
forbid("app/src/main/java/com/pricealert/dossier/ui/bento/BentoAiMotion.kt", ["3,577", "3,562.58", "240 candles"])
forbid("app/src/main/assets/remote/js/bento/views/ai.js", ["3,577", "3,562.58", "240 candles"])

if failures:
    print("FAIL — AI turn deck contract broken:")
    for failure in failures:
        print(" -", failure)
    sys.exit(1)
print("OK — one card per AI phase on both front ends, newest covers, deck unmounts to plain Bento chat")
