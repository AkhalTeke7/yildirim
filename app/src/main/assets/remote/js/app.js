/**
 * Yildirim Remote Access — application shell.
 *
 * The phone serves this file from `assets/remote/` over Ktor + CIO on the local
 * network. Everything here is plain ES modules: no framework, no build step, no
 * CDN. The shell does five things — prove the session, load the feature registry,
 * build the navigation from it, mount one view at a time, and hold the WebSocket
 * that keeps every view in step with the phone.
 *
 * Nothing is invented here: the navigation, the summaries and the capability list
 * all come from `GET /api/features`, which is generated from the Kotlin registry
 * `RemoteFeatures.kt`. A feature group with no view module renders its registry
 * entry instead, so the dashboard can never advertise an endpoint that does not
 * exist.
 */

import * as bus from './bus.js';
import { api, logoutDevice, pairDevice, session } from './api.js';
import { createSocket } from './socket.js';
import { createRouter, takePairingCode } from './router.js';
import {
  button, chip, el, field, icon, installToasts, mono, pill, pulse, render, sectionLabel, state, table, toast,
} from './ui.js';

/** View modules, lazy-loaded one page at a time. */
const VIEWS = {
  markets: () => import('./views/markets.js'),
  alerts: () => import('./views/alerts.js'),
  journal: () => import('./views/journal.js'),
  analysis: () => import('./views/analysis.js'),
  news: () => import('./views/news.js'),
  sessions: () => import('./views/sessions.js'),
  checklist: () => import('./views/checklist.js'),
  ai: () => import('./views/ai.js'),
  indicators: () => import('./views/indicators.js'),
  settings: () => import('./views/settings.js'),
  remote: () => import('./views/server.js'),
};

const root = document.getElementById('root');
const socket = createSocket();
const ctx = { bus, session, socket, features: [], status: null };

let features = [];
let mainEl = null;
let navEl = null;
let liveEl = null;
let liveLabel = null;
let liveState = 'idle';
let router = null;
let pendingPairCode = '';

installToasts();
pendingPairCode = takePairingCode();
boot();

// ---------------------------------------------------------------------- boot

async function boot() {
  render(root, el('div', { class: 'gate' },
    el('div', { class: 'gate__card' },
      sectionLabel('𐰘', 'Yildirim · remote access'),
      el('div', { class: 'row', style: { gap: '10px', justifyContent: 'center', padding: '16px 0' } },
        pulse('live'), mono('talking to the phone')))));

  let status;
  try {
    status = await api.get('/api/status');
  } catch (error) {
    render(root, unreachable(error));
    return;
  }
  ctx.status = status;

  if (!status.paired) {
    render(root, pairingGate(status));
    return;
  }

  try {
    const payload = await api.get('/api/features');
    features = payload.features || [];
  } catch (error) {
    render(root, unreachable(error));
    return;
  }
  ctx.features = features;

  mountShell(status);
  startRouter();
  socket.connect();
  applyTheme();
}

function unreachable(error) {
  return el('div', { class: 'gate' },
    el('div', { class: 'gate__card' },
      sectionLabel('𐰘', 'Yildirim · remote access'),
      el('h1', { class: 'display', style: { margin: '12px 0' }, text: 'The phone is not answering' }),
      el('p', { class: 'hint', text: error?.message || 'No response from the local server.' }),
      el('div', { class: 'stack', style: { gap: '6px', padding: '12px 0' } },
        mono('Check on the phone:'),
        el('span', { class: 'hint', text: '· Settings → Remote access shows Serving and the address' }),
        el('span', { class: 'hint', text: '· The browser must be on the same Wi‑Fi or hotspot' }),
        el('span', { class: 'hint', text: '· The address in the bar must be the phone’s IP, not localhost' })),
      button('Try again', { icon: 'refresh', onClick: boot })));
}

// -------------------------------------------------------------- pairing gate

function pairingGate(status) {
  const draft = { code: pendingPairCode, name: defaultDeviceName() };
  pendingPairCode = '';
  const errorLine = el('div');
  const errorBox = el('div', { class: 'row row--wrap', style: { display: 'none' } }, errorLine);

  const codeField = field({
    label: 'Pairing code',
    value: draft.code,
    placeholder: '6 digits from the phone',
    onInput: (value) => { draft.code = value; },
  });
  codeField.input.setAttribute('inputmode', 'numeric');
  codeField.input.setAttribute('autocomplete', 'one-time-code');

  const nameField = field({
    label: 'This device',
    value: draft.name,
    placeholder: 'Studio desktop',
    onInput: (value) => { draft.name = value; },
  });

  async function attempt() {
    const code = draft.code.trim();
    if (!/^\d{6}$/.test(code)) {
      showGateError('The code is six digits — find it under Settings → Remote access on the phone.');
      return;
    }
    try {
      const result = await pairDevice(code, draft.name.trim());
      toast(`Paired as ${result.device?.name || draft.name || 'this browser'}`, { tone: 'ok' });
      await boot();
    } catch (error) {
      showGateError(error.message || 'Pairing was refused.');
    }
  }

  function showGateError(message) {
    render(errorLine, el('div', { class: 'hint', style: { color: 'var(--red)' }, text: message }));
    errorBox.style.display = '';
  }

  return el('div', { class: 'gate' },
    el('div', { class: 'gate__card' },
      sectionLabel('𐰘', 'Yildirim · remote access'),
      el('h1', { class: 'display', style: { margin: '14px 0 6px' }, text: 'Pair this browser' }),
      el('p', { class: 'hint', text: status.pairingHint || 'Open Settings → Remote access on the phone, tap “New pairing code”, and type the six digits here. The code is single-use and expires in five minutes.' }),
      status.url ? el('div', { class: 'row row--wrap', style: { padding: '10px 0' } }, pill(status.url)) : null,
      el('div', { class: 'stack', style: { gap: '12px', padding: '6px 0 12px' } }, codeField, nameField),
      errorBox,
      el('div', { class: 'row row--wrap' },
        button('Pair', { icon: 'check', onClick: attempt }),
        mono(`${status.devices ?? 0} device(s) already paired · max ${status.maxDevices || 24}`)),
      el('div', { class: 'hint hint--dim', style: { padding: '12px 0 0' } },
        'Pairing hands this browser a 256-bit token, stored in this browser only and kept on the phone as a SHA‑256 hash. Five wrong attempts burn the code; revoking the device on the phone drops it instantly.')));
}

function defaultDeviceName() {
  const platform = navigator.userAgentData?.platform || navigator.platform || '';
  return `${platform || 'Browser'} · ${location.hostname}`.slice(0, 48);
}

// --------------------------------------------------------------------- shell

function mountShell(status) {
  navEl = el('nav', { class: 'nav' });
  mainEl = el('main', { class: 'main' });
  liveLabel = mono('connecting');
  liveEl = el('div', { class: 'row', style: { gap: '8px' } }, pulse('idle'), liveLabel);

  const brandSub = el('span', { class: 'brand__sub', text: status.url || location.origin });
  const brand = el('div', { class: 'brand' },
    el('img', { class: 'brand__logo', src: '/images/app-icon.png', alt: 'Yildirim', width: '36', height: '36' }),
    el('span', { class: 'brand__name', text: 'Yildirim' }),
    brandSub);

  const deviceChip = el('div', { class: 'row', style: { gap: '8px' } },
    chip(status.device?.name || session.name || 'this browser'),
    button('Unpair', {
      variant: 'quiet',
      icon: 'close',
      onClick: async () => {
        try {
          await logoutDevice();
        } catch (error) {
          // The phone may already have dropped us; forget the token either way.
          session.clear();
        }
        toast('Token forgotten — reload to pair again', { tone: 'ok' });
        window.setTimeout(() => location.reload(), 800);
      },
    }));

  render(root,
    el('div', { class: 'shell' },
      el('header', { class: 'topbar' }, brand, el('span', { class: 'topbar__spacer' }), liveEl, deviceChip),
      navEl,
      mainEl));

  buildNav();

  bus.on('socket:state', (value) => {
    liveState = (typeof value === 'string' ? value : value?.state) || 'idle';
    const tone = liveState === 'live' ? 'live' : (liveState === 'offline' || liveState === 'refused') ? 'alert' : 'idle';
    liveLabel = mono(liveText());
    render(liveEl, pulse(tone), liveLabel);
  });
  bus.on('socket:latency', (value) => {
    if (liveState === 'live' && typeof value === 'number') liveLabel.textContent = `live · ${Math.round(value)} ms`;
  });
  bus.on('server.status', (data) => {
    if (data?.url) brandSub.textContent = data.url;
  });
  bus.on('auth:required', (reason) => {
    socket.close();
    render(root, pairingGate({ ...(ctx.status || {}), pairingHint: reason || 'The phone revoked this browser — pair again.' }));
  });
}

/**
 * One line icon per destination, drawn from the same set the buttons use — the
 * sidebar is a control surface, not a legend, so it carries no runes. A feature
 * the phone adds later falls back to `link` until it gets its own drawing.
 */
const NAV_ICONS = {
  markets: 'indicators',
  alerts: 'bell',
  journal: 'book',
  analysis: 'activity',
  news: 'news',
  sessions: 'clock',
  checklist: 'checklist',
  ai: 'image',
  indicators: 'code',
  settings: 'sliders',
  remote: 'monitor',
  capabilities: 'code',
};

function navItem(id, label, tag, title = '') {
  return el('a', {
    class: 'nav__item',
    href: `#/${id}`,
    'data-route': id,
    title,
    onClick: (event) => {
      event.preventDefault();
      router.go(id);
    },
  },
  el('span', { class: 'nav__icon' }, icon(NAV_ICONS[id] || 'link', 17)),
  el('span', { class: 'nav__label', text: label }),
  el('span', { class: 'nav__count', text: String(tag) }));
}

function operationCount(feature) {
  return (feature.capabilities || [])
    .reduce((sum, capability) => sum + (capability.operations || []).length, 0);
}

function buildNav() {
  const appFeatures = features.filter((feature) => feature.id !== 'remote' && feature.id !== 'indicators');
  const serverFeatures = features.filter((feature) => feature.id === 'remote');

  const groups = [
    el('div', { class: 'nav__group' },
      sectionLabel('', 'The app'),
      appFeatures.map((feature) => navItem(
        feature.id,
        feature.title,
        operationCount(feature),
        feature.summary || feature.title,
      ))),
    el('div', { class: 'nav__group' },
      sectionLabel('', 'This server'),
      serverFeatures.map((feature) => navItem(
        feature.id,
        feature.title,
        operationCount(feature),
        feature.summary || feature.title,
      )),
      navItem('capabilities', 'Every endpoint', totalOperations(), 'The registry the phone serves')),
  ];

  render(navEl, groups);
}

function totalOperations() {
  return features.reduce((sum, feature) =>
    sum + (feature.capabilities || []).reduce((inner, capability) => inner + (capability.operations || []).length, 0), 0);
}

function liveText() {
  return {
    connecting: 'connecting',
    live: 'live',
    offline: 'reconnecting',
    refused: 'refused',
    idle: 'idle',
  }[liveState] || liveState;
}

function markActive(routeId) {
  navEl?.querySelectorAll('.nav__item').forEach((item) => {
    if (item.getAttribute('data-route') === routeId) item.setAttribute('aria-current', 'page');
    else item.removeAttribute('aria-current');
  });
}

// -------------------------------------------------------------------- router

function startRouter() {
  const routes = features.map((feature) => ({
    id: feature.id,
    mount: (params) => mountView(feature, params),
  }));
  routes.push({ id: 'capabilities', mount: () => mountRegistry() });

  router = createRouter({
    routes,
    fallback: features[0]?.id || 'capabilities',
    onNavigate: (route) => markActive(route?.id),
  });
  router.start();
  markActive(router.current?.id || features[0]?.id || 'capabilities');
}

async function mountView(feature, params) {
  const loader = VIEWS[feature.id];
  if (!loader) {
    return mountRegistry(feature);
  }
  render(mainEl, state({ title: `Loading ${feature.title}`, text: feature.summary || '', spin: true }));
  try {
    const module = await loader();
    return await module.default(ctx, mainEl, feature, params || {});
  } catch (error) {
    render(mainEl, state({
      title: 'This page could not be rendered',
      text: `${error?.message || error}`,
      tone: 'error',
      action: button('Reload the page', { variant: 'quiet', icon: 'refresh', onClick: () => location.reload() }),
    }));
    return null;
  }
}

/**
 * The registry itself: what the phone actually exposes. Rendered for the
 * “Every endpoint” page and for any feature group without a dedicated view.
 */
function mountRegistry(feature = null) {
  const groups = feature ? [feature] : features;
  render(mainEl,
    el('div', { class: 'stack', style: { gap: '4px' } },
      sectionLabel('𐰚', feature ? feature.title : 'Every endpoint'),
      el('div', { class: 'row row--wrap' },
        el('span', { class: 'hint grow', text: feature
          ? 'This feature group has no dedicated page yet; its real operations are listed here.'
          : 'Generated on the phone from RemoteFeatures.kt — the same registry that built this navigation. Every row is a live endpoint, not documentation.' }),
        pill(`${totalOperations()} operations`))),
    groups.map((group) => {
      const operations = (group.capabilities || []).flatMap((capability) =>
        (capability.operations || []).map((operation) => ({ ...operation, capability: capability.title })));
      return el('div', { class: 'card', style: { margin: '14px 0' } },
        sectionLabel(group.rune || '𐰀', group.title,
          el('span', { class: 'row row--wrap' },
            pill(`${operations.length} endpoint(s)`),
            group.screen ? mono(`mirrors ${group.screen}`) : null)),
        el('p', { class: 'hint', text: group.summary || '' }),
        table({
          columns: [
            { key: 'capability', label: 'Capability' },
            { key: 'op', label: 'Operation' },
            { key: 'method', label: 'Method' },
            { key: 'path', label: 'Path' },
            { key: 'note', label: 'Notes' },
          ],
          rows: operations,
          render: (operation) => ({
            capability: operation.capability,
            op: operation.title || operation.id,
            method: el('span', { class: 'row', style: { gap: '6px' } },
              mono(operation.method),
              operation.kind ? chip(operation.kind, { tone: operation.kind === 'write' ? 'down' : operation.kind === 'action' ? 'up' : '' }) : null),
            path: el('span', { class: 'mono-cell', text: operation.path }),
            note: el('span', { class: 'hint hint--dim', text: operation.note || '' }),
          }),
        }));
    }));
  return null;
}

// --------------------------------------------------------------------- theme

async function applyTheme() {
  try {
    const settings = await api.get('/api/settings');
    setTheme(settings.themeMode);
  } catch (error) {
    setTheme('night');
  }
  bus.on('settings.changed', (data) => {
    if (data?.themeMode) setTheme(data.themeMode);
  });
}

function setTheme(mode) {
  mode = String(mode || '').toLowerCase();
  const value = ['night', 'day', 'dawn', 'navy'].includes(mode) ? mode : 'night';
  document.documentElement.dataset.theme = value;
}
