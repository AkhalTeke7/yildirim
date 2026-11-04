/** Run: node tools/tests/check-modules.mjs
 *
 * The dashboard ships to the WebView as ES modules (`index.html` loads
 * `js/app.js` with `type="module"`), so every file has to parse as a *module*.
 * `node --check file.js` does not prove that: Node reads a bare `.js` file as
 * CommonJS, where a top-level `return` is legal because the module body is
 * wrapped in a function. A stray brace that ends `export default async function
 * view(...)` early therefore slips past that check and only shows up in the
 * browser as “This page could not be rendered — Illegal return statement”.
 *
 * This script checks each file with `node --check --input-type=module`, then
 * verifies that every relative import points at a file that is actually
 * bundled (a typo there fails at runtime the same way, as a 404 module).
 * No dependencies, so it runs anywhere Node does.
 */
import { spawnSync } from 'node:child_process';
import { readdirSync, readFileSync, statSync } from 'node:fs';
import { dirname, join, relative, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const here = dirname(fileURLToPath(import.meta.url));
const assets = resolve(here, '../../app/src/main/assets/remote');
const failures = [];
let checked = 0;

function walk(dir) {
  for (const name of readdirSync(dir)) {
    const path = join(dir, name);
    if (statSync(path).isDirectory()) walk(path);
    else if (name.endsWith('.js')) check(path);
  }
}

function check(path) {
  checked += 1;
  const source = readFileSync(path, 'utf8');
  const id = relative(assets, path);
  const result = spawnSync(process.execPath, ['--check', '--input-type=module'], { input: source, encoding: 'utf8' });
  if (result.status !== 0) {
    const message = (result.stderr || '').split('\n').filter(Boolean).slice(0, 4).join('\n  ');
    failures.push(`${id} does not parse as an ES module:\n  ${message}`);
  }
  const imports = source.matchAll(/(?:^|[\s;])(?:import|export)\s[^'"]*?from\s*['"](\.[^'"]+)['"]|import\(\s*['"](\.[^'"]+)['"]\s*\)/gm);
  for (const match of imports) {
    const specifier = match[1] || match[2];
    try {
      statSync(resolve(dirname(path), specifier));
    } catch {
      failures.push(`${id} imports "${specifier}", which is not in the bundled assets`);
    }
  }
}

walk(assets);
if (failures.length) {
  console.error(failures.join('\n\n'));
  console.error(`\n${failures.length} module problem(s) in ${checked} file(s)`);
  process.exit(1);
}
console.log(`OK — ${checked} dashboard modules parse as ES modules and every relative import resolves`);
