import { api } from '../api.js';
import { button, el, field, modal, toast } from '../ui.js';
import { isPosition } from '../drawing/geometry.js';

/**
 * Send to journal — the browser half of the phone's journal button.
 *
 * What the trader is looking at becomes a journal entry: the canvas as it is
 * (position tool, stop and target included), the direction and levels read off
 * that tool, and a session stamp filled in by the phone. Nothing here asks for a
 * date, a time or a session: those are the fields the button exists to remove.
 */
/**
 * @param {{ chart?: any, snapshot?: any, onSaved?: any }} [options]
 *   `chart` is the chart module (getDrawings / toImageDataUrl),
 *   `snapshot` the candles on screen, `onSaved` an optional callback.
 */
export function openSendToJournal({ chart, snapshot, onSaved } = {}) {
  if (!chart || !snapshot?.symbol) { toast('Choose an instrument first'); return null; }

  const drawings = typeof chart.getDrawings === 'function' ? chart.getDrawings() : [];
  // A saved position tool already carries its own levels: p1 is the entry, p2 the
  // target and stopPrice the stop. Nothing is recomputed — this is the same shape
  // the phone reads, so both surfaces quote the identical numbers.
  const position = drawings.find((drawing) => isPosition(drawing.tool));
  const noteDrawing = drawings.find((drawing) => String(drawing.note || '').trim());
  const isShort = position?.tool === 'short';
  const stop = Number.isFinite(position?.stopPrice) ? position.stopPrice : null;
  const reward = position ? Math.abs(position.p2 - position.p1) : null;
  const risk = position && Number.isFinite(stop) ? Math.abs(position.p1 - stop) : null;
  const ratio = risk && risk > 0 && reward ? reward / risk : null;

  const note = field({
    label: 'Note', rows: 3, value: noteDrawing?.note || '',
    placeholder: 'What is this chart saying? left empty still files the snapshot',
  });
  const status = el('div', { class: 'journal-editor__error', role: 'status' });
  const preview = el('div', { class: 'send-journal__preview' });
  const image = el('img', { alt: 'Chart snapshot' });

  let captured = typeof chart.toImageDataUrl === 'function' ? chart.toImageDataUrl() : null;
  if (captured) { image.src = captured; preview.append(image); }
  else preview.append(el('div', { class: 'send-journal__empty' }, 'The chart is not paintable right now — the note alone will be filed.'));

  const summary = position
    ? el('div', { class: 'send-journal__levels' },
        chip(isShort ? 'SHORT' : 'LONG', 'accent'),
        chip(`entry ${number(position.p1)}`),
        chip(`target ${number(position.p2)}`),
        Number.isFinite(stop) ? chip(`stop ${number(stop)}`) : null,
        ratio ? chip(`R:R 1:${ratio.toFixed(2)}`) : null,
        el('span', { class: 'send-journal__hint' }, 'Session and time are filled in when you save.'))
    : el('div', { class: 'send-journal__levels' },
        el('span', { class: 'send-journal__hint' }, 'No position tool on the chart — the snapshot is filed as analysis.'));

  const body = el('div', { class: 'send-journal' }, preview, summary, note, status);
  const dialog = modal({
    title: 'Send to journal', rune: '𐰴', body,
    actions: [
      button('Cancel', { variant: 'quiet', onClick: () => dialog.close() }),
      button('Pin to journal', { icon: 'check', onClick: async (event) => {
        const target = event.currentTarget;
        target.disabled = true;
        status.textContent = 'Filing…';
        try {
          // The phone owns the clock: asking it for the live stamp means the entry
          // and the Sessions panel can never disagree by a timezone.
          const sessions = await api.get('/api/sessions').catch(() => null);
          const stamp = sessions?.now || 'Closed';
          const now = new Date();
          const date = `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(now.getDate()).padStart(2, '0')}`;
          const time = `${String(now.getHours()).padStart(2, '0')}:${String(now.getMinutes()).padStart(2, '0')}`;
          const typed = note.input.value.trim();
          const payload = {
            pair: snapshot.pair || pairFromSymbol(snapshot.symbol),
            journalDate: date,
            direction: position ? (isShort ? 'Short' : 'Long') : 'Analysis',
            result: position ? 'OPEN' : 'ANALYSIS',
            entry: position ? number(position.p1) : '',
            exit: position ? number(position.p2) : '',
            pnl: reward != null ? reward.toFixed(2) : '',
            risk: ratio ? `1:${ratio.toFixed(2)}` : '',
            timeframe: snapshot.intervalLabel || snapshot.interval || '',
            note: typed ? `${typed}\n${stamp} · ${time}` : `${stamp} · ${time}`,
            tags: tagsFor(stamp, position ? (isShort ? 'Short' : 'Long') : null),
            strategies: [],
            images: captured ? [{ src: captured, caption: snapshot.intervalLabel || '', slot: 0 }] : [],
            createdAt: Date.now(),
          };
          const saved = await api.post('/api/journal/trades', payload);
          dialog.close();
          toast(`Pinned to journal · ${stamp}`, { tone: 'ok' });
          onSaved?.(saved);
        } catch (error) {
          status.textContent = error.message || 'Could not file the entry';
          target.disabled = false;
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

/** Prices keep the precision the chart reads at, without trailing zeros. */
function number(value) {
  if (!Number.isFinite(value)) return '—';
  return Number(value).toFixed(2);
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
