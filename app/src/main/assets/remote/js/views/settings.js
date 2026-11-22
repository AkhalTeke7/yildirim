/**
 * Settings — theme, messaging bots and the active AI provider.
 *
 * Every write goes through the phone's `SettingsStore`, so the app's own screens
 * re-render from the same DataStore change that this page triggered. Secrets are
 * one-way: the API returns masked values, a blank field keeps what is stored, and
 * the literal word `clear` removes it.
 */

import { api } from '../api.js';
import { t } from '../i18n.js';
import { createProviderPanel } from '../providers.js';
import { applyCustomTheme, clearCustomTheme, deriveCustomTheme, isValidHex } from '../theme-custom.js';
import { createColorPicker } from '../color-picker.js';
import { getUiStyle, switchUi, UI_STYLES } from '../ui-style.js';
import {
  button, card, chip, el, field, fmt, icon, mono, pill, render, sectionLabel, state, toast,
} from '../ui.js';

export default async function settingsView(ctx, container, feature) {
  const off = [];

  let settings = null;
  let themes = [];
  let pairs = [];
  let channels = [];

  const themeRoot = el('div', { class: 'stack' });
  const watchlistRoot = el('div', { class: 'stack' });
  const messagingRoot = el('div', { class: 'stack' });
  const providerRoot = el('div', { class: 'stack' });
  const summaryRoot = el('div', { class: 'grid grid--3' });

  // The two colours a custom theme is built from. Seeded from the stored pair
  // (or the night preset for a fresh install); every edit previews live.
  const customDraft = { background: '#0a0a0a', filled: '#ffffff' };
  let lastPreset = 'night';
  const seedCustomDraft = () => {
    if (isValidHex(settings?.themeBackground)) customDraft.background = settings.themeBackground;
    if (isValidHex(settings?.themeFilled)) customDraft.filled = settings.themeFilled;
  };
  const paneSummaries = {};
  const panes = [];
  const skillsRoot = el('div', { class: 'stack' });
  const engineRoot = el('div', { class: 'stack' },
    el('p', { class: 'hint', text: 'Alerts are evaluated on incoming prices. There is no polling interval to tune.' }),
    button('Test phone sound', { icon: 'alert', variant: 'ghost', onClick: () => testChannel('Phone') }));
  const remoteRoot = el('div', { class: 'stack' },
    mono(ctx.status?.url || location.origin),
    button('Manage desktop mode', { variant: 'ghost', icon: 'device', onClick: () => { location.hash = '#/remote'; } }));
  function pane(id, title, glyph, content) {
    const summary = el('span', { class: 'settings-pane__subtitle', text: 'Loading…' });
    paneSummaries[id] = summary;
    const detail = el('details', { class: 'settings-pane', open: id === 'appearance' },
      el('summary', {}, el('span', { class: 'settings-pane__icon' }, icon(glyph, 22)),
        el('span', { class: 'settings-pane__copy' }, el('strong', { text: title }), summary),
        el('span', { class: 'settings-pane__chevron', text: '⌄' })),
      el('div', { class: 'settings-pane__body' }, content));
    detail.addEventListener('toggle', () => { if (detail.open) panes.forEach((other) => { if (other !== detail) other.open = false; }); });
    panes.push(detail);
    return detail;
  }
  render(container, el('div', { class: 'settings-dossier' },
    el('header', { class: 'settings-heading' }, sectionLabel('—', 'Preferences & keys'),
      el('h1', { text: 'Settings' }), el('p', { text: 'Tap a section to open it. Only one stays open at a time.' })),
    mono('PREFERENCES'),
    el('div', { class: 'settings-group' }, pane('appearance', 'Appearance', 'sun', [themeRoot])),
    mono('ALERTS & MESSAGING'),
    el('div', { class: 'settings-group' }, pane('engine', 'Live alert engine', 'activity', engineRoot), pane('bots', 'Telegram & Bale bots', 'send', messagingRoot)),
    mono('AI'),
    el('div', { class: 'settings-group' }, pane('providers', 'AI provider keys', 'key', providerRoot), pane('skills', 'Custom skills', 'sparkles', skillsRoot)),
    mono('CONNECTION'),
    el('div', { class: 'settings-group' }, pane('remote', 'Desktop mode', 'device', remoteRoot))));

  async function loadSkills() {
    try {
      const payload = await api.get('/api/ai/skills');
      const custom = (payload.skills || []).filter((skill) => !skill.builtin);
      paneSummaries.skills.textContent = t(custom.length ? `${custom.length} custom` : 'None yet');
      render(skillsRoot, custom.map((skill) => el('div', { class: 'row row--wrap' }, mono(skill.name),
        button('Delete', { variant: 'quiet', icon: 'trash', onClick: async () => {
          if (!window.confirm(`Delete skill “${skill.name}”?`)) return;
          try { await api.del(`/api/ai/skills/${encodeURIComponent(skill.id)}`); await loadSkills(); }
          catch (error) { toast(error.message, { tone: 'error' }); }
        } }))), button('Add custom skill', { icon: 'plus', variant: 'ghost', onClick: () => { location.hash = '#/ai?panel=skills'; } }));
    } catch (error) { paneSummaries.skills.textContent = t('Unavailable'); render(skillsRoot, state({ title: 'Could not load skills', text: error.message })); }
  }

  async function load() {
    render(themeRoot, state({ title: 'Loading settings', spin: true }));
    try {
      const payload = await api.get('/api/settings');
      settings = payload;
      themes = payload.themes || [];
      pairs = payload.pairs || [];
      lastPreset = String(payload.themeMode || 'night').toLowerCase();
      if (lastPreset === 'custom') lastPreset = 'night';
      await loadChannels();
      paint();
    } catch (error) {
      render(themeRoot, state({ title: 'Could not load settings', text: error.message, tone: 'error' }));
    }
  }

  /** The alert channels the phone can actually deliver on, with their state. */
  async function loadChannels() {
    try {
      const payload = await api.get('/api/alerts/channels');
      channels = payload.channels || [];
    } catch (error) {
      channels = [];
    }
  }

  function paint() {
    paneSummaries.appearance.textContent = t(String(settings.themeMode || '—').toLowerCase().replace(/^./, (c) => c.toUpperCase()));
    paneSummaries.engine.textContent = t('No polling interval');
    paneSummaries.bots.textContent = t([settings.telegramConfigured && 'Telegram', settings.baleConfigured && 'Bale'].filter(Boolean).join(' · ') || 'Not connected');
    paneSummaries.providers.textContent = t(`${Object.values(settings.providers || {}).filter((p) => p.hasKey).length} with keys`);
    paneSummaries.remote.textContent = t(ctx.status?.url || location.origin);
    renderSummary();
    renderTheme();
    renderWatchlist();
    renderMessaging();
    renderProvider();
  }

  function renderSummary() {
    render(summaryRoot,
      cell('Theme', settings.themeMode === 'custom'
        ? `Custom · ${customDraft.background} / ${customDraft.filled}`
        : settings.themeMode || '—'),
      cell('Hidden instruments', fmt.number((settings.hiddenPairs || []).length)),
      cell('Drawing sets', fmt.number((settings.drawingKeys || []).length)),
      cell('Active provider', settings.activeProvider || '—'));
  }

  function cell(label, value) {
    return el('div', { class: 'stat' }, mono(label), el('span', { class: 'stat__value', style: { fontSize: '15px' }, text: String(value) }));
  }

  function colorRow(label, hint, value, onInput) {
    const hex = el('input', { class: 'input input--mono color-hex', type: 'text', value: String(value || '').toUpperCase(), maxlength: 7, spellcheck: 'false', 'aria-label': `${label} hex` });
    const picker = createColorPicker({ value, label, variant: 'classic', onChange: (next) => { hex.value = next; onInput(next); } });
    hex.addEventListener('input', (event) => {
      const raw = String(event.target.value || '').trim();
      if (isValidHex(raw)) { picker.setValue(raw); onInput(raw); }
    });
    return el('div', { class: 'custom-theme-row' },
      el('span', { class: 'mono custom-theme-row__label', text: label }),
      el('span', { class: 'custom-theme-row__picks' }, picker.trigger, hex),
      el('span', { class: 'hint custom-theme-row__hint', text: hint }));
  }

  function renderTheme() {
    seedCustomDraft();
    const activeIsCustom = String(settings.themeMode || '').toLowerCase() === 'custom';
    const preview = () => applyCustomTheme(customDraft.background, customDraft.filled);
    const presetChips = themes.map((theme) => chip(theme.label, {
      active: !activeIsCustom && theme.active,
      onClick: () => { lastPreset = String(theme.id).toLowerCase(); save({ themeMode: theme.id }, `Theme set to ${theme.label}`); },
    }));
    if (activeIsCustom) presetChips.push(chip('Custom', { active: true, onClick: () => {} }));
    function styleChoice(style) {
      const active = style.id === getUiStyle();
      const bento = style.id === 'bento';
      return el('button', {
        type: 'button',
        class: 'settings-style-choice' + (active ? ' is-active' : '') + (bento ? ' settings-style-choice--bento' : ''),
        onClick: () => switchUi(style.id),
        'aria-pressed': String(active),
      },
        el('div', { class: 'settings-style-preview', 'aria-hidden': 'true' },
          el('div', { class: 'settings-style-preview__head' },
            el('i', { style: { width: '7px', height: '7px', borderRadius: '50%', background: bento ? 'var(--accent)' : '#c75151' } }),
            el('i', { style: { width: '38px', height: '5px', borderRadius: '99px', background: bento ? 'rgba(255,255,255,.55)' : 'rgba(255,255,255,.35)' } })),
          el('div', { class: 'settings-style-preview__body' },
            el('div', { class: 'settings-style-preview__main' },
              el('i', { style: { background: bento ? '#604344' : '#604344', borderRadius: '3px' } }),
              el('i', { style: { background: '#393336', borderRadius: '3px' } }),
              el('i', { style: { background: '#393336', borderRadius: '3px' } })),
            el('div', { class: 'settings-style-preview__side' },
              el('i', { style: { background: bento ? '#c9ff36' : '#604344', borderRadius: '7px' } }),
              el('i', { style: { background: '#393336', borderRadius: '3px' } })))),
        el('strong', { class: 'settings-style__label', text: style.label }),
        el('span', { class: 'settings-style__hint', text: style.hint }));
    }

    render(themeRoot,
      sectionLabel('', 'Theme'),
      el('div', { class: 'row row--wrap' }, ...presetChips),
      sectionLabel('', 'Custom theme'),
      el('p', { class: 'hint hint--dim', text: 'Two colours drive the whole page. Text, panels, lines and shadows derive from them automatically, and the label on a filled button always keeps strong contrast — it can never blend into the surface.' }),
      el('div', { class: 'stack', style: { gap: '10px' } },
        colorRow('Background', 'The page and its panels', customDraft.background, (value) => { customDraft.background = value; preview(); }),
        colorRow('Buttons', 'Filled chips, buttons and the main call to action', customDraft.filled, (value) => { customDraft.filled = value; preview(); })),
      el('div', { class: 'row row--wrap' },
        button(activeIsCustom ? 'Update custom theme' : 'Apply custom theme', {
          icon: 'check',
          onClick: () => save({
            themeMode: 'custom',
            themeBackground: customDraft.background,
            themeFilled: customDraft.filled,
          }, 'Custom theme applied — everywhere, both apps'),
        }),
        button('Back to ' + String(lastPreset).charAt(0).toUpperCase() + String(lastPreset).slice(1), {
          variant: 'quiet',
          onClick: () => save({ themeMode: lastPreset }, `Back to ${lastPreset}`),
        })),
      sectionLabel('', 'Interface style'),
      el('p', { class: 'hint hint--dim', text: 'Switch how this dashboard looks. Each style keeps its own theme, so changing one never recolours the other.' }),
      el('div', { class: 'row row--wrap', style: { gap: '12px' } }, ...UI_STYLES.map(styleChoice)));
  }

  function renderWatchlist() {
    const hidden = new Set(settings.hiddenPairs || []);
    render(watchlistRoot,
      mono(`${hidden.size} of ${pairs.length} hidden`),
      el('div', { class: 'row row--wrap' }, pairs.map((pair) => chip(pair, {
        active: hidden.has(pair),
        onClick: () => {
          const next = hidden.has(pair)
            ? [...hidden].filter((entry) => entry !== pair)
            : [...hidden, pair];
          save({ hiddenPairs: next }, `${next.length} instrument(s) hidden`);
        },
      }))),
      el('div', { class: 'row row--wrap' },
        button('Show everything', {
          variant: 'quiet',
          disabled: hidden.size === 0,
          onClick: () => save({ hiddenPairs: [] }, 'Every instrument is visible'),
        }),
        el('span', { class: 'hint hint--dim' }, 'Hidden instruments stay tracked; they are only folded away in the lists.')));
  }

  function renderMessaging() {
    const draft = {
      telegramBotToken: '',
      telegramChatId: settings.telegramChatId || '',
      baleBotToken: '',
      baleChatId: settings.baleChatId || '',
    };
    render(messagingRoot,
      el('h3', { class: 'bot-provider-title', text: t('Telegram') }),
      el('div', { class: 'row row--wrap' },
        settings.telegramConfigured ? chip('configured', { tone: 'up' }) : chip('not configured', { tone: 'red' }),
        mono(`stored token ${settings.telegramBotToken || '—'}`)),
      field({
        label: 'Bot token',
        type: 'password',
        placeholder: settings.telegramConfigured ? 'leave blank to keep the stored token' : 'paste the bot token',
        onInput: (value) => { draft.telegramBotToken = value; },
      }),
      field({
        label: 'Chat id',
        value: draft.telegramChatId,
        onInput: (value) => { draft.telegramChatId = value; },
      }),
      el('h3', { class: 'bot-provider-title', text: t('Bale') }),
      el('div', { class: 'row row--wrap' },
        settings.baleConfigured ? chip('configured', { tone: 'up' }) : chip('not configured', { tone: 'red' }),
        mono(`stored token ${settings.baleBotToken || '—'}`)),
      field({
        label: 'Bot token',
        type: 'password',
        placeholder: settings.baleConfigured ? 'leave blank to keep the stored token' : 'paste the bot token',
        onInput: (value) => { draft.baleBotToken = value; },
      }),
      field({
        label: 'Chat id',
        value: draft.baleChatId,
        onInput: (value) => { draft.baleChatId = value; },
      }),
      el('div', { class: 'row row--wrap' },
        button('Save credentials', {
          icon: 'check',
          onClick: async (event) => {
            event.currentTarget.disabled = true;
            try {
              const result = await api.put('/api/settings/messaging', draft);
              toast(result.message || 'Messaging credentials stored', { tone: 'ok' });
              await load();
            } catch (error) {
              toast(error.message, { tone: 'error' });
            } finally {
              event.currentTarget.disabled = false;
            }
          },
        }),
        channels.map((channel) => button(
          channel.id === 'Phone' ? 'Ring the phone' : `Test ${channel.label}`,
          {
            variant: channel.id === 'Phone' ? 'quiet' : 'ghost',
            icon: channel.id === 'Phone' ? 'alert' : 'send',
            onClick: () => testChannel(channel.id),
          },
        ))),
      channels.length
        ? el('div', { class: 'row row--wrap' }, channels.map((channel) =>
          chip(channel.label, { tone: channel.configured ? 'up' : 'red' })))
        : null,
      el('div', { class: 'hint hint--dim' },
        'Type clear in a token field to remove it. A test is a real delivery attempt through the configured bot, and the phone alarm really rings.'));
  }

  async function testChannel(channel) {
    try {
      const result = await api.post('/api/settings/messaging/test', { channel });
      toast(result.message || `${channel} test sent`, { tone: 'ok' });
    } catch (error) {
      toast(error.message, { tone: 'error', title: `${channel} test failed` });
    }
  }

  const providerPanel = createProviderPanel(providerRoot, (payload) => {
    const all = payload.providers || [];
    const keyed = all.filter((provider) => !provider.keyless);
    paneSummaries.providers.textContent = t(`${keyed.filter((provider) => provider.hasKey).length} of ${keyed.length} with keys`);
  });
  function renderProvider() { providerPanel.reload(); }

  async function save(patch, message) {
    try {
      const result = await api.put('/api/settings', patch);
      settings = result.settings || settings;
      paint();
      toast(message || result.message || 'Settings updated', { tone: 'ok' });
    } catch (error) {
      toast(error.message, { tone: 'error' });
    }
  }

  off.push(ctx.bus.on('settings.changed', (data) => {
    if (!data) return;
    settings = { ...settings, ...data };
    paint();
  }));

  await Promise.all([load(), loadSkills()]);

  return () => { providerPanel.destroy(); off.forEach((dispose) => dispose()); };
}

function header(feature) {
  return el('div', { class: 'stack', style: { gap: '4px' } },
    sectionLabel(feature.rune || '𐰠', feature.title || 'Settings'),
    el('div', { class: 'row row--wrap' },
      el('span', { class: 'hint grow', text: feature.summary || '' }),
      pill(`mirrors ${feature.screen || 'SettingsScreen'}`)));
}
