/**
 * Alerts — kit 12 (empty), 13 (armed) and 14 (the new-alert sheet).
 * The empty state and the list are the same composition with different bodies:
 * the flower illustration is drawn, not an icon font.
 */

import { getAlerts, saveAlert, setAlertEnabled, deleteAlert, checkTargets, testSound, PAIRS } from '../data.js';
import {
  btn, chip, circleBtn, el, emptyState, flower, hint, icon, input, label, openSheet,
  render, scrollRow, segment, stepper, tile, titleRow, num,
} from '../kit.js';

export default async function alertsView(ctx) {
  const data = await getAlerts();
  const page = el('div', { class: 'b-stack' });
  const armed = el('div', { class: 'b-stack' });
  let alerts = data.alerts;
  let channels = data.channels;

  function priceOf(alert) {
    const quote = data.quotes.find((entry) => entry.symbol === alert.symbol);
    return Number(alert.currentPrice ?? quote?.price ?? 4070.59);
  }

  function alertRow(alert) {
    const live = priceOf(alert);
    const distance = Number(alert.target) - live;
    const direction = String(alert.direction || 'above').toLowerCase();
    return el('div', { class: `b-list-row${alert.enabled === false ? ' b-list-row--dead' : ''}` },
      flower({ glyph: PAIRS.find((pair) => pair.pair === alert.pair)?.glyph || 'Au',
        color: alert.enabled === false ? 'var(--rose)' : 'var(--accent)', size: 52 }),
      el('div', { class: 'b-grow' },
        el('div', { class: 'b-list-row__title', text: alert.pair || 'Gold / USD' }),
        el('div', { class: 'b-list-row__sub' },
          el('span', { style: { color: 'var(--accent)' }, text: direction.toUpperCase() }),
          el('span', { text: ` ${num(Number(alert.target || 0), 2)} · ${Math.abs(distance).toFixed(2)} away` })),
        el('div', { class: 'b-row b-row--wrap', style: { marginTop: '8px' } },
          chip(alert.channel || 'Phone', { sm: true }))),
      el('div', { class: 'b-row', style: { gap: '6px' } },
        el('button', {
          class: `b-toggle${alert.enabled !== false ? ' is-on' : ''}`, type: 'button', role: 'switch',
          'aria-checked': String(alert.enabled !== false),
          onClick: async (event) => {
            const next = !event.currentTarget.classList.contains('is-on');
            alert.enabled = next;
            event.currentTarget.classList.toggle('is-on', next);
            const result = await setAlertEnabled(alert.id, next);
            if (result.error) ctx.toast(result.error, { tone: 'error' });
          },
        }),
        circleBtn('trash', { size: 'sm', variant: 'plain', label: 'Delete alert', onClick: async () => {
          const result = await deleteAlert(alert.id);
          alerts = alerts.filter((entry) => entry.id !== alert.id);
          repaint();
          ctx.toast(result.error || 'Alert removed', { tone: result.error ? 'error' : 'ok' });
        } })));
  }

  function featureTiles() {
    return el('div', { class: 'b-grid' },
      tile({ tone: 'lime', art: 'abc', click: async () => {
        const result = await checkTargets();
        ctx.toast(result.message || result.error || 'Targets checked', { tone: result.error ? 'error' : 'ok' });
      } },
        el('div', { class: 'b-row b-row--between' },
          circleBtn('bolt', { variant: 'plain', size: 'sm', label: 'Check now' }),
          icon('arrowUpRight', 18)),
        el('span', { class: 'b-tile__value b-tile__value--md', text: 'Check targets now' })),
      tile({ tone: 'plum', art: 'ab', click: async () => {
        const result = await testSound();
        ctx.toast(result.message || result.error || 'Phone alarm rung', { tone: result.error ? 'error' : 'ok' });
      } },
        el('div', { class: 'b-row b-row--between' },
          circleBtn('alert', { variant: 'plain', size: 'sm', label: 'Ring' }),
          icon('arrowUpRight', 18)),
        el('span', { class: 'b-tile__value b-tile__value--md', text: 'Ring the phone alarm' })));
  }

  function channelsRow() {
    return tile({ wide: true, pad: 'sm' },
      el('div', { class: 'b-row b-row--wrap' },
        label('Channels'),
        ...channels.map((channel) => chip(channel, { sm: true, dot: true }))));
  }

  function repaint() {
    render(page,
      titleRow('Alerts', { right: el('div', { class: 'b-row' },
        el('span', { class: 'b-tile__value b-tile__value--md', style: { color: 'var(--accent)' }, text: String(alerts.filter((a) => a.enabled !== false).length) }),
        label('Armed')) }),
      featureTiles(),
      channelsRow(),
      armed);
    render(armed,
      tile({ wide: true, pad: 'lg' },
        el('div', { class: 'b-row b-row--between' },
          label('Armed alerts'),
          circleBtn('plus', { variant: 'accent', size: 'sm', label: 'New alert', onClick: () => ctx.go('alerts/new') })),
        alerts.length
          ? el('div', { class: 'b-list', style: { marginTop: '14px' } }, ...alerts.map(alertRow))
          : emptyState({
            title: 'No alerts armed',
            text: 'Pick an instrument, a level and a delivery channel. The phone checks every tick, with a REST fallback, so no alert hangs on one socket.',
            action: btn('New alert', { icon: 'plus', onClick: () => ctx.go('alerts/new') }),
          })),
      tile({ wide: true, dashed: true, click: () => ctx.go('alerts/new') },
        el('div', { class: 'b-center' }, chip('+  New alert', { active: true }))));
  }

  repaint();
  if (ctx.parts[0] === 'new') newAlertSheet(ctx, data, () => { alerts = [...alerts]; repaint(); });
  return page;
}

function newAlertSheet(ctx, data, onSaved) {
  const draft = { pair: data.pairs[0] || 'Gold / USD', direction: 'above', level: 4075, channels: ['Phone', 'Telegram'] };
  const levelValue = el('span', { class: 'b-tile__value b-tile__value--xl', text: num(draft.level, 2) });
  const body = el('div', { class: 'b-stack' },
    tile({ tone: 'violet', wide: true, art: 'ab', pad: 'lg' },
      el('div', { class: 'b-row', style: { gap: '12px' } },
        flower({ glyph: 'Au', color: 'var(--accent)', size: 54 }),
        el('div', { class: 'b-grow' }, label('Instrument'),
          el('span', { class: 'b-tile__value b-tile__value--md', text: draft.pair })),
        circleBtn('chevronDown', { size: 'sm', variant: 'plain', label: 'Pick instrument', onClick: () => {
          const next = data.pairs[(data.pairs.indexOf(draft.pair) + 1) % data.pairs.length];
          draft.pair = next;
          ctx.toast(`Instrument · ${next}`);
        } }))),
    segment([{ id: 'above', label: 'Above' }, { id: 'below', label: 'Below' }, { id: 'crosses', label: 'Crosses' }],
      draft.direction, (next) => { draft.direction = next; }),
    tile({ wide: true, pad: 'lg', art: 'c' },
      label('Level'),
      el('div', { class: 'b-row b-row--between' },
        levelValue,
        el('div', { class: 'b-row', style: { gap: '8px' } },
          circleBtn('minus', { size: 'sm', variant: 'plain', label: 'Step down', onClick: () => {
            draft.level = Number((draft.level - 0.1).toFixed(2)); levelValue.textContent = num(draft.level, 2);
          } }),
          circleBtn('plus', { variant: 'violet', size: 'sm', label: 'Step up', onClick: () => {
            draft.level = Number((draft.level + 0.1).toFixed(2)); levelValue.textContent = num(draft.level, 2);
          } }))),
      hint('now 4070.59 · +4.41')),
    label('Deliver via'),
    el('div', { class: 'b-row b-row--wrap' },
      ...['Phone', 'Telegram', 'Bale'].map((channel) => chip(channel, {
        outline: draft.channels.includes(channel),
        onClick: (event) => {
          const node = event.currentTarget;
          if (draft.channels.includes(channel)) {
            draft.channels = draft.channels.filter((entry) => entry !== channel);
            node.classList.remove('b-chip--outline');
          } else {
            draft.channels = [...draft.channels, channel];
            node.classList.add('b-chip--outline');
          }
        },
      }))),
    btn('Arm alert', { icon: 'bell', wide: true, onClick: async () => {
      const result = await saveAlert({
        pair: draft.pair, kind: 'price', direction: draft.direction,
        target: draft.level, targetInput: num(draft.level, 2), channel: draft.channels[0] || 'Phone',
      });
      ctx.toast(result.error || 'Alert armed', { tone: result.error ? 'error' : 'ok' });
      if (!result.error) { ctx.closeSheet(); ctx.go('alerts'); onSaved?.(); }
    } }));
  openSheet({ eyebrow: 'New alert', title: 'New alert', body });
}
