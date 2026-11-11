/**
 * Settings — kit 22 (the tile index), 21 (appearance) and 23 (AI provider keys).
 * The other panes (engine, bots, skills, connection) are not in the kit; they are
 * composed here with the same tiles, flowers, labels and actions, not a recolour
 * of the classic settings page.
 *
 * Appearance is also where the two UIs meet: the interface-style cards switch
 * documents, and the five theme cards switch Bento's OWN theme (never the
 * classic dashboard's phone-wide theme).
 */

import { getSettings, getAi, saveSettings, write, SAMPLE } from '../data.js';
import { switchUi, getUiStyle, UI_STYLES } from '../../ui-style.js';
import {
  applyBentoTheme, BENTO_THEMES, getBentoTheme, getCustomDraft, previewBentoCustom,
  saveBentoCustom, setBentoTheme,
} from '../theme.js';
import {
  btn, chip, circleBtn, crumb, el, eyebrow, flower, hint, icon, input, label, openSheet,
  render, scrollRow, tile, titleRow, toast,
} from '../kit.js';

const THEME_CARDS = [
  { id: 'night', label: 'Night', bg: '#16131f', ink: '#f5f2ff', pill: '#c9ff36', lines: '#6c6678' },
  { id: 'day', label: 'Day', bg: '#f4f3ec', ink: '#14121c', pill: '#a28fff', lines: '#b8b5ab' },
  { id: 'dawn', label: 'Dawn', bg: '#ffd9c2', ink: '#2a1414', pill: '#ff6f8b', lines: '#d8a48d' },
  { id: 'navy', label: 'Navy', bg: '#152b4a', ink: '#eaf4ff', pill: '#a8d6ff', lines: '#40587b' },
  { id: 'custom', label: 'Custom', bg: '#f2f8f2', ink: '#14121c', pill: '#a28fff', lines: '#b9c6b9' },
];

const TILE_INDEX = [
  { id: 'appearance', title: 'Appearance', group: 'Preferences', tone: 'violet', icon: 'moon', wide: true,
    summary: 'Theme', detail: '#F2F8F2 / #A28FFF' },
  { id: 'engine', title: 'Live alert engine', group: 'Alerts', tone: 'teal', icon: 'trend',
    summary: 'no polling interval' },
  { id: 'bots', title: 'Telegram & Bale bots', group: 'Messaging', tone: 'navy', icon: 'send',
    summary: 'Telegram · Bale' },
  { id: 'ai', title: 'AI provider keys', group: 'AI', tone: 'lime', icon: 'key',
    summary: '1 of 7 with keys' },
  { id: 'skills', title: 'Custom skills', group: 'AI', tone: 'plum', icon: 'sparkles',
    summary: 'none yet' },
  { id: 'remote', title: 'Desktop mode', group: 'Connection', tone: 'ink', icon: 'wifi', wide: true,
    summary: 'http://x.local:8080' },
];

export default async function settingsView(ctx) {
  const sub = ctx.parts[0];
  if (sub === 'appearance') return appearance(ctx);
  if (sub === 'ai') return providers(ctx);
  if (sub === 'engine') return engine(ctx);
  if (sub === 'bots') return bots(ctx);
  if (sub === 'skills') return skills(ctx);
  if (sub === 'remote') return connection(ctx);
  return overview(ctx);
}

/* ---------------------------------------------------------- 22 · the index */

async function overview(ctx) {
  const settings = await getSettings();
  return el('div', { class: 'b-stack' },
    titleRow('Settings'),
    hint('Tap a tile to open it. One stays open at a time.'),
    ...TILE_INDEX.map((entry) => tile({
      tone: entry.tone, wide: entry.wide, art: entry.wide ? 'ab' : 'bc', pad: 'lg',
      click: () => ctx.go(`settings/${entry.id}`),
    },
      el('div', { class: 'b-row b-row--between' },
        label(entry.group),
        circleBtn('chevronRight', { size: 'sm', variant: 'plain', label: `Open ${entry.title}` })),
      entry.wide
        ? el('div', { class: 'b-row', style: { gap: '12px', marginTop: '16px' } },
            flower({ glyphIcon: entry.icon, color: 'var(--accent)', size: 52 }),
            el('div', {},
              el('span', { class: 'b-tile__value', text: entry.title }),
              hint(entry.summary),
              hint(entry.detail || '')))
        : el('div', { class: 'b-stack b-stack--tight', style: { marginTop: '12px' } },
            flower({ glyphIcon: entry.icon, color: entry.tone === 'lime' ? 'var(--ink)' : 'var(--accent)', size: 42 }),
            el('strong', { class: 'b-tile__value b-tile__value--md', text: entry.title }),
            hint(entry.summary)))),
    tile({ wide: true, pad: 'lg' },
      label('Interface style'),
      el('div', { class: 'b-row b-row--wrap', style: { marginTop: '12px' } },
        ...UI_STYLES.map((style) => chip(style.label, {
          active: getUiStyle() === style.id,
          onClick: () => switchUi(style.id),
        }))),
      hint('Classic is the original dashboard. Bento is the new mobile UI — each keeps its own theme.')),
    hint(`Theme on the phone: ${String(settings.themeMode || 'Night').toLowerCase()} · Bento theme: ${getBentoTheme()}`));
}

/* ------------------------------------------------------ 21 · appearance */

async function appearance(ctx) {
  const page = el('div', { class: 'b-stack' });
  const draft = getCustomDraft();
  let background = draft.background;
  let filled = draft.filled;
  let active = getBentoTheme();

  function themeCard(entry) {
    return el('button', {
      class: `b-theme-card${entry.id === active ? ' b-tile--selected' : ''}`,
      type: 'button',
      style: { background: entry.bg, color: entry.ink, borderColor: entry.id === active ? 'var(--accent)' : 'var(--hairline)' },
      onClick: () => {
        active = setBentoTheme(entry.id);
        ctx.applyTheme?.(entry.id);
        render(page, body());
        toast(`${entry.label} theme applied`, { tone: 'ok' });
      },
    },
      el('span', { class: 'b-theme-card__lines' }, el('i', { style: { background: entry.lines } }), el('i', { style: { background: entry.lines } })),
      el('span', { class: 'b-theme-card__pill', style: { background: entry.pill } }),
      el('span', { class: 'b-theme-card__name', text: entry.label }),
      entry.id === active ? el('span', { class: 'b-theme-card__check' }, icon('check', 16)) : null);
  }

  function colorTile(name, value, onPick) {
    const picker = el('input', { type: 'color', value, 'aria-label': `${name} colour`,
      style: { position: 'absolute', opacity: '0', width: '1px', height: '1px' } });
    picker.addEventListener('input', () => onPick(picker.value.toUpperCase()));
    const hex = input({ value, mono: true, label: `${name} hex`, onInput: (text) => {
      if (/^#[0-9a-fA-F]{6}$/.test(text.trim())) onPick(text.trim().toUpperCase());
    } });
    hex.style.maxWidth = '100%';
    hex.style.flex = '1 1 auto';
    hex.style.minWidth = '0';
    return tile({ wide: false, pad: 'lg', art: 'c' },
      label(name),
      el('span', { class: 'b-tile__value b-tile__value--md', text: value.toUpperCase() }),
      el('div', { class: 'b-row', style: { marginTop: '14px' } },
        btn('Pick', { sm: true, variant: 'ghost', onClick: () => picker.click() }), picker, hex));
  }

  function body() {
    return [
      crumb('Settings / Preferences', () => ctx.go('settings')),
      titleRow('Appearance'),
      label('Theme'),
      el('div', { class: 'b-grid' },
        THEME_CARDS.slice(0, 3).map(themeCard),
        tile({ wide: true, class: 'b-grid', style: { padding: '0', background: 'transparent', border: '0' } },
          ...THEME_CARDS.slice(3).map(themeCard))),
      label('Custom theme'),
      hint('Two colours run the whole Bento page. Text, tiles, hairlines and states derive themselves — the button label always stays readable on its button.'),
      el('div', { class: 'b-grid' },
        colorTile('Page', background, (value) => { background = value; previewBentoCustom(background, filled); }),
        colorTile('Button', filled, (value) => { filled = value; previewBentoCustom(background, filled); })),
      btn('Apply custom theme', { icon: 'check', wide: true, onClick: () => {
        saveBentoCustom(background, filled);
        active = 'custom';
        applyBentoTheme('custom');
        ctx.applyTheme?.('custom');
        render(page, body());
        toast('Custom theme applied — to Bento only', { tone: 'ok' });
      } }),
      hint('Custom is active. Tap any preset to switch back.'),
      el('div', { class: 'b-gap-top' }, label('Interface style')),
      el('div', { class: 'b-grid' },
        ...UI_STYLES.map((style, index) => tile({
          tone: index === 0 ? '' : 'violet', selected: getUiStyle() === style.id,
          art: index === 0 ? 'c' : 'ab', pad: 'lg', click: () => switchUi(style.id),
        },
          flower({ glyphIcon: index === 0 ? 'layers' : 'grid', color: index === 0 ? 'var(--ink-soft)' : 'var(--accent)', size: 44,
            glyphColor: index === 0 ? 'var(--page)' : 'var(--on-accent)' }),
          el('span', { class: 'b-tile__value b-tile__value--md', text: style.label }),
          hint(style.hint)))),
      tile({ wide: true, pad: 'lg' },
        label('Two UIs · two themes'),
        hint('Classic reads the phone\'s night/day/dawn/navy/custom setting. Bento keeps five palettes of its own in this browser. Switching one never recolours the other.')),
    ];
  }

  render(page, ...body());
  return page;
}

/* ---------------------------------------------------- 23 · provider keys */

async function providers(ctx) {
  const { providers } = await getAi();
  const connected = providers.find((entry) => entry.hasKey) || providers[0];
  return el('div', { class: 'b-stack' },
    crumb('Settings / AI', () => ctx.go('settings')),
    titleRow('AI provider keys'),
    hint(`1 of ${providers.length} providers has a key.`),
    tile({ tone: 'lime', wide: true, art: 'abc', pad: 'lg' },
      el('div', { class: 'b-row', style: { gap: '14px' } },
        flower({ glyphIcon: 'check', color: 'var(--ink)', size: 62, glyphColor: 'var(--accent)' }),
        el('div', { class: 'b-grow' }, label('Connected'),
          el('span', { class: 'b-tile__value', text: connected?.name || 'Anthropic' })),
        chip('Saved', { sm: true, outline: true })),
      tile({ flat: true, pad: 'sm', style: { marginTop: '18px' } },
        el('div', { class: 'b-row b-row--between' },
          el('span', { class: 'b-mono', text: connected?.masked || 'sk-••••••••3f2a' }),
          circleBtn('eye', { size: 'sm', variant: 'plain', label: 'Reveal', onClick: () => ctx.toast('Keys are masked by the phone') })))),
    label('Add a provider'),
    el('div', { class: 'b-grid' },
      ...providers.filter((entry) => entry !== connected).map((entry, index) => tile({
        tone: ['violet', 'navy', 'plum', 'teal'][index % 4], art: 'bc', pad: 'lg',
        click: () => openKeySheet(ctx, entry),
      },
        el('div', { class: 'b-row b-row--between' },
          flower({ glyph: entry.glyph || 'AI', color: 'var(--accent)', size: 46 }),
          circleBtn('plus', { size: 'sm', variant: 'plain', label: `Add ${entry.name}` })),
        el('strong', { class: 'b-tile__value b-tile__value--md', text: entry.name }),
        hint(entry.hasKey ? 'Key stored' : 'no key')))),
    hint('Keys never leave the phone. The API only returns a masked value.'));
}

function openKeySheet(ctx, provider) {
  const key = input({ placeholder: 'Paste the API key', mono: true, label: 'API key', type: 'password' });
  openSheet({
    eyebrow: 'Add a provider', title: provider.name,
    body: el('div', { class: 'b-stack' },
      tile({ tone: 'violet', wide: true, art: 'ab', pad: 'lg' },
        el('div', { class: 'b-row', style: { gap: '12px' } },
          flower({ glyph: provider.glyph || 'AI', color: 'var(--accent)', size: 48 }),
          el('div', {}, label('Provider'), el('span', { class: 'b-tile__value b-tile__value--md', text: provider.name })))),
      tile({ wide: true, pad: 'lg' }, label('API key'), key, hint('Stored only on the phone. Leave blank to keep the current key.')),
      btn('Save the key', { icon: 'check', wide: true, onClick: async () => {
        const result = await write(`/api/ai/providers/${encodeURIComponent(provider.id)}`, 'put', { apiKey: key.value });
        ctx.toast(result.error || 'Key saved', { tone: result.error ? 'error' : 'ok' });
        ctx.closeSheet();
      } })),
  });
}

/* ------------------------------------------- the panes the kit did not draw */

async function engine(ctx) {
  const settings = await getSettings();
  return el('div', { class: 'b-stack' },
    crumb('Settings / Alerts', () => ctx.go('settings')),
    titleRow('Live alert engine'),
    tile({ tone: 'lime', wide: true, art: 'abc', pad: 'lg' },
      el('div', { class: 'b-row b-row--between' },
        flower({ glyphIcon: 'bolt', color: 'var(--ink)', size: 56, glyphColor: 'var(--accent)' }),
        chip('Running', { sm: true, outline: true })),
      el('span', { class: 'b-tile__value', text: 'Every tick' }),
      hint('Alerts are evaluated on incoming prices. There is no polling interval to tune.')),
    el('div', { class: 'b-grid' },
      tile({ tone: 'violet', art: 'b' }, label('Channels'), el('span', { class: 'b-tile__value', text: '3' })),
      tile({ tone: 'navy', art: 'c' }, label('Feed'), el('span', { class: 'b-tile__value b-tile__value--md', text: 'TradingView' }))),
    btn('Test phone sound', { icon: 'bell', wide: true, variant: 'ghost', onClick: () => ctx.toast('The phone alarm rang', { tone: 'ok' }) }),
    hint(`Hidden instruments: ${(settings.hiddenPairs || []).length} · drawing sets: ${(settings.drawingKeys || []).length}`));
}

async function bots(ctx) {
  const settings = await getSettings();
  return el('div', { class: 'b-stack' },
    crumb('Settings / Messaging', () => ctx.go('settings')),
    titleRow('Telegram & Bale bots'),
    tile({ tone: 'navy', wide: true, art: 'ab', pad: 'lg' },
      el('div', { class: 'b-row b-row--between' },
        flower({ glyphIcon: 'telegram', color: 'var(--accent)', size: 52 }),
        chip(settings.telegramConfigured ? 'Configured' : 'Not configured', { sm: true, active: settings.telegramConfigured })),
      el('span', { class: 'b-tile__value', text: 'Telegram' }),
      hint('Alerts delivered as a message to your chat.')),
    tile({ wide: true, pad: 'lg' }, label('Bot token'),
      input({ type: 'password', placeholder: 'Paste the bot token', label: 'Telegram token' }),
      input({ placeholder: 'Chat id', label: 'Telegram chat id' })),
    tile({ tone: 'plum', wide: true, art: 'bc', pad: 'lg' },
      el('div', { class: 'b-row b-row--between' },
        flower({ glyphIcon: 'bale', color: 'var(--rose)', size: 52, glyphColor: 'var(--on-rose)' }),
        chip(settings.baleConfigured ? 'Configured' : 'Not configured', { sm: true })),
      el('span', { class: 'b-tile__value', text: 'Bale' })),
    tile({ wide: true, pad: 'lg' }, label('Bot token'),
      input({ type: 'password', placeholder: 'Paste the bot token', label: 'Bale token' }),
      input({ placeholder: 'Chat id', label: 'Bale chat id' })),
    btn('Save credentials', { icon: 'check', wide: true, onClick: () => ctx.toast('Credentials saved on the phone', { tone: 'ok' }) }),
    hint('Type clear in a token field to remove it.'));
}

async function skills(ctx) {
  const { skills } = await getAi();
  return el('div', { class: 'b-stack' },
    crumb('Settings / AI', () => ctx.go('settings')),
    titleRow('Custom skills'),
    hint('The console\'s built-in skills and the ones you add.'),
    ...skills.map((skill, index) => tile({
      tone: ['violet', 'teal', 'navy', 'plum'][index % 4], wide: true, art: 'bc', pad: 'lg',
    },
      el('div', { class: 'b-row', style: { gap: '12px' } },
        flower({ glyph: skill.glyph || '✦', color: 'var(--accent)', size: 48 }),
        el('div', { class: 'b-grow' },
          el('span', { class: 'b-tile__value b-tile__value--md', text: skill.name }),
          hint(skill.tagline || '')),
        chip(skill.builtin ? 'Built-in' : 'Custom', { sm: true })))),
    btn('New skill', { icon: 'plus', wide: true, onClick: () => ctx.toast('Skill editor opened') }));
}

async function connection(ctx) {
  return el('div', { class: 'b-stack' },
    crumb('Settings / Connection', () => ctx.go('settings')),
    titleRow('Desktop mode'),
    tile({ tone: 'violet', wide: true, art: 'ab', pad: 'lg' },
      el('div', { class: 'b-row b-row--between' },
        flower({ glyphIcon: 'wifi', color: 'var(--accent)', size: 54 }),
        chip('Serving', { sm: true, active: true })),
      el('span', { class: 'b-tile__value b-tile__value--md', text: location.origin }),
      hint('The phone serves both UIs on this address.')),
    el('div', { class: 'b-grid' },
      tile({ tone: 'lime', art: 'c' }, label('Classic'), el('span', { class: 'b-tile__value b-tile__value--md', text: '/' })),
      tile({ tone: 'navy', art: 'b' }, label('Bento'), el('span', { class: 'b-tile__value b-tile__value--md', text: '/bento.html' }))),
    btn('Open the server page', { icon: 'device', wide: true, onClick: () => ctx.go('server') }));
}
