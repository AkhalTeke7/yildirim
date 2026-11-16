/**
 * Settings — Bento's tiles, Classic's behaviour.
 *
 * Every control here calls the same /api/* endpoint with the same payload as
 * `js/views/settings.js` and `js/providers.js`. Secrets keep Classic's one-way
 * contract: the API returns a masked key, a blank field keeps the stored value,
 * and the literal word `clear` removes it. Failed calls show the phone's own
 * error instead of a success toast.
 */

import {
  report, getSettings, getChannels, testChannel, saveMessaging,
  getProviders, saveProvider, activateProvider, testProvider, removeProvider,
  getSkills, saveSkill, deleteSkill,
} from '../actions.js';
import { switchUi, UI_STYLES } from '../../ui-style.js';
import {
  applyBentoTheme, BENTO_THEMES, getBentoTheme, getCustomDraft, previewBentoCustom,
  saveBentoCustom, setBentoTheme,
} from '../theme.js';
import {
  btn, chip, circleBtn, crumb, el, eyebrow, hint, icon, input, label, mono, openSheet,
  render, scrollRow, select, textarea, tile, titleRow, toggle,
} from '../kit.js';

export default async function settingsView(ctx) {
  const sub = ctx.parts[0];
  if (sub === 'appearance') return appearance(ctx);
  if (sub === 'ai' || sub === 'providers') return providers(ctx);
  if (sub === 'engine') return engine(ctx);
  if (sub === 'bots') return bots(ctx);
  if (sub === 'skills') return skills(ctx);
  if (sub === 'remote' || sub === 'connection') { ctx.go('server'); return el('div'); }
  if (sub === 'hidden') return appearance(ctx);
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
    { id: 'appearance', title: 'Appearance', group: 'Preferences', tone: 'violet', icon: 'palette', wide: true,
      detail: `Browser theme · ${getBentoTheme()}` },
    { id: 'engine', title: 'Live alert engine', group: 'Alerts', tone: 'teal', icon: 'activity',
      detail: 'Every tick · no polling interval' },
    { id: 'bots', title: 'Telegram & Bale bots', group: 'Messaging', tone: 'navy', icon: 'send',
      detail: [settings.telegramConfigured && 'Telegram', settings.baleConfigured && 'Bale'].filter(Boolean).join(' · ') || 'Not connected' },
    { id: 'ai', title: 'AI provider keys', group: 'AI', tone: 'lime', icon: 'key',
      detail: `${keyed} with keys` },
    { id: 'skills', title: 'Custom skills', group: 'AI', tone: 'plum', icon: 'sparkles',
      detail: custom ? `${custom} custom` : 'None yet' },

  ];
  return el('div', { class: 'b-stack' },
    titleRow('Settings'),
    hint('Browser appearance and phone-backed services.'),
    ...index.map((entry) => tile({
      tone: entry.tone, wide: entry.wide, art: entry.wide ? 'ab' : 'bc', pad: 'lg',
      click: () => ctx.go(`settings/${entry.id}`),
    },
      el('div', { class: 'b-row b-row--between' }, label(entry.group),
        el('span', { class: 'b-settings-index__arrow', 'aria-hidden': 'true' }, icon('chevronRight', 18, { bare: true }))),
      el('div', { class: 'b-settings-index__body' },
        el('span', { class: 'b-settings-index__mark' }, icon(entry.icon, 24, { bare: true })),
        el('div', {}, el('strong', { class: 'b-tile__value b-tile__value--md', text: entry.title }), hint(entry.detail))))),
    tile({ wide: true, pad: 'lg' },
      label('Interface style'),
      el('div', { class: 'b-row b-row--wrap', style: { marginTop: '12px' } },
        ...UI_STYLES.map((style) => chip(style.label, {
          active: style.id === 'bento', onClick: () => switchUi(style.id),
        }))),
      hint('Browser appearance and phone-backed services.')));
}

/* ------------------------------------------------------------ appearance */

async function appearance(ctx) {
  const page = el('div', { class: 'b-stack' });
  let active = getBentoTheme();
  const draft = getCustomDraft();
  let background = draft.background;
  let filled = draft.filled;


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

  function colorField(name, value, setValue) {
    let picker;
    const field = input({ value, label: `${name} hex`, mono: true, badgeSize: 22, onInput: (next) => {
      setValue(next);
      if (/^#[0-9a-f]{6}$/i.test(next)) picker.value = next;
      if (/^#[0-9a-f]{6}$/i.test(background) && /^#[0-9a-f]{6}$/i.test(filled)) previewBentoCustom(background, filled);
    } });
    picker = el('input', { type: 'color', class: 'b-custom-color__picker',
      value: /^#[0-9a-f]{6}$/i.test(value) ? value : '#000000', 'aria-label': `Pick ${name.toLowerCase()} colour`,
      onInput: (event) => {
        setValue(event.target.value);
        field.value = event.target.value;
        if (/^#[0-9a-f]{6}$/i.test(background) && /^#[0-9a-f]{6}$/i.test(filled)) previewBentoCustom(background, filled);
      } });
    return el('div', { class: 'b-custom-color' }, field, picker);
  }

  function styleChoice(style) {
    const bento = style.id === 'bento';
    return tile({ selected: bento, pad: 'lg', class: `b-style-choice b-style-choice--${style.id}`,
      click: () => switchUi(style.id) },
      el('div', { class: 'b-ui-preview', 'aria-hidden': 'true' },
        el('span', { class: 'b-ui-preview__head' }),
        el('span', { class: 'b-ui-preview__chart' }, el('i'), el('i'), el('i'), el('i'), el('i')),
        el('span', { class: 'b-ui-preview__tiles' }, el('i'), el('i'), el('i'))),
      el('strong', { class: 'b-tile__value b-tile__value--md', text: style.label }),
      hint(bento ? 'Rounded tiles, bright actions and Bento marks.' : 'The original dossier, compact panels and chart.'));
  }

  function body() {
    return [
      crumb('Settings / Preferences', () => ctx.go('settings')),
      titleRow('Appearance'),
      label('Bento theme'),
      hint('Bento keeps five palettes of its own in this browser; switching one never recolours the other.'),
      el('div', { class: 'b-grid' }, ...BENTO_THEMES.map((theme) => themeTile({ ...theme, bg: theme.page }))),
      control('Custom Bento theme', 'Two colours run the whole Bento page, kept in this browser only.',
        el('div', { class: 'b-grid b-custom-colors' },
          colorField('Page', background, (value) => { background = value; }),
          colorField('Button', filled, (value) => { filled = value; })),
        btn('Apply custom Bento theme', { icon: 'check', wide: true, onClick: () => {
          if (!saveBentoCustom(background, filled)) { ctx.toast('Use two six-digit hex colours.', { tone: 'error' }); return; }
          active = 'custom'; applyBentoTheme('custom');
          ctx.applyTheme?.('custom'); render(page, ...body());
          ctx.toast('Custom theme applied — to Bento only', { tone: 'ok' });
        } })),
      label('Interface style'),
      el('div', { class: 'b-grid' }, ...UI_STYLES.map(styleChoice)),
    ];
  }

  render(page, ...body());
  return page;
}

/* ---------------------------------------------------------- alert engine */

async function engine(ctx) {
  const channels = await getChannels().catch(() => ({ channels: [] }));
  const list = channels.channels || [];
  return el('div', { class: 'b-stack b-settings-engine' },
    crumb('Settings / Alerts', () => ctx.go('settings')),
    titleRow('Live alert engine'),
    tile({ tone: 'lime', wide: true, art: 'abc', pad: 'lg' },
      label('Evaluation'), el('span', { class: 'b-tile__value', text: 'Every tick' }),
      hint('Alerts are evaluated on incoming prices. There is no polling interval to tune.')),
    control('Delivery channels', 'A test is a real delivery attempt through the configured bot; the phone alarm really rings.',
      el('div', { class: 'b-channel-list' }, ...list.map((channel) => el('div', { class: 'b-channel-row' },
        el('strong', { text: channel.label || channel.id }),
        chip(channel.configured ? 'configured' : 'not configured', { sm: true, active: Boolean(channel.configured) }),
        btn('Test', { sm: true, variant: 'violet', icon: 'send', ariaLabel: `Test ${channel.label || channel.id}`, onClick: () => report(ctx,
          () => testChannel(channel.id || channel.label), `${channel.label || channel.id} test sent`) })))),
      !list.length ? hint('No channels reported by the phone.') : null),
    hint('Delivery tests use your saved credentials.'));
}

/* ------------------------------------------------------------ bots */

async function bots(ctx) {
  const settings = await getSettings();
  const page = el('div', { class: 'b-stack' });
  const draft = {
    telegramBotToken: '', telegramChatId: settings.telegramChatId || '',
    baleBotToken: '', baleChatId: settings.baleChatId || '',
  };

  function botTile(name, configured, stored, tokenKey, chatKey, tone) {
    return tile({ tone, wide: true, pad: 'lg', class: 'b-bot-card b-form-card' },
      el('div', { class: 'b-row b-row--between' },
        label(name), chip(configured ? 'Configured' : 'Not configured', { sm: true, active: Boolean(configured) })),
      hint('Blank keeps the stored token. Type clear to remove it.'), label('Bot token'),
      input({ type: 'password', label: `${name} bot token`, placeholder: configured
        ? 'leave blank to keep the stored token · clear to remove' : 'paste the bot token',
      onInput: (value) => { draft[tokenKey] = value; } }),
      label('Chat ID'), input({ value: draft[chatKey], label: `${name} chat id`, onInput: (value) => { draft[chatKey] = value; } }),
      el('div', { class: 'b-form-actions' },
        btn(`Save ${name}`, { icon: 'check', onClick: async () => {
          const answer = await report(ctx, () => saveMessaging({ [tokenKey]: draft[tokenKey], [chatKey]: draft[chatKey] }), `${name} credentials stored`);
          if (answer.ok) { Object.assign(settings, await getSettings()); draft[tokenKey] = ''; render(page, ...body()); }
        } }),
        btn(`Test ${name}`, { variant: 'ghost', onClick: () => report(ctx, () => testChannel(name), `${name} test sent`) })));

  }

  function body() {
    return [
      crumb('Settings / Messaging', () => ctx.go('settings')),
      titleRow('Telegram & Bale bots'),
      botTile('Telegram', settings.telegramConfigured, settings.telegramBotToken,
        'telegramBotToken', 'telegramChatId', 'navy'),
      botTile('Bale', settings.baleConfigured, settings.baleBotToken,
        'baleBotToken', 'baleChatId', 'plum'),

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
export function openProvider(ctx, provider, reload) {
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
    body: el('div', { class: 'b-stack b-provider-form' },
      tile({ tone: 'navy', wide: true, pad: 'lg', class: 'b-form-intro' }, label('01 · connection'),
        hint(provider.hasKey ? 'A key is already saved. Blank keeps it; clear removes it.' : 'Connect this provider. Credentials stay on the phone.')),
      tile({ wide: true, pad: 'lg', class: 'b-form-card' }, label('Secret credential'), key),
      el('div', { class: 'b-grid b-form-grid' },
        tile({ pad: 'lg', class: 'b-form-card' }, label('Model'), model),
        tile({ pad: 'lg', class: 'b-form-card' }, label('Endpoint · HTTPS base URL'), baseUrl)),
      tile({ wide: true, pad: 'lg', class: 'b-form-card' }, activeRow),
      btn('Test', { variant: 'ghost', wide: true, onClick: async () => {
        // Classic saves a newly typed key before testing (masked echoes are ignored).
        if (!draft.apiKey.includes('\u2022')) {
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
        tile({ tone: 'teal', pad: 'lg', class: 'b-form-intro' }, label('Skill studio'), hint('Define its identity, then its instructions. Saved on the phone.')),
        el('div', { class: 'b-grid b-form-grid' },
          control('Name', 'How it appears in chat', name), control('Tagline', 'A short description', tagline)),
        control('Instructions', 'The system prompt sent with this skill’s conversations', prompt),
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
