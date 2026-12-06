/**
 * Custom themes — the pair the trader picks (`themeBackground`, `themeFilled`)
 * and everything derived from them.
 *
 * The app has two brand decisions, not one: the page colour and the colour of
 * the filled controls. A theme is the *combination* of the two. Text, panels,
 * lines, shadows and the feature tint are never picked by hand — they are
 * derived from the pair, so the button label can never end up the same colour
 * family as the surface it sits on. The contrast floors below are enforced at
 * derivation time, not checked after the fact.
 *
 * The Kotlin twin lives in `ui/theme/CustomPalette.kt`; both implement the
 * same arithmetic. `tools/tests/check-theme-custom.py` samples the invariants.
 */

const clamp = (value, lo, hi) => Math.min(hi, Math.max(lo, value));

export const isValidHex = (value) => /^#[0-9a-fA-F]{6}$/.test(String(value || '').trim());

const parseChannel = (hex) => {
  const value = String(hex || '').trim().replace('#', '');
  if (!/^[0-9a-fA-F]{6}$/.test(value)) return null;
  return { r: parseInt(value.slice(0, 2), 16), g: parseInt(value.slice(2, 4), 16), b: parseInt(value.slice(4, 6), 16) };
};

const to2 = (n) => clamp(Math.round(n), 0, 255).toString(16).padStart(2, '0');

export function rgbToHex({ r, g, b }) {
  return `#${to2(r)}${to2(g)}${to2(b)}`;
}

export function hexToRgb(hex) {
  return parseChannel(hex);
}

export function hexToHsl(hex) {
  const rgb = parseChannel(hex);
  if (!rgb) return null;
  const r = rgb.r / 255, g = rgb.g / 255, b = rgb.b / 255;
  const max = Math.max(r, g, b), min = Math.min(r, g, b);
  const l = (max + min) / 2;
  const d = max - min;
  const s = d === 0 ? 0 : d / (1 - Math.abs(2 * l - 1) || 1);
  let h = 0;
  if (d !== 0) {
    if (max === r) h = ((g - b) / d) % 6;
    else if (max === g) h = (b - r) / d + 2;
    else h = (r - g) / d + 4;
    h *= 60;
    if (h < 0) h += 360;
  }
  return { h, s, l };
}

export function hslToHex(h, s, l) {
  const hue = ((h % 360) + 360) % 360;
  const sat = clamp(s, 0, 1), light = clamp(l, 0, 1);
  const c = (1 - Math.abs(2 * light - 1)) * sat;
  const x = c * (1 - Math.abs(((hue / 60) % 2) - 1));
  const m = light - c / 2;
  let r = 0, g = 0, b = 0;
  if (hue < 60) [r, g, b] = [c, x, 0];
  else if (hue < 120) [r, g, b] = [x, c, 0];
  else if (hue < 180) [r, g, b] = [0, c, x];
  else if (hue < 240) [r, g, b] = [0, x, c];
  else if (hue < 300) [r, g, b] = [x, 0, c];
  else [r, g, b] = [c, 0, x];
  return rgbToHex({ r: (r + m) * 255, g: (g + m) * 255, b: (b + m) * 255 });
}

/** Blend `toward` into `hex` by t (0 = hex, 1 = toward). */
export function mixHex(hex, toward, t) {
  const a = parseChannel(hex), c = parseChannel(toward);
  if (!a || !c) return hex;
  return rgbToHex({
    r: a.r * (1 - t) + c.r * t,
    g: a.g * (1 - t) + c.g * t,
    b: a.b * (1 - t) + c.b * t,
  });
}

/** WCAG relative luminance, 0..1. */
export function relativeLuminance(hex) {
  const rgb = parseChannel(hex);
  if (!rgb) return 0;
  const chan = (v) => {
    const c = v / 255;
    return c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4;
  };
  return 0.2126 * chan(rgb.r) + 0.7152 * chan(rgb.g) + 0.0722 * chan(rgb.b);
}

export function contrastRatio(a, b) {
  const l1 = relativeLuminance(a), l2 = relativeLuminance(b);
  const hi = Math.max(l1, l2), lo = Math.min(l1, l2);
  return (hi + 0.05) / (lo + 0.05);
}

const rgba = (hex, alpha) => {
  const c = parseChannel(hex);
  if (!c) return hex;
  return `rgba(${c.r}, ${c.g}, ${c.b}, ${alpha})`;
};

/**
 * Nudge the lightness of `hex` by steps of 0.06 until it clears `minContrast`
 * against `against`, always toward the darker end when the backdrop is light
 * and toward the lighter end when it is dark. Used for the filled control,
 * which must stay findable on its backdrop.
 */
function raiseToContrast(hex, against, direction, minContrast) {
  if (contrastRatio(hex, against) >= minContrast) return hex;
  const hsl = hexToHsl(hex);
  if (!hsl) return hex;
  let { l } = hsl;
  for (let step = 0; step < 12 && contrastRatio(hslToHex(hsl.h, hsl.s, l), against) < minContrast; step += 1) {
    l = clamp(l + direction * 0.06, 0.04, 0.96);
  }
  return hslToHex(hsl.h, hsl.s, l);
}

/**
 * Push `hex` lighter or darker (whichever its own ink prefers) until a label on
 * it clears 4.5:1. A fill that only *sort of* contrasts is the one place a theme
 * silently produces unreadable buttons.
 */
function ensureInkContrast(hex) {
  const inkFor = (candidate) => bestInk(candidate, [INK_LIGHT, INK_DARK]);
  if (contrastRatio(inkFor(hex), hex) >= 4.5) return hex;
  const hsl = hexToHsl(hex);
  if (!hsl) return hex;
  // Move away from mid-grey: a light fill gets lighter, a dark one darker.
  const outward = relativeLuminance(hex) > 0.18 ? 1 : -1;
  let { l } = hsl;
  for (let step = 0; step < 12; step += 1) {
    l = clamp(l + outward * 0.05, 0.04, 0.96);
    const candidate = hslToHex(hsl.h, hsl.s, l);
    if (contrastRatio(inkFor(candidate), candidate) >= 4.5) return candidate;
  }
  return hex;
}

/** Pick the candidate ink with the stronger contrast on `surface`. */
function bestInk(surface, candidates) {
  return candidates.reduce((best, ink) => (contrastRatio(ink, surface) > contrastRatio(best, surface) ? ink : best), candidates[0]);
}

const INK_LIGHT = '#EDE9DD';
const INK_DARK = '#131311';

/**
 * Everything derived from the two picked colours. Values are hex/rgba strings
 * ready for CSS custom properties, plus the `colorScheme` flag.
 */
export function deriveCustomTheme(backgroundHex, filledHex) {
  if (!isValidHex(backgroundHex) || !isValidHex(filledHex)) return null;
  const bgHsl = hexToHsl(backgroundHex);
  const dark = bgHsl.l <= 0.52;
  const hue = bgHsl.h;
  const sat = clamp(bgHsl.s, 0.04, 0.34);

  const bg = rgbToHex(parseChannel(backgroundHex));
  // Surfaces: ±0.045/±0.078 of the page lightness, never toward pure mid-grey.
  const panel = hslToHex(hue, sat, clamp(bgHsl.l + (dark ? 0.045 : -0.045), 0.04, 0.96));
  const panel2 = hslToHex(hue, sat, clamp(bgHsl.l + (dark ? 0.082 : -0.082), 0.04, 0.96));

  // Ink: whichever of the two extremes of the scale reads better on this bg.
  // For a near-mid grey nothing saves you fully, but this always takes the
  // stronger side of the pair instead of assuming grey is dark.
  const sInk = clamp(bgHsl.s, 0, 0.16);
  const bone = bestInk(bg, [hslToHex(hue, sInk, 0.93), hslToHex(hue, sInk, 0.10)]);
  const muted = mixHex(bone, bg, 0.40);
  const dim = mixHex(bone, bg, 0.66);

  // Filled controls: the user's hex, nudged until it stands on the page *and*
  // until one of the two inks reads on it. Standing out from the page is not
  // enough: a mid-lightness fill (a lavender on a cream page, say) can clear the
  // backdrop check while leaving both black and white text at ~4.3:1, which is
  // under AA on every filled button in that theme. The fill is pushed toward the
  // far end of its own lightness scale until a label clears 4.5:1.
  const direction = dark ? 1 : -1;
  const filled0 = rgbToHex(parseChannel(filledHex));
  const filled = ensureInkContrast(raiseToContrast(filled0, bg, direction, 2.4));
  const onFilled = bestInk(filled, [INK_LIGHT, INK_DARK]);

  // Feature card: a whisper of the button colour on the page, with readable ink.
  const feature = mixHex(filled, bg, 0.85);
  const onFeature = bestInk(feature, [INK_LIGHT, INK_DARK]);
  const featureDark = relativeLuminance(feature) <= 0.55;
  const featureUp = featureDark ? '#7BE0AA' : '#146B41';
  const featureDown = featureDark ? '#FFA891' : '#A52C23';

  const red = dark ? '#D13B2F' : '#C0392B';
  const up = dark ? '#3BC47A' : '#1A9E5E';

  return {
    '--bg': bg,
    '--panel': panel,
    '--panel-2': panel2,
    '--bone': bone,
    '--muted': muted,
    '--dim': dim,
    '--red': red,
    '--up': up,
    '--line': rgba(bone, 0.14),
    '--line-strong': rgba(bone, 0.30),
    '--line-mid': rgba(bone, 0.18),
    '--line-faint': rgba(bone, 0.08),
    '--grain': dark ? 0.05 : 0.035,
    '--shadow': dark ? '0 18px 50px rgba(0, 0, 0, 0.55)' : '0 18px 44px rgba(60, 52, 38, 0.16)',
    '--accent': red,
    // Measured, not assumed: the accent pill's label must clear 4.5:1 on whatever
    // red this page derives, exactly as `CustomPalette.kt` does on the phone.
    '--on-accent': bestInk(red, ['#ffffff', '#141413']),
    '--filled': filled,
    '--on-filled': onFilled,
    '--feature': feature,
    '--on-feature': onFeature,
    '--feature-up': featureUp,
    '--feature-down': featureDown,
    '--on-danger': bestInk(red, ['#ffffff', '#141413']),
    colorScheme: dark ? 'dark' : 'light',
  };
}

/** The exact set of variables [applyCustomTheme] sets — used to clear them. */
export const CUSTOM_THEME_KEYS = Object.keys(deriveCustomTheme('#101010', '#ffffff') || {}).filter((key) => key.startsWith('--'));

export function applyCustomTheme(backgroundHex, filledHex) {
  const derived = deriveCustomTheme(backgroundHex, filledHex);
  if (!derived) return null;
  const root = document.documentElement;
  for (const [key, value] of Object.entries(derived)) {
    if (key === 'colorScheme') root.style.colorScheme = `only ${value}`;
    else root.style.setProperty(key, String(value));
  }
  root.dataset.theme = 'custom';
  return derived;
}

/** Remove every inline variable the custom theme set, restoring the stylesheet presets. */
export function clearCustomTheme() {
  const root = document.documentElement;
  for (const key of CUSTOM_THEME_KEYS) root.style.removeProperty(key);
  root.style.removeProperty('color-scheme');
}
