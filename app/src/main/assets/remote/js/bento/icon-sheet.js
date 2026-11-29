/**
 * The approved Bento icon sheet — sixteen silhouettes and sixty-nine glyphs.
 *
 * The artwork starts with the kit's icon-set sheet: sixteen badge silhouettes
 * and two-tone 24-unit glyphs. Key outlines are reinforced for legibility, with
 * a 28 % fill under the strokes and the odd solid dot for an eye. Nothing here
 * is a photograph or a scaled bitmap: the vectors stay sharp at any size.
 *
 * `shape` and `tone` are the pair the sheet prints beside each icon — no two
 * icons share the same pair. The tones are the six soft tints; the ink on a
 * tint is always the sheet's deep ink, so a glyph never sinks into its badge.
 *
 * Keep in sync with `icon-sheet` data in
 * `app/src/main/java/com/pricealert/dossier/ui/bento/BentoIconSheet.kt`.
 */

/** The sixteen silhouettes, in the sheet's own order (its `sh0`…`sh15`). */
export const SHEET_SHAPES = [
  'flower', 'blob', 'squircle', 'cloud', 'circle', 'diamond', 'hex', 'rosette',
  'bloom', 'leaf', 'pill', 'octagon', 'shield', 'quarter', 'sun', 'cross',
];

/**
 * One silhouette as primitives in the sheet's 100-unit box.
 *
 *   dot  — a circle (cx, cy, r); the kit's whole vocabulary of lobes
 *   box  — a rounded square (x, y, w, h, rx) with an optional rotation in degrees
 *   ink  — a closed path, stroked with [stroke] when that is non-zero (the
 *          hexagon, octagon and shield are a fill plus a fat round-joined line,
 *          exactly as the sheet draws them)
 */
export const SHAPE_PARTS = {
  flower: [['dot', 50, 50, 31], ['dot', 83, 50, 16], ['dot', 73.3, 73.3, 16], ['dot', 50, 83, 16], ['dot', 26.7, 73.3, 16], ['dot', 17, 50, 16], ['dot', 26.7, 26.7, 16], ['dot', 50, 17, 16], ['dot', 73.3, 26.7, 16]],
  blob: [['ink', 'M50 3c6 0 9 6 14 8s12-1 16 4 1 11 3 16 8 8 8 14-6 9-8 14 1 12-4 16-11 1-16 3-8 8-14 8-9-6-14-8-12 1-16-4-1-11-3-16-8-8-8-14 6-9 8-14-1-12 4-16 11-1 16-3 8-8 14-8z', 0]],
  squircle: [['box', 10, 10, 80, 80, 28, 14]],
  cloud: [['dot', 28, 62, 20], ['dot', 50, 44, 25], ['dot', 73, 62, 19], ['box', 28, 54, 45, 28, 0, 0]],
  circle: [['dot', 50, 50, 46]],
  diamond: [['box', 14, 14, 72, 72, 22, 0], ['box', 14, 14, 72, 72, 22, 45]],
  hex: [['ink', 'M50 12 82 31V69L50 88 18 69V31z', 12]],
  rosette: [['dot', 50, 50, 27], ['dot', 79, 50, 18], ['dot', 64.5, 75.1, 18], ['dot', 35.5, 75.1, 18], ['dot', 21, 50, 18], ['dot', 35.5, 24.9, 18], ['dot', 64.5, 24.9, 18]],
  bloom: [['dot', 50, 50, 28], ['dot', 50, 26, 25], ['dot', 74, 50, 25], ['dot', 50, 74, 25], ['dot', 26, 50, 25]],
  leaf: [['ink', 'M52 6C70 4 92 16 94 38c2 20-8 28-8 42 0 10-12 16-26 14C42 92 34 98 20 88 4 76 8 60 8 46 8 24 30 8 52 6z', 0]],
  pill: [['box', 8, 22, 84, 56, 28, -18]],
  octagon: [['ink', 'M34 10h32l24 24v32L66 90H34L10 66V34z', 8]],
  shield: [['ink', 'M50 8 86 20v28c0 22-15 35-36 44C29 83 14 70 14 48V20z', 6]],
  quarter: [['ink', 'M8 8h42a42 42 0 0 1 42 42v42H50A42 42 0 0 1 8 50z', 0]],
  sun: [['dot', 50, 50, 36], ['dot', 89, 50, 10], ['dot', 81.6, 72.9, 10], ['dot', 62.1, 87.1, 10], ['dot', 37.9, 87.1, 10], ['dot', 18.4, 72.9, 10], ['dot', 11, 50, 10], ['dot', 18.4, 27.1, 10], ['dot', 37.9, 12.9, 10], ['dot', 62.1, 12.9, 10], ['dot', 81.6, 27.1, 10]],
  cross: [['box', 34, 6, 32, 88, 16, 0], ['box', 6, 34, 88, 32, 16, 0], ['dot', 50, 50, 30]],
};

/** The six soft tints, and the one ink every tinted glyph takes. */
export const SHEET_TONES = ['pe', 'am', 'mi', 'la', 'sk', 'ro'];
export const TONE_INK = '#1b1426';

/**
 * The sheet's glyphs. `stroke` paths are drawn at the sheet's one weight
 * (2.2), `fill` is the 28 % backing tone and `solid` is ink at full strength.
 */
export const SHEET = {
  ai: {
    shape: 'cloud', tone: 'mi',
    stroke: ['M18 16v5M15.5 18.5h5'], widths: [1.9],
    fill: ['M11 3c.6 4 2 5.4 6 6-4 .6-5.4 2-6 6-.6-4-2-5.4-6-6 4-.6 5.4-2 6-6z'],
    solid: ['M17.8 4.8a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0z'],
  },
  analyze: {
    shape: 'leaf', tone: 'pe',
    stroke: ['M3 12h4l3-8 4 16 3-8h4'], widths: [2.2],
    fill: ['M3 12h4l3-8 4 16 3-8h4V21H3z'],
    solid: ['M8.5 4a1.5 1.5 0 1 0 3 0a1.5 1.5 0 1 0 -3 0z'],
  },
  back: {
    shape: 'rosette', tone: 'pe',
    stroke: ['m17.5 5.5-7 6.5 7 6.5M6.5 8v8'], widths: [2.2],
    fill: ['M17.5 5.5v13l-7-6.5z'],
  },
  bell: {
    shape: 'blob', tone: 'am',
    stroke: ['M12 3.6c-3.3 0-5.5 2.4-5.5 5.7v3.1c0 1.2-.5 2.3-1.4 3.2L4 16.7h16l-1.1-1.1c-.9-.9-1.4-2-1.4-3.2V9.3c0-3.3-2.2-5.7-5.5-5.7z', 'M12 2v1.6', 'M9 9.6a3.1 3.1 0 0 1 2-2.4', 'M2.8 9.2c.3-1.8 1-3.2 2-4.2M21.2 9.2c-.3-1.8-1-3.2-2-4.2'], widths: [2, 2.2, 1.6, 1.8],
    fill: ['M12 3.6c-3.3 0-5.5 2.4-5.5 5.7v3.1c0 1.2-.5 2.3-1.4 3.2L4 16.7h16l-1.1-1.1c-.9-.9-1.4-2-1.4-3.2V9.3c0-3.3-2.2-5.7-5.5-5.7z'],
    solid: ['M10.3 19.8a1.7 1.7 0 1 0 3.4 0a1.7 1.7 0 1 0 -3.4 0z'],
  },
  bolt: {
    shape: 'squircle', tone: 'pe',
    fill: ['M13 3 6 13.5h5L10 21l8-11h-5z'],
    solid: ['M3.5 6.5a1 1 0 1 0 2 0a1 1 0 1 0 -2 0z', 'M18.5 17.5a1 1 0 1 0 2 0a1 1 0 1 0 -2 0z'],
  },
  cal: {
    shape: 'sun', tone: 'la',
    stroke: ['M4 10.5h16M8.5 3.5v3.5M15.5 3.5v3.5'], widths: [2.2],
    fill: ['M7.5 5.5h9a3.5 3.5 0 0 1 3.5 3.5v7.5a3.5 3.5 0 0 1 -3.5 3.5h-9a3.5 3.5 0 0 1 -3.5 -3.5v-7.5a3.5 3.5 0 0 1 3.5 -3.5z'],
    solid: ['M7.3 14.5a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0z', 'M10.8 14.5a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0z', 'M14.3 14.5a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0z', 'M7.3 17.2a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0z'],
  },
  check: {
    shape: 'flower', tone: 'mi',
    stroke: ['m7.5 11.6 1.3 1.3 2.2-2.4M13 12h4M7.5 16.6l1.3 1.3 2.2-2.4M13 17h4'], widths: [1.9],
    fill: ['M8 5H6a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V7a2 2 0 0 0-2-2h-2', 'M9.6 3h4.8a1.6 1.6 0 0 1 1.6 1.6v0.8a1.6 1.6 0 0 1 -1.6 1.6h-4.8a1.6 1.6 0 0 1 -1.6 -1.6v-0.8a1.6 1.6 0 0 1 1.6 -1.6z'],
  },
  chevd: {
    shape: 'diamond', tone: 'sk',
    stroke: ['m5.5 6.5 6.5 7 6.5-7M8.5 18h7'], widths: [2.2],
    fill: ['M5.5 6.5h13L12 13.5z'],
  },
  chevr: {
    shape: 'hex', tone: 'la',
    stroke: ['m6.5 5.5 7 6.5-7 6.5M17.5 8v8'], widths: [2.2],
    fill: ['M6.5 5.5v13l7-6.5z'],
  },
  clock: {
    shape: 'squircle', tone: 'sk',
    stroke: ['M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0z', 'M12 7v5.3l3.3 2'], widths: [2.2, 2.2],
    fill: ['M12 3a9 9 0 0 1 0 18z'],
  },
  close: {
    shape: 'bloom', tone: 'ro',
    stroke: ['m8.8 8.8 6.4 6.4M15.2 8.8l-6.4 6.4'], widths: [2.2],
    fill: ['M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0z'],
  },
  copy: {
    shape: 'pill', tone: 'am',
    stroke: ['M5.5 15V6.5A2.5 2.5 0 0 1 8 4h8.5', 'M12.5 14h5M12.5 17h3'], widths: [2.2, 1.8],
    fill: ['M12 9h5.5a3 3 0 0 1 3 3v5.5a3 3 0 0 1 -3 3h-5.5a3 3 0 0 1 -3 -3v-5.5a3 3 0 0 1 3 -3z'],
  },
  cursor: {
    shape: 'sun', tone: 'am',
    stroke: ['M16.2 20.3a4.6 4.6 0 0 0 4.1-4.1'], widths: [1.8],
    fill: ['M5 3.5l13.5 6.2-5.6 1.9-2 5.9z'],
  },
  db: {
    shape: 'bloom', tone: 'sk',
    stroke: ['M5 12c0 1.7 3.1 3 7 3s7-1.3 7-3'], widths: [2.2],
    fill: ['M5 6v12c0 1.7 3.1 3 7 3s7-1.3 7-3V6', 'M5 6a7 3 0 1 0 14 0a7 3 0 1 0 -14 0z'],
    solid: ['M15 18a1 1 0 1 0 2 0a1 1 0 1 0 -2 0z'],
  },
  desktop: {
    shape: 'quarter', tone: 'mi',
    stroke: ['M5.5 4.5h13A2.5 2.5 0 0 1 21 7v7a2.5 2.5 0 0 1-2.5 2.5h-13A2.5 2.5 0 0 1 3 14V7a2.5 2.5 0 0 1 2.5-2.5z', 'M3 13h18', 'M12 16.5V20M8.5 20h7'], widths: [2, 1.6, 2],
    fill: ['M5.5 4.5h13A2.5 2.5 0 0 1 21 7v7a2.5 2.5 0 0 1-2.5 2.5h-13A2.5 2.5 0 0 1 3 14V7a2.5 2.5 0 0 1 2.5-2.5z'],
  },
  edit: {
    shape: 'blob', tone: 'sk',
    stroke: ['m13.5 7.1 3.4 3.4M12.5 20.2h7'], widths: [2.2],
    fill: ['m4.5 19.5.9-4.3L16 4.6 19.4 8 8.8 18.6z'],
  },
  entry: {
    shape: 'squircle', tone: 'mi',
    stroke: ['M4 12h9M9.5 8.5 13 12l-3.5 3.5'], widths: [2.2],
    fill: ['M18 5h0a2 2 0 0 1 2 2v10a2 2 0 0 1 -2 2h-0a2 2 0 0 1 -2 -2v-10a2 2 0 0 1 2 -2z'],
  },
  eraser: {
    shape: 'pill', tone: 'ro',
    stroke: ['m9.5 10.5 5 5M12 21h8'], widths: [2.2],
    fill: ['M5 15 14 6l5 5-7 7H8z'],
  },
  exit: {
    shape: 'shield', tone: 'ro',
    stroke: ['M14.5 8l4 4-4 4M18.5 12H9.5'], widths: [2.2],
    fill: ['M10 4H6.5a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2H10'],
  },
  expand: {
    shape: 'octagon', tone: 'sk',
    stroke: ['M4 9V4h5M20 9V4h-5M4 15v5h5M20 15v5h-5'], widths: [2.2],
    fill: ['M9.5 7h5a2.5 2.5 0 0 1 2.5 2.5v5a2.5 2.5 0 0 1 -2.5 2.5h-5a2.5 2.5 0 0 1 -2.5 -2.5v-5a2.5 2.5 0 0 1 2.5 -2.5z'],
  },
  eye: {
    shape: 'quarter', tone: 'pe',
    stroke: ['M8.6 12a3.4 3.4 0 1 0 6.8 0a3.4 3.4 0 1 0 -6.8 0z'], widths: [2.2],
    fill: ['M2 12s3.6-7 10-7 10 7 10 7-3.6 7-10 7S2 12 2 12z'],
    solid: ['M10.7 12a1.3 1.3 0 1 0 2.6 0a1.3 1.3 0 1 0 -2.6 0z'],
  },
  fx: {
    shape: 'leaf', tone: 'am',
    stroke: ['M4 3.5V20.5H20.5', 'M7 15c1.6-5.2 3.2-6.2 4.8-3.2s3 2.8 5.9-4.8', 'M7 18c4-.4 7-2.8 10.7-7.5'], widths: [2.2, 2.2, 1.9],
    fill: ['M15.4 7a2.3 2.3 0 1 0 4.6 0a2.3 2.3 0 1 0 -4.6 0z'],
  },
  globe: {
    shape: 'rosette', tone: 'sk',
    stroke: ['M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0z', 'M4.2 9.3h15.6M4.2 14.7h15.6', 'M12 3.5c2.4 2.3 3.5 5.2 3.5 8.5s-1.1 6.2-3.5 8.5c-2.4-2.3-3.5-5.2-3.5-8.5s1.1-6.2 3.5-8.5z'], widths: [2.1, 1.8, 2],
    fill: ['M12 3.5a8.5 8.5 0 0 1 0 17c-2.4-2.3-3.5-5.2-3.5-8.5s1.1-6.2 3.5-8.5z'],
  },
  history: {
    shape: 'cross', tone: 'sk',
    stroke: ['M3 12a9 9 0 1 0 3-6.7L3 8M3 3v5h5M12 8v4l3 2'], widths: [2.2],
    fill: ['M4 12a8 8 0 1 0 16 0a8 8 0 1 0 -16 0z'],
    solid: ['M10.8 12a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0z'],
  },
  image: {
    shape: 'octagon', tone: 'pe',
    stroke: ['M7 4.5h10a3.5 3.5 0 0 1 3.5 3.5v8a3.5 3.5 0 0 1 -3.5 3.5h-10a3.5 3.5 0 0 1 -3.5 -3.5v-8a3.5 3.5 0 0 1 3.5 -3.5z', 'm3.8 17 5-4 3.4 2.8L15.5 12l4.7 4.5'], widths: [2, 2.2],
    fill: ['M7 4.5h10a3.5 3.5 0 0 1 3.5 3.5v8a3.5 3.5 0 0 1 -3.5 3.5h-10a3.5 3.5 0 0 1 -3.5 -3.5v-8a3.5 3.5 0 0 1 3.5 -3.5z'],
    solid: ['M7.3 9.8a1.7 1.7 0 1 0 3.4 0a1.7 1.7 0 1 0 -3.4 0z'],
  },
  inbox: {
    shape: 'rosette', tone: 'mi',
    stroke: ['M4 13.5h5l1 2.5h4l1-2.5h5', 'M12 7v4.5M9.8 9.6l2.2 2.2 2.2-2.2'], widths: [2.2, 1.9],
    fill: ['M4 13.5 6.4 5.5h11.2L20 13.5V19a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1z'],
  },
  journal: {
    shape: 'diamond', tone: 'pe',
    stroke: ['M9 15h6'], widths: [1.9],
    fill: ['M5 4h10a4 4 0 0 1 4 4v12H9a4 4 0 0 1-4-4z'],
    solid: ['M14.5 4v6.5l-1.75-1.4L11 10.5V4z'],
  },
  layout: {
    shape: 'blob', tone: 'la',
    stroke: ['M7.5 4h9a3.5 3.5 0 0 1 3.5 3.5v9a3.5 3.5 0 0 1 -3.5 3.5h-9a3.5 3.5 0 0 1 -3.5 -3.5v-9a3.5 3.5 0 0 1 3.5 -3.5z', 'M10 4v16M10 11.5h10'], widths: [2.2, 2.2],
    fill: ['M10 4H7.5A3.5 3.5 0 0 0 4 7.5v9A3.5 3.5 0 0 0 7.5 20H10z'],
  },
  lines: {
    shape: 'hex', tone: 'mi',
    stroke: ['M14.5 4v4.5H19', 'M8.5 12.5h7M8.5 16h4.5'], widths: [2.2, 1.9],
    fill: ['M5 4h9.5L19 8.5V20H5z'],
  },
  live: {
    shape: 'circle', tone: 'mi',
    stroke: ['M7.6 7.6a6.2 6.2 0 0 0 0 8.8M16.4 7.6a6.2 6.2 0 0 1 0 8.8M4.6 4.8a10.4 10.4 0 0 0 0 14.4M19.4 4.8a10.4 10.4 0 0 1 0 14.4'], widths: [2.2],
    fill: ['M6.8 12a5.2 5.2 0 1 0 10.4 0a5.2 5.2 0 1 0 -10.4 0z'],
    solid: ['M9.7 12a2.3 2.3 0 1 0 4.6 0a2.3 2.3 0 1 0 -4.6 0z'],
  },
  long: {
    shape: 'sun', tone: 'mi',
    stroke: ['M3 17l6-6 4 4 8-8M15 7h6v6'], widths: [2.2],
    fill: ['M3 17l6-6 4 4 8-8V21H3z'],
  },
  markets: {
    shape: 'circle', tone: 'sk',
    stroke: ['M4 4v16h16', 'M8 6v10M13 4v13M18 8v9'], widths: [1.8, 1.7],
    fill: ['M6.5 9h3v5h-3z', 'M11.5 7h3v7h-3z', 'M16.5 10h3v4h-3z'],
    solid: ['M6.5 9h3v5h-3z', 'M16.5 10h3v4h-3z'],
  },
  settings: {
    shape: 'circle', tone: 'la',
    stroke: ['M12 3v2M12 19v2M3 12h2M19 12h2M5.6 5.6l1.4 1.4M17 17l1.4 1.4M18.4 5.6L17 7M7 17l-1.4 1.4',
      'M6.5 12a5.5 5.5 0 1 0 11 0a5.5 5.5 0 0 0 -11 0z'], widths: [2, 1.8],
    solid: ['M10.5 12a1.5 1.5 0 1 0 3 0a1.5 1.5 0 0 0 -3 0z'],
  },
  menu: {
    shape: 'flower', tone: 'sk',
    stroke: ['M4 6.5h16M4 12h10M4 17.5h14'], widths: [2.2],
    fill: ['M5.5 9.5h9a2.5 2.5 0 0 1 2.5 2.5v0a2.5 2.5 0 0 1 -2.5 2.5h-9a2.5 2.5 0 0 1 -2.5 -2.5v-0a2.5 2.5 0 0 1 2.5 -2.5z'],
    solid: ['M17.4 12a1.6 1.6 0 1 0 3.2 0a1.6 1.6 0 1 0 -3.2 0z'],
  },
  minus: {
    shape: 'circle', tone: 'ro',
    stroke: ['M8.5 12h7'], widths: [2.2],
    fill: ['M10 4h4a6 6 0 0 1 6 6v4a6 6 0 0 1 -6 6h-4a6 6 0 0 1 -6 -6v-4a6 6 0 0 1 6 -6z'],
  },
  moon: {
    shape: 'cloud', tone: 'la',
    fill: ['M20 14.5A8 8 0 0 1 9.5 4 8 8 0 1 0 20 14.5z'],
    solid: ['M16.3 5.5a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0z', 'M19.5 9a0.8 0.8 0 1 0 1.6 0a0.8 0.8 0 1 0 -1.6 0z'],
  },
  news: {
    shape: 'hex', tone: 'am',
    stroke: ['M14.5 8.5h2.5M14.5 12h2.5M7 15.8h10'], widths: [1.9],
    fill: ['M6.5 4.5h11a3 3 0 0 1 3 3v9a3 3 0 0 1 -3 3h-11a3 3 0 0 1 -3 -3v-9a3 3 0 0 1 3 -3z', 'M8 8h3a1 1 0 0 1 1 1v2.5a1 1 0 0 1 -1 1h-3a1 1 0 0 1 -1 -1v-2.5a1 1 0 0 1 1 -1z'],
  },
  note: {
    shape: 'pill', tone: 'mi',
    stroke: ['M14.5 4v4.5H19', 'M8.5 12.5h7M8.5 16h4.5'], widths: [2.2, 1.9],
    fill: ['M5 4h9.5L19 8.5V20H5z'],
  },
  pen: {
    shape: 'cloud', tone: 'sk',
    stroke: ['m12.2 6.8 5 5'], widths: [2.2],
    fill: ['M4.5 19h9a1.5 1.5 0 0 1 1.5 1.5v0a1.5 1.5 0 0 1 -1.5 1.5h-9a1.5 1.5 0 0 1 -1.5 -1.5v-0a1.5 1.5 0 0 1 1.5 -1.5z', 'm14 5 5 5-8 8H6v-5z'],
  },
  plus: {
    shape: 'leaf', tone: 'mi',
    stroke: ['M12 8.5v7M8.5 12h7'], widths: [2.2],
    fill: ['M10 4h4a6 6 0 0 1 6 6v4a6 6 0 0 1 -6 6h-4a6 6 0 0 1 -6 -6v-4a6 6 0 0 1 6 -6z'],
  },
  posdown: {
    shape: 'blob', tone: 'ro',
    stroke: ['M8 4h8a4 4 0 0 1 4 4v8a4 4 0 0 1 -4 4h-8a4 4 0 0 1 -4 -4v-8a4 4 0 0 1 4 -4z', 'M4 10h16', 'M12 12.2V17M9.7 14.8l2.3 2.3 2.3-2.3', 'M9 6.7h6'], widths: [2.2, 2.2, 1.9, 1.9],
    fill: ['M4 10v6a4 4 0 0 0 4 4h8a4 4 0 0 0 4-4v-6z'],
    solid: ['M10.6 10a1.4 1.4 0 1 0 2.8 0a1.4 1.4 0 1 0 -2.8 0z'],
  },
  posup: {
    shape: 'blob', tone: 'mi',
    stroke: ['M8 4h8a4 4 0 0 1 4 4v8a4 4 0 0 1 -4 4h-8a4 4 0 0 1 -4 -4v-8a4 4 0 0 1 4 -4z', 'M4 14h16', 'M12 11.8V7M9.7 9.2 12 6.9l2.3 2.3', 'M9 17.3h6'], widths: [2.2, 2.2, 1.9, 1.9],
    fill: ['M4 14V8a4 4 0 0 1 4-4h8a4 4 0 0 1 4 4v6z'],
    solid: ['M10.6 14a1.4 1.4 0 1 0 2.8 0a1.4 1.4 0 1 0 -2.8 0z'],
  },
  ray: {
    shape: 'rosette', tone: 'la',
    stroke: ['M6.8 17.2 19.5 4.5M13.5 4.5h6v6'], widths: [2.2],
    fill: ['M2.8 19a2.2 2.2 0 1 0 4.4 0a2.2 2.2 0 1 0 -4.4 0z'],
  },
  rect: {
    shape: 'cross', tone: 'am',
    fill: ['M7 6.5h10a2.5 2.5 0 0 1 2.5 2.5v6a2.5 2.5 0 0 1 -2.5 2.5h-10a2.5 2.5 0 0 1 -2.5 -2.5v-6a2.5 2.5 0 0 1 2.5 -2.5z'],
    solid: ['M2.9 6.5a1.6 1.6 0 1 0 3.2 0a1.6 1.6 0 1 0 -3.2 0z', 'M17.9 6.5a1.6 1.6 0 1 0 3.2 0a1.6 1.6 0 1 0 -3.2 0z', 'M2.9 17.5a1.6 1.6 0 1 0 3.2 0a1.6 1.6 0 1 0 -3.2 0z', 'M17.9 17.5a1.6 1.6 0 1 0 3.2 0a1.6 1.6 0 1 0 -3.2 0z'],
  },
  redo: {
    shape: 'quarter', tone: 'sk',
    stroke: ['m15 14 5-5-5-5M20 9H10a6 6 0 0 0 0 12h3'], widths: [2.2],
    fill: ['M4.9 15a5.6 5.6 0 1 0 11.2 0a5.6 5.6 0 1 0 -11.2 0z'],
  },
  replay: {
    shape: 'diamond', tone: 'mi',
    stroke: ['M4 20h16'], widths: [2.2],
    fill: ['M11 4.5 4 10l7 5.5zM20 4.5 13 10l7 5.5z'],
    solid: ['M12.3 20a1.7 1.7 0 1 0 3.4 0a1.7 1.7 0 1 0 -3.4 0z'],
  },
  ring: {
    shape: 'shield', tone: 'pe',
    stroke: ['M10 3.5h4a3 3 0 0 1 3 3v11a3 3 0 0 1-3 3h-4a3 3 0 0 1-3-3v-11a3 3 0 0 1 3-3z', 'M10.5 6.8h3', 'M3.8 8.5c-.8 2.2-.8 4.8 0 7M20.2 8.5c.8 2.2.8 4.8 0 7'], widths: [2, 1.6, 1.9],
    fill: ['M10 3.5h4a3 3 0 0 1 3 3v11a3 3 0 0 1 -3 3h-4a3 3 0 0 1 -3 -3v-11a3 3 0 0 1 3 -3z'],
    solid: ['M11 17.2a1 1 0 1 0 2 0a1 1 0 1 0 -2 0z'],
  },
  save: {
    shape: 'rosette', tone: 'am',
    stroke: ['M8.5 4v4h6.5V4M8.5 20v-5.5h7V20'], widths: [2.2],
    fill: ['M5 6a2 2 0 0 1 2-2h9l3.5 3.5V18a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2z'],
  },
  search: {
    shape: 'blob', tone: 'pe',
    stroke: ['m20 20-4.2-4.2', 'M8.3 10.2a3 3 0 0 1 2.4-2.1'], widths: [2.2, 1.6],
    fill: ['M4.2 11a6.8 6.8 0 1 0 13.6 0a6.8 6.8 0 1 0 -13.6 0z'],
  },
  send: {
    shape: 'octagon', tone: 'am',
    stroke: ['M21 3 3 10l7 3 3 7z', 'M10 13 21 3', 'M3 16h3M5 19.5h3'], widths: [2, 1.8, 1.6],
    fill: ['M21 3 3 10l7 3 3 7z'],
  },
  share: {
    shape: 'bloom', tone: 'mi',
    stroke: ['M12 15V3.5M7.8 7.7 12 3.5l4.2 4.2'], widths: [2.2],
    fill: ['M5 12.5V19a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2v-6.5'],
  },
  short: {
    shape: 'cloud', tone: 'ro',
    stroke: ['M3 7l6 6 4-4 8 8M15 17h6v-6'], widths: [2.2],
    fill: ['M3 7l6 6 4-4 8 8V21H3z'],
  },
  shot: {
    shape: 'circle', tone: 'pe',
    stroke: ['M4 8.5V6.5A2.5 2.5 0 0 1 6.5 4H8.5M15.5 4h2A2.5 2.5 0 0 1 20 6.5v2M20 15.5v2a2.5 2.5 0 0 1-2.5 2.5h-2M8.5 20h-2A2.5 2.5 0 0 1 4 17.5v-2'], widths: [2.2],
    fill: ['M8.4 12a3.6 3.6 0 1 0 7.2 0a3.6 3.6 0 1 0 -7.2 0z'],
    solid: ['M10.8 12a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0z'],
  },
  sliders: {
    shape: 'pill', tone: 'la',
    stroke: ['M4 6h8.6M17.4 6H20M4 12h1.6M10.4 12H20M4 18h10.6M19.4 18H20'], widths: [2.2],
    fill: ['M12.6 6a2.4 2.4 0 1 0 4.8 0a2.4 2.4 0 1 0 -4.8 0z', 'M5.6 12a2.4 2.4 0 1 0 4.8 0a2.4 2.4 0 1 0 -4.8 0z', 'M14.6 18a2.4 2.4 0 1 0 4.8 0a2.4 2.4 0 1 0 -4.8 0z'],
  },
  sort: {
    shape: 'cloud', tone: 'am',
    stroke: ['M8 5v13M5.2 15.2 8 18l2.8-2.8M16 19V6M13.2 8.8 16 6l2.8 2.8'], widths: [2.2],
    fill: ['M8.5 3.5h7a5 5 0 0 1 5 5v7a5 5 0 0 1 -5 5h-7a5 5 0 0 1 -5 -5v-7a5 5 0 0 1 5 -5z'],
  },
  star: {
    shape: 'quarter', tone: 'am',
    fill: ['m12 3.5 2.6 5.4 5.9.8-4.3 4.1 1 5.9L12 16.9l-5.2 2.8 1-5.9-4.3-4.1 5.9-.8z'],
  },
  starfill: {
    shape: 'sun', tone: 'pe',
    stroke: ['M19.5 2.5v3M18 4h3'], widths: [1.7],
    solid: ['m12 3.5 2.6 5.4 5.9.8-4.3 4.1 1 5.9L12 16.9l-5.2 2.8 1-5.9-4.3-4.1 5.9-.8z'],
  },
  stop: {
    shape: 'hex', tone: 'ro',
    stroke: ['M8.5 12h7'], widths: [2.2],
    fill: ['M8.5 3.5h7l5 5v7l-5 5h-7l-5-5v-7z'],
  },
  sun: {
    shape: 'squircle', tone: 'am',
    stroke: ['M12 2.5v2.6M12 18.9v2.6M2.5 12h2.6M18.9 12h2.6M5.3 5.3l1.6 1.6M17.1 17.1l1.6 1.6M5.3 18.7l1.6-1.6M17.1 6.9l1.6-1.6'], widths: [2.2],
    fill: ['M7.8 12a4.2 4.2 0 1 0 8.4 0a4.2 4.2 0 1 0 -8.4 0z'],
  },
  sync: {
    shape: 'shield', tone: 'mi',
    stroke: ['M20 11a8 8 0 0 0-14-4L4 9M4 4v5h5M4 13a8 8 0 0 0 14 4l2-2M20 20v-5h-5'], widths: [2.2],
    fill: ['M6.5 12a5.5 5.5 0 1 0 11 0a5.5 5.5 0 1 0 -11 0z'],
    solid: ['M10.4 12a1.6 1.6 0 1 0 3.2 0a1.6 1.6 0 1 0 -3.2 0z'],
  },
  tag: {
    shape: 'leaf', tone: 'ro',
    stroke: ['M3.5 12.2V5.5a2 2 0 0 1 2-2h6.7l8.3 8.3a2 2 0 0 1 0 2.8l-5.9 5.9a2 2 0 0 1-2.8 0z'], widths: [2],
    fill: ['M3.5 12.2V5.5a2 2 0 0 1 2-2h6.7l8.3 8.3a2 2 0 0 1 0 2.8l-5.9 5.9a2 2 0 0 1-2.8 0z'],
    solid: ['M6.4 8a1.6 1.6 0 1 0 3.2 0a1.6 1.6 0 1 0 -3.2 0z'],
  },
  target: {
    shape: 'bloom', tone: 'am',
    stroke: ['M7.5 12a4.5 4.5 0 1 0 9 0a4.5 4.5 0 1 0 -9 0z', 'M12 2v3M12 19v3M2 12h3M19 12h3'], widths: [2.2, 1.8],
    fill: ['M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0z'],
    solid: ['M10.5 12a1.5 1.5 0 1 0 3 0a1.5 1.5 0 1 0 -3 0z'],
  },
  text: {
    shape: 'octagon', tone: 'la',
    stroke: ['M5 6.5h14M12 6.5V19M9 19h6'], widths: [2.2],
    fill: ['M7 5h10a2 2 0 0 1 2 2v0a2 2 0 0 1 -2 2h-10a2 2 0 0 1 -2 -2v-0a2 2 0 0 1 2 -2z'],
  },
  tick: {
    shape: 'leaf', tone: 'la',
    stroke: ['m7.8 12.4 2.9 2.9 5.6-6.3'], widths: [2.7],
    fill: ['M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0z'],
  },
  timer: {
    shape: 'cross', tone: 'la',
    stroke: ['M12 9.5v4l2.5 1.5M9.5 3h5M12 3v3M18.6 6.4l1.4-1.4'], widths: [2.2],
    fill: ['M4.5 13.5a7.5 7.5 0 1 0 15 0a7.5 7.5 0 1 0 -15 0z'],
    solid: ['M10.7 13.5a1.3 1.3 0 1 0 2.6 0a1.3 1.3 0 1 0 -2.6 0z'],
  },
  trash: {
    shape: 'squircle', tone: 'ro',
    stroke: ['M4 7h16M9.5 7V4h5v3M10 11v5.5M14 11v5.5'], widths: [2.2],
    fill: ['M6 7.5 7 20h10l1-12.5z'],
  },
  trend: {
    shape: 'shield', tone: 'sk',
    stroke: ['M6.4 17.6 17.6 6.4'], widths: [2.2],
    fill: ['M4.5 15.5 15.5 4.5l4 4L8.5 19.5z', 'M4 17.8a2.2 2.2 0 1 0 4.4 0a2.2 2.2 0 1 0 -4.4 0z', 'M15.6 6.2a2.2 2.2 0 1 0 4.4 0a2.2 2.2 0 1 0 -4.4 0z'],
  },
  undo: {
    shape: 'flower', tone: 'la',
    stroke: ['M9 14 4 9l5-5M4 9h10a6 6 0 0 1 0 12h-3'], widths: [2.2],
    fill: ['M7.9 15a5.6 5.6 0 1 0 11.2 0a5.6 5.6 0 1 0 -11.2 0z'],
  },
  upright: {
    shape: 'hex', tone: 'sk',
    stroke: ['M11 5H7a3 3 0 0 0-3 3v9a3 3 0 0 0 3 3h9a3 3 0 0 0 3-3v-4', 'M12.5 11.5 20 4M14.5 4H20v5.5'], widths: [2.2, 2.2],
    fill: ['M7 5h9a3 3 0 0 1 3 3v9a3 3 0 0 1 -3 3h-9a3 3 0 0 1 -3 -3v-9a3 3 0 0 1 3 -3z'],
  },
  warn: {
    shape: 'sun', tone: 'ro',
    stroke: ['M12 10v4'], widths: [2.2],
    fill: ['M12 4.2 21 19.6H3z'],
    solid: ['M10.8 17a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0z'],
  },
};

/** Every name the sheet draws — callers use it to fall back instead of guessing. */
export const SHEET_NAMES = Object.keys(SHEET);
