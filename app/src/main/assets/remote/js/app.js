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
let scrimEl = null;
let handleEl = null;
let menuOpen = false;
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

/**
 * The menu is a drawer, hidden until it is pulled in — the same gesture as the
 * phone's: press anywhere in the first 20px of the window, or the handle, and drag
 * right. It used to stand open at 300px on every page, which is a third of a laptop
 * window spent on a list you consult twice an hour.
 */
function setMenu(open) {
  menuOpen = Boolean(open);
  navEl?.classList.toggle('is-open', menuOpen);
  navEl?.setAttribute('aria-hidden', String(!menuOpen));
  scrimEl?.classList.toggle('is-open', menuOpen);
  // Every toggle says the same thing: the header button and the edge grip are two
  // ways into one drawer, so they can never disagree about whether it is open.
  document.querySelectorAll('[data-menu-toggle]').forEach((toggle) => {
    toggle.classList.toggle('is-open', menuOpen);
    toggle.setAttribute('aria-expanded', String(menuOpen));
    toggle.setAttribute('aria-label', menuOpen ? 'Close the menu' : 'Open the menu');
  });
}

const nextFrame = (fn) =>
  (typeof requestAnimationFrame === 'function' ? requestAnimationFrame(fn) : window.setTimeout(fn, 0));

function wireMenu(scrim, handle) {
  scrimEl = scrim;
  handleEl = handle;
  const EDGE = 20;
  let dragging = false;
  let startX = 0;
  let startOpen = false;
  let moved = 0;
  let revealed = 0;
  let lastDragEnd = 0;

  const width = () => navEl.getBoundingClientRect().width || 300;

  const begin = (event) => {
    if (dragging) return;                      // the handle and the window edge can both fire
    if (typeof event.button === 'number' && event.button !== 0) return;
    // A press that lands on a control belongs to that control — except on the grip, which
    // is itself a grip. On a narrow phone the header's menu button sits inside the 20px
    // edge band, and starting a drag there ate the click: the button looked dead and only
    // dragging the edge did anything.
    const control = event.target?.closest?.('button, a, input, select, textarea');
    if (control && !control.closest?.('.nav-handle')) return;
    dragging = true;
    startX = event.clientX;
    startOpen = menuOpen;
    moved = 0;
    revealed = startOpen ? width() : 0;
    navEl.classList.add('is-dragging');
    handle.classList.add('is-dragging');
    window.addEventListener('pointermove', move, { passive: false });
    window.addEventListener('pointerup', end);
    window.addEventListener('pointercancel', end);
  };

  const move = (event) => {
    if (!dragging) return;
    const delta = event.clientX - startX;
    if (Math.abs(delta) > moved) moved = Math.abs(delta);
    if (moved > 6) event.preventDefault();
    revealed = Math.max(0, Math.min(width(), (startOpen ? width() : 0) + delta));
    navEl.style.transform = `translateX(${revealed - width()}px)`;
    handle.style.transform = `translate(${revealed}px, -50%)`;
  };

  const end = () => {
    if (!dragging) return;
    dragging = false;
    window.removeEventListener('pointermove', move);
    window.removeEventListener('pointerup', end);
    window.removeEventListener('pointercancel', end);
    const dragged = moved > 6;
    // Hand the transform back to the stylesheet, then to the class: the drawer
    // finishes the gesture from where the finger left it instead of jumping.
    nextFrame(() => {
      navEl.classList.remove('is-dragging');
      handle.classList.remove('is-dragging');
      navEl.style.transform = '';
      handle.style.transform = '';
      // Only a real drag decides the drawer's state. A press that never moved is a tap,
      // and a tap must not also write the state on the next frame: that write landed
      // after the click that followed it and put the drawer back where it was.
      if (dragged) setMenu(revealed > width() * 0.4);
    });
    // A press that turned into a drag is not also a click on the handle. The click
    // arrives after this, so it is timed rather than flagged: a flag cleared on the
    // next tick was already gone by the time the click came through.
    if (dragged) {
      lastDragEnd = Date.now();
      handle.dataset.dragEndAt = String(lastDragEnd);
    }
  };

  handle.addEventListener('pointerdown', (event) => {
    // No preventDefault: it suppresses the compatibility mouse events, and with them
    // the click — which is how a tap on the handle managed to do nothing at all.
    begin(event);
  });
  scrim.addEventListener('pointerdown', begin);
  scrim.addEventListener('click', () => setMenu(false));
  navEl.addEventListener('pointerdown', (event) => { if (menuOpen) begin(event); });

  // The window's own left edge: nothing there is a control, so a pull on it can only
  // mean the menu.
  window.addEventListener('pointerdown', (event) => {
    if (dragging || menuOpen || event.clientX > EDGE) return;
    begin(event);
  }, { passive: true });

  document.addEventListener('keydown', (event) => {
    if (event.key === 'Escape' && menuOpen) setMenu(false);
  });
}

function mountShell(status) {
  navEl = el('nav', { class: 'nav', 'aria-hidden': 'true', 'aria-label': 'Destinations' });
  const scrim = el('div', { class: 'nav-scrim', onClick: () => setMenu(false) });
  // The handle is the whole discovery story, and it is also the grip: press it and
  // drag, or from anywhere in the first 20px of the window. Same gesture as the phone.
  const handle = el('button', {
    class: 'nav-handle',
    type: 'button',
    title: 'Open the menu — or drag from the left edge',
    'aria-label': 'Open the menu',
    'aria-expanded': 'false',
    'aria-controls': 'app-nav',
    'data-menu-toggle': 'true',
    onClick: (event) => {
      if (Date.now() - handle.dataset.dragEndAt < 400) { event.preventDefault(); return; }
      setMenu(!menuOpen);
    },
  }, icon('chevron', 15));
  navEl.id = 'app-nav';
  mainEl = el('main', { class: 'main' });
  liveLabel = mono('connecting');
  liveEl = el('div', { class: 'row', style: { gap: '8px' } }, pulse('idle'), liveLabel);

  // The drawer opens from a button in the header. The edge grip is the swipe, not the
  // only way in: a menu you can only find by dragging was the user's complaint.
  const menuButton = el('button', {
    class: 'topbar__menu',
    type: 'button',
    title: 'Menu',
    'aria-label': 'Open the menu',
    'aria-expanded': 'false',
    'aria-controls': 'app-nav',
    'data-menu-toggle': 'true',
    onClick: () => setMenu(!menuOpen),
  }, icon('menu', 18));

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

  const topbar = el('header', { class: 'topbar' },
    menuButton, brand, el('span', { class: 'topbar__spacer' }), liveEl, deviceChip);

  render(root,
    el('div', { class: 'shell' },
      topbar,
      mainEl,
      scrim,
      navEl,
      handle));

  // The drawer hangs under the header. The header wraps on a narrow phone, so it is the
  // measured height that decides where the panel starts — with the old 57px guess the
  // panel slid up over the very button that opens it, and there was no way back out.
  const syncTopbarHeight = () => {
    const height = topbar.getBoundingClientRect().height;
    if (height) document.documentElement.style.setProperty('--topbar-h', `${Math.round(height)}px`);
  };
  syncTopbarHeight();
  window.addEventListener('resize', syncTopbarHeight);
  window.addEventListener('orientationchange', syncTopbarHeight);

  wireMenu(scrim, handle);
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
      // Choosing a destination closes the menu: leaving it open hid the page the tap
      // had just opened, which is what the user meant by "it should close".
      setMenu(false);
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

  // The panel can always shut itself: on a phone the header it hangs under is exactly
  // what it covers first, and a drawer with no way out but a gesture is a trap.
  const close = el('button', {
    class: 'nav__close',
    type: 'button',
    title: 'Close the menu',
    'aria-label': 'Close the menu',
    onClick: () => setMenu(false),
  }, icon('close', 15));
  render(navEl, el('div', { class: 'nav__head' }, mono('Destinations'), close), groups);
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
    onNavigate: (route) => {
      markActive(route?.id);
      // Back, forward and a deep link all change destination too — none of them should
      // leave the drawer sitting over the new page.
      if (menuOpen) setMenu(false);
    },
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
