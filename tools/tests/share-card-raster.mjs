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
// The chart panel is filled edge to edge. A screenshot with a narrower aspect used to
// be letterboxed, which left a black shoulder either side of it.
const tallChart = createCanvas(900, 800);
const tallInk = tallChart.getContext('2d');
tallInk.fillStyle = '#101418'; tallInk.fillRect(0, 0, 900, 800);
tallInk.fillStyle = '#FF00FF'; tallInk.fillRect(0, 0, 900, 8); tallInk.fillRect(0, 792, 900, 8);
const panelColour = '#1B1A17'; // the ink stock's chart panel
const filled = drawShareCard(createCanvas(1200, 934), trade, { chart: tallChart });
const pixels = filled.getContext('2d').getImageData(0, 0, 1200, 934).data;
const at = (x, y) => {
  const i = (y * 1200 + x) * 4;
  return [pixels[i], pixels[i + 1], pixels[i + 2]].map((v) => v.toString(16).padStart(2, '0')).join('');
};
// Both ends of the panel band, just under its strip, are chart pixels — no shoulder.
for (const x of [80, 600, 1120]) {
  assert.equal(at(x, 560), '101418', `the chart reaches x=${x}`);
}
assert.notEqual(at(80, 560), panelColour.slice(1).toLowerCase(), 'the panel colour is not showing through');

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
console.log(`OK — actual canvas raster/PNG encoding with bundled fonts: ${presets.artwork.length} artwork cards, five card stocks, the filled chart panel and the empty card`);
