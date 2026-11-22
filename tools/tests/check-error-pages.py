#!/usr/bin/env python3
"""Checks the parts of the error pages that a build would only catch by running them.

Four things here are easy to get subtly wrong and impossible to see from a
screenshot, so they are asserted against the real files:

1. Every `@name@` a template uses has a value in `ServerErrorPages`, and every value
   it defines is used. A typo in either direction silently draws a page with a stray
   `@styl@` in it.
2. Every class the templates use is styled by `styles/error-pages.css`. A class the
   stylesheet never matches is a piece of the design that quietly stopped drawing.
3. The renderer substitutes in one pass and escapes what came off the wire, which is
   what keeps a path like `/<script>` from becoming markup. The reference
   implementation is ported here in four lines and checked against cases the Kotlin
   side is documented to handle.
4. The 503 is reachable and stays narrow: a lost stylesheet or an API call must not
   be answered with a page, a browser on the phone itself must not be told the phone
   is out of reach, and `joinable` must never default to "unreachable".
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "app/src/main/assets/remote"
KOTLIN = ROOT / "app/src/main/java/com/pricealert/dossier/remote/ServerErrorPages.kt"

problems: list[str] = []


def fail(message: str) -> None:
    problems.append(message)


kotlin = KOTLIN.read_text(encoding="utf-8")

# ------------------------------------------------------- 1. placeholders ↔ values
used = set()
for name in ("error-classic.html", "error-bento.html"):
    text = (ASSETS / name).read_text(encoding="utf-8")
    found = set(re.findall(r"@([a-z_]+)@", text))
    if not found:
        fail(f"{name}: no placeholders at all — did the template lose its substitutions?")
    used |= found
    # A template that still mentions the reference page's sample values means a
    # placeholder was missed: those ids and strings are not copy.
    for sample in ("req_7c1a", "req_55d0", "req_9a3d", "/settings/notifications"):
        if sample in text:
            fail(f"{name}: still carries the reference page's sample value {sample}")

defined = set(re.findall(r'^\s+"([a-z_]+)" to ', kotlin, re.M))
if not defined:
    fail(f"{KOTLIN.name}: could not read the value map")

missing = sorted(used - defined)
unused = sorted(defined - used)
if missing:
    fail("template asks for values ServerErrorPages never defines: " + ", ".join(missing))
if unused:
    fail("ServerErrorPages defines values no template uses: " + ", ".join(unused))
print(f"placeholders: {len(used)} used, {len(defined)} defined, consistent"
      if not (missing or unused) else f"placeholders: {len(missing)} missing / {len(unused)} unused")

# --------------------------------------------------- 2. classes ↔ the stylesheet
css = (ASSETS / "styles/error-pages.css").read_text(encoding="utf-8")
styled = set(re.findall(r"\.([a-zA-Z_][\w-]*)", css))
for name in ("error-classic.html", "error-bento.html"):
    text = (ASSETS / name).read_text(encoding="utf-8")
    classes: set[str] = set()
    for attribute in re.findall(r'class="([^"]+)"', text):
        classes |= {one for one in attribute.split() if one}
    for attribute in re.findall(r"data-glyph=\"([^\"]+)\"", text):
        classes.add(f"glyph-{attribute}")          # marker only, not a class
    classes = {c for c in classes if not c.startswith("glyph-")}
    orphaned = sorted(classes - styled)
    if orphaned:
        fail(f"{name}: classes the stylesheet never styles → " + ", ".join(orphaned))
    print(f"{name}: {len(classes)} classes, all styled" if not orphaned else f"{name}: orphans")

# ------------------------------------------------------- 3. the renderer's contract
def escape(raw: str) -> str:
    return (raw.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            .replace('"', "&quot;").replace("'", "&#39;"))


def render(template: str, values: dict[str, str]) -> str:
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


cases = [
    # a value containing the syntax itself must not be expanded twice
    ("@a@", {"a": "@b@", "b": "reached"}, "@b@"),
    # an unknown name stays visible instead of vanishing
    ("x @nope@ y", {}, "x @nope@ y"),
    # a lone '@' and an unterminated one survive
    ("mail me @ home", {}, "mail me @ home"),
    ("ends with @", {}, "ends with @"),
    # empty value is a value, not a miss
    ("[@a@]", {"a": ""}, "[]"),
]
for template, values, expected in cases:
    got = render(template, values)
    if got != expected:
        fail(f"render({template!r}) → {got!r}, expected {expected!r}")

if escape("/<script>alert(\"x\")</script>") != "/&lt;script&gt;alert(&quot;x&quot;)&lt;/script&gt;":
    fail("escape() does not neutralise a path that looks like markup")

# `safeHref` must keep the two actions on this origin. The rule is in the Kotlin
# source; these are the shapes it is documented to catch.
safe_href = re.search(r"internal fun safeHref\(raw: String\): String \{(.*?)\n    \}", kotlin, re.S)
if not safe_href:
    fail("safeHref is missing")
else:
    body = safe_href.group(1)
    for guard in ("startsWith(\"//\")", "contains(\"://\")"):
        if guard not in body:
            fail(f"safeHref no longer refuses {guard}")

# The style cookie name appears in the Kotlin and in the dashboard's JavaScript;
# if they drift apart, a browser's choice stops reaching the error page.
cookie_name = re.search(r'STYLE_COOKIE = "([^"]+)"', kotlin)
js = (ASSETS / "js/ui-style.js").read_text(encoding="utf-8")
if not cookie_name:
    fail("STYLE_COOKIE is missing from ServerErrorPages")
elif f"'{cookie_name.group(1)}'" not in js:
    fail(f"js/ui-style.js does not write the {cookie_name.group(1)} cookie")

# ------------------------------------------------- 4. the 503 is reachable, and narrow
routes = (ROOT / "app/src/main/java/com/pricealert/dossier/remote/ServerRoutes.kt").read_text(
    encoding="utf-8")

if "ServerErrorPages.State.PHONE_UNREACHABLE" not in routes:
    fail("no route answers with the 503 state: the page exists but nothing serves it")

# The guard must only cover requests for a *page*. A browser that lost Wi-Fi keeps
# asking for its stylesheet and its favicon, and those say text/html too — giving
# them a document is how a 503 ends up painting over an already-loaded page.
if "fun ApplicationCall.wantsDocument(" not in routes:
    fail("wantsDocument is missing: the 503 would answer stylesheet requests too")

body = re.search(r"internal fun ApplicationCall\.wantsDocument\(path: String\): Boolean \{(.*?)\n\}",
                 routes, re.S)
if not body:
    fail("could not read wantsDocument")
else:
    text = body.group(1)
    if 'startsWith("/api/")' not in text:
        fail("wantsDocument no longer excludes /api/: an API call would get a page")
    if 'extension.isEmpty() || extension.equals("html"' not in text:
        fail("wantsDocument no longer limits itself to documents (extension-less or .html)")

# A loopback browser is the phone itself; Wi-Fi being down does not put the phone out
# of its own reach, and a page saying so would be nonsense.
if "isOnThisPhone(address)" not in routes:
    fail("the 503 does not exempt a browser running on the phone itself")

# `joinable` is what the guard reads, and a default of false would 503 everything.
manager = (ROOT / "app/src/main/java/com/pricealert/dossier/remote/ServerManager.kt").read_text(
    encoding="utf-8")
if "val joinable: Boolean = true," not in manager:
    fail("ServerStatus.joinable does not default to true: every request would answer 503")
if re.search(r"^\) \{", manager, re.M) is None:
    fail("could not read the ServerStatus class body")
# It must be a constructor parameter: `copy` ignores properties declared in the body,
# which is how the first attempt failed to compile at all.
body_start = manager.index("data class ServerStatus(")
ctor_end = manager.index(") {", body_start)
if "joinable" not in manager[body_start:ctor_end]:
    fail("joinable is not a constructor property: `copy(joinable = ...)` will not compile")
if "val joinable = primary != null" not in manager:
    fail("refreshNetwork does not record whether the phone is on a shared link")
if 'put("reachable", current.running && current.joinable)' not in manager:
    fail("/api/status no longer reports reachability, so a script cannot tell why it failed")

# The guard's own 503 must not be able to turn into a 500 about a missing template.
if "the 503 answer itself failed" not in routes:
    fail("the 503 page is not guarded against its own failure")

# Every state the enum defines must be one the page can actually be served with.
states = re.findall(r"^        ([A-Z_]+)\(\n            (\d{3}),", kotlin, re.M)
if [code for _, code in states] != ["404", "401", "500", "503"]:
    fail(f"the four states are not 404/401/500/503 in order: {states}")

if problems:
    print()
    for problem in problems:
        print("FAIL:", problem)
    print(f"\n{len(problems)} problem(s)")
    sys.exit(1)
print("\nOK — placeholders, stylesheet classes, rendering, the style cookie and the 503 rule agree")
