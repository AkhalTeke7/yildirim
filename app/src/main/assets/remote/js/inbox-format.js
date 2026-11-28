/**
 * How one announcement reads in a list — shared by the Classic inbox and Bento's.
 *
 * The list used to print the message body verbatim: `**bold**` and `[label](url)`
 * appeared as characters, a hard `slice(0, 160)` cut words in half, and a Persian
 * message sat left-aligned inside an English shell. The helpers here are the same
 * rules the phone's `InboxFormat` applies, so the four surfaces agree on what a
 * message looks like at a glance: one collapsed line of running text, a level the
 * reader understands, and a time that says "how long ago" before it says "when".
 */

/** The admin's severity as a word, not as a CSS hook. */
export function levelLabel(level) {
  switch (String(level || '').toLowerCase()) {
    case 'critical': return 'Critical';
    case 'warning': return 'Warning';
    default: return 'Update';
  }
}

/** `diag` is the tone the surface paints the label with. */
export function levelTone(level) {
  switch (String(level || '').toLowerCase()) {
    case 'critical': return 'critical';
    case 'warning': return 'warning';
    default: return 'info';
  }
}

/**
 * A message body as one line of running text.
 *
 * Markdown and stray HTML are removed rather than shown, whitespace is collapsed,
 * and a cut happens on a word boundary — never mid-word, and never with the
 * remaining punctuation dangling before the ellipsis.
 */
export function excerpt(body, limit = 180) {
  const text = String(body ?? '')
    // Pictures contribute nothing to a one-line preview; links keep their words.
    .replace(/!\[[^\]]*]\([^)]*\)/g, ' ')
    .replace(/\[([^\]]+)]\([^)]*\)/g, '$1')
    .replace(/<[^>]+>/g, ' ')
    .replace(/^#{1,6}\s*/gm, '')
    .replace(/^[>|]\s?/gm, '')
    .replace(/[*_`~]{1,3}/g, '')
    .replace(/\s+/g, ' ')
    .trim();
  if (text.length <= limit) return text;
  const cut = text.lastIndexOf(' ', limit);
  const head = text.slice(0, cut > limit / 2 ? cut : limit).replace(/[\s,.;:،؛-]+$/u, '');
  return `${head}…`;
}

const RTL = /[\u0590-\u05FF\u0600-\u06FF\u0750-\u077F\uFB50-\uFDFF\uFE70-\uFEFF]/;

/**
 * True when the *first* strong character is Persian/Arabic — used for `dir`.
 * First-strong, not "contains": "iPhone عرض شد" is an English sentence quoting
 * Persian, and must not be flipped just because it mentions it.
 */
export function isRtl(text) {
  const first = String(text ?? '').match(/\p{L}/u);
  return Boolean(first && RTL.test(first[0]));
}

/** The text's own direction, so a Persian message is not forced into an LTR box. */
export function direction(text) {
  return isRtl(text) ? 'rtl' : 'auto';
}

const shortDate = new Intl.DateTimeFormat(undefined, { day: 'numeric', month: 'short' });
const fullStamp = new Intl.DateTimeFormat(undefined, { dateStyle: 'medium', timeStyle: 'short' });

const toDate = (publishedAt) => {
  const seconds = Number(publishedAt);
  const date = new Date(seconds * 1000);
  return seconds > 0 && Number.isFinite(date.getTime()) ? date : null;
};

/** "just now", "4m ago", "3h ago", "2d ago", then the day it was sent. */
export function ago(publishedAt, now = Date.now()) {
  const date = toDate(publishedAt);
  if (!date) return '';
  const seconds = Math.max(0, Math.floor((now - date.getTime()) / 1000));
  if (seconds < 60) return 'just now';
  if (seconds < 3600) return `${Math.floor(seconds / 60)}m ago`;
  if (seconds < 86_400) return `${Math.floor(seconds / 3600)}h ago`;
  if (seconds < 7 * 86_400) return `${Math.floor(seconds / 86_400)}d ago`;
  return shortDate.format(date);
}

/** The exact stamp, for the `title` of the relative one. */
export function stamp(publishedAt) {
  const date = toDate(publishedAt);
  return date ? fullStamp.format(date) : '';
}

/** Both halves of a meta line: relative first, exact second. */
export function timeText(publishedAt, now = Date.now()) {
  const relative = ago(publishedAt, now);
  const exact = stamp(publishedAt);
  return { relative, exact, label: exact ? `${relative} · ${exact}` : relative };
}
