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
  btn, chip, circleBtn, crumb, el, eyebrow, hint, icon, input, label, mono, openSheet,
  render, scrollRow, select, textarea, tile, titleRow, toggle, motif,
} from '../kit.js';

export default async function settingsView(ctx) {
  const sub = ctx.parts[0];
  if (sub === 'appearance') return appearance(ctx);
  if (sub === 'ai' || sub === 'providers') return providers(ctx, ctx.parts[1] === 'custom' ? 'custom' : null);
  if (sub === 'engine') return engine(ctx);
  if (sub === 'bots') return bots(ctx);
  if (sub === 'skills') return skills(ctx);
  if (sub === 'remote' || sub === 'connection') { ctx.go('server'); return el('div'); }
  if (sub === 'hidden') return appearance(ctx);
  // On the web the settings index is the same on every screen: a directory of
  // tiles you tap into, exactly like the phone. Desktop CSS scales the tiles
  // up (bento-desktop.css), so the page reads as "mobile settings, bigger".
  return overview(ctx);
}

/** A Bento tile with a real, labelled control inside it. */
function control(title, caption, ...children) {
  return tile({ wide: true, pad: 'lg' }, label(title), caption ? hint(caption) : null, ...children);
}

/* ------------------------------------------------------------- the index */

/* Pick different drawings from the existing botanical/weather artwork on each
   visit. Their original SVG viewBox is contained in the safe area of a card. */
function settingsArtworks(count) {
  const pool = Array.from({ length: 24 }, (_, i) => i + 1);
  for (let i = pool.length - 1; i > 0; i -= 1) {
    const j = Math.floor(Math.random() * (i + 1));
    [pool[i], pool[j]] = [pool[j], pool[i]];
  }
  return pool.slice(0, count).map((number) => {
    const artwork = motif(`leaf-${String(number).padStart(2, '0')}`);
    artwork.classList.add('b-settings-index__art');
    // The generic card motif intentionally crops and rotates. Settings uses a
    // restrained, complete drawing instead, fitted by its own CSS.
    artwork.removeAttribute('style');
    artwork.querySelector('svg')?.removeAttribute('style');
    return artwork;
  });
}

async function overview(ctx) {
  const settings = await getSettings();
  const [providers, skills] = await Promise.all([
    getProviders().catch(() => null),
    getSkills().catch(() => null),
  ]);
  const keyed = providers ? (providers.providers || []).filter((entry) => entry.hasKey).length : null;
  const custom = skills ? (skills.skills || []).filter((entry) => !entry.builtin).length : null;
  const bots = [settings.telegramConfigured, settings.baleConfigured].filter(Boolean).length;
  const index = [
    { id: 'appearance', title: 'Appearance', value: BENTO_THEMES.find((theme) => theme.id === getBentoTheme())?.label || 'Custom', tone: 'violet', icon: 'sliders' },
    { id: 'engine', title: 'Alert engine', value: 'Every tick', tone: 'teal', icon: 'activity' },
    { id: 'bots', title: 'Bots', value: `${bots} linked`, tone: 'navy', icon: 'send' },
    { id: 'ai', title: 'AI providers', value: keyed === null ? 'Unavailable' : `${keyed} with keys`, tone: 'lime', icon: 'key' },
    { id: 'skills', title: 'Custom skills', value: custom === null ? 'Unavailable' : `${custom} saved`, tone: 'plum', icon: 'sparkles', wide: true },
  ];
  const artworks = settingsArtworks(index.length);
  return el('div', { class: 'b-stack b-settings-overview' },
    titleRow('Settings'),
    hint('Manage your workspace and phone-backed services.'),
    el('div', { class: 'b-settings-index' }, ...index.map((entry, index) => tile({
      tone: entry.tone, wide: entry.wide, pad: 'lg',
      class: 'b-settings-index__card', attrs: { 'data-settings-section': entry.id }, click: () => ctx.go(`settings/${entry.id}`),
    },
      artworks[index],
      el('div', { class: 'b-settings-index__top' },
        icon(entry.icon, 40), mono(String(index + 1).padStart(2, '0'))),
      el('div', { class: 'b-settings-index__copy' },
        label(entry.title), el('strong', { class: 'b-settings-index__value', text: entry.value }),
        el('span', { class: 'b-settings-index__link' }, 'View details ', icon('chevronRight', 15, { bare: true })))))));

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
      if (/^#[0-9a-f]{6}$/i.test(next)) picker.setValue(next);
      if (/^#[0-9a-f]{6}$/i.test(background) && /^#[0-9a-f]{6}$/i.test(filled)) previewBentoCustom(background, filled);
    } });
    picker = createColorPicker({ value, label: name, variant: 'bento', onChange: (next) => {
      setValue(next);
      field.value = next;
      if (/^#[0-9a-f]{6}$/i.test(background) && /^#[0-9a-f]{6}$/i.test(filled)) previewBentoCustom(background, filled);
    } });
    field.appendChild(picker.trigger);
    return el('div', { class: 'b-custom-color' }, field);
  }

  function body() {
    return [
      crumb('Settings / Preferences', () => ctx.go('settings')),
      titleRow('Appearance'),
      label('Bento theme'),
      hint('Bento keeps five palettes of its own in this browser; switching one never recolours the other.'),
      el('div', { class: 'b-grid' }, ...BENTO_THEMES.map((theme) => themeTile({ ...theme, bg: theme.page }))),
      control('Custom Bento theme', '',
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
      createStyleChoices(),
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
        label(name), chip(configured ? 'Configured' : 'no key · not configured', { sm: true, active: Boolean(configured) })),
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

/**
 * Every provider owns a *list* of named credentials. The provider tile answers
 * "how many keys"; the key page answers "which ones", with the names the user
 * gave them, and the editor writes exactly one of those keys.
 */
async function providers(ctx, focusedProviderId = null) {
  const payload = await getProviders();
  const page = el('div', { class: 'b-stack' });

  function body() {
    const allRows = payload.providers || [];
    const ready = (entry) => entry.keyless || entry.hasKey;
    const readyRows = allRows.filter(ready);
    const rows = focusedProviderId ? allRows.filter((entry) => entry.id === focusedProviderId) : allRows;
    const artworks = settingsArtworks(rows.length);
    const keyTotal = allRows.reduce((sum, entry) => sum + (entry.keys || []).length, 0);
    return [
      crumb('Settings / AI', () => ctx.go('settings')),
      titleRow(focusedProviderId === 'custom' ? 'Custom API endpoint' : 'AI providers'),
      focusedProviderId ? btn('All AI providers', { sm: true, variant: 'ghost', icon: 'chevronLeft', onClick: () => ctx.go('settings/ai') })
        : hint(`${readyRows.length} of ${allRows.length} providers are ready · ${keyTotal === 1 ? '1 key stored' : `${keyTotal} keys stored`}. Each key keeps its own name, model and endpoint; one of them is live in chat.`),
      ...rows.map((provider, index) => tile({
        tone: ['violet', 'navy', 'plum', 'teal'][index % 4], wide: true, pad: 'lg', class: 'b-provider-card',
      },
        artworks[index],
        el('div', { class: 'b-provider-card__head' },
          el('span', { class: 'b-provider-card__mark', 'aria-hidden': 'true', text: provider.name.slice(0, 1).toUpperCase() }),
          el('div', { class: 'b-provider-card__identity' },
            el('strong', { class: 'b-provider-card__name', text: provider.name }),
            el('span', { class: 'b-provider-card__status', text: provider.keyless ? 'No key needed' : keySummary(provider) })),
          provider.active ? chip('active', { sm: true, active: true }) : null),
        el('p', { class: 'b-provider-card__description', text: provider.hint || 'Connect a provider to your workspace' }),
        el('div', { class: 'b-provider-card__footer' },
          el('span', { class: 'b-provider-card__model', text: provider.model || provider.defaultModel || 'Choose a model' }),
          el('div', { class: 'b-row b-row--wrap' },
            provider.keyless ? null : btn(provider.hasKey ? `Keys · ${(provider.keys || []).length}` : 'Add a key', {
              sm: true, variant: 'ghost', onClick: () => openKeys(ctx, provider.id, reload),
            }),
            provider.active || !ready(provider) ? null : btn('Activate', { sm: true, onClick: () => report(ctx,
              () => activateProvider(provider.id), `${provider.name} is the active provider`).then(reload) }),
            provider.hasKey ? btn('Test', { sm: true, variant: 'ghost', onClick: () => report(ctx,
              () => testProvider(provider.id), 'The provider answered') }) : null,
            provider.saved ? btn('Remove all', { sm: true, variant: 'ghost', onClick: () => report(ctx,
              () => removeProvider(provider.id), `${provider.name} keys removed`).then(reload) }) : null)))),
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

/**
 * The key page: the provider's credentials under their own names, each one
 * usable, editable and removable on its own. It repaints itself after every
 * change, so saving a key lands back here with the new name in the list.
 */
export async function openKeys(ctx, providerId, reload) {
  let provider = await providerById(ctx, providerId);
  if (!provider) return null;
  const list = el('div', { class: 'b-provider-keys' });
  const sheet = openSheet({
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
      el('p', { class: 'b-provider-dialog__intro-copy', text: keys.length
        ? 'One of these credentials answers in chat. Each keeps its own model and endpoint.'
        : 'No keys yet. Add one and it becomes that provider’s first credential.' }),
      ...keys.map((key) => el('div', { class: `b-provider-key${key.active ? ' is-active' : ''}` },
        el('div', { class: 'b-provider-key__identity' },
          el('strong', { class: 'b-provider-key__name', text: key.name }),
          el('span', { class: 'b-provider-key__meta', text: [key.apiKey || 'key hidden', key.model || provider.defaultModel].filter(Boolean).join(' · ') })),
        el('div', { class: 'b-provider-key__actions' },
          key.active ? chip('in use', { sm: true, active: true }) : btn('Use', { sm: true, onClick: async () => {
            const done = await report(ctx, () => activateKey(key.id), `${key.name} is live in chat`);
            if (done.ok) await refresh();
          } }),
          btn('Rename', { sm: true, variant: 'ghost', onClick: () => openKeyEditor(ctx, provider, key, refresh) }),
          btn('Remove', { sm: true, variant: 'ghost', onClick: async () => {
            const done = await report(ctx, () => removeKey(key.id), `${key.name} removed`);
            if (done.ok) await refresh();
          } })))),
      btn('Add a key', { icon: 'plus', wide: true, onClick: () => openKeyEditor(ctx, provider, null, refresh) }));
  };

  paint();
  return sheet;
}

/**
 * One credential, by its name. Saving closes this sheet and leaves the key page
 * open and repainted — the added key shows up where the list is.
 */
export function openKeyEditor(ctx, provider, key, onSaved, reload) {
  const draft = {
    name: key?.name || '',
    apiKey: '',
    model: key?.model || provider.defaultModel || '',
    baseUrl: key?.baseUrl || provider.baseUrl || '',
    makeActive: key ? Boolean(key.active) : !(provider.keys || []).length,
  };
  const fieldControl = (title, value, placeholder, onInput, type = 'text') => {
    const control = el('input', { class: 'b-provider-dialog__input', type, value,
      placeholder, 'aria-label': title, autocomplete: type === 'password' ? 'off' : null });
    control.value = value;
    control.addEventListener('input', () => onInput(control.value));
    return control;
  };
  const name = fieldControl('Key name', draft.name, `e.g. ${provider.name} 2`, (value) => { draft.name = value; });
  const keyInput = fieldControl('API key', '', key?.hasKey ? `Stored key ${key.apiKey || '••••••'}` : 'Paste API key or type clear to remove', (value) => { draft.apiKey = value; }, 'password');
  const model = fieldControl('Model', draft.model, 'Model identifier', (value) => { draft.model = value; });
  const baseUrl = fieldControl(provider.requiresBaseUrl ? 'Custom API endpoint · Base URL' : 'Endpoint · HTTPS base URL',
    draft.baseUrl, 'https://…/v1', (value) => { draft.baseUrl = value; });
  const row = (title, control, copy) => el('label', { class: 'b-provider-dialog__field' },
    el('span', { class: 'b-provider-dialog__label', text: title }), control,
    copy ? el('span', { class: 'b-provider-dialog__hint', text: copy }) : null);
  const payload = () => ({
    id: provider.id, keyId: key?.id, newKey: key ? false : true,
    name: draft.name, apiKey: draft.apiKey, model: draft.model, baseUrl: draft.baseUrl,
    makeActive: draft.makeActive,
  });
  const sheet = openSheet({
    // Stacked over the key page: saving closes this editor and the list is
    // still there, repainted — that is the "close, then look at the list" step.
    stack: true,
    eyebrow: key ? 'AI provider · edit key' : 'AI provider · new key',
    title: key ? key.name : `${provider.name} — new key`,
    body: el('div', { class: 'b-provider-dialog' },
      el('div', { class: 'b-provider-dialog__intro' },
        el('span', { class: 'b-provider-dialog__icon' }, icon('key', 20, { bare: true })),
        el('div', {}, el('strong', { text: key?.hasKey ? 'Key saved on your phone' : 'Connect your account' }),
          el('p', { text: key?.hasKey ? 'Leave the key blank to keep it, or type clear to remove it.' : 'Your credential stays on your phone and is sent to the selected endpoint.' }))),
      row('Name', name, 'This is how the key is listed. Two OpenAI keys need two names.'),
      row('API key', keyInput, key?.hasKey ? `Stored key ${key.apiKey || '••••••'}` : 'Your key is never shown again.'),
      row('Model', model, 'Enter the exact model ID supported by this provider.'),
      provider.freeModel ? btn(provider.freeLabel || 'Use free model router', { variant: 'quiet', icon: 'sparkles', bareIcon: true, onClick: () => {
        draft.model = provider.freeModel; model.value = draft.model;
        draft.baseUrl = provider.baseUrl; baseUrl.value = draft.baseUrl;
      } }) : null,
      el('p', { class: 'b-provider-dialog__notice', text: provider.freeNote || 'Free access depends on your account and provider pricing; check before use.' }),
      row('Endpoint', baseUrl, 'Use an HTTPS endpoint you trust.'),
      el('label', { class: 'b-provider-dialog__active' }, toggle(draft.makeActive, (value) => { draft.makeActive = value; }),
        el('span', { text: 'Use this key in chat' })),
      el('div', { class: 'b-provider-dialog__actions' },
        btn('Test', { variant: 'ghost', onClick: async () => {
          // A new key has nothing stored to test, so it is saved first.
          if (!key && draft.apiKey && !draft.apiKey.includes('\u2022')) {
            const stored = await report(ctx, () => saveProvider({ ...payload(), makeActive: false }), 'Key stored');
            if (!stored.ok) return;
          }
          await report(ctx, () => testProvider(key?.id || provider.id), 'The provider answered');
        } }),
        btn('Save key', { icon: 'check', bareIcon: true, onClick: async () => {
          const saved = await report(ctx, () => saveProvider(payload()), `${draft.name || provider.name} stored on the phone`);
          if (!saved.ok) return;
          // `openSheet`'s return value is the handle; the internal sheet is
          // what `closeSheet` knows, so close through the handle.
          sheet.close();
          if (onSaved) await onSaved();
          else await reload?.();
        } }))),
  });
  sheet.panel.classList.add('b-provider-sheet');
  return sheet;
}

/** Classic's provider dialog, drawn with Bento tiles — now one key at a time. */
export function openProvider(ctx, provider, reload, keyId) {
  const keys = provider.keys || [];
  const key = keyId ? keys.find((entry) => entry.id === keyId) : keys[0] || null;
  return openKeyEditor(ctx, provider, key, null, reload);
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
