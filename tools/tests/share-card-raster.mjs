/** Optional real canvas raster test; chart/trade data here is test-only. Not Android/browser coverage. */
import assert from 'node:assert/strict';
import { readFile, writeFile } from 'node:fs/promises';
import { createCanvas, loadImage, GlobalFonts } from '@napi-rs/canvas';
import { drawShareCard } from '../../app/src/main/assets/remote/js/share-card.js';
const assets = new URL('../../app/src/main/assets/remote/', import.meta.url);
const root = new URL('../../', import.meta.url);
GlobalFonts.registerFromPath(new URL('app/src/main/res/font/fraunces_variable.ttf', root).pathname, 'Fraunces');
GlobalFonts.registerFromPath(new URL('app/src/main/res/font/jetbrains_mono_variable.ttf', root).pathname, 'JetBrains Mono');
const presets = JSON.parse(await readFile(new URL('share-presets.json', assets)));
const picture = async (src) => loadImage(await readFile(new URL(src.replace(/^\//, ''), assets)));
const background = await picture(presets.images[0].src);
const chart = createCanvas(600, 300), x = chart.getContext('2d');
x.fillStyle = '#eef1ee'; x.fillRect(0, 0, 600, 300);
for (let i = 0; i < 15; i++) { x.fillStyle = i % 3 ? '#16824e' : '#c44035'; x.fillRect(30 + i * 36, 180 - i * 6, 18, 40); }
const trade = { pair: 'GOLD / USD', direction: 'Long', outcome: 'WIN', pnlValue: 25, entry: '3990', exit: '4015', journalDate: '2026-11-01', strategies: ['Retest'], note: 'Test fixture only' };
let last;
for (const theme of presets.themes) {
  for (const art of presets.characters) {
    last = drawShareCard(createCanvas(1440, 960), trade, 'Trader', theme, background, await picture(art.src), chart);
    assert.equal(last.width, 1440); assert.equal(last.height, 960);
    assert(last.toBuffer('image/png').length > 10000);
  }
}
if (process.argv[2]) await writeFile(process.argv[2], last.toBuffer('image/png'));
console.log(`OK — actual canvas raster/PNG encoding with bundled fonts: all ${presets.themes.length * presets.characters.length} palette/artwork combinations and chart inset`);
