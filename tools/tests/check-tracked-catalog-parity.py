#!/usr/bin/env python3
"""Guards that the live watchlist and the backtest catalog are one market list.

The user asked for the markets that exist in TradingView but were missing from
the watchlist, and the markets that exist for backtest but were missing too.
Both lists now have to stay in step, or the app goes back to three overlapping
subsets — a pair that can be replayed but not watched, or watched but not
replayed. This guard reads both lists from source (never retyped) and proves:

  1. every catalog instrument with a live TradingView symbol is watched
  2. every watched symbol is one the catalog can replay
  3. the replay-only remainder is exactly the five documented exceptions
  4. no symbol or label is listed twice, and every family is a known one
  5. the two enums (`PairKind`, `DukascopyProtocol.Kind`) name the same families
  6. the wire row carries the family, and both web pickers group by it
  7. the quote socket subscribes in one message, and the scanner fallback knows
     the futures exchanges the energy symbols live on

Run: python3 tools/tests/check-tracked-catalog-parity.py
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
KOTLIN = ROOT / "app/src/main/java/com/pricealert/dossier"
WEB = ROOT / "app/src/main/assets/remote"

models = (KOTLIN / "data/Models.kt").read_text(encoding="utf-8")
protocol = (KOTLIN / "backtest/DukascopyProtocol.kt").read_text(encoding="utf-8")
quote_feed = (KOTLIN / "data/local/TradingViewQuoteFeed.kt").read_text(encoding="utf-8")
price_api = (KOTLIN / "data/local/PriceApi.kt").read_text(encoding="utf-8")
remote_json = (KOTLIN / "remote/RemoteJson.kt").read_text(encoding="utf-8")
markets_view = (WEB / "js/views/markets.js").read_text(encoding="utf-8")
bento_picker = (WEB / "js/bento/market-instrument.js").read_text(encoding="utf-8")
bento_css = (WEB / "styles/bento.css").read_text(encoding="utf-8")

problems: list[str] = []


def fail(message: str) -> None:
    problems.append(message)


def split_args(raw: str) -> list[str]:
    """Split a Kotlin argument list on top-level commas."""
    out, depth, current, quote = [], 0, "", None
    for ch in raw:
        if quote:
            current += ch
            if ch == quote:
                quote = None
            continue
        if ch in '"\'':
            quote = ch
            current += ch
            continue
        if ch in "([<":
            depth += 1
        elif ch in ")]>":
            depth -= 1
        if ch == "," and depth == 0:
            out.append(current.strip())
            current = ""
            continue
        current += ch
    if current.strip():
        out.append(current.strip())
    return out


def unquote(value: str) -> str | None:
    value = value.strip()
    if value == "null":
        return None
    match = re.fullmatch(r'"([^"]*)"', value)
    return match.group(1) if match else value


def calls(block: str, name: str) -> list[list[str]]:
    """Every `name(…)` in a block, as its argument list."""
    found = []
    for match in re.finditer(rf"\b{re.escape(name)}\(", block):
        start = match.end()
        depth, index, quote = 1, start, None
        while index < len(block) and depth:
            ch = block[index]
            if quote:
                if ch == quote:
                    quote = None
            elif ch in '"\'':
                quote = ch
            elif ch == "(":
                depth += 1
            elif ch == ")":
                depth -= 1
            index += 1
        found.append(split_args(block[start:index - 1]))
    return found


def tracked_block() -> str:
    return models.split("val TRACKED_PAIRS = listOf(", 1)[1].split("\n)", 1)[0]


def catalog_block() -> str:
    return protocol.split("val INSTRUMENTS: List<ReplayInstrument> = listOf(", 1)[1].split("\n    )", 1)[0]


# ---- 1/2/4. the watched list, resolved through its own helpers --------------
watched: list[dict[str, str]] = []
block = tracked_block()
for args in calls(block, "metal"):
    watched.append({"label": unquote(args[1]), "symbol": f"OANDA:{unquote(args[0])}", "kind": "metal"})
for args in calls(block, "index"):
    watched.append({"label": unquote(args[1]), "symbol": f"OANDA:{unquote(args[0])}", "kind": "index"})
for args in calls(block, "fx"):
    base, quote = unquote(args[0]), unquote(args[1])
    watched.append({"label": f"{base} / {quote}", "symbol": f"FX_IDC:{base}{quote}", "kind": "fx"})
for args in calls(block, "energy"):
    watched.append({"label": unquote(args[1]), "symbol": unquote(args[0]), "kind": "energy"})
for args in calls(block, "crypto"):
    watched.append({"label": unquote(args[0]), "symbol": unquote(args[1]), "kind": "crypto"})

if not watched:
    fail("TRACKED_PAIRS could not be parsed — the helper calls changed shape")

watched_symbols = [row["symbol"] for row in watched]
watched_labels = [row["label"] for row in watched]
for symbol in {s for s in watched_symbols if watched_symbols.count(s) > 1}:
    fail(f"a symbol is watched twice: {symbol}")
for label in {l for l in watched_labels if watched_labels.count(l) > 1}:
    fail(f"a label is watched twice: {label}")

# ---- the replay catalog, resolved the same way ------------------------------
catalog: list[dict[str, str | None]] = []
cblock = catalog_block()
for args in calls(cblock, "fx"):
    base, quote = unquote(args[0]), unquote(args[1])
    live = unquote(args[2]) if len(args) > 2 else f"FX_IDC:{base}{quote}"
    catalog.append({"code": f"{base}{quote}", "label": f"{base} / {quote}", "live": live, "kind": "fx"})
for args in calls(cblock, "metal"):
    catalog.append({"code": unquote(args[0]), "label": unquote(args[1]), "live": unquote(args[2]), "kind": "metal"})
for args in calls(cblock, "energy"):
    live = unquote(args[2]) if len(args) > 2 else None
    catalog.append({"code": unquote(args[0]), "label": unquote(args[1]), "live": live, "kind": "energy"})
for args in calls(cblock, "index"):
    catalog.append({"code": unquote(args[0]), "label": unquote(args[1]), "live": unquote(args[2]), "kind": "index"})
for args in calls(cblock, "crypto"):
    catalog.append({"code": unquote(args[0]), "label": unquote(args[1]), "live": unquote(args[2]), "kind": "crypto"})

if not catalog:
    fail("the replay catalog could not be parsed — the helper calls changed shape")

live_symbols = {row["live"] for row in catalog if row["live"]}
missing_from_watchlist = sorted(live_symbols - set(watched_symbols))
for symbol in missing_from_watchlist:
    fail(f"the catalog quotes {symbol} live but the watchlist does not carry it")

catalog_live = {row["live"] for row in catalog if row["live"]}
for symbol in sorted(set(watched_symbols) - catalog_live):
    fail(f"{symbol} is watched but the replay catalog cannot replay it")

# ---- 3. the replay-only remainder is the documented one ---------------------
REPLAY_ONLY = {"DIESELCMDUSD", "ESPIDXEUR", "ITAIDXEUR", "CHEIDXCHF", "EOSUSD"}
replay_only = {row["code"] for row in catalog if not row["live"]}
if replay_only != REPLAY_ONLY:
    fail(f"replay-only instruments changed: extra {sorted(replay_only - REPLAY_ONLY)}, "
         f"now live {sorted(REPLAY_ONLY - replay_only)} — update this guard deliberately")

# ---- 5. both enums name the same families -----------------------------------
pair_kind = re.search(r"enum class PairKind \{ ([^}]+) \}", models)
duka_kind = re.search(r"enum class Kind \{ ([^}]+) \}", protocol)
if not pair_kind or not duka_kind:
    fail("one of the family enums is missing")
else:
    left = {name.strip() for name in pair_kind.group(1).split(",") if name.strip()}
    right = {name.strip() for name in duka_kind.group(1).split(",") if name.strip()}
    if left != right:
        fail(f"PairKind {sorted(left)} and DukascopyProtocol.Kind {sorted(right)} must name the same families")
known_kinds = {n.strip() for n in pair_kind.group(1).split(",")} if pair_kind else set()
for row in watched:
    if row["kind"].upper() not in known_kinds:
        fail(f"{row['symbol']} wears an unknown family: {row['kind']}")

# ---- 6. the family travels to the browser and both pickers group by it ------
if '.put("kind", meta.kind.name.lowercase' not in remote_json:
    fail("RemoteJson.pair must send the family, or the pickers cannot group")
for needle, label in (
    ("const INSTRUMENT_FAMILIES = ['metal', 'index', 'fx', 'energy', 'crypto'];", "the classic picker knows the families"),
    ("el('optgroup',", "the classic picker groups its <select> with optgroups"),
    ("function instrumentFamilies(list) {", "…through one grouping helper"),
):
    if needle not in markets_view:
        fail(f"views/markets.js: {label}")
for needle, label in (
    ("const FAMILIES = ['metal', 'index', 'fx', 'energy', 'crypto'];", "the Bento sheet knows the families"),
    ("function familiesOf(pairs) {", "…through one grouping helper"),
    ("class: 'b-instrument-group'", "the Bento sheet renders a section per family"),
    ("class: 'b-instrument-group__label'", "…with a family label"),
):
    if needle not in bento_picker:
        fail(f"market-instrument.js: {label}")
if ".b-instrument-group__label {" not in bento_css or ".b-instrument-group__rows {" not in bento_css:
    fail("bento.css must style the family sections")

# ---- 7. the feed and the scanner cope with ~100 markets ---------------------
if "TRACKED_PAIRS.forEach { pair ->" in quote_feed and "quote_add_symbols" in quote_feed:
    fail("the quote socket must subscribe in one message, not one per symbol")
if 'send("quote_add_symbols", addSymbols)' not in quote_feed:
    fail("the quote socket must send one batched quote_add_symbols")
if '"futures"' not in price_api or "NYMEX" not in price_api:
    fail("PriceApi.marketOf must know the futures exchanges the energy symbols live on")

if problems:
    for line in problems:
        print(f"  {line}")
    print(f"{len(problems)} problem(s)")
    sys.exit(1)

families = {}
for row in watched:
    families[row["kind"]] = families.get(row["kind"], 0) + 1
summary = ", ".join(f"{count} {kind}" for kind, count in sorted(families.items()))
print(f"OK — one market list: {len(watched)} watched instruments ({summary}), "
      f"{len(catalog)} replayable, {len(REPLAY_ONLY)} replay-only by design")
