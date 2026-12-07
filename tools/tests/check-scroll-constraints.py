#!/usr/bin/env python3
"""Guard against the Compose crash that reached a device.

    IllegalStateException: Vertically scrollable component was measured with an
    infinity maximum height constraints

Thrown at *measure* time, so no compile, bracket check or import-level test can
see it. The concrete failure was `AlertSheet`: a full-size scrim with a scrolling
column inside it, called from `MarketCard`, which is the `item {}` of the
dashboard's `LazyColumn`. Inside a list item the max height is infinite, and
`fillMaxHeight(0.95f)` does not help — a fraction of infinity is still infinity,
so the constraint degrades to `minHeight` and `verticalScroll` throws.

What this checks
----------------
Full-size overlay scrims (the `fillMaxSize` + backdrop + scroll pattern) need a
finite window constraint: they may own a `Dialog` window, or be explicitly
re-parented into a `fillMaxSize` Activity-root layer. The fullscreen chart uses
the latter so it can draw edge-to-edge; its root host is checked below rather
than inferred from a route's call site.

This is a targeted regression guard, not a linter: it will not catch every
possible unbounded-scroll bug, but it does stop this one from returning.
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2] / "app/src/main/java"

DIALOG = re.compile(r"\b(Dialog|AlertDialog|ModalBottomSheet)\s*\(")
SCROLL = re.compile(r"\.verticalScroll\(")
# A hand-rolled scrim: a translucent black backdrop filling the parent.
# The modifiers sit on separate lines, so matching must cross them.
SCRIM = re.compile(
    r"fillMaxSize\(\)[\s\S]{0,200}?background\(\s*Color\.Black\.copy"
    r"|background\(\s*Color\.Black\.copy[\s\S]{0,200}?fillMaxSize\(\)"
)


def function_spans(lines: list[str]) -> list[tuple[int, int, str]]:
    starts = [
        (i, re.match(r"^(?:private |internal |public )?fun (\w+)", line).group(1))
        for i, line in enumerate(lines)
        if re.match(r"^(?:private |internal |public )?fun \w+", line)
    ]
    spans = []
    for idx, (start, name) in enumerate(starts):
        end = starts[idx + 1][0] if idx + 1 < len(starts) else len(lines)
        spans.append((start, end, name))
    return spans


def is_root_hosted_fullscreen_chart(path: Path, name: str, body: str) -> bool:
    relative = path.relative_to(ROOT.parents[2]).as_posix()
    if relative != "src/main/java/com/pricealert/dossier/ui/markets/MarketsScreen.kt" or name != "FullscreenChartDialog":
        return False

    activity = ROOT.parents[2] / "src/main/java/com/pricealert/dossier/MainActivity.kt"
    host = ROOT.parents[2] / "src/main/java/com/pricealert/dossier/ui/markets/FullscreenChartHost.kt"
    activity_source = activity.read_text(encoding="utf-8")
    host_source = host.read_text(encoding="utf-8")
    # This dialog's scroll is safe because its content is mounted as a sibling
    # above AppScaffold in an Activity-root Box, not inside the screen's LazyColumn.
    return (
        "FullscreenChartLayer {" in body
        and "FullscreenChartHost { AppScaffold(appViewModel) }" in activity_source
        and "Box(Modifier.fillMaxSize())" in host_source
        and "if (entry != null)" in host_source
        and "Box(Modifier.fillMaxSize().pointerInput(Unit) { }) { entry.value.invoke() }" in host_source
    )


def scan(path: Path) -> list[str]:
    lines = path.read_text().split("\n")
    if not SCROLL.search("\n".join(lines)):
        return []

    problems: list[str] = []
    rel = path.relative_to(ROOT.parents[2])

    for start, end, name in function_spans(lines):
        body = "\n".join(lines[start:end])
        if not SCROLL.search(body) or not SCRIM.search(body):
            continue
        # A scrim that scrolls owns its own window, or it will be measured
        # against whatever infinity its host passes down. The fullscreen chart
        # is the explicit root-layer exception verified by its Activity host.
        if DIALOG.search(body) or is_root_hosted_fullscreen_chart(path, name, body):
            continue
        problems.append(
            f"{rel}:{start + 1}: `{name}` paints a full-size scrim and scrolls "
            f"but is not a Dialog — it will be measured with an infinite max "
            f"height when hosted in a scrolling list"
        )

    return problems


def main() -> int:
    found: list[str] = []
    for path in sorted(ROOT.rglob("*.kt")):
        found.extend(scan(path))

    if found:
        print("Scrim overlays that scroll without their own window:")
        for item in found:
            print(f"  {item}")
        print(f"\n{len(found)} problem(s).")
        return 1
    print("OK — scrolling scrims own a Dialog or a verified finite Activity-root layer.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
