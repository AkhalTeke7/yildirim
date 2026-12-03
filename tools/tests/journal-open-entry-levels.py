#!/usr/bin/env python3
"""An open entry must not look like a closed one.

Reported: an entry sent from the chart showed the stop **and** a take-profit
**and** `OPEN` at the same time. The cause was in the filing code, not the
detection code: `exit` was filled from the position tool's *target*, so a trade
that had not closed carried a fill that never happened. The card then printed
ENTRY / STOP / EXIT on something whose outcome was still `OPEN`.

These are source-level checks because the app is Kotlin: there is no JVM here,
and the invariant is structural — which field each number lands in.
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
CAPTURE = ROOT / "app/src/main/java/com/pricealert/dossier/journal/JournalCaptureService.kt"
ENTITY = ROOT / "app/src/main/java/com/pricealert/dossier/data/db/DossierDatabase.kt"
CARD = ROOT / "app/src/main/java/com/pricealert/dossier/ui/journal/JournalShareCard.kt"
REPO = ROOT / "app/src/main/java/com/pricealert/dossier/data/journal/JournalRepository.kt"
EDITOR = ROOT / "app/src/main/java/com/pricealert/dossier/ui/journal/JournalScreen.kt"
ROUTES = ROOT / "app/src/main/java/com/pricealert/dossier/remote/FeatureRoutes.kt"
REMOTE = ROOT / "app/src/main/java/com/pricealert/dossier/remote/RemoteJson.kt"
WEB = ROOT / "app/src/main/assets/remote/js/views/journal.js"

failures = []


def check(name, condition, detail=""):
    if condition:
        print(f"  OK    {name}")
    else:
        print(f"  FAIL  {name}{(' — ' + detail) if detail else ''}")
        failures.append(name)


def trade_block():
    """The TradeEntity(...) construction in the capture service, as one string."""
    source = CAPTURE.read_text()
    start = source.index("val trade = TradeEntity(")
    return source[start:source.index("return try", start)]


print("journal: an open entry has no exit")
block = trade_block()

# The phantom fill was `exit = position.target`. Now the only exit a capture may
# file is one the chart *decided*: the level that ended the box inside its own
# clock. A target the trade never reached must still never become a fill.
check(
    "exit is never the plan's target",
    "position?.target" not in re.search(r"\bexit\s*=\s*([^\n]*)", block).group(1),
    "a target the price never reached cannot be a fill",
)
check(
    "exit is the level the position clock decided on",
    "verdict?.takeIf { it.closed }" in block,
    "a decided box has a real exit; a running one stays blank",
)
check(
    "the plan's target goes to its own field",
    'target = position?.target' in block,
    "the number belongs somewhere the card can label TARGET",
)
check(
    "a running position is still OPEN",
    'verdict?.closed != true -> "OPEN"' in block,
    "a position tool still in progress is not a win",
)
check(
    "a stopped position files as LOSS instead of OPEN",
    'verdict.outcome == PositionOutcome.STOP -> "LOSS"' in block,
    "this is the whole point: a stopped setup must not read as open",
)

# The clock itself is exercised in `tools/tests/native-position-trace/` and
# `tools/tests/chart-position-trace.mjs`; this file only guards the capture wiring.
capture_src = CAPTURE.read_text()
group_src = (ROOT / "app/src/main/java/com/pricealert/dossier/journal/JournalPositionVerdict.kt").read_text()
check(
    "the capture reads the box's own clock",
    "journalPositionGroup(capture.drawings, capture.candles, barInterval, isReplayCapture)" in capture_src
    and "endTime = if (replay) null else box.t2" in group_src,
    "without the right edge the box has no clock and every trade stays open",
)
check(
    "and measures bars with the timeframe the capture already records",
    "intervalMsOf(capture)" in capture_src,
    "the clock must read the same bars the chart drew",
)

print("\njournal: the target field exists end to end")

# The entity has a column for it, next to the stop that was added the same way.
entity = ENTITY.read_text()
check(
    "TradeEntity has a target column",
    re.search(r"val target:\s*String", entity) is not None,
    "without a field of its own the number has to squat in exit",
)
check(
    "the database version was bumped for it",
    re.search(r"version\s*=\s*1[3-9]", entity) is not None,
    "Room throws at runtime if the version does not move with the schema",
)
check(
    "a migration adds the column",
    "ALTER TABLE trades ADD COLUMN target TEXT NOT NULL DEFAULT ''" in entity,
    "an upgrade must not drop the trader's existing entries",
)
check(
    "the migration is registered",
    re.search(r"addMigrations\([^)]*MIGRATION_12_13", entity, re.S) is not None,
    "an unregistered migration is never run",
)

# Backup and restore must round-trip it, or a restore silently loses the target.
repo = REPO.read_text()
check("export writes the target", '.put("target", trade.target)' in repo)
check("import reads the target", 'target = obj.optString("target")' in repo)

print("\njournal: the card labels a plan as a plan")

card = CARD.read_text()
check(
    "only a closed trade prints EXIT",
    'if (closed) "EXIT" else "TARGET"' in card,
    "an open entry was printing EXIT for a price it had not reached",
)
check(
    "closed means WIN, LOSS or BE",
    'result == "WIN" || result == "LOSS" || result == "BE"' in card,
)

print("\njournal: the editor shows both numbers")

editor = EDITOR.read_text()
check(
    "the editor has a Target field",
    re.search(r'DossierTextField\(target,', editor) is not None,
)
check(
    "the editor keeps them apart when saving",
    "target = target.trim()," in editor and "exit = exit.trim()," in editor,
)

print("\njournal: the web journal matches the phone")

web = WEB.read_text()
check(
    "the web detail shows Target while a trade is open",
    "kvCell('Target', trade.target" in web,
    "it printed Exit for a price that had not been reached",
)
check(
    "and Exit once it is settled",
    "kvCell('Exit', trade.exit" in web,
)
check(
    "the web editor collects a Target",
    "label: 'Target'" in web,
)
check(
    "the phone's API returns the target to the web journal",
    '.put("target", trade.target)' in REMOTE.read_text(),
)
check(
    "and accepts one back when the web editor saves",
    'target = field("target"' in ROUTES.read_text(),
    "a field the API ignores is a field that silently vanishes",
)

# ---------------------------------------------------------------- the web path
#
# The phone's capture was fixed above; the *web* send-to-journal sheet kept both
# bugs for longer, and it is the one that produced the reported row: a stopped
# trade sitting at OPEN with "+2.37%" beside it. It wrote the plan's target into
# `exit` and its R:R into `pnl` as a percent.
CAPTURE_JS = ROOT / "app/src/main/assets/remote/js/views/send-to-journal.js"
capture_js = CAPTURE_JS.read_text()
check(
    "the web capture files a decided exit, and blank while it is running",
    "exit: decided && Number.isFinite(verdict.price) ? number(verdict.price) : ''" in capture_js,
    "the chart's own verdict is the fill; a running box files no exit",
)
check(
    "the web capture files the target in its own field",
    "target: target != null ? number(target) : ''" in capture_js,
)
check(
    "and no longer writes the R:R into pnl",
    "pnl: ratio ?" not in capture_js,
    "the plan's reward is not a realised percentage",
)
check(
    "the web capture only files a P&L for a decided trade",
    "pnl: decided && Number.isFinite(verdict.rMultiple)" in capture_js,
    "a plan's reward is still not a realised percentage",
)
check(
    "the R:R still lands in the risk field",
    "risk: ratio ?" in capture_js,
)

# ------------------------------------------------------- realised money only
#
# `analyzeJournal` filtered net/gross/equity on `decided` but left four other
# sums unfiltered: the calendar day totals, the strategy/pair/session buckets,
# the weekday buckets and the long/short split. An open plan's reward therefore
# still reached the day figure behind the "Best day" KPI and the attribution
# tables, which is the "it counts the R:R as profit" half of the report.
MODELS = ROOT / "app/src/main/java/com/pricealert/dossier/ui/journal/JournalModels.kt"
models = MODELS.read_text()
for label, needle in [
    ("the calendar day total", "val money = if (journalOutcome(trade) in decided)"),
    ("the bucket P&L", "val values = rows.filter { journalOutcome(it) in decided }"),
    ("the long/short split", "longTrades.filter { journalOutcome(it) in decided }.sumOf"),
]:
    check(f"{label} counts only a decided trade", needle in models)
check(
    "and every bucket sum goes through that filter",
    models.count("val values = rows.filter { journalOutcome(it) in decided }") == 2,
    "a second, unfiltered bucket sum would readmit an open plan's reward",
)

# ------------------------------------------------------- what a row may print
#
# The existing trade on the device still holds the bad columns, so the display
# has to be honest on its own: a dash until the trade is decided. That fixes the
# reported row without a data migration.
screen = (ROOT / "app/src/main/java/com/pricealert/dossier/ui/journal/JournalScreen.kt").read_text()
check(
    "the phone card prints a P&L only for a decided trade",
    "journalPnl(trade.pnl).takeIf { outcome in DECIDED_OUTCOMES }" in screen,
)
check(
    "and the collapsed analysis row does the same",
    "journalPnl(trade.pnl).takeIf { rowOutcome in DECIDED_OUTCOMES }" in screen,
)
check(
    "the decided outcomes are one shared constant",
    'val DECIDED_OUTCOMES: Set<String> = setOf("WIN", "LOSS", "BE")' in models,
    "two copies of the set drift apart",
)
check(
    "and no inline duplicate of it is left behind",
    'in setOf("WIN", "LOSS", "BE")' not in models,
)
web_journal = (ROOT / "app/src/main/assets/remote/js/views/journal.js").read_text()
check(
    "the web row prints a P&L only for a decided trade",
    "function decidedPnl(trade)" in web_journal and "decidedPnl(trade) == null ? '—'" in web_journal,
)
check(
    "and the dossier detail's P/L cell follows the same rule",
    "DECIDED_OUTCOMES.includes(String(trade.outcome || trade.result || '').toUpperCase())" in web_journal,
)

if failures:
    print(f"\nFAILED — {len(failures)} check(s): {'; '.join(failures)}")
    sys.exit(1)
print("\nOK — an open entry carries a target, never a phantom exit, and the card says which is which")
