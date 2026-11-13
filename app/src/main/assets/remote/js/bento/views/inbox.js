/** Phone-style announcements, backed by the same inbox and read receipts. */
import { report, getInbox, markInboxRead, clearInbox } from '../actions.js';
import { openInboxArticleSheet } from '../flows.js';
import { ADMIN_WORKER_ORIGIN, parseArticle, workerImageSrc } from '../../views/inbox-article.js';
import { btn, chip, el, hint, icon, label, mono, tile, titleRow } from '../kit.js';

const dateFormat = new Intl.DateTimeFormat(undefined, { dateStyle: 'medium' });
const dateText = (value) => {
  const date = new Date(Number(value) * 1000);
  return Number(value) > 0 && Number.isFinite(date.getTime()) ? dateFormat.format(date) : '';
};

export default async function inboxView(ctx) {
  const page = el('div', { class: 'b-stack b-inbox-page' });
  let view = null;
  let timer = 0;
  let generation = 0;
  let disposed = false;

  async function load() {
    const ticket = ++generation;
    const next = await getInbox();
    if (disposed || ticket !== generation) return;
    view = next;
    paint();
  }
  async function act(call, message) {
    const answer = await report(ctx, call, message);
    if (answer.ok && !disposed) { ++generation; view = answer.result; paint(); }
  }
  function open(item) {
    const origin = view?.workerOrigin || ADMIN_WORKER_ORIGIN;
    openInboxArticleSheet(ctx, item, (next) => {
      if (next && !disposed) { ++generation; view = next; paint(); }
    }, origin, () => {
      if (!disposed) [...page.querySelectorAll('.b-inbox-card')]
        .find((card) => card.dataset.inboxId === String(item.id))?.focus({ preventScroll: true });
    });
  }
  function card(item, index, origin) {
    const parsed = parseArticle(item.article, { workerOrigin: origin });
    const preview = workerImageSrc(item.imageUrl, origin) || workerImageSrc(parsed?.hero?.imageUrl, origin);
    const tone = !item.read ? 'violet' : index % 2 ? 'teal' : '';
    return tile({ tone, art: !item.read ? 'ab' : 'c', wide: true, pad: 'lg', class: 'b-inbox-card',
      attrs: { 'aria-label': `Open ${item.title || 'announcement'}${item.read ? '' : ', unread'}`, 'data-inbox-id': item.id },
      click: () => open(item) },
      el('div', { class: 'b-inbox-card__head' },
        icon('bell', 32), item.read ? null : chip('NEW', { sm: true, active: true })),
      preview ? el('img', { class: 'b-inbox-card__image', src: preview, alt: '',
        loading: 'lazy', referrerpolicy: 'no-referrer' }) : null,
      el('strong', { class: 'b-inbox-card__title', text: item.title || 'Announcement' }),
      el('p', { class: 'b-inbox-excerpt', text: (item.body || parsed?.lead || '').slice(0, 160) }),
      el('div', { class: 'b-inbox-card__foot' },
        mono(dateText(item.publishedAt)),
        icon('chevronRight', 20)));
  }
  function paint() {
    if (!view) return;
    if (!view.enabled) {
      page.replaceChildren(titleRow('Inbox'), tile({ wide: true, pad: 'lg' }, label('Unavailable'), hint(view.message || '')));
      return;
    }
    const focusedId = document.activeElement?.closest?.('.b-inbox-card')?.dataset.inboxId;
    const items = view.items || [];
    const unread = Number(view.unread ?? items.filter((item) => !item.read).length);
    const origin = view.workerOrigin || ADMIN_WORKER_ORIGIN;
    page.replaceChildren(
      titleRow('Inbox'),
      el('div', { class: 'b-inbox-actions' },
        btn('Mark all read', { sm: true, variant: 'ghost', disabled: !unread,
          onClick: () => act(() => markInboxRead(), 'All marked read') }),
        btn('Clear all', { sm: true, variant: 'ghost', disabled: !items.length,
          onClick: () => act(() => clearInbox(), 'Inbox cleared') })),
      el('div', { class: 'b-grid b-inbox-summary' },
        tile({ tone: 'lime', art: 'abc', pad: 'lg' }, label('Unread'), el('strong', { class: 'b-tile__value', text: unread })),
        tile({ tone: 'navy', art: 'b', pad: 'lg' }, label('Total'), el('strong', { class: 'b-tile__value', text: items.length }))),
      el('div', { class: 'b-inbox-list' },
        ...(items.length ? items.map((item, index) => card(item, index, origin))
          : [tile({ wide: true, pad: 'lg' }, label('Announcements'), hint('Messages from the Yildirim team show up here.'))])));
    if (focusedId) [...page.querySelectorAll('.b-inbox-card')]
      .find((node) => node.dataset.inboxId === focusedId)?.focus({ preventScroll: true });
  }
  await load();
  timer = window.setInterval(() => load().catch(() => {}), 30_000);
  const off = [ctx.on?.('inbox.changed', () => load().catch(() => {}))].filter(Boolean);
  return { node: page, dispose: () => {
    disposed = true;
    ++generation;
    window.clearInterval(timer);
    off.forEach((dispose) => dispose());
  } };
}
