/**
 * Settings — sculpted multi-gradient Bento tiles backed by the phone's /api/*
 * endpoints via `../actions.js`.
 */

import {
  report, getSettings, getChannels, testChannel, saveMessaging,
  getProviders, saveProvider, activateProvider, testProvider, removeProvider,
  activateKey, removeKey,
  getSkills, saveSkill, deleteSkill,
} from '../actions.js';
import { createStyleChoices } from '../../ui-style.js';
import { createColorPicker } from '../../color-picker.js';
import {
  applyBentoTheme, BENTO_THEMES, getBentoTheme, getCustomDraft, previewBentoCustom,
  saveBentoCustom, setBentoTheme,
} from '../theme.js';
import {
  btn, chip, el, hint, icon, input, motif, openSheet, render, textarea, tickSvg, tile,
} from '../kit.js';

const THEME_CARDS = [
  { id: 'night', idx: '01', label: 'Night', badge: 'moon', badgeFill: '#c9ff36', badgeInk: '#14131a', bar: '#c9ff36', art: 'dots' },
  { id: 'day', idx: '02', label: 'Day', badge: 'sun', badgeFill: '#17161d', badgeInk: '#b6e82a', bar: '#8fbf0f', art: 'sunRays' },
  { id: 'dawn', idx: '03', label: 'Dawn', badge: 'dawn', badgeFill: '#ffb08a', badgeInk: '#3d1c14', bar: '#ffb54a', art: 'sunriseArc' },
  { id: 'navy', idx: '04', label: 'Navy', badge: 'waves', badgeFill: '#dbe7ff', badgeInk: '#14204a', bar: '#52e0ff', art: 'sonarRings' },
  { id: 'custom', idx: '05', label: 'Custom', badge: 'pen', badgeFill: '#b9a8ff', badgeInk: '#221a4d', bar: '#a592ff', art: 'sliders' },
];

const PROVIDER_VOICES = ['slate', 'forest', 'ember', 'deep-teal', 'ocean', 'indigo'];
const SKILL_VOICES = ['slate', 'forest', 'deep-teal', 'ember', 'indigo', 'ocean', 'forest'];
const SKILL_BADGES = ['#c9ff36', '#6fe0b4', '#dbe7ff', '#ffb08a', '#b9a8ff', '#ffb0c8', '#ffc65c'];
const SKILL_WATERMARKS = ['clock', 'globe', 'target', 'levels', 'journal', 'news', 'candles'];

function padIndex(n) {
  return String(n).padStart(2, '0');
}

function flowerSvg(kind, fill = '#c9ff36', ink = '#14131a') {
  const wrap = document.createElement('span');
  wrap.className = 'b-s-badge';
  wrap.setAttribute('aria-hidden', 'true');
  const petals8 = `<g fill="${fill}"><circle cx="25" cy="25" r="19"/><circle cx="25" cy="8" r="7"/><circle cx="37" cy="13" r="7"/><circle cx="42" cy="25" r="7"/><circle cx="37" cy="37" r="7"/><circle cx="25" cy="42" r="7"/><circle cx="13" cy="37" r="7"/><circle cx="8" cy="25" r="7"/><circle cx="13" cy="13" r="7"/></g>`;
  const petals5 = `<g fill="${fill}"><circle cx="25" cy="25" r="17"/><circle cx="25" cy="10" r="10"/><circle cx="39" cy="20" r="10"/><circle cx="34" cy="37" r="10"/><circle cx="16" cy="37" r="10"/><circle cx="11" cy="20" r="10"/></g>`;
  const squircle = `<g transform="rotate(12 25 25)"><rect x="6" y="6" width="38" height="38" rx="13" fill="${fill}"/></g>`;
  const shape = kind === 'dawn' ? petals5 : kind === 'waves' ? squircle : petals8;
  const glyphs = {
    sliders: `<path d="M15 18h20M15 25h20M15 32h20" stroke="${ink}" stroke-width="2.6" stroke-linecap="round"/><circle cx="21" cy="18" r="2.6" fill="${ink}"/><circle cx="30" cy="25" r="2.6" fill="${ink}"/><circle cx="23" cy="32" r="2.6" fill="${ink}"/>`,
    tune: `<path d="M16 19h18M16 31h18M21 15v8M29 27v8" stroke="${ink}" stroke-width="2.6" stroke-linecap="round"/>`,
    pulse: `<path d="M13 26h6l4-10 5 19 4-9h5" fill="none" stroke="${ink}" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round"/>`,
    send: `<path d="M34 16L15 24l8 3 3 8zM23 27l11-11" fill="none" stroke="${ink}" stroke-width="2.4" stroke-linejoin="round" stroke-linecap="round"/>`,
    // A ring bow, a shaft and two teeth: the previous outline-drawn key read as
    // a blob with a stem at badge size. Same drawing as BentoDesign.kt's "key".
    key: `<circle cx="31" cy="18" r="6.5" fill="none" stroke="${ink}" stroke-width="2.6"/><circle cx="31" cy="18" r="1.9" fill="${ink}"/><path d="M26.4 22.6L14 35M18.5 30.5l3 3M14 35l3 3" fill="none" stroke="${ink}" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round"/>`,
    sparkles: `<path d="M23 13l3 9 9 3-9 3-3 9-3-9-9-3 9-3zM35 33v8M31 37h8" fill="none" stroke="${ink}" stroke-width="2.4" stroke-linejoin="round" stroke-linecap="round"/>`,
    star: `<path d="M25 13l3 9 9 3-9 3-3 9-3-9-9-3 9-3z" fill="none" stroke="${ink}" stroke-width="2.4" stroke-linejoin="round"/>`,
    moon: `<path d="M31 29a9 9 0 0 1-11-11 9 9 0 1 0 11 11z" fill="none" stroke="${ink}" stroke-width="2.6" stroke-linejoin="round"/>`,
    sun: `<circle cx="25" cy="25" r="5" fill="none" stroke="${ink}" stroke-width="2.6"/><path d="M25 13v3M25 34v3M13 25h3M34 25h3M16.5 16.5l2.2 2.2M31.3 31.3l2.2 2.2M33.5 16.5l-2.2 2.2M18.7 31.3l-2.2 2.2" stroke="${ink}" stroke-width="2.4" stroke-linecap="round"/>`,
    dawn: `<path d="M15 31h20M19 31a6 6 0 0 1 12 0M25 17v4M16 21l3 3M34 21l-3 3" fill="none" stroke="${ink}" stroke-width="2.5" stroke-linecap="round"/>`,
    waves: `<path d="M14 22q5.5-5 11 0t11 0M14 30q5.5-5 11 0t11 0" fill="none" stroke="${ink}" stroke-width="2.6" stroke-linecap="round"/>`,
    pen: `<path d="M18 32l2-6 10-10 4 4-10 10z" fill="none" stroke="${ink}" stroke-width="2.4" stroke-linejoin="round"/>`,
    tokenPhone: `<rect x="18" y="14" width="14" height="22" rx="3" fill="none" stroke="${ink}" stroke-width="2.4"/><line x1="23" y1="31" x2="27" y2="31" stroke="${ink}" stroke-width="2.4" stroke-linecap="round"/>`,
    chatCard: `<rect x="17" y="15" width="16" height="20" rx="3" fill="none" stroke="${ink}" stroke-width="2.4"/><path d="M21 22h8M21 28h8" stroke="${ink}" stroke-width="2.4" stroke-linecap="round"/>`,
  };
  wrap.innerHTML = `<svg width="50" height="50" viewBox="0 0 50 50" aria-hidden="true">${shape}${glyphs[kind] || glyphs.star}</svg>`;
  return wrap;
}

function watermarkSvg(kind) {
  const wrap = document.createElement('span');
  wrap.className = `b-s-watermark b-s-watermark--${kind}`;
  wrap.setAttribute('aria-hidden', 'true');
  const map = {
    dots: '<svg width="150" height="80" viewBox="0 0 150 80" fill="#c9ceff"><circle cx="10" cy="10" r="5"/><circle cx="40" cy="10" r="5"/><circle cx="70" cy="10" r="5"/><circle cx="100" cy="10" r="5"/><circle cx="130" cy="10" r="5"/><circle cx="10" cy="40" r="5"/><circle cx="40" cy="40" r="5"/><circle cx="70" cy="40" r="5"/><circle cx="100" cy="40" r="5"/><circle cx="130" cy="40" r="5"/></svg>',
    sunRays: '<svg width="130" height="130" viewBox="0 0 130 130" fill="none" stroke="#4d6a00" stroke-width="5" stroke-linecap="round"><circle cx="65" cy="65" r="30"/><path d="M65 8v16M65 106v16M8 65h16M106 65h16M25 25l11 11M94 94l11 11M105 25L94 36M36 94l-11 11"/></svg>',
    sunriseArc: '<svg width="150" height="90" viewBox="0 0 150 90" fill="none" stroke="#ffb54a" stroke-width="7" stroke-linecap="round"><path d="M20 80a55 55 0 0 1 110 0"/><path d="M75 80l28-34"/></svg>',
    sonarRings: '<svg width="140" height="140" viewBox="0 0 140 140" fill="none" stroke="#52e0ff" stroke-width="5"><circle cx="70" cy="70" r="60"/><circle cx="70" cy="70" r="38"/><circle cx="70" cy="70" r="16"/></svg>',
    sliders: '<svg width="140" height="110" viewBox="0 0 140 110" fill="none" stroke="#c3b5ff" stroke-width="5" stroke-linecap="round"><path d="M10 25h120M10 60h120M10 95h120"/><circle cx="90" cy="25" r="10" fill="#332a66"/><circle cx="50" cy="60" r="10" fill="#332a66"/><circle cx="105" cy="95" r="10" fill="#332a66"/></svg>',
    heroClock: '<svg width="260" height="260" viewBox="0 0 100 100" fill="none" stroke="currentColor" stroke-width="5" stroke-linecap="round"><circle cx="50" cy="50" r="42"/><path d="M50 22v28l22 15"/></svg>',
    phone: '<svg width="130" height="130" viewBox="0 0 100 100" fill="none" stroke="#fff" stroke-width="3.5" stroke-linecap="round" stroke-linejoin="round"><rect x="28" y="8" width="44" height="84" rx="10"/><path d="M43 80h14"/></svg>',
    plane: '<svg width="150" height="150" viewBox="0 0 100 100" fill="none" stroke="#fff" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"><path d="M10 48L90 14 70 86 46 66zM46 66l24-30"/></svg>',
    bubble: '<svg width="150" height="150" viewBox="0 0 100 100" fill="none" stroke="#fff" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"><path d="M50 14c23 0 40 14 40 33S73 80 50 80c-6 0-12-1-17-3L14 88l5-19c-6-6-9-13-9-22 0-19 17-33 40-33z"/></svg>',
    clock: '<svg width="140" height="140" viewBox="0 0 100 100" fill="none" stroke="#fff" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"><circle cx="50" cy="50" r="40"/><path d="M50 24v26l20 14"/></svg>',
    globe: '<svg width="140" height="140" viewBox="0 0 100 100" fill="none" stroke="#fff" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"><circle cx="50" cy="50" r="40"/><path d="M10 50h80M50 10c-24 22-24 58 0 80M50 10c24 22 24 58 0 80"/></svg>',
    target: '<svg width="140" height="140" viewBox="0 0 100 100" fill="none" stroke="#fff" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"><circle cx="50" cy="50" r="42"/><circle cx="50" cy="50" r="26"/><circle cx="50" cy="50" r="10"/></svg>',
    levels: '<svg width="140" height="140" viewBox="0 0 100 100" fill="none" stroke="#fff" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"><path d="M8 30h84M8 70h84M50 36v28M40 54l10 10 10-10"/></svg>',
    journal: '<svg width="140" height="140" viewBox="0 0 100 100" fill="none" stroke="#fff" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"><path d="M22 12h56v76H22zM34 30h32M34 48h32M34 66h20"/></svg>',
    news: '<svg width="140" height="140" viewBox="0 0 100 100" fill="none" stroke="#fff" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"><path d="M12 20h76v60H12zM24 36h30M24 50h52M24 64h52"/></svg>',
    candles: '<svg width="140" height="140" viewBox="0 0 100 100" fill="none" stroke="#fff" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"><path d="M20 20v60M13 34h14v30H13zM50 10v60M43 22h14v34H43zM80 30v60M73 44h14v30H73z"/></svg>',
  };
  wrap.innerHTML = map[kind] || map.target;
  return wrap;
}

function sectionHeader(eyebrowText, title, subtitle, onBack) {
  return el('header', { class: 'b-s-head' },
    el('div', { class: 'b-s-head__crumb' },
      el('button', {
        type: 'button',
        class: 'b-s-back',
        'aria-label': 'Back to settings',
        onClick: onBack,
      }, icon('chevl', 20, { bare: true })),
      el('span', { class: 'b-s-eyebrow', text: eyebrowText })),
    el('h1', { class: 'b-s-title', text: title }),
    subtitle ? el('p', { class: 'b-s-sub', text: subtitle }) : null);
}

function resolvePaneSpec(ctx, inSheet) {
  const sub = ctx.parts[0] || '';
  if (sub === 'appearance' || sub === 'hidden') {
    return { key: 'appearance', eyebrow: 'SETTINGS · BENTO', title: 'Appearance', build: () => appearance(ctx, inSheet) };
  }
  if (sub === 'ai' || sub === 'providers') {
    return {
      key: ctx.parts[1] === 'custom' ? 'ai/custom' : 'ai',
      eyebrow: 'SETTINGS / AI',
      title: ctx.parts[1] === 'custom' ? 'Custom API endpoint' : 'AI providers',
      build: () => (inSheet
        ? providers(ctx, ctx.parts[1] === 'custom' ? 'custom' : null, true)
        : providers(ctx, ctx.parts[1] === 'custom' ? 'custom' : null)),
    };
  }
  if (sub === 'engine') {
    return { key: 'engine', eyebrow: 'SETTINGS / ALERTS', title: 'Live alert engine', build: () => engine(ctx, inSheet) };
  }
  if (sub === 'bots') {
    return { key: 'bots', eyebrow: 'SETTINGS / MESSAGING', title: 'Telegram & Bale bots', build: () => bots(ctx, inSheet) };
  }
  if (sub === 'skills') {
    return { key: 'skills', eyebrow: 'SETTINGS / AI', title: 'Custom skills', build: () => skills(ctx, inSheet) };
  }
  return null;
}

export default async function settingsView(ctx) {
  const sub = ctx.parts[0];
  if (sub === 'remote' || sub === 'connection') { ctx.go('server'); return el('div'); }
  const inSheet = typeof ctx.openSheet === 'function';
  if (!inSheet) {
    const paneSpec = resolvePaneSpec(ctx, false);
    if (paneSpec) return paneSpec.build();
    return (await overview(ctx)).node;
  }

  let disposing = false;
  let closingFromRouter = false;
  let activeSheetRef = null;
  let activePaneKey = '';

  let indexView = null;
  const paneCtx = {
    ...ctx,
    applyTheme: (value) => {
      ctx.applyTheme?.(value);
      indexView?.refreshTheme();
    },
  };

  function mountOrUpdateSheet(paneSpec, paneBody) {
    if (activeSheetRef) {
      const eyebrowEl = activeSheetRef.sheet.panel.querySelector('.b-sheet__eyebrow');
      const titleEl = activeSheetRef.sheet.panel.querySelector('.b-sheet__head .b-title');
      if (eyebrowEl) eyebrowEl.textContent = paneSpec.eyebrow;
      if (titleEl) titleEl.textContent = paneSpec.title;
      render(activeSheetRef.host, paneBody);
      activeSheetRef.sheet.body.scrollTop = 0;
      activePaneKey = paneSpec.key;
      return;
    }
    const host = el('div', { class: 'b-stack' }, paneBody);
    const sheet = ctx.openSheet({
      eyebrow: paneSpec.eyebrow,
      title: paneSpec.title,
      body: host,
      onClose: () => {
        if (activeSheetRef?.sheet === sheet) {
          activeSheetRef = null;
          activePaneKey = '';
        }
        if (!disposing) {
          indexView?.refreshSummaries().catch(() => {});
        }
        if (!disposing && !closingFromRouter && typeof location !== 'undefined' && /^#\/settings\//.test(location.hash || '')) {
          ctx.go('settings');
        }
      },
    });
    sheet.panel.classList.add('b-settings-pane-sheet');
    activeSheetRef = { sheet, host };
    activePaneKey = paneSpec.key;
  }

  async function syncSubroute(parts, isLatest = () => true) {
    const nextSub = parts?.[0] || '';
    if (nextSub === 'remote' || nextSub === 'connection') {
      ctx.go('server');
      return true;
    }
    const paneSpec = resolvePaneSpec({ ...paneCtx, parts: parts || [] }, true);
    if (!paneSpec) {
      if (activeSheetRef) {
        closingFromRouter = true;
        const current = activeSheetRef.sheet;
        activeSheetRef = null;
        activePaneKey = '';
        current.close();
        closingFromRouter = false;
      }
      indexView?.refreshSummaries().catch(() => {});
      return true;
    }
    if (activeSheetRef && activePaneKey === paneSpec.key) return true;
    const paneBody = await paneSpec.build();
    if (disposing || !isLatest()) return true;
    mountOrUpdateSheet(paneSpec, paneBody);
    return true;
  }

  const initialPane = resolvePaneSpec(paneCtx, true);
  if (initialPane) {
    const [builtIndex, paneBody] = await Promise.all([overview(ctx), initialPane.build()]);
    indexView = builtIndex;
    if (!disposing) mountOrUpdateSheet(initialPane, paneBody);
  } else {
    indexView = await overview(ctx);
  }

  return {
    node: indexView.node,
    onSubroute: ({ parts, isLatest }) => syncSubroute(parts, isLatest),
    dispose: () => { disposing = true; },
  };
}

export { settingsView };

/* ------------------------------------------------------------- the index */

function settingsArtworks(count) {
  const pool = Array.from({ length: 24 }, (_, i) => i + 1);
  for (let i = pool.length - 1; i > 0; i -= 1) {
    const j = Math.floor(Math.random() * (i + 1));
    [pool[i], pool[j]] = [pool[j], pool[i]];
  }
  return pool.slice(0, count).map((number) => {
    const artwork = motif(`leaf-${String(number).padStart(2, '0')}`);
    artwork.classList.add('b-settings-index__art');
    artwork.removeAttribute('style');
    artwork.querySelector('svg')?.removeAttribute('style');
    return artwork;
  });
}

async function computeSummaryValues() {
  const settings = await getSettings();
  const [providersRes, skillsRes] = await Promise.all([
    getProviders().catch(() => null),
    getSkills().catch(() => null),
  ]);
  const keyed = providersRes ? (providersRes.providers || []).filter((entry) => entry.hasKey).length : null;
  const custom = skillsRes ? (skillsRes.skills || []).filter((entry) => !entry.builtin).length : null;
  const botsCount = [settings.telegramConfigured, settings.baleConfigured].filter(Boolean).length;
  const themeLabel = BENTO_THEMES.find((theme) => theme.id === getBentoTheme())?.label || 'Custom';
  return {
    appearance: themeLabel,
    engine: 'Every tick',
    bots: `${botsCount} linked`,
    ai: keyed === null ? 'Unavailable' : `${keyed} with keys`,
    skills: custom === null ? 'Unavailable' : `${custom} saved`,
  };
}

async function overview(ctx) {
  const values = await computeSummaryValues();
  const valueEls = new Map();

  const index = [
    { id: 'appearance', idx: '01', voice: 'slate', badge: 'sliders', badgeFill: '#b9a8ff', badgeInk: '#221a4d', title: 'Appearance', value: values.appearance },
    { id: 'engine', idx: '02', voice: 'forest', badge: 'pulse', badgeFill: '#6fe0b4', badgeInk: '#0f3326', title: 'Alert engine', value: values.engine },
    { id: 'bots', idx: '03', voice: 'ocean', badge: 'send', badgeFill: '#ffc65c', badgeInk: '#3d2a06', title: 'Bots', value: values.bots },
    { id: 'ai', idx: '04', voice: 'accent', badge: 'key', badgeFill: '#14131a', badgeInk: '#ffffff', title: 'AI providers', value: values.ai },
    { id: 'skills', idx: '05', voice: 'ember', badge: 'sparkles', badgeFill: '#ffb08a', badgeInk: '#3d1c14', title: 'Custom skills', value: values.skills, wide: true },
  ];
  const artworks = settingsArtworks(index.length);

  const node = el('div', { class: 'b-stack b-settings-overview' },
    el('header', { class: 'b-s-overview-head' },
      el('h1', { class: 'b-s-title', text: 'Settings' })),
    el('div', { class: 'b-settings-index' }, ...index.map((entry, idx) => {
      const valueEl = el('strong', { class: 'b-s-big b-settings-index__value', text: entry.value });
      valueEls.set(entry.id, valueEl);
      return tile({
        tone: entry.voice === 'accent' ? 'lime' : 'surface',
        wide: entry.wide,
        pad: 'lg',
        art: false,
        class: 'b-settings-index__card',
        attrs: { 'data-settings-section': entry.id, 'data-voice': entry.voice },
        click: () => ctx.go(`settings/${entry.id}`),
      },
        artworks[idx],
        el('div', { class: 'b-s-card__top' },
          flowerSvg(entry.badge, entry.badgeFill, entry.badgeInk),
          el('span', { class: 'b-s-idx', text: entry.idx })),
        el('div', { class: 'b-s-card__bottom' },
          el('div', { class: 'b-s-kicker', text: entry.title }),
          valueEl,
          el('span', { class: 'b-s-cta b-settings-index__link' },
            'View details ',
            icon('chevronRight', 15, { bare: true }))));
    })));

  return {
    node,
    refreshTheme: () => {
      const themeLabel = BENTO_THEMES.find((theme) => theme.id === getBentoTheme())?.label || 'Custom';
      const elRef = valueEls.get('appearance');
      if (elRef) elRef.textContent = themeLabel;
    },
    refreshSummaries: async () => {
      const next = await computeSummaryValues();
      for (const [key, text] of Object.entries(next)) {
        const elRef = valueEls.get(key);
        if (elRef && elRef.textContent !== text) elRef.textContent = text;
      }
    },
  };
}

/* ------------------------------------------------------------ appearance */

async function appearance(ctx, inSheet = false) {
  const page = el('div', { class: 'b-stack' });
  let active = getBentoTheme();
  const draft = getCustomDraft();
  let background = draft.background;
  let filled = draft.filled;

  function themeTile(theme) {
    const on = theme.id === active;
    return el('button', {
      type: 'button',
      class: `b-theme-card b-theme-card--${theme.id}${on ? ' is-active b-tile--selected' : ''}`,
      'aria-pressed': String(on),
      onClick: () => {
        active = setBentoTheme(theme.id);
        ctx.applyTheme?.(theme.id);
        render(page, ...body());
        ctx.toast(`${theme.label} theme applied`, { tone: 'ok' });
      },
    },
      watermarkSvg(theme.art),
      el('div', { class: 'b-s-card__top' },
        flowerSvg(theme.badge, theme.badgeFill, theme.badgeInk),
        el('span', { class: 'b-s-idx', text: theme.idx })),
      el('div', { class: 'b-theme-card__foot' },
        el('span', { class: 'b-theme-card__pill' }),
        el('strong', { class: 'b-theme-card__label b-theme-card__name', text: theme.label })));
  }

  function colorField(name, value, setValue) {
    let picker;
    const field = input({
      value,
      label: `${name} HEX`,
      mono: true,
      maxlength: 7,
      badgeSize: 22,
      onInput: (next) => {
        setValue(next);
        if (/^#[0-9a-f]{6}$/i.test(next)) picker.setValue(next);
        if (/^#[0-9a-f]{6}$/i.test(background) && /^#[0-9a-f]{6}$/i.test(filled)) {
          previewBentoCustom(background, filled);
        }
      },
    });
    const textInput = field.querySelector('input');
    picker = createColorPicker({
      value,
      label: name,
      variant: 'bento',
      onChange: (next) => {
        setValue(next);
        if (textInput) textInput.value = next;
        if (/^#[0-9a-f]{6}$/i.test(background) && /^#[0-9a-f]{6}$/i.test(filled)) {
          previewBentoCustom(background, filled);
        }
      },
    });
    field.appendChild(picker.trigger);
    return el('div', { class: 'b-custom-color' }, field);
  }

  function body() {
    const styleChoices = createStyleChoices();
    styleChoices.classList.add('b-appearance-styles');
    const customOn = active === 'custom';
    return [
      inSheet ? null : el('header', { class: 'b-s-appearance-head' },
        el('div', { class: 'b-s-appearance-head__top' },
          el('button', {
            type: 'button',
            class: 'b-s-back',
            'aria-label': 'Back to settings',
            onClick: () => ctx.go('settings'),
          }, icon('chevl', 20, { bare: true })),
          el('span', { class: 'b-s-eyebrow', text: 'SETTINGS · BENTO' }),
          el('span', { class: 'b-s-appearance-head__spacer', 'aria-hidden': 'true' })),
        el('h1', { class: 'b-s-title', text: 'Appearance' })),

      el('section', { class: 'b-s-section' },
        el('h2', { class: 'b-s-section__label', text: 'Bento theme' }),
        el('div', { class: 'b-grid b-theme-grid' }, ...THEME_CARDS.slice(0, 4).map(themeTile)),
        el('div', {
          class: `b-s-custom-card b-theme-card--custom${customOn ? ' is-active b-tile--selected' : ''}`,
        },
          watermarkSvg('sliders'),
          el('button', {
            type: 'button',
            class: 'b-s-custom-card__select',
            'aria-pressed': String(customOn),
            onClick: () => {
              active = setBentoTheme('custom');
              ctx.applyTheme?.('custom');
              render(page, ...body());
              ctx.toast('Custom theme applied', { tone: 'ok' });
            },
          },
            el('div', { class: 'b-s-custom-card__head' },
              flowerSvg('pen', '#b9a8ff', '#221a4d'),
              el('div', { class: 'b-s-custom-card__titles' },
                el('span', { class: 'b-s-section__label', text: 'Custom Bento theme' }),
                el('span', { class: 'b-theme-card__pill' }),
                el('strong', { class: 'b-theme-card__label b-theme-card__name', text: 'Custom' }))),
            el('span', { class: 'b-s-idx', text: '05' })),
          el('div', { class: 'b-grid b-custom-colors' },
            colorField('Page', background, (value) => { background = value; }),
            colorField('Button', filled, (value) => { filled = value; })),
          btn('Apply custom Bento theme', {
            variant: 'accent',
            class: 'b-s-apply-btn',
            wide: true,
            onClick: () => {
              if (!saveBentoCustom(background, filled)) {
                ctx.toast('Use two six-digit hex colours.', { tone: 'error' });
                return;
              }
              active = 'custom';
              applyBentoTheme('custom');
              ctx.applyTheme?.('custom');
              render(page, ...body());
              ctx.toast('Custom theme applied — to Bento only', { tone: 'ok' });
            },
          }))),

      el('section', { class: 'b-s-section' },
        el('h2', { class: 'b-s-section__label', text: 'Interface style' }),
        styleChoices),

      // The Display scale section is gone from Bento's Appearance pane: the
      // browser's own zoom covers the rare case, and the step buttons only
      // added a control that rescaled the whole document under the pointer.
    ].filter(Boolean);
  }

  render(page, ...body());
  return page;
}

/* ---------------------------------------------------------- alert engine */

async function engine(ctx, inSheet = false) {
  const channels = await getChannels().catch(() => ({ channels: [] }));
  const list = channels.channels || [];
  const fallback = [
    { id: 'phone', label: 'Phone', configured: true },
    { id: 'Telegram', label: 'Telegram', configured: false },
    { id: 'Bale', label: 'Bale', configured: false },
  ];
  const entries = (list.length ? list : fallback).map((item, idx) => {
    const raw = String(item.label || item.id || '');
    const lower = raw.toLowerCase();
    const spec = lower.includes('phone') || lower.includes('alarm')
      ? { voice: 'forest', badgeFill: '#6fe0b4', badgeInk: '#0f3326', art: 'phone' }
      : lower.includes('telegram')
        ? { voice: 'ocean', badgeFill: '#dbe7ff', badgeInk: '#14204a', art: 'plane' }
        : { voice: 'indigo', badgeFill: '#b9a8ff', badgeInk: '#221a4d', art: 'bubble' };
    return {
      idx: padIndex(idx + 2),
      id: item.id || item.label,
      label: item.label || item.id,
      configured: Boolean(item.configured),
      ...spec,
    };
  });

  return el('div', { class: 'b-stack b-settings-engine' },
    inSheet ? null : sectionHeader('SETTINGS / ALERTS', 'Live alert engine', '', () => ctx.go('settings')),
    el('article', { class: 'b-s-card b-s-engine-hero', 'data-voice': 'accent' },
      watermarkSvg('heroClock'),
      el('div', { class: 'b-s-card__top' },
        flowerSvg('pulse', '#14131a', '#ffffff'),
        el('span', { class: 'b-s-idx', text: '01' })),
      el('div', { class: 'b-s-card__bottom' },
        el('div', { class: 'b-s-kicker', text: 'Evaluation' }),
        el('div', { class: 'b-s-hero-val', text: 'Every tick' }),
        el('p', { class: 'b-s-copy', text: 'Alerts are evaluated on incoming prices. There is no polling interval to tune.' }))),

    el('section', { class: 'b-s-section' },
      el('h2', { class: 'b-s-section__label', text: 'Delivery channels' }),
      el('div', { class: 'b-s-channel-grid' }, ...entries.map((ch) => el('article', {
        class: 'b-s-card b-s-channel-card',
        'data-voice': ch.voice,
      },
        watermarkSvg(ch.art),
        el('div', { class: 'b-s-card__top' },
          flowerSvg('send', ch.badgeFill, ch.badgeInk),
          el('span', { class: 'b-s-idx', text: ch.idx })),
        el('div', { class: 'b-s-channel-card__body' },
          el('strong', { class: 'b-s-channel-card__name', text: ch.label }),
          el('span', {
            class: `b-s-pill ${ch.configured ? 'b-s-pill--accent' : 'b-s-pill--dark'}`,
            text: ch.configured ? 'configured' : 'not configured',
          }),
          el('button', {
            type: 'button',
            class: 'b-s-white-btn',
            'aria-label': `Test ${ch.label}`,
            text: 'Test',
            onClick: () => report(ctx, () => testChannel(ch.id), `${ch.label} test sent`),
          })))))),
  );
}

/* ------------------------------------------------------------------ bots */

function botPillField({ label, type = 'text', value = '', placeholder = '', badge, badgeFill, onInput }) {
  const ctrl = el('input', {
    type,
    class: 'b-s-pill-field__input',
    value,
    placeholder,
    'aria-label': label,
  });
  ctrl.value = value;
  ctrl.addEventListener('input', (ev) => onInput(ev.target.value));
  return el('label', { class: 'b-s-pill-field' },
    flowerSvg(badge, badgeFill, '#14131a'),
    el('span', { class: 'b-s-pill-field__body' },
      el('span', { class: 'b-s-pill-field__label', text: label }),
      ctrl));
}

async function bots(ctx, inSheet = false) {
  const settings = await getSettings();
  const page = el('div', { class: 'b-stack' });
  const draft = {
    telegramBotToken: '', telegramChatId: settings.telegramChatId || '',
    baleBotToken: '', baleChatId: settings.baleChatId || '',
  };

  function botCard({ idx, voice, art, name, configured, tokenKey, chatKey }) {
    return el('article', { class: 'b-s-card b-s-bot-card', 'data-voice': voice },
      watermarkSvg(art),
      el('div', { class: 'b-s-card__top' },
        flowerSvg('send', '#14131a', '#ffffff'),
        el('span', { class: 'b-s-idx', text: idx })),
      el('div', { class: 'b-s-bot-card__title-row' },
        el('strong', { class: 'b-s-bot-card__name', text: name }),
        el('span', {
          class: `b-s-pill ${configured ? 'b-s-pill--accent' : 'b-s-pill--dark'}`,
          text: configured ? 'Configured' : 'no key · not configured',
        })),
      el('p', { class: 'b-s-copy', text: 'Blank keeps the stored token. Type clear to remove it.' }),
      botPillField({
        label: `${name} bot token`,
        type: 'password',
        value: draft[tokenKey],
        placeholder: configured ? 'leave blank to keep the stored token · clear to remove' : 'paste the bot token',
        badge: 'tokenPhone',
        badgeFill: '#ffb08a',
        onInput: (value) => { draft[tokenKey] = value; },
      }),
      botPillField({
        label: `${name} chat ID`,
        type: 'text',
        value: draft[chatKey],
        placeholder: '',
        badge: 'chatCard',
        badgeFill: '#6fe0b4',
        onInput: (value) => { draft[chatKey] = value; },
      }),
      el('div', { class: 'b-s-bot-card__actions' },
        btn(`Save ${name}`, {
          variant: 'accent',
          onClick: async () => {
            const answer = await report(
              ctx,
              () => saveMessaging({ [tokenKey]: draft[tokenKey], [chatKey]: draft[chatKey] }),
              `${name} credentials stored`
            );
            if (answer.ok) {
              Object.assign(settings, await getSettings());
              draft[tokenKey] = '';
              render(page, ...body());
            }
          },
        }),
        btn(`Test ${name}`, {
          variant: 'dark',
          onClick: () => report(ctx, () => testChannel(name), `${name} test sent`),
        })));
  }

  function body() {
    return [
      inSheet ? null : sectionHeader('SETTINGS / MESSAGING', 'Telegram & Bale bots', '', () => ctx.go('settings')),
      el('div', { class: 'b-s-bots-grid' },
        botCard({
          idx: '01',
          voice: 'ocean',
          art: 'plane',
          name: 'Telegram',
          configured: settings.telegramConfigured,
          tokenKey: 'telegramBotToken',
          chatKey: 'telegramChatId',
        }),
        botCard({
          idx: '02',
          voice: 'indigo',
          art: 'bubble',
          name: 'Bale',
          configured: settings.baleConfigured,
          tokenKey: 'baleBotToken',
          chatKey: 'baleChatId',
        })),
    ];
  }

  render(page, ...body());
  return page;
}

/* -------------------------------------------------------- AI provider keys */

async function providers(ctx, focusedProviderId = null, inSheet = false) {
  const payload = await getProviders();
  const page = el('div', { class: 'b-stack' });
  const artworkTemplates = settingsArtworks(24);

  function body() {
    const allRows = payload.providers || [];
    const ready = (entry) => entry.keyless || entry.hasKey;
    const rows = focusedProviderId ? allRows.filter((entry) => entry.id === focusedProviderId) : allRows;
    const artworks = rows.map((_, idx) => artworkTemplates[idx % artworkTemplates.length].cloneNode(true));
    const keyTotal = allRows.reduce((sum, entry) => sum + (entry.keys || []).length, 0);

    return [
      inSheet ? null : sectionHeader(
        'SETTINGS / AI',
        focusedProviderId === 'custom' ? 'Custom API endpoint' : 'AI providers',
        '',
        () => ctx.go('settings')
      ),
      focusedProviderId ? null : el('div', { class: 'b-row b-gap-sm' },
        chip(keyTotal === 1 ? '1 key stored' : `${keyTotal} keys stored`, { sm: true })),
      focusedProviderId
        ? btn('All AI providers', { sm: true, variant: 'ghost', icon: 'chevronLeft', onClick: () => ctx.go('settings/ai') })
        : null,
      el('div', { class: 'b-s-providers-grid' }, ...rows.map((provider, index) => {
        const voice = PROVIDER_VOICES[index % PROVIDER_VOICES.length];
        return tile({
          tone: 'surface',
          wide: false,
          pad: 'lg',
          art: false,
          class: `b-provider-card${provider.active ? ' is-active' : ''}`,
          attrs: { 'data-voice': voice },
        },
          artworks[index],
          el('div', { class: 'b-s-card__top' },
            el('span', { class: 'b-s-provider-mark', 'aria-hidden': 'true', text: (provider.name || '?').slice(0, 1).toUpperCase() }),
            el('div', { class: 'b-row b-gap-sm' },
              provider.active ? chip('active', { sm: true, active: true }) : null,
              el('span', { class: 'b-s-idx', text: padIndex(index + 1) }))),
          el('div', { class: 'b-s-provider-body' },
            el('strong', { class: 'b-s-provider-name', text: provider.name }),
            el('span', { class: 'b-s-provider-status', text: provider.keyless ? 'No key needed' : keySummary(provider) }),
            el('p', { class: 'b-s-provider-hint', text: provider.hint || 'Connect a provider to your workspace' })),
          el('div', { class: 'b-s-provider-foot' },
            el('span', { class: 'b-s-provider-model', text: provider.model || provider.defaultModel || 'Choose a model' }),
            el('div', { class: 'b-provider-card__actions' },
              provider.active || !ready(provider) ? null : btn('Activate', {
                variant: 'accent',
                onClick: () => report(ctx, () => activateProvider(provider.id), `${provider.name} is the active provider`).then(reload),
              }),
              provider.keyless ? null : btn(provider.hasKey ? `Keys · ${(provider.keys || []).length}` : 'Add a key', {
                variant: 'dark',
                onClick: () => (provider.hasKey ? openKeys(ctx, provider.id, reload) : openKeyEditor(ctx, provider, null, null, reload)),
              }),
              provider.hasKey ? btn('Test', {
                variant: 'dark',
                onClick: () => report(ctx, () => testProvider(provider.id), 'The provider answered'),
              }) : null,
              provider.saved ? btn('Remove all', {
                variant: 'dark',
                onClick: () => report(ctx, () => removeProvider(provider.id), `${provider.name} keys removed`).then(reload),
              }) : null)));
      })),
    ];
  }

  async function reload() {
    const next = await getProviders();
    payload.providers = next.providers || [];
    render(page, ...body());
  }

  render(page, ...body());
  if (focusedProviderId) {
    const provider = (payload.providers || []).find((entry) => entry.id === focusedProviderId);
    if (provider) openKeys(ctx, provider.id, reload);
  }
  return page;
}

function keySummary(provider) {
  const keys = provider.keys || [];
  if (!keys.length) return 'no key · not configured';
  if (keys.length === 1) return '1 key saved on phone';
  return `${keys.length} keys saved on phone`;
}

async function providerById(ctx, providerId) {
  const payload = await getProviders();
  return (payload.providers || []).find((entry) => entry.id === providerId) || null;
}

export async function openKeys(ctx, providerId, reload) {
  let provider = await providerById(ctx, providerId);
  if (!provider) return null;
  const list = el('div', { class: 'b-provider-keys' });
  const sheet = openSheet({
    stack: true,
    eyebrow: 'AI provider · credentials',
    title: `${provider.name} keys`,
    body: el('div', { class: 'b-stack' }, list),
  });
  sheet.panel.classList.add('b-provider-sheet');

  const refresh = async (announce) => {
    provider = (await providerById(ctx, providerId)) || provider;
    paint();
    if (announce) ctx.toast(announce);
    await reload?.();
  };

  const paint = () => {
    const keys = provider.keys || [];
    render(list,
      el('div', { class: 'b-provider-keys__intro' },
        flowerSvg('key', '#6fe0b4', '#0f3326'),
        el('div', { class: 'b-grow' },
          el('strong', { text: keys.length ? `${keys.length} ${keys.length === 1 ? 'key' : 'keys'} on your phone` : 'No keys yet' }),
          el('div', { class: 'b-hint', text: keys.length
            ? 'One of these credentials answers in chat. Each keeps its own model and endpoint.'
            : 'Add one and it becomes that provider’s first credential.' }))),
      ...keys.map((key) => el('div', { class: `b-provider-key${key.active ? ' is-active' : ''}` },
        el('div', { class: 'b-provider-key__head' },
          el('span', { class: 'b-provider-key__mark', text: (key.name || provider.name || '?')[0].toUpperCase() }),
          el('div', { class: 'b-provider-key__identity' },
            el('strong', { class: 'b-provider-key__name', text: key.name }),
            el('span', { class: 'b-provider-key__meta', text: [key.apiKey || 'key hidden', key.model || provider.defaultModel].filter(Boolean).join(' · ') }))),
        el('div', { class: 'b-provider-key__actions' },
          key.active ? chip('in use', { sm: true, active: true }) : btn('Use', {
            sm: true,
            variant: 'accent',
            onClick: async () => {
              const done = await report(ctx, () => activateKey(key.id), `${key.name} is live in chat`);
              if (done.ok) await refresh();
            },
          }),
          btn('Rename', { sm: true, variant: 'ghost', onClick: () => openKeyEditor(ctx, provider, key, refresh) }),
          btn('Remove', {
            sm: true,
            variant: 'ghost',
            onClick: async () => {
              const done = await report(ctx, () => removeKey(key.id), `${key.name} removed`);
              if (done.ok) await refresh();
            },
          })))),
      btn('Add a key', { variant: 'accent', icon: 'plus', wide: true, onClick: () => openKeyEditor(ctx, provider, null, refresh) }));
  };

  paint();
  return sheet;
}

export function openKeyEditor(ctx, provider, key, onSaved, reload) {
  const draft = {
    name: key?.name || '',
    apiKey: '',
    model: key?.model || provider.defaultModel || '',
    baseUrl: key?.baseUrl || provider.customBaseUrl || provider.baseUrl || '',
    makeActive: key ? Boolean(key.active) : !(provider.keys || []).length,
  };
  const fieldControl = (title, value, placeholder, onInput, type = 'text', mono = false) => {
    const control = el('input', {
      class: `b-provider-dialog__input${mono ? ' is-mono' : ''}`,
      type,
      value,
      placeholder,
      'aria-label': title,
      autocomplete: type === 'password' ? 'off' : null,
    });
    control.value = value;
    control.addEventListener('input', () => onInput(control.value));
    return control;
  };
  const name = fieldControl('Key name', draft.name, `e.g. ${provider.name} 2`, (value) => { draft.name = value; });
  const keyInput = fieldControl('API key', '', key?.hasKey ? `Stored key ${key.apiKey || '••••••'}` : 'Paste API key or type clear to remove', (value) => { draft.apiKey = value; }, 'password', true);
  const model = fieldControl('Model', draft.model, 'Model identifier', (value) => { draft.model = value; }, 'text', true);
  const baseUrl = fieldControl(
    provider.requiresBaseUrl ? 'Custom API endpoint · Base URL' : 'Endpoint · HTTPS base URL',
    draft.baseUrl,
    'https://…/v1',
    (value) => { draft.baseUrl = value; },
    'text',
    true
  );

  const cardField = (voice, title, control, copy) => el('section', { class: 'b-s-key-field', 'data-voice': voice },
    el('span', { class: 'b-s-key-field__label', text: title }),
    control,
    copy ? el('p', { class: 'b-s-key-field__hint', text: copy }) : null);

  const activeCheck = el('button', {
    type: 'button',
    class: `b-s-key-check${draft.makeActive ? ' is-on' : ''}`,
    role: 'switch',
    'aria-checked': String(draft.makeActive),
    onClick: () => {
      draft.makeActive = !draft.makeActive;
      activeCheck.classList.toggle('is-on', draft.makeActive);
      activeCheck.setAttribute('aria-checked', String(draft.makeActive));
    },
  },
    el('span', { class: 'b-s-key-check__box' }, tickSvg(28)),
    el('span', { text: 'Use this key in chat' }));

  const payload = () => ({
    id: provider.id,
    keyId: key?.id,
    newKey: key ? false : true,
    name: draft.name,
    apiKey: draft.apiKey,
    model: draft.model,
    baseUrl: draft.baseUrl,
    makeActive: draft.makeActive,
  });

  const sheet = openSheet({
    stack: true,
    eyebrow: key ? 'AI PROVIDER · EDIT KEY' : 'AI PROVIDER · NEW KEY',
    title: key ? key.name : `${provider.name} — new key`,
    body: el('div', { class: 'b-provider-dialog b-s-key-dialog' },
      el('section', { class: 'b-s-key-banner', 'data-voice': 'forest' },
        flowerSvg('key', '#6fe0b4', '#0f3326'),
        el('div', { class: 'b-s-key-banner__copy' },
          el('strong', { text: key?.hasKey ? 'Key saved on your phone' : 'Connect your account' }),
          el('p', { text: key?.hasKey ? 'Leave the key blank to keep it, or type clear to remove it.' : 'Your credential stays on your phone and is sent to the selected endpoint.' }))),

      cardField('slate', 'Name', name, 'This is how the key is listed. Two OpenAI keys need two names.'),
      cardField('indigo', 'API key', keyInput, key?.hasKey ? `Stored key ${key.apiKey || '••••••'}` : 'Your key is never shown again.'),
      cardField('ocean', 'Model', model, 'Enter the exact model ID supported by this provider.'),

      provider.freeModel ? el('button', {
        type: 'button',
        class: 'b-s-free-btn',
        onClick: () => {
          draft.model = provider.freeModel;
          model.value = draft.model;
          draft.baseUrl = provider.baseUrl;
          baseUrl.value = draft.baseUrl;
        },
      },
        icon('sparkles', 16, { bare: true }),
        el('span', { text: provider.freeLabel || 'Choose free-tier model' })) : null,
      el('div', { class: 'b-s-free-note', text: provider.freeNote || 'Free access depends on your account and provider pricing; check before use.' }),

      cardField('ember', 'Endpoint', baseUrl, 'Use an HTTPS endpoint you trust.'),
      activeCheck,

      el('div', { class: 'b-s-key-actions' },
        btn('Test', {
          variant: 'dark',
          class: 'b-s-key-actions__test',
          onClick: async () => {
            if (!key && draft.apiKey && !draft.apiKey.includes('\u2022')) {
              const stored = await report(ctx, () => saveProvider({ ...payload(), makeActive: false }), 'Key stored');
              if (!stored.ok) return;
            }
            await report(ctx, () => testProvider(key?.id || provider.id), 'The provider answered');
          },
        }),
        btn('Save key', {
          variant: 'accent',
          class: 'b-s-key-actions__save',
          onClick: async () => {
            const saved = await report(ctx, () => saveProvider(payload()), `${draft.name || provider.name} stored on the phone`);
            if (!saved.ok) return;
            sheet.close();
            if (onSaved) await onSaved();
            else await reload?.();
          },
        }))),
  });
  sheet.panel.classList.add('b-provider-sheet', 'b-provider-editor-sheet');
  return sheet;
}

export function openProvider(ctx, provider, reload, keyId) {
  const keys = provider.keys || [];
  const key = keyId ? keys.find((entry) => entry.id === keyId) : keys[0] || null;
  return openKeyEditor(ctx, provider, key, null, reload);
}

/* ------------------------------------------------------------- AI skills */

async function skills(ctx, inSheet = false) {
  const page = el('div', { class: 'b-stack' });
  let skillsList = [];

  async function reload() {
    const payload = await getSkills();
    skillsList = payload.skills || [];
    render(page, ...body());
  }

  function editor(skill = null) {
    let draftName = skill?.name || '';
    let draftTagline = skill?.tagline || '';
    let draftPrompt = skill?.systemPrompt || '';
    const name = input({ value: draftName, label: 'Name', placeholder: 'Daily brief', onInput: (v) => { draftName = v; } });
    const tagline = input({ value: draftTagline, label: 'Tagline', placeholder: 'One line', onInput: (v) => { draftTagline = v; } });
    const prompt = textarea({ value: draftPrompt, label: 'Instructions', onInput: (v) => { draftPrompt = v; } });
    const sheet = openSheet({
      stack: true,
      eyebrow: skill ? 'Edit skill' : 'New skill',
      title: skill?.name || 'Custom skill',
      body: el('div', { class: 'b-stack' },
        el('section', { class: 'b-s-key-banner', 'data-voice': 'forest' },
          flowerSvg('sparkles', '#6fe0b4', '#0f3326'),
          el('div', { class: 'b-s-key-banner__copy' },
            el('strong', { text: 'Skill studio' }),
            el('p', { text: 'Define its identity, then its instructions. Saved on the phone.' }))),
        name,
        tagline,
        prompt,
        btn('Save skill', {
          variant: 'accent',
          wide: true,
          onClick: async () => {
            if (!draftName.trim() || !draftPrompt.trim()) {
              ctx.toast('A name and a system prompt are required', { tone: 'error' });
              return;
            }
            const answer = await report(ctx, () => saveSkill({
              id: skill?.id,
              name: draftName.trim(),
              tagline: draftTagline.trim(),
              rune: skill?.rune || '𐰀',
              systemPrompt: draftPrompt.trim(),
            }), 'Skill saved');
            if (!answer.ok) return;
            sheet.close();
            await reload();
          },
        })),
    });
  }

  function body() {
    return [
      inSheet ? null : sectionHeader(
        'SETTINGS / AI',
        'Custom skills',
        '',
        () => ctx.go('settings')
      ),
      el('div', { class: 'b-s-skills-grid' }, ...skillsList.map((skill, index) => {
        const voice = SKILL_VOICES[index % SKILL_VOICES.length];
        const badgeFill = SKILL_BADGES[index % SKILL_BADGES.length];
        const art = SKILL_WATERMARKS[index % SKILL_WATERMARKS.length];
        const spanLast = skillsList.length % 2 === 1 && index === skillsList.length - 1;
        return el('article', {
          class: `b-s-card b-s-skill-card${spanLast ? ' b-s-skill-card--wide' : ''}`,
          'data-voice': voice,
        },
          watermarkSvg(art),
          el('div', { class: 'b-s-card__top' },
            flowerSvg('star', badgeFill, '#14131a'),
            el('span', { class: 'b-s-idx', text: padIndex(index + 1) })),
          el('div', { class: 'b-s-skill-card__body' },
            el('span', { class: 'b-s-pill b-s-pill--dark', text: skill.builtin ? 'Built-in' : 'Custom' }),
            el('strong', { class: 'b-s-skill-card__name', text: skill.name }),
            el('div', { class: 'b-s-skill-card__tagline', text: skill.tagline || '' }),
            skill.builtin ? null : el('div', { class: 'b-s-skill-card__actions' },
              btn('Edit', { variant: 'dark', onClick: () => editor(skill) }),
              btn('Delete', {
                variant: 'danger',
                onClick: async () => {
                  if (!window.confirm(`Delete skill “${skill.name}”?`)) return;
                  const answer = await report(ctx, () => deleteSkill(skill.id), 'Skill deleted');
                  if (answer.ok) await reload();
                },
              }))));
      })),
      btn('+ New skill', {
        variant: 'accent',
        class: 'b-s-new-skill-btn',
        wide: true,
        onClick: () => editor(null),
      }),
    ];
  }

  await reload();
  return page;
}
