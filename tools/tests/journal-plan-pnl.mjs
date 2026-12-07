/**
 * Run: node --experimental-default-type=module tools/tests/journal-plan-pnl.mjs
 *
 * A plan filed from the web chart must not arrive carrying a profit.
 *
 * The report: a trade that had been stopped still showed `OPEN` with `+2.37%`
 * next to it, and the number was just the plan's R:R restated as a percentage.
 * Two separate mistakes produced that:
 *
 *   1. the capture wrote the plan's target into `exit`, so the row carried a
 *      fill that never happened — the evidence `journalOutcome` looks for when
 *      deciding whether an entry closed;
 *   2. it wrote the R:R into `pnl` as `"2.37%"`. Risk is not one percent of
 *      equity by rule, so R:R is not a P&L, and the journal cannot tell the
 *      difference between that string and a realised +2.37%.
 *
 * Together they made every plan look like a winner: the row printed a positive
 * percentage beside OPEN, and the net counted profit from entries that were
 * still running.
 *
 * The phone's capture path was already fixed to write only what the trader
 * typed. The web one was not, and is what these checks hold in place.
 */
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';

const root = join(dirname(fileURLToPath(import.meta.url)), '..', '..');
const read = (rel) => readFileSync(join(root, rel), 'utf8');

let pass = 0;
const ok = (cond, name) => {
  if (!cond) throw new Error('FAIL ' + name);
  pass++;
  console.log('PASS ' + name);
};

/* ------------------------------------------------- the web capture payload */

const capture = read('app/src/main/assets/remote/js/views/send-to-journal.js');

ok(!/pnl:\s*ratio\s*\?/.test(capture),
  'the web capture does not write the plan R:R into pnl');
ok(/pnl:\s*decided\s*&&\s*Number\.isFinite\(verdict\.rMultiple\)[\s\S]*?:\s*''/.test(capture),
  'the web capture leaves pnl blank for an open plan and records only a decided result');
ok(!/exit:\s*target\s*!==?\s*null/.test(capture),
  'the web capture does not write the plan target into exit');
ok(/exit:\s*decided\s*&&\s*Number\.isFinite\(verdict\.price\)[\s\S]*?:\s*''/.test(capture),
  'the web capture leaves exit blank until the chart decides a real fill');

// The plan's target still has to land somewhere, or the dossier loses its plan.
ok(/target:\s*target\s*!=\s*null\s*\?\s*number\(target\)/.test(capture),
  'the plan target is filed in its own target field');
ok(/risk:\s*ratio\s*\?/.test(capture),
  'the R:R is still recorded in the risk field, where it belongs');

// A plan is still an entry in progress, never a breakeven close.
ok(/result:\s*decided\s*\?\s*decidedResult\s*:\s*hasPlan\s*\?\s*'OPEN'\s*:\s*'ANALYSIS'/.test(capture),
  'a plan is filed OPEN and a level-less snapshot ANALYSIS');

/* ----------------------------------------- the phone already does all this */

const phone = read('app/src/main/java/com/pricealert/dossier/journal/JournalCaptureService.kt');
ok(/exit = verdict\?\.takeIf \{ it\.closed && it\.price\.isFinite\(\) \}\?\.let \{ format\(it\.price, precision\) \} \?: ""/.test(phone),
  'the phone capture leaves exit blank until the chart decides a real fill');
ok(/pnl = capture\.pnl\.trim\(\)/.test(phone),
  'the phone capture preserves only a pnl the trader typed');
ok(/verdict\?\.takeIf \{ it\.closed \}\?\.rMultiple/.test(phone),
  'the phone derives P&L from a chart verdict only after it closes');
ok(/target = position\?\.target/.test(phone),
  'the phone capture files the plan target in the target field');

/* --------------------------------------------------- what the row prints */

// pnlValue is null for a filed plan, and the row must say so rather than 0%.
const journal = read('app/src/main/assets/remote/js/views/journal.js');
ok(/decidedPnl\(trade\) == null \? '—'/.test(journal),
  'a trade with no recorded result prints — instead of a percentage');

// The dossier prints Target while a trade is open and Exit only once it closed.
ok(/\['WIN', 'LOSS', 'BE'\]\.includes\(trade\.outcome \|\| trade\.result\)/.test(journal),
  'the dossier shows Exit only for a settled trade');

/* ------------------------------------------------------------ the outcome */

// journalOutcome must not settle an open entry from a number alone: without an
// exit there is no evidence the price reached it.
const models = read('app/src/main/java/com/pricealert/dossier/ui/journal/JournalModels.kt');
ok(/val closed = trade\.exit\.isNotBlank\(\)/.test(models),
  'journalOutcome requires an exit before it derives a result');
ok(/!closed -> "OPEN"/.test(models),
  'a number without an exit stays OPEN');
ok(/"OPEN", "RUNNING", "ACTIVE" -> "OPEN"/.test(models),
  'an explicit OPEN is never mapped to BE');

// The P&L parser must reject `1:2` so a risk column can never be read as a P&L.
ok(/never a P&L/.test(models), 'the R:R shape is documented as not-a-P&L');

/* ------------------------------------------- the R:R is still computed right */

// The capture keeps quoting R:R; it just no longer calls it money. Losing that
// would silently empty the risk column.
const geometry = read('app/src/main/assets/remote/js/drawing/geometry.js');
ok(/riskReward:\s*risk && risk > 0 && reward \? reward \/ risk : null/.test(geometry),
  'detectTradePlan still computes R:R for the risk field');

console.log(`\n${pass} checks passed`);
