#!/usr/bin/env python3
"""Pages arrive, they do not assemble themselves in front of you.

Three complaints, one fix each, and this guard keeps all three:

  * "everything is too small except the dossier's icons" — the small ends of the
    type scale gain a step on both surfaces, while the display sizes keep their
    clamps so the hierarchy is unchanged;
  * "every page takes too long to load" — status and the feature registry are
    asked at once, every view module is warmed while the phone is idle, reads
    are reused for eight seconds, and the page already on screen stays there
    instead of being replaced by a skeleton;
  * "give it a nice animation while it loads" — a progress line that never
    pretends to finish, one short rise when the new document arrives, a sweeping
    skeleton for a cold entry, and all of it off under `prefers-reduced-motion`.

Usage: python3 tools/tests/check-bento-load.py
"""
from __future__ import annotations

from pathlib import Path

root = Path(__file__).resolve().parents[2]
remote = root / "app/src/main/assets/remote"
css = (remote / "styles/bento.css").read_text(encoding="utf-8")
desktop_css = (remote / "styles/bento-desktop.css").read_text(encoding="utf-8")
app_js = (remote / "js/bento/app.js").read_text(encoding="utf-8")
kit_js = (remote / "js/bento/kit.js").read_text(encoding="utf-8")
actions_js = (remote / "js/bento/actions.js").read_text(encoding="utf-8")
prefetch_js = (remote / "js/prefetch.js").read_text(encoding="utf-8")
design_kt = (
    root / "app/src/main/java/com/pricealert/dossier/ui/bento/BentoDesign.kt"
).read_text(encoding="utf-8")

# --------------------------------------------------------------- the type scale
for rule in (
    "body { font-size: 16px; }",
    ".b-mono { font-size: 11px; }",
    ".b-label, .b-eyebrow, .b-crumb { font-size: 11px; }",
    ".b-hint { font-size: 14px; }",
    ".b-lede { font-size: 15px; }",
    ".b-check-row { font-size: 17px; }",
    ".b-check-group__label { font-size: 11.5px; }",
    ".b-instrument-option__copy strong { font-size: 18px; }",
):
    assert rule in css, f"the shared scale is missing {rule!r}"
assert ".b-desktop-header .b-eyebrow { font-size: 9.5px; }" in desktop_css, (
    "the desktop's 8px header eyebrow steps up with it"
)
# The display end keeps its clamp: this was a legibility change, not a redesign.
# (viewport units are divided by the UI scale; see tools/zoom-aware-viewport-units.py)
assert "font-size: clamp(30px, calc(9.4vw / var(--ui-zoom, 1)), 42px)" in css, "titles keep their clamp"
assert design_kt.count("fontSize = 11.sp") >= 3, "the phone's label / mono / eyebrow step up too"
assert "fontSize = 14.sp,\n        lineHeight = 21.sp," in design_kt, "and so does its body copy"
assert "letterSpacing = 1.7.sp," in design_kt, "with the tracking eased as the size grows"

# ------------------------------------------------------------ how a page loads
# The feature registry needs the pairing token, so status is asked first; both
# answers are bounded by a timeout so a dead socket cannot hold the gate.
assert "answer = await withTimeout(getStatus()" in app_js, "boot asks the phone for its status first"
assert "if (answer.paired) payload = await withTimeout(getFeatures()" in app_js, "and for the features once paired"
assert "import { prefetchModules } from '../prefetch.js';" in app_js
assert "prefetchModules(VIEWS, { preferred: [currentRoute().id] });" in app_js, (
    "the current destination is warmed first, then remaining route modules"
)
assert "export function prefetchModules(" in prefetch_js and "window.requestIdleCallback" in prefetch_js, (
    "route modules are warmed in bounded idle-time batches"
)
assert "const MEMO_TTL = 8000;" in actions_js, "a repeat visit reuses the read it already made"
assert "const forget = () => memo.clear();" in actions_js, (
    "and every write empties the shelf, so nothing outlives the change"
)
assert "MEMO_NEVER" in actions_js, "prices are the one answer that is never reused"
assert "const shown = mainEl.querySelector('.b-route-view');" in app_js, (
    "the page on screen is not replaced by a skeleton while the next one is built"
)
assert "if (cold) render(mainEl, loading(" in app_js, "only a cold entry shows the bones"
assert app_js.count("endProgress();") >= 3, (
    "the progress line finishes on success, on a blocked route and on an error"
)

# ------------------------------------------------------------- the way it moves
assert "@keyframes b-view-in" in css and ".b-route-view { animation: b-view-in" in css, (
    "a destination arrives: one short rise, on the compositor"
)
assert ".b-route-view.is-swapping" in css, "the swap is the animation; a stale paint is not"
assert ".b-route-progress {" in css and ".b-route-progress.is-live" in css, (
    "the line that says the phone is answering"
)
assert "@keyframes b-progress" in css, "and it grows, it does not spin"
assert ".b-boot-loading .b-tile" in css and "@keyframes b-skeleton" in css, (
    "a cold entry gets a sweeping skeleton in the shape of the page"
)
assert "role: 'status', 'aria-live': 'polite'" in kit_js, (
    "the loading state is announced, not only drawn"
)
motion_anchor = css.index(".b-route-view { animation: b-view-in")
reduced_start = css.index("@media (prefers-reduced-motion: reduce)", motion_anchor)
reduced_end = css.index("\n}", reduced_start) + 2
reduced = css[reduced_start:reduced_end]
for rule in (".b-route-view, .b-route-view.is-swapping", ".b-boot-loading .b-tile",
             ".b-route-progress.is-live", ".b-gate__loading i"):
    assert rule in reduced, f"{rule} must be switched off for reduced motion"
assert ".b-route-view, .b-route-view.is-swapping { animation: none; }" in reduced
assert ".b-gate__loading i { animation: none; }" in reduced, "the connection gate must not pulse under reduced motion"

print("OK — one step up in type, an instant-feeling arrival, and motion that can be switched off")
