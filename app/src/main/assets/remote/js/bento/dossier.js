/** A real dossier composition, shared by the desktop inspector and handset sheet.
 * Only saved trade fields and images are rendered: never illustrative candles. */
import { api } from './actions.js';
import { btn, chip, circleBtn, el, flower, hint, label, mono, render, tile } from './kit.js';

export function journalImageUrl(image) {
  const value = typeof image === 'string' ? image : image?.url || image?.src || '';
  return !value ? '' : /^(?:https?:|data:|blob:)/i.test(value) ? value : api.url(value);
}
export function dossierContent(trade, actions = {}) {
  const result = String(trade.outcome || trade.result || 'OPEN').toUpperCase();
  const positive = result === 'WIN' || (result !== 'LOSS' && Number.parseFloat(trade.pnl) >= 0);
  const root = el('article', { class: 'b-dossier', 'aria-label': `Trade dossier ${trade.pair || ''}` });
  const images = (trade.images || []).filter((image) => journalImageUrl(image));
  const gallery = el('section', { class: 'b-dossier-gallery', 'aria-label': 'Saved chart snapshots' });
  let selected = 0, expanded = false;
  function paintGallery() {
    const current = images[selected];
    render(gallery, el('div', { class: 'b-row b-row--between' }, label('Chart evidence'), mono(`${images.length ? selected + 1 : 0} / ${images.length}`)),
      images.length ? el('div', {},
        el('button', { class: `b-dossier-image${expanded ? ' is-expanded' : ''}`, type: 'button',
          'aria-label': expanded ? 'Reduce snapshot' : 'Expand snapshot', 'aria-expanded': String(expanded),
          onClick: () => { expanded = !expanded; paintGallery(); } },
          el('img', { src: journalImageUrl(current), alt: current.caption || `${trade.pair} saved chart ${selected + 1}` })),
        hint(current.caption || 'Saved at the time of this trade. Tap to expand.'),
        el('div', { class: 'b-dossier-thumbnails', role: 'group', 'aria-label': 'Choose snapshot' }, ...images.map((image, index) => el('button', {
          type: 'button', 'aria-label': `Snapshot ${index + 1}`, 'aria-pressed': String(index === selected),
          onClick: () => { selected = index; paintGallery(); },
        }, el('img', { src: journalImageUrl(image), alt: '', loading: 'lazy' }),
        el('span', { text: image.caption || (image.slot != null ? `Slot ${Number(image.slot) + 1}` : `Chart ${index + 1}`) })))))
        : el('div', { class: 'b-dossier-no-image' }, flower({ glyphIcon: 'book', color: 'var(--ink-dim)', size: 42 }),
          el('strong', { text: 'No chart snapshot' }), hint('This dossier has no saved image. Add your chart from Edit; no chart is invented here.')));
  }
  const metric = (name, value, tone = '') => tile({ tone, pad: 'sm', class: 'b-dossier-level' }, label(name),
    el('strong', { text: String(value || '—') }));
  const tags = String(trade.tags || '').split(',').map((tag) => tag.trim()).filter(Boolean);
  const strategies = [...new Set([...(trade.strategies || []), trade.strategy].filter(Boolean))];
  const section = (name, value, tone) => value ? tile({ tone, pad: 'lg' }, label(name),
    el('p', { class: 'b-dossier-prose', text: value })) : null;
  render(root,
    el('div', { class: 'b-dossier-top b-row b-row--between' }, label(`Dossier · ${trade.journal || 'live'}`),
      actions.close ? circleBtn('close', { label: 'Close dossier', size: 'sm', onClick: actions.close }) : null),
    tile({ tone: 'violet', art: 'ab', pad: 'lg', class: 'b-dossier-hero' },
      el('div', { class: 'b-row b-row--between' }, flower({ glyph: (trade.pair || 'TR').slice(0, 2), color: 'var(--accent)', size: 40 }),
        chip(result, { sm: true, active: result === 'WIN' })),
      el('h2', { text: trade.pair || 'Trade dossier' }),
      el('strong', { class: `b-dossier-pnl${positive ? ' is-positive' : result === 'LOSS' ? ' is-negative' : ''}`, text: trade.pnl || (trade.pnlValue != null ? String(trade.pnlValue) : 'Not recorded') }),
      el('div', { class: 'b-row b-row--wrap' }, mono(trade.direction || 'Direction not recorded'), mono(trade.timeframe || 'TF —'), mono(trade.journalDate || 'Date —'))),
    gallery,
    el('section', { class: 'b-dossier-execution', 'aria-label': 'Trade execution' }, label('Execution · planned vs filled'),
      el('div', { class: 'b-dossier-levels' }, metric('Entry', trade.entry), metric('Stop', trade.stop, 'plum'),
        metric('Target', trade.target, 'teal'), metric('Exit · actual', trade.exit), metric('Risk / reward', trade.risk), metric('Timeframe', trade.timeframe))),
    tile({ pad: 'lg', class: 'b-dossier-strategies' }, label('Strategy & context'),
      strategies.length ? el('div', { class: 'b-row b-row--wrap' }, ...strategies.map((name) => chip(name, { sm: true }))) : hint('No strategy recorded'),
      tags.length ? el('div', { class: 'b-row b-row--wrap' }, ...tags.map((tag) => mono(`#${tag}`))) : null),
    section('Trade thesis · notes', trade.note || 'No notes recorded.', 'teal'),
    section('Entry reason', trade.entryReason), section('Exit reason', trade.exitReason),
    section('Psychology · emotion', trade.emotion, 'navy'), section('Review · lesson / mistake', trade.mistake, 'plum'),
    el('footer', { class: 'b-dossier-actions' },
      ...[['Edit dossier', 'pencil', 'edit', 'accent'], ['Share card', 'share', 'share', 'ghost'],
        ['Copy summary', 'copy', 'copy', 'ghost'], ['Duplicate', 'copy', 'duplicate', 'ghost'],
        ['Delete dossier', 'trash', 'delete', 'quiet']].filter(([, , key]) => actions[key]).map(([text, icon, key, variant]) =>
        btn(text, { icon, variant, onClick: actions[key], wide: key === 'edit' }))));
  paintGallery();
  return root;
}
