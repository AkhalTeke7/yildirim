import { t } from '../i18n.js';
import { openShareCard } from '../share-card.js';
import { api } from '../api.js';
import {
  button, chip, confirmAction, el, field, fmt, icon, iconButton, modal, mono,
  pill, render, sectionLabel, state, toast,
} from '../ui.js';

const OUTCOMES = ['WIN', 'LOSS', 'BE', 'OPEN', 'ANALYSIS'];
const DECIDED_OUTCOMES = ['WIN', 'LOSS', 'BE'];
const DIRECTIONS = ['Long', 'Short'];

/**
 * Opens a modal page listing only the trades of a single calendar day using the
 * exact same `.journal-trade` dossier cards, chart image viewer, full dossier
 * detail modal, share card, duplicate, edit and delete actions as the Journal page.
 */
export function openCalendarDayModal({
  date,
  getDayTrades,
  getAllTrades,
  getFolders = () => [],
  getJournal = () => 'live',
  bus = null,
  onChanged = null,
}) {
  let strategiesCache = null;
  let pairsCache = null;

  const formatPnlRaw = (raw) => {
    const text = String(raw == null ? '' : raw).trim();
    if (!text) return '—';
    const num = Number(text.replace(/[%٪\s,]/g, ''));
    const signed = /^[+-]/.test(text) ? text : (Number.isFinite(num) && num > 0 ? `+${text}` : text);
    return /[%٪]\s*$/.test(signed) ? signed : `${signed}%`;
  };
  const decidedPnl = (trade) => {
    const out = String(trade.outcome || trade.result || '').toUpperCase();
    if (!DECIDED_OUTCOMES.includes(out)) return null;
    const value = trade.pnlValue;
    return typeof value === 'number' && Number.isFinite(value) ? value : null;
  };
  const toneOfValue = (value) => {
    const number = Number(value);
    if (!Number.isFinite(number) || number === 0) return '';
    return number > 0 ? 'up' : 'down';
  };
  const orderedAll = () => {
    const all = getAllTrades() || [];
    const effectiveDate = (trade) => trade.journalDate || fmt.date(trade.createdAt) || '';
    return [...all].sort((a, b) =>
      String(effectiveDate(b)).localeCompare(String(effectiveDate(a))) ||
      (b.createdAt || 0) - (a.createdAt || 0) ||
      (b.id || 0) - (a.id || 0));
  };
  const dossierNumbers = () => new Map(orderedAll().map((trade, index) => [trade.id, index + 1]));
  const dossierNumber = (numbers, trade) => String(numbers.get(trade.id) || 0).padStart(2, '0');
  const journalLabelOf = (id) => {
    if (id === 'all') return 'All journals';
    return (getFolders() || []).find((entry) => entry.id === id)?.name || id || 'Live';
  };
  const imageUrl = (image) => {
    const source = image.url || image.src || '';
    return source.startsWith('/') ? api.url(source) : source;
  };
  const chartSlotLabel = (image, index) => {
    const names = ['1 MIN', '15 MIN', '1 H'];
    const slot = Number.isInteger(image?.slot) && image.slot >= 0 ? image.slot : index;
    return `${String(slot + 1).padStart(2, '0')} · ${names[slot] || 'CHART'}`;
  };

  function openImage(image) {
    const source = imageUrl(image);
    if (!source) return;
    const picture = el('img', { src: source, alt: image.caption || 'Journal chart' });
    const viewport = el('div', { class: 'journal-image-viewer' }, picture);
    const sizeButton = button('Actual size', { variant: 'ghost', onClick: () => {
      const actual = viewport.classList.toggle('journal-image-viewer--actual');
      sizeButton.querySelector('span').textContent = t(actual ? 'Fit to window' : 'Actual size');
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

  const kvCell = (key, value) => el('div', { class: 'kv' },
    el('span', { class: 'kv__k', text: key }),
    el('span', { class: 'kv__v', text: value }));

  async function duplicate(trade) {
    try {
      await api.post(`/api/journal/trades/${trade.id}/duplicate`);
      toast('Trade duplicated', { tone: 'ok' });
      await onChanged?.();
      paintModal();
    } catch (error) {
      toast(error.message, { tone: 'error' });
    }
  }

  async function remove(trade) {
    const confirmed = await confirmAction({
      title: 'Delete this trade?',
      message: `${trade.pair || 'This trade'}${trade.journalDate ? ` · ${trade.journalDate}` : ''} and its saved charts will be removed from the phone. This cannot be undone.`,
      confirmLabel: 'Delete',
    });
    if (!confirmed) return false;
    try {
      await api.del(`/api/journal/trades/${trade.id}`);
      toast(`Deleted the ${trade.pair} trade`, { tone: 'ok' });
      await onChanged?.();
      paintModal();
      return true;
    } catch (error) {
      toast(error.message, { tone: 'error' });
      return false;
    }
  }

  async function ensureEditorMeta() {
    if (strategiesCache && pairsCache) return;
    const [strategyPayload, pairPayload] = await Promise.all([
      api.get('/api/journal/strategies').catch(() => ({ strategies: [] })),
      api.get('/api/journal/pairs').catch(() => ({ pairs: [] })),
    ]);
    strategiesCache = (strategyPayload.strategies || []).map((item) => item.name);
    pairsCache = pairPayload.pairs || [];
  }

  async function openDayEditor(trade) {
    await ensureEditorMeta();
    const folders = getFolders() || [];
    const scopeJournal = getJournal() || 'live';
    const strategies = strategiesCache || [];
    const pairOptions = pairsCache || [];
    const draft = {
      pair: trade?.pair || pairOptions[0] || '',
      journal: trade?.journal || (scopeJournal !== 'all' ? scopeJournal : 'live'),
      journalDate: trade?.journalDate || date,
      direction: trade?.direction || 'Long',
      result: trade?.outcome || trade?.result || 'OPEN',
      entry: trade?.entry || '', stop: trade?.stop || '',
      target: trade?.target || '', exit: trade?.exit || '',
      risk: trade?.risk || '', pnl: trade?.pnl || '', tags: trade?.tags || '', note: trade?.note || '',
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
    const fail = (text) => { error.textContent = t(text); };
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
    const journalList = folders.length ? folders : [{ id: 'live', name: 'Live' }, { id: 'backtest', name: 'Backtest' }];
    const journalRow = el('div', { class: 'row row--wrap' });
    const paintJournals = () => render(journalRow, journalList.map((entry) => chip(entry.name, {
      active: draft.journal === entry.id,
      onClick: () => { draft.journal = entry.id; paintJournals(); },
    })));
    paintJournals();
    const quickStrategy = field({ label: 'Quick add strategy', placeholder: 'e.g. Supply zone' });
    quickStrategy.classList.add('journal-quick-add__field');
    const addStrategy = button('+ Add', { variant: 'ghost', onClick: async () => {
      const name = quickStrategy.input.value.trim();
      if (!name) return;
      addStrategy.disabled = true;
      try {
        await api.post('/api/journal/strategies', { name });
        if (!strategies.includes(name)) strategies.push(name);
        selected.add(name); quickStrategy.input.value = ''; fail('');
        paintStrategies();
      } catch (err) { fail(err.message); }
      finally { addStrategy.disabled = false; }
    } });
    const imageCards = slots.map((_, index) => {
      const preview = el('div', { class: 'journal-editor__preview' });
      const caption = field({ label: 'Caption · 0/120', value: slots[index]?.caption || '', onInput: (value) => {
        const clean = value.slice(0, 120);
        caption.input.value = clean;
        caption.querySelector('.field__label').textContent = t(`Caption · ${clean.length}/120`);
        if (slots[index]) slots[index].caption = clean;
      } });
      caption.input.maxLength = 120;
      caption.querySelector('.field__label').textContent = t(`Caption · ${caption.input.value.length}/120`);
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
      const dropAction = el('span', { class: 'journal-drop__action', text: 'Browse' });
      const drop = el('label', { class: 'journal-drop', 'aria-label': 'Choose chart image' },
        el('span', { class: 'journal-drop__icon' }, icon('upload', 16)),
        dropAction);
      const file = el('input', {
        type: 'file', class: 'journal-drop__input', accept: 'image/*',
        'aria-label': `Choose file for chart ${index + 1}`,
        onChange: (event) => readImage(event.target.files?.[0]),
      });
      drop.appendChild(file);
      const paintDrop = () => {
        const filled = Boolean(slots[index]?.src);
        drop.dataset.state = filled ? 'filled' : 'empty';
        dropAction.textContent = t(filled ? 'Replace' : 'Browse');
      };
      const readImage = (picked) => {
        if (!picked) return;
        const revision = ++revisions[index];
        const reader = new FileReader(); pending.add(reader);
        reader.onload = () => {
          if (revisions[index] !== revision) return;
          const src = String(reader.result || '');
          if (src.length > 4_000_000) { fail('Image too large — choose a file smaller than 3 MB.'); return; }
          slots[index] = { src, caption: caption.input.value, slot: index };
          link.input.value = ''; paintPreview(); paintDrop(); fail('');
        };
        reader.onerror = () => fail('Could not read the selected image. Try again.');
        reader.onloadend = () => pending.delete(reader);
        reader.readAsDataURL(picked);
      };
      paintPreview();
      paintDrop();
      return el('section', { class: 'journal-editor__image' },
        sectionLabel('', ['01 — 1MIN CHART', '02 — 15MIN CHART', '03 — 1H CHART'][index]),
        preview, drop, link, caption,
        button('Clear image', { variant: 'ghost', onClick: () => {
          revisions[index]++; slots[index] = null; link.input.value = ''; file.value = ''; caption.input.value = '';
          caption.querySelector('.field__label').textContent = t('Caption · 0/120'); paintPreview(); paintDrop();
        } }));
    });
    const body = el('div', { class: 'stack journal-editor' },
      mono('Images optional · saved locally'),
      sectionLabel('', 'Journal'), journalRow,
      field({ label: 'Pair', value: draft.pair, options: [...new Set([...pairOptions, draft.pair])].map((pair) => [pair, pair]), onChange: (value) => { draft.pair = value; } }),
      field({ label: 'Date', value: draft.journalDate, placeholder: 'YYYY-MM-DD', onInput: (value) => { draft.journalDate = value; } }),
      sectionLabel('', 'Direction'), choiceRow(DIRECTIONS, 'direction'),
      sectionLabel('', 'Outcome'), choiceRow(OUTCOMES, 'result'),
      sectionLabel('', 'Strategies · pick one or more'), strategyRow,
      mono('Tap to select multiple — at least one required.'),
      el('div', { class: 'row row--end' }, quickStrategy, addStrategy),
      el('div', { class: 'row' },
        field({ label: 'Entry', value: draft.entry, placeholder: '4140.25', onInput: (value) => { draft.entry = value; } }),
        field({ label: 'Stop', value: draft.stop, placeholder: '4130.00', onInput: (value) => { draft.stop = value; } })),
      el('div', { class: 'row' },
        field({ label: 'Target', value: draft.target, placeholder: '4162.50', onInput: (value) => { draft.target = value; } }),
        field({ label: 'Exit', value: draft.exit, placeholder: '4162.50', onInput: (value) => { draft.exit = value; } }),
        field({ label: 'Risk', value: draft.risk, placeholder: '1:2', onInput: (value) => { draft.risk = value; } })),
      field({ label: 'PnL', value: draft.pnl, placeholder: '+2, -1.5', onInput: (value) => { draft.pnl = value; } }),
      field({ label: 'Tags', value: draft.tags, placeholder: 'breakout, london, retest', onInput: (value) => { draft.tags = value; } }),
      field({ label: 'Notes', value: draft.note, rows: 3, placeholder: 'Plan, execution, mistake, lesson… text-only trades need notes', onInput: (value) => { draft.note = value; } }),
      el('div', { class: 'journal-editor__images' }, imageCards),
      error);
    const editorDialog = modal({
      title: trade ? 'Edit trade dossier' : 'New trade dossier', rune: '𐰴', body,
      actions: [
        button('Cancel', { variant: 'quiet', onClick: () => editorDialog.close() }),
        button('Save dossier', { icon: 'check', onClick: async (event) => {
          const cleanDate = draft.journalDate.trim();
          const parsed = new Date(`${cleanDate}T00:00:00Z`);
          if (!/^\d{4}-\d{2}-\d{2}$/.test(cleanDate) || !Number.isFinite(parsed.getTime()) || parsed.toISOString().slice(0, 10) !== cleanDate) return fail('Enter a valid date in YYYY-MM-DD format');
          if (!selected.size) return fail('Pick at least one strategy — or Quick add one.');
          if (pending.size) return fail('Wait for the selected images to finish loading.');
          if (!draft.note.trim() && !slots.some((image) => image?.src)) return fail('Add notes or at least one chart — text-only trades need notes.');
          const target = event.currentTarget; target.disabled = true; fail('');
          const payload = {
            ...draft, journalDate: cleanDate, pnl: draft.pnl.trim(), tags: draft.tags.trim(), note: draft.note.trim(),
            strategies: [...selected],
            images: [...slots.filter(Boolean), ...overflow].map((image) => ({ src: image.src, caption: image.caption || '', slot: image.slot ?? null })),
          };
          if (!trade) payload.createdAt = Date.now();
          try {
            if (trade) await api.put(`/api/journal/trades/${trade.id}`, payload);
            else await api.post('/api/journal/trades', payload);
            editorDialog.close();
            toast(trade ? 'Trade saved' : 'Trade added', { tone: 'ok' });
            await onChanged?.();
            paintModal();
          } catch (err) { fail(err.message); target.disabled = false; }
        } }),
      ],
    });
  }

  function openTrade(trade) {
    const images = (trade.images || []).map((image) => el('button', {
      class: 'journal-thumb', type: 'button',
      title: 'View full-size chart', 'aria-label': image.caption || 'View full-size chart',
      onClick: () => openImage(image),
    }, el('img', { src: imageUrl(image), alt: image.caption || 'Journal image', loading: 'lazy' })));
    const detailDialog = modal({
      title: `${trade.pair} · ${trade.direction}`,
      rune: '𐰴',
      body: [
        el('div', { class: 'trade-detail' },
          kvCell('Date', trade.journalDate),
          kvCell('Timeframe', trade.timeframe || '—'),
          kvCell('Entry', trade.entry || '—'),
          kvCell('Stop', trade.stop || '—'),
          ['WIN', 'LOSS', 'BE'].includes(trade.outcome || trade.result)
            ? kvCell('Exit', trade.exit || '—')
            : kvCell('Target', trade.target || '—'),
          kvCell('P/L', DECIDED_OUTCOMES.includes(String(trade.outcome || trade.result || '').toUpperCase())
            ? formatPnlRaw(trade.pnl)
            : '—'),
          kvCell('Risk', trade.risk || '—'),
          kvCell('Result', trade.result || trade.outcome || '—'),
          kvCell('Strategies', (trade.strategies || []).join(', ') || trade.strategy || '—'),
          kvCell('Tags', trade.tags || '—'),
          kvCell('Note', trade.note || '—')),
        images.length ? el('div', { class: 'trade-images' }, images) : null,
        mono(`stored ${fmt.dateTime(trade.createdAt)} · id ${trade.id}`),
      ],
      actions: [
        button('Share', { variant: 'ghost', icon: 'share', onClick: () => openShareCard(trade) }),
        button('Duplicate', { variant: 'ghost', icon: 'plus', onClick: () => duplicate(trade) }),
        button('Edit', { icon: 'copy', onClick: () => { detailDialog.close(); openDayEditor(trade); } }),
      ],
    });
  }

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

  function tradeCard(trade, numbers) {
    const images = trade.images || [];
    const scopeJournal = getJournal() || 'live';
    return el('article', { class: 'journal-trade' },
      el('div', { class: 'journal-trade__line' },
        el('span', { class: 'journal-trade__number', text: `#${dossierNumber(numbers, trade)}` }),
        el('h2', { class: 'journal-trade__pair', style: { cursor: 'pointer' }, text: trade.pair, onClick: () => openTrade(trade) }),
        pill(trade.outcome || trade.result),
        chip(trade.direction, { tone: trade.direction === 'Short' ? 'red' : 'up' }),
        scopeJournal === 'all' ? pill(journalLabelOf(trade.journal || 'live')) : null,
        el('span', { class: 'journal-trade__strategies', text: (trade.strategies || []).join(' · ') || trade.strategy || '—' }),
        mono(trade.journalDate || fmt.date(trade.createdAt)),
        el('span', { class: 'grow' }),
        el('span', { class: `journal-trade__pnl ${toneOfValue(decidedPnl(trade))}`, text: decidedPnl(trade) == null ? '—' : `${fmt.signed(decidedPnl(trade))}%` }),
        iconButton('plus', { title: 'Duplicate', onClick: () => duplicate(trade) })),
      el('div', { class: `journal-charts${images.length ? '' : ' journal-charts--empty'}` },
        images.length
          ? images.map((image, index) => chartFigure(image, index))
          : mono('No charts attached — Edit adds the 1m / 15m / 1h screenshots')),
      trade.note ? el('div', { class: 'journal-note', dir: 'auto' }, mono('Notes'), el('p', { text: trade.note, dir: 'auto' })) : null,
      el('div', { class: 'row row--wrap' },
        button('Share', { variant: 'ghost', icon: 'share', onClick: () => openShareCard(trade) }),
        button('View dossier', { icon: 'eye', onClick: () => openTrade(trade) }),
        button('Edit', { variant: 'ghost', icon: 'copy', onClick: () => openDayEditor(trade) }),
        button('Add image', { variant: 'ghost', icon: 'plus', onClick: () => openDayEditor(trade) }),
        button('Delete', { variant: 'ghost', icon: 'trash', onClick: () => remove(trade) })),
    );
  }

  const summaryHost = el('div', { class: 'analysis-day-modal__summary' });
  const cardsHost = el('div', { class: 'journal-trades' });
  const bodyRoot = el('div', { class: 'stack' }, summaryHost, cardsHost);

  function paintModal() {
    const rows = getDayTrades() || [];
    const numbers = dossierNumbers();
    const decidedValues = rows.map(decidedPnl).filter((v) => v != null);
    const dayNet = decidedValues.reduce((sum, v) => sum + v, 0);
    const wins = rows.filter((r) => String(r.outcome || r.result || '').toUpperCase() === 'WIN').length;
    const losses = rows.filter((r) => String(r.outcome || r.result || '').toUpperCase() === 'LOSS').length;
    const be = rows.filter((r) => String(r.outcome || r.result || '').toUpperCase() === 'BE').length;

    render(summaryHost,
      el('div', { class: 'row row--wrap', style: { alignItems: 'center', gap: '10px' } },
        mono(`${rows.length} ${rows.length === 1 ? 'trade' : 'trades'} · ${date}`),
        pill(`W ${wins} · L ${losses} · BE ${be}`),
        el('span', { class: 'grow' }),
        el('strong', {
          class: `journal-trade__pnl ${toneOfValue(dayNet)}`,
          text: decidedValues.length ? `${fmt.signed(dayNet)}%` : '—',
        })));

    if (!rows.length) {
      render(cardsHost, state({ title: 'No trades remaining on this day' }));
      return;
    }
    render(cardsHost, rows.map((trade) => tradeCard(trade, numbers)));
  }

  paintModal();
  let unsub = null;
  const dialog = modal({
    title: `Day dossiers · ${date}`,
    rune: '𐰴',
    body: bodyRoot,
    onClose: () => { unsub?.(); },
  });
  dialog.node.querySelector('.modal')?.classList.add('modal--day-dossiers');
  if (bus?.on) {
    unsub = bus.on('journal.changed', () => setTimeout(paintModal, 40));
  }
  return dialog;
}
