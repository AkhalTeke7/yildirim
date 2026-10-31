#!/usr/bin/env python3
"""Cross-checks the Remote Access endpoint registry against the real routes.

`RemoteFeatures` is what `GET /api/features` serves and what the web dashboard
builds its navigation from. If a declared path has no route behind it, the
dashboard offers a button that 404s; if a route has no declaration, the browser
never learns it exists. This script fails on the first case and reports the
second one.

Usage: python3 tools/check-remote-endpoints.py
"""

from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PKG = ROOT / "app/src/main/java/com/pricealert/dossier/remote"

DECLARED = PKG / "RemoteFeatures.kt"
ROUTE_FILES = [PKG / "ServerRoutes.kt", PKG / "FeatureRoutes.kt"]

METHODS = ("get", "post", "put", "delete", "head", "options", "patch")


def join(base: str, segment: str) -> str:
    """Ktor's own rule: nested segments are appended, a leading '/' replaces."""
    if segment.startswith("/"):
        return segment
    if not base:
        return "/" + segment
    return base.rstrip("/") + "/" + segment


def norm(path: str) -> str:
    return "/" + path.strip("/") if path.strip("/") else "/"


def declared_operations() -> list[tuple[str, str, str]]:
    """(method, path, feature id) for every operation in the registry."""
    source = DECLARED.read_text(encoding="utf-8")
    body = source[source.index("object RemoteFeatures"):]
    out: list[tuple[str, str, str]] = []
    feature = "?"
    for match in re.finditer(
        r'RemoteFeature\(\s*id = "([^"]+)"|op\((?:[^()]|\([^()]*\))*?\)', body, re.S
    ):
        if match.group(1):
            feature = match.group(1)
            continue
        call = match.group(0)
        quoted = re.findall(r'"([^"]*)"', call)
        # op(id, title, method, path, kind, note = "")
        if len(quoted) >= 4 and quoted[2].upper() in {m.upper() for m in METHODS}:
            out.append((quoted[2].upper(), norm(quoted[3]), feature))
        elif len(quoted) >= 4:
            # WebSocket entry uses "GET" implicitly in the registry.
            out.append(("GET", norm(quoted[3]), feature))
    return out


def implemented_operations() -> dict[tuple[str, str], list[str]]:
    """(method, path) -> source files, parsed from the routing builders."""
    found: dict[tuple[str, str], list[str]] = {}
    for path in ROUTE_FILES:
        stack: list[tuple[int, str]] = []  # (indent, prefix)
        for line in path.read_text(encoding="utf-8").splitlines():
            stripped = line.strip()
            if stripped.startswith("//") or stripped.startswith("*"):
                continue
            indent = len(line) - len(line.lstrip())
            route_match = re.match(r'route\(\s*"([^"]*)"', stripped)
            if route_match:
                while stack and stack[-1][0] >= indent:
                    stack.pop()
                parent = stack[-1][1] if stack else ""
                stack.append((indent, join(parent, route_match.group(1))))
                continue
            bare = re.match(r"(" + "|".join(METHODS) + r")\s*\{", stripped)
            paired = re.match(
                r"(" + "|".join(METHODS) + r")\(\s*(?:\"([^\"]*)\"\s*)?\)\s*\{", stripped
            )
            call = paired or bare
            if call:
                method = call.group(1)
                segment = (call.group(2) if paired else "") or ""
                while stack and stack[-1][0] >= indent:
                    stack.pop()
                prefix = stack[-1][1] if stack else ""
                full = norm(join(prefix, segment)) if segment else norm(prefix)
                found.setdefault((method.upper(), full), []).append(path.name)
            ws = re.match(r'webSocket\(\s*"([^"]*)"', stripped)
            if ws:
                while stack and stack[-1][0] >= indent:
                    stack.pop()
                prefix = stack[-1][1] if stack else ""
                found.setdefault(("GET", norm(join(prefix, ws.group(1)))), []).append(path.name)
    return found


def main() -> int:
    declared = declared_operations()
    implemented = implemented_operations()
    if not declared:
        print("no declared operations parsed — the registry shape changed", file=sys.stderr)
        return 2

    missing = [entry for entry in declared if (entry[0], entry[1]) not in implemented]
    extra = sorted(
        key for key in implemented
        if key not in {(m, p) for m, p, _ in declared}
    )

    print(f"declared operations : {len(declared)}")
    print(f"distinct paths      : {len({(m, p) for m, p, _ in declared})}")
    print(f"routes registered   : {len(implemented)}")

    if missing:
        print("\nMISSING — declared in RemoteFeatures but no route serves it:", file=sys.stderr)
        for method, path, feature in missing:
            print(f"  {method:6} {path}   [{feature}]", file=sys.stderr)
    if extra:
        print("\nUNDECLARED — served but absent from the registry (informational):")
        for method, path in extra:
            print(f"  {method:6} {path}   ({', '.join(implemented[(method, path)])})")

    if missing:
        return 1
    print("\nOK — every declared endpoint has a route")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
