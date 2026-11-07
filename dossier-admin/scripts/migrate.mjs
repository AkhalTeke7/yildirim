#!/usr/bin/env node
/**
 * Applies every migration file in order, safely, to a D1 database.
 *
 *   node scripts/migrate.mjs --remote
 *   node scripts/migrate.mjs --local
 *
 * Why this exists instead of `wrangler d1 execute --file=./migrate-v2.sql && …`
 * in package.json: the old one-liner chained three files with `&&`, and D1
 * executes a file's statements as one batch. A single `duplicate column name`
 * anywhere therefore aborted everything after it — so running `npm run migrate`
 * on a database that already had `rollout` printed an error and left the columns
 * this release actually needs (`messages.article`, `receipts.clicked_at`)
 * uncreated, with no hint that they were missing.
 *
 * The rules here:
 *   - a statement that fails *only* because its change is already applied is
 *     counted as done, not as an error;
 *   - any other failure stops the run and is reported with the file and statement;
 *   - every file runs even when an earlier one was already applied.
 */

import { execFileSync } from 'node:child_process';
import { readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const ROOT = join(dirname(fileURLToPath(import.meta.url)), '..');
const DB = 'dossier-admin';

/** In order. `schema.sql` first: it is idempotent and creates anything missing. */
const FILES = ['schema.sql', 'migrate-v2.sql', 'migrate-v3.sql', 'migrate-v4.sql'];

/**
 * Errors that mean "this database is already past this statement".
 *
 * D1 reports the missing/duplicate cases as plain SQLite messages in the JSON
 * output rather than as a non-zero exit, so both paths are handled below.
 */
const ALREADY_APPLIED = [
  /duplicate column name:/i,
  /table .* already exists/i,
  /index .* already exists/i,
];

const isAlreadyApplied = (text) => ALREADY_APPLIED.some((pattern) => pattern.test(text));

/** Split a SQL file into statements the way D1 does: on `;` outside quotes. */
function statements(sql) {
  const out = [];
  let current = '';
  let quote = null;
  for (let i = 0; i < sql.length; i++) {
    const ch = sql[i];
    current += ch;
    if (quote) {
      if (ch === quote) quote = null;
      continue;
    }
    if (ch === "'" || ch === '"') {
      quote = ch;
      continue;
    }
    if (ch === '-' && sql[i + 1] === '-') {
      // A comment runs to end of line; keep it with the statement before it.
      const end = sql.indexOf('\n', i);
      const rest = end === -1 ? sql.slice(i) : sql.slice(i, end + 1);
      current = current.slice(0, -1) + rest;
      i += rest.length - 1;
      continue;
    }
    if (ch === ';') {
      const cleaned = current.replace(/--[^\n]*/g, '').trim();
      if (cleaned.length > 1) out.push(current.trim());
      current = '';
    }
  }
  const tail = current.replace(/--[^\n]*/g, '').trim();
  if (tail.length > 1) out.push(current.trim());
  return out;
}

function run(command, args) {
  try {
    return { ok: true, out: execFileSync(command, args, { cwd: ROOT, encoding: 'utf8', stdio: ['ignore', 'pipe', 'pipe'] }) };
  } catch (error) {
    return { ok: false, out: `${error.stdout || ''}${error.stderr || ''}${error.message || ''}` };
  }
}

const remote = process.argv.includes('--remote');
const target = remote ? '--remote' : '--local';

import { existsSync } from 'node:fs';

/**
 * Find wrangler without assuming how it was installed.
 *
 * It is a dev dependency here, but `npm run migrate` is also the thing somebody
 * runs first on a fresh clone, and it may be a global install or only reachable
 * through npx. Trying the local binary first keeps the common case fast and
 * offline.
 */
const localBin = join(ROOT, 'node_modules', '.bin', process.platform === 'win32' ? 'wrangler.cmd' : 'wrangler');
const WRANGLER = existsSync(localBin)
  ? { command: localBin, prefix: [] }
  : { command: process.platform === 'win32' ? 'npx.cmd' : 'npx', prefix: ['wrangler'] };
const baseArgs = ['d1', 'execute', DB, target, ...(remote ? ['--yes'] : [])];

let applied = 0;
let skipped = 0;
const failures = [];

for (const file of FILES) {
  const sql = readFileSync(join(ROOT, file), 'utf8');
  const list = statements(sql);
  process.stdout.write(`\n${file} — ${list.length} statement(s)\n`);

  for (const [index, statement] of list.entries()) {
    const label = statement.replace(/--[^\n]*/g, '').replace(/\s+/g, ' ').trim().slice(0, 90);
    const result = run(WRANGLER.command, [...WRANGLER.prefix, ...baseArgs, `--command=${statement}`]);
    const output = result.out;

    if (result.ok && !/ERROR/i.test(output)) {
      applied++;
      console.log(`  ok    ${label}`);
      continue;
    }
    if (isAlreadyApplied(output)) {
      skipped++;
      console.log(`  done  ${label}  (already applied)`);
      continue;
    }
    failures.push({ file, index: index + 1, label, output: output.trim().slice(-600) });
    console.log(`  FAIL  ${label}`);
  }
}

if (failures.length) {
  console.error(`\n${failures.length} statement(s) failed:\n`);
  for (const failure of failures) {
    console.error(`  ${failure.file} #${failure.index}: ${failure.label}`);
    console.error(`    ${failure.output.split('\n').slice(-4).join('\n    ')}\n`);
  }
  process.exit(1);
}

console.log(`\n${applied} applied, ${skipped} already in place. Database is up to date.`);
