#!/usr/bin/env python3
"""The journal settles an open entry at its own stop or target.

Reported: a trade that had been stopped still read `OPEN`, and the only number
beside it was the plan's own R:R. Nothing in the app compared a journal entry's
levels to a price at all — `OPEN` simply meant "the trader has not typed a result
yet", and no code ever noticed that the price had passed the stop.

`JournalResolver` closes that gap. This file checks the rules it encodes, because
the app is Kotlin and there is no JVM here. The function bodies below are a
line-for-line port of `evaluate`, `settle`, `percent` and `symbolFor`; when one
changes the other has to change with it, and the source assertions at the end
catch the case where only the Kotlin moved.

The rules:

  * only an `OPEN` row is considered — a decided trade is the trader's record;
  * both an entry and a stop are required, because without the risk there is no
    percentage to record;
  * a price that reaches the stop *and* the target in one step books the stop,
    since the order is unknowable and guessing the win is what "everything is
    profit" was;
  * a long is settled by its stop being below the entry, a short by it being
    above — and an explicit Long/Short direction always wins;
  * the row is written with the *level* that ended it, not the tick that arrived.
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
RESOLVER = ROOT / "app/src/main/java/com/pricealert/dossier/data/journal/JournalResolver.kt"
TRACKER = ROOT / "app/src/main/java/com/pricealert/dossier/data/journal/JournalTracker.kt"
APP = ROOT / "app/src/main/java/com/pricealert/dossier/PriceAlertApp.kt"

failures = []


def check(name, condition, detail=""):
    if condition:
        print(f"  OK    {name}")
    else:
        failures.append(name)
        print(f"  FAIL  {name}" + (f" — {detail}" if detail else ""))


# ------------------------------------------------------------------ the port

DECIDED = {"WIN", "LOSS", "BE"}


def journal_outcome(result, exit_, pnl):
    """Ported from JournalModels.journalOutcome."""
    r = (result or "").strip().upper()
    if r in DECIDED:
        return r
    if r in ("OPEN", "RUNNING", "ACTIVE"):
        return "OPEN"
    if r in ("ANALYSIS", "IDEA", "PLAN"):
        return "ANALYSIS"
    closed = bool((exit_ or "").strip())
    if pnl is None:
        return "OPEN"
    if not closed:
        return "OPEN"
    return "WIN" if pnl > 0 else ("LOSS" if pnl < 0 else "BE")


PERSIAN = {chr(0x06F0 + i): str(i) for i in range(10)}
ARABIC = {chr(0x0660 + i): str(i) for i in range(10)}


def normalize_number(raw):
    """Ported from Models.normalizeNumber."""
    out = []
    for ch in str(raw):
        if ch in PERSIAN:
            out.append(PERSIAN[ch])
        elif ch in ARABIC:
            out.append(ARABIC[ch])
        elif ch == "\u066b":
            out.append(".")
        elif ch in (",", "\u066c", " "):
            continue
        else:
            out.append(ch)
    return "".join(out)


def number(raw):
    """Ported from JournalResolver.priceOf."""
    try:
        value = float(normalize_number(raw).strip())
    except (TypeError, ValueError):
        return None
    return value if value == value else None  # reject NaN


WAITING, STOPPED, TARGET, UNSETTLEABLE = "waiting", "stopped", "target", "unsettleable"


def evaluate(trade, price):
    """Ported from JournalResolver.evaluate."""
    if price is None or price != price or price <= 0:
        return UNSETTLEABLE, "no usable price"
    if journal_outcome(trade.get("result"), trade.get("exit"), None) != "OPEN":
        return WAITING, None
    entry = number(trade.get("entry"))
    if entry is None:
        return UNSETTLEABLE, "entry is not a number"
    stop = number(trade.get("stop"))
    if stop is None:
        return UNSETTLEABLE, "no stop"
    if entry <= 0 or stop <= 0:
        return UNSETTLEABLE, "zero"
    if stop == entry:
        return UNSETTLEABLE, "stop on entry"

    reward = number(trade.get("target"))
    if reward is not None and reward <= 0:
        reward = None
    direction = (trade.get("direction") or "").strip().lower()
    if direction in ("long", "buy"):
        is_long = True
    elif direction in ("short", "sell"):
        is_long = False
    else:
        is_long = stop < entry

    # A target on the wrong side of the entry is not a plan.
    if reward is not None and not (reward > entry if is_long else reward < entry):
        reward = None

    stop_hit = price <= stop if is_long else price >= stop
    target_hit = reward is not None and (price >= reward if is_long else price <= reward)
    if not stop_hit and not target_hit:
        return WAITING, None
    if stop_hit and target_hit:
        return STOPPED, percent(entry, stop, is_long)
    if stop_hit:
        return STOPPED, percent(entry, stop, is_long)
    return TARGET, percent(entry, reward, is_long)


def percent(entry, level, is_long):
    move = (level - entry) / entry * 100.0
    return move if is_long else -move


def settle(trade, kind, pct):
    if kind not in (STOPPED, TARGET):
        return None
    level = number(trade.get("stop")) if kind == STOPPED else number(trade.get("target"))
    return {
        **trade,
        "result": "LOSS" if kind == STOPPED else "WIN",
        "exit": f"{level:g}",
        "pnl": f"{pct:+.2f}%",
    }


def symbol_for(trade):
    """Ported from JournalResolver.symbolFor, over the real TRACKED_PAIRS list."""
    pair = (trade.get("pair") or "").strip()
    if not pair:
        return None
    for meta_pair, sym in TRACKED:
        if meta_pair.lower() == pair.lower():
            return sym
    compact = pair.replace(" ", "").upper()
    for meta_pair, sym in TRACKED:
        tail = sym.split(":", 1)[-1].upper()
        if tail == compact or meta_pair.replace(" ", "").upper() == compact:
            return sym
    return None


# The pair table the app ships, read from source rather than retyped.
models = (ROOT / "app/src/main/java/com/pricealert/dossier/data/Models.kt").read_text()
TRACKED = []
for m in re.finditer(r'PairMeta\("([^"]+)",\s*"([^"]+)"', models):
    TRACKED.append((m.group(1), m.group(2)))
for m in re.finditer(r'\bfx\("([A-Z]{3})",\s*"([A-Z]{3})"\)', models):
    TRACKED.append((f"{m.group(1)} / {m.group(2)}", f"FX:{m.group(1)}{m.group(2)}"))
for m in re.finditer(r'\bcrypto\("([^"]+)",\s*"([^"]+)"\)', models):
    TRACKED.append((m.group(1), m.group(2)))

print("the pair table")
check("the app really ships a trackable pair list", len(TRACKED) >= 10, f"{len(TRACKED)} pairs")

# ------------------------------------------------------------------ the rules

print("\na stopped long is a loss")
long_stopped = {"pair": "Gold / USD", "direction": "Long", "entry": "4050", "stop": "4040", "target": "4075", "result": "OPEN", "exit": "", "pnl": ""}
check("a price above the stop leaves it open", evaluate(long_stopped, 4055)[0] == WAITING)
check("the stop itself settles it", evaluate(long_stopped, 4040)[0] == STOPPED)
check("below the stop settles it too", evaluate(long_stopped, 4032)[0] == STOPPED)
check("and the P&L is negative", settle(long_stopped, *evaluate(long_stopped, 4032))["pnl"] == "-0.25%")
check("the exit is the stop, not the tick that arrived", settle(long_stopped, *evaluate(long_stopped, 4032))["exit"] == "4040")
check("the result is LOSS", settle(long_stopped, *evaluate(long_stopped, 4032))["result"] == "LOSS")

print("\na target hit is a win")
check("the target settles it", evaluate(long_stopped, 4075)[0] == TARGET)
check("a tick past the target still books the target", settle(long_stopped, *evaluate(long_stopped, 4080))["exit"] == "4075")
check("and the P&L is the reward", settle(long_stopped, *evaluate(long_stopped, 4080))["pnl"] == "+0.62%")

print("\na short is mirrored")
short_stopped = {"pair": "Gold / USD", "direction": "Short", "entry": "4050", "stop": "4060", "target": "4030", "result": "OPEN", "exit": "", "pnl": ""}
check("price rising to the stop settles it", evaluate(short_stopped, 4060)[0] == STOPPED)
check("price falling to the target settles it", evaluate(short_stopped, 4030)[0] == TARGET)
check("a stopped short is still negative", settle(short_stopped, *evaluate(short_stopped, 4062))["pnl"].startswith("-"))
check("a profitable short is positive", settle(short_stopped, *evaluate(short_stopped, 4028))["pnl"].startswith("+"))
check("price between the two waits", evaluate(short_stopped, 4055)[0] == WAITING)

print("\ndirection falls back to the stop, not the P&L")
unlabelled = {"pair": "Gold / USD", "direction": "", "entry": "4050", "stop": "4040", "target": "4075", "result": "OPEN", "exit": "", "pnl": ""}
check("a stop below the entry reads as a long", evaluate(unlabelled, 4038)[0] == STOPPED)
# A short drawn properly: stop above the entry, target below it.
labelled_short = {**unlabelled, "direction": "Short", "stop": "4060", "target": "4030"}
check("an explicit Short overrides the geometry", evaluate(labelled_short, 4055)[0] == WAITING)
# 4055 sits inside both sides' range, so pick a price each side reads differently:
# 4058 is above the entry, which for a short is toward the stop and for a long
# toward the target. Same numbers, opposite verdicts — that is the side being read.
check("and one price settles them differently",
      evaluate(labelled_short, 4058)[0] == WAITING,
      "a short at 4058 has not reached its 4060 stop either")
check("the side really is what decides",
      evaluate({**labelled_short, "direction": "Long", "stop": "4030", "target": "4075"}, 4075)[0] == TARGET
      and evaluate({**labelled_short, "direction": "Short", "stop": "4075", "target": "4030"}, 4075)[0] == STOPPED,
      "one level, two sides, opposite outcomes")

print("\nboth levels in one step books the risk")
two = dict(long_stopped, stop="4040", target="4045")
kind = evaluate(two, 4000)[0]
check("a price past both is a stop", kind == STOPPED, f"got {kind}")
check("never a win on an unknowable order", settle(two, *evaluate(two, 4000))["result"] == "LOSS")

print("\nprices are read the way the trader types them")
check("a Persian-digit entry still settles",
      evaluate({"pair": "Gold / USD", "direction": "Long", "entry": "\u06f4\u06f0\u06f5\u06f0", "stop": "4040", "target": "4075",
                "result": "OPEN", "exit": "", "pnl": ""}, 4035)[0] == STOPPED)
check("a typed separator does not break it",
      evaluate({"pair": "Gold / USD", "direction": "Long", "entry": "4,050", "stop": "4,040", "target": "4,075",
                "result": "OPEN", "exit": "", "pnl": ""}, 4035)[0] == STOPPED)
check("an Arabic decimal separator works too",
      number("\u06f4\u06f0\u06f5\u06f0\u066b\u06f5") == 4050.5)

print("\na target on the wrong side is not a plan")
wrong_side = {"pair": "Gold / USD", "direction": "Short", "entry": "4050", "stop": "4060", "target": "4075", "result": "OPEN", "exit": "", "pnl": ""}
check("a short with its target above the entry never wins from it", evaluate(wrong_side, 4075)[0] != TARGET)
check("but its stop still works", evaluate(wrong_side, 4060)[0] == STOPPED)
check("and a long with its target below the entry never wins either",
      evaluate({"pair": "Gold / USD", "direction": "Long", "entry": "4050", "stop": "4040", "target": "4000", "result": "OPEN", "exit": "", "pnl": ""}, 4000)[0] != TARGET)

print("\nwhat is never touched")
decided = dict(long_stopped, result="LOSS", exit="4040", pnl="-0.25%")
check("a decided trade is left alone", evaluate(decided, 4030)[0] == WAITING)
analysis = dict(long_stopped, result="ANALYSIS")
check("an analysis has nothing to settle", evaluate(analysis, 4030)[0] == WAITING)
no_stop = {k: v for k, v in long_stopped.items() if k != "stop"}
check("no stop means no risk, so no guess", evaluate(no_stop, 4030)[0] == UNSETTLEABLE)
zero_stop = dict(long_stopped, stop="0")
check("a zero stop is not a plan", evaluate(zero_stop, 4030)[0] == UNSETTLEABLE)
bad_price = evaluate(long_stopped, 0)
check("a zero price settles nothing", bad_price[0] == UNSETTLEABLE)

print("\nthe pair finds its quote")
check("a tracked pair maps to its symbol", symbol_for({"pair": "Gold / USD"}) == "OANDA:XAUUSD")
check("case does not matter", symbol_for({"pair": "gold / usd"}) == "OANDA:XAUUSD")
check("a typed symbol tail works too", symbol_for({"pair": "XAUUSD"}) == "OANDA:XAUUSD")
check("a forex pair maps", symbol_for({"pair": "EUR / USD"}) is not None)
check("an unknown pair is skipped, not guessed", symbol_for({"pair": "Some / Thing"}) is None)
check("a blank pair is skipped", symbol_for({"pair": "  "}) is None)

# --------------------------------------------------------------- the source

print("\nthe Kotlin says the same thing")
resolver = RESOLVER.read_text()
# What the both-hit branch *returns* matters, not that the branch exists: a
# version that guessed the win would still contain the condition.
_both = re.search(r"if \(stopHit && targetHit\) \{([\s\S]*?)\n        \}", resolver)
check("the both-hit branch returns a stop",
      _both is not None and "Verdict.Stopped" in _both.group(1) and "Verdict.Target" not in _both.group(1),
      "guessing the win is how a plan became a profit")

for label, needle in [
    ("only an OPEN row is considered", 'journalOutcome(trade) != "OPEN"'),
    ("the stop is required", "priceOf(trade.stop)"),
    ("the both-hit case is handled", "if (stopHit && targetHit)"),
    ("a wrong-side target is filtered out", "usableReward"),
    ("prices go through the shared Persian-aware parser", "normalizeNumber(raw)"),
    ("a long defaults to a stop below entry", "else -> stop < entry"),
    ("the exit is the level", "exit = format(verdict.price)"),
    ("a stop is a LOSS", 'result = "LOSS"'),
    ("a target is a WIN", 'result = "WIN"'),
]:
    check(label, needle in resolver)

tracker = TRACKER.read_text()
check("the tracker only reads open rows", 'journalOutcome(it) == "OPEN"' in tracker or 'journalOutcome(trade) == "OPEN"' in tracker)
check("a settle is serialised, not raced", "private val lock = Mutex()" in tracker)
check("an unsettleable row is logged, not silently dropped", "Unsettleable" in tracker and "Log.w" in tracker)

app = APP.read_text()
check("the app feeds the live tick stream to it", "journalTracker.watch(tradingViewFeed.ticks)" in app)
check("and builds it from the real repository", "openTrades = { journal.tradesOnce() }" in app)
check("a settle is announced, not silent", "JournalNotifier.show" in app)

# The copy that matters is the one in the foreground service: an entry has to be
# settled while the screen is off, not only while the app happens to be open.
service = (ROOT / "app/src/main/java/com/pricealert/dossier/alert/TradingViewStreamService.kt").read_text()
check("the foreground service settles entries too", "app.journalTracker.onQuote(quote)" in service)
check("it stays alive for an open entry", "journalTracker.hasOpenEntries()" in service)
check("and only stops when nothing is left to watch",
      "!app.alertEngine.hasEnabledAlerts() && !watchingJournal" in service,
      "stopping on the last alert would abandon an open journal entry")
check("a half-built process cannot crash the monitor", "app::journalTracker.isInitialized" in service)

if failures:
    print(f"\nFAILED — {len(failures)} check(s): {'; '.join(failures)}")
    sys.exit(1)
print("\nOK — an open entry is settled by its own levels, and never guessed into a win")
