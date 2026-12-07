#!/usr/bin/env python3
"""The journal's filing cabinet: strategies where they belong, and a real search.

Two complaints, one page. The strategies list sat under the last dossier — a reader
checking which buckets the numbers use had to scroll past every trade to find the names
they were looking at. It is now the card straight after the analysis. And the search was
one substring test over note + tags + pair: `breakout` matched a trade that merely
mentioned the word, and there was no way to say "tagged breakout" or "not this one".

This guards both, and guards that the phone reads a query the same way the browser does:
the same token rules, the same field names, the same `-` for "not".

Usage: python3 tools/tests/check-journal-search.py
"""
from __future__ import annotations

import re
from pathlib import Path

root = Path(__file__).resolve().parents[2]
js = root / "app/src/main/assets/remote/js/views/journal.js"
css = root / "app/src/main/assets/remote/styles/dossier.css"
kotlin = root / "app/src/main/java/com/pricealert/dossier/ui/journal/JournalModels.kt"
screen = root / "app/src/main/java/com/pricealert/dossier/ui/journal/JournalScreen.kt"

web = js.read_text(encoding="utf-8")
styles = css.read_text(encoding="utf-8")
models = kotlin.read_text(encoding="utf-8")
ui = screen.read_text(encoding="utf-8")

# ------------------------------------------------- strategies under the analysis
page = web[web.index("render(container,"):web.index("async function load()")]
assert page.index("title: 'Net result") < page.index("title: 'Strategies'"), (
    "the analysis card comes first"
)
assert page.index("title: 'Strategies'") < page.index("title: 'Find a dossier'"), (
    "the strategies sit directly under the analysis — not under the last of the trades"
)
assert page.index("title: 'Strategies'") < page.index("title: 'Trades'"), (
    "and above the dossier list, which is what buried them"
)
assert page.count("title: 'Strategies'") == 1, "there is one strategies card, not two"

# ------------------------------------------------------------- the filter bar
assert "journal-filters__grid" in web, "the filter controls live in one grid"
assert "journal-filters__foot" in web, "with the query grammar printed under them"
for label in ["'Pair'", "'Outcome'", "'Direction'", "'Strategy'", "'From'", "'To'", "'Sort'"]:
    assert f"pick('{label[1:-1]}'" in web or f"date('{label[1:-1]}'" in web, f"no {label} filter"
assert "'best'" in web and "'worst'" in web and "'oldest'" in web, (
    "the list can be read by result as well as by date"
)
assert "function scopedTrades()" in web, "the journal scope is counted separately from all trades"
assert "const scopedTotal = scopedTrades().length;" in web
assert "countLabel.textContent = t(scopedTotal ? `${rows.length} of ${scopedTotal}` : '')" in web, (
    "the reader is told how many dossiers remain in the selected journal after filters"
)
assert ".journal-filters__grid {" in styles and ".journal-filters__foot {" in styles, (
    "the bar is styled, and wraps rather than squeezing seven controls onto one line"
)
assert "render(filterRoot," in web, "the bar is redrawn on its own, not with the list"

# ------------------------------------------------------------- the grammar
assert "function searchTokens()" in web and "function matchesSearch(" in web, (
    "a query is tokenised, then tested — not one substring of everything"
)
assert "negate" in web, "a leading - excludes, which one substring cannot express"
assert "token.field" in web, "`key:value` narrows a token to one field"
assert 'match(/-?"[^"]*"|\\S+/g)' in web, (
    "quotes keep a phrase whole; everything else splits on spaces"
)
web_fields = set(re.search(r"const SEARCH_FIELDS = \[(.*?)\];", web, re.S).group(1)
                 .replace("\n", " ").replace(" ", "").split(","))
web_fields = {name.strip().strip("'") for name in web_fields if name.strip()}
assert {"pair", "note", "tag", "strategy", "dir", "date"} <= web_fields, web_fields

# ------------------------------------------------- and the phone reads it alike
assert "fun journalMatchesSearch(trade: TradeEntity, query: String): Boolean" in models, (
    "the phone has the same matcher, not a second substring test"
)
k_fields = set(re.findall(r'"(\w+)" to ', models[models.index("val fields = mapOf("):
                                                      models.index("val whole =")]))
assert {"pair", "note", "tag", "strategy", "dir", "date"} <= k_fields, k_fields
assert k_fields == web_fields, (
    f"the two clients must name the same fields: web has {sorted(web_fields)}, phone {sorted(k_fields)}"
)
assert 'raw.startsWith("-")' in models, "the phone understands the same minus"
assert "text.indexOf(':')" in models, "and the same key:value"
assert "JOURNAL_SEARCH_FIELDS" in models, "with the field list in one place"
assert ui.count("journalMatchesSearch(") == 2, (
    "the journal and the Analyze page both filter through it"
)
assert ui.count(".filter { ") >= 2 and ui.count("journalMatchesSearch(") == 2, (
    "the journal and the Analyze page both search the same way — two copies drifted apart before"
)
assert "contains(filters.search, ignoreCase = true)" not in ui, (
    "the old substring test is gone from both"
)

print("OK — strategies sit under the analysis, seven filters and a sorted list with a live "
      f"count, and both clients read the same query grammar over {len(web_fields)} fields")
