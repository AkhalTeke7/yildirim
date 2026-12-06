import { namedConfirmationFields, syncNamedFields, GAP_SIZES } from './confirmation-presets.js';
import { el } from './ui.js';

/** Top-level alert conditions shared by the Alerts and chart forms. */
export const ALERT_CONDITIONS = [
  ['none', 'None · alert at target'],
  ['mss1m', 'Market structure shift'],
  ['fvg', 'Fair Value Gap (FVG)'],
  ['ifvg', 'Inverse FVG (IFVG)'],
  ['rsi', 'RSI cross'],
  ['candle', 'Candlestick pattern'],
];

export const CONFIRMATION_TIMEFRAMES = [1, 3, 5, 15, 30, 60];

export const DEFAULT_CONFIRMATION_CONFIG = {
  zoneRadius: 0,
  pivotLength: 5,
  displacementLookback: 10,
  minPivotAtr: 0.75,
  minPivotBars: 5,
  minBreakAtr: 0.10,
  requireDisplacement: true,
  enableMss: true,
  mssTimeframe: 1,
  requireMss5m: false,
  requireFvg5m: false,
  enableFvg: false,
  fvgTimeframe: 1,
  minFvgAtr: 0,
  enableIfvg: false,
  ifvgTimeframe: 1,
  minIfvgAtr: 0,
  enableCandle: false, candleTimeframe: 1, candlePattern: 'any',
  enableRsi: false,
  rsiTimeframe: 1,
  rsiLength: 14,
  rsiBullLevel: 50,
  rsiBearLevel: 50,
};

function tfShort(minutes) {
  const n = Number(minutes) || 1;
  return n >= 60 && n % 60 === 0 ? `${n / 60}h` : `${n}m`;
}

function tfCap(minutes) {
  const n = Number(minutes) || 1;
  return n >= 60 && n % 60 === 0 ? `${n / 60}H` : `${n}M`;
}

function boolVal(v, fallback = false) {
  if (typeof v === 'boolean') return v;
  if (v === 'true' || v === '1' || v === 1) return true;
  if (v === 'false' || v === '0' || v === 0) return false;
  return fallback;
}

export function selectValueForDraft(draft) {
  if (!draft || draft.confirmationMode === 'none') return 'none';
  const c = { ...DEFAULT_CONFIRMATION_CONFIG, ...(draft.confirmationConfig || {}) };
  const mss = boolVal(c.enableMss, true);
  const fvg = boolVal(c.enableFvg, false);
  const ifvg = boolVal(c.enableIfvg, false);
  if (!mss && !fvg && !ifvg && !boolVal(c.enableRsi) && boolVal(c.enableCandle)) return 'candle';
  if (!mss && !fvg && !ifvg && boolVal(c.enableRsi)) return 'rsi';
  if (!mss && fvg && !ifvg) return 'fvg';
  if (!mss && !fvg && ifvg) return 'ifvg';
  return 'mss1m';
}

export function applyConditionSelect(draft, selectVal) {
  if (!draft.confirmationConfig) {
    draft.confirmationConfig = { ...DEFAULT_CONFIRMATION_CONFIG };
  } else {
    for (const [k, v] of Object.entries(DEFAULT_CONFIRMATION_CONFIG)) {
      if (draft.confirmationConfig[k] === undefined) draft.confirmationConfig[k] = v;
    }
  }
  const c = draft.confirmationConfig;
  if (selectVal === 'none') {
    draft.confirmationMode = 'none';
    return;
  }
  draft.confirmationMode = 'mss1m';
  c.enableCandle = selectVal === 'candle';
  if (selectVal === 'candle') {
    c.enableMss = false; c.enableFvg = false; c.enableIfvg = false; c.enableRsi = false;
  } else if (selectVal === 'rsi') {
    c.enableMss = false; c.enableFvg = false; c.enableIfvg = false; c.enableRsi = true;
  } else if (selectVal === 'fvg') {
    c.enableMss = false;
    c.enableFvg = true;
    c.enableIfvg = false;
    c.enableRsi = false;
  } else if (selectVal === 'ifvg') {
    c.enableMss = false;
    c.enableFvg = false;
    c.enableIfvg = true;
    c.enableRsi = false;
  } else {
    c.enableMss = true;
  }
}

export function confirmationSummary(cfg) {
  const c = { ...DEFAULT_CONFIRMATION_CONFIG, ...(cfg || {}) };
  const enableMss = boolVal(c.enableMss, true);
  const enableFvg = boolVal(c.enableFvg, false);
  const enableIfvg = boolVal(c.enableIfvg, false);
  const enableRsi = boolVal(c.enableRsi, false);
  const requireDisp = boolVal(c.requireDisplacement, true);
  const requireMss5m = boolVal(c.requireMss5m, false);
  const requireFvg5m = boolVal(c.requireFvg5m, false);
  const mssTf = Number(c.mssTimeframe) || 1;

  if (enableMss && mssTf === 1 && requireDisp && Number(c.minFvgAtr) === 0 && !requireMss5m && !requireFvg5m && !enableFvg && !enableIfvg && !enableRsi && !boolVal(c.enableCandle)) {
    return '1m MSS';
  }
  const parts = [];
  if (boolVal(c.enableCandle)) parts.push(`${tfShort(c.candleTimeframe)} ${{pin: 'Pin bar', engulfing: 'Engulfing', strong: 'Strong candle', any: 'Reversal candle'}[c.candlePattern] || 'Reversal candle'}`);
  if (enableMss) {
    parts.push(`${tfShort(mssTf)} MSS${requireDisp ? '' : ' (no FVG)'}`);
    if (requireMss5m && mssTf !== 5) parts.push('5m MSS');
    if (requireFvg5m) parts.push('5m FVG');
  }
  const gapName = value => GAP_SIZES.find(([, size]) => size === Number(value))?.[0] || 'Custom';
  if (enableMss && requireDisp && Number(c.minFvgAtr) > 0) parts.push(`${gapName(c.minFvgAtr)} FVG minimum`);
  if (enableFvg) parts.push(`${tfShort(c.fvgTimeframe)} FVG${Number(c.minFvgAtr) > 0 ? ` (${gapName(c.minFvgAtr)}+)` : ''}`);
  if (enableIfvg) parts.push(`${tfShort(c.ifvgTimeframe)} IFVG${Number(c.minIfvgAtr) > 0 ? ` (${gapName(c.minIfvgAtr)}+)` : ''}`);
  if (enableRsi) parts.push(`${tfShort(c.rsiTimeframe)} RSI(${Number(c.rsiLength) || 14})`);
  return [...new Set(parts)].join(' + ') || '1m MSS';
}

export const conditionHelp = (mode, cfg = null) => (mode === 'mss1m'
  ? `After target touch, waits for ${confirmationSummary(cfg)} on closed candles of each selected timeframe.`
  : 'Triggers immediately when price reaches the target.');

function tipIcon(tip) {
  return el('span', {
    class: 'cond-tip',
    tabindex: '0',
    'data-tip': tip,
    text: '?',
    onClick: (event) => { event.stopPropagation(); },
  });
}

function buildTimeframeBar(labelText, getTf, setTf, onChange) {
  const buttons = CONFIRMATION_TIMEFRAMES.map((tf) => el('button', {
    type: 'button',
    class: 'cond-tf-btn',
    text: tfCap(tf),
    onClick: () => {
      setTf(tf);
      sync();
      onChange?.();
    },
  }));
  function sync() {
    const active = Number(getTf()) || 1;
    CONFIRMATION_TIMEFRAMES.forEach((tf, idx) => {
      buttons[idx].dataset.active = String(active === tf);
    });
  }
  sync();
  const node = el('div', { class: 'cond-tf-bar' },
    el('span', { class: 'cond-tf-bar__label', text: labelText }),
    ...buttons);
  return { node, sync };
}

function buildToggleRow(label, tip, getVal, setVal, onChange) {
  const badge = el('span', { class: 'cond-yn' });
  const row = el('div', {
    class: 'cond-toggle-row',
    role: 'switch',
    tabindex: '0',
    onClick: () => {
      setVal(!getVal());
      sync();
      onChange?.();
    },
    onKeydown: (event) => {
      if (event.key === ' ' || event.key === 'Enter') {
        event.preventDefault();
        setVal(!getVal());
        sync();
        onChange?.();
      }
    },
  },
  el('span', { class: 'cond-toggle-row__text', text: label }),
  tipIcon(tip),
  badge);

  function sync() {
    const yes = !!getVal();
    badge.textContent = yes ? 'YES' : 'NO';
    badge.dataset.yes = String(yes);
    row.setAttribute('aria-checked', String(yes));
  }
  sync();
  return { node: row, sync };
}

/**
 * Compact, tooltip-driven multi-condition builder shared by Alerts and Chart modals.
 * `Market structure shift`, `Fair Value Gap (FVG)`, and `Inverse FVG (IFVG)` sit at
 * the top level and can be toggled individually or combined together.
 */
export function buildConfirmationFields(draft, { selectNode = null, onSummaryChange = null } = {}) {
  draft.confirmationConfig = { ...DEFAULT_CONFIRMATION_CONFIG, ...(draft.confirmationConfig || {}) };
  const cfg = draft.confirmationConfig;

  function toggleTop(kind) {
    const active = draft.confirmationMode === 'mss1m';
    if (!active) {
      cfg.enableMss = false; cfg.enableFvg = false; cfg.enableIfvg = false; cfg.enableRsi = false; cfg.enableCandle = false;
    }
    const key = { mss: 'enableMss', fvg: 'enableFvg', ifvg: 'enableIfvg', rsi: 'enableRsi', candle: 'enableCandle' }[kind];
    cfg[key] = !boolVal(cfg[key], false);
    draft.confirmationMode = ['enableMss', 'enableFvg', 'enableIfvg', 'enableRsi', 'enableCandle'].some(k => boolVal(cfg[k])) ? 'mss1m' : 'none';
    syncAll();
    onSummaryChange?.();
  }

  function topPill(kind, label, tip) {
    const check = el('span', { class: 'cond-pill__check', text: '✓' });
    const pillNode = el('button', {
      type: 'button',
      class: 'cond-pill',
      onClick: () => toggleTop(kind),
    }, check, el('span', { text: label }), tipIcon(tip));
    return pillNode;
  }

  const mssPill = topPill('mss', 'Market structure shift', 'Break of opposing swing high/low');
  const fvgPill = topPill('fvg', 'Fair Value Gap (FVG)', '3-candle gap in reversal direction');
  const ifvgPill = topPill('ifvg', 'Inverse FVG (IFVG)', 'Close flipping an opposing FVG');
  const rsiPill = topPill('rsi', 'RSI cross', 'Closed-candle RSI reversal');
  const candlePill = topPill('candle', 'Candles', 'Pin bar, engulfing or strong reversal candle');
  const pillsRow = el('div', { class: 'cond-pills' }, mssPill, fvgPill, ifvgPill, rsiPill, candlePill);

  const mssTfBar = buildTimeframeBar('TF', () => cfg.mssTimeframe, (v) => { cfg.mssTimeframe = v; }, () => { syncAll(); onSummaryChange?.(); });
  const reqFvgToggle = buildToggleRow('Require FVG for shift?', 'Breakout leg must leave an FVG', () => boolVal(cfg.requireDisplacement, true), (v) => { cfg.requireDisplacement = v; }, () => onSummaryChange?.());
  const req5mMssToggle = buildToggleRow('Also confirm 5M MSS?', 'Wait for 5M swing break too', () => boolVal(cfg.requireMss5m, false), (v) => { cfg.requireMss5m = v; }, () => onSummaryChange?.());
  const req5mFvgToggle = buildToggleRow('Require 5M FVG?', 'Closed 5M reversal FVG needed', () => boolVal(cfg.requireFvg5m, false), (v) => { cfg.requireFvg5m = v; }, () => onSummaryChange?.());
  const reqRsiToggle = buildToggleRow('Require RSI cross?', 'Wilder RSI crosses threshold', () => boolVal(cfg.enableRsi, false), (v) => { cfg.enableRsi = v; }, () => { syncAll(); onSummaryChange?.(); });

  const rsiTfBar = buildTimeframeBar('RSI TF', () => cfg.rsiTimeframe, (v) => { cfg.rsiTimeframe = v; }, () => onSummaryChange?.());
  const rsiBox = el('div', { class: 'cond-box' }, rsiTfBar.node, namedConfirmationFields('rsi', cfg, () => { syncAll(); onSummaryChange?.(); }));
  const mssBox = el('div', { class: 'cond-mss-grid' },
    el('div', { class: 'cond-span-2' }, mssTfBar.node),
    el('div', { class: 'cond-toggles cond-span-2' }, reqFvgToggle.node, req5mMssToggle.node, req5mFvgToggle.node, reqRsiToggle.node),
    namedConfirmationFields('mss', cfg, () => { syncAll(); onSummaryChange?.(); }),
    namedConfirmationFields('fvg', cfg, () => { syncAll(); onSummaryChange?.(); }));

  const fvgTfBar = buildTimeframeBar('FVG TF', () => cfg.fvgTimeframe, (v) => { cfg.fvgTimeframe = v; }, () => onSummaryChange?.());
  const fvgBox = el('div', { class: 'cond-box' }, fvgTfBar.node, namedConfirmationFields('fvg', cfg, () => { syncAll(); onSummaryChange?.(); }));

  const ifvgTfBar = buildTimeframeBar('IFVG TF', () => cfg.ifvgTimeframe, (v) => { cfg.ifvgTimeframe = v; }, () => onSummaryChange?.());
  const ifvgBox = el('div', { class: 'cond-box' }, ifvgTfBar.node, namedConfirmationFields('ifvg', cfg, () => { syncAll(); onSummaryChange?.(); }));

  const candleTf = buildTimeframeBar('Candle timeframe', () => cfg.candleTimeframe, v => { cfg.candleTimeframe = v; }, () => { syncAll(); onSummaryChange?.(); });
  const candleBox = el('div', { class: 'cond-box' }, candleTf.node, namedConfirmationFields('candle', cfg, () => { syncAll(); onSummaryChange?.(); }));
  for (const [box, title] of [[mssBox, 'Market structure'], [fvgBox, 'Fair value gap'], [ifvgBox, 'Inverse fair value gap'], [rsiBox, 'RSI cross'], [candleBox, 'Candlestick reversal']]) {
    box.classList.add('confirmation-card');
    box.prepend(el('header', { class: 'confirmation-card__title', text: title }));
    box.append(el('p', { class: 'hint', text: 'Must confirm on the selected timeframe after target touch. Enabled sections are all required.' }));
  }
  let advanced;
  function syncAll() {
    const active = draft.confirmationMode === 'mss1m';
    if (advanced) { advanced.hidden = !active; syncNamedFields(advanced); }
    const mssOn = active && boolVal(cfg.enableMss, true);
    const fvgOn = active && boolVal(cfg.enableFvg, false);
    const ifvgOn = active && boolVal(cfg.enableIfvg, false);
    const rsiOn = active && boolVal(cfg.enableRsi, false);

    candlePill.dataset.active = String(active && boolVal(cfg.enableCandle));
    candleBox.style.display = active && boolVal(cfg.enableCandle) ? '' : 'none';
    candleTf.sync();
    mssPill.dataset.active = String(mssOn);
    fvgPill.dataset.active = String(fvgOn);
    ifvgPill.dataset.active = String(ifvgOn);
    rsiPill.dataset.active = String(rsiOn);

    mssBox.style.display = mssOn ? '' : 'none';
    req5mMssToggle.node.style.display = (Number(cfg.mssTimeframe) || 1) === 5 ? 'none' : '';
    rsiBox.style.display = rsiOn ? '' : 'none';
    fvgBox.style.display = fvgOn ? '' : 'none';
    ifvgBox.style.display = ifvgOn ? '' : 'none';

    mssTfBar.sync();
    reqFvgToggle.sync();
    req5mMssToggle.sync();
    req5mFvgToggle.sync();
    reqRsiToggle.sync();
    rsiTfBar.sync();
    fvgTfBar.sync();
    ifvgTfBar.sync();

    if (selectNode) {
      const targetVal = selectValueForDraft(draft);
      if (selectNode.value !== targetVal) selectNode.value = targetVal;
    }
  }

  advanced = el('details', { class: 'cond-advanced', open: true },
    el('summary', { text: 'Advanced confirmation' }), mssBox, fvgBox, ifvgBox, rsiBox, candleBox,
    el('p', { class: 'hint', text: 'Sizes are minimums relative to recent volatility. Larger gaps also qualify. Custom saved values stay unchanged until you choose a preset.' }));
  const root = el('div', { class: 'stack', style: { gap: '7px' } }, pillsRow, advanced);
  syncAll();
  root.sync = syncAll;
  return root;
}
