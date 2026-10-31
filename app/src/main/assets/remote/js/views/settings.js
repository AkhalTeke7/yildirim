/**
 * Settings — theme, watchlist, messaging bots and the active AI provider.
 *
 * Every write goes through the phone's `SettingsStore`, so the app's own screens
 * re-render from the same DataStore change that this page triggered. Secrets are
 * one-way: the API returns masked values, a blank field keeps what is stored, and
 * the literal word `clear` removes it.
 */

import { api } from '../api.js';
import {
  button, card, chip, el, field, fmt, mono, pill, render, sectionLabel, state, toast,
} from '../ui.js';

export default async function settingsView(ctx, container, feature) {
  const off = [];

  let settings = null;
  let themes = [];
  let skins = [];
  let pairs = [];
  let channels = [];

  const themeRoot = el('div', { class: 'stack' });
  const watchlistRoot = el('div', { class: 'stack' });
  const messagingRoot = el('div', { class: 'stack' });
  const providerRoot = el('div', { class: 'stack' });
  const summaryRoot = el('div', { class: 'grid grid--3' });

  render(container,
    header(feature),
    card({ title: 'This session', rune: '𐰠' }, summaryRoot),
    el('div', { class: 'grid grid--2' },
      card({ title: 'Theme', rune: '𐰠' }, themeRoot),
      card({ title: 'Watchlist', rune: '𐰠' }, watchlistRoot)),
    el('div', { class: 'grid grid--2' },
      card({ title: 'Telegram & Bale', rune: '𐰠' }, messagingRoot),
      card({ title: 'AI provider', rune: '𐰠' }, providerRoot)));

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
    renderSummary();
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
      sectionLabel('', 'Telegram'),
      el('div', { class: 'row row--wrap' },
        settings.telegramConfigured ? chip('configured', { tone: 'up' }) : chip('not configured', { tone: 'red' }),
        mono(`stored token ${settings.telegramBotToken || '—'}`)),
      field({
        label: 'Bot token',
        placeholder: settings.telegramConfigured ? 'leave blank to keep the stored token' : 'paste the bot token',
        onInput: (value) => { draft.telegramBotToken = value; },
      }),
      field({
        label: 'Chat id',
        value: draft.telegramChatId,
        onInput: (value) => { draft.telegramChatId = value; },
      }),
      sectionLabel('', 'Bale'),
      el('div', { class: 'row row--wrap' },
        settings.baleConfigured ? chip('configured', { tone: 'up' }) : chip('not configured', { tone: 'red' }),
        mono(`stored token ${settings.baleBotToken || '—'}`)),
      field({
        label: 'Bot token',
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

  function renderProvider() {
    const saved = Object.values(settings.providers || {});
    render(providerRoot,
      mono(`active · ${settings.activeProvider || '—'}`),
      el('div', { class: 'stack', style: { gap: '6px' } }, saved.length
        ? saved.map((provider) => el('div', { class: 'row row--wrap' },
          pill(provider.id),
          provider.hasKey ? chip('key stored', { tone: 'up' }) : chip('no key', { tone: 'red' }),
          mono(provider.model || 'default model'),
          el('span', { class: 'grow' }),
          provider.id === settings.activeProvider
            ? mono('active')
            : button('Activate', {
              variant: 'quiet',
              onClick: () => save({ activeProvider: provider.id }, `${provider.id} is now the active provider`),
            })))
        : el('div', { class: 'hint', text: 'No provider key is stored yet — the demo provider answers without one.' })),
      el('div', { class: 'row row--wrap' },
        button('Manage keys', { variant: 'ghost', icon: 'copy', onClick: () => { location.hash = '#/ai'; } }),
        mono('keys are never sent to a browser, only their masked form')));
  }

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

  await load();

  return () => off.forEach((dispose) => dispose());
}

function header(feature) {
  return el('div', { class: 'stack', style: { gap: '4px' } },
    sectionLabel(feature.rune || '𐰠', feature.title || 'Settings'),
    el('div', { class: 'row row--wrap' },
      el('span', { class: 'hint grow', text: feature.summary || '' }),
      pill(`mirrors ${feature.screen || 'SettingsScreen'}`)));
}
