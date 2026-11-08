#!/usr/bin/env python3
"""The phone's plan reader must agree with the browser's, and an open idea must
never be filed or counted as a win.

Reports: "it still cannot tell TP from stop, and counts everything as profit."
Three faults, all checked here because they live in Kotlin and there is no JVM in
this sandbox — but the invariant in each case is a source fact, not a runtime one.

  1. Level keywords were English-only, so `حد سود` / `حد ضرر` matched nothing and
     a labelled chart filed no TP and no SL. Worse, the Persian words could not
     simply be appended: `\\b` is a word boundary and Persian letters are not `\\w`
     in Kotlin's default regex mode, so `\\bحد سود\\b` can never match.
  2. The direction test compared the target against `minOf(target, stop)`, which
     is the stop whenever the target is above it — so it answered "long" for
     every level-only plan, including a short drawn with its stop on top.
  3. A plan's own reward was written into the P&L column as a positive percent.
     Any path deriving a result from the P&L sign read that as a realised profit.
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
RENDERER = ROOT / "app/src/main/java/com/pricealert/dossier/journal/JournalChartRenderer.kt"
CAPTURE = ROOT / "app/src/main/java/com/pricealert/dossier/journal/JournalCaptureService.kt"
MODELS = ROOT / "app/src/main/java/com/pricealert/dossier/ui/journal/JournalModels.kt"
SCREEN = ROOT / "app/src/main/java/com/pricealert/dossier/ui/journal/JournalScreen.kt"
JS_GEOMETRY = ROOT / "app/src/main/assets/remote/js/drawing/geometry.js"
JS_JOURNAL = ROOT / "app/src/main/assets/remote/js/views/journal.js"

failures = []


def check(name, condition, detail=""):
    if condition:
        print(f"  OK    {name}")
    else:
        print(f"  FAIL  {name}{(' — ' + detail) if detail else ''}")
        failures.append(name)


def kotlin_const(path, name):
    """The value of `private const val NAME = "..."`, with Kotlin escapes unwound."""
    source = path.read_text()
    match = re.search(rf'private const val {name} =\s*\n\s*"((?:[^"\\]|\\.)*)"', source)
    assert match, f"{name} not found in {path.name}"
    return match.group(1).replace("\\\\", "\\")


def kotlin_regex(path, name, var):
    """The pattern of `private val NAME = Regex("...")` with `$var` substituted."""
    source = path.read_text()
    match = re.search(rf'private val {name} = Regex\("((?:[^"\\]|\\.)*)"\)', source)
    assert match, f"{name} not found in {path.name}"
    body = match.group(1).replace("\\\\", "\\")
    return re.compile(body.replace(f"${var}", kotlin_const(path, var)))


print("plan reader: keywords cover both languages")
target = kotlin_regex(RENDERER, "LEVEL_TARGET", "TARGET_WORDS")
stop = kotlin_regex(RENDERER, "LEVEL_STOP", "STOP_WORDS")
entry = kotlin_regex(RENDERER, "LEVEL_ENTRY", "ENTRY_WORDS")

# Persian labels are the whole point: the UI is English but the note is the
# trader's own text.
for note in ["حد سود 4170", "حد سود", "سود", "تارگت", "هدف"]:
    check(f"'{note}' reads as a target", bool(target.search(note)))
for note in ["حد ضرر 4140", "حد ضرر", "ضرر", "استاپ"]:
    check(f"'{note}' reads as a stop", bool(stop.search(note)))
for note in ["ورود 4152", "انتری"]:
    check(f"'{note}' reads as an entry", bool(entry.search(note)))

# English still works, including the spellings a trader actually types.
for note in ["TP 4170", "T/P", "t/p", "target 4170", "take profit", "take-profit", "tp4170", "TP:4170"]:
    check(f"'{note}' reads as a target", bool(target.search(note)))
for note in ["SL 4140", "s/l", "stop 4140", "stop-loss", "invalidation"]:
    check(f"'{note}' reads as a stop", bool(stop.search(note)))

# And the words that must NOT be read as levels.
for note in ["support", "resistance", "stoppage", "targeted", "requirement"]:
    check(
        f"'{note}' is not a level",
        not target.search(note) and not stop.search(note),
        "chart jargon must not become a TP/SL",
    )
check("'re-entry' is not an entry level", not entry.search("re-entry"))

print("\nplan reader: the browser agrees with the phone")
js = JS_GEOMETRY.read_text()
check("the browser's target list carries the Persian words", "سود" in js and "تارگت" in js)
check("the browser's stop list carries the Persian words", "ضرر" in js and "استاپ" in js)

print("\nplan reader: direction follows the levels")
renderer = RENDERER.read_text()
check(
    "the reference is the entry, else the stop",
    "val reference = entry ?: stop ?: target" in renderer,
    "comparing against minOf(target, stop) always answered long",
)
check(
    "and a target below it is a short",
    'target < reference) "Short" else "Long"' in renderer,
)
check(
    "the browser uses the same rule",
    "const reference = entry ?? stop ?? target;" in JS_GEOMETRY.read_text(),
)

print("\na plan is not a result")
capture = CAPTURE.read_text()
check(
    "the plan's reward is not written into the P&L column",
    "percentFromRiskReward" not in capture,
    "a positive reward is indistinguishable from a profit",
)
check(
    "and the helper that did it is gone, not left as a trap",
    "fun percentFromRiskReward" not in capture,
)
check(
    "an entry from the chart files what the trader typed as P&L",
    "pnl = capture.pnl.trim()" in capture,
)
# …and otherwise only a *decided* box's R, never a running plan's reward. The
# plan's R:R as a positive percent is what made every idea read as a winner.
check(
    "a running plan still files no P&L",
    'verdict?.takeIf { it.closed }?.rMultiple' in capture,
    "only a trade the chart decided has a realised result",
)

models = MODELS.read_text()
check(
    "a result is only derived from P&L when a fill was recorded",
    "val closed = trade.exit.isNotBlank()" in models and '!closed -> "OPEN"' in models,
    "a positive P&L alone used to be enough to call it a win",
)

# The decided set is one shared constant now, so this checks the definition and
# the filter separately rather than grepping for a duplicated literal.
check(
    "the decided outcomes have a single definition",
    'val DECIDED_OUTCOMES: Set<String> = setOf("WIN", "LOSS", "BE")' in models,
    "two copies of the set drift apart",
)
check(
    "net profit counts only decided trades",
    "val decided = DECIDED_OUTCOMES" in models
    and ".filter { journalOutcome(it) in decided }" in models,
    "an open plan's target would otherwise be counted as realised profit",
)
check(
    "and the equity curve does the same",
    "if (journalOutcome(trade) in decided) cumulative +=" in models,
)

print("\nnothing defaults to a win")
screen = SCREEN.read_text()
check(
    "the phone's new-trade form starts undecided",
    'mutableStateOf(initial?.let(::journalOutcome) ?: "OPEN")' in screen,
    'it defaulted to "WIN", so every hand-typed trade was a profit on save',
)
check(
    "and its blank row does too",
    'result = "OPEN"' in screen,
)
journal_js = JS_JOURNAL.read_text()
check(
    "the web form starts undecided",
    "trade?.outcome || trade?.result || 'OPEN'" in journal_js,
    "it defaulted to 'WIN'",
)
# The share card is deliberately *not* held to this rule: it renders one trade the
# trader chose to share, and its existing contract reads a bare P&L as a result.
# Deciding whether a trade closed is the journal's job, not the card's.

if failures:
    print(f"\nFAILED — {len(failures)} check(s): {'; '.join(failures)}")
    sys.exit(1)
print("\nOK — TP and stop read in both languages, direction follows the levels, and a plan is never a profit")
