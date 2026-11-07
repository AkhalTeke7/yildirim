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

function fatal(message) {
  console.error(`\n${message}\n`);
  process.exit(1);
}

function run(command, args, shell = false) {
  try {
    return {
      ok: true,
      out: execFileSync(command, args, {
        cwd: ROOT,
        encoding: 'utf8',
        stdio: ['ignore', 'pipe', 'pipe'],
        shell,
        // Windows never lets a batch file inherit the argument vector without a
        // shell, and `shell: true` on POSIX would let a quote in the SQL through.
        windowsHide: true,
      }),
    };
  } catch (error) {
    const out = `${error.stdout || ''}${error.stderr || ''}${error.message || ''}`;
    // ENOENT/EINVAL here means the runner could not start wrangler at all, which
    // is a setup problem — say so instead of printing it once per statement.
    if (error.code === 'ENOENT' || error.code === 'EINVAL') {
      fatal(`could not start wrangler (${error.code}). Run "npm install" in dossier-admin, then try again.`);
    }
    return { ok: false, out };
  }
}

const remote = process.argv.includes('--remote');
const target = remote ? '--remote' : '--local';

import { existsSync, readFileSync as readJson } from 'node:fs';

/**
 * How to invoke wrangler.
 *
 * Never through a shell shim. On Windows `node_modules/.bin/wrangler` is a
 * `wrangler.cmd`, and Node refuses to spawn `.cmd`/`.bat` without `shell: true`
 * — which is precisely the failure this runner was first reported with:
 * `spawnSync npx.cmd EINVAL`, on every statement, because that was the fallback.
 *
 * So the package's own JS entry point is found and run with this same `node`
 * binary: no shim, no `npx`, no shell, and identical behaviour on every platform.
 */
function resolveWrangler() {
  // 1. The installed package's bin entry, read from its package.json.
  try {
    const pkgPath = join(ROOT, 'node_modules', 'wrangler', 'package.json');
    const pkg = JSON.parse(readJson(pkgPath, 'utf8'));
    const bin = typeof pkg.bin === 'string' ? pkg.bin : pkg.bin?.wrangler;
    if (bin) {
      const entry = join(ROOT, 'node_modules', 'wrangler', bin);
      if (existsSync(entry)) return { command: process.execPath, prefix: [entry] };
    }
  } catch {
    // Not installed locally: fall through to a global one.
  }

  // 2. Nothing local. Both remaining options are worse than saying so:
  //    a PATH shim is a `.cmd` on Windows (EINVAL without a shell), a shell is an
  //    injection risk with SQL in the arguments, and `npx` would download a
  //    second copy of wrangler in the middle of a migration. The package is a
  //    dev dependency; it should already be there.
  return null;
}

const WRANGLER = resolveWrangler();
if (!WRANGLER) {
  console.error(
    '\nwrangler is not installed in dossier-admin/node_modules.\n' +
    'Run `npm install` in dossier-admin first, then try again.\n',
  );
  process.exit(1);
}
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
