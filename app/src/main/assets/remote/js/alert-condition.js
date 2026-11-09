import { el, field } from './ui.js';

/** Top-level alert conditions shared by the Alerts and chart forms. */
export const ALERT_CONDITIONS = [
  ['none', 'None · alert at target'],
  ['mss1m', 'Market structure shift'],
  ['fvg', 'Fair Value Gap (FVG)'],
  ['ifvg', 'Inverse FVG (IFVG)'],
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
  enableIfvg: false,
  ifvgTimeframe: 1,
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
  if (selectVal === 'fvg') {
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

  if (enableMss && mssTf === 1 && requireDisp && !requireMss5m && !requireFvg5m && !enableFvg && !enableIfvg && !enableRsi) {
    return '1m MSS';
  }
  const parts = [];
  if (enableMss) {
    parts.push(`${tfShort(mssTf)} MSS${requireDisp ? '' : ' (no FVG)'}`);
    if (requireMss5m && mssTf !== 5) parts.push('5m MSS');
    if (requireFvg5m) parts.push('5m FVG');
  }
  if (enableFvg) parts.push(`${tfShort(c.fvgTimeframe)} FVG`);
  if (enableIfvg) parts.push(`${tfShort(c.ifvgTimeframe)} IFVG`);
  if (enableRsi) parts.push(`${tfShort(c.rsiTimeframe)} RSI(${Number(c.rsiLength) || 14})`);
  return [...new Set(parts)].join(' + ') || '1m MSS';
}

export const conditionHelp = (mode, cfg = null) => (mode === 'mss1m'
  ? `After target touch, waits for ${confirmationSummary(cfg)} on closed 1-minute candles.`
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
      draft.confirmationMode = 'mss1m';
      cfg.enableMss = kind === 'mss';
      cfg.enableFvg = kind === 'fvg';
      cfg.enableIfvg = kind === 'ifvg';
      if (kind !== 'mss') cfg.enableRsi = false;
    } else {
      const nextMss = kind === 'mss' ? !boolVal(cfg.enableMss, true) : boolVal(cfg.enableMss, true);
      const nextFvg = kind === 'fvg' ? !boolVal(cfg.enableFvg, false) : boolVal(cfg.enableFvg, false);
      const nextIfvg = kind === 'ifvg' ? !boolVal(cfg.enableIfvg, false) : boolVal(cfg.enableIfvg, false);
      if (!nextMss && !nextFvg && !nextIfvg) {
        draft.confirmationMode = 'none';
      } else {
        cfg.enableMss = nextMss;
        cfg.enableFvg = nextFvg;
        cfg.enableIfvg = nextIfvg;
        if (!nextMss) cfg.enableRsi = false;
      }
    }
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
  const pillsRow = el('div', { class: 'cond-pills' }, mssPill, fvgPill, ifvgPill);

  const mssTfBar = buildTimeframeBar('TF', () => cfg.mssTimeframe, (v) => { cfg.mssTimeframe = v; }, () => { syncAll(); onSummaryChange?.(); });
  const reqFvgToggle = buildToggleRow('Require FVG for shift?', 'Breakout leg must leave an FVG', () => boolVal(cfg.requireDisplacement, true), (v) => { cfg.requireDisplacement = v; }, () => onSummaryChange?.());
  const req5mMssToggle = buildToggleRow('Also confirm 5M MSS?', 'Wait for 5M swing break too', () => boolVal(cfg.requireMss5m, false), (v) => { cfg.requireMss5m = v; }, () => onSummaryChange?.());
  const req5mFvgToggle = buildToggleRow('Require 5M FVG?', 'Closed 5M reversal FVG needed', () => boolVal(cfg.requireFvg5m, false), (v) => { cfg.requireFvg5m = v; }, () => onSummaryChange?.());
  const reqRsiToggle = buildToggleRow('Require RSI cross?', 'Wilder RSI crosses threshold', () => boolVal(cfg.enableRsi, false), (v) => { cfg.enableRsi = v; }, () => { syncAll(); onSummaryChange?.(); });

  const rsiTfBar = buildTimeframeBar('RSI TF', () => cfg.rsiTimeframe, (v) => { cfg.rsiTimeframe = v; }, () => onSummaryChange?.());
  const rsiBox = el('div', { class: 'cond-box cond-span-2' },
    rsiTfBar.node,
    el('div', { class: 'row', style: { gap: '6px' } },
      field({ label: 'RSI period', tip: 'Wilder RSI lookback (14)', value: String(cfg.rsiLength ?? 14), onInput: (v) => { cfg.rsiLength = v; onSummaryChange?.(); } }),
      field({ label: 'Buy ≥', tip: '50 midline, 30 oversold', value: String(cfg.rsiBullLevel ?? 50), onInput: (v) => { cfg.rsiBullLevel = v; } }),
      field({ label: 'Sell ≤', tip: '50 midline, 70 overbought', value: String(cfg.rsiBearLevel ?? 50), onInput: (v) => { cfg.rsiBearLevel = v; } })));

  // Direct `<label class="field">` children inside `mssBox` keep exact label queries
  // and `.parentElement.style.display` contracts intact in a compact 2-column grid.
  const mssBox = el('div', { class: 'cond-mss-grid' },
    el('div', { class: 'cond-span-2' }, mssTfBar.node),
    el('div', { class: 'cond-toggles cond-span-2' },
      reqFvgToggle.node,
      req5mMssToggle.node,
      req5mFvgToggle.node,
      reqRsiToggle.node),
    rsiBox,
    field({
      label: 'Zone radius (price units)',
      tip: '0 = exact line, >0 = ±zone',
      value: String(cfg.zoneRadius),
      onInput: (value) => { cfg.zoneRadius = value; },
    }),
    field({
      label: 'Pivot length (1m bars)',
      tip: 'Candles per side of swing (4-5)',
      value: String(cfg.pivotLength),
      onInput: (value) => { cfg.pivotLength = value; },
    }),
    field({
      label: 'Minimum pivot separation (ATR)',
      tip: 'Min ATR gap from prior swing',
      value: String(cfg.minPivotAtr),
      onInput: (value) => { cfg.minPivotAtr = value; },
    }),
    field({
      label: 'Minimum pivot separation (bars)',
      tip: 'Min bars between two swings',
      value: String(cfg.minPivotBars),
      onInput: (value) => { cfg.minPivotBars = value; },
    }),
    field({
      label: 'Minimum break distance (ATR)',
      tip: 'Close past swing in ATR (0.08)',
      value: String(cfg.minBreakAtr),
      onInput: (value) => { cfg.minBreakAtr = value; },
    }),
    field({
      label: 'FVG displacement lookback (bars)',
      tip: 'Max bars from FVG to break',
      value: String(cfg.displacementLookback),
      onInput: (value) => { cfg.displacementLookback = value; },
    }));

  const fvgTfBar = buildTimeframeBar('FVG TF', () => cfg.fvgTimeframe, (v) => { cfg.fvgTimeframe = v; }, () => onSummaryChange?.());
  const fvgBox = el('div', { class: 'cond-box' }, fvgTfBar.node);

  const ifvgTfBar = buildTimeframeBar('IFVG TF', () => cfg.ifvgTimeframe, (v) => { cfg.ifvgTimeframe = v; }, () => onSummaryChange?.());
  const ifvgBox = el('div', { class: 'cond-box' }, ifvgTfBar.node);

  function syncAll() {
    const active = draft.confirmationMode === 'mss1m';
    const mssOn = active && boolVal(cfg.enableMss, true);
    const fvgOn = active && boolVal(cfg.enableFvg, false);
    const ifvgOn = active && boolVal(cfg.enableIfvg, false);
    const rsiOn = mssOn && boolVal(cfg.enableRsi, false);

    mssPill.dataset.active = String(mssOn);
    fvgPill.dataset.active = String(fvgOn);
    ifvgPill.dataset.active = String(ifvgOn);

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

  syncAll();
  const root = el('div', { class: 'stack', style: { gap: '7px' } }, pillsRow, mssBox, fvgBox, ifvgBox);
  root.sync = syncAll;
  return root;
}
