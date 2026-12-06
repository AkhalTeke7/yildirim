/** Phone-style announcements, backed by the same inbox and read receipts. */
import { report, getInbox, markInboxRead, clearInbox } from '../actions.js';
import { openInboxArticleSheet } from '../flows.js';
import { ADMIN_WORKER_ORIGIN, parseArticle, workerImageSrc } from '../../views/inbox-article.js';
import { direction, excerpt, levelLabel, levelTone, timeText } from '../../inbox-format.js';
import { confirmSheet, btn, chip, el, hint, icon, label, mono, tile, titleRow } from '../kit.js';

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
    const time = timeText(item.publishedAt);
    // One line of running text, already stripped of the article's markdown and
    // cut on a word boundary — the old `slice(0, 160)` split words in half.
    const snippet = excerpt(item.body || parsed?.lead, 180);
    return tile({ tone, art: !item.read ? 'ab' : 'c', wide: true, pad: 'lg', class: 'b-inbox-card',
      attrs: { 'aria-label': `Open ${item.title || 'announcement'}${item.read ? '' : ', unread'}`, 'data-inbox-id': item.id },
      click: () => open(item) },
      el('div', { class: 'b-inbox-card__head' },
        el('span', { class: 'b-inbox-card__mark' }, icon('bell', 32)),
        el('span', { class: 'b-inbox-card__grow' }),
        chip(levelLabel(item.level).toUpperCase(), { sm: true, class: `b-inbox-card__level b-inbox-card__level--${levelTone(item.level)}` }),
        item.read ? null : chip('NEW', { sm: true, active: true })),
      preview ? el('img', { class: 'b-inbox-card__image', src: preview, alt: '',
        loading: 'lazy', referrerpolicy: 'no-referrer' }) : null,
      el('strong', { class: 'b-inbox-card__title', text: item.title || 'Announcement', dir: direction(item.title) }),
      snippet ? el('p', { class: 'b-inbox-excerpt', text: snippet, dir: direction(snippet) }) : null,
      el('div', { class: 'b-inbox-card__foot' },
        el('div', { class: 'b-inbox-card__stamp' },
          time.relative ? el('span', { class: 'b-inbox-card__ago' }, mono(time.relative)) : null,
          time.exact ? el('span', { class: 'b-inbox-card__exact' }, mono(time.exact)) : null),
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
        btn('Delete all', { sm: true, icon: 'trash', variant: 'ghost', disabled: !items.length,
          onClick: () => confirmSheet({ title: 'Delete all announcements?', text: 'All messages will be removed from your inbox. This cannot be undone.', confirmLabel: 'Delete all', onConfirm: () => act(() => clearInbox(), 'Inbox cleared') }) })),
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
