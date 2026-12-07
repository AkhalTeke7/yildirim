#!/usr/bin/env python3
"""Guards for the phone's navigation bar and the page entrance.

Three things were wrong and each of them is easy to put back by accident:

  1. the bar at the bottom *moved* — it was a horizontal scroller with a 62dp floor
     per item, so six destinations needed 372dp on a 360dp phone and the strip slid
     under the thumb, taking the selected item off screen whenever it was pressed;
  2. it drew Material's filled glyphs while the browser drew a 24-unit line set, so
     the same destination was two different pictures on the two surfaces;
  3. a tab appeared all at once. It is now built from the top down, every visit.

Usage: python3 tools/tests/check-nav-icons.py
"""
from __future__ import annotations

import re
from pathlib import Path

root = Path(__file__).resolve().parents[2]
src = root / "app/src/main/java/com/pricealert/dossier"
shell = (src / "ui/nav/AppScaffold.kt").read_text(encoding="utf-8")
icons = (src / "ui/components/LineIcons.kt").read_text(encoding="utf-8")
kit = (src / "ui/components/DossierComponents.kt").read_text(encoding="utf-8")
ui_js = (root / "app/src/main/assets/remote/js/ui.js").read_text(encoding="utf-8")
css = (root / "app/src/main/assets/remote/styles/dossier.css").read_text(encoding="utf-8")

# ------------------------------------------------------- the menu is a hidden drawer
# It replaced both a scrolling bar at the bottom and a rail down the side: a permanent
# strip of six words spends a sixth of a phone's width on a list consulted twice an
# hour, and the scrolling one moved under the thumb when it was pressed.
assert "horizontalScroll" not in shell, (
    "a menu that scrolls sideways is a menu that moves: nothing here may scroll"
)
assert "fun BottomNav(" not in shell and "fun NavRail(" not in shell, (
    "the bar and the rail are gone; there is one menu"
)
drawer = shell.split("private fun AppDrawer(", 1)[1]
assert "Animatable(closedOffset)" in drawer and "val closedOffset = if (rtl) widthPx else -widthPx" in drawer, "the drawer starts off the screen on the correct side for LTR/RTL"
assert "offset { IntOffset(" in drawer, "and is moved by offset, so the page keeps its width"
assert "rememberDraggableState" in drawer and "Orientation.Horizontal" in drawer, (
    "it opens by being dragged sideways"
)
assert drawer.count("draggable(") == 1, "the panel itself is the grip; the page edge is not"
assert "velocity > 700f" in drawer and "velocity < -700f" in drawer and "widthPx / 2f" in drawer, (
    "a release past the middle — or a flick — decides, not a tiny movement"
)
menu_rows = drawer.split("destinations.filter", 1)[1]
assert "settle(false)" in menu_rows, (
    "choosing a visible page closes the drawer, so the page is what you see next"
)
assert "DrawerItem(" in drawer and "destinations.filter" in drawer and ".forEach { d ->" in drawer, "one row per visible destination"
# Two things the compiler caught that these checks could not, so they are checked now:
# `draggable`'s release is a suspended scope receiver, and `align` only exists inside a
# Box — the drawer's children need one of their own.
assert "onDragStopped: suspend CoroutineScope.(Float) -> Unit" in drawer, (
    "draggable's onDragStopped is `suspend CoroutineScope.(Float) -> Unit`, not a plain lambda"
)
assert drawer.count(".align(Alignment.") >= 1, "the panel hangs off the start edge"
assert drawer.index("Box(Modifier.fillMaxSize()) {") < drawer.index(".align(Alignment."), (
    "those children live in a Box, or `align` does not resolve"
)

# No tab, no grip, no invisible band. All three were ways of opening the menu without a
# button, and the user crossed each of them out. The way in is a phone button in the
# header, the same control the browser draws in the top-left corner — the one circled in
# the screenshot they sent.
assert "LineIcon(\"chevron\"" not in drawer, "no chevron tab stands on the page any more"
assert ".clickable { settle(!open) }" not in drawer, "there is no tap target to open the menu"
assert "width(24.dp)" not in drawer and "fillMaxHeight()" not in drawer.split("Column(", 1)[0], (
    "and no painted or unpainted handle standing on the page"
)
assert 'contentDescription = "Close the menu"' in drawer, (
    "the panel carries its own way out: the scrim covers the header while it is open"
)
assert "draggable(" in drawer and ".width(24.dp)" not in drawer, (
    "the invisible band is gone: the header button is the way in"
)
assert "onClick(label = \"Open the menu\")" not in drawer and "swipe right from the edge" not in drawer, (
    "and its screen-reader action with it — a real button needs none"
)
button = shell.split("private fun MenuButton(", 1)[1].split("\n}", 1)[0]
assert 'LineIcon("menu"' in button, "the header button draws the browser's menu icon"
assert ".clickable(onClick = onOpenMenu)" in button, "and it is a control, not a decoration"
assert 'contentDescription = "Open the menu"' in button, "it says what it does"
assert shell.count("MenuButton(palette, onOpenMenu)") == 2, (
    "both header variants carry it — the AI and Settings page has no other way back"
)
assert "onOpenMenu = { menuOpen = true }" in shell, "the header's button opens the drawer"
assert "var menuOpen by remember { mutableStateOf(false) }" in shell, (
    "the drawer's state lives in the scaffold: the header button owns one end of it"
)
assert "open = menuOpen," in shell and "onOpenChange = { menuOpen = it }" in shell, (
    "and the panel is told about it rather than keeping a second copy"
)
assert "LaunchedEffect(open, widthPx, rtl)" in drawer, (
    "the panel follows that one flag — a drag, a destination or the button all move it"
)
assert "onOpenChange(want)" in drawer, "a settled drag writes the same flag"
assert "import androidx.compose.runtime.LaunchedEffect" in shell, (
    "the effect that follows the flag has to be imported"
)

# The same two faults existed in the browser: a preventDefault on pointerdown ate
# the click, and a drag flag cleared on the next tick was always gone by the time
# the click arrived.
app_js = (root / "app/src/main/assets/remote/js/app.js").read_text()
assert "if (dragging) return;" in app_js, (
    "the handle and the window's edge listener must not both begin a drag"
)
assert "No preventDefault" in app_js, (
    "preventDefault on pointerdown suppresses the compatibility click"
)
assert "nav-handle" not in app_js and "nav-handle" not in css, (
    "the grip is gone from the browser as well: one button, no tab on the page"
)
# The browser's own drawer had the opposite fault: the only way in was to drag the
# window edge. It opens from a button in the header now, and choosing a destination
# puts it away — it used to stay open, lying over the page the tap had just opened.
assert "topbar__menu" in app_js, "the web header carries a drawer button"
assert "icon('menu', 18)" in app_js, "and the button draws a menu icon"
assert "'data-menu-toggle': 'true'" in app_js, (
    "the header button and the edge grip are one toggle, not two states that can drift"
)
assert app_js.count("'data-menu-toggle': 'true'") == 1, (
    "there is exactly one toggle now: the header's button"
)
assert "document.querySelectorAll('[data-menu-toggle]')" in app_js, (
    "one call updates every way into the drawer"
)
# The button in the header was dead in the browser: a press inside the 20px edge band
# started a drag, and the drag's state write ran on the next frame — after the click that
# followed it — so the drawer opened and shut in the same instant. Two guards now: a press
# on a control is that control's press (the grip is the exception, it is a grip), and only
# a drag that actually moved writes the drawer's state.
assert "event.target?.closest?.('button, a, input, select, textarea')" in app_js, (
    "a press on a control must not start the drawer drag"
)
assert "nav-handle" not in app_js.split("function wireMenu(", 1)[1].split("\n}", 1)[0], (
    "there is no grip to except from the guard any more"
)
assert "if (dragged) setMenu(revealed > width() * 0.4);" in app_js, (
    "a tap never writes the drawer's state on the next frame"
)
assert "const dragged = moved > 6;" in app_js

# And the panel can always be shut: the drawer hangs under the measured header height, so
# the button it was covering is out of reach, and the panel carries its own close button.
assert "const syncTopbarHeight = () => {" in app_js and "--topbar-h" in app_js, (
    "the drawer starts under the real header height, not a 57px guess"
)
assert "top: var(--topbar-h, 57px);" in css and "inset: var(--topbar-h, 57px) 0 0 0;" in css, (
    "the panel and its scrim both hang off that height"
)
assert "class: 'nav__close'" in app_js, "the panel carries its own close button"
assert "onClick: () => setMenu(false)" in app_js
assert ".nav__close {" in css, "and it is a real control, not a hover-only affordance"

nav_item = app_js.split("function navItem(", 1)[1].split("\n}", 1)[0]
assert "setMenu(false)" in nav_item, "choosing a destination closes the drawer"
assert nav_item.index("setMenu(false)") < nav_item.index("router.go(id)"), (
    "close it before the page swaps, or the drawer is left over the new page"
)
assert "if (menuOpen) setMenu(false)" in app_js, (
    "back, forward and a deep link change destination too: none of them may leave it open"
)
assert "menu: ['M4 7h16', 'M4 12h16', 'M4 17h16']" in ui_js, "the menu icon exists in the web set"

# Ten possible rows in a 268dp panel: the list has to scroll rather than clip the last one.
assert "verticalScroll(rememberScrollState())" in drawer, (
    "the drawer's list scrolls, so the eighth destination is reachable"
)
assert "windowInsetsPadding(WindowInsets.statusBars)" in drawer, (
    "the drawer's own header keeps clear of the status bar"
)

# --------------------------------------------------- one icon set, shared with the web
def js_icons(source: str) -> dict[str, list[str]]:
    body = source.split("const ICONS = {", 1)[1].split("\n};", 1)[0]
    found = {}
    for name, raw in re.findall(r"(\w+): \[([^\]]*)\]", body):
        found[name] = re.findall(r"'([^']*)'", raw)
    return found


def kotlin_icons(source: str) -> dict[str, list[str]]:
    found = {}
    for name, body in re.findall(r'"(\w+)" to (listOf\((?:[^()]|\([^()]*\))*\))', source):
        found[name] = re.findall(r'"([^"]+)"', body)
    return found


web = js_icons(ui_js)
native = kotlin_icons(icons)
assert len(web) >= 25 and len(native) >= 12, (len(web), len(native))
# Landscape rotation is a phone-only chart action; all icons shared by the
# surfaces must have identical paths, while that one Android affordance need
# not be duplicated in the browser's set.
native_only = sorted(set(native) - set(web))
assert native_only == ["landscape"], f"unexpected phone-only icons: {native_only}"
shared_icons = set(native) & set(web)
for name in shared_icons:
    assert native[name] == web[name], f"{name} is a different drawing on the phone: {native[name]} vs {web[name]}"
assert "PathParser()" in icons and "StrokeCap.Round" in icons, (
    "the paths are stroked, not filled: that is what makes them the browser's icons"
)
assert "1.6f" in icons, "and with the browser's stroke weight"

# The destinations name the browser's own icons, so the two navigations match.
routes = re.findall(r'Dest\("([\w/]+)", "([^"]+)", "(\w+)"\)', shell)
assert [route[0] for route in routes] == [
    "markets", "alerts", "journal", "news", "sessions", "checklist", "ai", "inbox", "feedback", "settings"
], routes
# ...in the order the website's sidebar lists them, so the two menus read alike.
assert [(route[0], route[2]) for route in routes] == [
    ("markets", "indicators"),
    ("alerts", "bell"),
    ("journal", "book"),
    ("news", "news"),
    ("sessions", "clock"),
    ("checklist", "checklist"),
    ("ai", "image"),
    ("inbox", "inbox"),
    ("feedback", "send"),
    ("settings", "sliders"),
], "each destination carries its own drawing, and the same one the browser uses"
web_nav = dict(re.findall(r"^\s+(\w+): '(\w+)',$", ui_js.split("};", 1)[0], re.M))
for route, _, icon in routes:
    assert icon in web, f"{route} names an icon the browser does not draw: {icon}"
assert "material.icons" not in shell, "the bar no longer borrows Material's filled glyphs"
assert "LineIcon(" in shell and "LineIcon(" in icons

# ------------------------------------------------------- every tab builds itself, once
screen_routes = ("markets", "alerts", "journal", "journal/analyze", "inbox", "feedback",
                 "news", "sessions", "checklist", "ai", "settings")
for route in screen_routes:
    start = shell.index(f'composable("{route}")')
    end = shell.find('\n                    composable(', start + 1)
    block = shell[start:end if end >= 0 else None]
    assert "TabReveal {" in block, f"{route} is not wrapped in a reveal scope"
assert shell.count("TabReveal {") == len(screen_routes), shell.count("TabReveal {")
assert "fun TabReveal(" in kit, "the reveal scope lives in the component kit"
assert "RevealCursor" in kit, "each screen hands out its own indices, so a visit starts at zero"
assert "REVEAL_STEP_MS" in kit and "REVEAL_DURATION_MS" in kit, "the stagger is bounded"
assert "coerceAtMost(REVEAL_STEPS)" in kit, (
    "a long list must not wait seconds for its last row: the stagger is capped"
)
assert kit.count(".revealed()") >= 2, "cards and section labels both take their turn"
card = kit.split("fun DossierCard(", 1)[1]
assert ".revealed()" in card, "every card is part of the entrance, so no screen can opt out"
assert "graphicsLayer" in kit.split("private fun Modifier.revealed()", 1)[1].split("}", 1)[1], (
    "the reveal is a draw-layer effect: it must not change layout"
)
# A screen whose content lives in a LazyColumn hands out its own items, so the card
# queue cannot reach them: the page itself has to come up from nothing as well.
tab = kit.split("fun TabReveal(", 1)[1].split("\n}", 1)[0]
assert "fillMaxSize" in tab and "graphicsLayer" in tab, (
    "every tab fades up from zero, cards or no cards"
)
assert "420" in tab, "the page entrance is quick enough to feel like a build, not a wait"

print(f"OK — one hidden drawer for {len(routes)} destinations with no scroller, "
      f"{len(shared_icons)} shared line icons byte-identical to the browser's "
      f"({native_only[0]} is phone-only), and every tab built from the top down")
