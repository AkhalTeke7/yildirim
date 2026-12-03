#!/usr/bin/env python3
"""Several position boxes are one journal entry, and none of them may be lost.

Reported: with more than one position tool on the chart the journal could not
tell a stopped box from an open one. Two rules were wrong.

  * The combined verdict required *every* box to be closed. One stopped box
    beside one still running made the whole entry file as a blank `OPEN`, so the
    stop the chart had already printed disappeared from the journal.
  * Auto-settlement read only `entry` / `stop` / `target` — the first box's
    levels — so a multi-position entry was settled against one box and the others
    were never looked at.

What this file pins:

  * the entry stays `OPEN` until every box is closed, and the boxes that already
    closed keep their R (the entry stores every box in `positionBoxesJson`);
  * a quote or a revealed bar is offered to every open box; a box that closed is
    never read again; the entry is decided by the sum of their R once the last
    one closes;
  * a box the price never reached, or one with no stop, blocks settlement instead
    of being guessed at;
  * a result the trader typed, or a level they changed, ends the machine's say.

There is no JVM here, so the behaviour below is a line-for-line port of
`JournalResolver.evaluateBoxes` / `settle` and of the box codec; the source
assertions at the end catch the case where only the Kotlin moved.
"""
from __future__ import annotations

import json
import math
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / "app/src/main/java/com/pricealert/dossier"

failures: list[str] = []


def check(name: str, condition: bool, detail: str = "") -> None:
    if condition:
        print(f"  OK    {name}")
    else:
        failures.append(name)
        print(f"  FAIL  {name}" + (f" — {detail}" if detail else ""))


# ------------------------------------------------------------------ the codec


def parse_boxes(raw: str | None) -> list[dict]:
    """Ported from `journalPositionBoxes(raw)`."""
    if not raw or not raw.strip():
        return []
    try:
        array = json.loads(raw)
    except ValueError:
        return []
    if not isinstance(array, list):
        return []
    boxes = []
    for item in array:
        if not isinstance(item, dict):
            continue
        entry = number(item.get("entry"))
        if entry is None:
            continue
        r_multiple = number(item.get("rMultiple"))
        price = number(item.get("price"))
        price_time = item.get("priceTime")
        boxes.append({
            "t1": int(item.get("t1") or 0),
            "t2": int(item.get("t2") or 0),
            "entry": entry,
            "target": number(item.get("target")),
            "stop": number(item.get("stop")),
            "filled": item.get("filled", True) is not False,
            "closed": item.get("closed", False) is True,
            "outcome": item.get("outcome") if isinstance(item.get("outcome"), str) else "open",
            "rMultiple": r_multiple,
            "price": price,
            "priceTime": int(price_time) if isinstance(price_time, (int, float)) and price_time > 0 else None,
        })
    return boxes


def number(value) -> float | None:
    if isinstance(value, bool) or not isinstance(value, (int, float)):
        return None
    return float(value) if math.isfinite(value) else None


def encode_boxes(boxes: list[dict]) -> str:
    """Ported from `encodeJournalPositionBoxes`."""
    out = []
    for box in boxes:
        item = {
            "t1": box["t1"], "t2": box["t2"],
            "entry": box["entry"], "target": box["target"], "stop": box["stop"],
            "filled": box["filled"], "closed": box["closed"], "outcome": box["outcome"],
        }
        for key in ("rMultiple", "price"):
            if box.get(key) is not None:
                item[key] = box[key]
        if box.get("priceTime") is not None:
            item["priceTime"] = box["priceTime"]
        out.append(item)
    return json.dumps(out, separators=(",", ":"))


print("the stored boxes")
sample = [
    {"t1": 0, "t2": 180_000, "entry": 100.0, "target": 102.0, "stop": 99.0,
     "filled": True, "closed": True, "outcome": "target", "rMultiple": 2.0,
     "price": 102.0, "priceTime": 60_000},
    {"t1": 180_000, "t2": 240_000, "entry": 100.0, "target": 102.0, "stop": 99.0,
     "filled": False, "closed": False, "outcome": "open", "rMultiple": None,
     "price": None, "priceTime": None},
]
round_trip = parse_boxes(encode_boxes(sample))
check("a stored box round-trips", round_trip == sample, f"got {round_trip}")
check("an unreadable column is no boxes, never a guess", parse_boxes("{oops") == [] and parse_boxes("") == [])
check("a box without an entry is dropped", parse_boxes('[{"target":1,"stop":1}]') == [])
check("a box with no stop is kept", len(parse_boxes('[{"entry":100,"target":110,"stop":null}]')) == 1)

# ------------------------------------------------------------- the box rule


def has_levels(box: dict) -> bool:
    entry, stop, target = box["entry"], box["stop"], box["target"]
    if entry is None or stop is None or target is None:
        return False
    if entry <= 0 or stop <= 0 or target <= 0:
        return False
    return abs(entry - stop) > 0


def realised_r(boxes: list[dict]) -> float | None:
    closed = [b for b in boxes if b["closed"] and b["rMultiple"] is not None]
    if not closed:
        return None
    total = sum(b["rMultiple"] for b in closed)
    return 0.0 if abs(total) < 1e-9 else total


WAITING, PARTIAL, SETTLED, UNSETTLEABLE = "waiting", "partial", "settled", "unsettleable"


def evaluate_boxes(boxes: list[dict], low: float, high: float):
    """Ported from `JournalResolver.evaluateBoxes`."""
    if any((not b["filled"]) or not has_levels(b) for b in boxes):
        return UNSETTLEABLE, "a box was never filled, or carries no stop to measure"
    changed = False
    nxt = []
    for box in boxes:
        if box["closed"]:
            nxt.append(box)
            continue
        # The stop is the reliable hint for the side, as it is for a hand-typed row.
        is_long = box["stop"] < box["entry"]
        stop_hit = low <= box["stop"] if is_long else high >= box["stop"]
        target_usable = box["target"] > box["entry"] if is_long else box["target"] < box["entry"]
        target_hit = target_usable and (high >= box["target"] if is_long else low <= box["target"])
        if not stop_hit and not target_hit:
            nxt.append(box)
            continue
        changed = True
        # One step reaching both levels books the risk, exactly as a single row does.
        level = box["stop"] if stop_hit else box["target"]
        risk = abs(box["entry"] - box["stop"])
        r = (level - box["entry"]) * (1 if is_long else -1) / risk
        nxt.append({
            **box, "closed": True, "outcome": "stop" if stop_hit else "target",
            "rMultiple": r, "price": level,
        })
    if not changed:
        return WAITING, None
    realised = realised_r(nxt) or 0.0
    if all(b["closed"] for b in nxt):
        result = "WIN" if realised > 0 else "LOSS" if realised < 0 else "BE"
        return SETTLED, {"result": result, "percent": realised, "boxes": nxt}
    return PARTIAL, {
        "realisedR": realised, "closedCount": sum(1 for b in nxt if b["closed"]),
        "total": len(nxt), "boxes": nxt,
    }


def settle(trade: dict, kind: str, detail) -> dict | None:
    """Ported from `JournalResolver.settle`."""
    if kind == PARTIAL:
        return {**trade, "positionBoxesJson": encode_boxes(detail["boxes"]), "result": "OPEN"}
    if kind == SETTLED:
        return {
            **trade, "result": detail["result"],
            "pnl": f"{detail['percent']:+.2f}%",
            "positionBoxesJson": encode_boxes(detail["boxes"]),
        }
    return None


def box(t1=0, t2=180_000, entry=100.0, target=110.0, stop=90.0, **over) -> dict:
    base = {
        "t1": t1, "t2": t2, "entry": entry, "target": target, "stop": stop,
        "filled": True, "closed": False, "outcome": "open",
        "rMultiple": None, "price": None, "priceTime": None,
    }
    base.update(over)
    return base


print("\na stopped box beside a running one keeps its stop")
# Two boxes at the same price with different stops, so one quote can stop one and
# leave the other: the first risks 10 for 20, the second risks 5 for 10.
trade = {"pair": "Gold / USD", "direction": "Long", "result": "OPEN", "exit": "", "pnl": "",
         "positionBoxesJson": encode_boxes([
             box(target=120.0),
             box(t1=180_000, t2=240_000, target=110.0, stop=95.0),
         ])}
kind, detail = evaluate_boxes(parse_boxes(trade["positionBoxesJson"]), 92.0, 92.0)
check("the quote stops the first box", kind == PARTIAL, f"got {kind}")
check("the entry is not decided yet", detail["closedCount"] == 1 and detail["total"] == 2)
check("and the stop is kept as −1R", detail["realisedR"] == -1.0, f"got {detail['realisedR']}")
partial_row = settle(trade, kind, detail)
check("the row is saved while it is still OPEN", partial_row["result"] == "OPEN" and partial_row["pnl"] == "")
check("and the stopped box is stored as closed",
      [b["closed"] for b in parse_boxes(partial_row["positionBoxesJson"])] == [False, True])
check("with its own outcome and price",
      parse_boxes(partial_row["positionBoxesJson"])[1]["outcome"] == "stop"
      and parse_boxes(partial_row["positionBoxesJson"])[1]["price"] == 95.0)

print("\nthe rest of the group settles the entry")
kind2, detail2 = evaluate_boxes(parse_boxes(partial_row["positionBoxesJson"]), 121.0, 121.0)
check("the second box reaches its target", kind2 == SETTLED, f"got {kind2}")
check("the entry is the sum of both boxes", detail2["percent"] == 1.0, f"got {detail2['percent']}")
check("a positive sum is a WIN", detail2["result"] == "WIN")
final_row = settle(partial_row, kind2, detail2)
check("the row files as a result at 1R = 1%", final_row["result"] == "WIN" and final_row["pnl"] == "+1.00%")
check("a closed box is never read again",
      evaluate_boxes(parse_boxes(final_row["positionBoxesJson"]), 50.0, 500.0)[0] == WAITING)

print("\nnothing is guessed")
check("a price between the levels waits", evaluate_boxes([box(), box()], 95.0, 105.0)[0] == WAITING)
both = evaluate_boxes([box(stop=95.0, target=96.0)], 90.0, 100.0)
check("one bar reaching both books the stop", both[0] == SETTLED and both[1]["result"] == "LOSS" and both[1]["percent"] == -1.0)
check("a box that was never filled blocks settlement",
      evaluate_boxes([box(), box(filled=False)], 50.0, 500.0)[0] == UNSETTLEABLE)
check("a box with no stop blocks settlement",
      evaluate_boxes([box(), box(stop=None)], 50.0, 500.0)[0] == UNSETTLEABLE)
short = evaluate_boxes([box(entry=100.0, target=90.0, stop=110.0)], 111.0, 111.0)
check("a short box stops on its own side", short[0] == SETTLED and short[1]["percent"] == -1.0)
short_target = evaluate_boxes([box(entry=100.0, target=90.0, stop=110.0)], 89.0, 89.0)
check("and reaches its target the other way", short_target[0] == SETTLED and short_target[1]["percent"] == 1.0)
wrong_side = evaluate_boxes([box(entry=100.0, target=80.0, stop=90.0)], 120.0, 120.0)
check("a long with its target below the entry never wins from it",
      wrong_side[0] == WAITING, f"got {wrong_side}")
check("but its stop still works",
      evaluate_boxes([box(entry=100.0, target=80.0, stop=90.0)], 89.0, 89.0)[0] == SETTLED)
flat = evaluate_boxes([box(), box(entry=100.0, target=90.0, stop=110.0)], 112.0, 112.0)
check("a target and a stop cancel to a breakeven", flat[0] == SETTLED and flat[1]["result"] == "BE" and flat[1]["percent"] == 0.0)

# --------------------------------------------------------------- the source

print("\nthe Kotlin says the same thing")
entity = (JAVA / "data/db/DossierDatabase.kt").read_text()
check("TradeEntity has a column for every box", re.search(r"val positionBoxesJson:\s*String", entity) is not None)
check("the column defaults to an empty list",
      '@ColumnInfo(defaultValue = "\'[]\'") val positionBoxesJson' in entity)
check("the database version moved with the schema", re.search(r"version\s*=\s*14", entity) is not None)
check("a migration adds the column",
      "ALTER TABLE trades ADD COLUMN positionBoxesJson TEXT NOT NULL DEFAULT '[]'" in entity)
check("and the migration is registered",
      re.search(r"addMigrations\([^)]*MIGRATION_13_14", entity, re.S) is not None)

verdict = (JAVA / "journal/JournalPositionVerdict.kt").read_text()
check("a closed box keeps its R while a sibling runs",
      "PositionTrace(0, 0, Double.NaN, false, PositionOutcome.OPEN, realised)" in verdict)
check("the group is only decided when every box is closed",
      "val allClosed = states.all { it.closed && it.rMultiple?.isFinite() == true }" in verdict)
check("a box the price never reached is not filled", "filled = trace != null" in verdict)

capture = (JAVA / "journal/JournalCaptureService.kt").read_text()
check("the capture files the group",
      "journalPositionGroup(capture.drawings, capture.candles, barInterval, isReplayCapture)" in capture)
check("and stores every box of a multi-position entry",
      'positionBoxesJson = group?.takeIf { it.combined }?.let { encodeJournalPositionBoxes(it.boxes) } ?: "[]"' in capture)
check("a partly closed group still files as OPEN", 'verdict?.closed != true -> "OPEN"' in capture)
check("and carries no P&L until it is decided", "verdict?.takeIf { it.closed }?.rMultiple" in capture)

resolver = (JAVA / "data/journal/JournalResolver.kt").read_text()
check("a quote is offered to every box",
      "journalPositionBoxes(trade.positionBoxesJson).takeIf { it.isNotEmpty() }?.let { boxes ->\n            return evaluateBoxes(boxes, price, price)" in resolver)
check("so is a revealed bar",
      "journalPositionBoxes(trade.positionBoxesJson).takeIf { it.isNotEmpty() }?.let { boxes ->\n            return evaluateBoxes(boxes, low, high)" in resolver)
check("a closed box is never read again", "if (box.closed) box else {" in resolver)
check("one step reaching both levels books the stop", "val level = if (stopHit) box.stop else box.target" in resolver)
check("a wrong-side target is ignored", "val targetHit = box.targetUsable &&" in resolver)
check("the side comes from the stop, not the target", "val isLong: Boolean get() = stop < entry" in
      (JAVA / "data/journal/JournalPositionBoxes.kt").read_text())
check("an unfilled box blocks settlement",
      'Verdict.Unsettleable("a box was never filled, or carries no stop to measure")' in resolver)
check("a partial step keeps the row OPEN", "is Verdict.Partial -> trade.copy(positionBoxesJson = verdict.boxesJson)" in resolver)
check("a settled group files the sum of R",
      "is Verdict.Settled -> trade.copy(" in resolver and "pnl = formatPercent(verdict.percent)" in resolver)
check("the replay carries the row through every bar",
      "if (journalOutcome(row) != \"OPEN\") break" in resolver and "if (row === trade) continue" in resolver)

tracker = (JAVA / "data/journal/JournalTracker.kt").read_text()
check("the tracker saves a partly closed group", "if (journalOutcome(stored) != \"OPEN\") {" in tracker)
check("but only announces a decided row", "settled += stored" in tracker and "onSettled(stored)" in tracker)

routes = (JAVA / "remote/FeatureRoutes.kt").read_text()
check("the API accepts the boxes", 'body.has("boxes") && !body.isNull("boxes")' in routes)
check("a decided row never keeps the machine's boxes", 'result != "OPEN" || levelsChanged -> "[]"' in routes)
check("changed levels end the machine's say",
      "(entry != initial.entry || stop != initial.stop || target != initial.target)" in routes)
check("the row stores them", "positionBoxesJson = positionBoxesJson," in routes)
remote = (JAVA / "remote/RemoteJson.kt").read_text()
check("the API returns the boxes",
      '.put("boxes", journalPositionBoxesArray(journalPositionBoxes(trade.positionBoxesJson)))' in remote)
repo = (JAVA / "data/journal/JournalRepository.kt").read_text()
check("a backup carries the boxes",
      '.put("boxes", journalPositionBoxesArray(journalPositionBoxes(trade.positionBoxesJson)))' in repo)
check("and a restore reads them back", 'obj.optJSONArray("boxes")' in repo)
editor = (JAVA / "ui/journal/JournalScreen.kt").read_text()
check("the phone's editor drops stale boxes",
      'positionBoxesJson = if (outcome == "OPEN" && entry.trim() == initial?.entry &&' in editor)

models = (JAVA / "ui/journal/JournalModels.kt").read_text()
check("the card can read what a partly closed group earned", "fun journalPartial(trade: TradeEntity): JournalPartial?" in models)
check("and only while the entry is open", 'if (journalOutcome(trade) != "OPEN") return null' in models)
screen = (JAVA / "ui/journal/JournalScreen.kt").read_text()
bento = (JAVA / "ui/journal/JournalBentoPresentation.kt").read_text()
detail = (JAVA / "ui/bento/BentoDossierDetail.kt").read_text()
check("the Classic journal shows it", screen.count("journalPartial(trade)") >= 3, f"{screen.count('journalPartial(trade)')} sites")
check("the Bento journal shows it", bento.count("journalPartial(trade)") >= 2, f"{bento.count('journalPartial(trade)')} sites")
check("the Bento dossier shows it", "journalPartial(trade)?.let { journalPartialText(it) }" in detail)
sheets = (JAVA / "ui/journal/SendToJournalSheet.kt").read_text()
check("both send sheets read the group", sheets.count("journalPositionGroup(drawings, candles, intervalMs, isReplay)") == 2)
check("and both say what a partly closed group earned",
      "group?.takeIf { it.partial }?.let { partial ->" in sheets
      and "val partial = group?.takeIf { it.partial }" in sheets)

print("\nthe browser says the same thing")
web = ROOT / "app/src/main/assets/remote/js"
result = (web / "drawing/journal-position-result.js").read_text()
check("a partly closed group keeps the closed boxes' R",
      "outcome: allClosed ? 'combined' : closed.length ? 'partial' : 'open'" in result)
check("and is only decided when every box is closed", "closed: allClosed," in result)
check("the browser's verdict carries every box", "boxes," in result and "closedCount: closed.length," in result)
values = (web / "journal-values.js").read_text()
check("the web card can read what a partly closed group earned", "export function partialPnl(trade)" in values)
for name in ("views/send-to-journal.js", "bento/flows.js"):
    source = (web / name).read_text()
    check(f"{name} files every box",
          "boxes: verdict?.combined && Array.isArray(verdict.boxes) ? verdict.boxes : undefined," in source)
    check(f"{name} says what a partly closed group earned", "verdict?.outcome === 'partial'" in source)

if failures:
    print(f"\nFAILED — {len(failures)} check(s): {'; '.join(failures)}")
    sys.exit(1)
print("\nOK — several position boxes are one entry: the closed ones keep their result, and every box settles it")
