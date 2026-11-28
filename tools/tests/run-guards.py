#!/usr/bin/env python3
"""Runs every `tools/tests/check-*.py` and separates new breakage from old.

Eleven of these scripts fail on `main` today. None of them has ever failed a
merge, because nothing ran them; the ones that did get run were read by hand and
waved off as "pre-existing". That is how `menuMuted` — a bare identifier declared
nowhere, which no amount of `:app:compileDebugKotlin` can survive — reached the
default branch.

So this runner does not ask "did everything pass" (it never has). It asks the
only question that would have caught the bug: **did this change make a guard
start failing that did not fail before?**

    python3 tools/tests/run-guards.py            # compare with the baseline
    python3 tools/tests/run-guards.py --update   # re-record the baseline
    python3 tools/tests/run-guards.py --all      # show every result

The baseline is `tools/tests/guards-baseline.txt`: one guard name per line, in a
block, for guards that failed when the file was last written. A guard that fails
and is not listed is a regression and exits 1. A guard listed there that now
passes is reported and exits 1 too — the baseline should only ever shrink, and
leaving a stale entry means the next person cannot tell a new failure from a
recorded one.
"""
from __future__ import annotations

import os
import subprocess
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
BASELINE = HERE / "guards-baseline.txt"
HEADER = "# Guards that already fail on main. Shrink this list; never add to it"
#: a guard that takes longer than this is treated as hung, which is itself a bug
TIMEOUT = 300


def recorded() -> set[str]:
    if not BASELINE.exists():
        return set()
    names = set()
    for line in BASELINE.read_text(encoding="utf-8").splitlines():
        line = line.split("#", 1)[0].strip()
        if line:
            names.add(line)
    return names


def run(script: Path) -> tuple[bool, str]:
    try:
        done = subprocess.run(
            [sys.executable, str(script)],
            capture_output=True, text=True, timeout=TIMEOUT, cwd=HERE.parents[1],
        )
    except subprocess.TimeoutExpired:
        return False, f"timed out after {TIMEOUT}s"
    return done.returncode == 0, (done.stdout + done.stderr).strip()


def main(argv: list[str]) -> int:
    want_all = "--all" in argv
    scripts = sorted(HERE.glob("check-*.py"))
    if not scripts:
        print(f"no check-*.py under {HERE}", file=sys.stderr)
        return 1

    known = recorded()
    failures: dict[str, str] = {}
    for script in scripts:
        ok, output = run(script)
        if not ok:
            failures[script.name] = output
        if want_all:
            print(f"{'PASS' if ok else 'FAIL'}  {script.name}")

    if "--update" in argv:
        BASELINE.write_text(
            HEADER + "\n\n" + "\n".join(sorted(failures)) + "\n", encoding="utf-8"
        )
        print(f"recorded {len(failures)} failing guard(s) in {BASELINE.name}")
        return 0

    new = sorted(set(failures) - known)
    fixed = sorted(known - set(failures))

    for name in new:
        print(f"\n=== REGRESSION: {name} — this passed before and does not now ===")
        print(failures[name])

    if new or fixed:
        if new:
            print(f"\n{len(new)} guard(s) regressed: {', '.join(new)}")
            # The CI log is unreadable from inside a session (`jobs/<id>/logs` only
            # returns the blob header), but annotations are: a workflow command on
            # stdout turns the summary line into something `check-runs/<id>/annotations`
            # can answer, so a red run can be triaged without the log.
            if os.environ.get("GITHUB_ACTIONS") == "true":
                for name in new:
                    first = failures[name].strip().splitlines[-1:] or [""]
                    print(f"::error title=guard regressed: {name}::{first[0][:800]}")
        if fixed:
            print(
                f"\n{len(fixed)} guard(s) now pass but are still recorded as broken: "
                f"{', '.join(fixed)}\nRun --update to shrink the baseline."
            )
        return 1

    print(
        f"OK - {len(scripts)} guards, {len(failures)} failing exactly as recorded "
        f"in {BASELINE.name}, none regressed"
    )
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
