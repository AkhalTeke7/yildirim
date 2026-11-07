/**
 * Run: node --experimental-default-type=module tools/tests/admin-wiring.mjs
 *
 * Guards the wiring between the app and the Cloudflare Worker. Every check here
 * is source-level on purpose: the failure these caught produced *no* network
 * traffic at all, so nothing observable in a browser or a mock server would have
 * shown it.
 *
 * The bug this exists for: AdminConfig.configured compared APP_KEY to the very
 * literal it was defined as, so it was a constant `false`. AdminSync.run()
 * returned on its first line and FeedbackRelay.send() threw — the panel stayed
 * empty and no announcement ever arrived, with no request attempted. That looks
 * exactly like a blocked network, which is why it went undiagnosed.
 */
import assert from 'node:assert/strict';
import { readFileSync, existsSync } from 'node:fs';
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

/* ------------------------------------------------------------ AdminConfig */

const config = read('app/src/main/java/com/pricealert/dossier/data/admin/AdminConfig.kt');

const keyMatch = config.match(/const val APP_KEY\s*=\s*"([^"]*)"/);
ok(keyMatch, 'AdminConfig declares APP_KEY');
const APP_KEY = keyMatch[1];
ok(APP_KEY.length > 0, 'APP_KEY is not blank');

const baseMatch = config.match(/const val BASE_URL\s*=\s*"([^"]*)"/);
ok(baseMatch, 'AdminConfig declares BASE_URL');
const BASE_URL = baseMatch[1];
ok(BASE_URL.startsWith('https://'), 'BASE_URL is https');
ok(!BASE_URL.endsWith('/'), 'BASE_URL has no trailing slash (paths are concatenated)');

// The regression proper: the configured getter must not compare APP_KEY to a
// literal, because any such comparison is either always true or always false.
const getter = config.match(/val configured[\s\S]*?get\(\)\s*=[\s\S]*?(?=\n\s*\n)/);
ok(getter, 'AdminConfig.configured exists');
const getterBody = getter[0];
ok(!/APP_KEY\s*[!=]=\s*"/.test(getterBody),
  'configured does not compare APP_KEY against a string literal');
ok(/APP_KEY\.isNotBlank\(\)/.test(getterBody),
  'configured requires a non-blank APP_KEY');
ok(/BASE_URL\.startsWith\("https:\/\/"\)/.test(getterBody),
  'configured requires an https BASE_URL');

// The literal that used to act as the "unset" sentinel must not appear anywhere
// else as a comparison, or the key stays unusable.
const sentinel = 'Abdullah411$';
if (APP_KEY === sentinel) {
  const offenders = config
    .split('\n')
    .map((line, i) => ({ line, n: i + 1 }))
    // Comments may quote the old comparison to explain it; only code counts.
    .filter(({ line }) => !/^\s*(\/\/|\*|\/\*)/.test(line))
    .filter(({ line }) => new RegExp(`[!=]=\\s*"${sentinel.replace(/\$/g, '\\$')}"`).test(line));
  ok(offenders.length === 0,
    `the shipped key is not also used as an "unset" sentinel (lines: ${offenders.map((o) => o.n).join(',') || 'none'})`);
}

/* ------------------------------------------- the two call sites respect it */

const sync = read('app/src/main/java/com/pricealert/dossier/data/admin/AdminSync.kt');
ok(/AdminConfig\.configured/.test(sync), 'AdminSync consults AdminConfig.configured');

const relay = read('app/src/main/java/com/pricealert/dossier/data/admin/FeedbackRelay.kt');
ok(/AdminConfig\.configured/.test(relay), 'FeedbackRelay consults AdminConfig.configured');

/* ------------------------------------------------- the Worker can be built */

// dossier-admin/package.json was excluded from git for the whole life of the
// project by an unanchored `package.json` rule in the root .gitignore, so there
// was no wrangler dependency and no deploy script — the Worker could not be
// built or shipped from a clean checkout, and the panel 404'd.
const pkgPath = 'dossier-admin/package.json';
ok(existsSync(join(root, pkgPath)), `${pkgPath} exists`);
const pkg = JSON.parse(read(pkgPath));
ok(pkg.devDependencies?.wrangler, 'package.json pins wrangler');
for (const script of ['dev', 'deploy', 'db:init']) {
  ok(pkg.scripts?.[script], `package.json defines the "${script}" script the README documents`);
}
ok(existsSync(join(root, 'dossier-admin/wrangler.toml')), 'wrangler.toml exists');

const gitignore = read('.gitignore');
const ignoreLines = gitignore.split('\n').map((l) => l.trim());
ok(!ignoreLines.includes('package.json'),
  'root .gitignore does not ignore every package.json in the tree');

/* ------------------------------------------ notification permission is asked */

// POST_NOTIFICATIONS used to be requested only from AlertScreen, so a fresh
// install that never armed an alert could never receive an announcement.
const inbox = read('app/src/main/java/com/pricealert/dossier/ui/admin/InboxScreen.kt');
ok(/Manifest\.permission\.POST_NOTIFICATIONS/.test(inbox),
  'InboxScreen requests POST_NOTIFICATIONS');
ok(/rememberLauncherForActivityResult/.test(inbox),
  'InboxScreen launches the permission dialog');
ok(/Build\.VERSION\.SDK_INT\s*>=\s*Build\.VERSION_CODES\.TIRAMISU/.test(inbox),
  'the request is gated to Android 13+ where the permission exists');

// Opening the inbox is optional, so the inbox alone would not satisfy "a fresh
// install that never armed an alert must still get announcements". MainActivity
// asks once at startup.
const activity = read('app/src/main/java/com/pricealert/dossier/MainActivity.kt');
ok(/Manifest\.permission\.POST_NOTIFICATIONS/.test(activity),
  'MainActivity requests POST_NOTIFICATIONS at startup');
ok(/registerForActivityResult/.test(activity),
  'MainActivity registers the launcher as a field (must precede STARTED)');
ok(/askForNotificationsIfNeeded\(\)/.test(activity),
  'MainActivity calls the startup request from onCreate');
ok(/Build\.VERSION\.SDK_INT\s*<\s*Build\.VERSION_CODES\.TIRAMISU/.test(activity),
  'MainActivity skips the request below Android 13');

const manifest = read('app/src/main/AndroidManifest.xml');
ok(/android\.permission\.POST_NOTIFICATIONS/.test(manifest),
  'AndroidManifest declares POST_NOTIFICATIONS');

console.log(`\n${pass} checks passed`);
