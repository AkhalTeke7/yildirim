/**
 * The UI-style switch — shared by the two documents, owned by neither.
 *
 * `index.html` is the classic dashboard; `bento.html` is the second, mobile UI.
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
  { id: 'classic', label: 'Classic', hint: 'The original dossier layout and its phone-wide themes.' },
  { id: 'bento', label: 'Bento', hint: 'Big rounded tiles, lime ink and flower marks. Mobile first.' },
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
  return value;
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

/**
 * Only the classic document auto-follows a saved Bento choice, and only on a
 * phone-sized window: desktop keeps the classic dashboard until the second UI
 * grows a desktop shape. A direct visit to /bento.html is always honoured.
 */
export function followSavedStyleOnMobile() {
  if (getUiStyle() !== 'bento' || !isMobileViewport()) return false;
  if (typeof location !== 'undefined') {
    location.replace(`/bento.html${location.hash || ''}`);
  }
  return true;
}
