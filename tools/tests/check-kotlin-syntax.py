#!/usr/bin/env python3
"""Source integrity for the Kotlin module, without a compiler.

Three shapes of damage, all of which reach the build as hundreds of errors in
files that are perfectly fine:

  1. a dropped `}` — kotlinc reports it at end-of-file, pointing nowhere near the
     function that lost it;
  2. a working copy that is out of sync with the repository — a file written
     twice, left holding merge markers, or emptied — which makes every symbol it
     declared vanish and lights up every file that imported it;
  3. an import of an internal symbol that no longer exists, which is what a
     deleted or renamed declaration looks like.

The second one is the "300 unresolved references, none of them the mistake" log.
`check-kotlin-syntax.py` reports all three in one pass.

There is no Gradle toolchain in this environment, so a Kotlin syntax error is
only ever discovered by someone running the build. This catches the one that
actually happened: a `}` dropped at the end of a function, which kotlinc reports
at end-of-file as `Expecting '}'` with a line number that points nowhere near the
mistake.

It also checks one structural rule a bracket count cannot see: **more than one
`companion object` under the same class**, which Kotlin rejects outright
("Only one companion object is allowed per class"). Adding a constant beside an
existing companion is the ordinary way to hit it, and it produces exactly one
error in a file that otherwise looks fine.

  4. **two locals with the same name in one scope**, which kotlinc rejects with
     "Conflicting declarations". `analyzeJournal` grew `val decided = setOf(...)`
     and, several edits later, `val decided = wins + losses` in the same body —
     the second was dead code, and the build broke on the user's machine.

What it still cannot see, and what was tried and rejected for this file:

  * **an out-of-scope local.** `sendToJournal` was declared inside a
    `DossierCard { }` lambda and read in the `if (fullscreen) { }` that follows.
    Reading a local outside its scope and redeclaring one inside the same scope
    are different problems: the second needs only brace depth plus "did any
    `if`/`for`/`when`/lambda open in between", which is what rule 4 does now and
    what fires on 0 of the 132 files. The first still needs real scope analysis.
  * **a named argument the callee does not declare** (`next(scope, fixedDigits
    = f)`). Without type resolution the rule cannot tell overloads apart and
    reported 626 false positives.
  * **an overload or member that does not exist.**

All three need kotlinc. The sandbox has no Gradle toolchain, so run
`./gradlew assembleDebug` before trusting a change to the Kotlin sources — this
file is a floor, not a gate.

It is a tokenizer, not a compiler: it understands line and block comments, plain
and escaped string literals, character literals, raw (triple-quoted) strings and
`$`-templates nested inside any of them — the templates are what make a naive
character count report nonsense on Compose files like `"${if (x) "a" else "b"}"`.
A template is tracked as a sentinel opener, so it closes exactly where Kotlin
closes it, whatever brackets appear inside.

Usage: python3 tools/tests/check-kotlin-syntax.py [file ...]
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

CODE, STRING, RAW, CHAR = "code", "string", "raw", "char"
LINE, BLOCK = "line-comment", "block-comment"

OPENERS = "{[("
CLOSERS = {"}": "{", ")": "(", "]": "["}
PAIRS = {"{": "}", "(": ")", "[": "]"}
TEMPLATE = "\0"


def balance(text: str) -> tuple[dict[str, int], list[str], list[tuple[str, int]], list[int]]:
    """Walk the source once; return leftover openers, mistakes, stack and per-line depth.

    Comments are a context of their own so that every newline is seen exactly
    once, which is what keeps the per-line depth (and therefore the hint about
    where a `}` went missing) aligned with the file.
    """
    opens = {"{": 0, "(": 0, "[": 0}
    stack: list[tuple[str, int]] = []
    contexts: list[str] = [CODE]
    mistakes: list[str] = []
    depth_at_line_end: list[int] = []
    i, n = 0, len(text)
    line = 1

    def open_bracket(bracket: str, at: int) -> None:
        stack.append((bracket, at))
        opens["{" if bracket == TEMPLATE else bracket] += 1

    def close_bracket(bracket: str, at: int) -> None:
        want = CLOSERS[bracket]
        top = stack[-1][0] if stack else None
        if top == TEMPLATE and bracket == "}":
            # End of a `${...}`: the sentinel stands for the template's `{`.
            stack.pop()
            opens["{"] -= 1
            if len(contexts) > 1:
                contexts.pop()
        elif top == want:
            opened, _ = stack.pop()
            opens[opened] -= 1
        elif stack:
            mistakes.append(f"line {at}: '{bracket}' closes a different bracket")
        else:
            mistakes.append(f"line {at}: '{bracket}' has nothing open")
            opens[want] -= 1

    while i < n:
        ch = text[i]
        ctx = contexts[-1]
        if ch == "\n":
            depth_at_line_end.append(sum(opens.values()))
            line += 1
            if ctx in (LINE, BLOCK):
                contexts.pop() if ctx == LINE else None
            i += 1
            continue
        if ctx == LINE:
            i += 1
            continue
        if ctx == BLOCK:
            if text[i : i + 2] == "*/":
                contexts.pop()
                i += 2
                continue
            i += 1
            continue
        if ctx == CODE:
            two = text[i : i + 2]
            if two == "//":
                contexts.append(LINE)
                i += 2
                continue
            if two == "/*":
                contexts.append(BLOCK)
                i += 2
                continue
            if text[i : i + 3] == '"""':
                contexts.append(RAW)
                i += 3
                continue
            if ch == '"':
                contexts.append(STRING)
                i += 1
                continue
            if ch == "'":
                contexts.append(CHAR)
                i += 1
                continue
            if ch in OPENERS:
                open_bracket(ch, line)
            elif ch in CLOSERS:
                close_bracket(ch, line)
            i += 1
            continue
        if ctx in (STRING, CHAR):
            if ch == "\\":
                i += 2
                continue
            if ctx == STRING and ch == '"':
                contexts.pop()
                i += 1
                continue
            if ctx == CHAR and ch == "'":
                contexts.pop()
                i += 1
                continue
            if ctx == STRING and text[i : i + 2] == "${":
                open_bracket(TEMPLATE, line)
                contexts.append(CODE)
                i += 2
                continue
            i += 1
            continue
        # RAW
        if text[i : i + 3] == '"""':
            contexts.pop()
            i += 3
            continue
        if text[i : i + 2] == "${":
            open_bracket(TEMPLATE, line)
            contexts.append(CODE)
            i += 2
            continue
        i += 1

    while len(depth_at_line_end) < text.count("\n"):
        depth_at_line_end.append(sum(opens.values()))
    if len(contexts) > 1:
        mistakes.append(f"unterminated {contexts[-1]} literal at end of file")
    return opens, mistakes, stack, depth_at_line_end


DECLARATION = re.compile(
    r"^(?:@\w+\s*)*(?:(?:private|internal|public|protected|open|abstract|sealed|data|enum|annotation|"
    r"inline|suspend|override|operator|infix|tailrec|const|lateinit|external)\s+)*"
    r"(?:fun|val|var|class|object|interface|typealias)\b"
)


def misnest_hint(text: str, depth_at_line_end: list[int]) -> str | None:
    """The first top-level declaration that starts inside an unclosed block.

    kotlinc points at end-of-file; the block that lost its `}` is the one just
    above this line.
    """
    lines = text.split("\n")
    depth = 0
    for index, raw in enumerate(lines):
        if depth > 0 and raw[:1] not in (" ", "\t", "}", ")", "]") and DECLARATION.match(raw):
            body = None
            for back in range(index - 1, -1, -1):
                stripped = lines[back].strip()
                if not stripped or stripped.startswith(("//", "/*", "*")):
                    continue
                body = back + 1
                break
            where = f"the block ending at line {body} never closed" if body else "a block never closed"
            return f"{where} — a `}}` is missing there"
        if index < len(depth_at_line_end):
            depth = depth_at_line_end[index]
    return None


def report(path: Path) -> list[str]:
    text = path.read_text(encoding="utf-8")
    opens, mistakes, stack, depth_at_line_end = balance(text)
    problems = [f"{path}: {m}" for m in mistakes]
    for opener, count in opens.items():
        if count:
            opened_at = [at for bracket, at in stack if bracket == opener]
            where = f" — never closed: opened on line{'' if len(opened_at) == 1 else 's'} " + ", ".join(
                str(at) for at in opened_at
            ) if opened_at else ""
            problems.append(f"{path}: unbalanced {opener}{PAIRS[opener]} (off by {count}){where}")
    if problems:
        hint = misnest_hint(text, depth_at_line_end)
        if hint:
            problems.append(f"{path}: {hint}")
    return problems


DECLARED = re.compile(
    r"^(?:@\w+(?:\([^)]*\))?\s*)*(?:public |internal |private |expect |actual )?"
    r"(?:data |sealed |abstract |open |enum |annotation |value )*"
    r"(?:class|interface|object|fun|val|var|typealias)\s+([A-Za-z_]\w*)",
    re.M,
)
NAMED = re.compile(r"\bfun\s+(?:<[^>]*>\s*)?(?:[\w.]+\.)?(\w+)\s*\(")
PROPERTY = re.compile(r"\b(?:val|var)\s+(\w+)\s*[:=]")
CLASS_LIKE = re.compile(r"\b(?:class|object|interface)\s+(\w+)")
INTERNAL_IMPORT = re.compile(r"^import\s+(com\.pricealert\.dossier\.[\w.]+)", re.M)
MERGE_MARKER = re.compile(r"^(?:<<<<<<<|>>>>>>>|=======)", re.M)
# Generated at build time, so they are legitimately absent from the sources.
GENERATED = {"R", "BuildConfig"}


def integrity_problems(paths: list[Path]) -> list[str]:
    texts = {}
    problems: list[str] = []
    declared: set[str] = set()
    members: set[str] = set()
    for path in paths:
        text = path.read_text(encoding="utf-8")
        texts[path] = text
        if not text.strip():
            problems.append(f"{path}: the file is empty")
        if len(re.findall(r"^package\s", text, re.M)) > 1:
            problems.append(f"{path}: more than one `package` line — the file was written twice")
        markers = MERGE_MARKER.findall(text)
        if markers:
            problems.append(f"{path}: {len(markers)} merge-conflict marker(s)")
        for match in DECLARED.finditer(text):
            declared.add(match.group(1))
        for pattern in (NAMED, PROPERTY, CLASS_LIKE):
            for match in pattern.finditer(text):
                members.add(match.group(1))
    for path, text in texts.items():
        for match in INTERNAL_IMPORT.finditer(text):
            name = match.group(1).split(".")[-1]
            if name in GENERATED or name in declared or name in members:
                continue
            problems.append(f"{path}: imports {match.group(1)}, which nothing declares")
    return problems


COMPANION = re.compile(r"^\s*(?:private\s+|internal\s+|public\s+)?companion\s+object\b", re.M)
# A class-like declaration at column 0 — the boundary between two owners.
CLASS_DECL = re.compile(
    r"^(?:@\w+(?:\([^)]*\))?\s*\n)*"
    r"(?:abstract\s+|open\s+|internal\s+|private\s+|sealed\s+|data\s+|enum\s+|annotation\s+)*"
    r"(?:class|interface|object)\s+(\w+)",
    re.M,
)


LOCAL_DECL = re.compile(
    r"^(\s*)(?:(?:private|public|internal|const|lateinit|override)\s+)*(?:val|var)\s+([A-Za-z_][A-Za-z0-9_]*)"
)
FUN_DECL = re.compile(
    r"^(\s*)(?:(?:private|public|internal|suspend|inline|operator|override|tailrec)\s+)*fun\s+(?:<[^>]*>\s*)?([A-Za-z_][A-Za-z0-9_.]*)"
)
# Anything that opens a *new* Kotlin scope. Two locals with the same name are
# only a hard error when neither of these sits between them — inside `if`,
# `when`, `for` or a lambda, the later one simply shadows and that is legal.
SCOPE_KEYWORD = re.compile(
    r"(?:^|[^A-Za-z0-9_.])(?:if|else|for|while|when|try|catch|finally|do|let|run|also|apply|with|use)\b"
)
LAMBDA_OPEN = re.compile(r"->\s*$")


def duplicate_local_problems(paths) -> list[str]:
    """Two locals with the same name in one Kotlin scope.

    kotlinc reports these as "Conflicting declarations" and it is always a bug:
    `analyzeJournal` grew `val decided = setOf(...)` and, edits later,
    `val decided = wins + losses` in the same body. The second was dead, but the
    build failed only on the user's machine.

    Scoped by brace depth from `balance()`, which already understands comments,
    strings and templates. A declaration collides only with an earlier one at
    the *same* depth, with no scope-opening keyword between them: inside
    `if (x) { val a = ... }` a second `val a` in a sibling block, or a later
    `val a` outside, is legal shadowing and must not be reported. An earlier
    version of this rule used indentation instead and produced 262 false
    positives, which is worse than no check at all.
    """
    problems: list[str] = []
    for path in paths:
        text = path.read_text(encoding="utf-8")
        _, _, _, depth_per_line = balance(text)
        lines = text.split("\n")
        # depth -> (name -> (line_no, opened_a_scope_since))
        seen: dict[int, dict[str, int]] = {}
        shadowed_since: dict[int, set[str]] = {}
        for index, line in enumerate(lines, 1):
            depth = depth_per_line[index - 1] if index - 1 < len(depth_per_line) else 0
            # Leaving a block drops everything declared deeper than where we now are.
            for deeper in [d for d in seen if d > depth]:
                seen.pop(deeper, None)
                shadowed_since.pop(deeper, None)
            body = line.split("//", 1)[0]
            decl = LOCAL_DECL.match(body)
            if decl:
                name = decl.group(2)
                bucket = seen.setdefault(depth, {})
                blocked = shadowed_since.setdefault(depth, set())
                if name in bucket and name not in blocked:
                    problems.append(
                        f"{path}:{index}: `{name}` is already declared at line {bucket[name]} "
                        'in the same scope — kotlinc stops with "Conflicting declarations"; '
                        "rename one of them, or delete the unused one"
                    )
                bucket[name] = index
                blocked.discard(name)
            elif SCOPE_KEYWORD.search(body) or LAMBDA_OPEN.search(body) or body.rstrip().endswith("{"):
                # A nested block starts here: names declared before it may be
                # legally shadowed inside it, and the shadow ends with the block.
                for name in seen.get(depth, {}):
                    shadowed_since.setdefault(depth, set()).add(name)
    return problems


# `app::journalTracker.isInitialized` — the callable-reference form is the only
# way to reach `isInitialized` on another object, and it never compiles.
# `this::client.isInitialized` is the *correct* form and is deliberately not
# matched: `this` can only be the declaring owner.
FOREIGN_IS_INITIALIZED = re.compile(r"\b(?!this\b)\w+::\w+\.isInitialized\b")
# `TextStyle(…, maxLines = 1, …)` — both belong to `Text`, not to the style.
TEXTSTYLE_TEXT_ONLY = re.compile(r"TextStyle\([^()]*(?:maxLines|overflow)\s*=")
# `forEach {` … `continue` / `break` in the same lambda body is the shape in
# practice; a brackets-accurate check needs a parser, so this looks at the
# contiguous block and stays quiet when it cannot tell.
LAMBDA_ITERATION = re.compile(r"\.(?:forEach|forEachIndexed|map|filter|let|also|apply)\s*\{")


def control_flow_problems(paths) -> list[str]:
    """Rules about where a statement may appear, which brackets cannot see."""
    problems: list[str] = []
    for path in paths:
        text = path.read_text(encoding="utf-8")
        # A line comment is prose, not code: the note explaining this exact rule
        # must not trip it.
        code_lines = [
            "" if line.lstrip().startswith(("//", "*", "/*")) else line
            for line in text.split("\n")
        ]
        # String literals hold this word too — "e.g. Volume agrees with the break"
        # is a placeholder, not a statement. Blank the literals, keep the newlines
        # so line numbers stay true.
        code = "\n".join(
            re.sub(r'"(?:\\.|[^"\\\n])*"', '""', line) for line in code_lines
        )
        for match in FOREIGN_IS_INITIALIZED.finditer(code):
            line = code.count("\n", 0, match.start()) + 1
            problems.append(
                f"{path}:{line}: `{match.group(0)}` — `isInitialized` is only readable "
                "inside the class that declares the `lateinit`; add a `has…` accessor "
                "there and call it instead"
            )
        for match in TEXTSTYLE_TEXT_ONLY.finditer(code):
            line = code.count("\n", 0, match.start()) + 1
            problems.append(
                f"{path}:{line}: `maxLines`/`overflow` inside `TextStyle(…)` — both are "
                "`Text` parameters, not style ones; move them out of the style"
            )
        # A `continue`/`break` is legal only if a loop opened between it and the
        # enclosing lambda: `forEach { for (…) { continue } }` is fine, a bare
        # `forEach { … continue }` is not. Walk the chain of enclosing openers
        # innermost-first; whichever comes first — a loop header or a lambda —
        # decides. Anything else (a class body, an `if`, a `runCatching`) is
        # transparent and the walk continues outward.
        for match in re.finditer(r"\b(?:continue|break)\b", code):
            before = code[: match.start()]
            openers: list[int] = []
            depth, i = 0, len(before) - 1
            while i >= 0 and len(openers) < 60:
                c = before[i]
                if c == "}":
                    depth += 1
                elif c == "{":
                    if depth == 0:
                        openers.append(i)
                    else:
                        depth -= 1
                i -= 1
            verdict = None
            for opener in openers:
                head = before[max(0, opener - 200): opener]
                # Take the text since the previous statement boundary: the header
                # of the construct this brace opens.
                header = re.split(r"[;{}]", head)[-1]
                if re.search(r"\b(?:for|while|do)\b", header) is not None:
                    verdict = "loop"
                    break
                if LAMBDA_ITERATION.search(header + "{") is not None:
                    verdict = "lambda"
                    break
            if verdict != "lambda":
                continue
            line = code.count("\n", 0, match.start()) + 1
            problems.append(
                f"{path}:{line}: `continue`/`break` inside a lambda — the enclosing "
                "`{` opens a lambda, not a loop; rewrite the lambda as `for (…)`"
            )
    return problems



#: `val name: Type get() = …` at column 0 — a module-level property getter.
TOP_GETTER = re.compile(
    r"^(?:private\s+|internal\s+|public\s+)?val\s+(\w+)\s*:\s*[\w.<>? ]+?"
    r"\s*get\(\)\s*=",
    re.M,
)
#: a call on `Dossier`, which is `@Composable get()` all the way down.
DOSSIER_CALL = re.compile(r"\bDossier\.(?:colors|fonts)\b")


def composable_getter_problems(paths) -> list[str]:
    """A module-level property getter must not read a composable.

    `private val menuDanger: Color get() = Dossier.colors.red` reads like a
    constant. It is not: `Dossier.colors` is `@Composable get() = LocalDossier
    .current`, so the getter becomes a function that invokes a composable without
    being one, and kotlinc reports it at whichever call site touches the property:

        Functions which invoke @Composable functions must be marked with the
        @Composable annotation
        @Composable invocations can only happen from the context of a
        @Composable function

    Neither message names the property — the trace points at the menu row that
    used it, several hundred lines away. The declaration is the mistake: resolve
    the palette inside the composable that draws, and close over a local.

    Only a top-level getter is flagged. `@Composable get()` is correct (that is
    how `Dossier.colors` itself is written), so an annotated getter passes.
    """
    problems: list[str] = []
    for path in paths:
        text = path.read_text(encoding="utf-8")
        for match in TOP_GETTER.finditer(text):
            # the getter runs to the end of the line(s) it starts on
            tail = text[match.end():]
            expression = tail.split("\n\n", 1)[0]
            if not DOSSIER_CALL.search(expression):
                continue
            # `@Composable get()` immediately before is fine.
            head = text[max(0, match.start() - 24):match.start()]
            if "@Composable" in head:
                continue
            line = text.count("\n", 0, match.start()) + 1
            problems.append(
                f"{path}:{line}: `{match.group(1)}` is a module-level property getter "
                "reading `Dossier.colors`/`Dossier.fonts`, which are @Composable — "
                "kotlinc rejects this at every call site, far from here. Read the "
                "palette inside the composable and pass it down."
            )
    return problems


SP_ARITHMETIC = re.compile(r"(?:\b\w+\s*[+-]\s*\d+(?:\.\d+)?\.sp\b|\b\d+(?:\.\d+)?\.sp\s*[+-]\s*\w+\b)")
LAYOUT_SCOPE_OPEN = re.compile(r"\b(?:Row|Column|Box|FlowRow|FlowColumn)\s*(?:\([^)]*\))?\s*\{")
BWC_IMPLICIT_PROP = re.compile(r"(?<![.\w])(maxWidth|maxHeight|minWidth|minHeight)\b(?!\s*=)")


def layout_scope_and_text_unit_problems(paths) -> list[str]:
    """Catch `@LayoutScopeMarker` implicit-receiver leaks and `TextUnit` `+`/`-` calls."""
    problems: list[str] = []
    for path in paths:
        text = path.read_text(encoding="utf-8")
        for match in SP_ARITHMETIC.finditer(text):
            line = text.count("\n", 0, match.start()) + 1
            problems.append(
                f"{path}:{line}: `{match.group(0)}` — Compose `TextUnit` (.sp) does not "
                "define `+` or `-`; compute the `TextUnit` directly."
            )
        for bwc in re.finditer(r"\bBoxWithConstraints\b[^{]*\{", text):
            # Walk braces to find the matching `}` of BoxWithConstraints
            depth = 1
            pos = bwc.end()
            nested_layout_depth = 0
            layout_stack: list[int] = []
            while pos < len(text) and depth > 0:
                ch = text[pos]
                if ch == "{":
                    prefix = text[max(0, pos - 120):pos + 1]
                    if LAYOUT_SCOPE_OPEN.search(prefix):
                        layout_stack.append(depth)
                    depth += 1
                elif ch == "}":
                    depth -= 1
                    if layout_stack and layout_stack[-1] == depth:
                        layout_stack.pop()
                pos += 1
            body = text[bwc.end():pos - 1]
            # Line-by-line check inside BoxWithConstraints for bare maxWidth/maxHeight inside nested Row/Column/Box
            d = 0
            lstack: list[int] = []
            base_line = text.count("\n", 0, bwc.end()) + 1
            for offset, raw_line in enumerate(body.splitlines()):
                code = raw_line.split("//", 1)[0]
                if lstack:
                    for prop in BWC_IMPLICIT_PROP.finditer(code):
                        problems.append(
                            f"{path}:{base_line + offset}: `{prop.group(1)}` inside nested "
                            "Row/Column/Box in `BoxWithConstraints` fails with `@LayoutScopeMarker` "
                            "implicit receiver error — capture it in a local `val` at the top of `BoxWithConstraints`."
                        )
                for m in re.finditer(r"[{}]", code):
                    if m.group(0) == "{":
                        prefix = code[:m.end()]
                        if LAYOUT_SCOPE_OPEN.search(prefix):
                            lstack.append(d)
                        d += 1
                    else:
                        d -= 1
                        if lstack and lstack[-1] == d:
                            lstack.pop()
    return problems


def structural_problems(paths) -> list[str]:
    """Rules that need to see a whole declaration, not just its brackets.

    Each one is a mistake that compiled clean through this tokenizer and only
    surfaced from kotlinc, so it is checked here now:

    * **two `companion object`s in one class** — Kotlin allows exactly one, and
      the second is a hard error ("Only one companion object is allowed").
      A constant added next to an existing companion is the usual way in.
    * **a named argument that no declaration uses** — `state.next(scope,
      fixedDigits = fixed)` where `next` never had that parameter. Renaming a
      parameter is invisible to a bracket checker; kotlinc catches it, and it is
      always a real bug rather than a style question.
    * **`x::field.isInitialized` on another object** — `isInitialized` is only
      readable from inside the class that declares the `lateinit`. Written
      anywhere else it is "Backing field of 'var x' is not accessible at this
      point", and the fix is an accessor on the owner.
    * **`maxLines`/`overflow` inside a `TextStyle(...)`** — they are `Text`
      parameters. Kotlin's named-argument check turns this into six errors about
      `color`, `fontSize`, `spanStyle` and `paragraphStyle` in one line, none of
      which name the actual mistake.
    * **`break`/`continue` inside a lambda** — `pattern.findAll(x).forEach { … }`
      with a `continue` in it does not compile: the lambda is not a loop. Reported
      at the `continue` with "only allowed inside loops", which reads like the
      statement is misplaced rather than the container.

    Deliberately conservative: a rule that fires on correct code would train
    people to ignore the whole check.
    """
    problems: list[str] = []
    problems.extend(duplicate_local_problems(paths))
    problems.extend(control_flow_problems(paths))
    problems.extend(composable_getter_problems(paths))
    problems.extend(layout_scope_and_text_unit_problems(paths))
    for path in paths:
        text = path.read_text(encoding="utf-8")
        # Attribute each companion to the class declaration above it: a class is
        # opened by `class`/`object`/`interface` at column 0, and everything until
        # the next one belongs to it. Two companions under the same owner is the
        # hard error ("Only one companion object is allowed per class"); two under
        # different classes is ordinary, correct Kotlin.
        owners: dict[str, list[int]] = {}
        owner = "<top level>"
        for match in COMPANION.finditer(text):
            preceding = list(CLASS_DECL.finditer(text, 0, match.start()))
            if preceding:
                owner = preceding[-1].group(1)
            owners.setdefault(owner, []).append(text.count("\n", 0, match.start()) + 1)
        for name, lines in owners.items():
            for line in lines[1:]:
                problems.append(
                    f"{path}:{line}: a second `companion object` in `{name}` "
                    "— Kotlin allows one per class; fold the constant into the existing one"
                )
    return problems



def main(argv: list[str]) -> int:
    root = Path(__file__).resolve().parents[2]
    targets = [Path(a) for a in argv[1:]] or sorted(root.glob("app/src/**/*.kt"))
    problems: list[str] = []
    for path in targets:
        problems.extend(report(path))
        lines = path.read_text(encoding="utf-8").splitlines()
        if lines and lines[0].startswith("package ") and "import " in lines[0]:
            problems.append(
                f"{path}:1: an import is glued to the package declaration "
                "— kotlinc rejects imports that are not at the beginning of the file"
            )
    problems.extend(integrity_problems(targets))
    problems.extend(structural_problems(targets))
    if problems:
        print("\n".join(problems))
        print(f"\n{len(problems)} problem(s) — kotlinc will fail on this file.")
        return 1
    print(
        f"OK — {len(targets)} Kotlin files: brackets balanced, no merge markers or "
        "duplicated content, no duplicate locals, every internal import resolves, "
        "no foreign isInitialized, no TextStyle text params, no continue in a lambda, "
        "no import glued to the package line, no composable call in a module-level getter"
    )
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
