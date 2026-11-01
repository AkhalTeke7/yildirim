#!/usr/bin/env python3
"""Source guards for the two new sections: market sessions and the pre-trade sheet.

These are the mistakes that cost a build or a wrong answer, not a rendering test:

  1. a session hour table hard-coded to UTC offsets instead of each city's own zone
     (which is wrong the day London changes its clocks),
  2. a checklist whose ids or score disagree with the group list,
  3. a new screen that is not reachable — declared in the nav registry but never
     wired into the NavHost, or the other way round,
  4. a sheet that is not written to settings, so the browser and the phone would
     each keep their own copy.

Usage: python3 tools/tests/check-sessions-checklist.py
"""
from __future__ import annotations

import re
from pathlib import Path

root = Path(__file__).resolve().parents[2]
src = root / "app/src/main/java/com/pricealert/dossier"
sessions = (src / "data/sessions/MarketSessions.kt").read_text(encoding="utf-8")
checklist = (src / "data/checklist/PreTradeChecklist.kt").read_text(encoding="utf-8")
shell = (src / "ui/nav/AppScaffold.kt").read_text(encoding="utf-8")
routes = (src / "remote/FeatureRoutes.kt").read_text(encoding="utf-8")
features = (src / "remote/RemoteFeatures.kt").read_text(encoding="utf-8")
store = (src / "data/SettingsStore.kt").read_text(encoding="utf-8")
app_js = (root / "app/src/main/assets/remote/js/app.js").read_text(encoding="utf-8")

# 1. The floors are zones, never fixed offsets, and the four of them are the ones
#    the screen claims to show.
zones = re.findall(r'MarketSession\("(\w+)", "([^"]+)", "(\w+)", "([^"]+)", (\d+), (\d+)\)', sessions)
assert [entry[0] for entry in zones] == ["syd", "tyo", "ldn", "nyc"], zones
assert [entry[3] for entry in zones] == [
    "Australia/Sydney", "Asia/Tokyo", "Europe/London", "America/New_York"
], zones
code = "\n".join(
    line for line in sessions.splitlines()
    if not line.strip().startswith(("//", "*", "/*"))
)
assert "ZoneOffset.of" not in code, (
    "the phone's own zone decides the offset; no fixed offset table may creep back in"
)
assert not re.search(r'"[^"]*UTC[+-]\d', code), "no literal offset may be used as a timezone"
assert "ZoneId.systemDefault()" in sessions, "the sheet is shown in the phone's timezone"
assert "rules.getOffset(now)" in sessions, "the UTC offset is read for the request instant"
assert "Duration.between" in sessions, "windows are compared as instants, not as clock strings"

# 2. Three groups of three, distinct ids, and the score counts what it renders.
groups = re.findall(r'ChecklistGroup\(\s*id = "(\w+)",\s*title = "([A-Z]+)"', checklist)
assert groups == [("market", "MARKET"), ("setup", "SETUP"), ("risk", "RISK")], groups
item_ids = re.findall(r'ChecklistItem\("(\w+)", "([^"]+)"\)', checklist)
assert len(item_ids) == 9, item_ids
assert len({item[0] for item in item_ids}) == 9, "item ids must be unique"
assert "done == ITEMS.size" in checklist or "ready = done == ITEMS.size" in checklist, (
    "ready means the whole sheet, not a group"
)
assert "removed question cannot keep the score inflated" in checklist, (
    "unknown ids are dropped on decode"
)

# 3. Reachable: registry entry, route, NavHost destination and dashboard view.
assert 'id = "sessions"' in features and 'id = "checklist"' in features
assert '"/api/sessions"' in features and '"/api/checklist"' in features
assert 'route("/api/sessions")' in routes and 'route("/api/checklist")' in routes
assert 'composable("sessions")' in shell and 'composable("checklist")' in shell
assert 'Dest("sessions"' in shell and 'Dest("checklist"' in shell
assert "sessions: () => import('./views/sessions.js')" in app_js
assert "checklist: () => import('./views/checklist.js')" in app_js
for view in ("sessions.js", "checklist.js"):
    assert (root / "app/src/main/assets/remote/js/views" / view).is_file(), view

# 4. One sheet: settings is the only store, and a write is broadcast.
assert 'val CHECKLIST = stringPreferencesKey("pre_trade_checklist_json")' in store
assert "suspend fun setChecklist(" in store
assert "val checklist: String" in store
assert 'broadcast("checklist.changed"' in routes, "the phone tells the browser when it writes"

# The web is a renderer: it never keeps its own copy of the sheet.
checklist_js = (root / "app/src/main/assets/remote/js/views/checklist.js").read_text(encoding="utf-8")
assert "localStorage" not in checklist_js, "the sheet lives on the phone, not in the browser"
assert "api.put('/api/checklist'" in checklist_js, "every tick is a write to the phone"

# 5. The overlap is computed for the instant the view was asked about.
#    `overlap()` read a `now` it never received — the compiler's one complaint
#    once the brace that hid it was fixed. Keeping the instant explicit is also
#    what makes a rendered view reproducible.
assert "private fun overlap(" in sessions, "the overlap helper is still here"
overlap_body = sessions.split("private fun overlap(", 1)[1].split("): OverlapView", 1)[0]
assert "now: Instant" in overlap_body, (
    "overlap() must take the instant it is rendered for, not read a `now` from nowhere"
)
assert "overlap(rows, openNow, dayStart, now)" in sessions, (
    "view() must hand the same instant to the overlap that it used for the rows"
)

print("OK — sessions are zone-based, the sheet is nine ids in three groups, both screens are routed and settings is their only store")
