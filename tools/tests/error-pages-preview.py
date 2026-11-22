#!/usr/bin/env python3
"""Serves the two error templates the way `ServerErrorPages` fills them in.

This is a design harness, not part of the app: it exists so the pages can be looked
at in a browser without building the APK. It mirrors the Kotlin side deliberately —
the same one-pass `@name@` substitution, the same escaping, the same four states,
the same style decision (query, then cookie, then the phone's default).

    python3 tools/tests/error-pages-preview.py            # http://127.0.0.1:8770
    python3 tools/tests/error-pages-preview.py --port 9000

Paths:

    /                  the four states, one screen after another, both styles
    /error/404         Classic (or Bento with ?style=bento)
    /error/404?style=bento&preview=1
"""
from __future__ import annotations

import argparse
import html
import mimetypes
import re
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import parse_qs, urlparse

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "app/src/main/assets/remote"
FONTS = ROOT / "app/src/main/res/font"

#: the same four states as `ServerErrorPages.State`
STATES = {
    404: dict(
        code=404, name="Not found", kicker="Route not found",
        title="Nothing is served at this path.",
        lede="The address does not match a route in this build. It may be a link from an "
             "older version, or a typo in the bar.",
        primary="Open the dashboard", secondary="Back to markets",
        foot_l="No route", foot_r="No match",
        note="Your journal, alerts and drawings are untouched.",
        help_label="", steps=[], path="/settings/notifications",
        request="req_7c1a · 4f92", handset="paired · online",
        primary_href="/", secondary_href="/#/markets",
    ),
    401: dict(
        code=401, name="Pairing required", kicker="Pairing required",
        title="Pair this browser.",
        lede="The desk has no valid token for this browser. Open Desktop mode in the "
             "phone's Settings, tap “New code”, and type the six digits here.",
        primary="Enter pairing code", secondary="How pairing works",
        foot_l="Token", foot_r="Missing",
        note="The code is single-use and lasts five minutes by default. Pairing stores a "
             "256-bit token in this browser only.",
        help_label="On the phone",
        steps=["Settings → Desktop mode", "Tap “New code”", "Type the six digits, then Pair"],
        path="/api/journal", request="req_1b6e · a03c", handset="not paired",
        primary_href="/", secondary_href="/",
    ),
    500: dict(
        code=500, name="Server fault", kicker="Server fault",
        title="The request failed.",
        lede="The server answered with an internal error before it could finish the "
             "request. Retry the action, then report the request id if it repeats.",
        primary="Try again", secondary="Open the dashboard",
        foot_l="Trace", foot_r="Failed",
        note="No data was written. The request id identifies the failed call.",
        help_label="", steps=[], path="/api/journal",
        request="req_55d0 · e8b1", handset="paired · online",
        primary_href="/api/journal", secondary_href="/",
    ),
    503: dict(
        code=503, name="Phone unreachable", kicker="Phone unreachable",
        title="The phone is not answering.",
        lede="No response from the local server. The desk is running, but the handset did "
             "not answer before the request timed out.",
        primary="Try again", secondary="Open the dashboard",
        foot_l="Handset", foot_r="No reply",
        note="Alerts keep running on the phone while this tab waits.",
        help_label="Check on the phone",
        steps=["Desktop mode shows Serving and the address",
               "The browser must be on the same Wi-Fi or hotspot",
               "The address in the bar must be the phone's IP, not localhost"],
        # What the guard sends once the phone is on no shared network: the request
        # that carries the page is the last one from outside, and the handset line
        # is what the live status says about the address it no longer has.
        path="/", request="req_9a3d · 2c47", handset="paired · offline",
        primary_href="/", secondary_href="/",
    ),
}


def escape(raw: str) -> str:
    return (raw.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            .replace('"', "&quot;").replace("'", "&#39;"))


def render(template: str, values: dict[str, str]) -> str:
    """One pass, left to right, exactly like `ServerErrorPages.render`."""
    out, i = [], 0
    while i < len(template):
        at = template.find("@", i)
        if at < 0:
            out.append(template[i:])
            break
        end = template.find("@", at + 1)
        key = None if end < 0 else template[at + 1:end]
        if key is None or key not in values:
            out.append(template[i:at + 1])
            i = at + 1
        else:
            out.append(template[i:at] + values[key])
            i = end + 1
    return "".join(out)


def values_for(state: dict) -> dict[str, str]:
    steps = "".join(f"<li>{escape(s)}</li>" for s in state["steps"]) if state["steps"] else ""
    values = {k: escape(str(v)) for k, v in state.items() if not isinstance(v, list)}
    values.update(
        steps=steps,
        help_hidden="" if state["steps"] else " hidden",
    )
    return values


def page(code: int, style: str) -> bytes:
    detail = STATES.get(code) or STATES[404]
    name = "error-bento.html" if style == "bento" else "error-classic.html"
    raw = (ASSETS / name).read_text(encoding="utf-8")
    body = render(raw, values_for(detail)).replace("{lang}", "en").replace("{dir}", "ltr")
    if code not in STATES:
        body = body.replace("data-state=\"404\"", "data-state=\"404\"", 1)
    return body.encode("utf-8")


class Handler(BaseHTTPRequestHandler):
    def do_GET(self) -> None:  # noqa: N802 — the base class's spelling
        url = urlparse(self.path)
        query = parse_qs(url.query)
        path = url.path

        if path == "/":
            self.index()
            return

        if path.startswith("/error/"):
            try:
                code = int(path.rsplit("/", 1)[-1])
            except ValueError:
                code = 404
            style = "bento" if (query.get("style", ["classic"])[0] == "bento") else "classic"
            body = page(code, style)
            if query.get("preview", ["0"])[0] == "1":
                body = body.replace('class="err-page', 'data-preview="1" class="err-page', 1)
            self.send(200 if code in STATES else 404, "text/html; charset=utf-8", body)
            return

        # ---- the two asset routes the page actually depends on
        if path.startswith("/styles/"):
            name = path.rsplit("/", 1)[-1]
            target = ASSETS / "styles" / name
        elif path.startswith("/fonts/"):
            name = path.rsplit("/", 1)[-1]
            # `ServerRoutes` serves DASHBOARD_FONTS under these names; the res/font
            # files have different ones, so map them back for the harness only.
            target = FONTS / {
                "inter.ttf": "inter_variable.ttf",
                "space-grotesk.ttf": "space_grotesk_variable.ttf",
                "jetbrains-mono.ttf": "jetbrains_mono_variable.ttf",
                "fraunces.ttf": "fraunces_variable.ttf",
                "vazirmatn.ttf": "vazirmatn_variable.ttf",
            }.get(name, name)
        else:
            target = ASSETS / path.lstrip("/")
        if not target.is_file():
            self.send(404, "text/plain; charset=utf-8", b"not found")
            return
        kind = mimetypes.guess_type(str(target))[0] or "application/octet-stream"
        self.send(200, kind, target.read_bytes())

    def index(self) -> None:
        tiles = []
        for code in STATES:
            for style in ("classic", "bento"):
                tiles.append(
                    f'<figure><figcaption>{code} · {style}</figcaption>'
                    f'<iframe src="/error/{code}?style={style}" loading="lazy"></iframe></figure>'
                )
        body = (
            "<!doctype html><meta charset=utf-8><title>error surfaces</title>"
            "<style>body{background:#08080a;color:#ddd7c9;font:13px/1.5 ui-monospace,monospace;"
            "margin:0;padding:22px}h1{font:600 16px ui-monospace,monospace;letter-spacing:.18em;"
            "text-transform:uppercase;color:#8b877b}figure{margin:0 0 22px}figcaption{padding:0 0 8px;"
            "letter-spacing:.14em;text-transform:uppercase;color:#8b877b;font-size:10px}"
            "iframe{width:100%;height:760px;border:1px solid #2a2a2a;background:#000}"
            "p{color:#8b877b}</style>"
            "<h1>Error surfaces</h1><p>Every state, both styles, from the same templates the "
            "server sends. Design harness only.</p>" + "".join(tiles)
        )
        self.send(200, "text/html; charset=utf-8", body.encode("utf-8"))

    def send(self, status: int, kind: str, body: bytes) -> None:
        self.send_response(status)
        self.send_header("Content-Type", kind)
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(body)

    def log_message(self, *args) -> None:
        pass


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--port", type=int, default=8770)
    args = parser.parse_args()
    server = ThreadingHTTPServer(("0.0.0.0", args.port), Handler)
    print(f"error surfaces on http://127.0.0.1:{args.port}/")
    server.serve_forever()


if __name__ == "__main__":
    main()
