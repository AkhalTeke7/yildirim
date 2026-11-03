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

# 2. Three groups of three as the *default* sheet, distinct ids, and the score counts
#    what it renders. The nine questions are defaults now, not the list itself.
groups = re.findall(r'ChecklistGroup\(\s*id = "(\w+)",\s*title = "([A-Z]+)"', checklist)
assert groups == [("market", "MARKET"), ("setup", "SETUP"), ("risk", "RISK")], groups
# Only the shipped sheet: `SUGGESTIONS` also constructs ChecklistItems, and it must
# never be mistaken for the default nine.
shipped = checklist.split("val SUGGESTIONS", 1)[0]
item_ids = re.findall(r'ChecklistItem\("(\w+)", "([^"]+)", "(\w+)"\)', shipped)
assert len(item_ids) == 9, item_ids
assert len({item[0] for item in item_ids}) == 9, "item ids must be unique"
assert [item[2] for item in item_ids] == [
    "market", "market", "market", "setup", "setup", "setup", "risk", "risk", "risk"
], "every default question names the group it is listed under"
assert "val DEFAULT_ITEMS: List<ChecklistItem> = GROUPS.flatMap { it.items }" in checklist, (
    "the nine shipped questions are the default sheet and nothing else"
)
assert "ready = items.isNotEmpty() && done == items.size" in checklist, (
    "ready means the whole sheet, not a group — and an empty sheet is never ready"
)

# 1b. The suggestions are an offer, not the sheet: unique ids, groups that exist, and
#     not one of them repeating a question the nine already ask.
offers = re.findall(r'ChecklistItem\("(s_\w+)", "([^"]+)", "(\w+)"\)', checklist)
assert len(offers) >= 15, f"the add section offers a bank to pick from, not one idea: {len(offers)}"
assert len({offer[0] for offer in offers}) == len(offers), "suggestion ids are unique"
assert {offer[2] for offer in offers} <= {"market", "setup", "risk"}, "every suggestion names a real group"
assert not ({offer[1].lower() for offer in offers} & {item[1].lower() for item in item_ids}), (
    "a suggestion may never repeat a question the sheet already ships"
)
assert "fun suggestions(existing: List<ChecklistItem>)" in checklist, (
    "the bank is filtered against the sheet, so nothing is offered twice"
)

# 2b. The sheet is the user's: it can be added to, renamed, emptied and restored, and
#     the score can never keep a tick whose question is gone.
for operation in (
    "fun addItem(", "fun renameItem(", "fun removeItem(", "fun withItems(",
    "fun restoreDefaults(", "fun toggle(",
):
    assert operation in checklist, f"the editable sheet still has {operation}"
assert "const val MAX_ITEMS = 40" in checklist and "const val MAX_LABEL = 60" in checklist, (
    "the list is bounded, so a paste or a loop cannot fill the settings blob"
)
removed = checklist.split("fun removeItem(", 1)[1].split("fun ", 1)[0]
assert "checked = checked - itemId" in removed, "dropping a question drops its tick with it"
swapped = checklist.split("fun withItems(", 1)[1].split("fun ", 1)[0]
assert "checked = checked.filter" in swapped, "a replaced list keeps only the ticks it still has"
assert "if (!isDefault) {" in checklist, (
    "a default sheet stores no list, so shipped questions can improve without overwriting edits"
)
assert "checked.filter { id -> items.any { it.id == id } }" in checklist, (
    "a tick that names a question no longer on the sheet is dropped on decode"
)
assert "A tick survives only while its question does" in checklist, (
    "the reason the filter exists is still written down"
)

# 2c. Both surfaces offer the edit affordances the user asked for: add, rename, remove,
#     restore the nine — plus the animated tick with a red strike.
checklist_screen = (src / "ui/checklist/ChecklistScreen.kt").read_text(encoding="utf-8")
for affordance in ("EDIT LIST", "Restore the default nine", "ChecklistEditorDialog", "Save list", "Restore defaults"):
    assert affordance in checklist_screen, f"the phone's sheet offers {affordance!r}"
assert "ADD A QUESTION" not in checklist_screen and "SUGGESTED" not in checklist_screen, (
    "the external add-question card is gone; editing lives in one dialog like the web"
)
assert "replaceItems" in checklist_screen and "withItems" in checklist_screen, (
    "the editor saves the whole list in one write, the same contract as the web"
)
assert 'RowIcon("trash"' in checklist_screen and 'RowIcon("plus"' in checklist_screen, (
    "remove and add are drawn as icons inside the editor"
)
assert "semanticsDescription(" in checklist_screen, "an icon-only control still says what it does"
assert "import com.pricealert.dossier.ui.components.DossierButton" in checklist_screen, (
    "the editor's Cancel/Restore/Save buttons resolve"
)
assert "var groups by remember(state)" in checklist_screen and "var drafts by remember" in checklist_screen, (
    "the editor keeps observable immutable snapshots, not a mutable list behind a revision counter"
)
assert "groups = groups + (group.id to" in checklist_screen and "drafts = drafts + (group.id to" in checklist_screen, (
    "list edits replace state so Compose recomposes and Kotlin never calls add/removeAt/set on a read-only List"
)
assert "animateFloatAsState" in checklist_screen and "animateColorAsState" in checklist_screen, (
    "a tick animates instead of snapping"
)
assert "drawWithContent" in checklist_screen, "the strike is drawn across the label, edge to edge"
assert "restoreDefaults" in checklist_screen and "addItem" in checklist_screen, (
    "the screen can grow and reset the sheet it renders"
)

# 3. Reachable: both are features with their own API routes, and both the app and the
#    web can draw them.
assert 'id = "sessions"' in features and 'id = "checklist"' in features
assert '"/api/sessions"' in features and '"/api/checklist"' in features
assert 'route("/api/sessions")' in routes and 'route("/api/checklist")' in routes
# `suggestions` reads the sheet's own items, so it can only be built in `checklistJson`.
# It was first pasted into the hidden-pairs payload, where `state` does not exist, and
# the build stopped on it.
checklist_payload = routes.split("private suspend fun checklistJson", 1)[1]
assert '"suggestions"' in checklist_payload, "the bank is sent with the sheet"
assert routes.count('"suggestions"') == 1, "and only once: nowhere else has a `state` to read"
assert "PreTradeChecklist.suggestions(state.items)" in checklist_payload
assert "sessions: () => import('./views/sessions.js')" in app_js
assert "checklist: () => import('./views/checklist.js')" in app_js
for view in ("sessions.js", "checklist.js"):
    assert (root / "app/src/main/assets/remote/js/views" / view).is_file(), view

# 3b. In the app they are **destinations of their own**, each with its own icon — the
#     same two pages the website's sidebar carries. They spent a while as chapters at
#     the bottom of Markets; a heading inside a scrolling list is not a place you can
#     link to, remember or go back to, which is why they came back out.
assert 'Dest("sessions", "Sessions", "clock")' in shell, (
    "market sessions is a destination, drawn with the clock the browser uses"
)
assert 'Dest("checklist", "Checklist", "checklist")' in shell, (
    "and the sheet is a destination, drawn with its checklist"
)
assert 'composable("sessions")' in shell and 'composable("checklist")' in shell, (
    "both are wired into the NavHost, not merely named in the menu"
)
for route in ("sessions", "checklist"):
    body = shell.split(f'composable("{route}")', 1)[1].split('composable("', 1)[0]
    assert "TabReveal {" in body, f"{route} builds itself from zero like every other tab"
    assert "verticalScroll(rememberScrollState())" in body, (
        f"{route} is a page here, so the page supplies the scroller the section does not"
    )
assert "SessionsSection()" in shell and "ChecklistSection()" in shell, (
    "each section is rendered whole, with its own heading"
)
assert 'route == "sessions" -> "Market Sessions"' in shell
assert 'route == "checklist" -> "Pre-trade Checklist"' in shell, (
    "the header names the page the same way the browser does"
)

# ...and Markets no longer prints them: one destination per feature, never two.
markets = (src / "ui/markets/MarketsScreen.kt").read_text(encoding="utf-8")
assert "SessionsSection" not in markets and "ChecklistSection" not in markets, (
    "Markets stopped carrying the other two pages"
)
assert "MarketsFeatureBreak" not in markets, "and the chapter divider went with them"
assert "Show them twice" not in markets

# The sections themselves take no scroll container: they are children of the Markets
# list, not pages stacked inside it.
for path, unused in (
    (src / "ui/sessions/SessionsScreen.kt", "LazyColumn("),
    (src / "ui/checklist/ChecklistScreen.kt", "LazyColumn("),
):
    text = path.read_text(encoding="utf-8")
    assert unused not in text, f"{path.name} still scrolls on its own"
    assert "fun " in text and "showHeader" in text, f"{path.name} must offer a bare section"
# One composable per section, named after it: no stray page wrappers left behind.
sessions_file = (src / "ui/sessions/SessionsScreen.kt").read_text(encoding="utf-8")
assert "fun SessionsSection(" in sessions_file and "fun SessionsScreen(" not in sessions_file
checklist_file = (src / "ui/checklist/ChecklistScreen.kt").read_text(encoding="utf-8")
assert "fun ChecklistSection(" in checklist_file and "fun ChecklistScreen(" not in checklist_file

# 4. One sheet: settings is the only store, and a write is broadcast.
assert 'val CHECKLIST = stringPreferencesKey("pre_trade_checklist_json")' in store
assert "suspend fun setChecklist(" in store
assert "val checklist: String" in store
assert 'broadcast("checklist.changed"' in routes, "the phone tells the browser when it writes"

# The web is a renderer: it never keeps its own copy of the sheet.
checklist_js = (root / "app/src/main/assets/remote/js/views/checklist.js").read_text(encoding="utf-8")
assert "localStorage" not in checklist_js, "the sheet lives on the phone, not in the browser"
assert "api.put('/api/checklist'" in checklist_js, "every tick is a write to the phone"
assert "function openEditor(" in checklist_js and "function paintEditor(" in checklist_js, (
    "the web has the same editor as the phone"
)
assert "send({ items }" in checklist_js, "the editor saves the whole list in one write"
assert "restoreDefaults: true" in checklist_js, "and can put the nine back"
assert "check-row__main" in checklist_js, "the row wrapper carries a real button inside it"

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

# 6. The map is one band and one now-rule across four lanes: the four green boxes came
#    from drawing the overlap once per track.
sessions_js = (root / "app/src/main/assets/remote/js/views/sessions.js").read_text(encoding="utf-8")
assert "session-map__lanes" in sessions_js and "session-map__names" in sessions_js, (
    "the map is two columns: cities, then the lanes"
)
lanes = sessions_js.split("session-map__lanes", 1)[1]
assert "view.overlap.segments.map" in lanes, "the overlap is painted once, from its segments"
assert "view.sessions.map(" in lanes and "session-map__track" in lanes, (
    "one track per floor, all inside the same lane stack"
)
assert lanes.count("session-overlap") >= 1 and "session-now" in lanes, (
    "one band and one now rule share the stack"
)
assert "BADGE_DOT" in sessions_js, "the pill dot is toned like the floor it names"
assert "overlap.tone" in sessions_js and ".put(\"tone\", view.overlap.tone)" in routes, (
    "the phone sends the tone, the browser does not invent one"
)

# 7. A floor that closes after midnight closes on the *next* day. Reading both clocks
#    on the same date was why New York showed CLOSED all evening while the badge above
#    it said PEAK OVERLAP — the two answers came from different arithmetic.
assert "private fun window(" in sessions, "one place builds an open/close pair"
assert "if (session.closeHour <= session.openHour) openDate.plusDays(1)" in sessions, (
    "a session that ends after midnight closes tomorrow"
)
assert "window(session, today.plusDays(offset), cityZone)" in sessions, (
    "the rows and the bars use the same pair, so a card cannot disagree with its lane"
)
assert "openNow = current != null" in sessions, "the card's word is the same test the bar uses"

# 8. The pill names one floor, so its dot wears that floor's tone — sent by the phone,
#    never guessed in the browser.
assert "val tone = when {" in sessions and "openCities.first() }?.tone" in sessions, (
    "the overlap carries the tone of the floor it names"
)
assert "tone = tone," in sessions

print(
    "OK — sessions are zone-based, midnight-crossing floors close tomorrow and are "
    "drawn as one band, the sheet is a user-edited list of nine defaults, both are "
    "destinations of their own with their own icons, and settings is their only store"
)
