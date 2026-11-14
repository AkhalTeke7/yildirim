import { region, renderWorkspace } from '../desktop.js';
/** Bento alert document. Direction is inferred by AlertFactory, never selected here. */
import {
  report, getAlerts, getQuotes, getMarketPairs, getTriggered,
  saveAlert, updateAlert, deleteAlert, checkTargets, testSound,
} from '../actions.js';
import {
  ALERT_CONDITIONS, applyConditionSelect, conditionHelp,
  DEFAULT_CONFIRMATION_CONFIG, selectValueForDraft, buildConfirmationFields,
} from '../../alert-condition.js';
import {
  btn, chip, circleBtn, el, hint, input, label, mono, openSheet, render,
  select, tile, titleRow, toggle, textarea, flower, emptyState, icon,
} from '../kit.js';

const glyph = (symbol = '') => /XAU|Gold/i.test(symbol) ? 'Au' : /XAG|Silver/i.test(symbol) ? 'Ag' : symbol.replace(/[^A-Za-z]/g, '').slice(0, 2);

export default async function alertsView(ctx) {
  const page = el('div', { class: 'b-stack b-alert-document' });
  const editorHost = el('div', { class: 'b-desktop-only b-alert-editor', hidden: true });
  const feedHost = region('feed');
  const armedCount = mono('');
  let mounted = false;
  let list = { alerts: [], channels: [], pairs: [] };
  let markets = [];
  let quotes = new Map();
  let disposed = false, generation = 0, refreshEditorQuote = null, editorSheet = null;
  const metaFor = (pair) => markets.find((entry) => entry.pair === pair || entry.symbol === pair);
  const liveFor = (pair) => {
    const meta = metaFor(pair);
    return quotes.get(meta?.symbol)?.price ?? meta?.price ?? null;
  };

  async function reload() {
    const ticket = ++generation;
    const [alerts, quotesPayload, pairsPayload] = await Promise.all([
      getAlerts(), getQuotes().catch(() => ({ quotes: [] })), getMarketPairs().catch(() => ({ pairs: [] })),
    ]);
    if (disposed || ticket !== generation) return;
    list = { ...alerts, alerts: alerts.alerts || [], pairs: alerts.pairs || [] };
    list.channels = (alerts.channels || ['Phone']).map((entry) => typeof entry === 'string' ? entry : entry.id || entry.label);
    markets = pairsPayload.pairs || [];
    quotes = new Map((quotesPayload.quotes || []).map((quote) => [quote.symbol, quote]));
    paint(); refreshEditorQuote?.();
  }
  async function act(call, message) {
    const answer = await report(ctx, call, message);
    if (answer.ok && !disposed) await reload();
  }

  function alertTile(alert) {
    const timed = alert.kind === 'time' || alert.isTimeAlert;
    const title = alert.pair || alert.symbol || 'Alert';
    const enabled = Boolean(alert.enabled);
    const enabledToggle = toggle(enabled, async (next) => {
      enabledToggle.disabled = true;
      const answer = await report(ctx, () => updateAlert(alert.id, { enabled: next }), next ? 'Alert armed' : 'Alert paused');
      if (answer.ok) await reload();
      else { enabledToggle.setAttribute('aria-checked', String(enabled)); enabledToggle.classList.toggle('is-on', enabled); }
      enabledToggle.disabled = false;
    });
    enabledToggle.setAttribute('aria-label', `Arm ${title}`);
    const stamp = Number(alert.triggerTime);
    const level = timed ? (Number.isFinite(stamp) && stamp > 0 ? new Date(stamp).toLocaleString() : alert.targetInput || '—')
      : String(alert.targetInput ?? alert.target ?? '—');
    return el('article', { class: 'b-alert-compact', 'aria-label': `${title} alert` },
      flower({ glyph: glyph(alert.symbol || title), shape: 'cloud', color: enabled ? 'var(--accent)' : 'var(--ink-dim)', size: 48 }),
      el('div', { class: 'b-grow' },
        el('button', { class: 'b-alert-name', type: 'button', onClick: () => editor(alert), 'aria-label': `Edit ${title}` }, title),
        el('div', { class: 'b-alert-level-line' },
          el('span', { class: 'b-alert-direction', text: timed ? 'TIME' : alert.state === 'down' ? 'BELOW' : 'ABOVE' }), mono(level)),
        chip(alert.channel || 'Phone', { sm: true }),
        alert.note?.trim() ? el('p', { class: 'b-alert-note', text: alert.note }) : null),
      el('div', { class: 'b-alert-row-actions' }, enabledToggle,
        circleBtn('trash', { size: 'sm', variant: 'plain', label: `Delete ${title}`, onClick: () => act(() => deleteAlert(alert.id), 'Alert deleted') })));
  }

  async function history() {
    const body = el('div', { class: 'b-stack' }, hint('Reading alert history…'));
    const sheet = openSheet({ title: 'Alert history', eyebrow: 'Triggered alerts', body });
    try {
      const payload = await getTriggered();
      if (!sheet.panel.isConnected) return;
      const events = payload.events || payload.triggered || [];
      render(body, ...(events.length ? events.map((event) => tile({ pad: 'lg' },
        el('strong', { text: event.pair || event.symbol || 'Alert' }),
        mono(String(event.targetInput ?? event.target ?? '—')), hint(event.note || event.message || ''),
        hint(String(event.triggeredAt || event.time || '')))) : [hint('No triggered alerts yet.')]));
    } catch (error) { if (sheet.panel.isConnected) render(body, hint(error.message)); }
  }

  function paint() {
    const armed = list.alerts.filter((alert) => alert.enabled).length;
    armedCount.textContent = `${armed} ARMED`;
    // Never detach an active editor on a quote tick: that closes native select
    // popups and loses input focus/caret even when the draft nodes are reused.
    if (!mounted) {
      renderWorkspace(page, 'alerts', region('heading', titleRow('Alerts', { right: armedCount })), feedHost, region('editor', editorHost));
      mounted = true;
    }
    render(feedHost,
        region('quick', el('div', { class: 'b-alert-quick' },
          tile({ tone: 'lime', art: 'bc', pad: 'lg', attrs: { 'aria-label': 'Check targets now' }, click: () => act(checkTargets, 'Targets checked') },
            el('div', { class: 'b-alert-quick__icons' }, flower({ glyphIcon: 'bolt', color: 'var(--on-accent)', glyphColor: 'var(--accent)', size: 38 }), icon('arrowUpRight', 20)),
            el('strong', { text: 'Check targets now' }), hint('Evaluate alerts against live prices')),
          tile({ tone: 'plum', art: 'ab', pad: 'lg', attrs: { 'aria-label': 'Ring the phone alarm' }, click: () => report(ctx, testSound, 'Phone alarm requested') },
            el('div', { class: 'b-alert-quick__icons' }, flower({ glyphIcon: 'alert', color: 'var(--rose)', size: 38 }), icon('arrowUpRight', 20)),
            el('strong', { text: 'Ring the phone alarm' }), hint('Play the alarm on the paired phone')))),
        region('alerts', tile({ wide: true, pad: 'lg', class: 'b-armed-alerts' },
          el('div', { class: 'b-row b-row--between b-armed-alerts__head' }, label('Armed alerts'),
            el('div', { class: 'b-row' }, chip('History', { sm: true, onClick: history }),
              circleBtn('plus', { variant: 'accent', label: 'New alert', onClick: () => editor(null) }))),
          list.alerts.length ? el('div', { class: 'b-alert-list' }, ...list.alerts.map(alertTile)) :
            emptyState({ title: 'No alerts armed', icon: 'bell',
              text: 'Pick an instrument, a level and a delivery channel. The phone checks every tick, with a REST fallback, so no alert hangs on one socket.',
              action: btn('New alert', { icon: 'plus', onClick: () => editor(null) }) })),
          list.alerts.length ? tile({ wide: true, tone: 'dashed', class: 'b-alert-add', click: () => editor(null), attrs: { 'aria-label': 'New alert' } }, icon('plus', 18), label('New alert')) : null));
  }

  function editor(alert) {
    editorSheet?.close();
    const timed = alert?.kind === 'time' || alert?.isTimeAlert;
    const pair = alert?.pair || list.pairs[0] || markets[0]?.pair || '';
    const draft = { pair, target: String(alert?.targetInput ?? alert?.target ?? liveFor(pair) ?? ''),
      note: alert?.note || '', channel: alert?.channel || list.channels[0] || 'Phone',
      confirmationMode: alert?.confirmationMode || 'none',
      confirmationConfig: { ...DEFAULT_CONFIRMATION_CONFIG, ...(alert?.confirmationConfig || {}) } };
    const desktop = window.matchMedia('(min-width: 721px)').matches;
    const dismiss = () => {
      refreshEditorQuote = null; editorHost.hidden = true; page.classList.remove('has-alert-editor');
      render(editorHost); editorSheet?.close(); editorSheet = null;
    };
    const pairOptions = [...new Set([draft.pair, ...list.pairs, ...markets.map((entry) => entry.pair)].filter(Boolean))];
    const pairGlyph = flower({ glyph: glyph(metaFor(draft.pair)?.symbol || draft.pair), shape: 'cloud', color: 'var(--accent)', size: 48 });
    const pairField = select(pairOptions.map((value) => ({ id: value, label: value })), draft.pair, (value) => {
      draft.pair = value;
      const live = liveFor(value);
      if (!timed) { draft.target = live == null ? '' : Number(live).toFixed(metaFor(value)?.fixed ?? 5); targetField.value = draft.target; }
      pairGlyph.replaceChildren(...flower({ glyph: glyph(metaFor(value)?.symbol || value), shape: 'cloud', color: 'var(--accent)', size: 48 }).childNodes);
      refreshEditorQuote?.();
    });
    pairField.setAttribute('aria-label', 'Instrument');
    const liveLabel = mono('');
    const refreshQuote = () => {
      const live = liveFor(draft.pair), value = Number(draft.target), fixed = metaFor(draft.pair)?.fixed ?? 5;
      const available = live != null && Number.isFinite(Number(live));
      liveLabel.textContent = available ? `NOW ${Number(live).toFixed(fixed)}${draft.target.trim() && Number.isFinite(value) ? ` · ${value >= live ? '+' : ''}${(value - live).toFixed(fixed)}` : ''}` : 'Live quote unavailable';
    };
    const targetField = input({ value: timed ? localDateTime(alert.triggerTime) : draft.target,
      label: timed ? 'When' : 'Target price', type: timed ? 'datetime-local' : 'text', class: 'b-alert-target',
      placeholder: 'Enter a level', onInput: (value) => { draft.target = value; refreshQuote(); } });
    const step = (direction) => {
      const fixed = metaFor(draft.pair)?.fixed ?? 2;
      const amount = fixed >= 4 ? .001 : .5;
      const value = Number(draft.target.trim() || liveFor(draft.pair));
      if (!Number.isFinite(value)) return;
      draft.target = Math.max(amount, value + direction * amount).toFixed(fixed); targetField.value = draft.target; refreshQuote();
    };
    const channelRow = el('div', { class: 'b-alert-delivery', role: 'group', 'aria-label': 'Deliver via' });
    const paintChannels = () => render(channelRow, ...list.channels.map((name) => {
      const button = chip(name, { active: name === draft.channel, onClick: () => { draft.channel = name; paintChannels(); } });
      button.setAttribute('aria-pressed', String(name === draft.channel)); return button;
    }));
    // Keep the real shared multi-condition builder; the form never posts an
    // Above/Below/Crosses field. AlertFactory infers state from the live quote.
    const help = hint(conditionHelp(draft.confirmationMode, draft.confirmationConfig));
    const conditionField = select(ALERT_CONDITIONS.map(([id, title]) => ({ id, label: title })), selectValueForDraft(draft));
    const immediate = chip('Immediate', { active: draft.confirmationMode === 'none', onClick: () => {
      applyConditionSelect(draft, 'none'); configHost.sync(); syncCondition();
    } });
    const rsi = chip('RSI', { onClick: () => {
      const active = draft.confirmationMode !== 'none' && draft.confirmationConfig.enableRsi;
      draft.confirmationMode = 'mss1m';
      draft.confirmationConfig.enableMss = true; draft.confirmationConfig.enableRsi = !active;
      configHost.sync(); syncCondition();
    } });
    const syncCondition = () => {
      immediate.classList.toggle('b-chip--active', draft.confirmationMode === 'none');
      immediate.setAttribute('aria-pressed', String(draft.confirmationMode === 'none'));
      rsi.classList.toggle('b-chip--active', draft.confirmationMode !== 'none' && draft.confirmationConfig.enableRsi);
      rsi.setAttribute('aria-pressed', String(draft.confirmationMode !== 'none' && draft.confirmationConfig.enableRsi));
      help.textContent = conditionHelp(draft.confirmationMode, draft.confirmationConfig);
      advanced.hidden = draft.confirmationMode === 'none';
    };
    const configHost = buildConfirmationFields(draft, { selectNode: conditionField, onSummaryChange: syncCondition });
    configHost.classList.add('b-confirmation-fields');
    const conditionPills = configHost.querySelector('.cond-pills');
    [...conditionPills.children].forEach((button, index) => {
      const title = button.querySelector('span:not(.cond-pill__check)');
      button.setAttribute('aria-label', title.textContent);
      title.textContent = ['MSS', 'FVG', 'iFVG'][index];
    });
    const advanced = el('details', { class: 'b-alert-confirmation-details' },
      el('summary', { text: 'Confirmation settings' }), configHost);
    const noteField = textarea({ value: draft.note, label: 'Note', maxlength: 500, placeholder: 'Why this level?', onInput: (value) => { draft.note = value; } });
    const body = el('div', { class: 'b-stack b-alert-form' },
      tile({ wide: true, tone: 'violet', art: 'ab', pad: 'lg', class: 'b-alert-instrument' }, pairGlyph,
        el('div', { class: 'b-grow' }, label('Instrument'), pairField)),
      tile({ wide: true, pad: 'lg', art: 'c', class: 'b-alert-level' }, label(timed ? 'When' : 'Level'),
        el('div', { class: 'b-row' }, targetField, timed ? null : el('div', { class: 'b-row' },
          circleBtn('minus', { variant: 'plain', label: 'Decrease level', onClick: () => step(-1) }),
          circleBtn('plus', { variant: 'violet', label: 'Increase level', onClick: () => step(1) }))), timed ? null : liveLabel),
      tile({ wide: true, pad: 'lg', class: 'b-alert-note-field' }, label('Note'), noteField),
      el('div', { class: 'b-stack' }, label('Deliver via'), channelRow),
      timed ? null : el('div', { class: 'b-stack b-alert-confirmation b-confirmation-fields' }, label('Confirmation'),
        el('div', { class: 'b-alert-condition-chips' }, immediate, conditionPills, rsi), advanced, help),
      btn(alert ? 'Save changes' : 'Arm alert', { icon: 'bell', wide: true, onClick: async (event) => {
        const value = timed ? new Date(targetField.value).getTime() : Number(draft.target);
        if (!targetField.value.trim() || !Number.isFinite(value) || (timed ? value <= Date.now() : value <= 0)) {
          ctx.toast(timed ? 'Choose a future moment' : 'Enter a positive target price', { tone: 'error' }); return;
        }
        const button = event.currentTarget; button.disabled = true;
        const payload = timed ? { pair: draft.pair, kind: 'time', triggerTime: value, channel: draft.channel, note: draft.note } : draft;
        const answer = await report(ctx, () => alert ? updateAlert(alert.id, payload) : saveAlert(payload), alert ? 'Alert updated' : 'Alert armed');
        if (!answer.ok) { button.disabled = false; return; }
        dismiss(); await reload();
      } }), btn('Cancel', { variant: 'ghost', onClick: dismiss }));
    paintChannels(); syncCondition(); refreshEditorQuote = refreshQuote; refreshQuote();
    if (desktop) {
      editorHost.hidden = false; page.classList.add('has-alert-editor');
      render(editorHost, titleRow(alert ? 'Edit alert' : 'New alert', { right: circleBtn('close', { size: 'sm', label: 'Close alert editor', onClick: dismiss }) }), body);
      requestAnimationFrame(() => pairField.focus({ preventScroll: true }));
    } else editorSheet = openSheet({ eyebrow: 'Create & track alerts', title: alert ? 'Edit alert' : 'New alert', body,
      onClose: () => { refreshEditorQuote = null; editorSheet = null; } });
  }

  await reload();
  if (ctx.parts[0] === 'new' || ctx.params?.new === '1') editor(null);
  const off = [ctx.on?.('alerts.changed', () => reload().catch(() => {})), ctx.on?.('quotes.update', () => reload().catch(() => {}))].filter(Boolean);
  return { node: page, dispose: () => { disposed = true; generation++; refreshEditorQuote = null; editorSheet?.close(); off.forEach((dispose) => dispose()); } };
}

function localDateTime(value) {
  const date = new Date(Number(value));
  return Number.isFinite(date.getTime()) ? new Date(date.getTime() - date.getTimezoneOffset() * 60000).toISOString().slice(0, 16) : '';
}
