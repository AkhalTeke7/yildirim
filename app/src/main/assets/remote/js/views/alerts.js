/**
 * Alerts — the armed price levels and their delivery channels.
 *
 * The crossing archive is deliberately not shown: the dashboard is about what is
 * armed right now, and a fired alert already leaves its line on the chart.
 *
 * Creating, editing, arming and deleting all go through `AlertFactory` and the
 * Room DAO on the phone, which is why the foreground monitor is re-synced by the
 * server and why a change made here appears on the device immediately (and the
 * other way round, over `alerts.changed`).
 */

import { api } from '../api.js';
import { ALERT_CONDITIONS, conditionHelp } from '../alert-condition.js';
import {
  button, card, chip, el, fmt, iconButton, modal, mono, pill, render, sectionLabel, state, table, toast, field,
} from '../ui.js';

export default async function alertsView(ctx, container, feature) {
  const off = [];

  let alerts = [];
  let channels = ['Phone', 'Telegram', 'Bale'];
  let pairs = [];
  let quotes = new Map();
  let engine = { total: 0, enabled: 0, feed: '', quotes: 0 };

  const engineRoot = el('div', { class: 'stack' });
  const listRoot = el('div', { class: 'stack' });

  render(container,
    header(feature),
    card({ title: 'Actions', rune: '𐰚' }, engineRoot),
    card({ title: 'Armed alerts', rune: '𐰚', actions: addButton() }, listRoot));

  async function load() {
    render(listRoot, state({ title: 'Loading alerts', spin: true }));
    try {
      const [list, enginePayload, quotesPayload] = await Promise.all([
        api.get('/api/alerts'),
        api.get('/api/alerts/engine'),
        api.get('/api/markets/quotes').catch(() => ({ quotes: [] })),
      ]);
      alerts = list.alerts || [];
      channels = (list.channels || []).map((channel) => (typeof channel === 'string' ? channel : channel.id));
      pairs = list.pairs || [];
      engine = enginePayload;
      (quotesPayload.quotes || []).forEach((quote) => quotes.set(quote.symbol, quote));
      paint();
    } catch (error) {
      render(listRoot, state({ title: 'Could not load alerts', text: error.message, tone: 'error' }));
    }
  }

  function paint() {
    renderEngine();
    renderList();
  }

  function renderEngine() {
    render(engineRoot,

      el('div', { class: 'row row--wrap' },
        button('Check targets now', {
          variant: 'bone',
          icon: 'bolt',
          onClick: async (event) => {
            event.currentTarget.disabled = true;
            try {
              const result = await api.post('/api/alerts/check');
              toast(result.message || 'Evaluated', { tone: result.fired ? 'ok' : '' });
            } catch (error) {
              toast(error.message, { tone: 'error', title: 'Check failed' });
            } finally {
              event.currentTarget.disabled = false;
            }
          },
        }),
        button('Ring the phone alarm', {
          variant: 'ghost',
          icon: 'alert',
          onClick: async () => {
            try {
              const result = await api.post('/api/alerts/test-sound', {});
              toast(result.message || 'Alarm played on the phone', { tone: 'ok' });
            } catch (error) {
              toast(error.message, { tone: 'error' });
            }
          },
        }),
        mono(`channels · ${channels.join(' · ')}`)));
  }

  function statCell(label, value) {
    return el('div', { class: 'stat' }, mono(label), el('span', { class: 'stat__value', text: String(value) }));
  }

  function renderList() {
    if (!alerts.length) {
      render(listRoot, state({
        title: 'No alerts armed',
        text: 'Create one: pick an instrument, a level and a delivery channel. The phone evaluates every '
          + 'incoming tick and the REST fallback, so an alert does not depend on one socket.',
        action: button('New alert', { icon: 'plus', onClick: () => openEditor(null) }),
      }));
      return;
    }
    render(listRoot, table({
      columns: [
        { key: 'pair', label: 'Instrument' },
        { key: 'direction', label: 'When' },
        { key: 'target', label: 'Target', numeric: true },
        { key: 'live', label: 'Live', numeric: true },
        { key: 'distance', label: 'Distance', numeric: true },
        { key: 'channel', label: 'Channel' },
        { key: 'state', label: 'Stage' },
        { key: 'actions', label: '', numeric: true },
      ],
      rows: alerts,
      render: (alert) => {
        const live = quotes.get(alert.symbol)?.price ?? alert.currentPrice;
        // A time alert watches the clock, so a price distance would be nonsense.
        const timeAlert = alert.kind === 'time' || alert.isTimeAlert === true;
        const distance = !timeAlert && Number.isFinite(live) && Number.isFinite(alert.target)
          ? ((alert.target - live) / live) * 100
          : null;
        return {
          pair: el('div', { class: 'stack', style: { gap: '2px' } },
            el('span', { class: 'pair', text: alert.pair }),
            alert.note ? el('span', { class: 'hint hint--dim', text: alert.note }) : null),
          direction: timeAlert
            ? chip('at a time', { tone: '' })
            : chip(alert.direction === 'below' ? 'falls to' : 'rises to', {
              tone: alert.direction === 'below' ? 'red' : 'up',
            }),
          target: timeAlert ? (alert.targetInput || '—') : fmt.price(alert.target, alert.precision),
          live: timeAlert ? '—' : Number.isFinite(live) ? fmt.price(live, alert.precision) : '—',
          distance: distance === null
            ? '—'
            : el('span', { class: distance >= 0 ? 'up' : 'down', text: fmt.percent(distance) }),
          channel: pill(alert.channel),
          state: el('button', {
            class: `chip chip--button${alert.enabled ? ' chip--active' : ''}`,
            type: 'button',
            'aria-pressed': String(alert.enabled),
            onClick: () => toggle(alert),
            text: !alert.enabled ? 'paused'
              : timeAlert ? 'waiting for its time'
                : alert.phase === 'confirmation' ? 'waiting for 1m MSS'
                  : alert.confirmationMode === 'mss1m' ? 'waiting for zone' : 'waiting for target',
            title: alert.structureStatus || 'Click to pause or resume',
          }),
          actions: el('div', { class: 'row', style: { justifyContent: 'flex-end', gap: '6px' } },
            iconButton('copy', { title: 'Edit alert', onClick: () => openEditor(alert) }),
            iconButton('trash', { title: 'Delete alert', danger: true, onClick: () => remove(alert) })),
        };
      },
    }));
  }

  async function toggle(alert) {
    try {
      await api.put(`/api/alerts/${encodeURIComponent(alert.id)}`, { enabled: !alert.enabled });
      toast(alert.enabled ? 'Alert paused' : 'Alert armed', { tone: 'ok' });
    } catch (error) {
      toast(error.message, { tone: 'error' });
    }
  }

  async function remove(alert) {
    try {
      await api.del(`/api/alerts/${encodeURIComponent(alert.id)}`);
      toast(`Deleted the ${alert.pair} alert`, { tone: 'ok' });
    } catch (error) {
      toast(error.message, { tone: 'error' });
    }
  }

  function addButton() {
    return el('div', { class: 'row' },
      alerts.length
        ? button('Delete all', {
          variant: 'red',
          icon: 'trash',
          onClick: async () => {
            try {
              const result = await api.del('/api/alerts');
              toast(result.message || 'All alerts deleted', { tone: 'ok' });
            } catch (error) {
              toast(error.message, { tone: 'error' });
            }
          },
        })
        : null,
      button('New alert', { icon: 'plus', onClick: () => openEditor(null) }));
  }

  function openEditor(alert) {
    const draft = {
      pair: alert?.pair || pairs[0] || '',
      target: alert?.targetInput || '',
      note: alert?.note || '',
      channel: alert?.channel || channels[0] || 'Phone',
      confirmationMode: alert?.confirmationMode || 'none',
      confirmationConfig: { zoneRadius: 0, pivotLength: 5, displacementLookback: 10, minPivotAtr: 0.75, minPivotBars: 5, minBreakAtr: 0.10, requireDisplacement: true, ...(alert?.confirmationConfig || {}) },
    };
    const configFields = el('div', { class: 'stack' },
      field({
        label: 'Zone radius (price units)',
        value: String(draft.confirmationConfig.zoneRadius),
        onInput: (value) => { draft.confirmationConfig.zoneRadius = value; },
      }),
      field({
        label: 'Pivot length (1m bars)',
        value: String(draft.confirmationConfig.pivotLength),
        onInput: (value) => { draft.confirmationConfig.pivotLength = value; },
      }),
      field({
        label: 'Minimum pivot separation (ATR)',
        value: String(draft.confirmationConfig.minPivotAtr),
        onInput: (value) => { draft.confirmationConfig.minPivotAtr = value; },
      }),
      field({
        label: 'Minimum pivot separation (bars)',
        value: String(draft.confirmationConfig.minPivotBars),
        onInput: (value) => { draft.confirmationConfig.minPivotBars = value; },
      }),
      field({
        label: 'Minimum break distance (ATR)',
        value: String(draft.confirmationConfig.minBreakAtr),
        onInput: (value) => { draft.confirmationConfig.minBreakAtr = value; },
      }),
      field({
        label: 'FVG displacement lookback (bars)',
        value: String(draft.confirmationConfig.displacementLookback),
        onInput: (value) => { draft.confirmationConfig.displacementLookback = value; },
      }),
    );
    const help = el('div', { class: 'hint hint--dim', text: conditionHelp(draft.confirmationMode) });
    function updateCondition() {
      configFields.style.display = draft.confirmationMode === 'mss1m' ? '' : 'none';
      help.textContent = conditionHelp(draft.confirmationMode);
    }
    updateCondition();
    const body = el('div', { class: 'stack' },
      field({
        label: 'Instrument',
        value: draft.pair,
        options: pairs.map((pair) => [pair, pair]),
        onChange: (value) => { draft.pair = value; },
      }),
      field({
        label: 'Target price',
        value: draft.target,
        placeholder: 'e.g. 2685.40',
        onInput: (value) => { draft.target = value; },
      }),
      field({
        label: 'Delivery channel',
        value: draft.channel,
        options: channels.map((channel) => [channel, channel]),
        onChange: (value) => { draft.channel = value; },
      }),
      field({
        label: 'Condition', value: draft.confirmationMode, options: ALERT_CONDITIONS,
        onChange: (value) => { draft.confirmationMode = value; updateCondition(); },
      }),
      help,
      configFields,
      field({
        label: 'Note',
        value: draft.note,
        rows: 2,
        placeholder: 'Why this level matters',
        onInput: (value) => { draft.note = value; },
      }),
      alert ? el('div', { class: 'hint hint--dim', text: 'Editing restarts the watch.' }) : null);

    const dialog = modal({
      title: alert ? `Edit · ${alert.pair}` : 'New alert',
      rune: '𐰚',
      body,
      actions: [
        button('Cancel', { variant: 'quiet', onClick: () => dialog.close() }),
        button(alert ? 'Save changes' : 'Arm alert', {
          icon: 'check',
          onClick: async (event) => {
            const target = event.currentTarget;
            if (!draft.target.trim()) {
              toast('A target price is required', { tone: 'error' });
              return;
            }
            target.disabled = true;
            try {
              if (alert) {
                await api.put(`/api/alerts/${encodeURIComponent(alert.id)}`, draft);
              } else {
                await api.post('/api/alerts', draft);
              }
              dialog.close();
              toast(alert ? 'Alert updated' : 'Alert armed', { tone: 'ok' });
            } catch (error) {
              toast(error.message, { tone: 'error', title: 'Rejected' });
              target.disabled = false;
            }
          },
        }),
      ],
    });
  }

  off.push(ctx.bus.on('alerts.changed', (data) => {
    if (!data) return;
    alerts = data.alerts || alerts;
    engine = { ...engine, total: data.count ?? engine.total, enabled: data.enabled ?? engine.enabled };
    renderEngine();
    renderList();
  }));

  off.push(ctx.bus.on('quotes.update', (data) => {
    (data?.quotes || []).forEach((quote) => quotes.set(quote.symbol, quote));
    renderList();
  }));

  await load();

  return () => off.forEach((dispose) => dispose());
}

function header(feature) {
  return sectionLabel(feature.rune || '𐰚', feature.title || 'Alerts');
}
