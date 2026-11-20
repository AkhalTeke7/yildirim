/**
 * Bento themes — the second style's OWN palette set.
 *
 * The classic dashboard and the native app read `themeMode` from the phone's
 * SettingsStore; Bento Settings can still change that phone-wide theme through
 * `PUT /api/settings`. The Bento document *also* has five palettes of its own
 * (bento.css) and keeps that local choice in this browser. These are two theme
 * axes, not one: switching a Bento palette cannot recolour Classic, and the
 * phone-wide switch cannot overwrite a browser's Bento palette.
 *
 * Custom is not a hue swap either: the two picked colours are expanded into the
 * page, its surfaces, the ink, the hairlines and every coloured tile voice, with
 * contrast floors checked while deriving (same arithmetic family as the classic
 * custom theme, imported from theme-custom.js).
 */

import {
  contrastRatio, hexToHsl, hexToRgb, hslToHex, isValidHex, mixHex, relativeLuminance, rgbToHex,
} from '../theme-custom.js';

const THEME_KEY = 'yildirim.ui.bento.theme';
const CUSTOM_KEY = 'yildirim.ui.bento.custom';

export const BENTO_THEMES = [
  { id: 'night', label: 'Night', hint: 'Ink black · chartreuse action', page: '#0b0a10', pill: '#c9ff36', ink: '#f5f2ff', lines: '#39333f' },
  { id: 'day', label: 'Day', hint: 'Paper ground · dark ink', page: '#f1efe8', pill: '#b6e927', ink: '#14121c', lines: '#c9c5bb' },
  { id: 'dawn', label: 'Dawn', hint: 'Plum dusk · amber action', page: '#16101a', pill: '#ffb648', ink: '#fff3e9', lines: '#4a354a' },
  { id: 'navy', label: 'Navy', hint: 'Blue instrument · cyan action', page: '#07121f', pill: '#4fe0ff', ink: '#ecf7ff', lines: '#2b445e' },
  { id: 'custom', label: 'Custom', hint: 'Your page and your action colour', page: '#f2f8f2', pill: '#a28fff', ink: '#14121c', lines: '#c9c5bb' },
];

const INK_LIGHT = '#f7f4ff';
const INK_DARK = '#101018';
const PRESET_IDS = BENTO_THEMES.map((theme) => theme.id);

function read(key) {
  try { return localStorage.getItem(key); } catch { return null; }
}
function write(key, value) {
  try { localStorage.setItem(key, value); } catch { /* private mode: theme lasts for this page */ }
}

export function getBentoTheme() {
  const value = String(read(THEME_KEY) || 'night').toLowerCase();
  return PRESET_IDS.includes(value) ? value : 'night';
}

export function getCustomDraft() {
  let draft = { background: '#0b0a10', filled: '#c9ff36' };
  try {
    const parsed = JSON.parse(read(CUSTOM_KEY) || 'null');
    if (parsed && isValidHex(parsed.background) && isValidHex(parsed.filled)) draft = parsed;
  } catch { /* keep the default pair */ }
  return draft;
}

const bestInk = (surface, a = INK_LIGHT, b = INK_DARK) =>
  (contrastRatio(a, surface) >= contrastRatio(b, surface) ? a : b);

/**
 * A flower and its ink. Whichever candidate reads better wins, and if the pair
 * is still under 4.5:1 the flower moves away from that ink until it is not —
 * an icon badge is allowed to be subtle, never unreadable.
 *
 * The same solve as `badgePair` in BentoPalette.kt: the flower walks 12 % toward
 * white when its ink is dark and toward black when its ink is light. (It used to
 * walk the other way here, so a custom page produced a different pair.)
 */
function badgePair(base, light, dark) {
  let flower = base;
  const pick = () => (contrastRatio(light, flower) >= contrastRatio(dark, flower) ? light : dark);
  let ink = pick();
  for (let step = 0; step < 16 && contrastRatio(ink, flower) < 4.5; step += 1) {
    flower = mixHex(flower, ink === light ? '#ffffff' : '#000000', .12);
    ink = pick();
  }
  return [flower, ink];
}

/** The set of tokens a custom pair is allowed to override. */
const CUSTOM_TOKENS = [
  '--page', '--page-2', '--surface', '--surface-2', '--hairline', '--hairline-strong',
  '--ink', '--ink-soft', '--ink-dim', '--accent', '--on-accent', '--accent-deep',
  '--violet', '--on-violet', '--violet-soft', '--plum', '--on-plum', '--teal', '--on-teal',
  '--navy', '--on-navy', '--rose', '--on-rose', '--mint', '--gold', '--up', '--down',
  '--rust', '--on-rust', '--slate', '--on-slate', '--olive', '--on-olive',
  '--ck-mint', '--ck-sky', '--ck-blush', '--ck-peach', '--ck-lilac', '--ck-lime',
  '--ghost', '--ring', '--shadow', '--grain',
  '--bento-icon-flower', '--bento-icon-flower-ink', '--bento-icon-on', '--bento-icon-on-ink',
  '--bento-icon-danger', '--bento-icon-danger-ink', '--bento-icon-off', '--bento-icon-off-ink',
];

function clearTokens() {
  const root = document.documentElement;
  CUSTOM_TOKENS.forEach((key) => root.style.removeProperty(key));
  root.style.removeProperty('color-scheme');
}

function rgba(hex, alpha) {
  const c = hexToRgb(hex);
  return c ? `rgba(${c.r}, ${c.g}, ${c.b}, ${alpha})` : hex;
}

/**
 * Expand (page, action) into the whole Bento vocabulary. Tile voices are hue
 * rotations of the action colour at deliberately different lightnesses, so the
 * composition keeps the kit's five voices instead of collapsing to one tint.
 */
export function deriveBentoTheme(backgroundHex, filledHex) {
  if (!isValidHex(backgroundHex) || !isValidHex(filledHex)) return null;
  const bg = rgbToHex(hexToRgb(backgroundHex));
  const accentHsl = hexToHsl(filledHex);
  const bgHsl = hexToHsl(bg);
  // Dark/light is decided on WCAG luminance, as `BentoPalette.kt` does. HSL
  // lightness is not the same ordering: a saturated mid-tone can read as "light"
  // to one and "dark" to the other, which flips the surface mixes and the ink.
  const dark = relativeLuminance(bg) <= 0.52;
  // The phone picks its ink from its two fixed candidates; match them, so the
  // same page colour cannot come out lavender here and neutral on the phone.
  const ink = bestInk(bg);

  // The action colour is used as picked. The phone does not nudge it, and a
  // nudged action was a third source of drift between the two surfaces.
  const accent = rgbToHex(hexToRgb(filledHex));
  const onAccent = bestInk(accent);
  const hue = accentHsl.h;

  const surface = mixHex(bg, ink, dark ? .07 : .04);
  const surface2 = mixHex(bg, ink, dark ? .12 : .08);
  const page2 = mixHex(bg, ink, dark ? .04 : .025);
  const hairline = rgba(ink, dark ? .12 : .13);
  const hairlineStrong = rgba(ink, dark ? .26 : .28);

  /**
   * The tile voices — one recipe, two platforms.
   *
   * A custom page keeps the kit's five (and the checklist's three extra) card
   * colours by mixing the action colour into each voice's own kit value. That is
   * `BentoPalette.kt`'s arithmetic, to the constant: hue rotations of the action
   * colour were tried first and produced a completely different page from the
   * phone's for the same two hexes (#C9FF36 once gave a violet of #2abc1a here
   * and #98a489 on the phone), so a custom Bento page could not be recognised
   * across the two surfaces.
   */
  // The voices' ink is solved against pure white/black, which is what
  // `BentoPalette.kt` passes (`Color.White`, `Color(0xFF101018)`). The page's
  // own ink candidates are *tinted*, so using them here gave #f7f4ff where the
  // phone says #ffffff on a light page.
  const voice = (toward, weight) => {
    const hex = mixHex(accent, toward, weight);
    return { hex, on: bestInk(hex, '#ffffff', '#101018') };
  };
  const violet = voice('#5b34ee', .45);
  const plum = voice('#6a2647', .52);
  const teal = voice('#124a3d', .55);
  const navy = voice('#17335c', .55);
  const rose = voice('#ff6c8e', .62);
  // The checklist's extra card styles — the drawing's "Style 04 · Rust",
  // "Style 05 · Slate", "Style 06 · Olive" — carry the same weights as the phone.
  const rust = voice('#5a2f20', .55);
  const slate = voice('#3a3470', .55);
  const olive = voice('#3b4a14', .55);
  const mint = voice('#76e7c4', .55);
  const gold = voice('#e5c15a', .55);

  /**
   * A group title: a white tint of its own card, walked up from the most
   * saturated step until it clears 4.5:1 against the card. The card's gradient
   * only ever darkens from there, so one measurement covers both ends.
   */
  const titleTint = (card) => {
    for (let step = .3; step <= .96; step += .04) {
      const candidate = mixHex(card, '#ffffff', step);
      if (contrastRatio(candidate, card) >= 4.7) return candidate;
    }
    return '#ffffff';
  };

  // Icon flowers. The badge is the one surface whose colour is *not* free: the
  // glyph inside it must stay legible, so each pair is solved for 4.5:1 and the
  // flower is pushed further from its ink until it clears it. This is why a
  // custom page can never produce a flower that swallows its own pictogram.
  // The phone derives these two from the violet voice, not from the action hue.
  const iconLight = mixHex('#ffffff', violet.hex, .06);
  const iconDark = mixHex('#101018', violet.hex, .08);
  const flower = badgePair(mixHex(bg, violet.hex, dark ? .2 : .16), iconLight, iconDark);
  // Delete keeps the kit's rose even when the action color is not rose: the voice
  // has to stay recognisable on a custom palette, so it is mixed from the kit's
  // rose rather than from a hue rotation of the page.
  const danger = badgePair(mixHex(bg, '#ff6c8e', dark ? .24 : .26), '#ffb4c8', '#4a1024');
  const offFlower = mixHex(bg, ink, dark ? .07 : .05);
  // Disabled is dim on purpose, but it still has to be a glyph: walk the ink
  // back from the flower until the pair reaches 2.4:1, and stop at the first
  // step that does so. A saturated page cannot swallow the icon this way.
  let offInk = mixHex(ink, offFlower, .58);
  for (let step = .56; step >= .24; step -= .04) {
    const candidate = mixHex(ink, offFlower, step);
    offInk = candidate;
    if (contrastRatio(candidate, offFlower) >= 2.4) break;
  }

  return {
    '--page': bg,
    '--page-2': page2,
    '--surface': surface,
    '--surface-2': surface2,
    '--hairline': hairline,
    '--hairline-strong': hairlineStrong,
    '--ink': ink,
    '--ink-soft': mixHex(ink, bg, .28),
    '--ink-dim': mixHex(ink, bg, .55),
    '--accent': accent,
    '--on-accent': onAccent,
    '--accent-deep': mixHex(accent, bg, .28),
    '--violet': violet.hex,
    '--on-violet': violet.on,
    '--violet-soft': mixHex(violet.hex, bg, .6),
    '--plum': plum.hex,
    '--on-plum': plum.on,
    '--teal': teal.hex,
    '--on-teal': teal.on,
    '--navy': navy.hex,
    '--on-navy': navy.on,
    '--rose': rose.hex,
    '--on-rose': rose.on,
    '--rust': rust.hex,
    '--on-rust': rust.on,
    '--slate': slate.hex,
    '--on-slate': slate.on,
    '--olive': olive.hex,
    '--on-olive': olive.on,
    '--ck-mint': titleTint(teal.hex),
    '--ck-sky': titleTint(navy.hex),
    '--ck-blush': titleTint(plum.hex),
    '--ck-peach': titleTint(rust.hex),
    '--ck-lilac': titleTint(slate.hex),
    '--ck-lime': titleTint(olive.hex),
    '--mint': mint.hex,
    '--gold': gold.hex,
    '--up': accent,
    '--down': rose.hex,
    '--ghost': rgba(ink, dark ? .06 : .05),
    '--ring': `0 0 0 2px ${accent}`,
    '--shadow': dark ? '0 24px 60px rgba(0,0,0,.6)' : '0 22px 54px rgba(40,34,26,.18)',
    '--grain': String(dark ? .045 : .025),
    '--bento-icon-flower': flower[0],
    '--bento-icon-flower-ink': flower[1],
    '--bento-icon-on': accent,
    '--bento-icon-on-ink': onAccent,
    '--bento-icon-danger': danger[0],
    '--bento-icon-danger-ink': danger[1],
    '--bento-icon-off': offFlower,
    '--bento-icon-off-ink': offInk,
    colorScheme: dark ? 'dark' : 'light',
  };
}

function paintCustom(backgroundHex, filledHex) {
  clearTokens();
  const derived = deriveBentoTheme(backgroundHex, filledHex);
  if (!derived) return false;
  const root = document.documentElement;
  for (const [key, value] of Object.entries(derived)) {
    if (key === 'colorScheme') root.style.colorScheme = value;
    else root.style.setProperty(key, String(value));
  }
  root.dataset.bentoTheme = 'custom';
  syncMeta(derived['--page']);
  return true;
}

function syncMeta(page) {
  const meta = document.querySelector('meta[name="theme-color"]');
  if (meta && page) meta.setAttribute('content', page);
}

/** Apply a stored/preview theme. `draft` previews a custom pair without saving. */
export function applyBentoTheme(id = getBentoTheme(), draft = null) {
  const value = PRESET_IDS.includes(String(id).toLowerCase()) ? String(id).toLowerCase() : 'night';
  const root = document.documentElement;
  if (value === 'custom') {
    const pair = draft || getCustomDraft();
    if (!paintCustom(pair.background, pair.filled)) {
      root.dataset.bentoTheme = 'night';
      return 'night';
    }
  } else {
    clearTokens();
    root.dataset.bentoTheme = value;
    root.style.colorScheme = value === 'day' ? 'light' : 'dark';
    const preset = BENTO_THEMES.find((theme) => theme.id === value);
    syncMeta(preset?.page);
  }
  window.dispatchEvent(new CustomEvent('bento:theme', { detail: { theme: value } }));
  return value;
}

export function setBentoTheme(id) {
  const value = PRESET_IDS.includes(String(id).toLowerCase()) ? String(id).toLowerCase() : 'night';
  write(THEME_KEY, value);
  return applyBentoTheme(value);
}

export function previewBentoCustom(backgroundHex, filledHex) {
  return applyBentoTheme('custom', { background: backgroundHex, filled: filledHex });
}

export function saveBentoCustom(backgroundHex, filledHex) {
  if (!isValidHex(backgroundHex) || !isValidHex(filledHex)) return false;
  write(CUSTOM_KEY, JSON.stringify({ background: backgroundHex, filled: filledHex }));
  write(THEME_KEY, 'custom');
  return applyBentoTheme('custom');
}

export function clearBentoCustom() {
  clearTokens();
}

export { relativeLuminance };
