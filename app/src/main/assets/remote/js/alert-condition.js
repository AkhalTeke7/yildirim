import { el, field } from './ui.js';

/** Optional alert condition shared by the Alerts and chart forms. */
export const ALERT_CONDITIONS = [
  ['none', 'None · alert immediately at target'],
  ['mss1m', 'Confirm after target touch · MSS / FVG / IFVG / RSI'],
];

export const CONFIRMATION_TIMEFRAMES = [
  ['1', '1M (1 minute)'],
  ['3', '3M (3 minutes)'],
  ['5', '5M (5 minutes)'],
  ['15', '15M (15 minutes)'],
  ['30', '30M (30 minutes)'],
  ['60', '1H (1 hour)'],
];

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

function boolVal(v, fallback = false) {
  if (typeof v === 'boolean') return v;
  if (v === 'true' || v === '1' || v === 1) return true;
  if (v === 'false' || v === '0' || v === 0) return false;
  return fallback;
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
  ? `After the zone is reached, a rising approach waits for bearish confirmation and a falling approach waits for bullish confirmation (${confirmationSummary(cfg)}; evaluated on closed 1-minute candles and selected timeframes).`
  : 'The alert triggers immediately when price reaches the target.');

/**
 * Builds the multi-condition confirmation editor shared by Alerts and Chart modals.
 * All selected conditions are combined with AND logic after the target zone is touched.
 */
export function buildConfirmationFields(draft, { onSummaryChange = null } = {}) {
  draft.confirmationConfig = { ...DEFAULT_CONFIRMATION_CONFIG, ...(draft.confirmationConfig || {}) };
  const cfg = draft.confirmationConfig;

  const notify = () => {
    // Ensure at least one post-touch condition remains active while in confirmation mode.
    if (!boolVal(cfg.enableMss, true) && !boolVal(cfg.enableFvg, false) && !boolVal(cfg.enableIfvg, false) && !boolVal(cfg.enableRsi, false)) {
      cfg.enableMss = true;
    }
    onSummaryChange?.();
  };

  function conditionCard({ title, subtitle, getChecked, setChecked, bodyNodes }) {
    const bodyWrap = el('div', { class: 'stack', style: { gap: '8px', marginTop: '8px', paddingTop: '8px', borderTop: '1px solid var(--line, rgba(255,255,255,0.08))' } }, ...bodyNodes);
    const checkbox = el('input', {
      type: 'checkbox',
      style: { width: '16px', height: '16px', marginTop: '2px', accentColor: 'var(--bone, #e6e1d6)', cursor: 'pointer' },
      onChange: (event) => {
        const next = event.target.checked;
        setChecked(next);
        notify();
        syncVisibility();
      },
    });
    const cardNode = el('div', {
      style: {
        border: '1px solid var(--line-strong, rgba(255,255,255,0.16))',
        borderRadius: '8px',
        padding: '10px 12px',
        background: 'var(--panel-2, rgba(255,255,255,0.03))',
      },
    },
    el('div', {
      class: 'row',
      style: { alignItems: 'flex-start', gap: '10px', cursor: 'pointer' },
      onClick: (event) => {
        if (event.target === checkbox) return;
        checkbox.checked = !checkbox.checked;
        checkbox.dispatchEvent(new window.Event('change', { bubbles: true }));
      },
    },
    checkbox,
    el('div', { class: 'stack', style: { gap: '2px', flex: '1' } },
      el('div', { style: { fontWeight: '600', fontSize: '13px' }, text: title }),
      el('div', { class: 'hint hint--dim', text: subtitle }))),
    bodyWrap);

    function syncVisibility() {
      const active = getChecked();
      checkbox.checked = active;
      bodyWrap.style.display = active ? '' : 'none';
      cardNode.style.borderColor = active ? 'var(--bone, #e6e1d6)' : 'var(--line-strong, rgba(255,255,255,0.16))';
    }
    syncVisibility();
    return { node: cardNode, syncVisibility };
  }

  const mssCard = conditionCard({
    title: 'Market Structure Shift (MSS / CHoCH)',
    subtitle: 'After touching your target level, wait for a closed candle to break the opposing swing high/low.',
    getChecked: () => boolVal(cfg.enableMss, true),
    setChecked: (v) => { cfg.enableMss = v; },
    bodyNodes: [
      field({
        label: 'Structure shift timeframe',
        value: String(cfg.mssTimeframe ?? 1),
        options: CONFIRMATION_TIMEFRAMES,
        onChange: (v) => { cfg.mssTimeframe = Number(v) || 1; notify(); },
      }),
      field({
        label: 'Does structure shift require an FVG?',
        value: String(boolVal(cfg.requireDisplacement, true)),
        options: [
          ['true', 'Yes — breakout leg must leave a Fair Value Gap'],
          ['false', 'No — candle close beyond swing is enough'],
        ],
        onChange: (v) => { cfg.requireDisplacement = v === 'true'; notify(); },
      }),
      field({
        label: 'Must the same MSS pattern also appear on 5M?',
        value: String(boolVal(cfg.requireMss5m, false)),
        options: [
          ['false', 'No — only check the selected timeframe'],
          ['true', 'Yes — also require 5M market structure shift'],
        ],
        onChange: (v) => { cfg.requireMss5m = v === 'true'; notify(); },
      }),
      field({
        label: 'Must a 5M FVG also form in the reversal direction?',
        value: String(boolVal(cfg.requireFvg5m, false)),
        options: [
          ['false', 'No'],
          ['true', 'Yes — require a closed 5M Fair Value Gap'],
        ],
        onChange: (v) => { cfg.requireFvg5m = v === 'true'; notify(); },
      }),
    ],
  });

  const fvgCard = conditionCard({
    title: 'Wait for Fair Value Gap (FVG) after touching level',
    subtitle: 'After price hits your target level, wait for a closed 3-candle FVG in the reversal direction.',
    getChecked: () => boolVal(cfg.enableFvg, false),
    setChecked: (v) => { cfg.enableFvg = v; },
    bodyNodes: [
      field({
        label: 'FVG timeframe',
        value: String(cfg.fvgTimeframe ?? 1),
        options: CONFIRMATION_TIMEFRAMES,
        onChange: (v) => { cfg.fvgTimeframe = Number(v) || 1; notify(); },
      }),
    ],
  });

  const ifvgCard = conditionCard({
    title: 'Wait for Inverse FVG (IFVG) after touching level',
    subtitle: 'Wait for a closed candle to break through an opposing FVG and flip it into support/resistance.',
    getChecked: () => boolVal(cfg.enableIfvg, false),
    setChecked: (v) => { cfg.enableIfvg = v; },
    bodyNodes: [
      field({
        label: 'IFVG timeframe',
        value: String(cfg.ifvgTimeframe ?? 1),
        options: CONFIRMATION_TIMEFRAMES,
        onChange: (v) => { cfg.ifvgTimeframe = Number(v) || 1; notify(); },
      }),
    ],
  });

  const rsiCard = conditionCard({
    title: 'Must RSI cross a threshold?',
    subtitle: 'Require Wilder RSI to cross your momentum or overbought/oversold level after touching target.',
    getChecked: () => boolVal(cfg.enableRsi, false),
    setChecked: (v) => { cfg.enableRsi = v; },
    bodyNodes: [
      field({
        label: 'RSI timeframe',
        value: String(cfg.rsiTimeframe ?? 1),
        options: CONFIRMATION_TIMEFRAMES,
        onChange: (v) => { cfg.rsiTimeframe = Number(v) || 1; notify(); },
      }),
      field({
        label: 'RSI period',
        value: String(cfg.rsiLength ?? 14),
        onInput: (v) => { cfg.rsiLength = v; notify(); },
        hint: 'Standard Wilder RSI period (14 recommended).',
      }),
      field({
        label: 'Buy setup: RSI must cross above',
        value: String(cfg.rsiBullLevel ?? 50),
        onInput: (v) => { cfg.rsiBullLevel = v; notify(); },
        hint: 'Use 50 for midline momentum shift, or 30 to confirm exit from oversold.',
      }),
      field({
        label: 'Sell setup: RSI must cross below',
        value: String(cfg.rsiBearLevel ?? 50),
        onInput: (v) => { cfg.rsiBearLevel = v; notify(); },
        hint: 'Use 50 for midline momentum shift, or 70 to confirm exit from overbought.',
      }),
    ],
  });

  const cards = [mssCard, fvgCard, ifvgCard, rsiCard];
  const originalNotify = onSummaryChange;
  onSummaryChange = () => {
    cards.forEach((c) => c.syncVisibility());
    originalNotify?.();
  };

  return el('div', { class: 'stack' },
    el('div', {
      class: 'hint',
      style: { fontWeight: '600' },
      text: 'Post-touch conditions — select one or more together (all checked conditions must confirm):',
    }),
    mssCard.node,
    fvgCard.node,
    ifvgCard.node,
    rsiCard.node,
    el('div', {
      class: 'hint hint--dim',
      style: { marginTop: '4px', fontWeight: '600' },
      text: 'Zone & MSS swing fine-tuning:',
    }),
    field({
      label: 'Zone radius (price units)',
      value: String(cfg.zoneRadius),
      onInput: (value) => { cfg.zoneRadius = value; },
      hint: '0 = exact target line; e.g. 2 on Gold arms Stage 1 within ±2 of target.',
    }),
    field({
      label: 'Pivot length (1m bars)',
      value: String(cfg.pivotLength),
      onInput: (value) => { cfg.pivotLength = value; },
      hint: 'Swing size: candles on each side needed to form a valid swing high/low (4–5 recommended).',
    }),
    field({
      label: 'Minimum pivot separation (ATR)',
      value: String(cfg.minPivotAtr),
      onInput: (value) => { cfg.minPivotAtr = value; },
      hint: 'Ignore tiny swings closer than this ATR multiple from the prior swing (0.5–0.75 recommended).',
    }),
    field({
      label: 'Minimum pivot separation (bars)',
      value: String(cfg.minPivotBars),
      onInput: (value) => { cfg.minPivotBars = value; },
      hint: 'Minimum candles between two consecutive swing highs/lows (5 recommended).',
    }),
    field({
      label: 'Minimum break distance (ATR)',
      value: String(cfg.minBreakAtr),
      onInput: (value) => { cfg.minBreakAtr = value; },
      hint: 'Breakout candle must close at least this many ATR past the swing (0.05–0.10 recommended).',
    }),
    field({
      label: 'FVG displacement lookback (bars)',
      value: String(cfg.displacementLookback),
      onInput: (value) => { cfg.displacementLookback = value; },
      hint: 'Max candles between the break leg FVG and the swing break candle (8–10 recommended).',
    }));
}
