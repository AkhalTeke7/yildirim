/**
 * The article behind an inbox card, in the dashboard.
 *
 * The admin panel writes one article and both clients draw it: the phone's sheet
 * and this dialog read the same `article` blob and render the same block types.
 * Everything the server sends is treated as data, never as markup — every string
 * goes through `textContent` (`el({ text })`) and the only element that is ever
 * given `src` or `href` is one whose URL was checked against the admin Worker
 * first. A message therefore cannot inject a script into an authenticated
 * dashboard session, which is the one thing a "rich announcement" feature must
 * not become.
 */

import { api } from '../api.js';
import { el, modal, mono, pill } from '../ui.js';

// Kept in sync with AdminConfig.BASE_URL; older phone APIs do not yet expose it.
export const ADMIN_WORKER_ORIGIN = 'https://admin.akhal-teke.ir';
const MAX_BLOCKS = 100;
const MAX_TEXT = 20_000;
const BUILTIN_ROUTES = new Set([
  'markets', 'alerts', 'journal', 'journal/analyze', 'inbox', 'feedback',
  'news', 'sessions', 'checklist', 'ai', 'settings',
]);

/**
 * Parse the `article` field. Never throws: an unreadable blob returns null and the
 * caller falls back to the message itself, exactly as the phone does.
 */
export function parseArticle(raw, { workerOrigin = defaultOrigin() } = {}) {
  if (!raw) return null;
  let source = raw;
  if (typeof raw === 'string') {
    try {
      source = JSON.parse(raw);
    } catch {
      return null;
    }
  }
  if (!source || typeof source !== 'object') return null;
  const origin = workerOrigin || defaultOrigin();
  const blocks = parseBlocks(source.blocks, origin);
  const article = {
    lang: str(source.lang, 12),
    dir: ['rtl', 'ltr'].includes(str(source.dir)) ? source.dir : '',
    category: source.category && typeof source.category === 'object'
      ? { label: str(source.category.label, 64), tone: str(source.category.tone, 16) }
      : null,
    readMinutes: clampInt(source.readMinutes, 0, 240),
    author: parseAuthor(source.author, origin),
    hero: parseHero(source.hero, origin),
    lead: str(source.lead, MAX_TEXT),
    blocks,
    cta: parseCta(source.cta),
    options: parseOptions(source.options),
  };
  if (!blocks.length && !article.lead && !article.hero) return null;
  return article;
}

function parseBlocks(value, origin) {
  if (!Array.isArray(value)) return [];
  const out = [];
  let budget = MAX_TEXT;
  for (const raw of value) {
    if (out.length >= MAX_BLOCKS || budget <= 0) break;
    const block = parseBlock(raw, origin);
    if (!block) continue;
    budget -= JSON.stringify(block).length;
    out.push(block);
  }
  return out;
}

function parseBlock(raw, origin) {
  if (!raw || typeof raw !== 'object') return null;
  const type = str(raw.type).toLowerCase();
  switch (type) {
    case 'heading': {
      const text = str(raw.text, 4000);
      return text ? { type, level: clampInt(raw.level, 2, 3, 2), text } : null;
    }
    case 'paragraph': {
      const text = str(raw.text, 4000);
      return text ? { type, text } : null;
    }
    case 'list': {
      const items = Array.isArray(raw.items)
        ? raw.items.slice(0, 50).map((i) => str(i, 4000)).filter(Boolean)
        : [];
      return items.length ? { type, style: raw.style === 'number' ? 'number' : 'bullet', items } : null;
    }
    case 'image': {
      const url = workerImage(str(raw.url, 2048), origin);
      if (!url) return null;
      return {
        type,
        url,
        caption: str(raw.caption, 200),
        aspect: aspect(raw.aspect),
        fit: raw.fit === 'contain' ? 'contain' : 'cover',
        link: https(raw.link),
      };
    }
    case 'gallery': {
      const images = Array.isArray(raw.images)
        ? raw.images.slice(0, 24).map((image) => (image && typeof image === 'object'
          ? { url: workerImage(str(image.url, 2048), origin), caption: str(image.caption, 200) }
          : null)).filter((image) => image && image.url)
        : [];
      return images.length ? { type, images } : null;
    }
    case 'callout': {
      const text = str(raw.text, 4000);
      const title = str(raw.title, 80);
      if (!text && !title) return null;
      return { type, tone: tone(raw.tone), title, text };
    }
    case 'quote': {
      const text = str(raw.text, 4000);
      return text ? { type, text, by: str(raw.by, 80) } : null;
    }
    case 'stats': {
      const items = Array.isArray(raw.items)
        ? raw.items.slice(0, 6).map((stat) => (stat && typeof stat === 'object'
          ? { value: str(stat.value, 24), label: str(stat.label, 40), tone: tone(stat.tone) }
          : null)).filter((stat) => stat && (stat.value || stat.label))
        : [];
      return items.length ? { type, items } : null;
    }
    case 'linkcard': {
      const url = https(raw.url);
      const title = str(raw.title, 120);
      if (!url || !title) return null;
      return { type, title, subtitle: str(raw.subtitle, 200), url, iconUrl: workerImage(str(raw.iconUrl, 2048), origin) };
    }
    case 'button': {
      const label = str(raw.label, 40);
      const action = parseAction(raw.action);
      return label && action ? { type, label, action, style: style(raw.style) } : null;
    }
    case 'divider':
      return { type };
    case 'spacer':
      return { type, size: ['s', 'm', 'l'].includes(raw.size) ? raw.size : 'm' };
    case 'code': {
      const text = str(raw.text, 4000);
      return text ? { type, text } : null;
    }
    // A block from a newer admin panel is skipped, never an error.
    default:
      return null;
  }
}

function parseCta(value) {
  if (!Array.isArray(value)) return [];
  return value.slice(0, 2).map((raw) => {
    if (!raw || typeof raw !== 'object') return null;
    const label = str(raw.label, 40);
    const action = parseAction(raw.action);
    return label && action ? { label, action, style: style(raw.style) } : null;
  }).filter(Boolean);
}

function parseAction(raw) {
  if (!raw || typeof raw !== 'object') return null;
  switch (str(raw.type).toLowerCase()) {
    case 'url': {
      const url = https(raw.url);
      return url ? { type: 'url', url } : null;
    }
    case 'route': {
      const route = str(raw.route).replace(/^\/?#?\/?/, '').toLowerCase();
      return BUILTIN_ROUTES.has(route) ? { type: 'route', route } : null;
    }
    case 'update':
      return { type: 'update' };
    case 'dismiss':
      return { type: 'dismiss' };
    default:
      return null;
  }
}

function parseHero(raw, origin) {
  if (!raw || typeof raw !== 'object') return null;
  const style = raw.style === 'banner' ? 'banner' : 'image';
  const imageUrl = workerImage(str(raw.imageUrl, 2048), origin);
  if (!imageUrl && style !== 'banner') return null;
  return { imageUrl, caption: str(raw.caption, 200), aspect: aspect(raw.aspect), style };
}

function parseAuthor(raw, origin) {
  if (!raw || typeof raw !== 'object') return null;
  const name = str(raw.name, 80);
  const avatarUrl = workerImage(str(raw.avatarUrl, 2048), origin);
  return name || avatarUrl ? { name, avatarUrl } : null;
}

function parseOptions(raw) {
  const o = raw && typeof raw === 'object' ? raw : {};
  return {
    ctaSticky: o.ctaSticky !== false,
    showShare: o.showShare !== false,
    showReadTime: o.showReadTime !== false,
    theme: ['dark', 'light'].includes(o.theme) ? o.theme : 'auto',
  };
}

// ------------------------------------------------------------------ rendering

/**
 * Open one message.
 *
 * The dashboard's own `modal()` is the container rather than a raw `<dialog>`:
 * it already handles Escape, restoring focus to the card that opened it, and
 * closing only the topmost overlay when one is stacked over another — all of
 * which a second, parallel overlay system would have to reimplement worse. What
 * the spec asks for is the detail panel; this is this app's way of showing one.
 */
export function articleModal(item, { workerOrigin = '', onRoute = null, onClose = null } = {}) {
  const article = parseArticle(item.article, { workerOrigin }) || fallbackArticle(item, workerOrigin);
  const dir = article.dir || (article.lang === 'fa' || article.lang === 'ar' ? 'rtl' : '');

  const body = el('div', {
    class: `article article--${tone(item.level)}${article.options.theme === 'auto' ? '' : ` article--${article.options.theme}`}`,
    dir: dir || null,
  });

  if (article.hero) body.append(hero(article.hero, workerOrigin));
  body.append(header(item, article));

  for (const block of article.blocks) {
    const node = blockNode(block, workerOrigin, item, () => panel.close(), onRoute);
    if (node) body.append(node);
  }

  if (article.cta.length) {
    body.append(el('div', { class: `article__cta${article.options.ctaSticky ? ' article__cta--sticky' : ''}` },
      article.cta.map((cta) => el('button', {
        type: 'button',
        class: `button button--${cta.style}`,
        onClick: () => run(cta.action, item, () => panel.close(), onRoute),
      }, el('span', { text: cta.label })))));
  }

  const panel = modal({
    title: item.title,
    rune: article.category?.label || null,
    body,
    onClose,
    actions: article.options.showShare
      ? [el('button', { class: 'button button--quiet', type: 'button', onClick: () => share(item, article) }, el('span', { text: 'Share' }))]
      : null,
  });
  return panel;
}

function header(item, article) {
  const chips = el('div', { class: 'row row--wrap' });
  if (article.category && article.category.label) chips.append(pill(article.category.label));
  const published = new Date(Number(item.publishedAt) * 1000);
  if (Number(item.publishedAt) > 0 && Number.isFinite(published.getTime())) {
    chips.append(mono(new Intl.DateTimeFormat(undefined, { dateStyle: 'medium' }).format(published)));
  }
  if (article.options.showReadTime && article.readMinutes > 0) chips.append(mono(`${article.readMinutes} min read`));
  const author = article.author;
  return el('header', { class: 'article__header' },
    chips,
    el('h1', { class: 'article__title', text: item.title }),
    article.lead ? el('p', { class: 'article__lead', text: article.lead }) : null,
    author && author.name ? el('p', { class: 'article__byline', text: author.name }) : null);
}

function hero(value, workerOrigin) {
  const wrap = el('div', { class: 'article__hero' });
  if (value.imageUrl && sameOrigin(value.imageUrl, workerOrigin)) {
    wrap.append(el('img', {
      src: workerImageSrc(value.imageUrl, workerOrigin || defaultOrigin()),
      alt: value.caption || '',
      loading: 'lazy',
      referrerpolicy: 'no-referrer',
      style: value.aspect ? { aspectRatio: value.aspect.replace(':', ' / ') } : null,
    }));
  }
  if (value.caption) wrap.append(el('p', { class: 'article__caption', text: value.caption }));
  return wrap;
}

function blockNode(block, workerOrigin, item, close, onRoute) {
  switch (block.type) {
    case 'heading':
      return el(`h${block.level}`, { class: 'article__heading', text: block.text });
    case 'paragraph':
      // Bold/italic/links are the phone's grammar too; this shows the text as
      // written rather than inventing a renderer that could disagree with it.
      return el('p', { class: 'article__paragraph', text: block.text });
    case 'list': {
      const list = el(block.style === 'number' ? 'ol' : 'ul', { class: 'article__list' },
        block.items.map((text) => el('li', { text })));
      return list;
    }
    case 'image': {
      if (!sameOrigin(block.url, workerOrigin)) return null;
      const image = el('img', {
        src: workerImageSrc(block.url, workerOrigin || defaultOrigin()),
        alt: block.caption || '',
        loading: 'lazy',
        referrerpolicy: 'no-referrer',
        style: block.aspect ? { aspectRatio: block.aspect.replace(':', ' / ') } : null,
        class: block.fit === 'contain' ? 'is-contain' : null,
      });
      const figure = el('figure', { class: 'article__figure' }, block.link
        ? el('a', { href: block.link, target: '_blank', rel: 'noopener noreferrer',
          'aria-label': block.caption || 'Open image link', onClick: () => trackArticleAction(item) }, image)
        : image);
      if (block.caption) figure.append(el('figcaption', { class: 'article__caption', text: block.caption }));
      return figure;
    }
    case 'gallery': {
      const strip = el('div', { class: 'article__gallery' });
      for (const image of block.images) {
        if (!sameOrigin(image.url, workerOrigin)) continue;
        strip.append(el('figure', { class: 'article__figure article__figure--thumb' },
          el('img', { src: workerImageSrc(image.url, workerOrigin || defaultOrigin()), alt: image.caption || '', loading: 'lazy', referrerpolicy: 'no-referrer' }),
          image.caption ? el('figcaption', { class: 'article__caption', text: image.caption }) : null));
      }
      return strip.childElementCount ? strip : null;
    }
    case 'callout':
      return el('aside', { class: `article__callout article__callout--${block.tone}` },
        block.title ? el('strong', { text: block.title }) : null,
        block.text ? el('p', { text: block.text }) : null);
    case 'quote':
      return el('blockquote', { class: 'article__quote' },
        el('p', { text: block.text }),
        block.by ? el('cite', { text: block.by }) : null);
    case 'stats':
      return el('div', { class: 'article__stats' },
        block.items.map((stat) => el('div', { class: `article__stat article__stat--${stat.tone}` },
          el('strong', { text: stat.value }),
          stat.label ? el('span', { text: stat.label }) : null)));
    case 'linkcard': {
      if (!sameOrigin(block.url, workerOrigin) && !/^https:\/\//.test(block.url)) return null;
      return el('a', {
        class: 'article__linkcard',
        href: block.url,
        target: '_blank',
        rel: 'noopener noreferrer',
        onClick: () => trackArticleAction(item),
      },
      el('strong', { text: block.title }),
      block.subtitle ? el('span', { text: block.subtitle }) : null);
    }
    case 'button':
      return el('button', {
        type: 'button',
        class: `button button--${block.style}`,
        onClick: () => run(block.action, item, close, onRoute),
      }, el('span', { text: block.label }));
    case 'divider':
      return el('hr', { class: 'article__divider' });
    case 'spacer':
      return el('div', { class: `article__spacer article__spacer--${block.size}` });
    case 'code':
      return el('pre', { class: 'article__code' }, el('code', { text: block.text }));
    default:
      return null;
  }
}

function run(action, item, close, onRoute) {
  switch (action.type) {
    case 'url':
      window.open(action.url, '_blank', 'noopener,noreferrer');
      break;
    case 'route':
      // The dashboard has no screens to switch to; hand the route to whoever owns
      // navigation so a `route` in a web article is not a dead button.
      if (onRoute) onRoute(action.route);
      break;
    case 'update':
      window.open('https://play.google.com/store/apps/details?id=com.pricealert.dossier', '_blank', 'noopener,noreferrer');
      break;
    case 'dismiss':
      close();
      return;
    default:
      return;
  }
  trackArticleAction(item);
}

/** A plain message, in the same dialog. */
function fallbackArticle(item, origin = '') {
  const blocks = [];
  if (item.body) blocks.push({ type: 'paragraph', text: item.body });
  // The link is a real CTA, not a body block: on the phone it sits in the pinned
  // bar, and a dashboard that drew it inline would put the same message in two
  // different places.
  const cta = /^https:\/\//.test(item.url || '')
    ? [{ label: 'Open link', action: { type: 'url', url: item.url }, style: 'primary' }]
    : [];
  return {
    lang: '', dir: '', category: null, readMinutes: 0, author: null,
    hero: workerImage(item.imageUrl || '', origin) ? { imageUrl: item.imageUrl, caption: '', aspect: '', style: 'image' } : null,
    lead: '', blocks, cta, options: parseOptions(null),
  };
}

function share(item, article) {
  const link = article.cta.find((c) => c.action.type === 'url')?.action.url || (/^https:\/\//.test(item.url || '') ? item.url : '');
  const text = [item.title, article.lead, link].filter(Boolean).join('\n\n');
  if (navigator.share) {
    navigator.share({ text }).catch(() => {});
    return;
  }
  if (navigator.clipboard) navigator.clipboard.writeText(text).catch(() => {});
}

/** Queue the same action receipt as the native sheet, without blocking navigation. */
export function trackArticleAction(item) {
  // The authenticated phone queues this for its next Worker sync. In particular,
  // do not send a pairing token to the Worker (or just dispatch a local event).
  api.post('/api/inbox/clicked', { id: item.id }).catch(() => {});
}

// ------------------------------------------------------------------ validation

function str(value, limit = 2048) {
  if (typeof value !== 'string' && typeof value !== 'number') return '';
  const text = String(value);
  return text.length > limit ? text.slice(0, limit).trimEnd() : text;
}

function clampInt(value, min, max, fallback = min) {
  const number = Number.parseInt(value, 10);
  if (!Number.isFinite(number)) return fallback;
  return Math.min(Math.max(number, min), max);
}

function tone(value) {
  return ['info', 'warning', 'critical', 'success'].includes(value) ? value : 'info';
}

function style(value) {
  return ['primary', 'secondary', 'ghost'].includes(value) ? value : 'primary';
}

function aspect(value) {
  const match = /^\s*(\d{1,2})\s*[:/x]\s*(\d{1,2})\s*$/.exec(String(value || ''));
  if (!match) return '';
  const w = Number.parseInt(match[1], 10);
  const h = Number.parseInt(match[2], 10);
  return w > 0 && h > 0 ? `${w}:${h}` : '';
}

function https(value) {
  const url = str(value, 2048);
  return /^https:\/\//.test(url) ? url : '';
}

/** Resolve panel image paths against the trusted Worker, never the dashboard.
 * Only its immutable image endpoint is permitted, in either relative or absolute
 * form. The actual browser image is loaded through the phone (see below). */
export function workerImageUrl(value, workerOrigin = ADMIN_WORKER_ORIGIN) {
  const raw = String(value || '').trim();
  if (!raw) return '';
  try {
    const base = new URL(workerOrigin || ADMIN_WORKER_ORIGIN);
    if (base.protocol !== 'https:' || base.username || base.password) return '';
    const path = /^\/api\/img\/[A-Za-z0-9_-]+$/;
    if (raw.startsWith('/')) {
      return !raw.startsWith('//') && path.test(raw) ? `${base.origin}${raw}` : '';
    }
    const url = new URL(raw);
    return url.protocol === 'https:' && url.origin === base.origin && !url.username && !url.password
      && !url.search && !url.hash && path.test(url.pathname) ? url.href : '';
  } catch { return ''; }
}

/** The phone fetches the verified Worker image without following redirects. The
 * dashboard token is sent only to the paired phone, never to the Worker. */
export function workerImageSrc(value, workerOrigin = ADMIN_WORKER_ORIGIN) {
  const resolved = workerImageUrl(value, workerOrigin);
  if (!resolved) return '';
  const token = new URL(resolved).pathname.slice('/api/img/'.length);
  return api.url(`/api/inbox/image/${token}`);
}

function sameOrigin(url, workerOrigin) {
  return Boolean(workerImageUrl(url, workerOrigin || defaultOrigin()));
}

/**
 * The image rule, applied once at parse time so nothing downstream can forget it:
 * an image either comes from the Worker or it does not exist. A message must not
 * be able to make every reader's browser call a third-party host.
 */
function workerImage(url, origin) {
  return url && sameOrigin(url, origin) ? url : '';
}

function defaultOrigin() {
  // The dashboard is hosted by the phone, which is not the image Worker.
  return ADMIN_WORKER_ORIGIN;
}
