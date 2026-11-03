/**
 * Settings — theme, watchlist, messaging bots and the active AI provider.
 *
 * Every write goes through the phone's `SettingsStore`, so the app's own screens
 * re-render from the same DataStore change that this page triggered. Secrets are
 * one-way: the API returns masked values, a blank field keeps what is stored, and
 * the literal word `clear` removes it.
 */

import { api } from '../api.js';
import { language, setLanguage, t } from '../i18n.js';
import { createProviderPanel } from '../providers.js';
import {
  button, card, chip, el, field, fmt, icon, mono, pill, render, sectionLabel, state, toast,
} from '../ui.js';

export default async function settingsView(ctx, container, feature) {
  const off = [];

  let settings = null;
  let themes = [];
  let skins = [];
  let pairs = [];
  let channels = [];

  const languageRoot = el('div', { class: 'stack' });
  const themeRoot = el('div', { class: 'stack' });
  const watchlistRoot = el('div', { class: 'stack' });
  const messagingRoot = el('div', { class: 'stack' });
  const providerRoot = el('div', { class: 'stack' });
  const summaryRoot = el('div', { class: 'grid grid--3' });

  const paneSummaries = {};
  const panes = [];
  const skillsRoot = el('div', { class: 'stack' });
  const engineRoot = el('div', { class: 'stack' },
    el('p', { class: 'hint', text: 'Alerts are evaluated on incoming prices. There is no polling interval to tune.' }),
    button('Test phone sound', { icon: 'alert', variant: 'ghost', onClick: () => testChannel('Phone') }));
  const remoteRoot = el('div', { class: 'stack' },
    mono(ctx.status?.url || location.origin),
    button('Manage remote access', { variant: 'ghost', icon: 'device', onClick: () => { location.hash = '#/remote'; } }));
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
    el('div', { class: 'settings-group' }, pane('appearance', 'Appearance', 'sun', [languageRoot, themeRoot,
      el('details', {}, el('summary', { text: 'Watchlist & session details' }), watchlistRoot, summaryRoot)])),
    mono('ALERTS & MESSAGING'),
    el('div', { class: 'settings-group' }, pane('engine', 'Live alert engine', 'activity', engineRoot), pane('bots', 'Telegram & Bale bots', 'send', messagingRoot)),
    mono('AI'),
    el('div', { class: 'settings-group' }, pane('providers', 'AI provider keys', 'key', providerRoot), pane('skills', 'Custom skills', 'sparkles', skillsRoot)),
    mono('CONNECTION'),
    el('div', { class: 'settings-group' }, pane('remote', 'Remote access', 'device', remoteRoot))));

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
      skins = payload.skins || [];
      pairs = payload.pairs || [];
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
    paneSummaries.appearance.textContent = `${t(String(settings.themeMode || '—').toLowerCase().replace(/^./, (c) => c.toUpperCase()))} · ${language() === 'fa' ? 'فارسی' : 'English'}`;
    paneSummaries.engine.textContent = t('No polling interval');
    paneSummaries.bots.textContent = t([settings.telegramConfigured && 'Telegram', settings.baleConfigured && 'Bale'].filter(Boolean).join(' · ') || 'Not connected');
    paneSummaries.providers.textContent = t(`${Object.values(settings.providers || {}).filter((p) => p.hasKey).length} with keys`);
    paneSummaries.remote.textContent = t(ctx.status?.url || location.origin);
    renderSummary();
    renderLanguage();
    renderTheme();
    renderWatchlist();
    renderMessaging();
    renderProvider();
  }

  function renderSummary() {
    render(summaryRoot,
      cell('Theme', settings.themeMode || '—'),
      cell('Chart skin', settings.chartSkin || '—'),
      cell('Candles', `${settings.candleBull || '—'} / ${settings.candleBear || '—'}`),
      cell('Hidden instruments', fmt.number((settings.hiddenPairs || []).length)),
      cell('Drawing sets', fmt.number((settings.drawingKeys || []).length)),
      cell('Active provider', settings.activeProvider || '—'));
  }

  function cell(label, value) {
    return el('div', { class: 'stat' }, mono(label), el('span', { class: 'stat__value', style: { fontSize: '15px' }, text: String(value) }));
  }

  function renderLanguage() {
    render(languageRoot,
      sectionLabel('', 'Language'),
      el('div', { class: 'row row--wrap', role: 'group', 'aria-label': t('Language') },
        [['en', 'English'], ['fa', 'فارسی']].map(([id, label]) => chip(label, {
          active: language() === id,
          onClick: async () => {
            if (language() === id) return;
            await save({ language: id }, id === 'fa' ? 'Language set to Persian' : 'Language set to English');
          },
        }))),
      el('p', { class: 'hint hint--dim', text: 'The language is shared with the phone. Persian uses right-to-left layout and the bundled Vazirmatn font.' }));
  }

  function renderTheme() {
    render(themeRoot,
      el('div', { class: 'row row--wrap' }, themes.map((theme) => chip(theme.label, {
        active: theme.active,
        onClick: () => save({ themeMode: theme.id }, `Theme set to ${theme.label}`),
      }))),
      sectionLabel('', 'Chart skin'),
      el('div', { class: 'row row--wrap' }, skins.map((skin) => chip(skin.label, {
        active: skin.id === settings.chartSkin,
        onClick: () => save({ chartSkin: skin.id }, `Skin set to ${skin.label}`),
      }))),
      el('div', { class: 'hint hint--dim' },
        'The dashboard follows the phone: changing the theme here repaints the app too, and the colours below are the stored candle pair.'),
      el('div', { class: 'row row--wrap' },
        swatch('Bull', settings.candleBull),
        swatch('Bear', settings.candleBear),
        button('Open appearance', {
          variant: 'quiet',
          icon: 'chart',
          onClick: () => { location.hash = '#/markets'; },
        })));
  }

  function swatch(label, value) {
    return el('span', { class: 'row', style: { gap: '6px' } },
      el('span', { style: { width: '14px', height: '14px', borderRadius: '3px', background: value || 'transparent', border: '1px solid var(--line)' } }),
      mono(`${label} ${value || '—'}`));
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
      if (patch.language && setLanguage(settings.language)) ctx.bus.emit('language.changed', settings.language);
      paint();
      toast(message || result.message || 'Settings updated', { tone: 'ok' });
    } catch (error) {
      toast(error.message, { tone: 'error' });
    }
  }

  off.push(ctx.bus.on('settings.changed', (data) => {
    if (!data) return;
    settings = { ...settings, ...data };
    if (data.language) setLanguage(data.language);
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
