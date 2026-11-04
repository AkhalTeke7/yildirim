#!/usr/bin/env python3
"""Static consistency checks for the Remote Access web dashboard.

The dashboard under `app/src/main/assets/remote/` is plain ES modules served by
the phone, so there is no bundler and no type checker to catch a typo: a missing
export, a renamed icon or a class that the stylesheet does not define only shows
up as a blank page in a browser. This script catches those before that happens.

It checks, in order:

  1. every relative `import ... from './x.js'` resolves to a file that exists;
  2. every named import is actually exported by that module (and every default
     import lands on a module with `export default`);
  3. every `icon('name')` used by a view exists in the icon map in `ui.js`;
  4. every CSS class referenced from JS or HTML is defined in the stylesheet
     (reported as a warning — a class may legitimately be added at runtime);
  5. `index.html` only references assets that exist;
  6. each file balances its braces and has no `return` outside a function — the
     two ways an ES module stops parsing, which a browser reports as “Illegal
     return statement” on a page that then never mounts.

Usage: python3 tools/check-dashboard.py [--quiet]
Exit code 1 on a hard failure (1-3, 5), 0 otherwise.
"""

from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "app/src/main/assets/remote"

EXPORT_PATTERNS = (
    re.compile(r"^export\s+(?:async\s+)?function\s+([A-Za-z_$][\w$]*)", re.M),
    re.compile(r"^export\s+(?:const|let|var)\s+([A-Za-z_$][\w$]*)", re.M),
    re.compile(r"^export\s+class\s+([A-Za-z_$][\w$]*)", re.M),
    re.compile(r"^export\s*\{([^}]*)\}", re.M),
)


def modules() -> dict[Path, str]:
    files: dict[Path, str] = {}
    for path in sorted(ASSETS.rglob("*.js")):
        files[path] = path.read_text(encoding="utf-8")
    return files


def exports_of(source: str) -> tuple[set[str], bool]:
    names: set[str] = set()
    for pattern in EXPORT_PATTERNS[:-1]:
        names.update(pattern.findall(source))
    for group in EXPORT_PATTERNS[-1].findall(source):
        for entry in group.split(","):
            name = entry.strip().split(" as ")[-1].strip()
            if name:
                names.add(name)
    return names, bool(re.search(r"^export\s+default\b", source, re.M))


def strip_noise(source: str) -> str:
    """Removes comments and string literals so scans do not match prose."""
    source = re.sub(r"/\*.*?\*/", " ", source, flags=re.S)
    source = re.sub(r"//[^\n]*", " ", source)
    return source


def check_imports(files: dict[Path, str]) -> list[str]:
    problems: list[str] = []
    for path, source in files.items():
        for match in re.finditer(
            r"import\s+(?P<clause>[^;]*?)\s+from\s+['\"](?P<spec>[^'\"]+)['\"]", source
        ):
            spec = match.group("spec")
            if not spec.startswith("."):
                problems.append(f"{path.relative_to(ASSETS)}: bare module '{spec}' (no bundler here)")
                continue
            target = (path.parent / spec).resolve()
            if not target.is_file():
                problems.append(f"{path.relative_to(ASSETS)}: '{spec}' does not exist")
                continue
            available, has_default = exports_of(files.get(target, target.read_text(encoding="utf-8")))
            clause = match.group("clause")
            default_name = re.match(r"\s*([A-Za-z_$][\w$]*)\s*,?", clause)
            if default_name and not clause.strip().startswith(("*", "{")):
                if not has_default:
                    problems.append(
                        f"{path.relative_to(ASSETS)}: default import '{default_name.group(1)}' "
                        f"but {target.relative_to(ASSETS)} has no export default"
                    )
            for group in re.findall(r"\{([^}]*)\}", clause):
                for entry in group.split(","):
                    name = entry.strip().split(" as ")[0].strip()
                    if name and name not in available:
                        problems.append(
                            f"{path.relative_to(ASSETS)}: '{name}' is not exported by "
                            f"{target.relative_to(ASSETS)}"
                        )
        for match in re.finditer(r"import\(\s*['\"]([^'\"]+)['\"]\s*\)", source):
            target = (path.parent / match.group(1)).resolve()
            if not target.is_file():
                problems.append(f"{path.relative_to(ASSETS)}: lazy import '{match.group(1)}' does not exist")
    return problems


def mask_code(source: str) -> str:
    """Blanks comments, strings, templates and regex literals, keeping offsets.

    Same length as the input and never touches newlines, so a problem found in the
    result can still be reported with the real line number.
    """
    out = list(source)
    blank = lambda start, end: out.__setitem__(slice(start, end), [("\n" if c == "\n" else " ") for c in source[start:end]])
    index, length = 0, len(source)
    regex_allowed = True  # `true` where a `/` would start a regex, not a division
    while index < length:
        char = source[index]
        if char == "/" and source.startswith("//", index):
            end = source.find("\n", index)
            end = length if end < 0 else end
            blank(index, end)
            index = end
        elif char == "/" and source.startswith("/*", index):
            end = source.find("*/", index + 2)
            end = length if end < 0 else end + 2
            blank(index, end)
            index = end
        elif char in "'\"`":
            cursor, escaped = index + 1, False
            while cursor < length:
                current = source[cursor]
                if escaped:
                    escaped = False
                elif current == "\\":
                    escaped = True
                elif current == char:
                    cursor += 1
                    break
                cursor += 1
            blank(index, cursor)
            index = cursor
            regex_allowed = False
        elif char == "/" and regex_allowed:
            cursor, escaped, in_class = index + 1, False, False
            while cursor < length:
                current = source[cursor]
                if escaped:
                    escaped = False
                elif current == "\\":
                    escaped = True
                elif current == "[":
                    in_class = True
                elif current == "]":
                    in_class = False
                elif current == "/" and not in_class:
                    cursor += 1
                    break
                elif current == "\n":
                    break
                cursor += 1
            blank(index, cursor)
            index = cursor
            regex_allowed = False
        else:
            if not char.isspace():
                if char.isalnum() or char in "_$":
                    # An identifier or keyword: only a few keywords may be followed
                    # by a regex literal, everything else divides.
                    end = index
                    while end < length and (source[end].isalnum() or source[end] in "_$"):
                        end += 1
                    regex_allowed = source[index:end] in (
                        "return", "typeof", "in", "of", "case", "do", "else", "yield", "await",
                    )
                    index = end
                    continue
                regex_allowed = char in "(,=:[!&|?{};+-*%~^<>"
            index += 1
    return "".join(out)


def check_module_bodies(files: dict[Path, str]) -> list[str]:
    """Every dashboard file is an ES module: it has to balance and cannot return.

    A `return` at module top level is the failure mode that a browser reports as
    “Illegal return statement” and that `node --check` misses (Node reads a bare
    `.js` file as CommonJS, where the body is wrapped in a function). It happens
    when a merge or edit closes a view function one brace too early, so the rest
    of the page silently becomes module-level code.
    """
    problems: list[str] = []
    pairs = {"}": "{", ")": "(", "]": "["}
    for path, source in files.items():
        masked = mask_code(source)
        name = path.relative_to(ASSETS)
        stack: list[tuple[str, int]] = []
        line = 1
        for index, char in enumerate(masked):
            if char == "\n":
                line += 1
            elif char in "{[(":
                stack.append((char, line))
            elif char in "})]":
                if not stack or stack[-1][0] != pairs[char]:
                    problems.append(f"{name}:{line}: '{char}' does not close anything — the code above it is unbalanced")
                    break
                stack.pop()
        else:
            if stack:
                opener, opened_at = stack[-1]
                problems.append(f"{name}:{opened_at}: '{opener}' is never closed")
        for match in re.finditer(r"\breturn\b", masked):
            if sum(masked[: match.start()].count(opener) - masked[: match.start()].count(closer)
                   for opener, closer in (("{", "}"), ("(", ")"), ("[", "]"))) == 0:
                line = masked.count("\n", 0, match.start()) + 1
                problems.append(
                    f"{name}:{line}: 'return' outside a function — the module would not parse "
                    "(a function was probably closed one brace too early)"
                )
    return problems


def check_icons(files: dict[Path, str]) -> list[str]:
    ui = files.get(ASSETS / "js/ui.js", "")
    block = re.search(r"const ICONS = \{(.*?)\n\};", ui, re.S)
    if not block:
        return ["ui.js: could not find the ICONS map"]
    defined = set(re.findall(r"^\s{2}([a-z][\w-]*):", block.group(1), re.M))
    problems = []
    for path, source in files.items():
        for name in set(re.findall(r"icon\(\s*'([a-z][\w-]*)'", strip_noise(source))):
            if name not in defined:
                problems.append(f"{path.relative_to(ASSETS)}: icon '{name}' is not in the ICONS map")
        for name in set(re.findall(r"iconButton\(\s*'([a-z][\w-]*)'", strip_noise(source))):
            if name not in defined:
                problems.append(f"{path.relative_to(ASSETS)}: iconButton '{name}' is not in the ICONS map")
    return problems


def class_names_in_css() -> set[str]:
    css = "\n".join(path.read_text(encoding="utf-8") for path in (ASSETS / "styles").glob("*.css"))
    css = re.sub(r"/\*.*?\*/", " ", css, flags=re.S)
    return set(re.findall(r"\.(-?[A-Za-z_][\w-]*)", css))


def check_classes(files: dict[Path, str]) -> list[str]:
    defined = class_names_in_css()
    used: dict[str, set[str]] = {}
    for path, source in files.items():
        for literal in re.findall(r"class:\s*[`'\"]([^`'\"]*)[`'\"]", source):
            # `${expression}` interpolations carry variables, not class names.
            for name in re.sub(r"\$\{[^}]*\}", " ", literal).split():
                if re.fullmatch(r"[A-Za-z_][\w-]*", name):
                    used.setdefault(name, set()).add(path.name)
        for literal in re.findall(r"classList\.(?:add|toggle|remove)\(\s*'([\w-]+)'", source):
            used.setdefault(literal, set()).add(path.name)
    html = (ASSETS / "index.html").read_text(encoding="utf-8")
    for literal in re.findall(r'class="([^"]*)"', html):
        for name in literal.split():
            used.setdefault(name, set()).add("index.html")
    return [
        f"class '{name}' is used by {', '.join(sorted(sites))} but not defined in dashboard styles"
        for name, sites in sorted(used.items())
        if name not in defined
    ]


def check_html() -> list[str]:
    html = (ASSETS / "index.html").read_text(encoding="utf-8")
    problems = []
    for ref in re.findall(r'(?:src|href)="(/[^"]+)"', html):
        if ref.startswith("/fonts/") or ref.startswith("/api/"):
            continue  # served by routes, not files
        candidate = ASSETS / ref.lstrip("/")
        if not candidate.is_file():
            problems.append(f"index.html references {ref} but {candidate.relative_to(ASSETS)} is missing")
    for name in re.findall(r'@font-face|url\((/[^)]+)\)', html):
        if name.startswith("/") and not (ASSETS / name.lstrip("/")).is_file():
            problems.append(f"index.html references {name} which is missing")
    return problems


def main() -> int:
    quiet = "--quiet" in sys.argv
    files = modules()
    if not files:
        print(f"no dashboard modules under {ASSETS}", file=sys.stderr)
        return 2

    hard = check_imports(files) + check_icons(files) + check_html() + check_module_bodies(files)
    soft = check_classes(files)

    if not quiet:
        print(f"dashboard modules : {len(files)}")
        print(f"stylesheet classes: {len(class_names_in_css())}")
        print(f"imports/icons/html/bodies: {'OK' if not hard else f'{len(hard)} problem(s)'}")
        print(f"undefined classes : {len(soft)} warning(s)")

    for problem in hard:
        print(f"  FAIL {problem}", file=sys.stderr)
    if soft and not quiet:
        for warning in soft:
            print(f"  warn {warning}")

    if hard:
        return 1
    print("\nOK — the dashboard's module graph, icons, asset references and module bodies are consistent")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
