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
// The whole chart, not a crop of it. The fixture is a 900x800 screenshot with a magenta
// bar across its very top and very bottom: covering it with the 3:1 panel band threw the
// bottom bar away and cut the chart in half, which is what the user kept seeing. Both
// bars have to survive, and the plate has to hug the fitted image so no shoulder shows.
const tallChart = createCanvas(900, 800);
const tallInk = tallChart.getContext('2d');
tallInk.fillStyle = '#101418'; tallInk.fillRect(0, 0, 900, 800);
tallInk.fillStyle = '#FF00FF'; tallInk.fillRect(0, 0, 900, 8); tallInk.fillRect(0, 792, 900, 8);
const panelColour = '#1B1A17'; // the ink stock's chart plate
const cardPaperColour = CARD_THEMES.ink.card.slice(1).toLowerCase();
const filled = drawShareCard(createCanvas(1200, 934), trade, { chart: tallChart });
const pixels = filled.getContext('2d').getImageData(0, 0, 1200, 934).data;
const at = (x, y) => {
  const i = (y * 1200 + x) * 4;
  return [pixels[i], pixels[i + 1], pixels[i + 2]].map((v) => v.toString(16).padStart(2, '0')).join('');
};
// 900x800 inside 1048x294 is height-limited: 331x294, centred at x=435, y=554.
const PLATE_LEFT = 435;
const PLATE_RIGHT = PLATE_LEFT + 331;
assert.equal(at(600, 540), panelColour.slice(1).toLowerCase(), 'the strip is above the chart');
assert.equal(at(600, 555), 'ff00ff', 'the top of the chart is on the card, uncropped');
assert.equal(at(600, 700), '101418', 'the chart body is drawn');
assert.equal(at(600, 845), 'ff00ff', 'the bottom of the chart is on the card, uncropped');
for (const x of [80, 1120]) {
  assert.equal(at(x, 560), cardPaperColour, `no plate shoulder at x=${x}`);
}
assert.equal(at(PLATE_LEFT - 4, 700), cardPaperColour, 'the plate starts where the image starts');
assert.equal(at(PLATE_LEFT + 4, 700), '101418', 'the image starts at the plate edge');
assert.equal(at(PLATE_RIGHT - 4, 700), '101418', 'the image ends at the plate edge');
assert.equal(at(PLATE_RIGHT + 4, 700), cardPaperColour, 'the plate ends where the image ends');

// A wide screenshot is height-limited too, so the aspect is kept on both ends of the
// range: 1600x900 becomes 523x294 rather than a 1048x294 crop.
const wideChart = createCanvas(1600, 900);
const wideInk = wideChart.getContext('2d');
wideInk.fillStyle = '#101418'; wideInk.fillRect(0, 0, 1600, 900);
const wide = drawShareCard(createCanvas(1200, 934), trade, { chart: wideChart });
const widePixels = wide.getContext('2d').getImageData(0, 0, 1200, 934).data;
const wideAt = (x, y) => {
  const i = (y * 1200 + x) * 4;
  return [widePixels[i], widePixels[i + 1], widePixels[i + 2]].map((v) => v.toString(16).padStart(2, '0')).join('');
};
assert.equal(wideAt(600, 556), '101418', 'the wide chart is drawn under its strip');
assert.equal(wideAt(600, 846), '101418', 'the wide chart fills its full height');
assert.equal(wideAt(300, 700), cardPaperColour, 'a 16:9 chart is not stretched to the full band');
assert.equal(wideAt(600, 700), '101418', 'the wide chart is centred');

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
console.log(`OK — actual canvas raster/PNG encoding with bundled fonts: ${presets.artwork.length} artwork cards, four paper stocks, the whole fitted chart and the empty card`);
