/**
 * Alerts — Bento tiles, Classic's alert contract.
 *
 * The same `/api/alerts` CRUD, check, alarm, triggered history and channel
 * endpoints as `js/views/alerts.js`; the condition grammar comes from the shared
 * `alert-condition.js` module. Nothing here is a toast-only shortcut.
 */

import {
  api, report, getAlerts, getAlertEngine, getQuotes, getChannels, testChannel,
  saveAlert, updateAlert, deleteAlert, clearAlerts, checkTargets, testSound,
  getTriggered, clearTriggered,
} from '../actions.js';
import {
  ALERT_CONDITIONS, applyConditionSelect, conditionHelp,
  DEFAULT_CONFIRMATION_CONFIG, selectValueForDraft,
} from '../../alert-condition.js';
import {
  btn, chip, circleBtn, crumb, el, hint, input, label, mono, openSheet, render,
  scrollRow, select, tile, titleRow, toggle, textarea,
} from '../kit.js';

export default async function alertsView(ctx) {
  const page = el('div', { class: 'b-stack' });
  let list = { alerts: [], channels: [], pairs: [] };
  let engine = { total: 0, enabled: 0, feed: '', quotes: 0 };
  let quotes = new Map();
  let triggered = [];

  async function reload() {
    const [alerts, enginePayload, quotesPayload, channelsPayload, triggeredPayload] = await Promise.all([
      getAlerts(), getAlertEngine().catch(() => ({})), getQuotes().catch(() => ({ quotes: [] })),
      getChannels().catch(() => ({ channels: [] })), getTriggered().catch(() => ({ triggered: [] })),
    ]);
    list = alerts;
    list.channels = (alerts.channels || []).map((entry) => typeof entry === 'string' ? entry : entry.id || entry.label);
    engine = enginePayload || {};
    quotes = new Map((quotesPayload.quotes || []).map((quote) => [quote.symbol, quote]));
    list.botChannels = channelsPayload.channels || [];
    triggered = triggeredPayload.events || triggeredPayload.triggered || triggeredPayload.items || [];
    paint();
  }

  function alertTile(alert, index) {
    const live = quotes.get(alert.symbol)?.price ?? alert.currentPrice;
    const distance = Number.isFinite(live) && Number.isFinite(alert.target)
      ? ((alert.target - live) / live) * 100 : null;
    return tile({ tone: alert.enabled ? 'lime' : 'plum', wide: true, art: 'bc', pad: 'lg' },
      el('div', { class: 'b-row b-row--between' },
        el('strong', { class: 'b-tile__value b-tile__value--md', text: alert.pair || alert.symbol || 'Alert' }),
        chip(alert.enabled ? 'Armed' : 'Paused', { sm: true, active: alert.enabled })),
      el('div', { class: 'b-grid' },
        tile({ flat: true, pad: 'sm' }, label('Target'), mono(String(alert.targetInput ?? alert.target ?? '—'))),
        tile({ flat: true, pad: 'sm' }, label('Live'), mono(String(live ?? '—'))),
        tile({ flat: true, pad: 'sm' }, label('Distance'), mono(distance == null ? '—' : `${distance.toFixed(2)}%`))),
      hint(`${alert.channel || 'Phone'} · ${alert.phase || (alert.kind === 'time' ? 'time alert' : 'waiting for target')}${alert.note ? ` · ${alert.note}` : ''}`),
      el('div', { class: 'b-row b-row--wrap' },
        btn(alert.enabled ? 'Pause' : 'Arm', { sm: true, onClick: () => act(
          () => updateAlert(alert.id, { enabled: !alert.enabled }), alert.enabled ? 'Alert paused' : 'Alert armed') }),
        btn('Edit', { sm: true, variant: 'ghost', onClick: () => editor(alert) }),
        btn('Delete', { sm: true, variant: 'quiet', onClick: () => act(
          () => deleteAlert(alert.id), 'Alert deleted') })));
  }

  async function act(call, message) {
    const answer = await report(ctx, call, message);
    if (answer.ok) await reload();
  }

  function paint() {
    render(page,
      titleRow('Alerts', { right: circleBtn('plus', { variant: 'accent', size: 'sm', label: 'New alert', onClick: () => editor(null) }) }),
      tile({ tone: 'violet', wide: true, art: 'ab', pad: 'lg' },
        label('Live alert engine'),
        el('span', { class: 'b-tile__value', text: `${engine.enabled ?? 0} / ${engine.total ?? list.alerts.length} armed` }),
        hint(`${engine.feed || 'live feed'} · ${engine.quotes ?? 0} quotes · ${list.channels.join(' · ') || 'Phone'}`),
        el('div', { class: 'b-row b-row--wrap', style: { marginTop: '12px' } },
          btn('Check targets', { sm: true, onClick: () => act(() => checkTargets(), 'Targets checked') }),
          btn('Ring the phone', { sm: true, variant: 'ghost', onClick: () => act(() => testSound(), 'Phone alarm rung') }))),
      ...(list.botChannels || []).map((channel) => el('div', { class: 'b-row b-row--between' },
        mono(channel.label || channel.id),
        btn('Test', { sm: true, variant: 'quiet', onClick: () => report(ctx,
          () => testChannel(channel.id || channel.label), `${channel.label || channel.id} test sent`) }))),
      label('Armed alerts'),
      ...(list.alerts.length ? list.alerts.map(alertTile) : [
        tile({ wide: true, pad: 'lg' }, label('No alerts armed'),
          hint('Create one: pick an instrument, a target and a delivery channel.'),
          btn('New alert', { icon: 'plus', wide: true, onClick: () => editor(null) })),
      ]),
      list.alerts.length ? btn('Delete all', { wide: true, variant: 'quiet', onClick: () => act(() => clearAlerts(), 'All alerts deleted') }) : null,
      label('Triggered history'),
      ...(triggered.length ? triggered.map((item) => tile({ wide: true, pad: 'lg' },
        el('div', { class: 'b-row b-row--between' }, mono(item.pair || item.symbol || 'Alert'),
          mono(new Date(Number(item.triggeredAt || item.at || item.time || 0)).toLocaleString())),
        hint(item.note || item.message || `${item.target ?? ''} crossed`))) : [tile({ wide: true, pad: 'lg' }, hint('No crossed levels yet.'))]),
      triggered.length ? btn('Clear history', { wide: true, variant: 'quiet', onClick: () => act(() => clearTriggered(), 'History cleared') }) : null);
  }

  /** Classic's condition select and full confirmation config, in Bento controls. */
  function editor(alert) {
    const draft = {
      pair: alert?.pair || list.pairs[0] || '',
      target: alert?.targetInput || '',
      note: alert?.note || '',
      channel: alert?.channel || list.channels[0] || 'Phone',
      confirmationMode: alert?.confirmationMode || 'none',
      confirmationConfig: { ...DEFAULT_CONFIRMATION_CONFIG, ...(alert?.confirmationConfig || {}) },
    };
    const help = hint(conditionHelp(draft.confirmationMode, draft.confirmationConfig));
    const pairField = select(list.pairs.map((pair) => ({ id: pair, label: pair })), draft.pair,
      (value) => { draft.pair = value; });
    const targetField = input({ value: draft.target, label: 'Target price', mono: true,
      placeholder: 'e.g. 2685.40', onInput: (value) => { draft.target = value; } });
    const channelField = select(list.channels.map((channel) => ({ id: channel, label: channel })), draft.channel,
      (value) => { draft.channel = value; });
    const noteField = textarea({ value: draft.note, label: 'Note', onInput: (value) => { draft.note = value; } });
    const conditionField = select(ALERT_CONDITIONS.map(([id, title]) => ({ id, label: title })),
      selectValueForDraft(draft), (value) => {
        applyConditionSelect(draft, value);
        help.textContent = conditionHelp(draft.confirmationMode, draft.confirmationConfig);
      });
    const configHost = el('div', { class: 'b-grid' });
    Object.entries(DEFAULT_CONFIRMATION_CONFIG).forEach(([key, fallback]) => {
      const current = draft.confirmationConfig[key] ?? fallback;
      if (typeof fallback === 'boolean') {
        configHost.append(tile({ pad: 'sm' }, label(key), toggle(Boolean(current), (value) => {
          draft.confirmationConfig[key] = value;
          help.textContent = conditionHelp(draft.confirmationMode, draft.confirmationConfig);
        })));
      } else {
        configHost.append(tile({ pad: 'sm' }, label(key), input({ value: String(current), mono: true,
          type: 'number', onInput: (value) => { draft.confirmationConfig[key] = Number(value); } })));
      }
    });
    const sheet = openSheet({
      eyebrow: alert ? 'Edit alert' : 'New alert', title: alert?.pair || 'Arm an alert',
      body: el('div', { class: 'b-stack' },
        tile({ wide: true, pad: 'lg' }, label('Instrument'), pairField, label('Target'), targetField,
          label('Delivery channel'), channelField, label('Condition'), conditionField, help),
        tile({ wide: true, pad: 'lg' }, label('Confirmation settings'), configHost),
        tile({ wide: true, pad: 'lg' }, label('Note'), noteField),
        btn(alert ? 'Save changes' : 'Arm alert', { icon: 'check', wide: true, onClick: async (event) => {
          if (!draft.target.trim()) { ctx.toast('A target price is required', { tone: 'error' }); return; }
          event.currentTarget.disabled = true;
          const answer = await report(ctx, () => (alert ? updateAlert(alert.id, draft) : saveAlert(draft)),
            alert ? 'Alert updated' : 'Alert armed');
          if (!answer.ok) { event.currentTarget.disabled = false; return; }
          ctx.closeSheet();
          await reload();
        } })),
    });
    return sheet;
  }

  await reload();
  if (ctx.parts[0] === 'new' || ctx.params?.new === '1') editor(null);
  const off = [
    ctx.on?.('alerts.changed', () => reload()),
    ctx.on?.('quotes.update', () => reload()),
  ].filter(Boolean);
  return { node: page, dispose: () => off.forEach((dispose) => dispose()) };
}
