/** Desktop-only composition. Region wrappers are display:contents on mobile;
 * the original controls, listeners and API contracts remain the single source.
 * No Android resources or Classic dashboard styles are involved. */
import { appIcon, btn, chip, circleBtn, el, eyebrow, flower, hint, icon, input, openSheet, render } from './kit.js';
import { BENTO_THEMES, getBentoTheme, setBentoTheme } from './theme.js';
import { onMediaChange, viewportWidth } from '../viewport.js';

export const region = (name, ...children) => el('div', { class: `b-region b-region--${name}`, dataset: { region: name } }, ...children);
// Independent columns prevent a long inspector/library from distributing its
// height among unrelated search, filter and action rows. Keep the canonical
// region order for handsets; moving the existing nodes preserves their handlers.
const workspaceOrders = new WeakMap();
const COLUMN_PLANS = {
  journal: { min: 721, columns: { navigation: ['menu'], content: ['dossiers'] } },
  server: { min: 1024, columns: { connection: ['address', 'pairing', 'info'], clients: ['devices', 'sessions'] } },
  news: { min: 1024, columns: { calendar: ['week', 'filters', 'notice', 'events'], context: ['selection'] } },
  indicators: { min: 1024, columns: { introduction: ['crumb', 'intro', 'issues'], library: ['tabs', 'search', 'attachments', 'library', 'add', 'actions'], editor: ['editor'] } },
  'chart-style': { min: 1024, columns: { introduction: ['crumb', 'heading', 'intro', 'preview', 'tabs'], appearance: ['skins', 'candles'], background: ['background'] } },
};
function arrangeColumns(host) {
  const state = workspaceOrders.get(host);
  if (!state) return;
  const { name, nodes } = state;
  const plan = COLUMN_PLANS[name];
  // The window in layout px, so a television's UI scale is not read as a wider
  // window than the columns actually have.
  const grouped = !host.classList.contains('b-chart-embedded') && plan && viewportWidth() >= plan.min;
  host.classList.toggle('has-workspace-columns', Boolean(grouped));
  if (!grouped) { host.replaceChildren(...nodes); return; }
  const groups = new Map();
  const output = [];
  for (const node of nodes) {
    const key = Object.keys(plan.columns).find((key) => plan.columns[key].includes(node.dataset?.region));
    if (!key) { output.push(node); continue; }
    if (!groups.has(key)) {
      const column = el('div', { class: `b-workspace-column b-workspace-column--${key}` });
      groups.set(key, column);
      output.push(column);
    }
    groups.get(key).append(node);
  }
  host.replaceChildren(...output);
}
// `MediaQueryList.addEventListener` only exists from Chromium 93; calling it at
// module top level on an older television browser throws before anything is
// drawn. `onMediaChange` falls back to `addListener` there.
for (const breakpoint of [721, 1024]) {
  onMediaChange(`(min-width: ${breakpoint}px)`, () => {
    document.querySelectorAll('.b-workspace').forEach(arrangeColumns);
  });
}
export function renderWorkspace(host, name, ...children) {
  host.classList.add('b-workspace', `b-workspace--${name}`);
  render(host, ...children);
  workspaceOrders.set(host, { name, nodes: [...host.children] });
  arrangeColumns(host);
  return host;
}

export const DESKTOP_TITLES = {
  markets: ['Markets · Live', 'Live market chart'], alerts: ['Alerts · Live engine', 'Alerts'],
  journal: ['Trading journal', 'Trade dossiers'], analysis: ['Performance analysis', 'Your edge, in numbers'],
  news: ['Economic calendar · This week', 'This week'], sessions: ['Market sessions', 'Trading hours'],
  checklist: ['Pre-trade checklist', 'Before you enter'], ai: ['AI console · Dossier mode', 'Ask the market'],
  indicators: ['Pine playground', 'Indicators'], 'chart-style': ['Chart preferences', 'Chart style'],
  settings: ['Preferences & keys', 'Settings'], server: ['This server', 'Desktop mode'],
  inbox: ['From the team', 'Inbox'], feedback: ['Help shape Yildirim', 'Feedback'],
  capabilities: ['Local API', 'Every endpoint'],
};

export function desktopSidebar(routes, go, status, browserName, closeMenu) {
  const nav = el('nav', { class: 'b-desktop-sidebar__nav', 'aria-label': 'Desktop destinations' });
  for (const group of ['Trade', 'Journal', 'Tools', 'System']) {
    const entries = routes.filter((route) => route.group === group);
    if (!entries.length) continue;
    nav.append(eyebrow(group), ...entries.map((route) => el('a', {
      class: 'b-desktop-link', href: `#/${route.id}`, dataset: { route: route.id }, onClick: closeMenu,
    // Checklist uses a line glyph rather than a sheet glyph, so give its rail
    // badge a resting tint too; the shared hover rule then repaints it like the others.
    }, icon(route.icon, 24, { ...(route.id === 'checklist' ? { tone: 'mi' } : {}), seal: route.art }), el('span', { text: route.title }), icon('chevronRight', 20, { quiet: true }))));
  }
  return el('aside', { class: 'b-desktop-sidebar', id: 'b-desktop-navigation', 'aria-label': 'Desktop workspace', 'aria-hidden': 'true', inert: true },
    el('div', { class: 'b-desktop-sidebar__head' },
    el('a', { class: 'b-desktop-brand', href: '#/markets', 'aria-label': 'Yildirim home', onClick: closeMenu },
      appIcon(40),
      el('div', {}, el('strong', { text: 'Yildirim' }), eyebrow('Desktop mode'))),
      circleBtn('close', { label: 'Close the menu', size: 'sm', onClick: closeMenu })),
    nav,
    el('button', { class: 'b-desktop-connection', type: 'button', onClick: () => { closeMenu(); go('server'); } },
      el('span', { class: 'b-desktop-connection__state', text: 'Phone connected', dataset: { desktopConnectionLabel: '' } }),
      el('strong', { text: browserName || status?.device?.name || 'This browser' }),
      el('span', { class: 'b-mono', text: status?.url || location.host })));
}

export function commandMenu(routes, go) {
  const results = el('div', { class: 'b-stack b-stack--tight' });
  const search = input({ label: 'Search destinations', placeholder: 'Markets, alerts, settings…', onInput: paint });
  const sheet = openSheet({ eyebrow: 'Workspace navigation', title: 'Search or jump',
    body: el('div', { class: 'b-stack' }, search, results) });
  let matches = routes;
  function choose(route) { sheet.close(); go(route.id); }
  function paint(value = '') {
    matches = routes.filter((route) => `${route.title} ${route.group} ${route.id}`.toLowerCase().includes(value.toLowerCase().trim()));
    render(results, ...(matches.length ? matches.map((route) => btn(route.title, {
      variant: 'ghost', icon: route.icon, art: route.art, onClick: () => choose(route),
    })) : [hint('No destinations match. Try another name.')]));
  }
  search.addEventListener('keydown', (event) => {
    if (event.key === 'Enter' && matches[0]) { event.preventDefault(); choose(matches[0]); }
  });
  paint();
  requestAnimationFrame(() => search.focus());
  return sheet;
}

export function desktopHeader(id, routes, go, parts = [], toggleMenu) {
  let [subtitle, title] = DESKTOP_TITLES[id] || ['Yildirim', 'Workspace'];
  if (id === 'markets' && parts.includes('fullscreen')) { subtitle = 'Markets · Fullscreen'; title = 'Live market chart'; }
  return el('header', { class: 'b-desktop-header' },
    el('button', { class: 'b-circle b-circle--plain b-desktop-menu-toggle', type: 'button',
      'aria-label': 'Open the menu', 'aria-controls': 'b-desktop-navigation', 'aria-expanded': 'false',
      onClick: toggleMenu }, icon('menu', 22)),
    el('div', { class: 'b-grow' }, eyebrow(subtitle), el('h1', { text: title })),
    el('span', { class: 'b-desktop-live', text: 'Connecting', dataset: { desktopConnection: '' }, role: 'status' }),
    id === 'ai' ? el('div', { class: 'b-desktop-header__actions', dataset: { headerActions: '' } }) : null,
    el('button', { class: 'b-desktop-search', type: 'button', onClick: () => commandMenu(routes, go) },
      icon('search', 15), el('span', { text: 'Search or jump' }), el('kbd', { text: 'Ctrl K' })),
    circleBtn('sun', { size: 'sm', variant: 'plain', label: 'Next Bento theme', onClick: () => {
      const index = BENTO_THEMES.findIndex((theme) => theme.id === getBentoTheme());
      setBentoTheme(BENTO_THEMES[(index + 1) % BENTO_THEMES.length].id);
    } }));
}

export function pairingIntro() {
  return el('section', { class: 'b-pairing-intro b-desktop-only' },
    el('div', { class: 'b-desktop-brand' }, appIcon(44),
      el('div', {}, el('strong', { text: 'Yildirim' }), eyebrow('Desktop mode'))),
    el('div', { class: 'b-pairing-intro__copy' }, eyebrow('The phone serves · The browser shows'),
      el('h1', { text: 'Pair this browser' }),
      el('p', { text: 'Nothing is loaded from the internet. Every byte of this dashboard comes from your phone, on your own network.' }),
      el('div', { class: 'b-row b-row--wrap' }, chip('256-bit token', { sm: true }), chip('SHA-256 on the phone', { sm: true }), chip('Same Wi-Fi', { sm: true }))),
    flower({ color: 'var(--violet)', size: 360, class: 'b-pairing-intro__art' }));
}

/** Lazy desktop workspaces also initialize after resizing a handset window. */
export function onDesktopEnter(callback) {
  return onMediaChange('(min-width: 721px)', (media) => { if (media.matches) callback(); });
}
