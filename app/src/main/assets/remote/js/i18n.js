/**
 * Shared English/Persian catalog. The JSON is also read by the Android app, so
 * the two surfaces cannot drift into different names for the same control.
 * Only known UI strings are translated; symbols, prices, code and user notes
 * pass through unchanged. Technical values are isolated as LTR by CSS/helpers.
 */
const LANGUAGE_KEY = 'yildirim.language';
let catalog = Object.freeze({});
let current = readSavedLanguage();

function readSavedLanguage() {
  try { return localStorage.getItem(LANGUAGE_KEY) === 'en' ? 'en' : 'fa'; }
  catch { return 'fa'; }
}

export async function loadTranslations() {
  try {
    const response = await fetch('/i18n/fa.json', { cache: 'no-cache' });
    if (response.ok) catalog = Object.freeze(await response.json());
  } catch {
    // The local server may be restarting. English remains usable; the next
    // settings load can retry without blocking pairing or the dashboard.
  }
  applyDocumentLanguage();
}

export function language() { return current; }
export function isRtl() { return current === 'fa'; }

export function setLanguage(value) {
  const next = String(value || '').toLowerCase() === 'fa' ? 'fa' : 'en';
  const changed = next !== current;
  current = next;
  try { localStorage.setItem(LANGUAGE_KEY, next); } catch { /* private mode */ }
  applyDocumentLanguage();
  return changed;
}

function applyDocumentLanguage() {
  if (typeof document === 'undefined') return;
  document.documentElement.lang = current;
  document.documentElement.dir = current === 'fa' ? 'rtl' : 'ltr';
  document.documentElement.dataset.language = current;
}

/** Exact UI-key lookup. `values` fills {name} placeholders in the catalog. */
export function t(source, values = null) {
  const key = String(source ?? '');
  let result = current === 'fa' ? (catalog[key] || key) : key;
  if (values) Object.entries(values).forEach(([name, value]) => {
    result = result.split(`{${name}}`).join(String(value ?? ''));
  });
  return result;
}

/** Keep a URL, symbol, price or code readable inside an RTL paragraph. */
export function ltr(value) {
  const node = document.createElement('bdi');
  node.dir = 'ltr';
  node.className = 'ltr-isolate';
  node.textContent = String(value ?? '');
  return node;
}

applyDocumentLanguage();
