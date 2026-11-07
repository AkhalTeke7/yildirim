/**
 * The migration runner, without touching a database.
 *
 *   node test/migrate.mjs
 *
 * The bug this pins: D1 executes a SQL file as one batch and stops at the first
 * error, and `package.json` chained the files with `&&`. So on a database that
 * already had `rollout`, `migrate-v2.sql` failed, `migrate-v3.sql` and
 * `migrate-v4.sql` never ran, and the columns this release needs — `article`,
 * `clicked_at` — were silently never created. The error the admin saw
 * (`duplicate column name: rollout`) said nothing about that.
 *
 * What must hold now:
 *   - every statement in every file is attempted, even after one is redundant;
 *   - "already applied" is success, not failure;
 *   - a genuine error still fails the run, loudly.
 */
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';

const ROOT = join(dirname(fileURLToPath(import.meta.url)), '..');
const runner = readFileSync(join(ROOT, 'scripts/migrate.mjs'), 'utf8');
const pkg = JSON.parse(readFileSync(join(ROOT, 'package.json'), 'utf8'));

let pass = 0;
const ok = (cond, name) => {
  if (!cond) throw new Error('FAIL ' + name);
  pass++;
  console.log('PASS ' + name);
};

/* ------------------------------------------------------------- wiring */

ok(pkg.scripts.migrate === 'node scripts/migrate.mjs --remote',
  'npm run migrate goes through the runner, not a `wrangler --file` chain');
ok(pkg.scripts['migrate:local'] === 'node scripts/migrate.mjs --local',
  'and so does migrate:local');
ok(!/migrate-v2\.sql.*&&/.test(pkg.scripts.migrate),
  'the `&&` chain that skipped v4 is gone');

/* ------------------------------------------------------------- files covered */

for (const file of ['schema.sql', 'migrate-v2.sql', 'migrate-v3.sql', 'migrate-v4.sql']) {
  ok(runner.includes(`'${file}'`), `${file} is in the runner's list`);
}
ok(runner.indexOf("'schema.sql'") < runner.indexOf("'migrate-v4.sql'"),
  'files run in order, schema first');

/* ------------------------------------------------------------- the rule */

ok(/duplicate column name:/i.source && runner.includes('duplicate column name:'),
  'a duplicate column is treated as already applied');
ok(/already exists/i.source && runner.includes('already exists'),
  'an existing table/index is treated as already applied');
ok(runner.includes('failures.push'),
  'a genuine failure is collected rather than swallowed');
ok(runner.includes('process.exit(1)'),
  'and the run exits non-zero so a half-migration cannot look successful');
ok(!/process\.exit\(0\)\s*;?\s*\/\/\s*fail/i.test(runner),
  'failures do not exit 0');

/* ------------------------------------------------------------- statement splitting */

// The runner has to execute statements one at a time; that is the whole fix.
ok(runner.includes('--command='),
  'each statement is handed to wrangler on its own');
ok(runner.includes('function statements('),
  'there is a statement splitter');
ok(runner.includes("ch === '-' && sql[i + 1] === '-'"),
  'SQL comments are not mistaken for statement boundaries');
ok(runner.includes("ch === \"'\" || ch === '\"'"),
  'semicolons inside quotes do not split a statement');

/* ------------------------------------------------------------- how wrangler is started */

// Reported on Windows: every statement failed with `spawnSync npx.cmd EINVAL`.
// Node refuses to spawn a `.cmd` without a shell, and the fallback was `npx.cmd`.
const { existsSync, readFileSync: readJson } = await import('node:fs');
const { join: joinPath } = await import('node:path');

ok(runner.includes('process.execPath'),
  'wrangler is started with this same node binary, not a platform shim');
ok(runner.includes("'node_modules', 'wrangler', 'package.json'"),
  'the package entry point is read from its package.json');
ok(!/command: .*npx/.test(runner),
  'npx is no longer a fallback — it is a .cmd on Windows and cannot be spawned');
ok(!/command: shim/.test(runner),
  'no PATH shim is spawned either: .cmd needs a shell, and a shell lets SQL through');
ok(/if \(!WRANGLER\)/.test(runner),
  'a missing local install exits immediately with a clear message');
ok(!/command: localBin/.test(runner),
  'the .bin shim is no longer run directly');
ok(runner.includes('windowsHide'),
  'a console window does not flash on Windows for every statement');
ok(/error\.code === 'EINVAL'/.test(runner),
  'EINVAL is named, because that is the code this failure produced');
ok(runner.includes('function fatal('),
  'a setup failure stops the run once instead of once per statement');

// The real thing: can this machine run the package's entry point with node?
const wranglerPkg = joinPath(ROOT, 'node_modules', 'wrangler', 'package.json');
if (existsSync(wranglerPkg)) {
  const pkg = JSON.parse(readJson(wranglerPkg, 'utf8'));
  const bin = typeof pkg.bin === 'string' ? pkg.bin : pkg.bin?.wrangler;
  ok(Boolean(bin), 'wrangler declares a bin entry');
  ok(existsSync(joinPath(ROOT, 'node_modules', 'wrangler', bin)),
    'and that entry exists on disk, so the resolver finds it');
} else {
  console.log('SKIP wrangler entry check (not installed here)');
}

/* ------------------------------------------------------------- every npm script */

// Any script that says `wrangler` and relies on PATH breaks on Windows. Every one
// of them has to go through a runner now.
for (const name of ['dev', 'deploy', 'db:init', 'db:init:local', 'migrate', 'migrate:local']) {
  ok(!/^wrangler\b/.test(pkg.scripts[name] || ''),
    `npm run ${name} does not call wrangler through PATH`);
}
ok(pkg.scripts.deploy === 'node scripts/wrangler.mjs deploy',
  'deploy goes through the wrapper');

const wrapper = readFileSync(join(ROOT, 'scripts/wrangler.mjs'), 'utf8');
ok(wrapper.includes('process.execPath'),
  'the wrapper runs wrangler with the same node binary');
ok(wrapper.includes("'node_modules', 'wrangler', 'package.json'"),
  'and finds it through the local package.json');
ok(wrapper.includes('process.exit(typeof error.status'),
  "the wrapper carries wrangler's exit code, so a failed deploy fails npm");
ok(wrapper.includes('Run `npm install`'),
  'a missing install is one clear line, not a stack trace');

/* ------------------------------------------------------------- every column exists */

// Whatever the runner does, the columns have to be in some file it runs.
const v2 = readFileSync(join(ROOT, 'migrate-v2.sql'), 'utf8');
const v4 = readFileSync(join(ROOT, 'migrate-v4.sql'), 'utf8');
const schema = readFileSync(join(ROOT, 'schema.sql'), 'utf8');
ok(/ADD COLUMN rollout/.test(v2), 'migrate-v2 still carries rollout (for old databases)');
ok(/ADD COLUMN article/.test(v4), 'migrate-v4 adds messages.article');
ok(/ADD COLUMN clicked_at/.test(v4), 'migrate-v4 adds receipts.clicked_at');
ok(/article\s+TEXT/.test(schema), 'schema.sql creates article for a fresh database');
ok(/clicked_at\s+INTEGER/.test(schema), 'schema.sql creates clicked_at for a fresh database');

/* ------------------------------------------------------------- the warning is written down */

ok(/RUN THIS THROUGH `npm run migrate`/.test(v2),
  'migrate-v2 says not to run it directly');
ok(/RUN THIS THROUGH `npm run migrate`/.test(v4),
  'migrate-v4 says the same');
ok(/duplicate column name: rollout/.test(readFileSync(join(ROOT, 'README.md'), 'utf8')),
  'the README names the symptom an admin will actually see');

console.log(`\n${pass} checks passed`);
