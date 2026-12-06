import { namedConfirmationFields, syncNamedFields } from '../confirmation-presets.js';
/**
 * The alert confirmation editor, in Bento's own hand.
 *
 * The classic builder (`js/alert-condition.js`) is the contract — the same
 * `confirmationMode` and `confirmationConfig` fields, the same defaults, the
 * same summary sentence — but its markup is Classic's: 9 px labels, bare
 * `<input>`s and a floating `?` badge. Rendered inside the Bento sheet it read
 * as a foreign panel (the review's images 12 and 13), so this builds the same
 * model out of the kit's pieces instead: one row of equal chips, switches for
 * the yes/no rows, and named presets for signal strength.
 *
 * Nothing here re-implements the confirmation logic. `applyConditionSelect`,
 * `conditionHelp`, `confirmationSummary` and `DEFAULT_CONFIRMATION_CONFIG` come
 * from the shared module, so the browser, the phone and the chart dialog all
 * decide a trigger the same way.
 */
import {
  CONFIRMATION_TIMEFRAMES, DEFAULT_CONFIRMATION_CONFIG, applyConditionSelect,
  conditionHelp, confirmationSummary,
} from '../alert-condition.js';
import { chip, el, hint, label, toggle } from './kit.js';

const tfCap = (minutes) => {
  const value = Number(minutes) || 1;
  return value >= 60 && value % 60 === 0 ? `${value / 60}H` : `${value}M`;
};

const bool = (value, fallback = false) => (typeof value === 'boolean' ? value
  : value === 'true' || value === '1' || value === 1 ? true
    : value === 'false' || value === '0' || value === 0 ? false : fallback);

/** One label + control row: the switch sits at the end, the explanation under. */
function switchRow(title, detail, get, set, onChange) {
  const control = toggle(get(), (next) => { set(next); onChange(); });
  const node = el('div', { class: 'b-confirm-row' },
    el('div', { class: 'b-confirm-row__text' },
      el('span', { class: 'b-confirm-row__title', text: title }),
      hint(detail)),
    control);
  return {
    node,
    sync: () => {
      const on = get();
      control.classList.toggle('is-on', on);
      control.setAttribute('aria-checked', String(on));
      control.setAttribute('aria-label', `${title}: ${on ? 'yes' : 'no'}`);
    },
  };
}

/** A single-choice bar of timeframes, every chip the same width. */
function timeframeBar(title, get, set, onChange) {
  const buttons = CONFIRMATION_TIMEFRAMES.map((tf) => {
    const node = chip(tfCap(tf), { onClick: () => { set(tf); sync(); onChange(); } });
    node.classList.add('b-confirm-tf');
    return node;
  });
  function sync() {
    const active = Number(get()) || 1;
    buttons.forEach((node, index) => {
      const on = active === CONFIRMATION_TIMEFRAMES[index];
      node.classList.toggle('b-chip--active', on);
      node.setAttribute('aria-pressed', String(on));
    });
  }
  sync();
  return { node: el('div', { class: 'b-confirm-tfs' }, label(title), ...buttons), sync };
}

export function bentoConfirmation(draft, { onChange = null } = {}) {
  draft.confirmationConfig = { ...DEFAULT_CONFIRMATION_CONFIG, ...(draft.confirmationConfig || {}) };
  const cfg = draft.confirmationConfig;
  const notify = () => { sync(); onChange?.(); };

  /** The three structures toggle exactly as the shared builder's pills do. */
  function toggleStructure(kind) {
    const active = draft.confirmationMode === 'mss1m';
    if (!active) {
      draft.confirmationMode = 'mss1m';
      cfg.enableMss = kind === 'mss';
      cfg.enableFvg = kind === 'fvg';
      cfg.enableIfvg = kind === 'ifvg';
      cfg.enableRsi = false; cfg.enableCandle = false;
    } else {
      const nextMss = kind === 'mss' ? !bool(cfg.enableMss, true) : bool(cfg.enableMss, true);
      const nextFvg = kind === 'fvg' ? !bool(cfg.enableFvg, false) : bool(cfg.enableFvg, false);
      const nextIfvg = kind === 'ifvg' ? !bool(cfg.enableIfvg, false) : bool(cfg.enableIfvg, false);
      if (!nextMss && !nextFvg && !nextIfvg && !bool(cfg.enableRsi, false) && !bool(cfg.enableCandle, false)) draft.confirmationMode = 'none';
      else {
        cfg.enableMss = nextMss;
        cfg.enableFvg = nextFvg;
        cfg.enableIfvg = nextIfvg;
      }
    }
    notify();
  }

  const immediate = chip('Immediate', { onClick: () => { applyConditionSelect(draft, 'none'); notify(); } });
  const mssChip = chip('MSS', { onClick: () => toggleStructure('mss') });
  const fvgChip = chip('FVG', { onClick: () => toggleStructure('fvg') });
  const ifvgChip = chip('iFVG', { onClick: () => toggleStructure('ifvg') });
  const rsiChip = chip('RSI', { onClick: () => {
    const active = draft.confirmationMode !== 'none' && bool(cfg.enableRsi, false);
    if (draft.confirmationMode === 'none') {
      cfg.enableMss = false;
      cfg.enableFvg = false;
      cfg.enableIfvg = false; cfg.enableCandle = false;
    }
    cfg.enableRsi = !active;
    draft.confirmationMode = [cfg.enableMss, cfg.enableFvg, cfg.enableIfvg, cfg.enableRsi, cfg.enableCandle]
      .some(value => bool(value, false)) ? 'mss1m' : 'none';
    notify();
  } });
  const candleChip = chip('Candles', { onClick: () => {
    const was = draft.confirmationMode !== 'none' && bool(cfg.enableCandle);
    if (draft.confirmationMode === 'none') { cfg.enableMss = false; cfg.enableFvg = false; cfg.enableIfvg = false; cfg.enableRsi = false; }
    cfg.enableCandle = !was;
    draft.confirmationMode = [cfg.enableMss, cfg.enableFvg, cfg.enableIfvg, cfg.enableRsi, cfg.enableCandle].some(v => bool(v)) ? 'mss1m' : 'none';
    notify();
  } });
  const structureChips = el('div', { class: 'b-confirm-chips', role: 'group', 'aria-label': 'Confirmation' },
    immediate, mssChip, fvgChip, ifvgChip, rsiChip, candleChip);

  const mssTf = timeframeBar('MSS timeframe', () => cfg.mssTimeframe,
    (value) => { cfg.mssTimeframe = value; }, notify);
  const requireFvg = switchRow('Require FVG for shift?', 'The breakout leg must leave a gap.',
    () => bool(cfg.requireDisplacement, true), (value) => { cfg.requireDisplacement = value; }, notify);
  const confirm5mMss = switchRow('Also confirm 5M MSS?', 'Wait for the 5M swing to break too.',
    () => bool(cfg.requireMss5m, false), (value) => { cfg.requireMss5m = value; }, notify);
  const require5mFvg = switchRow('Require 5M FVG?', 'A closed 5M reversal gap is needed.',
    () => bool(cfg.requireFvg5m, false), (value) => { cfg.requireFvg5m = value; }, notify);
  const requireRsi = switchRow('Require RSI cross?', 'Wilder RSI must cross its level.',
    () => bool(cfg.enableRsi, false), (value) => { cfg.enableRsi = value; }, notify);

  const rsiTf = timeframeBar('RSI timeframe', () => cfg.rsiTimeframe,
    (value) => { cfg.rsiTimeframe = value; }, notify);
  const rsiBox = el('div', { class: 'b-confirm-group' }, rsiTf.node, namedConfirmationFields('rsi', cfg, notify));
  const mssBox = el('div', { class: 'b-confirm-group' }, mssTf.node,
    el('div', { class: 'b-confirm-rows' }, requireFvg.node, confirm5mMss.node, require5mFvg.node, requireRsi.node),
    namedConfirmationFields('mss', cfg, notify), namedConfirmationFields('fvg', cfg, notify));

  const fvgTf = timeframeBar('FVG timeframe', () => cfg.fvgTimeframe,
    (value) => { cfg.fvgTimeframe = value; }, notify);
  const fvgBox = el('div', { class: 'b-confirm-group' }, fvgTf.node, namedConfirmationFields('fvg', cfg, notify));

  const ifvgTf = timeframeBar('iFVG timeframe', () => cfg.ifvgTimeframe,
    (value) => { cfg.ifvgTimeframe = value; }, notify);
  const ifvgBox = el('div', { class: 'b-confirm-group' }, ifvgTf.node, namedConfirmationFields('ifvg', cfg, notify));

  const candleTf = timeframeBar('Candle timeframe', () => cfg.candleTimeframe, v => { cfg.candleTimeframe = v; }, notify);
  const candleBox = el('div', { class: 'b-confirm-group' }, candleTf.node, namedConfirmationFields('candle', cfg, notify));
  for (const [box, title] of [[mssBox, 'Market structure'], [fvgBox, 'Fair value gap'], [ifvgBox, 'Inverse fair value gap'], [rsiBox, 'RSI cross'], [candleBox, 'Candlestick reversal']]) {
    box.classList.add('confirmation-card');
    box.prepend(el('header', { class: 'confirmation-card__title', text: title }));
    box.append(hint('Must confirm on the selected timeframe after target touch. Enabled sections are all required.'));
  }
  const help = hint('');
  const advanced = el('details', { class: 'b-confirm-advanced', open: true },
    el('summary', { text: 'Confirmation settings' }),
    el('div', { class: 'b-confirm-body' }, mssBox, fvgBox, ifvgBox, rsiBox, candleBox, hint('Sizes are minimums relative to recent volatility. Larger gaps also qualify. Custom saved values stay unchanged until you choose a preset.')));

  function sync() {
    syncNamedFields(advanced);
    const active = draft.confirmationMode === 'mss1m';
    const mssOn = active && bool(cfg.enableMss, true);
    const fvgOn = active && bool(cfg.enableFvg, false);
    const ifvgOn = active && bool(cfg.enableIfvg, false);
    const rsiOn = active && bool(cfg.enableRsi, false);
    [[immediate, !active], [mssChip, mssOn], [fvgChip, fvgOn], [ifvgChip, ifvgOn], [rsiChip, rsiOn], [candleChip, active && bool(cfg.enableCandle)]]
      .forEach(([node, on]) => {
        node.classList.toggle('b-chip--active', on);
        node.setAttribute('aria-pressed', String(on));
      });
    candleBox.hidden = !(active && bool(cfg.enableCandle));
    candleTf.sync();
    mssBox.hidden = !mssOn;
    fvgBox.hidden = !fvgOn;
    ifvgBox.hidden = !ifvgOn;
    rsiBox.hidden = !rsiOn;
    confirm5mMss.node.hidden = (Number(cfg.mssTimeframe) || 1) === 5;
    [requireFvg, confirm5mMss, require5mFvg, requireRsi].forEach((row) => row.sync());
    [mssTf, rsiTf, fvgTf, ifvgTf].forEach((bar) => bar.sync());
    advanced.hidden = !active;
    help.textContent = `${conditionHelp(draft.confirmationMode, cfg)} ${
      active ? `Summary: ${confirmationSummary(cfg)}.` : ''}`.trim();
  }

  sync();
  return { node: el('div', { class: 'b-confirm' }, structureChips, advanced, help), sync, advanced, help };
}
