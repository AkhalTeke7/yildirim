/**
 * The UI-style switch — shared by the two documents, owned by neither.
 *
 * `index.html` is the classic dashboard; `bento.html` is the independent Bento UI.
 * Both import this tiny module so a choice made in one is honoured in the other,
 * but no view, stylesheet or route is shared. The value lives in this browser,
 * because the choice is about *how this screen looks*, not about the phone's data.
 *
 * Each style keeps its own theme as well: the classic document reads the phone's
 * themeMode from /api/settings, and the Bento document reads its own palettes
 * from js/bento/theme.js. Changing one never writes the other.
 */

const KEY = 'yildirim.ui.style';

export const UI_STYLES = [
  { id: 'classic', label: 'Classic' },
  { id: 'bento', label: 'Bento' },
];

export function getUiStyle() {
  try {
    return localStorage.getItem(KEY) === 'bento' ? 'bento' : 'classic';
  } catch {
    return 'classic';
  }
}

export function setUiStyle(style) {
  const value = style === 'bento' ? 'bento' : 'classic';
  try { localStorage.setItem(KEY, value); } catch { /* private mode */ }
  rememberForServer(value);
  return value;
}

/**
 * The same choice, in a cookie, for the server.
 *
 * An error page is the phone's own answer to a request that failed — it is sent
 * before any of this JavaScript runs, so it cannot read `localStorage`. A cookie
 * travels with the navigation instead, and `ServerRoutes` draws Classic or Bento
 * from it. Name and lifetime match `ServerErrorPages.STYLE_COOKIE`.
 */
const COOKIE = 'yildirim_ui_style';

function rememberForServer(style) {
  try {
    document.cookie = `${COOKIE}=${style === 'bento' ? 'bento' : 'classic'}; path=/; max-age=31536000; samesite=strict`;
  } catch { /* private mode, or cookies refused: the phone's own style is the fallback */ }
}

export function isMobileViewport() {
  return typeof window !== 'undefined'
    && typeof window.matchMedia === 'function'
    && window.matchMedia('(max-width: 720px)').matches;
}

/** Route names differ between the two navigations; carry the destination over. */
const TO_BENTO = { remote: 'server' };
const TO_CLASSIC = { server: 'remote' };

export function translateHash(hash, target) {
  const raw = String(hash || '').replace(/^#\/?/, '');
  const [head, ...rest] = raw.split('/');
  const map = target === 'bento' ? TO_BENTO : TO_CLASSIC;
  const mapped = map[head] || head;
  return [mapped, ...rest].filter(Boolean).join('/');
}

/** Switch document, keeping the current destination where both styles have it. */
export function switchUi(style, hash = (typeof location !== 'undefined' ? location.hash : '')) {
  const value = setUiStyle(style);
  const path = value === 'bento' ? '/bento.html' : '/';
  const route = translateHash(hash, value);
  if (typeof location !== 'undefined') location.href = `${path}${route ? `#/${route}` : ''}`;
  return value;
}

/** Follow the browser's explicit style choice at every viewport size. */
export function followSavedStyle() {
  if (getUiStyle() !== 'bento') return false;
  if (typeof location !== 'undefined') {
    location.replace(`/bento.html${location.hash || ''}`);
  }
  return true;
}

// Keep the former export for integrations using the old name.
export const followSavedStyleOnMobile = followSavedStyle;

/** Identical style previews and controls in both dashboard documents. */
export function createStyleChoices() {
  const grid = document.createElement('div');
  grid.className = 'ui-style-grid';
  for (const style of UI_STYLES) {
    const button = document.createElement('button');
    button.type = 'button';
    button.className = `ui-style-choice ui-style-choice--${style.id}`;
    button.setAttribute('aria-pressed', String(style.id === getUiStyle()));
    button.addEventListener('click', () => switchUi(style.id));
    const preview = document.createElement('div');
    preview.className = 'ui-style-preview';
    preview.setAttribute('aria-hidden', 'true');
    preview.innerHTML = '<div class="ui-style-preview__head"><i></i><i></i></div>' +
      '<div class="ui-style-preview__body"><div class="ui-style-preview__main"><i></i><i></i><i></i><i></i></div>' +
      '<div class="ui-style-preview__side"><i></i><i></i></div></div>';
    const label = document.createElement('strong');
    label.className = 'ui-style-choice__label';
    label.textContent = style.label;
    button.append(preview, label);
    grid.append(button);
  }
  return grid;
}
