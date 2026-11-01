/**
 * Journal — trades, strategies, the Analyze numbers and the JSON backup.
 *
 * Reads and writes go through `JournalRepository` on the phone: the same table,
 * the same image folder, the same export shape. A trade added here appears in the
 * app's journal (and vice versa) because both sides observe the same Room flow —
 * the `journal.changed` push this page listens to is that flow firing.
 */

import { openShareCard } from '../share-card.js';
import { api } from '../api.js';
import {
  button, card, chip, download, el, field, fmt, icon, iconButton, meter, modal, mono, pill, render,
  sectionLabel, state, toast,
} from '../ui.js';

const OUTCOMES = ['WIN', 'LOSS', 'BE'];
const DIRECTIONS = ['Long', 'Short'];

export default async function journalView(ctx, container, feature) {
  const off = [];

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
  }

  // ------------------------------------------------------------------ stats

  function renderStats() {
    if (!stats) return;
    const decided = (stats.wins || 0) + (stats.losses || 0);
    render(statsRoot,
      el('div', { class: 'journal-summary' },
        mono(`Net result · ${trades.length} trades · All time`),
        el('div', { class: `journal-summary__net ${toneOfValue(stats.net)}`, text: `${fmt.signed(stats.net)} USD` }),
        meter(decided ? stats.wins / decided : 0, 'up'),
        el('div', { class: 'grid grid--3' }, statCell('Trades', String(trades.length)), statCell('Win rate', stats.winRate == null ? '—' : `${stats.winRate}%`), statCell('W / L / BE', `${stats.wins || 0} / ${stats.losses || 0} / ${stats.breakeven || 0}`))),
      // The numbers live on their own page, so this is a link, not a mode: one
      // analysis in the dashboard, and the journal stays a table of trades.
      button('Open analysis', { icon: 'chart', onClick: () => { location.hash = '#/analysis'; } }));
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

  /**
   * The journal's own order, and the same one the phone uses: newest journal date first.
   * The number on a dossier is its place in this list, never its database row — a row id
   * keeps counting after a delete, which is why a journal that had one trade removed
   * started its next trade at #02.
   */
  function orderedTrades() {
    const effectiveDate = (trade) => trade.journalDate || fmt.date(trade.createdAt) || '';
    return [...trades].sort((a, b) =>
      String(effectiveDate(b)).localeCompare(String(effectiveDate(a))) ||
      (b.createdAt || 0) - (a.createdAt || 0) ||
      (b.id || 0) - (a.id || 0));
  }

  /** Dossier numbers for the whole journal: filtering never renumbers a trade. */
  function dossierNumbers() {
    return new Map(orderedTrades().map((trade, index) => [trade.id, index + 1]));
  }

  function dossierNumber(numbers, trade) {
    return String(numbers.get(trade.id) || 0).padStart(2, '0');
  }

  function visibleTrades() {
    return orderedTrades().filter((trade) =>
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
    // One dossier is one line of the journal: number, pair and the trade's own facts on
    // the header row, then its charts side by side across the full width — big enough to
    // read without opening the trade. The styles are the page's own; only the layout moved.
    const numbers = dossierNumbers();
    render(tradeRows, rows.map((trade) => tradeRow(trade, numbers)));
  }

  /** One dossier, on one line: the number and the trade's facts, then its charts. */
  function tradeRow(trade, numbers) {
    const images = trade.images || [];
    return el('article', { class: 'journal-trade' },
      el('div', { class: 'journal-trade__line' },
        el('span', { class: 'journal-trade__number', text: `#${dossierNumber(numbers, trade)}` }),
        el('h2', { class: 'journal-trade__pair', text: trade.pair }),
        pill(trade.outcome || trade.result),
        chip(trade.direction, { tone: trade.direction === 'Short' ? 'red' : 'up' }),
        el('span', { class: 'journal-trade__strategies', text: (trade.strategies || []).join(' · ') || trade.strategy || '—' }),
        mono(trade.journalDate || fmt.date(trade.createdAt)),
        el('span', { class: 'grow' }),
        el('span', { class: `journal-trade__pnl ${toneOfValue(trade.pnlValue)}`, text: trade.pnlValue == null ? '—' : `${fmt.signed(trade.pnlValue)} USD` }),
        iconButton('plus', { title: 'Duplicate', onClick: () => duplicate(trade) })),
      el('div', { class: `journal-charts${images.length ? '' : ' journal-charts--empty'}` },
        images.length
          ? images.map((image, index) => chartFigure(image, index))
          : mono('No charts attached — Edit adds the 1m / 15m / 1h screenshots')),
      trade.note ? el('div', { class: 'journal-note', dir: 'auto' }, mono('Notes'), el('p', { text: trade.note, dir: 'auto' })) : null,
      el('div', { class: 'row row--wrap' },
        button('Share', { variant: 'ghost', icon: 'share', onClick: () => openShareCard(trade) }),
        button('View dossier', { icon: 'eye', onClick: () => openTrade(trade) }),
        button('Edit', { variant: 'ghost', icon: 'copy', onClick: () => openEditor(trade) }),
        button('Add image', { variant: 'ghost', icon: 'plus', onClick: () => openEditor(trade) }),
        button('Delete', { variant: 'ghost', icon: 'trash', onClick: () => remove(trade) })),
    );
  }

  /** One chart of a dossier row: the picture, then its slot and caption. */
  function chartFigure(image, index) {
    return el('figure', { class: 'journal-chart' },
      el('button', {
        class: 'journal-thumb', type: 'button', title: 'View full-size chart',
        onClick: () => openImage(image),
      }, el('img', { src: imageUrl(image), alt: image.caption || 'Chart', loading: 'lazy' })),
      el('figcaption', { class: 'journal-chart__label' },
        mono(chartSlotLabel(image, index)),
        image.caption ? el('span', { class: 'journal-chart__caption', text: image.caption, dir: 'auto' }) : null));
  }

  /** `01 · 1 MIN` — the same slot names the phone's card prints. */
  function chartSlotLabel(image, index) {
    const names = ['1 MIN', '15 MIN', '1 H'];
    const slot = Number.isInteger(image?.slot) && image.slot >= 0 ? image.slot : index;
    return `${String(slot + 1).padStart(2, '0')} · ${names[slot] || 'CHART'}`;
  }

  function imageUrl(image) {
    const source = image.url || image.src || '';
    return source.startsWith('/') ? api.url(source) : source;
  }

  function openImage(image) {
    const source = imageUrl(image);
    if (!source) return;
    const picture = el('img', { src: source, alt: image.caption || 'Journal chart' });
    const viewport = el('div', { class: 'journal-image-viewer' }, picture);
    const sizeButton = button('Actual size', { variant: 'ghost', onClick: () => {
      const actual = viewport.classList.toggle('journal-image-viewer--actual');
      sizeButton.querySelector('span').textContent = actual ? 'Fit to window' : 'Actual size';
      sizeButton.setAttribute('aria-pressed', String(actual));
    } });
    sizeButton.setAttribute('aria-pressed', 'false');
    picture.addEventListener('error', () => {
      render(viewport, state({ title: 'Could not load the image', text: 'Close this viewer and try again.', tone: 'error' }));
      sizeButton.disabled = true;
    }, { once: true });
    const viewer = modal({
      title: image.caption || 'Journal chart',
      body: [el('div', { class: 'row row--wrap' }, sizeButton), viewport],
    });
    viewer.node.querySelector('.modal').classList.add('modal--image');
  }

  function openTrade(trade) {
    const images = (trade.images || []).map((image) => el('button', {
      class: 'journal-thumb', type: 'button',
      title: 'View full-size chart', 'aria-label': image.caption || 'View full-size chart',
      onClick: () => openImage(image),
    }, el('img', { src: imageUrl(image), alt: image.caption || 'Journal image', loading: 'lazy' })));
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
        button('Share', { variant: 'ghost', icon: 'share', onClick: () => openShareCard(trade) }),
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
    // JournalTradeForm on Android is the source of truth for fields and defaults.
    const now = new Date();
    const localDate = `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(now.getDate()).padStart(2, '0')}`;
    const draft = {
      pair: trade?.pair || pairOptions[0] || '',
      journalDate: trade?.journalDate || localDate,
      direction: trade?.direction || 'Long',
      result: trade?.outcome || trade?.result || 'WIN',
      pnl: trade?.pnl || '', tags: trade?.tags || '', note: trade?.note || '',
    };
    const selected = new Set(trade ? (trade.strategies || []) : strategies.slice(0, 1));
    const slots = [null, null, null], overflow = [];
    (trade?.images || []).forEach((image, index) => {
      const slot = image.slot ?? index;
      if (slot >= 0 && slot < 3 && !slots[slot]) slots[slot] = { ...image, slot };
      else overflow.push({ ...image });
    });
    const revisions = [0, 0, 0];
    const pending = new Set();
    const error = el('div', { class: 'journal-editor__error', role: 'alert' });
    const fail = (text) => { error.textContent = text; };
    const choiceRow = (names, key) => {
      const row = el('div', { class: 'row row--wrap' });
      const paint = () => render(row, names.map((name) => chip(name, {
        active: draft[key] === name, onClick: () => { draft[key] = name; paint(); },
      })));
      paint(); return row;
    };
    const strategyRow = el('div', { class: 'row row--wrap' });
    const paintStrategies = () => render(strategyRow, [...new Set([...strategies, ...selected])].map((name) => chip(name, {
      active: selected.has(name), onClick: () => {
        if (selected.has(name)) selected.delete(name); else selected.add(name);
        paintStrategies();
      },
    })));
    paintStrategies();
    const quickStrategy = field({ label: 'Quick add strategy', placeholder: 'e.g. Supply zone' });
    const addStrategy = button('+ Add', { variant: 'ghost', onClick: async () => {
      const name = quickStrategy.input.value.trim();
      if (!name) return;
      addStrategy.disabled = true;
      try {
        await api.post('/api/journal/strategies', { name });
        if (!strategies.includes(name)) strategies.push(name);
        selected.add(name); quickStrategy.input.value = ''; fail('');
        paintStrategies(); renderStrategies();
      } catch (err) { fail(err.message); }
      finally { addStrategy.disabled = false; }
    } });
    const imageCards = slots.map((_, index) => {
      const preview = el('div', { class: 'journal-editor__preview' });
      const caption = field({ label: 'Caption · 0/120', value: slots[index]?.caption || '', onInput: (value) => {
        const clean = value.slice(0, 120);
        caption.input.value = clean;
        caption.querySelector('.field__label').textContent = `Caption · ${clean.length}/120`;
        if (slots[index]) slots[index].caption = clean;
      } });
      caption.input.maxLength = 120;
      caption.querySelector('.field__label').textContent = `Caption · ${caption.input.value.length}/120`;
      const paintPreview = () => render(preview, slots[index]
        ? el('button', { class: 'journal-thumb', type: 'button', title: 'View full-size chart', onClick: () => openImage(slots[index]) },
          el('img', { src: imageUrl(slots[index]), alt: caption.input.value || 'Journal chart' }))
        : mono('no image'));
      const link = field({ label: 'Or paste image link', placeholder: 'https://…',
        value: /^https?:\/\//i.test(slots[index]?.src || '') ? slots[index].src : '',
        onInput: (value) => {
          revisions[index]++;
          const source = value.trim();
          slots[index] = /^https?:\/\//i.test(source) ? { src: source, caption: caption.input.value, slot: index } : null;
          paintPreview();
        },
      });
      // A styled drop target replaces the browser's bare "Choose file" control:
      // the native input stays behind it so the keyboard and screen readers work.
      const dropTitle = el('span', { class: 'journal-drop__title', text: 'Choose chart image' });
      const dropHint = el('span', { class: 'journal-drop__hint', text: 'PNG or JPG · up to 3 MB · drop it here' });
      const dropAction = el('span', { class: 'journal-drop__action', text: 'Browse' });
      const drop = el('label', { class: 'journal-drop' },
        el('span', { class: 'journal-drop__icon' }, icon('upload', 16)),
        el('span', { class: 'journal-drop__body' }, dropTitle, dropHint),
        dropAction);
      const file = el('input', {
        type: 'file',
        class: 'journal-drop__input',
        accept: 'image/*',
        'aria-label': `Choose file for chart ${index + 1}`,
        onChange: (event) => readImage(event.target.files?.[0]),
      });
      drop.appendChild(file);
      const readImage = (picked) => {
        if (!picked) return;
        const revision = ++revisions[index];
        const reader = new FileReader(); pending.add(reader);
        reader.onload = () => {
          if (revisions[index] !== revision) return;
          const src = String(reader.result || '');
          if (src.length > 4_000_000) { fail('Image too large — choose a file smaller than 3 MB.'); return; }
          slots[index] = { src, caption: caption.input.value, slot: index };
          link.input.value = ''; paintPreview(); paintDrop(picked.name); fail('');
        };
        reader.onerror = () => fail('Could not read the selected image. Try again.');
        reader.onloadend = () => pending.delete(reader);
        reader.readAsDataURL(picked);
      };
      const paintDrop = (name = '') => {
        const filled = Boolean(slots[index]?.src);
        drop.dataset.state = filled ? 'filled' : 'empty';
        dropTitle.textContent = filled && name ? name : filled ? 'Chart image attached' : 'Choose chart image';
        dropHint.textContent = filled ? 'Click to replace · or drop another file' : 'PNG or JPG · up to 3 MB · drop it here';
        dropAction.textContent = filled ? 'Replace' : 'Browse';
      };
      ['dragenter', 'dragover'].forEach((type) => drop.addEventListener(type, (event) => {
        event.preventDefault();
        drop.classList.add('journal-drop--over');
      }));
      ['dragleave', 'drop'].forEach((type) => drop.addEventListener(type, (event) => {
        event.preventDefault();
        drop.classList.remove('journal-drop--over');
      }));
      drop.addEventListener('drop', (event) => readImage(event.dataTransfer?.files?.[0]));
      paintPreview();
      paintDrop();
      return el('section', { class: 'journal-editor__image' },
        sectionLabel('', ['01 — 1MIN CHART', '02 — 15MIN CHART', '03 — 1H CHART'][index]),
        preview, drop, link, caption,
        button('Clear image', { variant: 'ghost', onClick: () => {
          revisions[index]++; slots[index] = null; link.input.value = ''; file.value = ''; caption.input.value = '';
          caption.querySelector('.field__label').textContent = 'Caption · 0/120'; paintPreview(); paintDrop();
        } }));
    });
    const body = el('div', { class: 'stack journal-editor' },
      mono('Images optional · saved locally'),
      field({ label: 'Pair', value: draft.pair, options: [...new Set([...pairOptions, draft.pair])].map((pair) => [pair, pair]), onChange: (value) => { draft.pair = value; } }),
      field({ label: 'Date', value: draft.journalDate, placeholder: 'YYYY-MM-DD', onInput: (value) => { draft.journalDate = value; } }),
      sectionLabel('', 'Direction'), choiceRow(DIRECTIONS, 'direction'),
      sectionLabel('', 'Outcome'), choiceRow(OUTCOMES, 'result'),
      sectionLabel('', 'Strategies · pick one or more'), strategyRow,
      mono('Tap to select multiple — at least one required.'),
      el('div', { class: 'row' }, quickStrategy, addStrategy),
      field({ label: 'PnL (USD)', value: draft.pnl, placeholder: '+42 or -18', onInput: (value) => { draft.pnl = value; } }),
      field({ label: 'Tags', value: draft.tags, placeholder: 'breakout, london, retest', onInput: (value) => { draft.tags = value; } }),
      field({ label: 'Notes', value: draft.note, rows: 3, placeholder: 'Plan, execution, mistake, lesson… text-only trades need notes', onInput: (value) => { draft.note = value; } }),
      el('div', { class: 'journal-editor__images' }, imageCards),
      mono('Images are local. Backups embed image data so the JSON stays self-contained.'), error);
    const dialog = modal({
      title: trade ? 'Edit trade dossier' : 'New trade dossier', rune: '𐰴', body,
      actions: [button('Cancel', { variant: 'quiet', onClick: () => dialog.close() }),
        button('Save dossier', { icon: 'check', onClick: async (event) => {
          const date = draft.journalDate.trim();
          const parsed = new Date(`${date}T00:00:00Z`);
          if (!/^\d{4}-\d{2}-\d{2}$/.test(date) || !Number.isFinite(parsed.getTime()) || parsed.toISOString().slice(0, 10) !== date) return fail('Enter a valid date in YYYY-MM-DD format');
          if (!selected.size) return fail('Pick at least one strategy — or Quick add one.');
          if (pending.size) return fail('Wait for the selected images to finish loading.');
          if (!draft.note.trim() && !slots.some((image) => image?.src)) return fail('Add notes or at least one chart — text-only trades need notes.');
          const target = event.currentTarget; target.disabled = true; fail('');
          const payload = {
            ...draft, journalDate: date, pnl: draft.pnl.trim(), tags: draft.tags.trim(), note: draft.note.trim(),
            strategies: [...selected],
            images: [...slots.filter(Boolean), ...overflow].map((image) => ({ src: image.src, caption: image.caption || '', slot: image.slot ?? null })),
          };
          if (!trade) payload.createdAt = Date.now();
          // Omitted legacy fields and original creation time are preserved on PUT.
          try {
            if (trade) await api.put(`/api/journal/trades/${trade.id}`, payload);
            else await api.post('/api/journal/trades', payload);
            dialog.close(); toast(trade ? 'Trade saved' : 'Trade added', { tone: 'ok' });
          } catch (err) { fail(err.message); target.disabled = false; }
        } }),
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

  return () => off.forEach((dispose) => dispose());
}

function header(feature) {
  return el('div', { class: 'stack', style: { gap: '4px' } },
    sectionLabel(feature.rune || '𐰴', feature.title || 'Journal'),
    el('div', { class: 'row row--wrap' },
      el('span', { class: 'hint grow', text: feature.summary || '' }),
      pill(`mirrors ${feature.screen || 'JournalScreen'}`)));
}
