/**
 * Bento's own drawings. The second UI does not borrow the classic icon set:
 * the flower/scallop mark is the kit's signature, and every line glyph here is
 * drawn on the same 24-unit grid so the stroke weight stays one value.
 */

import { iconBadge } from './icon-badge.js';

const NS = 'http://www.w3.org/2000/svg';

const PATHS = {
  menu: ['M4 7h16', 'M4 12h16', 'M4 17h16'],
  bolt: ['M13 3L5 14h6l-1 7 8-11h-6z'],
  bell: ['M12 3a6 6 0 0 0-6 6c0 5-2 6.5-2 6.5h16S18 14 18 9a6 6 0 0 0-6-6z', 'M10 20a2.2 2.2 0 0 0 4 0'],
  trend: ['M3 17l5-6 4 3 6-8', 'M17 6h4v4'],
  trendDown: ['M3 7l5 6 4-3 6 8', 'M17 18h4v-4'],
  circle: ['M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z'],
  chart: ['M4 20V9', 'M10 20V4', 'M16 20v-7', 'M22 20H2'],
  candles: ['M7 6v12', 'M7 8h3v6H7z', 'M14 4v12', 'M14 7h3v6h-3z'],
  calendar: ['M4 6h16v15H4z', 'M4 10h16', 'M8 3v4', 'M16 3v4'],
  dossierDate: ['M7.5 5h9a4 4 0 0 1 4 4v7.5a4 4 0 0 1-4 4h-9a4 4 0 0 1-4-4V9a4 4 0 0 1 4-4z', 'M8 3v4M16 3v4M3.5 10.5h17'],
  dossierTime: ['M12 3.5a8.5 8.5 0 1 0 0 17 8.5 8.5 0 0 0 0-17z', 'M12 7v5l3.2 2'],
  dossierEntry: ['M3 12h12M11 7l5 5-5 5M20 5v14'],
  dossierStop: ['M8.5 3h7L21 8.5v7L15.5 21h-7L3 15.5v-7z', 'M8 12h8'],
  dossierTarget: ['M12 3.5a8.5 8.5 0 1 0 0 17 8.5 8.5 0 0 0 0-17z', 'M12 8a4 4 0 1 0 0 8 4 4 0 0 0 0-8z', 'M12 11.5v1'],
  dossierRisk: ['M12 3.5 21.5 20h-19z', 'M12 10v4.5M12 17.4v.1'],
  dossierStrategy: ['M6 3.6a2.4 2.4 0 1 0 0 4.8 2.4 2.4 0 0 0 0-4.8z', 'M6 15.6a2.4 2.4 0 1 0 0 4.8 2.4 2.4 0 0 0 0-4.8z', 'M18 5.6a2.4 2.4 0 1 0 0 4.8 2.4 2.4 0 0 0 0-4.8z', 'M6 8.4v7.2M18 10.4c0 4.2-5.5 3.2-11 6'],
  dossierTag: ['M3.5 12.5V4.5h8l9 9-8 8z', 'M8 8v1'],
  dossierChart: ['M3 20h18M5 15l4-5 4 3 6-8'],
  dossierNote: ['M8.5 3.5h7a4 4 0 0 1 4 4v9a4 4 0 0 1-4 4h-7a4 4 0 0 1-4-4v-9a4 4 0 0 1 4-4z', 'M9 9h6M9 13h6M9 17h3'],
  sparkles: ['M12 2l2.6 6.4L21 11l-6.4 2.6L12 20l-2.6-6.4L3 11l6.4-2.6z', 'M19 18l.8 2.2L22 21l-2.2.8L19 24l-.8-2.2L16 21l2.2-.8z'],
  sliders: ['M4 8h9', 'M17 8h3', 'M4 16h4', 'M12 16h8', 'M15 5.5v5', 'M9 13.5v5'],
  home: ['M4 11l8-7 8 7', 'M6 10v10h12V10'],
  plus: ['M12 5v14', 'M5 12h14'],
  minus: ['M5 12h14'],
  close: ['M6 6l12 12', 'M18 6L6 18'],
  check: ['M4 12l6 6L20 6'],
  chevronLeft: ['M15 6l-6 6 6 6'],
  chevronRight: ['M9 6l6 6-6 6'],
  chevronDown: ['M6 9l6 6 6-6'],
  chevronUp: ['M6 15l6-6 6 6'],
  refresh: ['M20 12a8 8 0 1 1-2.6-5.9', 'M20 4v5h-5'],
  pencil: ['M4 20h4L20 8l-4-4L4 16z', 'M14 6l4 4'],
  trash: ['M3 6h18', 'M8 6V4h8v2', 'M6 6l1 14h10l1-14'],
  share: ['M12 15V3', 'M8 7l4-4 4 4', 'M5 14v6h14v-6'],
  eye: ['M2 12s3.6-6 10-6 10 6 10 6-3.6 6-10 6-10-6-10-6z', 'M12 9.5a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5z'],
  copy: ['M9 9h11v11H9z', 'M4 15V4h11'],
  send: ['M4 12l16-8-6 16-2.5-7.5z'],
  clock: ['M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z', 'M12 7v5l3 2'],
  search: ['M11 4a7 7 0 1 0 0 14 7 7 0 0 0 0-14z', 'M16 16l5 5'],
  key: ['M14 6a4 4 0 1 0 0 8 4 4 0 0 0 0-8', 'M11 13l-8 8M5 19l-2-2M8 16l-2-2'],
  book: ['M4 5h7v15H4z', 'M13 5h7v15h-7z'],
  news: ['M4 5h12v14.5H5.5A1.5 1.5 0 0 1 4 18z', 'M16 8.5h4v9a1.5 1.5 0 0 1-1.5 1.5H16', 'M7 9h6', 'M7 12h6'],
  inbox: ['M3 13l3-8h12l3 8', 'M3 13v6h18v-6', 'M3 13h5l1 3h6l1-3h5'],
  device: ['M4 5h11v11H4z', 'M18 8h2v9h-6v-2', 'M7 19h5'],
  image: ['M3 5h18v14H3z', 'M8.5 10.5v.01', 'M3.5 16.5l5-4.5 4 3.5 3.5-3 4.5 4'],
  code: ['M9 7l-5 5 5 5', 'M15 7l5 5-5 5'],
  activity: ['M2 12h5l3-8 4 16 3-8h5'],
  alert: ['M12 4l9 16H3z', 'M12 10v4', 'M12 17.5v.5'],
  lock: ['M5 10h14v11H5z', 'M8 10V7a4 4 0 0 1 8 0v3'],
  globe: ['M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18', 'M3 12h18', 'M12 3a15 15 0 0 1 0 18'],
  fullscreen: ['M9 4H4v5', 'M15 4h5v5', 'M15 20h5v-5', 'M9 20H4v-5'],
  undo: ['M8 5L3 10l5 5', 'M3 10h11a6 6 0 0 1 0 12h-3'],
  redo: ['M16 5l5 5-5 5', 'M21 10H10a6 6 0 0 0 0 12h3'],
  cursor: ['M5 3l14 8-6 2-2 6z'],
  arrowUpRight: ['M6 18L18 6', 'M9 6h9v9'],
  arrowUp: ['M12 19V5', 'M5 12l7-7 7 7'],
  arrowDown: ['M12 5v14', 'M5 12l7 7 7-7'],
  hline: ['M3 12h18', 'M7 9v6', 'M17 9v6'],
  rect: ['M4 6h16v12H4z'],
  line: ['M4 18L20 6'],
  text: ['M5 6h14', 'M12 6v13', 'M9 19h6'],
  levels: ['M4 7h16', 'M4 12h10', 'M4 17h16'],
  target: ['M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z', 'M12 8a4 4 0 1 0 0 8 4 4 0 0 0 0-8z', 'M12 11.5a.5.5 0 1 0 0 1 .5.5 0 0 0 0-1z'],
  moon: ['M20 15a8 8 0 0 1-11-11 8 5 0 1 0 11 11z'],
  sun: ['M12 8a4 4 0 1 0 0 8 4 4 0 0 0 0-8', 'M12 2v2M12 20v2M2 12h2M20 12h2M5 5l2 2M17 17l2 2M5 19l2-2M17 7l2-2'],
  brush: ['M14 4l6 6-8 8-6-6z', 'M6 12c-6 0 0 10-5 9 6 2 10-2 7-5'],
  palette: ['M12 3a9 9 0 0 0 0 18h1.5a2 2 0 0 0 0-4H12a2 2 0 0 1 0-4h6a3 3 0 0 0 3-3 7 7 0 0 0-9-7z', 'M7 9v.01M9.5 6.5v.01M14 6.5v.01'],
  layers: ['M12 3l9 5-9 5-9-5z', 'M3 13l9 5 9-5', 'M3 17l9 5 9-5'],
  info: ['M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z', 'M12 11v6', 'M12 7.5v.5'],
  phone: ['M7 3h10v18H7z', 'M10 18h4'],
  telegram: ['M4 12l16-8-6 16-2.5-7.5z'],
  bale: ['M4 12h16', 'M8 7l-4 5 4 5', 'M16 7l4 5-4 5'],
  bug: ['M12 9.5a3.5 4 0 0 1 3.5 4v3a3.5 4 0 0 1-7 0v-3a3.5 4 0 0 1 3.5-4z', 'M12 9.5V7', 'M9.6 6.2L8 3.8', 'M14.4 6.2L16 3.8', 'M8.5 12.5H5', 'M19 12.5h-3.5'],
  star: ['M12 3l2.6 5.5 6 .8-4.4 4.2 1.1 6-5.3-2.9-5.3 2.9 1.1-6L3.4 9.3l6-.8z'],
  pin: ['M12 21v-7', 'M8 3h8l-1 6 3 3H6l3-3z'],
  more: ['M6 12h.01', 'M12 12h.01', 'M18 12h.01'],
  download: ['M12 3v12', 'M7 11l5 5 5-5', 'M4 21h16'],
  upload: ['M12 17V3', 'M7 8l5-5 5 5', 'M4 21h16'],
  help: ['M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z', 'M9.5 9a2.5 2.5 0 0 1 5 0c0 2-2.5 2.5-2.5 4', 'M12 17v.1'],
  link: ['M10 14a4 4 0 0 0 5.7 0l2.3-2.3a4 4 0 0 0-5.7-5.7L11 7.3', 'M14 10a4 4 0 0 0-5.7 0L6 12.3a4 4 0 0 0 5.7 5.7l1.2-1.2'],
  linkOff: ['M4 4l16 16', 'M10 14a4 4 0 0 0 5.7 0', 'M14 10a4 4 0 0 0-5.7 0L6 12.3a4 4 0 0 0 5.7 5.7l1.2-1.2', 'M13 5a4 4 0 0 1 5.7 5.7l-1.2 1.2'],
  lockOpen: ['M5 10h14v11H5z', 'M8 10V7a4 4 0 0 1 7-2.6'],
  memory: ['M6 6h12v12H6z', 'M9 9h6v6H9z', 'M9 3v3M15 3v3M9 18v3M15 18v3M3 9h3M3 15h3M18 9h3M18 15h3'],
  moreVertical: ['M12 6v.01', 'M12 12v.01', 'M12 18v.01'],
  droplet: ['M12 3C9 7 6 10 6 14a6 6 0 0 0 12 0c0-4-3-7-6-11z'],
  swapHorizontal: ['M4 8h15', 'M16 5l3 3-3 3', 'M20 16H5', 'M8 13l-3 3 3 3'],
  eyeOff: ['M3 3l18 18', 'M10 6.2A12 12 0 0 1 12 6c6.4 0 10 6 10 6a16 16 0 0 1-3 3.3', 'M6 7.5A16 16 0 0 0 2 12s3.6 6 10 6c1.4 0 2.7-.3 3.8-.7'],
  filter: ['M4 6h16', 'M7 12h10', 'M10 18h4'],
  grid: ['M4 5h16v14H4z', 'M4 12h16', 'M12 5v14'],
  play: ['M7 4l13 8-13 8z'],
  pause: ['M8 5v14', 'M16 5v14'],
  back: ['M11 5L4 12l7 7', 'M4 12h14'],
  wifi: ['M3 9a14 14 0 0 1 18 0', 'M6.5 12.5a9 9 0 0 1 11 0', 'M10 16a4 4 0 0 1 4 0', 'M12 19.5v.01'],
  checkCircle: ['M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z', 'M8 12l3 3 5-6'],
  plusCircle: ['M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z', 'M12 8v8', 'M8 12h8'],
  database: ['M12 3c5 0 9 1.6 9 3.5S17 10 12 10 3 8.4 3 6.5 7 3 12 3z', 'M3 6.5v11C3 19.4 7 21 12 21s9-1.6 9-3.5v-11'],
};

const FILLED = new Set(['bolt', 'play', 'star', 'pause']);

/** An organic dossier badge around the original 24-unit glyph.
 * `bare` is only for a glyph already inside its own dossier/flower badge. */
export function icon(name, size = 18, { bare = false } = {}) {
  const paths = PATHS[name] || PATHS.info;
  if (!bare) return iconBadge(name, paths, size, FILLED.has(name));
  const svg = document.createElementNS(NS, 'svg');
  svg.setAttribute('viewBox', '0 0 24 24');
  svg.setAttribute('width', String(size));
  svg.setAttribute('height', String(size));
  svg.setAttribute('fill', FILLED.has(name) ? 'currentColor' : 'none');
  svg.setAttribute('stroke', FILLED.has(name) ? 'none' : 'currentColor');
  svg.setAttribute('stroke-width', '1.8');
  svg.setAttribute('stroke-linecap', 'round');
  svg.setAttribute('stroke-linejoin', 'round');
  svg.setAttribute('aria-hidden', 'true');
  paths.forEach((d) => {
    const path = document.createElementNS(NS, 'path');
    path.setAttribute('d', d);
    svg.appendChild(path);
  });
  return svg;
}

/**
 * The scalloped flower. A smooth polar wave, not a polygon: nine soft lobes,
 * the same mark that carries the bolt on the brand, the instrument letters on
 * the market cards and the icons on the settings tiles.
 */
function flowerD(lobes = 9, inner = 38, outer = 49, steps = 144) {
  const points = [];
  for (let i = 0; i <= steps; i += 1) {
    const angle = (i / steps) * Math.PI * 2 - Math.PI / 2;
    const radius = (inner + outer) / 2 + ((outer - inner) / 2) * Math.cos(lobes * angle);
    points.push(`${(50 + radius * Math.cos(angle)).toFixed(2)},${(50 + radius * Math.sin(angle)).toFixed(2)}`);
  }
  return `M${points.join('L')}Z`;
}

const FLOWER_PATH = flowerD();

/**
 * @param {{glyph?: string, glyphIcon?: string, color?: string, glyphColor?: string,
 *          size?: number, class?: string, lobes?: number}} opts
 */
export function flower(opts = {}) {
  const size = opts.size || 48;
  const svg = document.createElementNS(NS, 'svg');
  svg.setAttribute('viewBox', '0 0 100 100');
  svg.setAttribute('width', String(size));
  svg.setAttribute('height', String(size));
  svg.setAttribute('aria-hidden', 'true');
  svg.setAttribute('class', `b-flower${opts.class ? ` ${opts.class}` : ''}`);
  if (opts.color) svg.style.color = opts.color;

  const shape = document.createElementNS(NS, 'path');
  shape.setAttribute('d', opts.lobes ? flowerD(opts.lobes) : FLOWER_PATH);
  shape.setAttribute('fill', 'currentColor');
  svg.appendChild(shape);

  const ink = opts.glyphColor || '#0b0a10';
  if (opts.glyph) {
    const text = document.createElementNS(NS, 'text');
    text.setAttribute('x', '50');
    text.setAttribute('y', '52');
    text.setAttribute('text-anchor', 'middle');
    text.setAttribute('dominant-baseline', 'central');
    text.setAttribute('font-family', 'Space Grotesk, Inter, sans-serif');
    text.setAttribute('font-weight', '700');
    text.setAttribute('font-size', String(opts.glyph.length > 2 ? 24 : 32));
    text.setAttribute('fill', ink);
    text.textContent = opts.glyph;
    svg.appendChild(text);
  } else if (opts.glyphIcon) {
    const group = document.createElementNS(NS, 'g');
    group.setAttribute('transform', 'translate(38, 38)');
    group.setAttribute('fill', 'none');
    group.setAttribute('stroke', ink);
    group.setAttribute('stroke-width', '1.9');
    group.setAttribute('stroke-linecap', 'round');
    group.setAttribute('stroke-linejoin', 'round');
    (PATHS[opts.glyphIcon] || PATHS.bolt).forEach((d) => {
      const path = document.createElementNS(NS, 'path');
      path.setAttribute('d', d);
      group.appendChild(path);
    });
    svg.appendChild(group);
  }
  return svg;
}

export const ICON_NAMES = Object.keys(PATHS);
