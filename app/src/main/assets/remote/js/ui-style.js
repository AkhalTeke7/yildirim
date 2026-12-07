/**
 * The UI-style switch — shared by the two documents, owned by neither.
 *
 * `index.html` is the classic dashboard; `bento.html` is the independent Bento UI.
 * Both import this tiny module so a choice made in one is honoured in the other,
 * but no view, stylesheet or route is shared. An explicit choice lives in this
 * browser; a new browser with no choice starts in Bento. The choice is about
 * *how this screen looks*, not about the phone's data.
 *
 * Each style keeps its own theme as well: the classic document reads the phone's
 * themeMode from /api/settings, and the Bento document reads its own palettes
 * from js/bento/theme.js. Changing one never writes the other.
 */

const KEY = 'yildirim.ui.style';
const COOKIE = 'yildirim_ui_style';

export const UI_STYLES = [
  { id: 'classic', label: 'Classic' },
  { id: 'bento', label: 'Bento' },
];

export function getUiStyle() {
  try {
    const saved = localStorage.getItem(KEY);
    if (saved === 'classic' || saved === 'bento') return saved;
  } catch { /* private mode: the cookie below can still carry an explicit choice */ }
  try {
    const saved = document.cookie.match(new RegExp(`(?:^|;\\s*)${COOKIE}=(classic|bento)(?:;|$)`))?.[1];
    if (saved) return saved;
  } catch { /* document is unavailable */ }
  return 'bento';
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

/** Follow the saved style (Bento on first visit) at every viewport size. */
export function followSavedStyle() {
  if (getUiStyle() !== 'bento') return false;
  if (typeof location !== 'undefined') {
    location.replace(`/bento.html${location.hash || ''}`);
  }
  return true;
}

// Keep the former export for integrations using the old name.
export const followSavedStyleOnMobile = followSavedStyle;

const STYLE_PREVIEWS = {
  classic:
    '<svg class="ui-style-svg ui-style-svg--narrow" aria-hidden="true" width="100%" viewBox="28 62 144 124">' +
      '<rect x="28" y="62" width="144" height="124" rx="4" fill="#19181b"></rect>' +
      '<circle cx="42" cy="77" r="5" fill="#d4604f"></circle><rect x="52" y="74" width="50" height="7" rx="3.5" fill="#9b999c"></rect>' +
      '<rect x="37" y="92" width="72" height="84" rx="4" fill="#3a3537"></rect>' +
      '<rect x="114" y="92" width="49" height="39" rx="4" fill="#684642"></rect>' +
      '<rect x="114" y="137" width="49" height="39" rx="4" fill="#3a3537"></rect>' +
    '</svg>' +
    '<svg class="ui-style-svg ui-style-svg--wide" aria-hidden="true" width="100%" viewBox="0 0 580 130">' +
      '<rect width="580" height="130" rx="4" fill="#19181b"></rect>' +
      '<circle cx="18" cy="17" r="5" fill="#d4604f"></circle><rect x="29" y="14" width="46" height="6" rx="3" fill="#9b999c"></rect>' +
      '<rect x="12" y="32" width="332" height="86" rx="4" fill="#3a3537"></rect>' +
      '<rect x="18" y="38" width="158" height="34" rx="4" fill="#684642"></rect>' +
      '<rect x="180" y="78" width="158" height="34" rx="4" fill="#684642"></rect>' +
      '<rect x="352" y="32" width="216" height="40" rx="4" fill="#684642"></rect>' +
      '<rect x="352" y="78" width="216" height="40" rx="4" fill="#3a3537"></rect>' +
    '</svg>',
  bento:
    '<svg class="ui-style-svg ui-style-svg--narrow" aria-hidden="true" width="100%" viewBox="28 62 144 124">' +
      '<rect x="28" y="62" width="144" height="124" rx="16" fill="#f0efe8"></rect>' +
      '<circle cx="42" cy="77" r="5" fill="#b4da1f"></circle><rect x="52" y="74" width="50" height="7" rx="3.5" fill="#ffffff"></rect>' +
      '<rect x="37" y="92" width="72" height="84" rx="16" fill="#644df4"></rect>' +
      '<rect x="114" y="92" width="49" height="39" rx="17" fill="#b4da1f"></rect>' +
      '<rect x="114" y="137" width="49" height="39" rx="17" fill="#126156"></rect>' +
    '</svg>' +
    '<svg class="ui-style-svg ui-style-svg--wide" aria-hidden="true" width="100%" viewBox="0 0 580 130">' +
      '<rect width="580" height="130" rx="14" fill="#f0efe8"></rect>' +
      '<circle cx="18" cy="17" r="5" fill="#b4da1f"></circle><rect x="29" y="14" width="46" height="6" rx="3" fill="#ffffff"></rect>' +
      '<rect x="12" y="32" width="332" height="86" rx="14" fill="#644df4"></rect>' +
      '<rect x="18" y="38" width="158" height="34" rx="14" fill="#b4da1f"></rect>' +
      '<rect x="180" y="38" width="158" height="34" rx="14" fill="#126156"></rect>' +
      '<rect x="18" y="78" width="158" height="34" rx="14" fill="#ffffff"></rect>' +
      '<rect x="180" y="78" width="158" height="34" rx="14" fill="#b4da1f"></rect>' +
      '<rect x="352" y="32" width="216" height="40" rx="14" fill="#b4da1f"></rect>' +
      '<rect x="352" y="78" width="216" height="40" rx="14" fill="#126156"></rect>' +
    '</svg>',
};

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
    preview.innerHTML = STYLE_PREVIEWS[style.id] || '';
    const label = document.createElement('strong');
    label.className = 'ui-style-choice__label';
    label.textContent = style.label;
    button.append(preview, label);
    grid.append(button);
  }
  return grid;
}

/* ------------------------------------------------------------------ scale */

/** The steps the Display scale control offers; `auto` is listed first. */
export const UI_SCALES = [100, 125, 150, 175, 200, 250];

/**
 * The Display scale control, the same in both documents. The scale itself is
 * owned by `js/ui-scale.js` (a classic script that runs before first paint and
 * knows whether this screen is a television); this only offers its steps and
 * shows which one is in effect. A step is applied at once — the page under the
 * pointer grows — and kept in this browser.
 */
export function createScaleChoices() {
  const scale = typeof window !== 'undefined' ? window.YildirimScale : null;
  const wrap = document.createElement('div');
  wrap.className = 'ui-scale';
  const row = document.createElement('div');
  row.className = 'ui-scale-grid';
  const note = document.createElement('p');
  note.className = 'ui-scale-note';
  if (!scale || typeof scale.set !== 'function') {
    note.textContent = 'The display scale is not available in this browser.';
    wrap.append(row, note);
    return wrap;
  }
  if (!scale.supportsZoom()) {
    note.textContent = 'This browser cannot scale the page; zoom it from its own menu instead.';
    wrap.append(row, note);
    return wrap;
  }
  const options = [{ id: 'auto', label: 'Auto' }, ...UI_SCALES.map((step) => ({ id: String(step), label: `${step}%` }))];
  const buttons = new Map();
  const paint = () => {
    const stored = String(scale.stored() || 'auto');
    for (const [id, button] of buttons) button.setAttribute('aria-pressed', String(id === stored));
    const percent = scale.current();
    const television = scale.isTv();
    note.textContent = television
      ? `Television detected: ${stored === 'auto' ? 'Auto' : 'the chosen step'} draws this screen at ${percent}%.`
      : (stored === 'auto'
        ? `Auto keeps 100% here and scales up on a television. Currently ${percent}%.`
        : `This screen is drawn at ${percent}%.`);
  };
  for (const option of options) {
    const button = document.createElement('button');
    button.type = 'button';
    button.className = 'ui-scale-choice';
    button.textContent = option.label;
    button.setAttribute('aria-pressed', 'false');
    button.addEventListener('click', () => { scale.set(option.id); paint(); });
    buttons.set(option.id, button);
    row.append(button);
  }
  paint();
  wrap.append(row, note);
  return wrap;
}
