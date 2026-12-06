import { journalViewPicker } from '../journal-view-picker.js';
import { journalPositionVerdict } from '../drawing/journal-position-result.js';
import { api } from '../api.js';
import { button, chip as uiChip, el, field, icon, modal, toast } from '../ui.js';
import { detectTradePlan, isPosition } from '../drawing/geometry.js';
import { positionTrace } from '../drawing/position-trace.js';
import { downscaleImage } from '../image-downscale.js';
import { captureTimeframeImages } from '../timeframe-capture.js';

/**
 * Send to journal — the browser half of the phone's journal button.
 *
 * What the trader is looking at becomes a journal entry: the canvas as it is
 * (position tool, stop and target included), the direction and levels read off
 * that tool, and a session stamp filled in by the phone. Nothing here asks for a
 * date, a time or a session: those are the fields the button exists to remove.
 */
/**
 * @param {{ chart?: any, snapshot?: any, onSaved?: any,
 *   timeframeOptions?: Array<{ interval: string, label: string }>,
 *   fetchTimeframeCandles?: (interval: string) => Promise<any[]> }} [options]
 *   `chart` is the chart module (getDrawings / toImageDataUrl),
 *   `snapshot` the candles on screen, `onSaved` an optional callback.
 *   `timeframeOptions`/`fetchTimeframeCandles` power the ALSO CAPTURE row —
 *   each picked timeframe is rendered offscreen at send time with the chart's
 *   drawings; without them the row simply does not render.
 */
export function openSendToJournal({ chart, snapshot, onSaved, timeframeOptions = [], fetchTimeframeCandles = null } = {}) {
  if (!chart || !snapshot?.symbol) { toast('Choose an instrument first'); return null; }

  const drawings = typeof chart.getDrawings === 'function' ? chart.getDrawings() : [];
  // A saved position tool already carries its own levels: p1 is the entry, p2 the
  // target and stopPrice the stop. Nothing is recomputed — this is the same shape
  // the phone reads, so both surfaces quote the identical numbers.
  //
  // When there is no position tool, the plan is read off the labelled levels that
  // *are* on the chart (`TP` / `SL` / `entry` notes on horizontal lines), so a
  // chart drawn with levels still files an entry with a target and a stop instead
  // of an empty analysis card.
  const plan = detectTradePlan(drawings);
  const position = drawings.find((drawing) => isPosition(drawing.tool)) || null;
  const noteDrawing = drawings.find((drawing) => String(drawing.note || '').trim());
  // The chart already decided what happened to the position: the box has a clock
  // (`t1`..`t2`) and the candles inside it say whether the stop or the target
  // came first. Filing every plan as OPEN is what left a stopped trade reading
  // "open" in the journal — the trader had to notice by eye and correct it.
  const chartVerdicts = typeof chart.getPositionVerdicts === 'function' ? chart.getPositionVerdicts() : {};
  const isShort = (plan?.direction || '').toLowerCase() === 'short';
  const stop = plan && Number.isFinite(plan.stop) ? plan.stop : null;
  const entry = plan && Number.isFinite(plan.entry) ? plan.entry : null;
  const target = plan && Number.isFinite(plan.target) ? plan.target : null;
  const ratio = plan && Number.isFinite(plan.riskReward) ? plan.riskReward : null;
  const number = (value) => formatJournalPrice(value, snapshot?.precision);
  let verdict = journalPositionVerdict(drawings, chartVerdicts);
  if (!verdict && snapshot?.replay === true && entry != null && entry > 0 && target != null && target > 0 && stop != null) {
    const labelledTimes = drawings
      .filter((d) => String(d?.note || '').trim() && Number.isFinite(d?.t1))
      .map((d) => (Number.isFinite(d.t2) ? Math.min(d.t1, d.t2) : d.t1));
    const planStart = labelledTimes.length ? Math.min(...labelledTimes) : snapshot?.candles?.[0]?.t;
    const barMs = snapshotIntervalMsForJournal(snapshot);
    if (Number.isFinite(planStart) && barMs > 0) {
      verdict = positionTrace(snapshot.candles, planStart, entry, target, stop, barMs);
    }
  }
  const decided = !!verdict && verdict.closed && verdict.outcome !== 'open';
  const decidedResult = !decided ? null
    : verdict.outcome === 'stop' ? 'LOSS'
      : verdict.outcome === 'target' ? 'WIN'
        : Number(verdict.rMultiple) < 0 ? 'LOSS'
          : Number(verdict.rMultiple) > 0 ? 'WIN' : 'BE';
  // A plan (position tool *or* labelled levels) is an idea in progress: it is
  // filed as OPEN with its levels, not as a breakeven trade.
  const hasPlan = !!(plan && (entry != null || target != null || stop != null));

  const note = field({
    label: 'Note', rows: 3, value: noteDrawing?.note || '',
    placeholder: 'What is this chart saying? left empty still files the snapshot',
  });
  note.input.dir = 'auto';
  // Strategies: the chart normally carries none, so the row is a picker over what
  // the journal already knows. At least one is needed or Analyze cannot group the
  // entry; the picked set is what gets posted.
  const chosen = new Set();
  const strategyRow = el('div', { class: 'row row--wrap send-journal__strategies' });
  const paintStrategies = (names) => {
    strategyRow.replaceChildren();
    if (!names.length) {
      strategyRow.append(el('span', { class: 'send-journal__hint' }, 'No strategies saved yet — add one in the journal.'));
      return;
    }
    names.forEach((name) => strategyRow.append(uiChip(name, {
      active: chosen.has(name),
      onClick: () => {
        if (chosen.has(name)) chosen.delete(name); else chosen.add(name);
        paintStrategies(names);
      },
    })));
  };
  paintStrategies([]);
  // Journals: the phone owns the list — built-ins (Live, Backtest) plus any custom
  // folders the trader created. Default follows what the chart is showing: a live
  // chart files into Live, a replay files into Backtest (still changeable here).
  let folders = [];
  let journalSel = snapshot?.replay === true ? 'backtest' : 'live';
  let creatingJournal = false;
  const journalRow = el('div', { class: 'row row--wrap' });
  const journalCreateRoot = el('div', {});
  const paintJournals = () => {
    const list = folders.length ? folders : [{ id: 'live', name: 'Live' }, { id: 'backtest', name: 'Backtest' }];
    if (!list.some((entry) => entry.id === journalSel)) journalSel = 'live';
    // "+ New" leads the row — same order as the phone's send-to-journal sheet.
    const chips = [uiChip(creatingJournal ? 'Cancel' : '+ New', {
      onClick: () => { creatingJournal = !creatingJournal; paintJournals(); },
    })];
    chips.push(...list.map((entry) => uiChip(entry.name, {
      active: journalSel === entry.id,
      onClick: () => { journalSel = entry.id; paintJournals(); },
    })));
    journalRow.replaceChildren(...chips);
    if (creatingJournal) {
      const nameField = field({ label: 'New journal', placeholder: 'e.g. Scalp live' });
      const addButton = button('Add', { variant: 'quiet', onClick: async () => {
        const name = nameField.input.value.trim();
        if (!name) return;
        try {
          const created = await api.post('/api/journal/folders', { name });
          folders = [...folders, created];
          journalSel = created.id;
          creatingJournal = false;
          paintJournals();
        } catch (error) {
          status.textContent = error.message || 'Could not create the journal';
        }
      } });
      journalCreateRoot.replaceChildren(el('div', { class: 'send-journal__attach-row' }, nameField, addButton));
    } else {
      journalCreateRoot.replaceChildren();
    }
  };
  paintJournals();
  // Extra attachments. The chart snapshot stays slot 0; whatever the trader
  // pastes in here follows as slot 1.. — the same shape the phone files.
  // The ALSO CAPTURE timeframes share this five-extra-slot budget.
  const extraImages = [];
  const tfPicked = new Set();
  const views = [];
  const extraBudget = () => Math.max(0, 5 - views.length - extraImages.length - tfPicked.size);
  const tfRow = el('div', { class: 'row row--wrap' });
  const paintTimeframes = () => {
    tfRow.replaceChildren();
    timeframeOptions.forEach((option) => tfRow.append(uiChip(option.label, {
      active: tfPicked.has(option.interval),
      onClick: () => {
        if (tfPicked.has(option.interval)) tfPicked.delete(option.interval);
        else if (extraBudget() > 0) tfPicked.add(option.interval);
        else status.textContent = 'Up to 5 extra photos and timeframes.';
        paintTimeframes();
      },
    })));
  };
  const picker = snapshot.candles?.length ? journalViewPicker({ chart, snapshot, timeframeOptions, fetchTimeframeCandles, views, room: extraBudget }) : null;
  const tfSection = (chart && timeframeOptions.length && typeof fetchTimeframeCandles === 'function')
    ? [
        el('div', { class: 'field__label', text: 'ALSO CAPTURE · TIMEFRAMES' }),
        el('div', { class: 'send-journal__hint', text: 'Rendered automatically with your tools — no screenshots to take by hand.' }),
        tfRow,
      ]
    : [];
  paintTimeframes();
  const status = el('div', { class: 'journal-editor__error', role: 'status' });
  const attachInput = el('input', { type: 'file', accept: 'image/*', multiple: true, hidden: true });
  const attachList = el('div', { class: 'send-journal__attachments' });
  const repaintAttachments = () => {
    attachList.replaceChildren();
    extraImages.forEach((src, index) => {
      const img = el('img', { src, alt: `Attachment ${index + 1}` });
      const remove = el('button', {
        type: 'button', class: 'send-journal__attachment-remove',
        'aria-label': `Remove attachment ${index + 1}`, text: '\u00d7',
        onClick: () => { extraImages.splice(index, 1); repaintAttachments(); },
      });
      attachList.append(el('div', { class: 'send-journal__attachment' }, img, remove));
    });
  };
  attachInput.addEventListener('change', async () => {
    const picked = Array.from(attachInput.files || []).slice(0, extraBudget());
    attachInput.value = '';
    for (const file of picked) {
      try {
        extraImages.push(await downscaleImage(file));
      } catch (error) {
        status.textContent = error.message || 'That image could not be read.';
        return;
      }
    }
    repaintAttachments();
  });
  // Clipboard images paste straight into the extras — the same path as the
  // file picker. Without this, a screenshot could only be pasted as a link.
  const onAttachPaste = async (event) => {
    const items = Array.from(event.clipboardData?.items || [])
      .filter((item) => item.type && item.type.startsWith('image/'));
    if (!items.length) return;
    event.preventDefault();
    const room = extraBudget();
    const picked = items.map((item) => item.getAsFile?.()).filter(Boolean).slice(0, room);
    for (const file of picked) {
      try {
        extraImages.push(await downscaleImage(file));
      } catch (error) {
        status.textContent = error.message || 'That image could not be read.';
        repaintAttachments();
        return;
      }
    }
    if (items.length > room) status.textContent = 'Only 5 extra photos and timeframes can be attached — the rest were skipped.';
    if (picked.length) repaintAttachments();
  };
  // Paste anywhere in the sheet body — the event bubbles from the focused
  // field, and the listener dies with the sheet's DOM.
  const attachRow = el('div', { class: 'send-journal__attach-row' },
    button('Attach', { variant: 'quiet', icon: 'attach', onClick: () => attachInput.click() }),
    el('span', { class: 'send-journal__hint', text: 'Extra photos & timeframes · optional · up to 5' }),
    attachInput);
  const preview = el('div', { class: 'send-journal__preview' });
  const image = el('img', { alt: 'Chart snapshot' });

  const captured = chart.toImageDataUrl?.() || null;
  if (captured) { image.src = captured; preview.append(image); }
  else preview.append(el('div', { class: 'send-journal__empty' }, 'The chart is not paintable right now — the note alone will be filed.'));

  const summary = hasPlan
    ? el('div', { class: 'send-journal__levels' },
        chip(isShort ? 'SHORT' : 'LONG', 'accent'),
        entry != null ? chip(`entry ${number(entry)}`) : null,
        target != null ? chip(`target ${number(target)}`) : null,
        stop != null ? chip(`stop ${number(stop)}`) : null,
        ratio ? chip(`R:R 1:${ratio.toFixed(2)}`) : null,
        el('span', { class: 'send-journal__hint' },
          plan.source === 'levels' ? 'Levels read from the chart\'s labelled lines.' : 'Session and time are filled in when you save.'))
    : el('div', { class: 'send-journal__levels' },
        el('span', { class: 'send-journal__hint' },
          'No levels on the chart — the snapshot is filed as analysis. Draw a position tool or a line noted TP / SL to file a trade.'));
  // What the chart already decided, stated before the trader commits: a stopped
  // box files as a LOSS at its stop, a finished one as a WIN at its target, and a
  // box whose clock ran out as a WIN/LOSS at the closing mark it printed.
  // Several boxes that have only partly closed keep what the closed ones earned.
  const partial = verdict?.outcome === 'partial' ? verdict : null;
  const signedR = (value) => `${value >= 0 ? '+' : ''}${value.toFixed(2)}R`;
  const verdictRow = verdict ? el('div', { class: 'send-journal__levels' },
    el('span', { class: 'send-journal__chip' },
      decided ? `${verdict.outcome === 'stop' ? 'STOPPED' : verdict.outcome === 'target' ? 'TARGET HIT' : 'CLOSED'}${Number.isFinite(verdict.price) ? ` @ ${number(verdict.price)}` : ''}`
        : partial ? `${partial.closedCount} of ${partial.boxes.length} boxes closed`
          : 'Still open — the box has not ended'),
    Number.isFinite(verdict.rMultiple) && !partial
      ? el('span', { class: 'send-journal__chip' }, signedR(verdict.rMultiple)) : null,
    el('span', { class: 'send-journal__hint' }, decided
      ? 'The chart decided this trade inside the box; it files as a result.'
      : partial ? `${signedR(partial.rMultiple)} so far — files as OPEN until the rest reach their stop, target or right edge.`
        : 'Files as OPEN until the box reaches its stop, its target or its right edge.')) : null;

  const body = el('div', { class: 'send-journal' }, preview, summary, verdictRow,
    (tfSection.length || picker) ? el('section', { class: 'send-journal__capture-card' },
      el('div', { class: 'send-journal__capture-head', 'aria-hidden': 'true' }, icon('clock', 24), el('span', { text: '04' })),
      ...tfSection, picker?.root) : null,
    el('div', { class: 'field__label', text: 'Send journal to?' }), journalRow, journalCreateRoot,
    el('div', { class: 'field__label', text: 'Strategy' }), strategyRow, note,
    el('div', { class: 'field__label', text: 'Attachments' }), attachRow, attachList, status);
  body.addEventListener('paste', onAttachPaste);
  // Fetch the strategies when the dialog opens, not on save: the trader should see
  // what they are choosing from before they commit to anything.
  const loadJournals = api.get('/api/journal/folders')
    .then((payload) => {
      folders = Array.isArray(payload?.folders) ? payload.folders : [];
      paintJournals();
    })
    .catch(() => { /* built-ins still render */ });
  const loadStrategies = api.get('/api/journal/strategies')
    .then((payload) => {
      const names = (Array.isArray(payload) ? payload : payload?.strategies || [])
        .map((entry) => (typeof entry === 'string' ? entry : entry?.name))
        .filter(Boolean);
      paintStrategies(names);
      return names;
    })
    .catch(() => []);

  const dialog = modal({
    title: 'Send to journal', rune: '𐰴', body, onClose: () => picker?.destroy(),
    actions: [
      button('Cancel', { variant: 'quiet', onClick: () => dialog.close() }),
      button('Pin to journal', { icon: 'check', onClick: async (event) => {
        // Not `target`: that name is the plan's target price, and shadowing it
        // here filed the button element through the price formatter — every entry
        // captured from this sheet carried `—` as its target, so the journal had
        // no target to settle against and only a stop could ever close it.
        const saveButton = event.currentTarget;
        saveButton.disabled = true;
        status.textContent = 'Filing…';
        try {
          // The phone owns the clock: asking it for the live stamp means the entry
          // and the Sessions panel can never disagree by a timezone.
          // An entry with no strategy cannot be grouped in Analyze, so the journal's
          // own saved list stands in when the chart carried no choice.
          const [sessions, known] = await Promise.all([
            api.get('/api/sessions').catch(() => null),
            loadStrategies,
          ]);
          const strategies = chosen.size ? [...chosen] : (known || []).slice(0, 1);
          const stamp = sessions?.now || 'Closed';
          const now = new Date();
          const date = `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(now.getDate()).padStart(2, '0')}`;
          const time = `${String(now.getHours()).padStart(2, '0')}:${String(now.getMinutes()).padStart(2, '0')}`;
          const typed = note.input.value.trim();
          // The automatic timeframe pictures: rendered offscreen right now, with
          // the chart's tools over them. They share the five-extra slot budget.
          let tfImages = [];
          const skippedTimeframes = [];
          if (tfPicked.size && typeof fetchTimeframeCandles === 'function') {
            status.textContent = `Rendering ${tfPicked.size} timeframe${tfPicked.size > 1 ? 's' : ''}…`;
            tfImages = await captureTimeframeImages({
              chart,
              snapshot,
              picked: timeframeOptions.filter((option) => tfPicked.has(option.interval)),
              fetchCandles: fetchTimeframeCandles,
              onSkipped: (label) => skippedTimeframes.push(label),
            });
          }
          const payload = {
            pair: snapshot.pair || pairFromSymbol(snapshot.symbol),
            journalDate: date,
            direction: hasPlan ? (isShort ? 'Short' : 'Long') : 'Analysis',
            // A decided box files its verdict; a plan still running is OPEN; a
            // snapshot with no levels is ANALYSIS. None of them is a breakeven
            // close — `BE` is only ever chosen by the trader.
            result: decided ? decidedResult : hasPlan ? 'OPEN' : 'ANALYSIS',
            entry: entry != null ? number(entry) : '',
            // The plan's target goes to `target`, never to `exit`. `exit` is the
            // fill, and writing the target there claimed the take-profit had been
            // hit — which is what let an open entry look closed.
            exit: decided && Number.isFinite(verdict.price) ? number(verdict.price) : '',
            target: target != null ? number(target) : '',
            // Only what the trader typed. This used to write the plan's R:R here
            // as a positive percentage ("2.37%"), on the idea that risk is one
            // percent by convention. The journal cannot tell that apart from a
            // realised +2.37%, so every plan filed from the web chart arrived
            // looking like a winner: the row printed +2.37% next to OPEN, and the
            // net total counted profit from trades that had not closed. The
            // reward already has a home — `target`, next to `risk`.
            // Only a closed trade carries a P&L. At 1R = 1%, 2R is +2.00% (not +200%);
            // a running plan keeps the column empty.
            pnl: decided && Number.isFinite(verdict.rMultiple)
              ? `${verdict.rMultiple >= 0 ? '+' : ''}${verdict.rMultiple.toFixed(2)}%` : '',
            risk: ratio ? `1:${ratio.toFixed(2)}` : '',
            stop: stop != null ? number(stop) : '',
            // Every position box of a multi-position entry, with what each one
            // already decided. The phone settles the entry from all of them, and
            // keeps a stopped box's result while a sibling is still running.
            boxes: verdict?.combined && Array.isArray(verdict.boxes) ? verdict.boxes : undefined,
            timeframe: snapshot.intervalLabel || snapshot.interval || '',
            note: typed ? `${typed}\n${stamp} · ${time}` : `${stamp} · ${time}`,
            tags: tagsFor(stamp, hasPlan ? (isShort ? 'Short' : 'Long') : null),
            strategies,
            journal: journalSel,
            images: [
              ...(captured ? [{ src: captured, caption: snapshot.intervalLabel || '', slot: 0 }] : []),
              ...[
                ...views,
                ...extraImages.map((src, index) => ({ src, caption: `Attachment ${index + 1}`, slot: index + 1 })),
                ...tfImages,
              ].slice(0, 5).map((ref, index) => ({ ...ref, slot: index + 1 })),
            ],
            createdAt: Date.now(),
          };
          const saved = await api.post('/api/journal/trades', payload);
          dialog.close();
          const shortfall = skippedTimeframes.length || (tfPicked.size - tfImages.length);
          const missing = skippedTimeframes.length ? ` (${skippedTimeframes.join(', ')})` : '';
          toast(`Pinned to journal · ${stamp}${shortfall > 0 ? ` · ${shortfall} timeframe${shortfall > 1 ? 's' : ''} could not be rendered${missing}` : ''}`, { tone: 'ok' });
          onSaved?.(saved);
        } catch (error) {
          status.textContent = error.message || 'Could not file the entry';
          saveButton.disabled = false;
        }
      } }),
    ],
  });
  return dialog;
}

function chip(text, tone) {
  const node = el('span', { class: 'send-journal__chip' }, text);
  if (tone) node.classList.add(`is-${tone}`);
  return node;
}

/** Prices keep the precision the chart reads at, without collapsing FX pipettes. */
function formatJournalPrice(value, preferredPrecision) {
  if (!Number.isFinite(value)) return '—';
  const decimals = Number.isInteger(preferredPrecision) && preferredPrecision >= 0
    ? Math.max(2, preferredPrecision)
    : Math.abs(value) < 10 ? 5 : Math.abs(value) < 1000 ? 3 : 2;
  return Number(value).toFixed(decimals);
}

function snapshotIntervalMsForJournal(snapshot) {
  const raw = String(snapshot?.interval || '').toUpperCase();
  const seconds = raw.match(/^(\d+)S$/);
  if (seconds && Number(seconds[1]) > 0) return Number(seconds[1]) * 1000;
  const hours = raw.match(/^(\d+)H$/);
  if (hours && Number(hours[1]) > 0) return Number(hours[1]) * 3_600_000;
  const days = raw.match(/^(\d+)D$/);
  if (days && Number(days[1]) > 0) return Number(days[1]) * 86_400_000;
  const mins = raw.match(/^(\d+)M?$/);
  if (mins && Number(mins[1]) > 0) return Number(mins[1]) * 60_000;
  const bars = snapshot?.candles || [];
  return bars.length > 1 ? Math.max(1, bars[bars.length - 1].t - bars[bars.length - 2].t) : 60_000;
}

function tagsFor(stamp, direction) {
  const parts = String(stamp || '')
    .split(' + ')
    .map((floor) => `session:${floor.trim().toUpperCase()}`)
    .filter((tag) => tag !== 'SESSION:CLOSED');
  if (direction) parts.push(direction.toLowerCase());
  return parts.join(', ');
}

function pairFromSymbol(symbol) {
  const bare = String(symbol || '').split(':').pop() || '';
  return bare || symbol || 'Chart';
}

export default openSendToJournal;
