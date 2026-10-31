/**
 * Alerts — the armed price levels, their delivery channels and the crossings.
 *
 * Creating, editing, arming and deleting all go through `AlertFactory` and the
 * Room DAO on the phone, which is why the foreground monitor is re-synced by the
 * server and why a change made here appears on the device immediately (and the
 * other way round, over `alerts.changed`).
 */

import { api } from '../api.js';
import {
  button, card, chip, el, fmt, iconButton, modal, mono, pill, render, sectionLabel, state, table, toast, field,
} from '../ui.js';

export default async function alertsView(ctx, container, feature) {
  const off = [];

  let alerts = [];
  let channels = ['Phone', 'Telegram', 'Bale'];
  let pairs = [];
  let triggered = [];
  let quotes = new Map();
  let engine = { total: 0, enabled: 0, feed: '', quotes: 0, triggeredCount: 0 };

  const engineRoot = el('div', { class: 'stack' });
  const listRoot = el('div', { class: 'stack' });
  const historyRoot = el('div', { class: 'stack' });

  render(container,
    header(feature),
    card({ title: 'Engine', rune: '𐰚' }, engineRoot),
    card({ title: 'Armed alerts', rune: '𐰚', actions: addButton() }, listRoot),
    card({ title: 'Recent crossings', rune: '𐰚', actions: clearHistoryButton() }, historyRoot));

  async function load() {
    render(listRoot, state({ title: 'Loading alerts', spin: true }));
    try {
      const [list, enginePayload, history, quotesPayload] = await Promise.all([
        api.get('/api/alerts'),
        api.get('/api/alerts/engine'),
        api.get('/api/alerts/triggered'),
        api.get('/api/markets/quotes').catch(() => ({ quotes: [] })),
      ]);
      alerts = list.alerts || [];
      channels = (list.channels || []).map((channel) => (typeof channel === 'string' ? channel : channel.id));
      pairs = list.pairs || [];
      engine = enginePayload;
      triggered = history.events || [];
      (quotesPayload.quotes || []).forEach((quote) => quotes.set(quote.symbol, quote));
      paint();
    } catch (error) {
      render(listRoot, state({ title: 'Could not load alerts', text: error.message, tone: 'error' }));
    }
  }

  function paint() {
    renderEngine();
    renderList();
    renderHistory();
  }

  function renderEngine() {
    render(engineRoot,
      el('div', { class: 'grid grid--3' },
        statCell('Armed', `${engine.enabled} / ${engine.total}`),
        statCell('Feed', engine.feed || 'unknown'),
        statCell('Prices live', fmt.number(engine.quotes)),
        statCell('Crossings stored', fmt.number(engine.triggeredCount))),
      el('div', { class: 'row row--wrap' },
        button('Check targets now', {
          variant: 'bone',
          icon: 'bolt',
          onClick: async (event) => {
            event.currentTarget.disabled = true;
            try {
              const result = await api.post('/api/alerts/check');
              toast(result.message || 'Evaluated', { tone: result.fired ? 'ok' : '' });
              if (result.triggered) {
                triggered = result.triggered;
                renderHistory();
              }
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
        { key: 'state', label: 'Armed' },
        { key: 'actions', label: '', numeric: true },
      ],
      rows: alerts,
      render: (alert) => {
        const live = quotes.get(alert.symbol)?.price ?? alert.currentPrice;
        const distance = Number.isFinite(live) && Number.isFinite(alert.target)
          ? ((alert.target - live) / live) * 100
          : null;
        return {
          pair: el('div', { class: 'stack', style: { gap: '2px' } },
            el('span', { class: 'pair', text: alert.pair }),
            alert.note ? el('span', { class: 'hint hint--dim', text: alert.note }) : null),
          direction: chip(alert.direction === 'below' ? 'falls to' : 'rises to', {
            tone: alert.direction === 'below' ? 'red' : 'up',
          }),
          target: fmt.price(alert.target, alert.precision),
          live: Number.isFinite(live) ? fmt.price(live, alert.precision) : '—',
          distance: distance === null
            ? '—'
            : el('span', { class: distance >= 0 ? 'up' : 'down', text: fmt.percent(distance) }),
          channel: pill(alert.channel),
          state: el('button', {
            class: `chip chip--button${alert.enabled ? ' chip--active' : ''}`,
            type: 'button',
            'aria-pressed': String(alert.enabled),
            onClick: () => toggle(alert),
            text: alert.enabled ? 'armed' : 'paused',
          }),
          actions: el('div', { class: 'row', style: { justifyContent: 'flex-end', gap: '6px' } },
            iconButton('copy', { title: 'Edit alert', onClick: () => openEditor(alert) }),
            iconButton('trash', { title: 'Delete alert', danger: true, onClick: () => remove(alert) })),
        };
      },
    }));
  }

  function renderHistory() {
    if (!triggered.length) {
      render(historyRoot, state({ title: 'No crossings yet', text: 'Fired alerts land here with the chart the phone rendered at the crossing.' }));
      return;
    }
    render(historyRoot, table({
      columns: [
        { key: 'when', label: 'When' },
        { key: 'pair', label: 'Instrument' },
        { key: 'target', label: 'Target', numeric: true },
        { key: 'channel', label: 'Channel' },
        { key: 'source', label: 'Source' },
        { key: 'chart', label: '', numeric: true },
      ],
      rows: triggered,
      render: (event) => ({
        when: mono(fmt.dateTime(Date.parse(event.triggeredAt) || Date.now()), 'bone'),
        pair: el('span', { class: 'pair', text: event.pair }),
        target: event.target,
        channel: pill(event.channel),
        source: mono(event.source || ''),
        chart: event.hasChart
          ? iconButton('eye', { title: 'Open the chart image', onClick: () => showChart(event) })
          : mono('no image'),
      }),
    }));
  }

  function showChart(event) {
    const image = el('img', {
      src: api.url(`/api/alerts/triggered/${encodeURIComponent(event.id)}/chart.jpg`),
      alt: `Chart rendered when ${event.pair} crossed ${event.target}`,
      style: { width: '100%', borderRadius: '4px', border: '1px solid var(--line)', background: 'var(--bg)' },
    });
    modal({
      title: `${event.pair} · ${event.target}`,
      rune: '𐰚',
      body: [image, mono(`crossed ${event.triggeredAt} · delivered over ${event.channel}`)],
    });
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

  function clearHistoryButton() {
    return button('Clear history', {
      variant: 'quiet',
      icon: 'trash',
      disabled: !triggered.length,
      onClick: async () => {
        try {
          const result = await api.del('/api/alerts/triggered');
          toast(result.message || 'History cleared', { tone: 'ok' });
        } catch (error) {
          toast(error.message, { tone: 'error' });
        }
      },
    });
  }

  function openEditor(alert) {
    const draft = {
      pair: alert?.pair || pairs[0] || '',
      target: alert?.targetInput || '',
      note: alert?.note || '',
      channel: alert?.channel || channels[0] || 'Phone',
    };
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
        label: 'Note',
        value: draft.note,
        rows: 2,
        placeholder: 'Why this level matters',
        onInput: (value) => { draft.note = value; },
      }),
      el('div', { class: 'hint hint--dim' },
        'The direction is derived from the live price, exactly like the phone does: a target above the '
        + 'current price arms "rises to", below arms "falls to".'));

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

  off.push(ctx.bus.on('triggered.changed', (data) => {
    if (!data) return;
    triggered = data.events || triggered;
    engine = { ...engine, triggeredCount: data.count ?? engine.triggeredCount };
    renderEngine();
    renderHistory();
  }));

  off.push(ctx.bus.on('quotes.update', (data) => {
    (data?.quotes || []).forEach((quote) => quotes.set(quote.symbol, quote));
    renderList();
  }));

  await load();

  return () => off.forEach((dispose) => dispose());
}

function header(feature) {
  return el('div', { class: 'stack', style: { gap: '4px' } },
    sectionLabel(feature.rune || '𐰚', feature.title || 'Alerts'),
    el('div', { class: 'row row--wrap' },
      el('span', { class: 'hint grow', text: feature.summary || '' }),
      pill(`mirrors ${feature.screen || 'AlertScreen'}`)));
}
