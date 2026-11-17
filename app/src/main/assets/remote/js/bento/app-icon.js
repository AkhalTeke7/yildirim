/**
 * The Yildirim app icon, drawn from the approved app-icon sheet (screen 11).
 *
 * The sheet keeps the original's heavy rounded bolt and its offset shadow — so
 * the app still reads as Yildirim — and dresses it as a Bento badge: the kit's
 * scalloped flower, the lime, a soft lower edge. Variant A is the primary mark:
 * it is what the header lockup, the desktop rail and the favicons wear.
 *
 * Everything is one 512-unit vector, so the same four layers draw the 20 px
 * favicon and the 128 px launch tile without a second asset. The phone draws the
 * identical shapes in `BentoAppIcon` (`BentoDesign.kt`).
 */

const NS = 'http://www.w3.org/2000/svg';

/** The scalloped flower, in its own 100-unit box (the sheet's `#scal`). */
export const APP_ICON_SCALLOP = 'M50 3c6 0 9 6 14 8s12-1 16 4 1 11 3 16 8 8 8 14-6 9-8 14'
  + ' 1 12-4 16-11 1-16 3-8 8-14 8-9-6-14-8-12 1-16-4-1-11-3-16-8-8-8-14 6-9 8-14-1-12'
  + ' 4-16 11-1 16-3 8-8 14-8z';

/** The original's heavy rounded bolt, in the 512-unit box (the sheet's `#bolt`). */
export const APP_ICON_BOLT = 'M292 102 150 275H236L206 408 366 218H282z';

export const APP_ICON_TONES = {
  lime: '#c8f43c',
  limeDeep: '#7f9c14',
  ink: '#17210a',
  nightFrom: '#241c33',
  nightTo: '#0f0b16',
  nightScallop: '#221b30',
  rust: '#c2563a',
};

const el = (tag, attrs = {}) => {
  const node = document.createElementNS(NS, tag);
  Object.entries(attrs).forEach(([key, value]) => node.setAttribute(key, String(value)));
  return node;
};

const path = (d, fill, extra = {}) => el('path', { d, fill, ...extra });

/**
 * Variant A, the badge, at `size` pixels. `opts.class` lands on the `<svg>`, so a
 * layout can size or place it without touching the artwork. The mark is
 * decorative unless a caller names it: every place it is drawn sits beside the
 * word "Yildirim", and a screen reader should not hear the name twice.
 */
export function appIcon(size = 48, opts = {}) {
  const lime = opts.themeAware ? 'var(--accent)' : APP_ICON_TONES.lime;
  const limeDeep = opts.themeAware ? 'var(--accent-deep)' : APP_ICON_TONES.limeDeep;
  const ink = opts.themeAware ? 'var(--on-accent)' : APP_ICON_TONES.ink;
  const svg = el('svg', {
    viewBox: '0 0 512 512',
    width: size,
    height: size,
    class: `b-app-icon${opts.class ? ` ${opts.class}` : ''}`,
  });
  if (opts.label) {
    svg.setAttribute('role', 'img');
    svg.setAttribute('aria-label', opts.label);
  } else {
    svg.setAttribute('aria-hidden', 'true');
  }
  // The scallop is printed twice: its darker self six units lower makes the soft
  // lower edge; the lime copy sits three units up.
  const deep = el('g', { transform: 'translate(0 6) scale(5.12)' });
  deep.appendChild(path(APP_ICON_SCALLOP, limeDeep));
  const light = el('g', { transform: 'translate(0 -3) scale(5.12)' });
  light.appendChild(path(APP_ICON_SCALLOP, lime));
  // The bolt: the shadow is the same path at 26 %, offset the way the sheet's
  // "+16 / +18" notes it, and the main bolt sits up and to the left of it.
  const shadow = el('g', { transform: 'translate(8 -2)' });
  shadow.appendChild(path(APP_ICON_BOLT, ink, {
    'fill-opacity': '0.26',
    stroke: ink,
    'stroke-width': '24',
    'stroke-linejoin': 'round',
  }));
  const bolt = el('g', { transform: 'translate(-8 -20)' });
  bolt.appendChild(path(APP_ICON_BOLT, ink, {
    stroke: ink,
    'stroke-width': '24',
    'stroke-linejoin': 'round',
  }));
  svg.append(deep, light, shadow, bolt);
  return svg;
}
