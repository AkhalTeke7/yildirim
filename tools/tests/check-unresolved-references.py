#!/usr/bin/env python3
"""Guards against the bug that broke `:app:compileReleaseKotlin`:

    MarketsScreen.kt:698  Unresolved reference 'positionNote'
    MarketsScreen.kt:1062 Unresolved reference 'indicatorLayers'

Two calls passed a value the compiler could not resolve: one was never declared
anywhere in the module, the other was a local of `MarketsScreen()` used inside
`MarketCard()`. The Kotlin compiler is the real judge of this, but it needs the
Android SDK and Compose on the classpath, so a checkout without them (this one)
can carry the mistake for months — which is exactly what happened.

This is a narrow reading of the source, not a type checker. It only judges a
*bare identifier used as an argument value* (`note = positionNote`), and only in
two cases that cannot be explained any other way:

  1. the name is declared nowhere in `app/src/main/java` — not a parameter, local,
     lambda parameter, loop variable, class member, enum entry, top-level
     declaration or import; or
  2. the name is declared, but not where it is used: nothing in the enclosing
     top-level function (its parameters, locals, destructuring, lambda
     parameters) and no module-wide declaration makes it visible there.

Everything else is left alone, which is what keeps it free of the false
positives a real scope analysis would produce. Verified quiet across all 139
files, and both rules were mutation-tested against the two bugs above.

It caught `menuMuted` in `MarketsScreen.kt` (`color = menuMuted`, declared
nowhere) and the report was read as pre-existing noise, so it merged and broke
`:app:compileDebugKotlin` on a real machine. Two things follow from that:

  - a guard that prints FAILED means the compiler will too — never reclassify one
    as "baseline" without a build to prove it, and
  - `tools/tests/run-guards.py` now compares against a recorded baseline so a
    guard that starts failing fails the change, while the ten that were already
    red stay red without hiding a new one.

Two false positives were fixed in the same pass, both of which would have made
the guard easy to ignore: `splitCells` is expression-bodied, and reading "its"
brace body found the *next* function's, attributing `interactive` to the wrong
function; and `require` (Kotlin stdlib) was flagged because the module happens to
declare `ApplicationCall.require` elsewhere.

Still not detected, deliberately: an extension declared in another package and
called without an import (`isPositionTool`). Distinguishing it from
`Regex.matches` needs type inference; a `\w+\.\w+\(` rule flagged four
stdlib calls, so it was removed rather than shipped noisy.

Run: python3 tools/tests/check-unresolved-references.py
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "app/src/main/java"

# Kotlin literals and keywords that are never "declared".
LITERALS = {
    "true", "false", "null", "it", "this", "super", "Unit", "Nothing",
}

# Kotlin stdlib callables. A bare identifier never resolves to another package's
# extension, so a same-named extension elsewhere in the module is not a candidate.
STDLIB = {
    "require", "check", "error", "run", "let", "also", "apply", "with", "repeat",
    "lazy", "arrayOf", "listOf", "mapOf", "setOf", "emptyList", "emptyMap",
    "maxOf", "minOf", "abs", "println", "TODO", "synchronized",
}

problems: list[str] = []


# --------------------------------------------------------------------------
# reading the source without shifting a single offset
# --------------------------------------------------------------------------

def strip_comments_and_strings(src: str) -> str:
    """Blank out comments and string literals, keeping every offset intact."""
    out = list(src)

    def blank(start: int, end: int) -> None:
        for index in range(start, min(end, len(out))):
            if out[index] != "\n":
                out[index] = " "

    i, n = 0, len(src)
    while i < n:
        c = src[i]
        if c == "/" and i + 1 < n and src[i + 1] == "/":
            start = i
            while i < n and src[i] != "\n":
                i += 1
            blank(start, i)
        elif c == "/" and i + 1 < n and src[i + 1] == "*":
            start = i
            i += 2
            while i + 1 < n and not (src[i] == "*" and src[i + 1] == "/"):
                i += 1
            i = min(i + 2, n)
            blank(start, i)
        elif src.startswith('"""', i):
            start = i
            i += 3
            while i + 2 < n and not src.startswith('"""', i):
                i += 1
            i = min(i + 3, n)
            blank(start, i)
        elif c == '"':
            # a template may hold nested quotes: "${if (x) "a" else "b"}"
            start = i
            i += 1
            depth = 0
            while i < n:
                if src[i] == "\\":
                    i += 2
                    continue
                if src[i] == "$" and i + 1 < n and src[i + 1] == "{":
                    depth += 1
                    i += 2
                    continue
                if depth and src[i] == "}":
                    depth -= 1
                    i += 1
                    continue
                if src[i] == '"' and depth == 0:
                    i += 1
                    break
                i += 1
            blank(start, i)
        elif c == "'":
            start = i
            i += 1
            while i < n and src[i] != "'":
                i += 1 if src[i] != "\\" else 2
            i += 1
            blank(start, i)
        else:
            i += 1
    return "".join(out)


def matching_paren(text: str, open_index: int) -> int:
    depth = 0
    for i in range(open_index, len(text)):
        if text[i] == "(":
            depth += 1
        elif text[i] == ")":
            depth -= 1
            if depth == 0:
                return i
    return len(text) - 1


def split_top_level(text: str) -> list[str]:
    parts: list[str] = []
    current = ""
    depth = 0
    previous = ""
    for ch in text:
        if ch in "(<[":
            depth += 1
        elif ch in ")>]":
            # `->` is an arrow, not a closing angle bracket
            if not (ch == ">" and previous == "-"):
                depth -= 1
        if ch == "," and depth == 0:
            parts.append(current)
            current = ""
        else:
            current += ch
        previous = ch
    if current.strip():
        parts.append(current)
    return parts


def parameter_names(params: str) -> set[str]:
    names: set[str] = set()
    for part in split_top_level(params):
        part = re.sub(r"^\s*@\w+(?:\([^)]*\))?\s*", "", part.strip())
        part = re.sub(r"^vararg\s+", "", part)
        match = re.match(r"(\w+)\s*:", part)
        if match:
            names.add(match.group(1))
    return names


FUN_HEAD = re.compile(r"\bfun\s+(?:<[^>]*>\s*)?(?:[\w.]+\.)?(\w+)\s*\(")
TOP_FUN = re.compile(
    r"^(?:@\w+(?:\([^)]*\))?\s*\n\s*)*(?:private |internal |public |protected )?"
    r"(?:suspend |inline |operator )*fun\s+(?:<[^>]*>\s*)?(?:[\w.]+\.)?(\w+)\s*\(",
    re.M,
)


def module_declarations(text: str) -> set[str]:
    """Every name declared anywhere in one file, whatever its scope."""
    names: set[str] = set()
    for match in re.finditer(r"\b(?:val|var|fun|class|object|interface|typealias)\s+(\w+)", text):
        names.add(match.group(1))
    for match in re.finditer(r"\bimport\s+([\w.]+)", text):
        names.add(match.group(1).split(".")[-1])
    for match in FUN_HEAD.finditer(text):
        open_index = match.end() - 1
        names |= parameter_names(text[open_index + 1:matching_paren(text, open_index)])
    for match in re.finditer(r"\{\s*([\w\s,:]*?)\s*->", text):
        for part in match.group(1).split(","):
            part = part.split(":")[0].strip()
            if part.isidentifier():
                names.add(part)
    for match in re.finditer(r"\bfor\s*\(\s*(\w+)\s+in\b|\bcatch\s*\(\s*(\w+)\s*:", text):
        names.update(group for group in match.groups() if group)
    for match in re.finditer(r"^\s*([A-Z][A-Z0-9_]*)\s*[,;]?\s*$", text, re.M):
        names.add(match.group(1))
    return names


def function_end(text: str, close_paren: int) -> int:
    """Where a function's declaration stops.

    A brace body ends at its matching `};` an expression body (`= expr`) ends at
    the end of that expression. Reading the brace body of an expression-bodied
    function finds the *next* function's braces instead, which makes the next
    function's locals look like they belong to this one — that is how
    `inlineMarkdown`'s `interactive` was reported against `splitCells`.
    """
    after = close_paren + 1
    # skip a return type, an `=`, or whitespace up to the body
    eq = re.search(r"=\s*", text[after:after + 200])
    brace = re.search(r"\{", text[after:after + 200])
    if eq and (not brace or eq.start() < brace.start()):
        # expression body: run to the end of the line, plus any wrapped lines
        start = after + eq.end()
        index, depth = start, 0
        while index < len(text):
            char = text[index]
            if char in "([{":
                depth += 1
            elif char in ")]}":
                if depth == 0:
                    break
                depth -= 1
            elif char == "\n" and depth == 0:
                # a wrapped expression continues while the next line is indented
                # and does not open a new declaration
                rest = text[index + 1:]
                nxt = rest.split("\n", 1)[0]
                if nxt.strip() and not re.match(r"\s*(?:@\w+|fun |private |internal |public |val |var )", nxt):
                    index += 1
                    continue
                break
            index += 1
        return start, index
    return -1, -1


def top_level_spans(text: str) -> list[tuple[int, int, int, str, set[str]]]:
    """(start, body start, end, name, parameters) for each top-level function."""
    spans = []
    for match in TOP_FUN.finditer(text):
        open_paren = match.end() - 1
        close_paren = matching_paren(text, open_paren)
        expr_start, expr_end = function_end(text, close_paren)
        if expr_start != -1:
            params = parameter_names(text[open_paren + 1:close_paren])
            spans.append((match.start(), expr_start, expr_end, match.group(1), params))
            continue
        body = text.find("{", close_paren)
        if body == -1:
            continue
        depth, end = 0, len(text) - 1
        for i in range(body, len(text)):
            if text[i] == "{":
                depth += 1
            elif text[i] == "}":
                depth -= 1
                if depth == 0:
                    end = i
                    break
        params = parameter_names(text[open_paren + 1:close_paren])
        spans.append((match.start(), body, end, match.group(1), params))
    return spans


def names_visible_in(text: str, body: int, end: int) -> set[str]:
    """Everything a body can name on its own: parameters, locals, lambda parameters."""
    chunk = text[body:end]
    visible: set[str] = set()
    for match in re.finditer(r"\b(?:val|var)\s+(\w+)", chunk):
        visible.add(match.group(1))
    for match in re.finditer(r"\b(?:val|var)\s*\(([^)]*)\)", chunk):  # destructuring
        for part in match.group(1).split(","):
            if part.strip().isidentifier():
                visible.add(part.strip())
    for match in re.finditer(r"\{\s*([\w\s,:]*?)\s*->", chunk):
        for part in match.group(1).split(","):
            part = part.split(":")[0].strip()
            if part.isidentifier():
                visible.add(part)
    for match in re.finditer(r"\bfor\s*\(\s*(\w+)\s+in\b|\bcatch\s*\(\s*(\w+)\s*:", chunk):
        visible.update(group for group in match.groups() if group)
    # parameters of the function itself and of any function nested in it
    for match in FUN_HEAD.finditer(text, body, end):
        open_paren = match.end() - 1
        visible |= parameter_names(text[open_paren + 1:matching_paren(text, open_paren)])
    return visible


# --------------------------------------------------------------------------
# the check
# --------------------------------------------------------------------------

ARGUMENT = re.compile(r"([A-Za-z_]\w*)\s*=\s*([A-Za-z_]\w*)\s*(?=[,)])")




def main() -> int:
    if not SRC.exists():
        print(f"FAILED - {SRC} is missing")
        return 1

    files = sorted(SRC.rglob("*.kt"))
    if not files:
        print(f"FAILED - no Kotlin sources under {SRC}")
        return 1

    sources = {path: strip_comments_and_strings(path.read_text(encoding="utf-8")) for path in files}

    known: set[str] = set()
    global_names: set[str] = set()
    spans_by_file: dict[Path, list] = {}
    for path, text in sources.items():
        known |= module_declarations(text)
        spans = top_level_spans(text)
        spans_by_file[path] = spans
        # a name declared outside every function body is visible everywhere
        for match in re.finditer(r"\b(?:val|var|fun|class|object|interface|typealias)\s+(\w+)", text):
            if not any(body <= match.start() <= end for _, body, end, _, _ in spans):
                global_names.add(match.group(1))
        for match in re.finditer(r"\bimport\s+([\w.]+)", text):
            global_names.add(match.group(1).split(".")[-1])
        for match in re.finditer(r"^\s*([A-Z][A-Z0-9_]*)\s*[,;]?\s*$", text, re.M):
            global_names.add(match.group(1))

    for path, text in sources.items():
        spans = spans_by_file[path]
        relative = path.relative_to(ROOT).as_posix()

        # parameter lists are declarations, not call sites
        default_spans = []
        for match in FUN_HEAD.finditer(text):
            open_index = match.end() - 1
            default_spans.append((open_index, matching_paren(text, open_index)))

        def enclosing(offset):
            for _, body, end, name, params in spans:
                if body <= offset <= end:
                    return body, end, name, params
            return None

        for match in ARGUMENT.finditer(text):
            argument, value = match.group(1), match.group(2)
            offset = match.start(2)
            if value in LITERALS:
                continue
            if any(start < offset < end for start, end in default_spans):
                continue
            line = text[:offset].count("\n") + 1

            if value not in known:
                # `require` is Kotlin stdlib; a name declared on a receiver in
                # another package (`ApplicationCall.require`) is not what a bare
                # identifier resolves to, and stdlib is not in `known`.
                if value in STDLIB:
                    continue
                problems.append(
                    f"{relative}:{line} '{argument} = {value}' — "
                    f"'{value}' is declared nowhere in the module"
                )
                continue

            if value in global_names:
                continue
            scope = enclosing(offset)
            if scope is None:
                continue
            body, end, name, params = scope
            visible = params | names_visible_in(text, body, end)
            if value not in visible:
                problems.append(
                    f"{relative}:{line} '{argument} = {value}' — "
                    f"'{value}' is not declared in {name}()"
                )

    # A bare `abs(` without its kotlin.math import compiles nowhere, yet reads
    # fine to every needle above (it is a call, not a named argument): pin the
    # import for every unqualified math call the sources make.
    for path, text in sources.items():
        for fn in ("abs", "sqrt", "ceil", "floor", "pow", "sin", "cos", "tan",
                   "exp", "ln", "log2", "log10", "hypot", "atan2"):
            if re.search(rf"(?<![\w.]){fn}\(", text) and f"kotlin.math.{fn}" not in text:
                problems.append(f"{path.name}: unqualified `{fn}(` without a kotlin.math import")

    if problems:
        print(f"FAILED - {len(problems)} reference(s) the compiler would reject:\n")
        for problem in sorted(set(problems)):
            print(f"  - {problem}")
        return 1

    print(
        f"OK - {len(sources)} Kotlin files: every bare identifier passed as an argument "
        "is declared, and declared where it is used"
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
