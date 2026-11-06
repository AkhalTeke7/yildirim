/**
 * Inbox — announcements from the Yildirim team.
 *
 * The same list the phone's Inbox screen draws: `GET /api/inbox` returns it newest first,
 * and reading it here marks it read on the phone. Pictures are https links to the admin
 * Worker, loaded by the browser itself and lazily.
 */

import { api } from '../api.js';
import { button, el, mono, pill, render, sectionLabel, state } from '../ui.js';

const REFRESH_MS = 30_000;
const dateFormat = new Intl.DateTimeFormat(undefined, { dateStyle: 'medium', timeStyle: 'short' });

export default async function inboxView(ctx, container, feature) {
  const page = el('div', { class: 'inbox-page' });
  let timer = 0;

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
    if (!view.enabled) {
      render(page, state({ title: 'Unavailable', text: view.message }));
      return;
    }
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
  }

  function card(item) {
    const link = /^https:\/\//.test(item.url) ? item.url : '';
    return el('article', { class: `inbox-card inbox-card--${item.level}${item.read ? '' : ' is-new'}` },
      item.imageUrl
        ? el('img', { class: 'inbox-card__image', src: item.imageUrl, alt: item.title, loading: 'lazy', referrerpolicy: 'no-referrer' })
        : null,
      el('div', { class: 'inbox-card__body' },
        el('div', { class: 'row row--wrap row--between' },
          el('h2', { class: 'inbox-card__title', text: item.title }),
          item.read ? null : pill('New')),
        el('p', { class: 'inbox-card__text', text: item.body }),
        el('div', { class: 'row row--wrap row--between' },
          mono(dateFormat.format(new Date(item.publishedAt * 1000))),
          link
            ? el('a', { class: 'button', href: link, target: '_blank', rel: 'noopener noreferrer' }, el('span', { text: 'Open link' }))
            : null)));
  }

  await load();
  timer = window.setInterval(() => load({ quiet: true }), REFRESH_MS);
  return () => window.clearInterval(timer);
}

function header(feature) {
  return el('div', { class: 'stack', style: { gap: '4px' } },
    sectionLabel(feature.rune || '𐰋', feature.title || 'Inbox'),
    el('div', { class: 'row row--wrap' },
      el('span', { class: 'hint grow', text: feature.summary || '' }),
      pill(`mirrors ${feature.screen || 'InboxScreen'}`)));
}
