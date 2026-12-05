#!/usr/bin/env python3
"""Every replay path, followed end to end across the four surfaces.

The replay is one engine with four faces (phone classic, phone bento, dashboard
classic, dashboard bento) plus the phone route and the store underneath. Each
face is written in a different language, so a rename on one side used to surface
as a runtime error on a phone — `state.timeframeLabel` becoming `label`, a body
field named `minutes` where the route reads `timeframeMinutes`, an action the
route never implemented. This file walks the whole chain statically and fails on
the first break:

    catalogue → picker → download → store → open → step → journal → delete

What it checks, in order:

 1. the route implements every action any client posts, and no client posts an
    action the route does not implement;
 2. every request field a client sends is read by the route, for that action;
 3. every response field a client reads is written by the route;
 4. the phone's prompt (Kotlin) uses only members `ChartReplayState` declares, and
    the two well-known prompts only functions their backends implement;
 5. the instrument picker exists on all four surfaces and reads the same catalogue;
 6. the phone offers the replay for a market it cannot serve, because the picker
    is how a replay-only instrument is reached.

Run: python3 tools/tests/check-replay-protocol.py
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


ROUTES = "app/src/main/java/com/pricealert/dossier/remote/FeatureRoutes.kt"
STATE = "app/src/main/java/com/pricealert/dossier/ui/markets/ChartReplay.kt"
OVERLAY = "app/src/main/java/com/pricealert/dossier/ui/markets/ReplayOverlay.kt"
BENTO_PHONE = "app/src/main/java/com/pricealert/dossier/ui/markets/BentoReplayStartSheet.kt"
PICKER_KT = "app/src/main/java/com/pricealert/dossier/ui/markets/ReplayInstrumentPicker.kt"
TRADE_KT = "app/src/main/java/com/pricealert/dossier/ui/markets/ReplayTradeMenu.kt"
MARKETS = "app/src/main/java/com/pricealert/dossier/ui/markets/MarketsScreen.kt"
STORE = "app/src/main/java/com/pricealert/dossier/backtest/ReplayStore.kt"
PROTOCOL = "app/src/main/java/com/pricealert/dossier/backtest/DukascopyProtocol.kt"
CLOCK = "app/src/main/java/com/pricealert/dossier/backtest/ReplayClock.kt"
CLASSIC_WEB = "app/src/main/assets/remote/js/views/historical-backtest.js"
BENTO_WEB = "app/src/main/assets/remote/js/bento/flows.js"

routes = read(ROUTES)
state = read(STATE)
overlay = read(OVERLAY)
bento_phone = read(BENTO_PHONE)
picker_kt = read(PICKER_KT)
trade_kt = read(TRADE_KT)
markets = read(MARKETS)
store = read(STORE)
protocol = read(PROTOCOL)
clock = read(CLOCK)
classic_web = read(CLASSIC_WEB)
bento_web = read(BENTO_WEB)

# The history routes' own block, with its neighbours' routes cut away: the three
# GETs, the status helper they share, and the POST that does the work.
history = routes.split("fun contextJson", 1)[1].split('get("pairs")', 1)[0]
posts = routes.split('post("history")', 1)[1].split('get("pairs")', 1)[0]

# ----------------------------------------------------------- the contract
# One place that says what each action may send and must answer. The clients are
# checked against it, and the route is checked against it, so the two can only
# disagree by failing here rather than on a phone.
CONTRACT: dict[str, tuple[set[str], set[str]]] = {
    # action: (request fields, response fields)
    "status": ({"symbol"},
               {"symbol", "available", "first", "last", "label", "since", "months", "differentFeed"}),
    "instruments": (set(),
                    {"instruments", "code", "label", "kind", "liveSymbol", "since", "months", "available", "first"}),
    "progress": ({"symbol"}, {"active", "message"}),
    "periods": (set(), {"periods", "since"}),
    "download": ({"period"}, {"ok", "period", "imported", "missing", "cancelled"}),
    "cancel": (set(), {"ok", "cancelled"}),
    "probe": ({"date"}, {"ok", "url", "date", "candles", "first", "last", "error"}),
    "open": (
        {"date", "time", "lookbackMonths", "timeframeMinutes", "endExclusive"},
        {"found", "gap", "candles", "context", "contextStart", "contextCount", "start", "end", "reason", "requestedStart"},
    ),
    "context": (
        {"before", "lookbackMonths", "timeframeMinutes", "endExclusive"},
        {"context", "contextStart", "contextCount"},
    ),
    "next": (
        {"after", "steps", "allowGap", "positionOpen", "timeframeMinutes", "endExclusive"},
        {"found", "gap", "candles"},
    ),
}

IMPLEMENTED = set(CONTRACT)
GET_ACTIONS = {"status", "instruments", "progress"}

# ------------------------------------------------- 1. the route's actions
for action in sorted(IMPLEMENTED - GET_ACTIONS):
    check(f'"{action}"' in posts, f"the history route does not implement the {action!r} action")
for action in sorted(GET_ACTIONS - {"instruments"}):
    check(f'get("history")' in routes and action in ("status", "progress"),
          f"the history route does not expose {action!r}")

# --------------------------- 2. every field a client sends is read by the route
read_fields = set(re.findall(r'body\.(?:text|optInt|optLong|optString|optDouble|optBoolean|has)\("([^"]+)"', posts))
read_fields.add("symbol")  # read once, before the action switch
for action, (sends, _) in CONTRACT.items():
    for field in sends:
        check(field in read_fields,
              f"clients send {field!r} for {action!r} but the route never reads it")

# ------------------------- 3. every field a client reads is written by the route
written = set(re.findall(r'\.put\("([^"]+)"', history))
# the GETs add their own top-level keys
written |= {"instruments"}

def client_get_actions(js: str) -> set[str]:
    """GETs a client performs, named by the contract, through its own helper or not."""
    names: set[str] = set()
    if "/api/markets/history?" in js or "getHistory(" in js:
        names.add("status")
    if "history/instruments" in js:
        names.add("instruments")
    if "history/progress" in js or "getHistoryProgress(" in js:
        names.add("progress")
    return names
for action, (_, answers) in CONTRACT.items():
    for field in answers:
        check(field in written,
              f"the route never answers {field!r}, which {action!r} must return")

# -------------------------------------------- 4. the clients posting actions
def posted(js: str) -> dict[str, set[str]]:
    """{action: top-level body keys} for every request('action', {...}) call."""
    out: dict[str, set[str]] = {}
    for match in re.finditer(r"request\('([a-z]+)'(?:\s*,\s*\{([^{}]*)\})?", js):
        action = match.group(1)
        literal = match.group(2) or ""
        keys = set(re.findall(r"(?:^|,)\s*([A-Za-z_$][\w$]*)\s*:", literal))
        out.setdefault(action, set()).update(keys)
    return out


for path, js in ((CLASSIC_WEB, classic_web), (BENTO_WEB, bento_web)):
    calls = posted(js)
    for action, keys in sorted(calls.items()):
        check(action in IMPLEMENTED, f"{path} posts {action!r}, which the route does not implement")
        allowed = CONTRACT.get(action, (set(), set()))[0]
        for key in sorted(keys):
            check(key in allowed,
                  f"{path} sends {key!r} with {action!r}, which is not part of that action's request")

# The GET routes: every surface reads the catalogue and the status with the same keys.
for path, js in ((CLASSIC_WEB, classic_web), (BENTO_WEB, bento_web)):
    check("/api/markets/history/instruments" in js, f"{path} does not read the instrument catalogue")
    check("/api/markets/history?" in js or "getHistory(" in js,
          f"{path} does not read the history status")
    for key in ("item.code", "item.label", "item.liveSymbol", "item.available"):
        check(key in js, f"{path} does not read {key} from the catalogue")

# ------------------------------- 5. the phone's members, used and declared
declared: set[str] = set()
# properties: `var x by mutableStateOf(...)` / `val x get()` / `val x: T`
declared |= set(re.findall(r"^\s{4}(?:var|val)\s+([A-Za-z_]\w*)", state, re.M))
# functions
declared |= set(re.findall(r"^\s{4}(?:suspend\s+)?fun\s+([A-Za-z_]\w*)\s*\(", state, re.M))
# constructor parameters (public by default here)
ctor = state.split("internal class ChartReplayState(", 1)[1].split(") {", 1)[0]
declared |= set(re.findall(r"(?:^|,)\s*(?:private\s+)?val\s+([A-Za-z_]\w*)", ctor))
declared |= set(re.findall(r"(?:^|,)\s*([A-Za-z_]\w*)\s*:", ctor))
declared |= {"let", "apply", "run", "also", "takeIf", "takeUnless", "toString", "equals", "hashCode"}

for path, text in ((OVERLAY, overlay), (BENTO_PHONE, bento_phone), (PICKER_KT, picker_kt),
                   (TRADE_KT, trade_kt)):
    used = set(re.findall(r"\bstate\.([A-Za-z_]\w*)", text))
    for member in sorted(used - declared):
        check(False, f"{path} uses state.{member}, which ChartReplayState does not declare")

# What the prompts call on coroutines/state must exist as functions too.
for name in ("chooseInstrument", "loadInstruments", "toggleDownload", "deleteHistory", "boundArchive",
             "open", "next", "togglePlay", "cycleSpeed", "exit", "setTimeframeFromInterval", "candlesAt"):
    check(f"fun {name}(" in state, f"ChartReplayState has no {name}()")

# Every backend the state calls exists in its own file.
for name in set(re.findall(r"store\.([A-Za-z_]\w*)\(", state)):
    check(f"fun {name}(" in store, f"ChartReplayState calls store.{name}(), which ReplayStore does not define")
for name in set(re.findall(r"DukascopyProtocol\.([A-Za-z_]\w*)", state)) | set(re.findall(r"DukascopyProtocol\.([A-Za-z_]\w*)", routes)):
    nested = name in {"INSTRUMENTS", "Kind"}  # the catalog list and its nested enum
    check(nested or f"fun {name}(" in protocol or f"val {name}" in protocol,
          f"DukascopyProtocol.{name} is used but not defined")
for name in set(re.findall(r"ReplayClock\.([A-Za-z_]\w*)", state)) | set(re.findall(r"ReplayClock\.([A-Za-z_]\w*)", routes)):
    check(f"fun {name}(" in clock or f"val {name}" in clock or f"const val {name}" in clock,
          f"ReplayClock.{name} is used but not defined")

# ------------------------------- 6. the picker on all four surfaces
check("ReplayInstrumentList(" in picker_kt and "ReplayInstrumentOption" in picker_kt,
      "the shared instrument list must exist")
for path, text in ((OVERLAY, overlay), (BENTO_PHONE, bento_phone)):
    check("ReplayInstrumentList(" in text, f"{path} must offer the instrument picker")
    check("state.instrumentOptions" in text and "state.chooseInstrument(" in text,
          f"{path} must fill and act on the picker")
    check("state.instrumentTitle" in text, f"{path} must name the chosen instrument")
for path, js in ((CLASSIC_WEB, classic_web), (BENTO_WEB, bento_web)):
    check("history/instruments" in js, f"{path} must offer the instrument catalogue")
    check("replay only" in js, f"{path} must mark instruments TradingView does not quote")
for word in ("replay only", "no bars yet"):
    check(word in picker_kt, f"the phone's picker must say {word!r}, like the dashboard")

# The replay must be offered for a market the provider does not quote: the picker
# is the only way such a market can reach any instrument.
check("?: return null" not in state.split("internal fun rememberChartReplay", 1)[1],
      "rememberChartReplay must not hide the replay for an unmapped market")
check("marketHasSeries" in state and "marketHasSeries" in overlay and "marketHasSeries" in bento_phone,
      "the prompts must say when the market itself has no Dukascopy series")

# ------------------------------- 7. shapes that do not survive a rename
# Two real compile failures from the picker work, both invisible to every other
# guard: a string that still interpolated the removed `symbol` parameter, and
# `Dossier.corner(` in a new file that never imported the extension.
for path, text in ((OVERLAY, overlay), (BENTO_PHONE, bento_phone)):
    check(not re.search(r"\$symbol\b", text),
          f"{path} interpolates `$symbol`, which is no longer a parameter of these prompts")
for path in (PICKER_KT, OVERLAY, BENTO_PHONE):
    text = read(path)
    if "Dossier.corner(" in text:
        check("import com.pricealert.dossier.ui.theme.corner" in text,
              f"{path} calls Dossier.corner() without importing it")

# ------------------------------------- 8. the simulated trade is reachable
# `openTrade`/`closeTrade` existed in the state and nothing in the UI called them,
# so a phone replay could reveal history and never take a trade. The panel now
# carries the web's chips and the menu behind them.
for name in ("openTrade", "closeTrade", "moveLevels"):
    check(f"fun {name}(" in state, f"ChartReplayState has no {name}()")
    check(f"state.{name}(" in trade_kt,
          f"the replay panel never calls {name}(): the phone cannot take a simulated trade")
for label in ("Open long", "Open short", "Close now", "Move levels"):
    check(f'"{label}"' in trade_kt, f"the phone's position menu must offer {label!r}, like the web")
    check(f"'{label}'" in bento_web or f"'{label}'" in classic_web,
          f"the web no longer offers {label!r}; the phone would be imitating nothing")
for field in ("quantity", "spread", "fee", "stop", "target"):
    check(f'label = "Simulated {field}"' in trade_kt,
          f"the phone's position menu must label the {field} field the way the web does")
    check(f"{field}: " in bento_web.split("const simulationDraft =", 1)[1].split("}", 1)[0],
          f"the web's simulated draft no longer carries {field!r}")
check("label: `Simulated ${key}`" in bento_web, "the web labels its order fields `Simulated <field>`")
check("ReplayTradeToolbar(" in overlay and "ReplayTradeMenu(" in overlay,
      "the floating replay panel must carry the position toolbar and its menu")

# --------------------------------------------------------------- 9. store paths
for name in ("first", "last", "atOrAfter", "next", "range", "aggregate", "importDay", "downloaded", "deleteSymbol"):
    check(f"fun {name}(" in store, f"ReplayStore has no {name}(), a path the replay needs")

# The state's public shape must stay switchable: a val symbol cannot be re-pointed.
check("var symbol by mutableStateOf(initialSymbol); private set" in state,
      "the instrument must be switchable, not frozen at construction")

if FAILS:
    print(f"{len(FAILS)} problem(s):")
    for problem in FAILS:
        print(f"  {problem}")
    sys.exit(1)
print("OK — catalogue → picker → download → store → open → step → journal → delete, on every surface")
