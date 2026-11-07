#!/usr/bin/env node
/**
 * Runs wrangler with the same node binary, through the local package entry.
 *
 *   node scripts/wrangler.mjs deploy
 *   node scripts/wrangler.mjs d1 execute dossier-admin --remote --file=./schema.sql
 *
 * `package.json` used to call `wrangler` directly, which only works when npm put
 * `node_modules/.bin` on PATH — true inside an npm script on POSIX, and the
 * source of two different Windows failures:
 *
 *   'wrangler' is not recognized as an internal or external command   (no PATH)
 *   spawnSync wrangler.cmd EINVAL                                     (.cmd, no shell)
 *
 * Both disappear when the package's own JS entry is handed to `node`, which is
 * what this does. It also means a command copied out of the README behaves the
 * same as the npm script.
 */

import { execFileSync } from 'node:child_process';
import { existsSync, readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const ROOT = join(dirname(fileURLToPath(import.meta.url)), '..');

function entryPoint() {
  const pkgPath = join(ROOT, 'node_modules', 'wrangler', 'package.json');
  if (!existsSync(pkgPath)) return null;
  try {
    const pkg = JSON.parse(readFileSync(pkgPath, 'utf8'));
    const bin = typeof pkg.bin === 'string' ? pkg.bin : pkg.bin?.wrangler;
    if (!bin) return null;
    const entry = join(ROOT, 'node_modules', 'wrangler', bin);
    return existsSync(entry) ? entry : null;
  } catch {
    return null;
  }
}

const entry = entryPoint();
if (!entry) {
  console.error(
    '\nwrangler is not installed in dossier-admin/node_modules.\n' +
    'Run `npm install` in dossier-admin first, then try again.\n',
  );
  process.exit(1);
}

try {
  execFileSync(process.execPath, [entry, ...process.argv.slice(2)], {
    cwd: ROOT,
    stdio: 'inherit',
    windowsHide: true,
  });
} catch (error) {
  // wrangler already printed whatever went wrong; just carry its exit code so
  // `npm run deploy` fails when the deploy failed.
  process.exit(typeof error.status === 'number' ? error.status : 1);
}
