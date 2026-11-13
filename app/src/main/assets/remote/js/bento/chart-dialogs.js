import { createMarketInstrument } from './market-instrument.js';
/** Bento compositions around the shared chart controller, not Classic pages. */
import indicatorsView from './views/indicators.js';
import chartStyleView from './views/chart-style.js';
import { bentoSheet, openSendToJournalSheet, openHistoricalBacktestSheet } from './flows.js';
import { saveAlert, report } from './actions.js';
import { ALERT_CONDITIONS, DEFAULT_CONFIRMATION_CONFIG, applyConditionSelect, buildConfirmationFields, conditionHelp } from '../alert-condition.js';
import { btn, el, hint, input, label, openSheet, render, select, textarea, tile } from './kit.js';

export function createChartDialogs(ctx) {
  const owned = new Set();
  let replay = null;
  const sheet = (opts) => {
    let result;
    result = openSheet({ ...opts, chart: true, onClose: () => { owned.delete(result); opts.onClose?.(); } });
    owned.add(result); return result;
  };
  function pageDialog(title, view, extra = {}) {
    let disposed = false, cleanup = null;
    const body = el('div', { class: 'b-chart-page' }, hint('Loading…'));
    const dialog = sheet({ title, body, onClose: () => { disposed = true; cleanup?.(); extra.onClose?.(); } });
    view({ ...ctx, ...extra, embeddedChart: true }).then((result) => {
      if (disposed) { result.dispose?.(); return; }
      cleanup = result.dispose; render(body, result.node || result);
    }).catch((error) => { if (!disposed) render(body, hint(error.message)); });
    return dialog;
  }
  function alertDialog({ pair, price, time, channels = ['Phone'], onSaved, onClose }) {
    const timed = time != null;
    const localTime = timed ? new Date(time - new Date(time).getTimezoneOffset() * 60000).toISOString().slice(0, 16) : '';
    const draft = { pair: pair.pair, target: timed ? '' : Number(price).toFixed(pair.fixed ?? 5),
      channel: channels[0] || 'Phone', note: '', confirmationMode: 'none',
      confirmationConfig: { ...DEFAULT_CONFIRMATION_CONFIG } };
    let when = localTime;
    const help = hint(conditionHelp(draft.confirmationMode, draft.confirmationConfig));
    const condition = select(ALERT_CONDITIONS.map(([id, text]) => ({ id, label: text })), 'none', (value) => {
      applyConditionSelect(draft, value); confirmation.sync(); help.textContent = conditionHelp(draft.confirmationMode, draft.confirmationConfig);
    });
    condition.setAttribute('aria-label', 'Confirmation condition');
    const confirmation = buildConfirmationFields(draft, { selectNode: condition,
      onSummaryChange: () => { help.textContent = conditionHelp(draft.confirmationMode, draft.confirmationConfig); } });
    confirmation.classList.add('b-confirmation-fields');
    const target = input({ value: timed ? when : draft.target, type: timed ? 'datetime-local' : 'text',
      label: timed ? 'When' : 'Target price', mono: !timed, onInput: (value) => { if (timed) when = value; else draft.target = value; } });
    const delivery = select(channels.map((channel) => ({ id: channel, label: channel })), draft.channel, (value) => { draft.channel = value; });
    delivery.setAttribute('aria-label', 'Delivery channel');
    const note = textarea({ label: 'Note', onInput: (value) => { draft.note = value; } });
    let dialog;
    const save = btn(timed ? 'Arm time alert' : 'Save alert', { icon: 'check', onClick: async () => {
      const value = timed ? new Date(when).getTime() : Number(draft.target);
      if (!Number.isFinite(value) || (timed ? value <= Date.now() : value <= 0)) {
        ctx.toast(timed ? 'Choose a future moment' : 'Enter a positive target price', { tone: 'error' }); return;
      }
      save.disabled = true;
      const payload = timed ? { pair: draft.pair, kind: 'time', triggerTime: value, channel: draft.channel, note: draft.note } : draft;
      const answer = await report(ctx, () => saveAlert(payload), timed ? 'Time alert armed' : 'Alert armed on the phone');
      if (!answer.ok) { save.disabled = false; return; }
      dialog.close(); await onSaved?.();
    } });
    dialog = sheet({ title: timed ? 'Time alert' : 'Price alert', eyebrow: 'Chart · new alert', onClose,
      body: el('div', { class: 'b-stack b-chart-alert-form' },
        tile({ tone: 'violet', pad: 'lg', class: 'b-form-intro' }, label('Instrument'), el('strong', { class: 'b-tile__value b-tile__value--md', text: pair.pair }),
          hint(timed ? 'Ring at a chosen time, regardless of price.' : 'Set a level and choose how it should be confirmed.')),
        el('div', { class: 'b-grid b-form-grid' },
          tile({ pad: 'lg', class: 'b-form-card' }, label(timed ? 'When' : 'Target price'), target),
          tile({ pad: 'lg', class: 'b-form-card' }, label('Delivery channel'), delivery)),
        timed ? null : tile({ pad: 'lg', class: 'b-form-card' }, label('Confirmation'), condition, confirmation, help),
        tile({ pad: 'lg', class: 'b-form-card' }, label('Note'), note),
        el('div', { class: 'b-form-actions' }, btn('Cancel', { variant: 'ghost', onClick: () => dialog.close() }), save)) });
    return dialog;
  }

  // Small controller-owned forms (drawing text/position, pane layout, timeframe
  // and study inputs) keep their actual bound nodes/listeners, but are composed
  // into Bento fields/cards/actions. They never mount a Classic modal.
  function modal({ title, body, actions, onClose }) {
    const content = el('div', { class: 'b-stack b-chart-dialog-content' }, body);
    const decorate = () => {
      content.querySelectorAll('.field').forEach((node) => node.classList.add('b-chart-field'));
      content.querySelectorAll('.field__label').forEach((node) => node.classList.add('b-label'));
      content.querySelectorAll('input:not([type="checkbox"]):not([type="color"]),select,textarea').forEach((node) => node.classList.add(node.tagName === 'SELECT' ? 'b-select' : node.tagName === 'TEXTAREA' ? 'b-textarea' : 'b-input'));
      for (const [from, to] of [['.stack','b-stack'], ['.row','b-row'], ['.hint','b-hint'], ['.mono','b-mono']]) content.querySelectorAll(from).forEach((node) => node.classList.add(to));
      content.querySelectorAll('.cond-pills').forEach((node) => node.parentElement.classList.add('b-confirmation-fields'));
      content.querySelectorAll('.button').forEach((node) => node.classList.add('b-btn'));
      content.querySelectorAll('.indicator-chip').forEach((node) => node.classList.add('b-chip'));
      content.querySelectorAll('.indicator-settings__label').forEach((node) => node.classList.add('b-label'));
    };
    decorate();
    for (const node of [...content.children]) {
      if (!node.matches('.field')) continue;
      const card = tile({ pad: 'lg', class: 'b-form-card' });
      node.replaceWith(card); card.append(node);
    }
    const actionBar = el('div', { class: 'b-form-actions' }, actions || []);
    actionBar.querySelectorAll('button').forEach((node) => node.classList.add('b-btn', ...(node.classList.contains('button--ghost') || node.classList.contains('button--quiet') ? ['b-btn--ghost'] : [])));
    const observer = new MutationObserver(decorate);
    observer.observe(content, { childList: true, subtree: true });
    return sheet({ title, eyebrow: 'Chart controls', body: content, actions: actionBar,
      onClose: () => { observer.disconnect(); onClose?.(); } });
  }
  return {
    instrument: createMarketInstrument,
    toast: ctx.toast,
    modal,
    indicators: ({ target, onClose }) => pageDialog('Indicators', indicatorsView, { chartTarget: target, onClose }),
    appearance: ({ target, onChange }) => pageDialog('Chart style', chartStyleView, { chartTarget: target, onChartStyleChange: onChange, onClose: onChange }),
    priceAlert: alertDialog, timeAlert: alertDialog,
    sendToJournal: (options) => {
      let dialog;
      dialog = openSendToJournalSheet({ ...ctx, chartSheets: true, onChartSheetClose: () => owned.delete(dialog) }, options);
      if (dialog) { dialog.panel.classList.add('b-chart-sheet'); owned.add(dialog); }
      return dialog;
    },
    replay: (symbol, host) => {
      replay?.exit?.();
      owned.delete(replay);
      replay = openHistoricalBacktestSheet(ctx, symbol, { ...host, createPrompt: (opts) => bentoSheet({ ...opts, chart: true }) });
      replay.panel.classList.add('b-chart-sheet'); owned.add(replay);
      // The shared controller calls .close() on disposal. Exit must also stop
      // running replay after its initial sheet has handed over to the canvas.
      const dialog = replay;
      return { ...dialog, close: () => dialog.exit() };
    },
    dispose: () => { replay?.exit?.(); for (const dialog of [...owned]) dialog.close(); owned.clear(); },
  };
}
