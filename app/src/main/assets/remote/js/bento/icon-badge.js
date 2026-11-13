/**
 * The dossier's organic icon badges, shared by Bento and the Classic chart/UI.
 * The surrounding shape is decorative; the actual glyph stays the caller's
 * original 24-unit path, so chart tools and actions remain recognisable.
 */
const NS = 'http://www.w3.org/2000/svg';
const SCALLOP = 'M50 3c6 0 9 6 14 8s12-1 16 4 1 11 3 16 8 8 8 14-6 9-8 14 1 12-4 16-11 1-16 3-8 8-14 8-9-6-14-8-12 1-16-4-1-11-3-16-8-8-8-14 6-9 8-14-1-12 4-16 11-1 16-3 8-8 14-8z';

// Every ink/background pair has at least 4.5:1 contrast. Fixed colours keep the
// tiny pictograms legible even on a custom theme or a coloured action button.
const STYLES = [
  { shape: 'scallop', background: '#ffb648', ink: '#241206' },
  { shape: 'squircle', background: '#dbe6ff', ink: '#14224a' },
  { shape: 'flower', background: '#ffa783', ink: '#35150f' },
  { shape: 'cloud', background: '#e6d7ff', ink: '#321d5a' },
  { shape: 'rosette', background: '#6fe0b4', ink: '#10342b' },
];
const DANGER = new Set(['trash', 'delete', 'alert', 'warning', 'bug', 'stop', 'dossierRisk']);
const POSITIVE = new Set(['check', 'checkCircle', 'target', 'dossierTarget']);
const NAVIGATION = new Set(['menu', 'close', 'chevron', 'chevronLeft', 'chevronRight', 'chevronUp', 'chevronDown', 'back', 'clock', 'dossierTime']);
const ACTION = new Set(['plus', 'plusCircle', 'pencil', 'edit', 'copy', 'share', 'send', 'calendar', 'dossierDate']);

export function iconBadgeStyle(name) {
  if (DANGER.has(name)) return { shape: 'squircle', background: '#ffc1d6', ink: '#481a32' };
  if (POSITIVE.has(name)) return STYLES[4];
  if (NAVIGATION.has(name)) return STYLES[1];
  if (ACTION.has(name)) return STYLES[0];
  const hash = [...String(name)].reduce((sum, char) => sum + char.codePointAt(0), 0);
  return STYLES[hash % STYLES.length];
}

function node(tag, attrs = {}) {
  const element = document.createElementNS(NS, tag);
  Object.entries(attrs).forEach(([key, value]) => element.setAttribute(key, String(value)));
  return element;
}

/** The shape geometry is identical to the dossier view. */
export function appendBadgeShape(svg, shape, background) {
  const add = (tag, attrs) => {
    const element = node(tag, attrs);
    // Keep the silhouette independent of the surrounding control's tint.
    element.style.fill = background;
    element.setAttribute('class', 'b-icon-badge__shape');
    svg.appendChild(element);
  };
  const rect = (x, y, width, height, rx, transform) => add('rect', { x, y, width, height, rx, ...(transform ? { transform } : {}) });
  const circle = (cx, cy, r) => add('circle', { cx, cy, r });
  if (shape === 'scallop') add('path', { d: SCALLOP });
  else if (shape === 'squircle') rect(12, 12, 76, 76, 28, 'rotate(14 50 50)');
  else if (shape === 'flower') {
    circle(50, 50, 31);
    for (let i = 0; i < 8; i += 1) {
      const angle = i * Math.PI / 4;
      circle(50 + 33 * Math.cos(angle), 50 + 33 * Math.sin(angle), 16);
    }
  } else if (shape === 'cloud') {
    circle(30, 58, 22); circle(52, 42, 26); circle(74, 58, 20);
    rect(30, 56, 44, 24, 12);
  } else {
    rect(18, 18, 64, 64, 18);
    rect(18, 18, 64, 64, 18, 'rotate(45 50 50)');
  }
}

/** Keep the original glyph paths and action semantics; only their artwork changes. */
export function iconBadge(name, paths, size, filled = false, strokeWidth = 1.8) {
  const style = iconBadgeStyle(name);
  const svg = node('svg', { viewBox: '0 0 100 100', width: Math.round(size * 1.35), height: Math.round(size * 1.35),
    class: 'b-icon-badge', 'aria-hidden': 'true', 'data-icon': name, 'data-badge-shape': style.shape });
  svg.style.color = style.ink;
  svg.style.flexShrink = '0';
  appendBadgeShape(svg, style.shape, style.background);
  // Slightly larger glyph in small controls than in a 46px dossier tile.
  const glyph = node('g', { class: 'b-icon-badge__glyph', transform: 'translate(21 21) scale(2.4167)',
    fill: filled ? 'currentColor' : 'none', stroke: filled ? 'none' : 'currentColor',
    'stroke-width': strokeWidth, 'stroke-linecap': 'round', 'stroke-linejoin': 'round' });
  paths.forEach((d) => glyph.appendChild(node('path', { d })));
  svg.appendChild(glyph);
  return svg;
}
