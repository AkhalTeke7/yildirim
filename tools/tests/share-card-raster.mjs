/** Optional real canvas raster test; chart/trade data here is test-only. Not Android/browser coverage. */
import assert from 'node:assert/strict';
import { readFile, writeFile } from 'node:fs/promises';
import { createCanvas, loadImage, GlobalFonts } from '@napi-rs/canvas';
import { drawShareCard, shareCardModel } from '../../app/src/main/assets/remote/js/share-card.js';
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
const plain = drawShareCard(createCanvas(1200, 934), { ...trade, note: '', tags: '' }, { chart: null });
assert.equal(plain.width, 1200);
assert(plain.toBuffer('image/png').length > 5000, 'A card without artwork, notes or chart still exports');
if (process.argv[2]) await writeFile(process.argv[2], last.toBuffer('image/png'));
console.log(`OK — actual canvas raster/PNG encoding with bundled fonts: ${presets.artwork.length} artwork cards plus the empty card`);
