/**
 * Yildirim · Bento — the second UI's shell.
 *
 * It is a separate document (bento.html), a separate stylesheet (bento.css), a
 * separate view tree (js/bento/views) and its own theme stack (theme.js). The
 * only things shared with the classic dashboard are transport primitives — the
 * API client, the event bus, the socket — because both UIs talk to the same
 * phone. Nothing here mounts into index.html and nothing there mounts here.
 */

import { desktopHeader, desktopSidebar, commandMenu, pairingIntro } from './desktop.js';
import { logoutDevice, pairDevice, session } from '../api.js';
import { getStatus, getFeatures } from './actions.js';
import { on } from '../bus.js';
import { loadTranslations } from '../i18n.js';
import { takePairingCode } from '../router.js';
import { createSocket, topicsForRoute } from '../socket.js';
import { prefetchModules } from '../prefetch.js';
import { onMediaChange } from '../viewport.js';
import { switchUi } from '../ui-style.js';
import { applyBentoTheme, getBentoTheme, setBentoTheme } from './theme.js';
import {
  appIcon, brand, bottomNav, btn, chip, circleBtn, el, eyebrow, flower, hint, icon, input, label,
  loading, openSheet, closeSheet, closeAllSheets, render, tile, toast,
} from './kit.js';

const VIEWS = {
  markets: () => import('./views/markets.js'),
  'chart-style': () => import('./views/chart-style.js'),
  indicators: () => import('./views/indicators.js'),
  analysis: () => import('./views/analysis.js'),
  journal: () => import('./views/journal.js'),
  alerts: () => import('./views/alerts.js'),
  checklist: () => import('./views/checklist.js'),
  sessions: () => import('./views/sessions.js'),
  news: () => import('./views/news.js'),
  ai: () => import('./views/ai.js'),
  settings: () => import('./views/settings.js'),
  inbox: () => import('./views/inbox.js'),
  feedback: () => import('./views/feedback.js'),
  server: () => import('./views/server.js'),
  capabilities: () => import('./views/capabilities.js'),
};

/** Destination registry: the brand subtitle is the native app's welcome line. */
const ROUTES = [
  { id: 'markets', title: 'Markets', sub: 'Markets', group: 'Trade', icon: 'markets', art: 'markets' },
  { id: 'alerts', title: 'Alerts', sub: 'Create & Track Alerts', group: 'Trade', icon: 'bell', art: 'alerts' },
  { id: 'journal', title: 'Journal', sub: 'Trading Journal', group: 'Journal', icon: 'journal', art: 'journal' },
  { id: 'analysis', title: 'Analyze', sub: 'Trading Journal', group: 'Journal', icon: 'analyze', art: 'analyze' },
  { id: 'checklist', title: 'Checklist', sub: 'Pre-trade Checklist', group: 'Journal', icon: 'checklist', art: 'checklist' },
  { id: 'sessions', title: 'Sessions', sub: 'Market Sessions', group: 'Tools', icon: 'clock', art: 'sessions' },
  { id: 'news', title: 'News', sub: 'Weekly Economic Pulse', group: 'Tools', icon: 'news', art: 'news' },
  { menu: false, id: 'indicators', title: 'Indicators', sub: 'Live market chart', group: 'Tools', icon: 'code' },
  { menu: false, id: 'chart-style', title: 'Chart style', sub: 'Live market chart', group: 'Tools', icon: 'palette' },
  { id: 'ai', title: 'AI console', sub: 'AI Console · Dossier Mode', group: 'Tools', icon: 'ai', art: 'ai-console' },
  { id: 'settings', title: 'Settings', sub: 'Settings & API Keys', group: 'System', icon: 'settings', art: 'settings' },
  { id: 'inbox', title: 'Inbox', sub: 'Announcements', group: 'System', icon: 'inbox', art: 'inbox' },
  { id: 'feedback', title: 'Feedback', sub: 'Send Feedback', group: 'System', icon: 'send', art: 'feedback' },
  { id: 'server', title: 'Desktop mode', sub: 'Settings & API Keys', group: 'System', icon: 'desktop', art: 'desktop' },
  { id: 'capabilities', title: 'Every endpoint', sub: 'Settings & API Keys', group: 'System', icon: 'db', art: 'endpoints' },
];

const GROUPS = ['Trade', 'Journal', 'Tools', 'System'];
/** The /api/features flag (or registry group) that owns each Bento destination. */
const FEATURE_FOR_ROUTE = {
  markets: 'markets', 'chart-style': 'markets', indicators: 'indicators',
  analysis: 'analysis', journal: 'journal', alerts: 'alerts', checklist: 'checklist',
  sessions: 'sessions', news: 'news', ai: 'ai', settings: 'settings',
  inbox: 'inbox', feedback: 'feedback', server: 'remote', capabilities: null,
};
function enabledRoutes() {
  const ids = new Set(features.map((feature) => feature.id));
  return ROUTES.filter((route) => {
    if (route.menu === false) return false;
    const gate = FEATURE_FOR_ROUTE[route.id];
    return gate === null || ids.has(gate);
  });
}
function routeAllowed(id) {
  const route = ROUTES.find((entry) => entry.id === id);
  const gate = FEATURE_FOR_ROUTE[id];
  return Boolean(route && (gate === null || features.some((entry) => entry.id === gate)));
}

const root = document.getElementById('bento-root');
const socket = createSocket();
let appEl = null;
let mainEl = null;
let headerEl = null;
let navEl = null;
let drawerEl = null;
let scrimEl = null;
let menuOpen = false;
let status = null;
let features = [];
let generation = 0;
let disposeView = null;
let activeRouteId = null;
let activeSubroute = null;
let liveChip = null;
let connectionState = 'connecting';
let desktopSidebarEl = null;
let progressEl = null;

// The palette is painted before the first card. If a browser cannot run even
// this, the document's boot watchdog (js/boot-watchdog.js) says so on screen.
try {
  applyBentoTheme(getBentoTheme());
} catch (error) {
  console.warn('Bento theme not applied', error);
}
boot();

/** The phone answers on the local network or not at all. A television browser
 *  waiting on a dead socket must not sit on "Talking to the phone" forever. */
const BOOT_TIMEOUT_MS = 20000;
function withTimeout(promise, message) {
  return new Promise((resolve, reject) => {
    const timer = setTimeout(() => reject(new Error(message)), BOOT_TIMEOUT_MS);
    promise.then(
      (value) => { clearTimeout(timer); resolve(value); },
      (error) => { clearTimeout(timer); reject(error); },
    );
  });
}
/** Every dead end offers the same two ways out: ask again, or use Classic. */
function recovery(retry) {
  return el('div', { class: 'b-stack b-stack--tight', style: { marginTop: '18px' } },
    btn('Try again', { icon: 'refresh', wide: true, onClick: retry }),
    btn('Open Classic UI', { variant: 'quiet', wide: true, onClick: () => switchUi('classic') }));
}

async function boot() {
  try {
    await loadTranslations();
  } catch (error) { /* the document is English-only; a translation failure must not stop the shell */ }
  render(root, gate('Talking to the phone', 'The Bento UI reads the same local API as the classic dashboard.', null));
  // The feature registry requires authentication; check pairing before requesting it.
  let answer;
  let payload;
  try {
    answer = await withTimeout(getStatus(), 'The phone did not answer in time.');
    if (answer.paired) payload = await withTimeout(getFeatures(), 'The phone did not answer in time.');
  } catch (error) {
    render(root, gate('The phone is not answering', error.message || 'No response from the local server.', recovery(boot)));
    return;
  }
  status = answer;
  if (!answer.paired) {
    render(root, pairingGate(answer));
    return;
  }
  features = payload?.features || [];
  document.title = 'Yildirim · Bento';
  // The shell and the first route are drawn by code that no gate wraps: a
  // throw here used to leave the "Talking to the phone" card on screen with
  // nothing to press. Every failure now names itself and offers the way out.
  try {
    mountShell();
  } catch (error) {
    render(root, gate('The Bento shell could not be drawn', error?.message || String(error), recovery(boot)));
    return;
  }
  navigate().catch((error) => {
    render(root, gate('This page could not be drawn', error?.message || String(error),
      recovery(() => location.reload())));
  });
  socket.connect();
  window.addEventListener('hashchange', navigate);
  prefetchModules(VIEWS, { preferred: [currentRoute().id] });
}

on('auth:required', (reason) => {
  socket.close();
  render(root, pairingGate({ ...(status || {}), pairingHint: reason || 'This browser was unpaired — pair it again.' }));
});
on('socket:state', (value) => {
  const state = typeof value === 'string' ? value : value?.state || 'idle';
  connectionState = state;
  paintConnection();
  if (liveChip) {
    liveChip.textContent = state;
    liveChip.classList.toggle('b-chip--active', state === 'live');
  }
});
on('settings.changed', () => { if (mainEl && currentRoute().id === 'settings') navigate(); });
on('server.status', (data) => { if (data?.url) status = { ...status, url: data.url }; });

/* ------------------------------------------------------------------ shell */

function mountShell() {
  headerEl = el('div');
  mainEl = el('main', { class: 'b-screen' });
  progressEl = el('div', { class: 'b-route-progress', 'aria-hidden': 'true' });
  navEl = el('div');
  desktopSidebarEl = desktopSidebar(enabledRoutes(), go, status, session.name, () => setMenu(false));
  appEl = el('div', { class: 'b-app' }, desktopSidebarEl, headerEl, mainEl, navEl);

  scrimEl = el('div', { class: 'b-scrim', onClick: () => setMenu(false) });
  drawerEl = el('aside', { class: 'b-drawer', 'aria-label': 'Destinations' });
  render(root, appEl, scrimEl, drawerEl, progressEl);
  buildDrawer();
  setMenu(false);
  onMediaChange('(min-width: 721px)', () => setMenu(false));
  document.addEventListener('keydown', (event) => {
    if (event.key === 'Escape') { setMenu(false); closeSheet(); }
    if (event.key === 'Tab' && menuOpen && window.matchMedia('(min-width: 721px)').matches) {
      const items = [...desktopSidebarEl.querySelectorAll('a[href], button:not(:disabled)')];
      const first = items[0], last = items[items.length - 1];
      if (event.shiftKey && document.activeElement === first) { event.preventDefault(); last.focus(); }
      else if (!event.shiftKey && document.activeElement === last) { event.preventDefault(); first.focus(); }
    }
    if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 'k'
        && window.matchMedia('(min-width: 721px)').matches) {
      event.preventDefault(); setMenu(false); commandMenu(enabledRoutes(), go);
    }
  });
}

function setMenu(open) {
  const desktop = window.matchMedia('(min-width: 721px)').matches;
  const wasOpen = menuOpen;
  menuOpen = Boolean(open);
  drawerEl?.classList.toggle('is-open', menuOpen && !desktop);
  scrimEl?.classList.toggle('is-open', menuOpen);
  drawerEl?.setAttribute('aria-hidden', String(!menuOpen || desktop));
  desktopSidebarEl?.classList.toggle('is-open', menuOpen && desktop);
  if (desktopSidebarEl) {
    desktopSidebarEl.inert = !menuOpen || !desktop;
    desktopSidebarEl.setAttribute('aria-hidden', String(!menuOpen || !desktop));
  }
  document.querySelectorAll('.b-desktop-menu-toggle').forEach((toggle) => {
    toggle.setAttribute('aria-expanded', String(menuOpen && desktop));
    toggle.setAttribute('aria-label', menuOpen && desktop ? 'Close the menu' : 'Open the menu');
  });
  if (desktop && menuOpen && !wasOpen) {
    // Visibility/inert changes must reach layout before moving focus into the
    // drawer. Otherwise some browsers silently keep focus on the menu toggle.
    requestAnimationFrame(() => {
      if (menuOpen && window.matchMedia('(min-width: 721px)').matches
          && !desktopSidebarEl?.contains(document.activeElement)) {
        desktopSidebarEl?.querySelector('a, button')?.focus();
      }
    });
  }
  if (desktop && !menuOpen && wasOpen) document.querySelector('.b-desktop-menu-toggle')?.focus();
}

function go(path) {
  const target = `#/${String(path).replace(/^#?\/?/, '')}`;
  if (location.hash === target) navigate();
  else location.hash = target;
}

function currentRoute() {
  const raw = location.hash.replace(/^#\/?/, '');
  const [path, search] = raw.split('?');
  const parts = path.split('/').filter(Boolean);
  return { id: parts[0] || enabledRoutes()[0]?.id || 'capabilities', parts: parts.slice(1),
    params: Object.fromEntries(new URLSearchParams(search || '')) };
}

function buildDrawer() {
  const routes = enabledRoutes();
  const groups = GROUPS.map((group) => el('div', { class: 'b-drawer__group' },
    eyebrow(group),
    ...routes.filter((route) => route.group === group).map((route) => el('button', {
      class: 'b-drawer__item', type: 'button', dataset: { route: route.id },
      onClick: () => { setMenu(false); go(route.id); },
    }, icon(route.icon, 30, { seal: route.art }), el('span', { class: 'b-drawer__item-title', text: route.title }),
    route.id === 'capabilities' ? el('span', { class: 'b-mono', text: 'API' }) : icon('chevronRight', 20, { quiet: true })))));

  // The drawer lists destinations and the live connection. It used to repeat the
  // Interface-style switch and the theme swatches, which Settings → Appearance
  // already owns — the same two controls in four places.
  liveChip = liveChip || chip('connecting', { sm: true });
  const connectionRow = el('div', { class: 'b-drawer__group' },
    eyebrow('Live connection'), liveChip);

  render(drawerEl,
    el('div', { class: 'b-drawer__head' },
      appIcon(44),
      el('div', { class: 'b-grow' }, el('div', { class: 'b-brand__name', text: 'Yildirim' }),
        el('span', { class: 'b-brand__sub', text: 'Bento UI' })),
      circleBtn('close', { onClick: () => setMenu(false), size: 'sm' })),
    el('div', { class: 'b-drawer__body' },
      ...groups, connectionRow,
      el('div', { class: 'b-drawer__group' },
        eyebrow('This browser'),
        el('div', { class: 'b-row b-row--wrap' },
          chip(session.name || status?.device?.name || 'this browser', { sm: true }),
          btn('Unpair', { sm: true, variant: 'quiet', onClick: unpair })))));
}

async function unpair() {
  try {
    await logoutDevice();
  } catch {
    session.clear();
  }
  toast('Token forgotten — reload to pair again', { tone: 'ok' });
  window.setTimeout(() => location.reload(), 800);
}

function paintChrome(routeId) {
  const routes = enabledRoutes();
  const entry = routes.find((route) => route.id === routeId) || routes[0] || ROUTES[0];
  render(headerEl, brand(entry.sub, () => setMenu(true)),
    desktopHeader(routeId, routes, go, currentRoute().parts, () => setMenu(!menuOpen)));
  appEl.dataset.route = routeId;
  desktopSidebarEl?.querySelectorAll('[data-route]').forEach((node) => {
    const active = node.dataset.route === routeId;
    node.classList.toggle('is-active', active);
    if (active) node.setAttribute('aria-current', 'page');
    else node.removeAttribute('aria-current');
  });
  paintConnection();
  // The bottom tabs obey the same registry as the drawer and Classic's nav.
  const tabIds = ['markets', 'alerts', 'journal', 'ai'].filter(routeAllowed);
  render(navEl, bottomNav(tabIds.includes(routeId) ? routeId : '', go, tabIds));
  drawerEl?.querySelectorAll('.b-drawer__item').forEach((node) => {
    node.classList.toggle('is-active', node.dataset.route === routeId);
  });
}

function tryHandleSubroute(existing, id, parts, params) {
  if (!existing || existing.classList.contains('b-route-view--failed')) return false;
  if (activeRouteId !== id || typeof activeSubroute !== 'function') return false;
  const ticket = ++generation;
  setMenu(false);
  existing.dataset.subroute = parts[0] || '';
  Promise.resolve()
    .then(() => activeSubroute({ parts, params, isLatest: () => ticket === generation }))
    .catch((error) => { toast(error?.message || 'Could not open that page', { tone: 'error' }); });
  return true;
}

async function navigate() {
  if (!mainEl) return;
  const { id, parts, params } = currentRoute();
  if (tryHandleSubroute(mainEl.querySelector('.b-route-view'), id, parts, params)) return;
  socket.setTopics(topicsForRoute(id));
  const loader = VIEWS[id];
  const ticket = ++generation;
  activeRouteId = null;
  activeSubroute = null;
  if (disposeView) { try { disposeView(); } catch { /* a view may be gone */ } disposeView = null; }
  closeAllSheets();
  setMenu(false);
  paintChrome(id);
  window.scrollTo({ top: 0, behavior: 'instant' });

  // The page already on screen stays there while the next one is built: a
  // skeleton that replaces a finished document is a step *backwards*, and the
  // progress line is the only thing that has to say "working". Only a cold
  // entry (first paint, deep link, error) shows the bones.
  const shown = mainEl.querySelector('.b-route-view');
  // The shared chart's dispose removes its scoped Classic styles and canvas.
  // Never leave that dismantled DOM visible while the next page is loading.
  const cold = !shown || shown.classList.contains('b-route-view--failed') || shown.classList.contains('b-route-view--markets');
  if (cold) render(mainEl, loading(ROUTES.find((route) => route.id === id)?.title || 'Yildirim'));
  beginProgress();

  // Classic builds its routes from /api/features. A disabled destination is not
  // merely hidden from the drawer: a deep link to it is blocked here too.
  if (!loader || !routeAllowed(id)) {
    endProgress();
    const fallback = enabledRoutes()[0]?.id || 'capabilities';
    render(mainEl, tile({ wide: true, pad: 'lg' },
      label('Feature turned off'),
      el('p', { class: 'b-hint', text: 'This phone has not enabled that destination. The Classic dashboard hides it too.' }),
      btn('Open ' + (ROUTES.find((route) => route.id === fallback)?.title || 'Yildirim'),
        { icon: 'chevronRight', onClick: () => go(fallback) })));
    return;
  }

  const ctx = {
    go, parts, params, status, features, socket, on,
    openSheet, closeSheet, toast,
    applyTheme: (value) => { setBentoTheme(value); buildDrawer(); },
    currentTheme: getBentoTheme(),
    routeId: id,
    headerActions: headerEl.querySelector('[data-header-actions]'),
  };

  try {
    const module = await (loader ? loader() : VIEWS.capabilities());
    if (ticket !== generation) return;
    const result = await module.default(ctx);
    if (ticket !== generation) {
      // A view can finish loading after the user has already navigated away.
      // Dispose its timers, socket subscriptions and requests even though its
      // node never made it into the document.
      try { result?.dispose?.(); } catch { /* the abandoned view is already gone */ }
      return;
    }
    const node = result?.node || result;
    node.classList.add('b-route-view', `b-route-view--${id}`);
    if (!cold) node.classList.add('is-swapping');
    node.dataset.subroute = parts[0] || '';
    render(mainEl, node);
    activeRouteId = id;
    activeSubroute = typeof result?.onSubroute === 'function' ? result.onSubroute : null;
    if (typeof result?.dispose === 'function') disposeView = result.dispose;
    endProgress();
  } catch (error) {
    if (ticket !== generation) return;
    activeRouteId = null;
    activeSubroute = null;
    endProgress();
    render(mainEl, tile({ wide: true, pad: 'lg', class: 'b-route-view b-route-view--failed' },
      label('This page could not be drawn'),
      el('p', { class: 'b-hint', text: error?.message || String(error) }),
      btn('Reload', { icon: 'refresh', onClick: () => location.reload() })));
  }
}

/* The one line that says the phone is being asked. It never blocks the page
   underneath it and it always finishes, so a slow request looks slow — not
   broken. */
function beginProgress() {
  if (!progressEl) return;
  progressEl.classList.remove('is-live');
  // A reflow between the two class changes is what restarts the animation.
  void progressEl.offsetWidth;
  progressEl.classList.add('is-live');
}

function endProgress() {
  if (!progressEl) return;
  progressEl.classList.remove('is-live');
}

function paintConnection() {
  document.querySelectorAll('[data-desktop-connection]').forEach((node) => {
    node.textContent = connectionState === 'live' ? 'Live' : connectionState;
    node.classList.toggle('is-live', connectionState === 'live');
  });
  document.querySelectorAll('[data-desktop-connection-label]').forEach((node) => {
    node.textContent = connectionState === 'live' ? 'Phone connected' : `Phone · ${connectionState}`;
  });
}

/* -------------------------------------------------------------- gates */

function gate(title, text, action) {
  const waiting = !action;
  return el('div', { class: 'b-gate' },
    el('div', { class: 'b-gate__card', role: waiting ? 'status' : 'alert', 'aria-live': 'polite' },
      el('div', { class: 'b-gate__art', 'aria-hidden': 'true' },
        el('span', { class: 'b-gate__orbit b-gate__orbit--one' }),
        el('span', { class: 'b-gate__orbit b-gate__orbit--two' }), appIcon(72, { themeAware: true })),
      eyebrow('Yildirim · Bento'),
      el('h1', { text: title }),
      el('p', { text }),
      waiting ? el('div', { class: 'b-gate__loading', 'aria-hidden': 'true' }, el('i'), el('i'), el('i')) : action));
}

function pairingGate(info) {
  const draft = { code: takePairingCode(), name: (navigator.userAgentData?.platform || navigator.platform || 'Phone browser') };
  const errorLine = el('p', { class: 'b-hint', role: 'alert', style: { color: 'var(--rose)' } });
  const codeField = input({ value: draft.code, placeholder: '6 digits from the phone', label: 'Pairing code',
    icon: 'key', mono: true });
  const codeControl = codeField.querySelector('input');
  codeControl.setAttribute('inputmode', 'numeric');
  codeControl.setAttribute('autocomplete', 'one-time-code');
  codeControl.setAttribute('maxlength', '6');
  codeControl.setAttribute('dir', 'ltr');
  const digitLayer = el('span', { class: 'b-pairing-digits', 'aria-hidden': 'true' });
  const codeEntry = el('div', { class: 'b-code-entry' });
  codeControl.replaceWith(codeEntry);
  codeEntry.append(codeControl, digitLayer);
  const paintDigits = (value, animate = true) => {
    // Retain unchanged digits, so typing or deleting doesn't restart every animation.
    [...digitLayer.children].slice(value.length).forEach((node) => node.remove());
    [...value].forEach((digit, index) => {
      const old = digitLayer.children[index];
      if (old?.textContent === digit) return;
      const next = el('span', { class: animate ? 'b-pairing-digit is-entering' : 'b-pairing-digit', text: digit });
      if (old) old.replaceWith(next); else digitLayer.append(next);
    });
    codeEntry.classList.toggle('has-digits', Boolean(value));
  };
  draft.code = draft.code.replace(/\D/g, '').slice(0, 6);
  codeControl.value = draft.code;
  paintDigits(draft.code, false);
  codeControl.addEventListener('input', () => {
    const caret = codeControl.selectionStart ?? codeControl.value.length;
    const beforeCaret = codeControl.value.slice(0, caret).replace(/\D/g, '').length;
    draft.code = codeControl.value.replace(/\D/g, '').slice(0, 6);
    if (codeControl.value !== draft.code) {
      codeControl.value = draft.code;
      codeControl.setSelectionRange(beforeCaret, beforeCaret);
    }
    errorLine.textContent = '';
    paintDigits(draft.code);
  });
  const nameField = input({ value: draft.name, placeholder: 'This device', label: 'This device', icon: 'device',
    onInput: (value) => { draft.name = value; } });
  // Use simple line drawings in compact colored tiles rather than tiny badges.
  codeField.querySelector('.b-field__badge').replaceChildren(icon('key', 22, { bare: true }));
  nameField.querySelector('.b-field__badge').replaceChildren(icon('device', 22, { bare: true }));
  const pair = btn('Pair this browser', { icon: 'check', bareIcon: true, wide: true, onClick: async (event) => {
    const button = event.currentTarget;
    button.disabled = true;
    errorLine.textContent = '';
    if (!/^\d{6}$/.test(draft.code.trim())) {
      errorLine.textContent = 'The code is six digits — find it under Settings → Desktop mode on the phone.';
      button.disabled = false;
      return;
    }
    try {
      await pairDevice(draft.code.trim(), draft.name.trim());
      toast('Paired — opening Bento', { tone: 'ok' });
      await boot();
    } catch (error) {
      errorLine.textContent = error.message || 'Pairing was refused.';
      button.disabled = false;
    }
  } });
  codeControl.addEventListener('keydown', (event) => {
    if (event.key === 'Enter' && !event.isComposing) { event.preventDefault(); pair.click(); }
  });
  return el('div', { class: 'b-gate b-pairing' }, pairingIntro(),
    el('div', { class: 'b-gate__card b-pairing-form' },
      el('div', { class: 'b-pairing-form__art', 'aria-hidden': 'true' }, el('i'), el('i'), el('i')),
      el('div', { class: 'b-row', style: { gap: '12px', marginBottom: '12px' } },
        appIcon(44, { themeAware: true }),
        el('div', {}, eyebrow('Yildirim · Bento'), el('h1', { text: 'Pair this browser' }))),
      el('p', { text: info?.pairingHint || 'Open Settings → Desktop mode on the phone, tap “New pairing code”, and type the six digits here.' }),
      info?.url ? chip(info.url, { sm: true }) : null,
      el('div', { class: 'b-stack', style: { margin: '18px 0' } }, codeField, nameField, errorLine),
      pair,
      hint('Your token stays in this browser. Pair only on a network you trust.')));
}
