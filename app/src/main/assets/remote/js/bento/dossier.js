/** One real dossier composition for every viewport. Only saved trade fields and
 * chart images are rendered; decorative graphics are never presented as data. */
import { api } from './actions.js';
import { btn, chip, circleBtn, el, hint, icon, label, mono, motif, openSheet, render, tile } from './kit.js';
import { dossierBadge, dossierMotif } from './dossier-art.js';
import { journalResultDirection } from './journal-result-direction.js';
import { formatRealisedPnl, tradeOutcome } from '../journal-values.js';

export function journalImageUrl(image) {
  const value = typeof image === 'string' ? image : image?.url || image?.src || '';
  return !value ? '' : /^(?:https?:|data:|blob:)/i.test(value) ? value : api.url(value);
}

/** Preserve the three editor slots (including empty ones) and legacy overflow. */
export function chartSlots(images) {
  const slots = [null, null, null], overflow = [];
  (images || []).forEach((image, index) => {
    if (!journalImageUrl(image)) return;
    const slot = Number.isInteger(image?.slot) ? image.slot : index;
    if (slot >= 0 && slot < 3 && !slots[slot]) slots[slot] = image;
    else overflow.push(image);
  });
  return [...slots, ...overflow];
}

export function dossierContent(trade, actions = {}) {
  const result = tradeOutcome(trade);
  const outcomeInk = result === 'WIN' ? 'var(--mint)' : result === 'LOSS' ? 'var(--rose)' : 'var(--accent)';
  const direction = String(trade.direction || '—');
  const rank = actions.rank || `#${String(trade.id || 0).padStart(2, '0')}`;
  const journal = String(actions.folderName || trade.journal || 'live').toUpperCase();
  const root = el('article', { class: 'b-dossier b-dossier--tiles', 'aria-label': `Trade dossier ${trade.pair || ''}` });
  const slots = chartSlots(trade.images);
  const imageCount = slots.filter(Boolean).length;
  const tags = String(trade.tags || '').split(',').map((tag) => tag.trim()).filter(Boolean);
  const strategies = [...new Set([...(trade.strategies || []), ...(trade.strategies?.length ? [] : String(trade.strategy || '').split(','))]
    .map((name) => String(name).trim()).filter(Boolean))];
  const value = (raw) => String(raw ?? '').trim() || '—';
  const detailTile = (name, content, kind, index) => tile({
    pad: 'sm', class: `b-dossier-tile b-dossier-tile--${kind}`,
    attrs: { role: 'group', 'aria-label': name, dataset: { dossierTile: kind } },
  }, dossierMotif(kind),
  el('div', { class: 'b-dossier-tile__top' }, dossierBadge(kind), mono(String(index).padStart(2, '0'), 'b-dossier-tile__index')),
  el('div', { class: 'b-dossier-tile__bottom' }, label(name), content));
  const metric = (name, raw, kind, index) => detailTile(name,
    el('strong', { class: 'b-dossier-tile__value', text: value(raw) }), kind, index);
  const chips = (list) => el('div', { class: 'b-dossier-tile__chips' },
    ...(list.length ? list : ['—']).map((name) => chip(name, { sm: true })));

  let selected = 0;
  const chartNames = ['1 MIN', '15 MIN', '1 HOUR'];
  const captions = ['1M', '15M', '1H'];
  const chartTile = tile({ tone: 'navy', pad: 'lg', class: 'b-dossier-chart',
    attrs: { 'aria-label': 'Chart evidence · saved journal snapshots' } });
  function moveChart(step, focusLabel) {
    selected = (selected + slots.length + step) % slots.length;
    paintChart();
    chartTile.querySelector(`button[aria-label="${focusLabel}"]`)?.focus({ preventScroll: true });
  }
  function viewChart(current) {
    const description = current.caption || `${trade.pair || 'Trade'} saved chart ${selected + 1}`;
    const picture = el('img', { src: journalImageUrl(current), alt: description });
    const viewport = el('div', { class: 'b-dossier-lightbox__viewport', tabindex: '0',
      'aria-label': 'Chart image viewport' }, picture);
    const zoom = btn('Actual size', { sm: true, variant: 'ghost', onClick: () => {
      const actual = viewport.classList.toggle('is-actual');
      zoom.setAttribute('aria-pressed', String(actual));
      zoom.querySelector('span').textContent = actual ? 'Fit to window' : 'Actual size';
    } });
    zoom.setAttribute('aria-pressed', 'false');
    picture.addEventListener('error', () => {
      render(viewport, hint('Could not load this chart. Check the link or try again.'));
      zoom.disabled = true;
    }, { once: true });
    const viewer = openSheet({ eyebrow: 'Chart evidence', title: description, stack: true,
      body: el('div', { class: 'b-dossier-lightbox__content' },
        el('div', { class: 'b-row' }, zoom), viewport) });
    viewer.panel.classList.add('b-dossier-lightbox');
  }
  function chartFrame(current) {
    const picture = el('img', { src: journalImageUrl(current),
      alt: current.caption || `${trade.pair || 'Trade'} saved chart ${selected + 1}` });
    const frame = el('div', { class: 'b-dossier-chart__frame' },
      el('button', { type: 'button', class: 'b-dossier-chart__image',
        'aria-label': 'Open image full screen', onClick: () => viewChart(current) }, picture),
      circleBtn('fullscreen', { label: 'Open image full screen', size: 'sm', variant: 'plain',
        onClick: () => viewChart(current) }));
    picture.addEventListener('error', () => {
      render(frame, el('div', { class: 'b-dossier-no-image' },
        icon('image', 38, { state: 'danger' }),
        el('strong', { text: 'Could not load this chart' }), hint('Check the link or try again.')));
    }, { once: true });
    return frame;
  }
  function paintChart() {
    const current = slots[selected];
    const chartName = chartNames[selected] || 'CHART';
    render(chartTile,
      motif('grid'),
      el('div', { class: 'b-dossier-section-head' },
        el('div', { class: 'b-dossier-section-title' }, dossierBadge('chart', 38), label(`CHARTS · ${imageCount}`)),
        el('div', { class: 'b-row' },
          mono(`${String(selected + 1).padStart(2, '0')} / ${String(slots.length).padStart(2, '0')}`),
          circleBtn('chevronLeft', { label: 'Previous chart', size: 'sm', onClick: () => moveChart(-1, 'Previous chart') }),
          circleBtn('chevronRight', { label: 'Next chart', size: 'sm', variant: 'accent', onClick: () => moveChart(1, 'Next chart') }))),
      label(`${String(selected + 1).padStart(2, '0')} · ${chartName}`, 'b-dossier-chart__label'),
      current ? chartFrame(current)
        : el('div', { class: 'b-dossier-no-image' }, icon('image', 44, { shape: 'flower', tone: 'sk' }),
          el('strong', { text: 'No chart snapshot' }), hint('Add your chart from Edit; no chart is invented here.')),
      el('div', { class: 'b-row b-row--between' }, mono(current?.caption || captions[selected] || 'CHART'),
        el('div', { class: 'b-dossier-chart__dots', 'aria-hidden': 'true' }, ...slots.map((_, i) => el('span', {
          class: i === selected ? 'is-active' : '',
        })))));
  }
  paintChart();

  // The artifact's Long mark: a trail that turns up into an arrow. `trend` is
  // the drawing tool (a bare diagonal with handles) and read as "a line".
  const directionIcon = direction.toLowerCase() === 'short' ? 'trendDown' : direction.toLowerCase() === 'long' ? 'trendUp' : null;
  const resultText = formatRealisedPnl(trade);
  const joinedResult = journalResultDirection(result, direction);
  render(root,
    el('div', { class: 'b-dossier-top' },
      actions.close ? circleBtn('chevronLeft', { label: 'Back', onClick: actions.close }) : el('span'),
      el('div', { class: 'b-dossier-top__center' },
        mono(`DOSSIER · ${rank} · ${journal}`, 'b-dossier-top__eyebrow'),
        el('strong', { text: `${trade.pair || 'Trade dossier'} · ${direction}` })),
      actions.close ? circleBtn('close', { label: 'Close dossier', onClick: actions.close }) : el('span')),
    el('div', { class: 'b-dossier-body' },
      el('div', { class: 'b-dossier-chips' },
        joinedResult || el('span', { class: 'b-dossier-chips__fallback' },
          chip(result, { sm: true, class: 'b-dossier-chips__outcome' }),
          el('span', { class: 'b-chip b-chip--sm b-chip--active b-dossier-chips__direction' },
            directionIcon ? icon(directionIcon, 15) : null, el('span', { text: direction.toUpperCase() }))),
        label('RESULT', 'b-dossier-chips__result'),
        el('span', { class: 'b-dossier-chips__pnl', style: { color: outcomeInk }, text: resultText })),
      el('section', { class: 'b-dossier-grid', 'aria-label': 'Execution · planned vs filled · Target · Risk' },
        metric('DATE', trade.journalDate, 'date', 1),
        metric('TIMEFRAME', trade.timeframe, 'time', 2),
        metric('ENTRY', trade.entry, 'entry', 3),
        metric('STOP', trade.stop, 'stop', 4),
        metric('TARGET', trade.target, 'target', 5),
        metric('RISK', trade.risk, 'risk', 6),
        detailTile('STRATEGIES', el('strong', { class: 'b-dossier-tile__value b-dossier-tile__value--sm',
          text: strategies.join(' · ') || '—' }), 'strategy', 7),
        detailTile('TAGS', chips(tags), 'tags', 8)),
      trade.exit ? tile({ pad: 'sm', class: 'b-dossier-exit', attrs: { 'aria-label': 'Exit · actual' } },
        label('EXIT · ACTUAL'), el('strong', { text: value(trade.exit) })) : null,
      chartTile,
      tile({ tone: 'teal', pad: 'lg', class: 'b-dossier-note',
        attrs: { 'aria-label': 'Trade thesis · notes' } },
        motif('notes'), el('div', { class: 'b-dossier-section-title' }, dossierBadge('notes', 38), label('NOTES')),
        el('p', { class: 'b-dossier-prose', text: trade.note || 'No notes recorded.' })),
      ...[['ENTRY REASON', trade.entryReason], ['EXIT REASON', trade.exitReason],
        ['EMOTION', trade.emotion], ['LESSON / MISTAKE', trade.mistake]]
        .filter(([, text]) => String(text || '').trim())
        .map(([title, text]) => tile({ pad: 'lg', class: 'b-dossier-extra' }, label(title),
          el('p', { class: 'b-dossier-prose', text }))),
      el('footer', { class: 'b-dossier-actions' },
        ...[['Share result', 'share', 'share', ''], ['Duplicate', 'copy', 'duplicate', 'violet'],
          ['Edit', 'pencil', 'edit', 'ghost'], ['Delete', 'trash', 'delete', 'quiet']]
          .filter(([, , key]) => actions[key])
          .map(([text, iconName, key, variant]) => btn(text, { icon: iconName, variant, onClick: actions[key],
            ariaLabel: key === 'delete' ? 'Delete dossier' : key === 'edit' ? 'Edit dossier' : null })),
        actions.copy ? btn('Copy summary', { icon: 'copy', variant: 'ghost', class: 'b-dossier-actions__aux', onClick: actions.copy }) : null)));
  return root;
}
