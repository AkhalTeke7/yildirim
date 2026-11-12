/**
 * Inbox — the phone's announcements, read receipts and article sheets.
 * `GET /api/inbox`, `POST /api/inbox/read`, `DELETE /api/inbox` are the same
 * calls Classic makes. The article grammar is shared `inbox-article.js`.
 */
import { api, report, getInbox, markInboxRead, clearInbox } from '../actions.js';
import { openInboxArticleSheet } from '../flows.js';
import { btn, chip, el, hint, label, mono, tile, titleRow } from '../kit.js';

const dateFormat = new Intl.DateTimeFormat(undefined, { dateStyle: 'medium', timeStyle: 'short' });
const imageSrc = (value) => /^(?:https?:|data:|blob:)/i.test(String(value || '')) ? value : api.url(value);

export default async function inboxView(ctx) {
  const page = el('div', { class: 'b-stack' });
  let view = null;
  let timer = 0;

  async function load() {
    view = await getInbox();
    paint();
  }
  async function act(call, message) {
    const answer = await report(ctx, call, message);
    if (answer.ok) { view = answer.result; paint(); }
  }
  function paint() {
    if (!view) return;
    if (!view.enabled) {
      page.replaceChildren(titleRow('Inbox'), tile({ wide: true, pad: 'lg' }, label('Unavailable'), hint(view.message || '')));
      return;
    }
    const items = view.items || [];
    page.replaceChildren(
      titleRow('Inbox', { right: chip(view.unread ? `${view.unread} unread` : 'all read', { sm: true, active: Boolean(view.unread) }) }),
      el('div', { class: 'b-row b-row--wrap' },
        btn('Mark all read', { sm: true, disabled: !view.unread, onClick: () => act(() => markInboxRead(), 'All marked read') }),
        btn('Clear', { sm: true, variant: 'quiet', onClick: () => act(() => clearInbox(), 'Inbox cleared') })),
      ...(items.length ? items.map((item) => tile({ tone: item.read ? '' : 'violet', wide: true, pad: 'lg', class: 'b-inbox-card',
        click: () => open(item) },
        el('div', { class: 'b-row b-row--between' },
          el('strong', { class: 'b-tile__value b-tile__value--md', text: item.title || 'Announcement' }),
          item.read ? null : chip('NEW', { sm: true, active: true })),
        item.imageUrl ? el('img', { src: imageSrc(item.imageUrl), alt: item.title || '', loading: 'lazy',
          style: { width: '100%', height: '180px', objectFit: 'cover', borderRadius: '14px' } }) : null,
        el('p', { class: 'b-inbox-excerpt', text: item.body || '' }),
        mono(dateFormat.format(new Date(Number(item.publishedAt || 0) * 1000))))) : [tile({ wide: true, pad: 'lg' },
          label('No announcements yet'), hint('Messages from the Yildirim team show up here.'))]));
  }
  function open(item) {
    openInboxArticleSheet(ctx, item, (next) => { if (next) { view = next; paint(); } });
  }
  const onReceipt = () => load().catch(() => {});
  window.addEventListener('inbox-receipt', onReceipt);
  await load();
  timer = window.setInterval(() => load().catch(() => {}), 30_000);
  const off = [ctx.on?.('inbox.changed', () => load().catch(() => {}))].filter(Boolean);
  return { node: page, dispose: () => {
    window.clearInterval(timer);
    window.removeEventListener('inbox-receipt', onReceipt);
    off.forEach((dispose) => dispose());
  } };
}
