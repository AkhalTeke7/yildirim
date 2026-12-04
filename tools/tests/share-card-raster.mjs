/** Optional real canvas raster test; chart/trade data here is test-only. Not Android/browser coverage. */
import assert from 'node:assert/strict';
import { readFile, writeFile } from 'node:fs/promises';
import { createCanvas, loadImage, GlobalFonts } from '@napi-rs/canvas';
import { CARD_THEMES, drawShareCard, shareCardModel } from '../../app/src/main/assets/remote/js/share-card.js';
const assets = new URL('../../app/src/main/assets/remote/', import.meta.url);
const root = new URL('../../', import.meta.url);
const fonts = new URL('app/src/main/res/font/', root);
for (const [file, alias] of [
  ['fraunces_variable.ttf', 'Fraunces'],
  ['jetbrains_mono_variable.ttf', 'JetBrains Mono'],
  ['inter_variable.ttf', 'Inter'],
  ['vazirmatn_regular.ttf', 'Vazirmatn'],
]) GlobalFonts.registerFromPath(new URL(file, fonts).pathname, alias);
const presets = JSON.parse(await readFile(new URL('share-presets.json', assets)));
const picture = async (src) => loadImage(await readFile(new URL(src.replace(/^\//, ''), assets)));

/** Test-only candlestick fixture: it never ships and never fakes a real trade chart. */
const chart = createCanvas(1048, 254);
const ink = chart.getContext('2d');
ink.fillStyle = '#1B1A17'; ink.fillRect(0, 0, 1048, 254);
for (let i = 0; i < 64; i++) {
  const px = 24 + i * 15.6;
  const up = i % 3 !== 0;
  const y = 150 - i * 1.4 + Math.sin(i * 1.3) * 14;
  ink.strokeStyle = ink.fillStyle = up ? '#3DD68C' : '#B9B19C';
  ink.beginPath(); ink.moveTo(px, y - 14); ink.lineTo(px, y + 14); ink.stroke();
  ink.fillRect(px - 3, y - 5, 6, 10);
}

const trade = {
  pair: 'GOLD / USD', direction: 'Long', outcome: 'WIN', pnlValue: 25, entry: '3990', exit: '4015',
  journalDate: '2026-11-01', strategies: ['BOS retest'], tags: 'london, retest',
  note: 'منتظر بسته شدن کندل ۱۵ دقیقه‌ای زیر سطح ماندم و بعد از ری‌تست وارد شدم.',
};
assert.equal(shareCardModel(trade).meta.length, 3);

let last;
for (const art of presets.artwork) {
  const artwork = await picture(art.src);
  last = drawShareCard(createCanvas(1200, 934), trade, { artwork, chart, timeframe: '15m', chartLabel: art.label });
  assert.equal(last.width, 1200);
  assert.equal(last.height, 934);
  assert(last.toBuffer('image/png').length > 20000, art.id);
}
// The chart fills the card's full width, whatever shape the screenshot is. Hugging the
// image (the last attempt) left a small chart floating in the middle of the paper — the
// user's "the card is broken" — and the band is 1048x294 on every card. The width is
// always filled and the height follows the screenshot: a 900x800 one is taller than the
// band, so its middle is kept and its top and bottom bars are cropped (that is the
// trade-off, and the middle is where the price action is).
const tallChart = createCanvas(900, 800);
const tallInk = tallChart.getContext('2d');
tallInk.fillStyle = '#101418'; tallInk.fillRect(0, 0, 900, 800);
tallInk.fillStyle = '#FF00FF'; tallInk.fillRect(0, 0, 900, 8); tallInk.fillRect(0, 792, 900, 8);
tallInk.fillStyle = '#00FF00'; tallInk.fillRect(440, 380, 20, 20); // kept: the crop is centred
const panelColour = '#1B1A17'; // the ink stock's chart plate
const cardPaperColour = CARD_THEMES.ink.card.slice(1).toLowerCase();
const filled = drawShareCard(createCanvas(1200, 934), trade, { chart: tallChart });
const pixels = filled.getContext('2d').getImageData(0, 0, 1200, 934).data;
const at = (x, y) => {
  const i = (y * 1200 + x) * 4;
  return [pixels[i], pixels[i + 1], pixels[i + 2]].map((v) => v.toString(16).padStart(2, '0')).join('');
};
// The plate carries the chart alone — no caption strip above it: the screenshot
// starts at the plate's own top edge and fills its whole height.
assert.equal(at(600, 514), '101418', 'the chart starts at the top of its plate');
assert.equal(at(300, 556), '101418', 'the chart covers the plate below that');
assert.equal(at(300, 700), '101418', 'the chart body is drawn');
// The centre of a covered screenshot is what survives: the green tile in the middle of
// the 900x800 fixture is on the card, where a top/bottom crop would have thrown it away.
// The plate is 340px tall now (no caption strip), so the kept middle band lands at 666.
const green = at(600, 666);
assert(parseInt(green.slice(2, 4), 16) > 200 && parseInt(green.slice(0, 2), 16) < 60,
  `the middle of a tall screenshot is kept (found ${green})`);
for (const x of [80, 300, 600, 900, 1120]) {
  assert.notEqual(at(x, 700), cardPaperColour, `the chart reaches x=${x}`);
}
assert.equal(at(78, 700), '101418', 'the plate starts at the card content box');
assert.equal(at(1121, 700), '101418', 'and ends at its other edge');
assert.equal(at(600, 846), '101418', 'the chart fills the plate height too');

// A wide screenshot is covered as well, so every card looks like the same object: the
// plate is the same width and the same height on all of them.
const wideChart = createCanvas(1600, 900);
const wideInk = wideChart.getContext('2d');
wideInk.fillStyle = '#101418'; wideInk.fillRect(0, 0, 1600, 900);
const wide = drawShareCard(createCanvas(1200, 934), trade, { chart: wideChart });
const widePixels = wide.getContext('2d').getImageData(0, 0, 1200, 934).data;
const wideAt = (x, y) => {
  const i = (y * 1200 + x) * 4;
  return [widePixels[i], widePixels[i + 1], widePixels[i + 2]].map((v) => v.toString(16).padStart(2, '0')).join('');
};
assert.equal(wideAt(600, 556), '101418', 'the wide chart is drawn from the plate top');
assert.equal(wideAt(600, 846), '101418', 'the wide chart fills its full height');
assert.equal(wideAt(80, 700), '101418', 'a 16:9 chart is not letterboxed');
assert.equal(wideAt(1120, 700), '101418', 'the plate is the same width on every card');
assert.equal(wideAt(12, 700), CARD_THEMES.ink.paper.slice(1).toLowerCase(), 'and the paper is still outside it');

// A screenshot wider than the band is not cropped at all: the price axis on the right
// edge is the part a cover crop would have eaten, and MT5 prints it there.
const ultraChart = createCanvas(1600, 430);
const ultraInk = ultraChart.getContext('2d');
ultraInk.fillStyle = '#101418'; ultraInk.fillRect(0, 0, 1600, 430);
ultraInk.fillStyle = '#FF00FF'; ultraInk.fillRect(0, 0, 1600, 6); ultraInk.fillRect(0, 424, 1600, 6);
ultraInk.fillStyle = '#00FF00'; ultraInk.fillRect(1560, 100, 40, 40); // the price axis corner
const ultra = drawShareCard(createCanvas(1200, 934), trade, { chart: ultraChart });
const ultraPixels = ultra.getContext('2d').getImageData(0, 0, 1200, 934).data;
const ultraAt = (x, y) => {
  const i = (y * 1200 + x) * 4;
  return [ultraPixels[i], ultraPixels[i + 1], ultraPixels[i + 2]].map((v) => v.toString(16).padStart(2, '0')).join('');
};
assert.equal(ultraAt(80, 620), '101418', 'a wide chart still fills the plate width');
assert.equal(ultraAt(80, 538), 'ff00ff', 'a screenshot shorter than the band keeps its top edge');
assert.equal(ultraAt(1120, 650), '101418', 'right up to its last pixel');
const corner = ultraAt(1110, 615);
assert(parseInt(corner.slice(2, 4), 16) > 200 && parseInt(corner.slice(0, 2), 16) < 60,
  `the price-axis corner of the screenshot is still on the card (found ${corner})`);

// The card is finite, and the chart block ends inside it. The ink stock's card is
// F6F1E4 and its chart panel is 1B1A17: if the chart ever grew past its slot, the rows
// under it — the footer band — would be panel, not paper. The preview used to show
// that band cut off, which is what made the card look like it ran off the page.
const cardPaper = CARD_THEMES.ink.card.slice(1).toLowerCase();
for (const y of [856, 872, 900]) {
  assert.notEqual(at(600, y), '1b1a17', `the chart stops above y=${y}: its slot is 508+340`);
  assert.equal(at(600, y), cardPaper, `y=${y} is still card, not background or panel`);
}
// And the card itself is on the page: 24px of paper around it, no more, no less.
assert.equal(at(12, 467), CARD_THEMES.ink.paper.slice(1).toLowerCase(), 'the margin is paper');
assert.equal(at(30, 467), cardPaper, 'the card starts at its own left edge');

// Every stock paints its own paper and survives a full render.
for (const theme of Object.values(CARD_THEMES)) {
  const card = drawShareCard(createCanvas(1200, 934), trade, { chart: tallChart, theme: theme.id, artwork: await picture(presets.artwork[0].src) });
  const corner = card.getContext('2d').getImageData(4, 4, 1, 1).data;
  const painted = [corner[0], corner[1], corner[2]].map((v) => v.toString(16).padStart(2, '0')).join('');
  assert.equal(`#${painted}`.toUpperCase(), theme.paper.toUpperCase(), `${theme.id} paints its own paper`);
  assert(card.toBuffer('image/png').length > 20000, theme.id);
}

const plain = drawShareCard(createCanvas(1200, 934), { ...trade, note: '', tags: '' }, { chart: null });
assert.equal(plain.width, 1200);
assert(plain.toBuffer('image/png').length > 5000, 'A card without artwork, notes or chart still exports');
if (process.argv[2]) await writeFile(process.argv[2], last.toBuffer('image/png'));
console.log(`OK — actual canvas raster/PNG encoding with bundled fonts: ${presets.artwork.length} artwork cards, four paper stocks, a full-width chart plate at every screenshot shape and the empty card`);
