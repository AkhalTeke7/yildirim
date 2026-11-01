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
assert "Animatable(-widthPx)" in drawer, "the drawer starts off the screen, not narrowed"
assert "offset { IntOffset(" in drawer, "and is moved by offset, so the page keeps its width"
assert "rememberDraggableState" in drawer and "Orientation.Horizontal" in drawer, (
    "it opens by being dragged sideways"
)
assert drawer.count("draggable(") >= 2, "the handle and the panel itself are both grips"
assert "velocity > 700f" in drawer and "widthPx / 2f" in drawer, (
    "a release past the middle — or a flick — decides, not a tiny movement"
)
assert 'LineIcon("chevron"' in drawer, "the handle says which way it opens"
assert "settle(false)" in drawer.split("destinations.forEach", 1)[1], (
    "choosing a page closes the drawer, so the page is what you see next"
)
assert "DrawerItem(" in drawer and "destinations.forEach" in drawer, "one row per destination"
# Two things the compiler caught that these checks could not, so they are checked now:
# `draggable`'s release is a suspended scope receiver, and `align` only exists inside a
# Box — the drawer's children need one of their own.
assert "onDragStopped: suspend CoroutineScope.(Float) -> Unit" in drawer, (
    "draggable's onDragStopped is `suspend CoroutineScope.(Float) -> Unit`, not a plain lambda"
)
assert drawer.count(".align(Alignment.") >= 3, "the handle, the edge strip and the panel are aligned"
assert drawer.index("Box(Modifier.fillMaxSize()) {") < drawer.index(".align(Alignment."), (
    "those children live in a Box, or `align` does not resolve"
)

# The handle must be the thing under the finger. It was 24dp wide with a 20dp
# transparent edge strip emitted *after* it, so 20 of its 24dp belonged to a box with
# no click handler: a tap on the chevron did nothing, and it read as "clicking or
# dragging this button is broken".
strip_at = drawer.index("The edge strip")
handle_at = drawer.index("The handle:")
assert strip_at < handle_at, (
    "the transparent edge band is emitted before the handle — after it, it sits on top"
)
strip = drawer[strip_at:handle_at]
assert ".width(10.dp)" in strip and ".clickable" not in strip, (
    "the band is narrow and drag-only; it may not paint over the grip or take its taps"
)
handle = drawer[handle_at:drawer.index("Column(", handle_at)]
assert ".width(46.dp)" in handle and ".height(78.dp)" in handle, (
    "the grip is a thumb-sized target, not a 24dp hairline"
)
assert ".clickable { settle(!open) }" in handle, "and a tap on it opens the drawer"
assert ".draggable(drag" in handle, "as does a pull from it"
assert "contentDescription = if (open)" in handle, (
    "an icon-only control still says what it does"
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
assert "dragEndAt" in app_js and "Date.now() - handle.dataset.dragEndAt < 400" in app_js, (
    "a drag that ends is not also a click on the handle, and is timed rather than flagged"
)
# The browser's own drawer had the opposite fault: the only way in was to drag the
# window edge. It opens from a button in the header now, and choosing a destination
# puts it away — it used to stay open, lying over the page the tap had just opened.
assert "topbar__menu" in app_js, "the web header carries a drawer button"
assert "icon('menu', 18)" in app_js, "and the button draws a menu icon"
assert "'data-menu-toggle': 'true'" in app_js, (
    "the header button and the edge grip are one toggle, not two states that can drift"
)
assert app_js.count("'data-menu-toggle': 'true'") >= 2, "both toggles carry it"
assert "document.querySelectorAll('[data-menu-toggle]')" in app_js, (
    "one call updates every way into the drawer"
)
nav_item = app_js.split("function navItem(", 1)[1].split("\n}", 1)[0]
assert "setMenu(false)" in nav_item, "choosing a destination closes the drawer"
assert nav_item.index("setMenu(false)") < nav_item.index("router.go(id)"), (
    "close it before the page swaps, or the drawer is left over the new page"
)
assert "if (menuOpen) setMenu(false)" in app_js, (
    "back, forward and a deep link change destination too: none of them may leave it open"
)
assert "menu: ['M4 7h16', 'M4 12h16', 'M4 17h16']" in ui_js, "the menu icon exists in the web set"

# Eight rows in a 268dp panel: the list has to scroll rather than clip the last one.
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
missing_in_web = sorted(set(native) - set(web))
assert not missing_in_web, f"the phone draws icons the browser does not have: {missing_in_web}"
for name, paths in native.items():
    assert paths == web[name], f"{name} is a different drawing on the phone: {paths} vs {web[name]}"
assert "PathParser()" in icons and "StrokeCap.Round" in icons, (
    "the paths are stroked, not filled: that is what makes them the browser's icons"
)
assert "1.6f" in icons, "and with the browser's stroke weight"

# The six destinations name the browser's own icons, so the two navigations match.
routes = re.findall(r'Dest\("([\w/]+)", "([^"]+)", "(\w+)"\)', shell)
assert [route[0] for route in routes] == [
    "markets", "alerts", "journal", "news", "sessions", "checklist", "ai", "settings"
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
    ("settings", "sliders"),
], "each destination carries its own drawing, and the same one the browser uses"
web_nav = dict(re.findall(r"^\s+(\w+): '(\w+)',$", ui_js.split("};", 1)[0], re.M))
for route, _, icon in routes:
    assert icon in web, f"{route} names an icon the browser does not draw: {icon}"
assert "material.icons" not in shell, "the bar no longer borrows Material's filled glyphs"
assert "LineIcon(" in shell and "LineIcon(" in icons

# ------------------------------------------------------- every tab builds itself, once
for route in ("markets", "alerts", "news", "sessions", "checklist", "ai", "settings"):
    assert f'composable("{route}") {{ TabReveal {{' in shell or (
        f'composable("{route}") {{\n                        TabReveal {{' in shell
    ), f"{route} is not wrapped in a reveal scope"
assert shell.count("TabReveal {") == 9, shell.count("TabReveal {")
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
      f"{len(native)} line icons byte-identical to the browser's, and every tab built "
      f"from the top down")
