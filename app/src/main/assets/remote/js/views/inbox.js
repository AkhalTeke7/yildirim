/**
 * Inbox — announcements from the Yildirim team.
 *
 * The same list the phone's Inbox screen draws: `GET /api/inbox` returns it newest first,
 * and reading it here marks it read on the phone. Pictures are https links to the admin
 * Worker, loaded lazily through the paired phone's validated image relay.
 */

import { api } from '../api.js';
import { button, el, mono, pill, render, sectionLabel, state } from '../ui.js';
import { ADMIN_WORKER_ORIGIN, articleModal, parseArticle, workerImageSrc } from './inbox-article.js';

const REFRESH_MS = 30_000;
const dateFormat = new Intl.DateTimeFormat(undefined, { dateStyle: 'medium', timeStyle: 'short' });
const dateText = (value) => {
  const date = new Date(Number(value) * 1000);
  return Number(value) > 0 && Number.isFinite(date.getTime()) ? dateFormat.format(date) : '';
};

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
      el('div', { class: 'row row--wrap row--between' },
        mono(view.unread ? `${view.unread} unread` : 'All read'),
        el('div', { class: 'row' },
          button('Mark all read', {
            variant: 'ghost',
            icon: 'check',
            disabled: !view.unread,
            onClick: () => act(() => api.post('/api/inbox/read', { all: true })),
          }),
          button('Clear', { variant: 'quiet', icon: 'trash', onClick: () => act(() => api.del('/api/inbox')) }))),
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
    const preview = workerImageSrc(item.imageUrl, imageOrigin)
      || workerImageSrc(parseArticle(item.article, { workerOrigin: imageOrigin })?.hero?.imageUrl, imageOrigin);
    return el('article', {
      class: `inbox-card inbox-card--${item.level}${item.read ? '' : ' is-new'}`,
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
      el('div', { class: 'row row--wrap row--between' },
        el('h2', { class: 'inbox-card__title', text: item.title }),
        item.read ? null : pill('New')),
      el('p', { class: 'inbox-card__text', text: item.body }),
      // The "Open link" button moved into the article: the whole card opens the
      // message now, and whatever links it carries are the message's own buttons.
      mono(dateText(item.publishedAt))));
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
