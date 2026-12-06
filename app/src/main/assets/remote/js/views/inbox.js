/**
 * Inbox — announcements from the Yildirim team.
 *
 * The same list the phone's Inbox screen draws: `GET /api/inbox` returns it newest first,
 * and reading it here marks it read on the phone. Pictures are https links to the admin
 * Worker, loaded lazily through the paired phone's validated image relay.
 */

import { api } from '../api.js';
import { confirmAction, button, el, mono, pill, render, sectionLabel, state } from '../ui.js';
import { ADMIN_WORKER_ORIGIN, articleModal, parseArticle, workerImageSrc } from './inbox-article.js';
import { direction, excerpt, levelLabel, levelTone, timeText } from '../inbox-format.js';

const REFRESH_MS = 30_000;

export default async function inboxView(ctx, container, feature) {
  const page = el('div', { class: 'inbox-page' });
  let timer = 0;
  let disposed = false;
  let imageOrigin = ADMIN_WORKER_ORIGIN;

  render(container, header(feature), page);

  async function load({ quiet = false } = {}) {
    if (!quiet) render(page, state({ title: 'Loading announcements', spin: true }));
    try {
      paint(await api.get('/api/inbox'));
    } catch (error) {
      render(page, state({ title: 'Could not load the inbox', text: error.message, tone: 'error' }));
    }
  }

  async function act(call) {
    try {
      paint(await call());
    } catch (error) {
      render(page, state({ title: 'That did not work', text: error.message, tone: 'error' }));
    }
  }

  function paint(view) {
    imageOrigin = view.workerOrigin || ADMIN_WORKER_ORIGIN;
    if (!view.enabled) {
      render(page, state({ title: 'Unavailable', text: view.message }));
      return;
    }
    const focusedId = document.activeElement?.closest?.('.inbox-card')?.dataset.inboxId;
    const items = view.items || [];
    if (!items.length) {
      render(page, state({ title: 'No announcements yet', text: 'Messages from the Yildirim team show up here.' }));
      return;
    }
    render(page,
      el('div', { class: 'row row--wrap row--between inbox-toolbar' },
        el('div', { class: 'inbox-toolbar__count' },
          el('span', { class: `inbox-toolbar__dot${view.unread ? ' is-live' : ''}` }),
          mono(view.unread ? `${view.unread} unread` : 'All read')),
        el('div', { class: 'row' },
          button('Mark all read', {
            variant: 'ghost',
            icon: 'check',
            disabled: !view.unread,
            onClick: () => act(() => api.post('/api/inbox/read', { all: true })),
          }),
          button('Delete all', { variant: 'quiet', icon: 'trash', disabled: !items.length, onClick: async () => {
            if (await confirmAction({ title: 'Delete all announcements?', message: 'All messages will be removed from your inbox. This cannot be undone.', confirmLabel: 'Delete all' })) await act(() => api.del('/api/inbox'));
          } }))),
      el('div', { class: 'inbox-list' }, items.map(card)));
    if (focusedId) [...page.querySelectorAll('.inbox-card')]
      .find((node) => node.dataset.inboxId === focusedId)?.focus({ preventScroll: true });
  }

  // One panel at a time. Opening a card marks that message read through the same
  // endpoint the phone calls, so the list behind the overlay agrees with what the
  // user is reading.
  let live = null;
  function open(item) {
    live?.close();
    live = articleModal(item, {
      workerOrigin: imageOrigin,
      onRoute: (route) => ctx.go?.(route),
      onClose: () => {
        if (!disposed) [...page.querySelectorAll('.inbox-card')]
          .find((card) => card.dataset.inboxId === String(item.id))?.focus({ preventScroll: true });
      },
    });
    if (!item.read) {
      api.post('/api/inbox/read', { ids: [item.id] }).then((view) => {
        item.read = true;
        paint(view);
      }).catch(() => {
        // A failed read receipt must not keep the article from being read.
      });
    }
  }

  function card(item) {
    // Announcements can carry their only illustration in the article hero.
    // As in Bento, an invalid primary image may fall back to that trusted hero.
    const parsed = parseArticle(item.article, { workerOrigin: imageOrigin });
    const preview = workerImageSrc(item.imageUrl, imageOrigin)
      || workerImageSrc(parsed?.hero?.imageUrl, imageOrigin);
    const time = timeText(item.publishedAt);
    // A message is a title, one scannable line and a stamp — not the raw body.
    // The excerpt drops the article's markdown and cuts on a word boundary; the
    // relative time answers "is this new?" before the exact stamp does.
    const snippet = excerpt(item.body || parsed?.lead, 190);
    return el('article', {
      class: `inbox-card inbox-card--${levelTone(item.level)}${item.read ? '' : ' is-new'}`,
      tabindex: '0',
      role: 'button',
      'data-inbox-id': item.id,
      'aria-label': item.title,
      onClick: () => open(item),
      onKeydown: (event) => {
        if (event.key === 'Enter' || event.key === ' ') {
          event.preventDefault();
          open(item);
        }
      },
    },
    preview ? el('img', { class: 'inbox-card__image', src: preview, alt: item.title, loading: 'lazy', referrerpolicy: 'no-referrer' }) : null,
    el('div', { class: 'inbox-card__body' },
      // Eyebrow row: what kind of message, and whether it is new. The title is
      // the headline, the body a single scannable line, the meta a thin rule.
      el('div', { class: 'inbox-card__head' },
        el('span', { class: `inbox-card__flag inbox-card__flag--${levelTone(item.level)}`, text: levelLabel(item.level) }),
        el('span', { class: 'inbox-card__grow' }),
        item.read ? null : pill('New', 'pill--inbox-new')),
      el('h2', { class: 'inbox-card__title', text: item.title, dir: direction(item.title) }),
      snippet ? el('p', { class: 'inbox-card__text', text: snippet, dir: direction(snippet) }) : null,
      el('div', { class: 'inbox-card__meta' },
        time.relative ? el('span', { class: 'inbox-card__ago' }, mono(time.relative)) : null,
        time.exact ? el('span', { class: 'inbox-card__exact', text: time.exact, title: time.exact }) : null,
        el('span', { class: 'inbox-card__more', text: '›' }))));
  }

  await load();
  timer = window.setInterval(() => load({ quiet: true }), REFRESH_MS);
  return () => {
    disposed = true;
    window.clearInterval(timer);
    live?.close();
    live = null;
  };
}

function header(feature) {
  return el('div', { class: 'stack', style: { gap: '4px' } },
    sectionLabel(feature.rune || '𐰋', feature.title || 'Inbox'),
    el('div', { class: 'row row--wrap' },
      el('span', { class: 'hint grow', text: feature.summary || '' }),
      pill(`mirrors ${feature.screen || 'InboxScreen'}`)));
}
