/** A real dossier composition, shared by the desktop inspector and handset sheet.
 * Only saved trade fields and images are rendered: never illustrative candles. */
import { api } from './actions.js';
import { btn, chip, circleBtn, el, flower, hint, label, mono, motif, render, tile } from './kit.js';

export function journalImageUrl(image) {
  const value = typeof image === 'string' ? image : image?.url || image?.src || '';
  return !value ? '' : /^(?:https?:|data:|blob:)/i.test(value) ? value : api.url(value);
}
export function dossierContent(trade, actions = {}) {
  const result = String(trade.outcome || trade.result || 'OPEN').toUpperCase();
  const outcomeInk = result === 'WIN' ? 'var(--mint)' : result === 'LOSS' ? 'var(--rose)' : 'var(--accent)';
  const direction = String(trade.direction || 'Long');
  const rank = actions.rank || `#${String(trade.id || 0).padStart(2, '0')}`;
  const journal = String(trade.journal || 'live').toUpperCase();
  const root = el('article', { class: 'b-dossier b-dossier--tiles', 'aria-label': `Trade dossier ${trade.pair || ''}` });
  const images = (trade.images || []).filter((image) => journalImageUrl(image));
  const tags = String(trade.tags || '').split(',').map((tag) => tag.trim()).filter(Boolean);
  const strategies = [...new Set([...(trade.strategies || []), trade.strategy].filter(Boolean))];
  const value = (raw) => String(raw || '—');
  const detailTile = (name, content, artName, tone = '', cls = '') => tile({
    tone, pad: 'sm', class: `b-dossier-tile ${cls}`.trim(),
  }, motif(artName), label(name), content);
  const metric = (name, raw, artName, tone = '') => detailTile(name,
    el('strong', { class: 'b-dossier-tile__value', text: value(raw) }), artName, tone);
  const chips = (list) => el('div', { class: 'b-dossier-tile__chips' },
    ...(list.length ? list : ['—']).slice(0, 3).map((name) => chip(name, { sm: true })));

  let selected = 0, expanded = false;
  const chartTile = tile({ tone: 'navy', pad: 'lg', class: 'b-dossier-chart',
    attrs: { 'aria-label': 'Chart evidence · saved journal snapshots' } }, motif('grid'));
  function paintChart() {
    const current = images[selected];
    render(chartTile,
      motif('grid'),
      el('div', { class: 'b-row b-row--between' },
        label(`CHARTS · ${images.length}`),
        mono(`${images.length ? selected + 1 : 0} / 03`),
        el('div', { class: 'b-row' },
          circleBtn('chevronLeft', { label: 'Previous chart', size: 'sm', onClick: () => { selected = (selected + images.length - 1) % Math.max(1, images.length); paintChart(); } }),
          circleBtn('chevronRight', { label: 'Next chart', size: 'sm', variant: 'accent', onClick: () => { selected = (selected + 1) % Math.max(1, images.length); paintChart(); } }))),
      current ? el('div', { class: `b-dossier-chart__frame${expanded ? ' is-expanded' : ''}` },
        el('img', { src: journalImageUrl(current), alt: current.caption || `${trade.pair} saved chart ${selected + 1}`,
          onClick: () => { expanded = !expanded; paintChart(); } }),
        circleBtn('fullscreen', { label: expanded ? 'Reduce snapshot' : 'Expand snapshot', size: 'sm', variant: 'plain',
          onClick: () => { expanded = !expanded; paintChart(); } }))
        : el('div', { class: 'b-dossier-no-image' }, flower({ glyphIcon: 'book', color: 'var(--ink-dim)', size: 42 }),
          el('strong', { text: 'No chart snapshot' }), hint('Add your chart from Edit; no chart is invented here.')),
      el('div', { class: 'b-row b-row--between' }, mono('1H'),
        el('div', { class: 'b-dossier-chart__dots' }, ...[0, 1, 2].map((i) => el('span', {
          class: i === selected ? 'is-active' : '',
        })))));
  }
  paintChart();

  render(root,
    el('div', { class: 'b-dossier-top' },
      actions.close ? circleBtn('chevronLeft', { label: 'Back', size: 'sm', onClick: actions.close }) : el('span'),
      el('div', { class: 'b-dossier-top__center' },
        mono(`DOSSIER · ${rank} · ${journal}`, 'b-dossier-top__eyebrow'),
        el('strong', { text: `${trade.pair || 'Trade dossier'} · ${direction}` })),
      actions.close ? circleBtn('close', { label: 'Close dossier', size: 'sm', onClick: actions.close }) : el('span')),
    el('div', { class: 'b-dossier-chips' },
      chip(result, { sm: true, class: 'b-dossier-chips__outcome' }),
      chip(direction.toUpperCase(), { sm: true, active: true }),
      chip('RESULT', { sm: true }),
      el('span', { class: 'b-dossier-chips__pnl', style: { color: outcomeInk }, text: trade.pnl || '—' })),
    label('Execution · planned vs filled', 'b-dossier-grid__caption'),
    el('section', { class: 'b-dossier-grid', 'aria-label': 'Execution · planned vs filled · Target · Exit · actual · Risk' },
      metric('DATE', trade.journalDate, 'dots', 'violet'),
      metric('TIMEFRAME', trade.timeframe || '1M', 'clock', 'navy'),
      metric('ENTRY', trade.entry, 'plain'),
      metric('STOP', trade.stop, 'arrow', 'plum'),
      metric('TARGET', trade.target, 'target', 'teal'),
      metric('RISK', trade.risk, 'plain'),
      detailTile('STRATEGIES', el('strong', { class: 'b-dossier-tile__value b-dossier-tile__value--sm',
        text: strategies.join(' · ') || '—' }), 'rings', 'violet'),
      detailTile('TAGS', chips(tags), 'notes')),
    chartTile,
    tile({ tone: 'teal', pad: 'lg', class: 'b-dossier-note',
      attrs: { 'aria-label': 'Trade thesis · notes' } },
      motif('notes'), label('NOTES'),
      el('p', { class: 'b-dossier-prose', text: trade.note || 'No notes recorded.' })),
    el('footer', { class: 'b-dossier-actions' },
      ...[['Share result', 'share', 'share', ''], ['Duplicate', 'copy', 'duplicate', 'ghost'],
        ['Edit', 'pencil', 'edit', 'ghost'], ['Delete', 'trash', 'delete', 'quiet']]
        .filter(([, , key]) => actions[key])
        .map(([text, iconName, key, variant]) => btn(text, { icon: iconName, variant, onClick: actions[key],
          ariaLabel: key === 'delete' ? 'Delete dossier' : key === 'edit' ? 'Edit dossier' : null })),
      actions.copy ? btn('Copy summary', { icon: 'copy', variant: 'ghost', class: 'b-dossier-actions__aux', onClick: actions.copy }) : null));
  return root;
}
