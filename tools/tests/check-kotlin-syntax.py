#!/usr/bin/env python3
"""Brace and bracket balance for every Kotlin source.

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


def main(argv: list[str]) -> int:
    root = Path(__file__).resolve().parents[2]
    targets = [Path(a) for a in argv[1:]] or sorted(root.glob("app/src/**/*.kt"))
    problems: list[str] = []
    for path in targets:
        problems.extend(report(path))
    if problems:
        print("\n".join(problems))
        print(f"\n{len(problems)} problem(s) — kotlinc will fail on this file.")
        return 1
    print(
        f"OK — {len(targets)} Kotlin files: braces, parens and brackets balanced "
        "(comments, string/char/raw literals and $-templates respected)"
    )
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
