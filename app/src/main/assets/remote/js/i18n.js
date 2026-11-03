/**
 * The dashboard UI is English-only. `t` remains as a passthrough so views keep
 * one text helper; symbols, prices, code and user notes are never translated.
 */
export async function loadTranslations() { applyDocumentLanguage(); }
export function language() { return 'en'; }
export function isRtl() { return false; }
export function setLanguage() { applyDocumentLanguage(); return false; }

function applyDocumentLanguage() {
  if (typeof document === 'undefined') return;
  document.documentElement.lang = 'en';
  document.documentElement.dir = 'ltr';
  document.documentElement.dataset.language = 'en';
}

/** Exact UI text. `values` fills {name} placeholders. */
export function t(source, values = null) {
  let result = String(source ?? '');
  if (values) Object.entries(values).forEach(([name, value]) => {
    result = result.split(`{${name}}`).join(String(value ?? ''));
  });
  return result;
}

/** Keep a URL, symbol, price or code readable inside a paragraph. */
export function ltr(value) {
  const node = document.createElement('bdi');
  node.dir = 'ltr';
  node.className = 'ltr-isolate';
  node.textContent = String(value ?? '');
  return node;
}

applyDocumentLanguage();
