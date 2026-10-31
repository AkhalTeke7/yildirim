/** Presentation only: real trade data, shared offline presets, no trade writes. */
import { api } from './api.js';
import { button, chip, el, field, modal, mono, render, sectionLabel } from './ui.js';

export function drawShareCard(canvas, trade, name, theme, image) {
  canvas.width = 1080; canvas.height = 1440;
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
  const line = (y) => { x.beginPath(); x.moveTo(72, y); x.lineTo(1008, y); x.strokeStyle = theme.border; x.lineWidth = 2; x.stroke(); };
  x.fillStyle = theme.bg; x.fillRect(0, 0, 1080, 1440);
  round(6, 6, 1068, 1428, 36); x.strokeStyle = theme.border; x.lineWidth = 3; x.stroke();
  text('YILDIRIM / JOURNAL', 72, 110, 24, theme.muted, 620);
  text(trade.journalDate || '—', 1008, 110, 24, theme.muted, 300, false, 'right');
  x.save(); round(72, 152, 936, 500, 22); x.clip();
  if (image) {
    const iw = image.naturalWidth || image.width, ih = image.naturalHeight || image.height;
    const scale = Math.max(936 / iw, 500 / ih), sw = 936 / scale, sh = 500 / scale;
    x.drawImage(image, (iw - sw) / 2, (ih - sh) / 2, sw, sh, 72, 152, 936, 500);
  } else {
    const gradient = x.createLinearGradient(72, 152, 1008, 652);
    gradient.addColorStop(0, theme.border); gradient.addColorStop(1, theme.bg);
    x.fillStyle = gradient; x.fillRect(72, 152, 936, 500);
  }
  x.restore();
  text((trade.pair || '—').toUpperCase(), 72, 748, 68, theme.ink, 690, true);
  round(824, 699, 184, 59, 28); x.fillStyle = accent; x.globalAlpha = .10; x.fill(); x.globalAlpha = 1;
  text(outcome, 916, 739, 27, accent, 160, false, 'center');
  const strategies = trade.strategies || (trade.strategy ? trade.strategy.split(',').map((s) => s.trim()).filter(Boolean) : []);
  text(`${(trade.direction || '').toUpperCase()} · ${strategies.join(' / ')}`, 72, 812, 26, theme.muted);
  line(850); text('REALIZED PNL', 72, 912, 24, theme.muted);
  // pnlValue is the phone's parsed value; never turn an empty PnL into a fake zero.
  const pnl = trade.pnlValue;
  const amount = typeof pnl === 'number' && Number.isFinite(pnl)
    ? `${pnl > 0 ? '+' : ''}${pnl.toLocaleString('en-US', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`
    : String(trade.pnl || '—');
  text(`${amount} USD`, 72, 1022, 102, accent, 936, true);
  line(1092);
  [['ENTRY', trade.entry], ['EXIT', trade.exit], ['STRATEGY', strategies[0]]].forEach(([label, value], i) => {
    text(label, 72 + 312 * i, 1154, 23, theme.muted, 290);
    text(value || '—', 72 + 312 * i, 1228, 46, theme.ink, 290, true);
  });
  text((trade.note || '').trim(), 72, 1283, 22, theme.muted);
  line(1320); text(name.trim() || 'Your name', 72, 1390, 42, theme.ink, 540, true);
  text('TRADE DOSSIER', 1008, 1390, 22, theme.muted, 360, false, 'right');
  return canvas;
}

function readImage(src) {
  if (!src) return Promise.resolve(null);
  return new Promise((resolve, reject) => {
    const image = new Image();
    if (/^https?:/i.test(src) && new URL(src).origin !== location.origin) image.crossOrigin = 'anonymous';
    image.onload = () => resolve(image);
    image.onerror = () => reject(new Error('Could not load this photo. Choose a bundled nature background or a local file.'));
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
      const source = selected, selectedTheme = theme, enteredName = name;
      try {
        await document.fonts?.ready;
        const image = await readImage(source);
        if (closed || generation !== version) return;
        canvas = drawShareCard(el('canvas', { 'aria-label': 'Trade result card preview' }), trade, enteredName, selectedTheme, image);
        render(preview, canvas);
        save.disabled = share.disabled = !name.trim();
      } catch (e) { if (!closed && generation === version) error.textContent = e.message; }
    };
    const paintChoices = () => {
      render(themeRow, presets.themes.map((entry) => chip(entry.label, { active: entry.id === theme.id, onClick: () => { theme = entry; paintChoices(); paint(); } })));
      const entries = [...presets.images, ...(trade.images || []).map((image, i) => ({ label: image.caption || `Journal image ${i + 1}`, src: image.url?.startsWith('/') ? api.url(image.url) : image.url || image.src })),
        ...(customUrl ? [{ label: 'Your photo', src: customUrl }] : [])];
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
      sectionLabel('', 'Card colors'), themeRow, sectionLabel('', 'Nature backgrounds · or your photo'), photos,
      button('Color only', { variant: 'ghost', onClick: () => { selected = ''; paintChoices(); paint(); } }), upload,
      mono('Trade data is filled automatically. Sharing never changes the trade. If system sharing is unavailable, Share PNG downloads the image.'), el('div', { class: 'row row--wrap' }, share, save));
    paintChoices(); await paint();
  } catch (e) { if (!closed) error.textContent = e.message; }
  return dialog;
}
