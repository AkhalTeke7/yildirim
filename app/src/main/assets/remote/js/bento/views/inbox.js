/**
 * Inbox — kit 24. Two counters, an unread hero card with a flower bell and a
 * Persian title, and the quiet read card. The article sheet is not in the kit;
 * it is drawn with the same tiles and the Vazirmatn face.
 */

import { getInbox, markInboxRead, clearInbox, SAMPLE } from '../data.js';
import {
  btn, chip, circleBtn, el, flower, hint, icon, label, openSheet, render, tile, titleRow,
} from '../kit.js';

export default async function inboxView(ctx) {
  const view = await getInbox();
  const page = el('div', { class: 'b-stack' });
  const content = el('div', { class: 'b-stack' });
  let items = view.items?.length ? view.items : SAMPLE.inbox.items;

  function card(item) {
    const unread = !item.read;
    return tile({
      tone: unread ? 'violet' : '', wide: true, art: unread ? 'ab' : 'c', pad: 'lg',
      click: () => openArticle(item),
    },
      el('div', { class: 'b-row b-row--between' },
        flower({ glyphIcon: 'bell', color: unread ? 'var(--accent)' : 'var(--surface-2)', size: 46,
          glyphColor: 'var(--on-accent)' }),
        unread ? chip('NEW', { sm: true, active: true }) : null),
      el('div', { class: 'b-fa b-fa--title', style: { marginTop: '30px' }, text: item.title || 'آپدیت' }),
      el('p', { class: 'b-fa b-hint', text: item.summary || item.body || '' }),
      el('div', { class: 'b-row b-row--between', style: { marginTop: '14px' } },
        hint(item.date || ''),
        circleBtn('chevronRight', { size: 'sm', variant: 'plain', label: 'Read announcement' })));
  }

  function openArticle(item) {
    openSheet({
      eyebrow: 'Announcement', title: item.title || 'آپدیت',
      body: el('div', { class: 'b-stack' },
        tile({ tone: 'violet', wide: true, art: 'ab', pad: 'lg' },
          el('div', { class: 'b-row', style: { gap: '12px' } },
            flower({ glyphIcon: 'bell', color: 'var(--accent)', size: 48 }),
            el('span', { class: 'b-fa b-fa--title', text: item.title || 'آپدیت' })),
          hint(item.date || '')),
        tile({ wide: true, pad: 'lg' },
          el('p', { class: 'b-fa b-hint', style: { fontSize: '15px' }, text: item.body || item.summary || '' })),
        btn('Mark as read', { icon: 'check', wide: true, onClick: async () => {
          const result = await markInboxRead([item.id]);
          item.read = true;
          if (!result.error && result.items) items = result.items;
          ctx.closeSheet();
          repaint();
        } })),
    });
  }

  function repaint() {
    const unread = items.filter((item) => !item.read).length;
    render(page,
      titleRow('Inbox', { right: chip('Clear all', { sm: true, onClick: async () => {
        const result = await clearInbox();
        items = result.items?.length ? result.items : [];
        repaint();
        ctx.toast(result.error || 'Inbox cleared', { tone: result.error ? 'error' : 'ok' });
      } }) }),
      el('div', { class: 'b-grid' },
        tile({ tone: 'lime', art: 'abc', pad: 'lg' }, label('Unread'),
          el('span', { class: 'b-tile__value b-tile__value--xl', text: String(unread) })),
        tile({ tone: 'navy', art: 'b', pad: 'lg' }, label('Total'),
          el('span', { class: 'b-tile__value b-tile__value--xl', text: String(items.length) }))),
      content);
    render(content, items.length
      ? el('div', { class: 'b-list' }, ...items.map(card))
      : tile({ wide: true, pad: 'lg' }, label('Announcements'),
          hint('Messages from the Yildirim team show up here.')));
  }

  repaint();
  if (ctx.parts[0] === 'article' && items[0]) openArticle(items[0]);
  return page;
}
