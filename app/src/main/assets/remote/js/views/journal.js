/**
 * Journal — trades, strategies, the Analyze numbers and the JSON backup.
 *
 * Reads and writes go through `JournalRepository` on the phone: the same table,
 * the same image folder, the same export shape. A trade added here appears in the
 * app's journal (and vice versa) because both sides observe the same Room flow —
 * the `journal.changed` push this page listens to is that flow firing.
 */

import { createAnalysis } from '../analysis.js';
import { api } from '../api.js';
import {
  button, card, chip, download, el, field, fmt, iconButton, meter, modal, mono, pill, render,
  sectionLabel, state, table, toast,
} from '../ui.js';

const OUTCOMES = ['WIN', 'LOSS', 'BE'];
const DIRECTIONS = ['Long', 'Short'];

export default async function journalView(ctx, container, feature) {
  const off = [];
  let analysis = null;
  function openAnalysis() {
    if (analysis) return;
    const original = [...container.children].map((node) => [node, node.style.display]);
    original.forEach(([node]) => { node.style.display = 'none'; });
    const target = el('div'); container.append(target);
    analysis = createAnalysis(target, { trades, strategies, bus: ctx.bus, onTrade: openTrade, onBack: () => {
      analysis?.destroy(); analysis = null; target.remove(); original.forEach(([node, display]) => { node.style.display = display; });
    } });
  }

  let trades = [];
  let strategies = [];
  let pairOptions = [];
  let stats = null;
  let filterPair = '';
  let filterOutcome = '';
  let searchText = '';
  const tradeRows = el('div', { class: 'journal-trades' });
  const searchField = field({ label: 'Search trades', placeholder: 'Search note, tag or strategy', onInput: (value) => { searchText = value.toLowerCase(); renderTrades(); } });

  const statsRoot = el('div', { class: 'stack' });
  const listRoot = el('div', { class: 'stack' });
  const strategyRoot = el('div', { class: 'stack' });
  const backupRoot = el('div', { class: 'row row--wrap' });

  render(container,
    el('div', { class: 'journal-heading' }, sectionLabel('—', 'Journal'), el('h1', { class: 'display', text: 'Trade dossiers' })),
    card({ title: 'Net result · All time', rune: '𐰴' }, statsRoot),
    searchField,
    card({ title: 'Trades', rune: '𐰴', actions: el('div', { class: 'row' }, backupRoot, addButton()) }, listRoot),
    card({ title: 'Strategies', rune: '𐰴', actions: addStrategyButton() }, strategyRoot));

  async function load() {
    render(listRoot, state({ title: 'Loading the journal', spin: true }));
    try {
      const [tradePayload, strategyPayload, pairPayload, statsPayload] = await Promise.all([
        api.get('/api/journal/trades'),
        api.get('/api/journal/strategies'),
        api.get('/api/journal/pairs'),
        api.get('/api/journal/stats'),
      ]);
      trades = tradePayload.trades || [];
      strategies = (strategyPayload.strategies || []).map((strategy) => strategy.name);
      pairOptions = pairPayload.pairs || [];
      stats = statsPayload;
      paint();
    } catch (error) {
      render(listRoot, state({ title: 'Could not load the journal', text: error.message, tone: 'error' }));
    }
  }

  function paint() {
    render(listRoot, tradeRows);
    renderStats();
    renderFilters();
    renderTrades();
    renderStrategies();
    analysis?.refresh({ trades, strategies });
  }

  // ------------------------------------------------------------------ stats

  function renderStats() {
    if (!stats) return;
    const decided = (stats.wins || 0) + (stats.losses || 0);
    const analysis = el('details', { class: 'journal-analysis' }, el('summary', { text: 'Analyze · Detailed statistics' }));
    render(analysis, el('summary', { text: 'Analyze · Detailed statistics' }),
      el('div', { class: 'grid grid--3' },
        statCell('Trades', fmt.number(stats.trades)),
        statCell('Win rate', stats.winRate === null || stats.winRate === undefined ? '—' : `${stats.winRate}%`),
        statCell('Net', fmt.signed(stats.net), toneOfValue(stats.net)),
        statCell('Profit factor', stats.profitFactor === null ? '—' : Number(stats.profitFactor).toFixed(2)),
        statCell('Expectancy', stats.expectancy === null ? '—' : fmt.signed(stats.expectancy)),
        statCell('Streak', stats.currentStreak || '—')),
      el('div', { class: 'row row--wrap' },
        chip(`${stats.wins} wins`, { tone: 'up' }),
        chip(`${stats.losses} losses`, { tone: 'red' }),
        chip(`${stats.breakeven} break-even`),
        chip(`${stats.longCount} long · ${stats.shortCount} short`),
        chip(`best win streak ${stats.bestWinStreak}`, { tone: 'up' }),
        chip(`worst loss streak ${stats.worstLossStreak}`, { tone: 'red' })),
      el('div', { class: 'stack', style: { gap: '4px' } },
        mono('decided trades'),
        meter(decided ? stats.wins / decided : 0, 'up')),
      equityCurve(stats.equity || []),
      bucketTable('By strategy', stats.strategyBuckets || []),
      bucketTable('By instrument', stats.pairBuckets || []),
      bestWorst(stats));
    render(statsRoot,
      el('div', { class: 'journal-summary' },
        mono(`Net result · ${trades.length} trades · All time`),
        el('div', { class: `journal-summary__net ${toneOfValue(stats.net)}`, text: `${fmt.signed(stats.net)} USD` }),
        meter(decided ? stats.wins / decided : 0, 'up'),
        el('div', { class: 'grid grid--3' }, statCell('Trades', String(trades.length)), statCell('Win rate', stats.winRate == null ? '—' : `${stats.winRate}%`), statCell('W / L / BE', `${stats.wins || 0} / ${stats.losses || 0} / ${stats.breakeven || 0}`))),
      button('Analyze', { icon: 'chart', onClick: openAnalysis }),
      analysis);
  }

  function statCell(label, value, tone = '') {
    return el('div', { class: 'stat' },
      mono(label),
      el('span', { class: `stat__value${tone ? ` ${tone}` : ''}`, text: String(value) }));
  }

  function toneOfValue(value) {
    const number = Number(value);
    if (!Number.isFinite(number) || number === 0) return '';
    return number > 0 ? 'up' : 'down';
  }

  function equityCurve(equity) {
    const box = el('div', { class: 'stack', style: { gap: '4px' } }, mono('equity curve'));
    if (equity.length < 2) return box;
    const canvas = el('canvas', {
      style: { width: '100%', height: '90px', background: 'var(--panel-2)', border: '1px solid var(--line)', borderRadius: '4px' },
    });
    box.appendChild(canvas);
    window.requestAnimationFrame(() => {
      const ratio = window.devicePixelRatio || 1;
      const width = canvas.clientWidth || 600;
      const height = 90;
      canvas.width = width * ratio;
      canvas.height = height * ratio;
      const context = canvas.getContext('2d');
      context.setTransform(ratio, 0, 0, ratio, 0, 0);
      const low = Math.min(...equity);
      const high = Math.max(...equity);
      const span = high - low || 1;
      const css = getComputedStyle(document.body);
      context.strokeStyle = css.getPropertyValue('--up').trim() || '#3bc47a';
      context.lineWidth = 1.4;
      context.beginPath();
      equity.forEach((value, index) => {
        const x = (index / (equity.length - 1)) * (width - 8) + 4;
        const y = height - 6 - ((value - low) / span) * (height - 14);
        if (index === 0) context.moveTo(x, y);
        else context.lineTo(x, y);
      });
      context.stroke();
      const zeroY = height - 6 - ((0 - low) / span) * (height - 14);
      if (zeroY > 0 && zeroY < height) {
        context.strokeStyle = css.getPropertyValue('--line-strong').trim() || 'rgba(233,228,214,0.3)';
        context.setLineDash([4, 4]);
        context.beginPath();
        context.moveTo(4, zeroY);
        context.lineTo(width - 4, zeroY);
        context.stroke();
      }
    });
    return box;
  }

  function bucketTable(label, buckets) {
    if (!buckets.length) return null;
    return el('div', { class: 'stack', style: { gap: '6px' } },
      mono(label),
      table({
        columns: [
          { key: 'label', label: '' },
          { key: 'count', label: 'Trades', numeric: true },
          { key: 'wins', label: 'W', numeric: true },
          { key: 'losses', label: 'L', numeric: true },
          { key: 'pnl', label: 'Net', numeric: true },
          { key: 'share', label: 'Share', numeric: true },
        ],
        rows: buckets,
        render: (bucket) => {
          const total = buckets.reduce((sum, entry) => sum + (entry.count || 0), 0) || 1;
          return {
            label: bucket.label,
            count: bucket.count,
            wins: bucket.wins,
            losses: bucket.losses,
            pnl: el('span', { class: toneOfValue(bucket.pnl), text: fmt.signed(bucket.pnl) }),
            share: `${Math.round(((bucket.count || 0) / total) * 100)}%`,
          };
        },
      }));
  }

  function bestWorst(data) {
    if (!data.best && !data.worst) return null;
    return el('div', { class: 'grid grid--2' },
      data.best
        ? el('div', { class: 'kv' }, mono('best trade'),
          el('span', { class: 'kv__v up', text: `${data.best.pair} ${fmt.signed(data.best.pnl)} · ${data.best.date}` }))
        : null,
      data.worst
        ? el('div', { class: 'kv' }, mono('worst trade'),
          el('span', { class: 'kv__v down', text: `${data.worst.pair} ${fmt.signed(data.worst.pnl)} · ${data.worst.date}` }))
        : null);
  }

  // ------------------------------------------------------------------ trades

  function renderFilters() {
    const outcomes = ['', ...OUTCOMES];
    const filterRow = el('div', { class: 'row row--wrap' },
      mono('filter'),
      chip('all pairs', {
        active: !filterPair,
        onClick: () => { filterPair = ''; renderFilters(); renderTrades(); },
      }),
      ...[...new Set(trades.map((trade) => trade.pair))].slice(0, 8).map((pair) => chip(pair, {
        active: filterPair === pair,
        onClick: () => { filterPair = filterPair === pair ? '' : pair; renderFilters(); renderTrades(); },
      })),
      ...outcomes.map((outcome) => chip(outcome || 'all outcomes', {
        active: filterOutcome === outcome,
        onClick: () => { filterOutcome = outcome; renderFilters(); renderTrades(); },
      })));
    const existing = listRoot.querySelector('[data-filters]');
    if (existing) existing.replaceWith(filterRow);
    else listRoot.prepend(filterRow);
    filterRow.dataset.filters = 'true';
  }

  function visibleTrades() {
    return trades.filter((trade) =>
      (!filterPair || trade.pair === filterPair) &&
      (!filterOutcome || trade.outcome === filterOutcome) &&
      (!searchText || `${trade.pair} ${trade.note || ''} ${trade.tags || ''} ${(trade.strategies || []).join(' ')} ${trade.strategy || ''}`.toLowerCase().includes(searchText)));
  }

  function renderTrades() {
    const rows = visibleTrades();
    render(tradeRows);
    if (!rows.length) {
      render(tradeRows, state({ title: trades.length ? 'No trade matches that filter' : 'The journal is empty', action: button('New trade', { icon: 'plus', onClick: () => openEditor(null) }) }));
      return;
    }
    render(tradeRows, rows.map((trade) => el('article', { class: 'journal-trade' },
      el('div', { class: 'row row--wrap' }, pill(trade.outcome || trade.result), chip(trade.direction, { tone: trade.direction === 'Short' ? 'red' : 'up' }), el('span', { class: 'grow' }), mono(`#${trade.id}`), iconButton('plus', { title: 'Duplicate', onClick: () => duplicate(trade) })),
      el('div', { class: 'row row--wrap journal-trade__title' }, el('h2', { text: trade.pair }), el('span', { class: 'grow' }), el('span', { class: toneOfValue(trade.pnlValue), text: trade.pnlValue == null ? '—' : `${fmt.signed(trade.pnlValue)} USD` })),
      el('div', { class: 'row row--wrap' }, el('span', { class: 'red', text: (trade.strategies || []).join(' · ') || trade.strategy || '—' }), mono(trade.journalDate || fmt.date(trade.createdAt))),
      sectionLabel('', `Charts · ${(trade.images || []).length}`),
      el('div', { class: 'journal-charts' }, (trade.images || []).map((image) => el('button', { class: 'journal-thumb', title: 'Open trade and charts', onClick: () => openTrade(trade) }, el('img', { src: image.url?.startsWith('/') ? api.url(image.url) : image.url, alt: image.caption || 'Chart', loading: 'lazy' }))), button('Add image', { variant: 'ghost', icon: 'plus', onClick: () => openEditor(trade) })),
      trade.note ? el('div', { class: 'journal-note', dir: 'auto' }, mono('Notes'), el('p', { text: trade.note, dir: 'auto' })) : null,
      el('div', { class: 'row row--wrap' }, button('View dossier', { icon: 'eye', onClick: () => openTrade(trade) }), button('Edit', { variant: 'ghost', icon: 'copy', onClick: () => openEditor(trade) }), button('Delete', { variant: 'ghost', icon: 'trash', onClick: () => remove(trade) }))
    )));
  }

  function openTrade(trade) {
    const images = (trade.images || []).map((image) => el('img', {
      src: image.url?.startsWith('/') ? api.url(image.url) : image.url,
      alt: image.caption || 'Journal image',
      title: image.caption || '',
    }));
    modal({
      title: `${trade.pair} · ${trade.direction}`,
      rune: '𐰴',
      body: [
        el('div', { class: 'trade-detail' },
          kvCell('Date', trade.journalDate),
          kvCell('Timeframe', trade.timeframe || '—'),
          kvCell('Entry', trade.entry || '—'),
          kvCell('Exit', trade.exit || '—'),
          kvCell('P/L', trade.pnl || '—'),
          kvCell('Risk', trade.risk || '—'),
          kvCell('Result', trade.result),
          kvCell('Emotion', trade.emotion || '—'),
          kvCell('Strategies', (trade.strategies || []).join(', ') || '—'),
          kvCell('Tags', trade.tags || '—'),
          kvCell('Entry reason', trade.entryReason || '—'),
          kvCell('Exit reason', trade.exitReason || '—'),
          kvCell('Mistake', trade.mistake || '—'),
          kvCell('Note', trade.note || '—')),
        images.length ? el('div', { class: 'trade-images' }, images) : null,
        mono(`stored ${fmt.dateTime(trade.createdAt)} · id ${trade.id}`),
      ],
      actions: [
        button('Duplicate', { variant: 'ghost', icon: 'plus', onClick: () => duplicate(trade) }),
        button('Edit', { icon: 'copy', onClick: () => openEditor(trade) }),
      ],
    });
  }

  function kvCell(key, value) {
    return el('div', { class: 'kv' }, el('span', { class: 'kv__k', text: key }), el('span', { class: 'kv__v', text: value }));
  }

  async function duplicate(trade) {
    try {
      await api.post(`/api/journal/trades/${trade.id}/duplicate`);
      toast('Trade duplicated', { tone: 'ok' });
    } catch (error) {
      toast(error.message, { tone: 'error' });
    }
  }

  async function remove(trade) {
    try {
      await api.del(`/api/journal/trades/${trade.id}`);
      toast(`Deleted the ${trade.pair} trade`, { tone: 'ok' });
    } catch (error) {
      toast(error.message, { tone: 'error' });
    }
  }

  function addButton() {
    return button('Add trade', { icon: 'plus', onClick: () => openEditor(null) });
  }

  function openEditor(trade) {
    const draft = {
      pair: trade?.pair || pairOptions[0] || '',
      direction: trade?.direction || 'Long',
      result: trade?.result || 'BE',
      entry: trade?.entry || '',
      exit: trade?.exit || '',
      pnl: trade?.pnl || '',
      timeframe: trade?.timeframe || '',
      risk: trade?.risk || '',
      strategy: (trade?.strategies || []).join(', '),
      note: trade?.note || '',
      entryReason: trade?.entryReason || '',
      exitReason: trade?.exitReason || '',
      emotion: trade?.emotion || '',
      mistake: trade?.mistake || '',
      tags: trade?.tags || '',
      journalDate: trade?.journalDate || new Date().toISOString().slice(0, 10),
    };
    const images = [...(trade?.images || [])];
    let upload = null;

    const imageList = el('div', { class: 'trade-images' });
    const paintImages = () => {
      render(imageList, images.map((image, index) => el('div', { class: 'stack', style: { gap: '4px' } },
        el('img', {
          src: image.url?.startsWith('/') ? api.url(image.url) : image.src,
          alt: image.caption || 'Journal image',
        }),
        iconButton('trash', {
          title: 'Remove image',
          danger: true,
          onClick: () => { images.splice(index, 1); paintImages(); },
        }))));
    };
    paintImages();

    const fileInput = el('input', {
      type: 'file',
      accept: 'image/*',
      onChange: (event) => {
        const file = event.target.files?.[0];
        if (!file) return;
        const reader = new FileReader();
        reader.onload = () => {
          upload = String(reader.result || '');
          toast('Image staged — it is compressed on the phone when you save', { tone: 'ok' });
        };
        reader.readAsDataURL(file);
      },
    });

    const strategyField = field({
      label: 'Strategies (comma separated)',
      value: draft.strategy,
      onInput: (value) => { draft.strategy = value; },
    });

    const body = el('div', { class: 'stack' },
      el('div', { class: 'grid grid--2' },
        field({
          label: 'Instrument',
          value: draft.pair,
          options: [...new Set([...pairOptions, ...(trade ? [trade.pair] : [])])].map((pair) => [pair, pair]),
          onChange: (value) => { draft.pair = value; },
        }),
        field({
          label: 'Side',
          value: draft.direction,
          options: DIRECTIONS.map((direction) => [direction, direction]),
          onChange: (value) => { draft.direction = value; },
        }),
        field({ label: 'Entry', value: draft.entry, onInput: (value) => { draft.entry = value; } }),
        field({ label: 'Exit', value: draft.exit, onInput: (value) => { draft.exit = value; } }),
        field({ label: 'P/L', value: draft.pnl, onInput: (value) => { draft.pnl = value; } }),
        field({
          label: 'Result',
          value: draft.result,
          options: OUTCOMES.map((outcome) => [outcome, outcome]),
          onChange: (value) => { draft.result = value; },
        }),
        field({ label: 'Timeframe', value: draft.timeframe, placeholder: '15m', onInput: (value) => { draft.timeframe = value; } }),
        field({ label: 'Risk', value: draft.risk, placeholder: '1%', onInput: (value) => { draft.risk = value; } }),
        field({ label: 'Date', value: draft.journalDate, placeholder: 'yyyy-mm-dd', onInput: (value) => { draft.journalDate = value; } }),
        field({ label: 'Tags', value: draft.tags, onInput: (value) => { draft.tags = value; } })),
      strategyField,
      strategies.length
        ? el('div', { class: 'row row--wrap' }, strategies.map((name) => chip(name, {
          onClick: () => {
            const current = draft.strategy.split(',').map((entry) => entry.trim()).filter(Boolean);
            draft.strategy = current.includes(name)
              ? current.filter((entry) => entry !== name).join(', ')
              : [...current, name].join(', ');
            strategyField.input.value = draft.strategy;
          },
        })))
        : null,
      field({ label: 'Note', value: draft.note, rows: 2, onInput: (value) => { draft.note = value; } }),
      el('div', { class: 'grid grid--2' },
        field({ label: 'Entry reason', value: draft.entryReason, rows: 2, onInput: (value) => { draft.entryReason = value; } }),
        field({ label: 'Exit reason', value: draft.exitReason, rows: 2, onInput: (value) => { draft.exitReason = value; } }),
        field({ label: 'Emotion', value: draft.emotion, onInput: (value) => { draft.emotion = value; } }),
        field({ label: 'Mistake', value: draft.mistake, onInput: (value) => { draft.mistake = value; } })),
      sectionLabel('', 'Images'),
      imageList,
      el('div', { class: 'row row--wrap' },
        fileInput,
        button('Add image URL', {
          variant: 'quiet',
          icon: 'link',
          onClick: () => {
            const url = window.prompt('Image URL');
            if (url) {
              images.push({ src: url, url, caption: '' });
              paintImages();
            }
          },
        })));

    const dialog = modal({
      title: trade ? `Edit trade #${trade.id}` : 'New trade',
      rune: '𐰴',
      body,
      actions: [
        button('Cancel', { variant: 'quiet', onClick: () => dialog.close() }),
        button(trade ? 'Save changes' : 'Add trade', {
          icon: 'check',
          onClick: async (event) => {
            const target = event.currentTarget;
            target.disabled = true;
            const payload = {
              ...draft,
              strategies: draft.strategy.split(',').map((entry) => entry.trim()).filter(Boolean),
              images: images.map((image) => ({
                src: image.src,
                caption: image.caption || '',
                slot: image.slot ?? null,
              })),
            };
            if (upload) payload.imageDataUrl = upload;
            try {
              if (trade) await api.put(`/api/journal/trades/${trade.id}`, payload);
              else await api.post('/api/journal/trades', payload);
              dialog.close();
              toast(trade ? 'Trade saved' : 'Trade added', { tone: 'ok' });
            } catch (error) {
              toast(error.message, { tone: 'error', title: 'Rejected' });
              target.disabled = false;
            }
          },
        }),
      ],
    });
  }

  // -------------------------------------------------------------- strategies

  function renderStrategies() {
    render(strategyRoot,
      strategies.length
        ? el('div', { class: 'row row--wrap' }, strategies.map((name) => el('span', { class: 'row', style: { gap: '4px' } },
          chip(name),
          iconButton('trash', { title: `Delete ${name}`, danger: true, onClick: () => deleteStrategy(name) }))))
        : state({ title: 'No strategies yet', text: 'Strategies group trades in the Analyze buckets.' }));
  }

  function addStrategyButton() {
    return button('Add strategy', {
      variant: 'ghost',
      icon: 'plus',
      onClick: () => {
        const name = window.prompt('Strategy name');
        if (!name) return;
        api.post('/api/journal/strategies', { name: name.trim() })
          .then(() => toast(`Strategy '${name.trim()}' added`, { tone: 'ok' }))
          .catch((error) => toast(error.message, { tone: 'error' }));
      },
    });
  }

  async function deleteStrategy(name) {
    try {
      await api.del(`/api/journal/strategies/${encodeURIComponent(name)}`);
      toast(`Strategy '${name}' deleted`, { tone: 'ok' });
    } catch (error) {
      toast(error.message, { tone: 'error' });
    }
  }

  // ------------------------------------------------------------------ backup

  render(backupRoot,
    button('Export', {
      variant: 'quiet',
      icon: 'download',
      onClick: async (event) => {
        event.currentTarget.disabled = true;
        try {
          const text = await api.text('/api/journal/export');
          download(`yildirim-journal-${new Date().toISOString().slice(0, 10)}.json`, text);
          toast('Journal exported', { tone: 'ok' });
        } catch (error) {
          toast(error.message, { tone: 'error' });
        } finally {
          event.currentTarget.disabled = false;
        }
      },
    }),
    button('Import', {
      variant: 'quiet',
      icon: 'upload',
      onClick: () => {
        const input = el('input', {
          type: 'file',
          accept: 'application/json,.json',
          style: { display: 'none' },
          onChange: async (event) => {
            const file = event.target.files?.[0];
            if (!file) return;
            try {
              const text = await file.text();
              const result = await api.post('/api/journal/import', JSON.parse(text));
              toast(result.message || 'Imported', { tone: 'ok' });
              await load();
            } catch (error) {
              toast(error.message, { tone: 'error', title: 'Import failed' });
            }
          },
        });
        document.body.appendChild(input);
        input.click();
        input.remove();
      },
    }));

  off.push(ctx.bus.on('journal.changed', async (data) => {
    if (!data) return;
    trades = data.trades || trades;
    renderFilters();
    renderTrades();
    try {
      stats = await api.get('/api/journal/stats');
      renderStats();
    } catch {
      /* the list is already up to date; stats follow on the next change */
    }
  }));

  off.push(ctx.bus.on('strategies.changed', (data) => {
    if (!data) return;
    strategies = (data.strategies || []).map((strategy) => strategy.name);
    renderStrategies();
  }));

  await load();

  return () => { analysis?.destroy(); off.forEach((dispose) => dispose()); };
}

function header(feature) {
  return el('div', { class: 'stack', style: { gap: '4px' } },
    sectionLabel(feature.rune || '𐰴', feature.title || 'Journal'),
    el('div', { class: 'row row--wrap' },
      el('span', { class: 'hint grow', text: feature.summary || '' }),
      pill(`mirrors ${feature.screen || 'JournalScreen'}`)));
}
