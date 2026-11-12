/**
 * Settings — Bento's tiles, Classic's behaviour.
 *
 * Every control here calls the same /api/* endpoint with the same payload as
 * `js/views/settings.js` and `js/providers.js`. Secrets keep Classic's one-way
 * contract: the API returns a masked key, a blank field keeps the stored value,
 * and the literal word `clear` removes it. Failed calls show the phone's own
 * error instead of a success toast.
 */

import { isValidHex, applyCustomTheme } from '../../theme-custom.js';
import {
  api, report, getSettings, saveSettings, getChannels, testChannel, saveMessaging,
  getProviders, saveProvider, activateProvider, testProvider, removeProvider,
  getSkills, saveSkill, deleteSkill, getPairs, getStatus, getDevices, getAppInfo,
  setHostname, newPairingCode, stopServer, revokeDevice, revokeAllDevices,
} from '../actions.js';
import { switchUi, getUiStyle, UI_STYLES } from '../../ui-style.js';
import {
  applyBentoTheme, BENTO_THEMES, getBentoTheme, getCustomDraft, previewBentoCustom,
  saveBentoCustom, setBentoTheme,
} from '../theme.js';
import {
  btn, chip, circleBtn, crumb, el, eyebrow, hint, input, label, mono, openSheet,
  render, scrollRow, select, textarea, tile, titleRow, toggle,
} from '../kit.js';

const PHONE_THEMES = [{ id: 'NIGHT', label: 'Night' }, { id: 'DAY', label: 'Day' },
  { id: 'DAWN', label: 'Dawn' }, { id: 'NAVY', label: 'Navy' }];

export default async function settingsView(ctx) {
  const sub = ctx.parts[0];
  if (sub === 'appearance') return appearance(ctx);
  if (sub === 'ai' || sub === 'providers') return providers(ctx);
  if (sub === 'engine') return engine(ctx);
  if (sub === 'bots') return bots(ctx);
  if (sub === 'skills') return skills(ctx);
  if (sub === 'remote' || sub === 'connection') return connection(ctx);
  if (sub === 'hidden') return hiddenInstruments(ctx);
  if (window.matchMedia('(min-width: 721px)').matches) return appearance(ctx);
  return overview(ctx);
}

/** A Bento tile with a real, labelled control inside it. */
function control(title, caption, ...children) {
  return tile({ wide: true, pad: 'lg' }, label(title), hint(caption), ...children);
}

/* ------------------------------------------------------------- the index */

async function overview(ctx) {
  const settings = await getSettings();
  const [providers, skills] = await Promise.all([
    getProviders().catch(() => ({ providers: [] })),
    getSkills().catch(() => ({ skills: [] })),
  ]);
  const keyed = (providers.providers || []).filter((entry) => entry.hasKey).length;
  const custom = (skills.skills || []).filter((entry) => !entry.builtin).length;
  const index = [
    { id: 'appearance', title: 'Appearance', group: 'Preferences', tone: 'violet', icon: 'moon', wide: true,
      detail: `Phone: ${settings.themeMode || 'NIGHT'} · Bento: ${getBentoTheme()}` },
    { id: 'engine', title: 'Live alert engine', group: 'Alerts', tone: 'teal', icon: 'trend',
      detail: 'Every tick · no polling interval' },
    { id: 'bots', title: 'Telegram & Bale bots', group: 'Messaging', tone: 'navy', icon: 'send',
      detail: [settings.telegramConfigured && 'Telegram', settings.baleConfigured && 'Bale'].filter(Boolean).join(' · ') || 'Not connected' },
    { id: 'ai', title: 'AI provider keys', group: 'AI', tone: 'lime', icon: 'key',
      detail: `${keyed} with keys` },
    { id: 'skills', title: 'Custom skills', group: 'AI', tone: 'plum', icon: 'sparkles',
      detail: custom ? `${custom} custom` : 'None yet' },
    { id: 'hidden', title: 'Hidden instruments', group: 'Preferences', tone: 'teal', icon: 'eye',
      detail: `${(settings.hiddenPairs || []).length} folded away` },
    { id: 'remote', title: 'Desktop mode', group: 'Connection', tone: 'ink', icon: 'wifi', wide: true,
      detail: ctx.status?.url || location.origin },
  ];
  return el('div', { class: 'b-stack' },
    titleRow('Settings'),
    hint('Tap a tile to open it. Every change is saved on the phone.'),
    ...index.map((entry) => tile({
      tone: entry.tone, wide: entry.wide, art: entry.wide ? 'ab' : 'bc', pad: 'lg',
      click: () => ctx.go(`settings/${entry.id}`),
    },
      el('div', { class: 'b-row b-row--between' }, label(entry.group),
        circleBtn('chevronRight', { size: 'sm', variant: 'plain', label: `Open ${entry.title}` })),
      el('strong', { class: 'b-tile__value b-tile__value--md', text: entry.title }),
      hint(entry.detail))),
    tile({ wide: true, pad: 'lg' },
      label('Interface style'),
      el('div', { class: 'b-row b-row--wrap', style: { marginTop: '12px' } },
        ...UI_STYLES.map((style) => chip(style.label, {
          active: getUiStyle() === style.id, onClick: () => switchUi(style.id),
        }))),
      hint(`Hidden instruments: ${(settings.hiddenPairs || []).length} · active provider: ${settings.activeProvider || '—'}`)));
}

/* ------------------------------------------------------------ appearance */

async function appearance(ctx) {
  const page = el('div', { class: 'b-stack' });
  let settings = await getSettings();
  let active = getBentoTheme();
  const draft = getCustomDraft();
  let background = draft.background;
  let filled = draft.filled;

  async function savePhone(patch, message) {
    const answer = await report(ctx, () => saveSettings(patch), message);
    if (answer.ok) {
      settings = { ...settings, ...(answer.result.settings || patch) };
      render(page, ...body());
    }
    return answer;
  }

  function themeTile(entry) {
    return el('button', {
      class: `b-theme-card${entry.id === active ? ' b-tile--selected' : ''}`,
      type: 'button', style: { background: entry.bg, color: entry.ink,
        borderColor: entry.id === active ? 'var(--accent)' : 'var(--hairline)' },
      onClick: () => {
        active = setBentoTheme(entry.id);
        ctx.applyTheme?.(entry.id);
        render(page, ...body());
        ctx.toast(`${entry.label} theme applied`, { tone: 'ok' });
      },
    },
      el('span', { class: 'b-theme-card__pill', style: { background: entry.pill } }),
      el('span', { class: 'b-theme-card__name', text: entry.label }));
  }

  function body() {
    const phoneMode = String(settings.themeMode || 'night').toLowerCase();
    return [
      crumb('Settings / Preferences', () => ctx.go('settings')),
      titleRow('Appearance'),
      label('Phone-wide theme'),
      hint('This is the Classic dashboard and the phone app theme. Saving here changes both, exactly as the Classic settings page does.'),
      scrollRow(...(settings.themes?.length ? settings.themes : PHONE_THEMES).map((mode) => chip(mode.label || mode.id, {
        active: phoneMode === String(mode.id).toLowerCase(),
        onClick: () => savePhone({ themeMode: mode.id }, `Theme set to ${mode.label || mode.id}`),
      }))),
      control('Custom phone theme', 'Two colours derive text, panels, lines and shadows. Blank keeps what is stored.',
        el('div', { class: 'b-grid' },
          input({ value: settings.themeBackground || '', label: 'Background hex', placeholder: '#0A0A0A', mono: true,
            onInput: (value) => { background = value.toUpperCase(); if (isValidHex(background) && isValidHex(filled)) applyCustomTheme(background, filled); } }),
          input({ value: settings.themeFilled || '', label: 'Button hex', placeholder: '#FFFFFF', mono: true,
            onInput: (value) => { filled = value.toUpperCase(); if (isValidHex(background) && isValidHex(filled)) applyCustomTheme(background, filled); } })),
        btn('Apply to the phone', { icon: 'check', wide: true, onClick: () => {
          if (!isValidHex(background) || !isValidHex(filled)) {
            ctx.toast('Both colours must be six-digit hex values', { tone: 'error' });
            return;
          }
          savePhone({ themeMode: 'custom', themeBackground: background, themeFilled: filled },
            'Custom theme applied — everywhere, both apps');
        } }),
        btn('Back to a preset', { variant: 'ghost', wide: true, onClick: () => savePhone({ themeMode: 'NIGHT' }, 'Back to Night') })),
      label('Bento theme'),
      hint('Bento keeps five palettes of its own in this browser; switching one never recolours the other.'),
      el('div', { class: 'b-grid' }, ...BENTO_THEMES.map((theme) => window.matchMedia('(min-width: 721px)').matches
        ? themeTile({ ...theme, bg: theme.page }) : el('button', {
        class: 'b-swatch b-swatch--round', type: 'button', 'aria-label': `Bento theme ${theme.label}`,
        style: { background: theme.pill }, onClick: () => {
          active = setBentoTheme(theme.id); ctx.applyTheme?.(theme.id); render(page, ...body());
          ctx.toast(`${theme.label} theme applied`, { tone: 'ok' });
        },
      }))),
      control('Custom Bento theme', 'Two colours run the whole Bento page, kept in this browser only.',
        el('div', { class: 'b-grid' },
          input({ value: background, label: 'Page hex', mono: true, onInput: (value) => {
            background = value; if (/^#[0-9a-fA-F]{6}$/i.test(value)) previewBentoCustom(background, filled);
          } }),
          input({ value: filled, label: 'Button hex', mono: true, onInput: (value) => {
            filled = value; if (/^#[0-9a-fA-F]{6}$/i.test(value)) previewBentoCustom(background, filled);
          } })),
        btn('Apply custom Bento theme', { icon: 'check', wide: true, onClick: () => {
          saveBentoCustom(background, filled); active = 'custom'; applyBentoTheme('custom');
          ctx.applyTheme?.('custom'); render(page, ...body());
          ctx.toast('Custom theme applied — to Bento only', { tone: 'ok' });
        } })),
      label('Interface style'),
      el('div', { class: 'b-grid' }, ...UI_STYLES.map((style) => tile({
        selected: window.matchMedia('(min-width: 721px)').matches ? style.id === 'bento' : getUiStyle() === style.id, art: 'ab', pad: 'lg', click: () => switchUi(style.id),
      }, el('strong', { class: 'b-tile__value b-tile__value--md', text: style.label }), hint(style.hint)))),
    ];
  }

  render(page, ...body());
  return page;
}

/* ---------------------------------------------------------- alert engine */

async function engine(ctx) {
  const [settings, channels] = await Promise.all([
    getSettings(), getChannels().catch(() => ({ channels: [] })),
  ]);
  const list = channels.channels || [];
  return el('div', { class: 'b-stack' },
    crumb('Settings / Alerts', () => ctx.go('settings')),
    titleRow('Live alert engine'),
    tile({ tone: 'lime', wide: true, art: 'abc', pad: 'lg' },
      label('Evaluation'), el('span', { class: 'b-tile__value', text: 'Every tick' }),
      hint('Alerts are evaluated on incoming prices. There is no polling interval to tune.')),
    control('Delivery channels', 'A test is a real delivery attempt through the configured bot; the phone alarm really rings.',
      ...list.map((channel) => el('div', { class: 'b-row b-row--between' },
        el('span', { text: channel.label || channel.id }),
        chip(channel.configured ? 'configured' : 'not configured', { sm: true, active: Boolean(channel.configured) }),
        btn('Test', { sm: true, variant: 'ghost', onClick: () => report(ctx,
          () => testChannel(channel.id || channel.label), `${channel.label || channel.id} test sent`) }))),
      !list.length ? hint('No channels reported by the phone.') : null,
      btn('Ring the phone', { icon: 'bell', wide: true, variant: 'ghost',
        onClick: () => report(ctx, () => testChannel('Phone'), 'Phone alarm rung') })),
    hint(`Hidden instruments: ${(settings.hiddenPairs || []).length} · drawing sets: ${(settings.drawingKeys || []).length}`));
}

/* ------------------------------------------------------------ bots */

async function bots(ctx) {
  const settings = await getSettings();
  const page = el('div', { class: 'b-stack' });
  const draft = {
    telegramBotToken: '', telegramChatId: settings.telegramChatId || '',
    baleBotToken: '', baleChatId: settings.baleChatId || '',
  };
  const channels = await getChannels().catch(() => ({ channels: [] }));

  function botTile(name, configured, stored, tokenKey, chatKey, tone) {
    return tile({ tone, wide: true, art: 'ab', pad: 'lg' },
      el('div', { class: 'b-row b-row--between' },
        label(name), chip(configured ? 'Configured' : 'Not configured', { sm: true, active: Boolean(configured) })),
      mono(`stored token ${stored || '—'}`),
      input({ type: 'password', label: `${name} bot token`, placeholder: configured
        ? 'leave blank to keep the stored token · clear to remove' : 'paste the bot token',
      onInput: (value) => { draft[tokenKey] = value; } }),
      input({ value: draft[chatKey], label: `${name} chat id`, onInput: (value) => { draft[chatKey] = value; } }));
  }

  function body() {
    return [
      crumb('Settings / Messaging', () => ctx.go('settings')),
      titleRow('Telegram & Bale bots'),
      botTile('Telegram', settings.telegramConfigured, settings.telegramBotToken,
        'telegramBotToken', 'telegramChatId', 'navy'),
      botTile('Bale', settings.baleConfigured, settings.baleBotToken,
        'baleBotToken', 'baleChatId', 'plum'),
      control('Save & test', 'Type clear in a token field to remove it. A blank field keeps the stored token.',
        btn('Save credentials', { icon: 'check', wide: true, onClick: async () => {
          const answer = await report(ctx, () => saveMessaging(draft), 'Messaging credentials stored');
          if (answer.ok) {
            Object.assign(settings, await getSettings());
            render(page, ...body());
          }
        } }),
        ...(channels.channels || []).map((channel) => btn(`Test ${channel.label || channel.id}`, {
          sm: true, variant: 'ghost', onClick: () => report(ctx,
            () => testChannel(channel.id || channel.label), `${channel.label || channel.id} test sent`),
        }))),
    ];
  }
  render(page, ...body());
  return page;
}

/* -------------------------------------------------------- AI provider keys */

async function providers(ctx) {
  const payload = await getProviders();
  const page = el('div', { class: 'b-stack' });

  function body() {
    const rows = payload.providers || [];
    return [
      crumb('Settings / AI', () => ctx.go('settings')),
      titleRow('AI provider keys'),
      hint(`${rows.filter((entry) => entry.hasKey).length} of ${rows.length} providers with keys. Keys never leave the phone; the API only returns a masked value.`),
      ...rows.map((provider, index) => tile({
        tone: ['violet', 'navy', 'plum', 'teal'][index % 4], wide: true, art: 'bc', pad: 'lg',
      },
        el('div', { class: 'b-row b-row--between' },
          el('strong', { class: 'b-tile__value b-tile__value--md', text: provider.name }),
          provider.active ? chip('active', { sm: true, active: true }) : null),
        hint(provider.keyless ? 'no key needed' : provider.hasKey
          ? `key ${provider.apiKey || 'stored'}` : 'no key'),
        provider.saved ? mono(`model ${provider.model || provider.defaultModel || '—'}`) : null,
        el('div', { class: 'b-row b-row--wrap', style: { marginTop: '12px' } },
          btn('Key', { sm: true, variant: 'ghost', onClick: () => openProvider(ctx, provider, reload) }),
          provider.active ? null : btn('Activate', { sm: true, onClick: () => report(ctx,
            () => activateProvider(provider.id), `${provider.name} is the active provider`).then(reload) }),
          provider.hasKey ? btn('Test', { sm: true, variant: 'quiet', onClick: () => report(ctx,
            () => testProvider(provider.id), 'The provider answered') }) : null,
          provider.saved ? btn('Remove', { sm: true, variant: 'quiet', onClick: () => report(ctx,
            () => removeProvider(provider.id), `${provider.name} key removed`).then(reload) }) : null))),
    ];
  }

  async function reload() {
    const next = await getProviders();
    payload.providers = next.providers || [];
    render(page, ...body());
  }

  render(page, ...body());
  return page;
}

/** Classic's provider dialog, drawn with Bento tiles. */
function openProvider(ctx, provider, reload) {
  const draft = {
    apiKey: '', model: provider.model || provider.defaultModel || '',
    baseUrl: provider.customBaseUrl || provider.baseUrl || '', makeActive: Boolean(provider.active),
  };
  const key = input({ type: 'password', label: 'API key', mono: true,
    placeholder: provider.keyless ? 'not needed for this provider' : 'paste the key — or type clear to remove it',
    onInput: (value) => { draft.apiKey = value; } });
  const model = input({ value: draft.model, label: 'Model', onInput: (value) => { draft.model = value; } });
  const baseUrl = input({ value: draft.baseUrl, label: 'Base URL', onInput: (value) => { draft.baseUrl = value; } });
  const activeRow = el('label', { class: 'b-row' }, toggle(draft.makeActive, (value) => { draft.makeActive = value; }),
    label('Make this the active provider'));
  const sheet = openSheet({
    eyebrow: 'Provider key', title: provider.name,
    body: el('div', { class: 'b-stack' },
      tile({ wide: true, pad: 'lg' },
        mono(provider.hasKey ? `stored key ${provider.apiKey}` : 'no key stored yet'),
        hint('A masked key is never sent back. Leave blank to keep what is stored.'),
        key, model, baseUrl, activeRow),
      btn('Test', { variant: 'ghost', wide: true, onClick: async () => {
        // Classic saves a newly typed key before testing (masked echoes are ignored).
        if (draft.apiKey && !draft.apiKey.includes('\u2022')) {
          const saved = await report(ctx, () => saveProvider({ ...draft, id: provider.id, makeActive: false }), 'Key stored');
          if (!saved.ok) return;
        }
        await report(ctx, () => testProvider(provider.id), 'The provider answered');
      } }),
      btn('Save key', { icon: 'check', wide: true, onClick: async () => {
        const saved = await report(ctx, () => saveProvider({ ...draft, id: provider.id }),
          `${provider.name} stored on the phone`);
        if (!saved.ok) return;
        ctx.closeSheet();
        await reload();
      } })),
  });
  return sheet;
}

/* ------------------------------------------------------------- AI skills */

async function skills(ctx) {
  const page = el('div', { class: 'b-stack' });
  let skillsList = [];

  async function reload() {
    const payload = await getSkills();
    skillsList = payload.skills || [];
    render(page, ...body());
  }

  function editor(skill = null) {
    const name = input({ value: skill?.name || '', label: 'Name', placeholder: 'Daily brief',
      onInput: () => {} });
    const tagline = input({ value: skill?.tagline || '', label: 'Tagline', placeholder: 'One line' });
    const prompt = textarea({ value: skill?.systemPrompt || '', label: 'Instructions' });
    openSheet({
      eyebrow: skill ? 'Edit skill' : 'New skill', title: skill?.name || 'Custom skill',
      body: el('div', { class: 'b-stack' },
        control('Skill', 'Saved on the phone and shared with the Classic dashboard.',
          label('Name'), name, label('Tagline'), tagline, label('Instructions'), prompt),
        btn('Save skill', { icon: 'check', wide: true, onClick: async () => {
          if (!name.value.trim() || !prompt.value.trim()) {
            ctx.toast('A name and a system prompt are required', { tone: 'error' });
            return;
          }
          const answer = await report(ctx, () => saveSkill({
            id: skill?.id, name: name.value.trim(), tagline: tagline.value.trim(),
            rune: skill?.rune || '𐰀', systemPrompt: prompt.value.trim(),
          }), 'Skill saved');
          if (!answer.ok) return;
          ctx.closeSheet();
          await reload();
        } })),
    });
  }

  function body() {
    return [
      crumb('Settings / AI', () => ctx.go('settings')),
      titleRow('Custom skills'),
      hint('Built-in skills and the ones you add. The same list powers the AI console.'),
      ...skillsList.map((skill, index) => tile({
        tone: ['violet', 'teal', 'navy', 'plum'][index % 4], wide: true, art: 'bc', pad: 'lg',
      },
        el('div', { class: 'b-row b-row--between' },
          el('strong', { class: 'b-tile__value b-tile__value--md', text: skill.name }),
          chip(skill.builtin ? 'Built-in' : 'Custom', { sm: true })),
        hint(skill.tagline || ''),
        skill.builtin ? null : el('div', { class: 'b-row b-row--wrap' },
          btn('Edit', { sm: true, variant: 'ghost', onClick: () => editor(skill) }),
          btn('Delete', { sm: true, variant: 'quiet', onClick: async () => {
            if (!window.confirm(`Delete skill “${skill.name}”?`)) return;
            const answer = await report(ctx, () => deleteSkill(skill.id), 'Skill deleted');
            if (answer.ok) await reload();
          } })))),
      btn('New skill', { icon: 'plus', wide: true, onClick: () => editor(null) }),
    ];
  }

  await reload();
  return page;
}

/* -------------------------------------------------- connection / desktop */

async function connection(ctx) {
  const [status, devices, info] = await Promise.all([
    getStatus().catch(() => ({})),
    getDevices().catch(() => ({ devices: [] })),
    getAppInfo().catch(() => null),
  ]);
  const page = el('div', { class: 'b-stack' });
  const hostname = input({ value: status.hostname || '', label: 'Local name', placeholder: 'yildirim' });

  function body() {
    return [
      crumb('Settings / Connection', () => ctx.go('settings')),
      titleRow('Desktop mode'),
      tile({ tone: 'violet', wide: true, art: 'ab', pad: 'lg' },
        label('Serving at'),
        el('span', { class: 'b-tile__value b-tile__value--md', text: status.url || location.origin }),
        hint(`${status.state || 'unknown'} · ${(devices.devices || []).length} paired · ${status.requestsServed || 0} requests`)),
      control('Local name & pairing', 'The pairing code is single-use. Revoking a device drops its token instantly.',
        hostname,
        btn('Save local name', { sm: true, variant: 'ghost', onClick: () => report(ctx,
          () => setHostname(hostname.value.trim()), 'Local name saved') }),
        btn('New pairing code', { sm: true, onClick: () => report(ctx,
          newPairingCode, 'New pairing code issued') }),
        btn('Stop the server', { sm: true, variant: 'quiet', onClick: () => report(ctx,
          stopServer, 'Server stopping') })),
      control('Paired browsers', 'Same revoke rules as the Classic server page.',
        ...(devices.devices || []).map((device) => el('div', { class: 'b-row b-row--between' },
          el('span', { text: device.name }),
          btn('Revoke', { sm: true, variant: 'quiet', onClick: () => report(ctx,
            () => revokeDevice(device.id), 'Device revoked') }))),
        (devices.devices || []).length ? btn('Revoke every device', { wide: true, variant: 'quiet',
          onClick: () => report(ctx, revokeAllDevices, 'All pairings revoked') }) : hint('No paired browsers.')),
      tile({ wide: true, pad: 'lg' }, label('App'),
        mono(info ? `${info.appName || 'Yildirim'} ${info.versionName || ''}` : 'Version unavailable')),
      btn('Open the full server page', { icon: 'device', wide: true, onClick: () => ctx.go('server') }),
    ];
  }
  render(page, ...body());
  return page;
}

/* --------------------------------------------------- hidden instruments */

export async function hiddenInstruments(ctx) {
  const pairs = await getPairs().catch(() => ({ pairs: [], hidden: [] }));
  let hidden = new Set(pairs.hidden || []);
  const page = el('div', { class: 'b-stack' });
  function body() {
    return [
      crumb('Settings / Preferences', () => ctx.go('settings')),
      titleRow('Hidden instruments'),
      hint(`${hidden.size} of ${(pairs.pairs || []).length} hidden. Hidden instruments stay tracked; they are only folded away in the lists.`),
      scrollRow(...(pairs.pairs || []).map((pair) => chip(pair, {
        active: hidden.has(pair), onClick: async () => {
          const next = hidden.has(pair) ? [...hidden].filter((entry) => entry !== pair) : [...hidden, pair];
          const answer = await report(ctx, () => saveSettings({ hiddenPairs: next }), `${next.length} instrument(s) hidden`);
          if (answer.ok) { hidden = new Set(next); render(page, ...body()); }
        },
      }))),
      btn('Show everything', { wide: true, variant: 'ghost', onClick: async () => {
        const answer = await report(ctx, () => saveSettings({ hiddenPairs: [] }), 'Every instrument is visible');
        if (answer.ok) { hidden = new Set(); render(page, ...body()); }
      } }),
    ];
  }
  render(page, ...body());
  return page;
}
