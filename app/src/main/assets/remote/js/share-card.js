/** Presentation only: real trade data, shared offline presets, no trade writes. */
import { api } from './api.js';
import { button, chip, el, field, modal, mono, render, sectionLabel } from './ui.js';

export function drawShareCard(canvas, trade, name, theme, image, character = null, chart = null) {
  canvas.width = 1440; canvas.height = 960;
  const x = canvas.getContext('2d');
  if (!x) throw new Error('Image export is not supported by this browser.');
  const outcome = trade.outcome || trade.result || 'BE';
  const accent = theme[outcome === 'WIN' ? 'win' : outcome === 'LOSS' ? 'loss' : 'be'];
  const text = (value, px, y, size, color, max = 936, display = false, align = 'left') => {
    x.font = `${display ? '600' : '500'} ${size}px ${display ? 'Fraunces' : '"JetBrains Mono"'}, sans-serif`;
    x.textAlign = align; x.textBaseline = 'alphabetic'; x.fillStyle = color;
    const original = String(value ?? '').replaceAll('\n', ' ');
    let fitted = original;
    while (fitted && x.measureText(fitted).width > max) fitted = fitted.slice(0, -1);
    if (fitted !== original) {
      while (fitted && x.measureText(fitted + '…').width > max) fitted = fitted.slice(0, -1);
      fitted += '…';
    }
    x.fillText(fitted, px, y);
  };
  const round = (px, y, w, h, r) => { x.beginPath(); x.roundRect(px, y, w, h, r); };
  const cover = (photo, px, y, w, h, contain = false) => {
    if (!photo) return;
    const iw = photo.naturalWidth || photo.width, ih = photo.naturalHeight || photo.height;
    const scale = contain ? Math.min(w / iw, h / ih) : Math.max(w / iw, h / ih);
    if (contain) x.drawImage(photo, px + (w - iw * scale) / 2, y + (h - ih * scale) / 2, iw * scale, ih * scale);
    else { const sw = w / scale, sh = h / scale; x.drawImage(photo, (iw - sw) / 2, (ih - sh) / 2, sw, sh, px, y, w, h); }
  };
  x.fillStyle = theme.bg; x.fillRect(0, 0, 1440, 960);
  if (image) {
    cover(image, 0, 0, 1440, 960);
    x.fillStyle = theme.bg; x.globalAlpha = .94; x.fillRect(0, 0, 1440, 960); x.globalAlpha = 1;
  }
  round(6, 6, 1428, 948, 36); x.strokeStyle = theme.border; x.lineWidth = 3; x.stroke();
  text('YILDIRIM / JOURNAL', 72, 110, 26, theme.muted, 720);
  text(trade.journalDate || '—', 1350, 110, 24, theme.muted, 300, false, 'right');
  text((trade.pair || '—').toUpperCase(), 72, 230, 64, theme.ink, 730, true);
  const strategies = trade.strategies || (trade.strategy ? trade.strategy.split(',').map((s) => s.trim()).filter(Boolean) : []);
  text(`${(trade.direction || '').toUpperCase()} · ${strategies.join(' / ')}`, 72, 290, 26, theme.muted, 700);
  round(72, 320, 160, 48, 24); x.fillStyle = accent; x.globalAlpha = .10; x.fill(); x.globalAlpha = 1;
  text(outcome, 152, 353, 24, accent, 140, false, 'center');
  text('REALIZED PNL', 72, 420, 24, theme.muted, 700);
  const pnl = trade.pnlValue;
  const amount = typeof pnl === 'number' && Number.isFinite(pnl)
    ? `${pnl > 0 ? '+' : ''}${pnl.toLocaleString('en-US', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`
    : String(trade.pnl || '—');
  text(`${amount} USD`, 72, 535, 102, accent, 730, true);
  [['ENTRY', trade.entry], ['EXIT', trade.exit], ['STRATEGY', strategies[0]]].forEach(([label, value], i) => {
    text(label, 72 + 245 * i, 610, 20, theme.muted, 225);
    text(value || '—', 72 + 245 * i, 662, 34, theme.ink, 225, true);
  });
  x.save(); round(860, 150, 490, 640, 24); x.clip(); cover(character, 860, 150, 490, 640, true); x.restore();
  if (chart) {
    text('JOURNAL CHART', 72, 706, 18, theme.muted, 300);
    x.save(); round(72, 720, 300, 155, 12); x.clip(); x.fillStyle = theme.border; x.fillRect(72, 720, 300, 155);
    cover(chart, 72, 720, 300, 155, true); x.restore();
  } else text('No chart attached', 72, 765, 20, theme.muted, 300);
  text((trade.note || '').trim(), 400, 752, 22, theme.muted, 400);
  text(name.trim() || 'Your name', 400, 830, 36, theme.ink, 400, true);
  text('TRADE DOSSIER', 1350, 920, 22, theme.muted, 360, false, 'right');
  return canvas;
}

function readImage(src) {
  if (!src) return Promise.resolve(null);
  return new Promise((resolve, reject) => {
    const image = new Image();
    if (/^https?:/i.test(src) && new URL(src).origin !== location.origin) image.crossOrigin = 'anonymous';
    image.onload = () => resolve(image);
    image.onerror = () => reject(new Error('Could not load the selected artwork or chart. Try another background, No character or No chart.'));
    image.src = src;
  });
}

export async function openShareCard(trade) {
  const preview = el('div', { class: 'share-card-preview' }, mono('Preparing preview…'));
  const controls = el('div', { class: 'stack' });
  const error = el('div', { class: 'share-card-error', role: 'alert' });
  let closed = false, version = 0, canvas = null, customUrl = null;
  const objectUrls = new Set();
  const dialog = modal({ title: 'Trade card · Share result', body: [preview, controls, error], onClose: () => {
    closed = true; version++; objectUrls.forEach((url) => URL.revokeObjectURL(url));
  } });
  dialog.node.querySelector('.modal').classList.add('modal--share');
  try {
    const response = await fetch('/share-presets.json');
    if (!response.ok) throw new Error('Share backgrounds could not be loaded. Please reopen this dialog.');
    const presets = await response.json();
    if (closed) return;
    let theme = presets.themes[0], selected = presets.images[0].src, name = '';
    let selectedCharacter = presets.characters[0].src;
    const chartEntries = (trade.images || []).map((image, index) => ({ label: image.caption || `Chart ${index + 1}`, src: image.url?.startsWith('/') ? api.url(image.url) : image.url || image.src }));
    let selectedChart = chartEntries[0]?.src || '';
    const characters = el('div', { class: 'share-card-photos share-card-characters' });
    const themeRow = el('div', { class: 'row row--wrap' });
    const photos = el('div', { class: 'share-card-photos' });
    const exportBlob = async () => {
      if (!canvas || !name.trim()) throw new Error('Enter a name and wait for the preview.');
      return new Promise((resolve, reject) => {
        try { canvas.toBlob((blob) => blob ? resolve(blob) : reject(new Error('PNG export failed.')), 'image/png'); }
        catch { reject(new Error('This external image cannot be exported. Choose a bundled background or local photo.')); }
      });
    };
    const saveBlob = (blob) => {
      const url = URL.createObjectURL(blob), link = el('a', { href: url, download: `trade-${trade.id || 'result'}.png` });
      document.body.append(link); link.click(); link.remove();
      window.setTimeout(() => URL.revokeObjectURL(url), 10000);
    };
    const save = button('Save PNG', { icon: 'download', disabled: true, onClick: async () => {
      try { saveBlob(await exportBlob()); } catch (e) { error.textContent = e.message; }
    } });
    const share = button('Share PNG', { icon: 'share', disabled: true, onClick: async () => {
      try {
        const blob = await exportBlob(), file = new File([blob], `trade-${trade.id || 'result'}.png`, { type: 'image/png' });
        if (navigator.canShare?.({ files: [file] }) && navigator.share) await navigator.share({ files: [file], title: 'Trade result' });
        else saveBlob(blob); // Web Share is often unavailable on local HTTP/desktop browsers.
      } catch (e) { if (e.name !== 'AbortError') error.textContent = e.message; }
    } });
    const paint = async () => {
      const generation = ++version;
      canvas = null; save.disabled = true; share.disabled = true; error.textContent = '';
      const source = selected, selectedTheme = theme, enteredName = name, artSource = selectedCharacter, chartSource = selectedChart;
      try {
        await document.fonts?.ready;
        const [image, character, chart] = await Promise.all([readImage(source), readImage(artSource), readImage(chartSource)]);
        if (closed || generation !== version) return;
        canvas = drawShareCard(el('canvas', { 'aria-label': 'Trade result card preview' }), trade, enteredName, selectedTheme, image, character, chart);
        render(preview, canvas);
        save.disabled = share.disabled = !name.trim();
      } catch (e) { if (!closed && generation === version) error.textContent = e.message; }
    };
    const paintChoices = () => {
      render(themeRow, presets.themes.map((entry) => chip(entry.label, { active: entry.id === theme.id, onClick: () => { theme = entry; paintChoices(); paint(); } })));
      const entries = [...presets.images, ...(customUrl ? [{ label: 'Your background', src: customUrl }] : [])];
      render(characters, presets.characters.map((art) => el('button', { class: ['share-card-photo', art.src === selectedCharacter ? 'share-card-photo--selected' : ''].filter(Boolean).join(' '), type: 'button', 'aria-pressed': String(art.src === selectedCharacter), onClick: () => { selectedCharacter = art.src; paintChoices(); paint(); } }, el('img', { src: art.src, alt: art.label }), el('span', { text: art.label }))));
      render(photos, entries.map((image) => el('button', { class: `share-card-photo${image.src === selected ? ' share-card-photo--selected' : ''}`, type: 'button', 'aria-pressed': String(image.src === selected),
        onClick: () => { selected = image.src; paintChoices(); paint(); } }, el('img', { src: image.src, alt: image.label }), el('span', { text: image.label }))));
    };
    const upload = el('input', { type: 'file', accept: 'image/*', 'aria-label': 'Choose a share photo', onChange: (event) => {
      const file = event.target.files?.[0]; if (!file) return;
      if (file.size > 20 * 1024 * 1024) { error.textContent = 'Choose a photo smaller than 20 MB.'; return; }
      if (customUrl) { URL.revokeObjectURL(customUrl); objectUrls.delete(customUrl); }
      customUrl = URL.createObjectURL(file); objectUrls.add(customUrl); selected = customUrl; paintChoices(); paint();
    } });
    render(controls, field({ label: 'Name on card', placeholder: 'Your name or handle', onInput: (value) => { name = value; paint(); } }),
      sectionLabel('', 'Card colors'), themeRow, sectionLabel('', 'Full card background'), photos,
      button('Color only', { variant: 'ghost', onClick: () => { selected = ''; paintChoices(); paint(); } }), upload,
      sectionLabel('', 'Character · right side'), characters,
      button('No character', { variant: 'ghost', onClick: () => { selectedCharacter = ''; paintChoices(); paint(); } }),
      field({ label: 'Small journal chart · bottom', value: selectedChart, options: [['', 'No chart'], ...chartEntries.map((entry) => [entry.src, entry.label])], onChange: (value) => { selectedChart = value; paint(); } }),
      mono('Trade data is filled automatically. Sharing never changes the trade. If system sharing is unavailable, Share PNG downloads the image.'), el('div', { class: 'row row--wrap' }, share, save));
    paintChoices(); await paint();
  } catch (e) { if (!closed) error.textContent = e.message; }
  return dialog;
}
