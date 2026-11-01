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


def main(argv: list[str]) -> int:
    root = Path(__file__).resolve().parents[2]
    targets = [Path(a) for a in argv[1:]] or sorted(root.glob("app/src/**/*.kt"))
    problems: list[str] = []
    for path in targets:
        problems.extend(report(path))
    problems.extend(integrity_problems(targets))
    if problems:
        print("\n".join(problems))
        print(f"\n{len(problems)} problem(s) — kotlinc will fail on this file.")
        return 1
    print(
        f"OK — {len(targets)} Kotlin files: brackets balanced, no merge markers or "
        "duplicated content, every internal import resolves"
    )
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
