/**
 * Validation for the `article` field — the block document an inbox message can
 * carry instead of a few lines of body text.
 *
 * This runs on save, in the Worker, and it is strict on purpose: the panel is the
 * only writer, so anything wrong here is a bug in the panel or a hand-crafted
 * request, and both should be a 400 in the admin's face rather than a sheet that
 * opens empty on a stranger's phone. The app's own parser is deliberately the
 * opposite — forgiving, because it has to survive a *newer* server — but that
 * tolerance must not be the thing that catches mistakes.
 *
 * Rules, matching what the app renders:
 *   - only known block types; an unknown one is an error here, not dropped later
 *   - only https links, and images only on this Worker (`/api/img/<token>`)
 *   - no HTML: every string is text, and a string containing a tag is refused so
 *     the mistake surfaces at save rather than as literal `<b>` in the article
 *   - at most 100 blocks and 20 000 characters of text
 *   - at most two CTAs; `route` actions limited to screens the app declares
 */

const MAX_ARTIFACT_BLOCKS = 100;
const MAX_ARTIFACT_TEXT = 20000;
const MAX_ARTIFACT_BYTES = 120000;
const MAX_CTA = 2;

/** Every block type the app knows how to draw. */
const BLOCK_TYPES = new Set([
  'heading', 'paragraph', 'list', 'image', 'gallery', 'callout', 'quote',
  'stats', 'linkcard', 'button', 'divider', 'spacer', 'code',
]);

const TONES = new Set(['info', 'warning', 'critical', 'success']);
const STAT_TONES = new Set(['info', 'warning', 'critical', 'success', 'up', 'down']);
const STYLES = new Set(['primary', 'secondary', 'ghost']);
const SPACERS = new Set(['s', 'm', 'l']);
const THEMES = new Set(['auto', 'dark', 'light']);

/**
 * Screens the app can navigate to — kept identical to `ArticleParser.NAV_ROUTES`
 * in the Android app and to the `composable(...)` destinations in AppScaffold.
 * `tools/tests/check-inbox-article.py` fails if the app's copy drifts from its
 * navigation host; this copy is checked against the app's list by
 * `tools/tests/inbox-article-worker.mjs`.
 */
const ROUTES = new Set([
  'markets', 'alerts', 'journal', 'journal/analyze', 'inbox', 'feedback',
  'news', 'sessions', 'checklist', 'ai', 'settings',
]);

const TEXT_LIMITS = {
  heading: 4000, paragraph: 4000, list: 4000, quote: 4000, code: 4000,
  callout: 4000, caption: 200, title: 120, subtitle: 200, label: 40,
  by: 80, value: 24, statLabel: 40, category: 64, author: 80, lead: 20000,
};

const HEX = /^#([0-9a-fA-F]{3}|[0-9a-fA-F]{6})$/;

class ArticleError extends Error {}
const bad = (message) => {
  throw new ArticleError(message);
};

/**
 * Validate and normalise an article. Returns the JSON string to store, or null
 * when the message has no article.
 *
 * `origin` is the Worker's own origin, used to reject images that point anywhere
 * else: the app refuses those at render time, and a panel that happily saved one
 * would produce an article whose picture silently never appears.
 */
export function validateArticle(raw, origin = '') {
  if (raw === undefined || raw === null || raw === '') return null;
  let source = raw;
  if (typeof raw === 'string') {
    if (!raw.trim()) return null;
    try {
      source = JSON.parse(raw);
    } catch {
      bad('article: JSON نامعتبر است.');
    }
  }
  if (!source || typeof source !== 'object' || Array.isArray(source)) bad('article باید یک آبجکت باشد.');

  const article = {
    v: 1,
    lang: text(source.lang, 12, 'lang'),
    dir: optional(source.dir, ['rtl', 'ltr'], 'dir'),
    category: source.category && typeof source.category === 'object'
      ? { label: requiredText(source.category.label, TEXT_LIMITS.category, 'category.label'), tone: optional(source.category.tone, [...TONES], 'category.tone') }
      : null,
    readMinutes: clamp(source.readMinutes, 0, 240, 'readMinutes'),
    author: source.author && typeof source.author === 'object'
      ? { name: text(source.author.name, TEXT_LIMITS.author, 'author.name'), avatarUrl: image(source.author.avatarUrl, origin, 'author.avatarUrl') }
      : null,
    hero: hero(source.hero, origin),
    lead: text(source.lead, TEXT_LIMITS.lead, 'lead'),
    blocks: blocks(source.blocks, origin),
    cta: cta(source.cta, origin),
    options: options(source.options),
  };
  if (article.category && !article.category.label) article.category = null;
  if (article.author && !article.author.name && !article.author.avatarUrl) article.author = null;
  if (!article.blocks.length && !article.lead && !article.hero) {
    bad('article خالی است: حداقل یک بلوک، لید یا هدر لازم است.');
  }

  const json = JSON.stringify(article);
  if (json.length > MAX_ARTIFACT_BYTES) {
    bad(`article بیش از حد بزرگ است (${json.length} > ${MAX_ARTIFACT_BYTES} بایت).`);
  }
  return json;
}

/* ------------------------------------------------------------------ blocks */

function blocks(value, origin) {
  if (value === undefined || value === null) return [];
  if (!Array.isArray(value)) bad('blocks باید آرایه باشد.');
  if (value.length > MAX_ARTIFACT_BLOCKS) bad(`حداکثر ${MAX_ARTIFACT_BLOCKS} بلوک مجاز است (${value.length}).`);
  let budget = MAX_ARTIFACT_TEXT;
  return value.map((raw, index) => {
    const parsed = block(raw, index, origin);
    budget -= JSON.stringify(parsed).length;
    if (budget < 0) bad(`متن article بیش از ${MAX_ARTIFACT_TEXT} کاراکتر است.`);
    return parsed;
  }).filter(Boolean);
}

function block(raw, index, origin) {
  if (!raw || typeof raw !== 'object') bad(`blocks[${index}] آبجکت نیست.`);
  const type = String(raw.type || '').toLowerCase();
  if (!BLOCK_TYPES.has(type)) bad(`blocks[${index}]: نوع «${type}» شناخته نمی‌شود.`);
  const where = (f) => `blocks[${index}].${f}`;

  switch (type) {
    case 'heading': {
      const t = requiredText(raw.text, TEXT_LIMITS.heading, where('text'));
      return { type, level: raw.level === 3 ? 3 : 2, text: t };
    }
    case 'paragraph':
      return { type, text: requiredText(raw.text, TEXT_LIMITS.paragraph, where('text')) };
    case 'list': {
      if (!Array.isArray(raw.items)) bad(`${where('items')} باید آرایه باشد.`);
      const items = raw.items.slice(0, 50).map((item, i) => requiredText(item, TEXT_LIMITS.list, `${where('items')}[${i}]`));
      if (!items.length) bad(`${where('items')} خالی است.`);
      return { type, style: raw.style === 'number' ? 'number' : 'bullet', items };
    }
    case 'image': {
      const url = requiredImage(raw.url, origin, where('url'));
      return {
        type, url,
        caption: text(raw.caption, TEXT_LIMITS.caption, where('caption')),
        aspect: aspect(raw.aspect, where('aspect')),
        fit: raw.fit === 'contain' ? 'contain' : 'cover',
        link: optionalLink(raw.link, where('link')),
      };
    }
    case 'gallery': {
      if (!Array.isArray(raw.images) || !raw.images.length) bad(`${where('images')} باید آرایه‌ای ناتهی باشد.`);
      return {
        type,
        images: raw.images.slice(0, 24).map((image, i) => {
          if (!image || typeof image !== 'object') bad(`${where('images')}[${i}] آبجکت نیست.`);
          return {
            url: requiredImage(image.url, origin, `${where('images')}[${i}].url`),
            caption: text(image.caption, TEXT_LIMITS.caption, `${where('images')}[${i}].caption`),
          };
        }),
      };
    }
    case 'callout': {
      const t = text(raw.text, TEXT_LIMITS.callout, where('text'));
      const title = text(raw.title, TEXT_LIMITS.label, where('title'));
      if (!t && !title) bad(`${where('text')} و ${where('title')} هر دو خالی‌اند.`);
      return { type, tone: optional(raw.tone, [...TONES], where('tone')) || 'info', title, text: t };
    }
    case 'quote': {
      const t = requiredText(raw.text, TEXT_LIMITS.quote, where('text'));
      return { type, text: t, by: text(raw.by, TEXT_LIMITS.by, where('by')) };
    }
    case 'stats': {
      if (!Array.isArray(raw.items) || !raw.items.length) bad(`${where('items')} باید آرایه‌ای ناتهی باشد.`);
      if (raw.items.length > 6) bad(`${where('items')} حداکثر ۶ مورد.`);
      return {
        type,
        items: raw.items.map((stat, i) => {
          if (!stat || typeof stat !== 'object') bad(`${where('items')}[${i}] آبجکت نیست.`);
          return {
            value: requiredText(stat.value, TEXT_LIMITS.value, `${where('items')}[${i}].value`),
            label: text(stat.label, TEXT_LIMITS.statLabel, `${where('items')}[${i}].label`),
            tone: optional(stat.tone, [...STAT_TONES], `${where('items')}[${i}].tone`) || 'info',
          };
        }),
      };
    }
    case 'linkcard': {
      return {
        type,
        title: requiredText(raw.title, TEXT_LIMITS.title, where('title')),
        subtitle: text(raw.subtitle, TEXT_LIMITS.subtitle, where('subtitle')),
        url: requiredLink(raw.url, where('url')),
        iconUrl: image(raw.iconUrl, origin, where('iconUrl')),
      };
    }
    case 'button': {
      const label = requiredText(raw.label, TEXT_LIMITS.label, where('label'));
      return { type, label, action: action(raw.action, origin, where('action')), style: optional(raw.style, [...STYLES], where('style')) || 'primary' };
    }
    case 'divider':
      return { type };
    case 'spacer':
      return { type, size: optional(raw.size, [...SPACERS], where('size')) || 'm' };
    case 'code':
      return { type, text: requiredText(raw.text, TEXT_LIMITS.code, where('text')) };
    default:
      bad(`${where('type')}: نوع ناشناخته.`);
  }
}

/* ------------------------------------------------------------------ actions */

function cta(value, origin) {
  if (value === undefined || value === null) return [];
  if (!Array.isArray(value)) bad('cta باید آرایه باشد.');
  if (value.length > MAX_CTA) bad(`حداکثر ${MAX_CTA} دکمهٔ CTA مجاز است.`);
  return value.map((raw, i) => {
    if (!raw || typeof raw !== 'object') bad(`cta[${i}] آبجکت نیست.`);
    return {
      label: requiredText(raw.label, TEXT_LIMITS.label, `cta[${i}].label`),
      action: action(raw.action, origin, `cta[${i}].action`),
      style: optional(raw.style, [...STYLES], `cta[${i}].style`) || 'primary',
    };
  });
}

function action(raw, origin, where) {
  if (!raw || typeof raw !== 'object') bad(`${where}: تعریف نشده — type لازم است.`);
  const type = String(raw.type || '').toLowerCase();
  switch (type) {
    case 'url':
      return { type, url: requiredLink(raw.url, `${where}.url`) };
    case 'route': {
      const route = String(raw.route || '').trim().replace(/^\/?#?\/?/, '').toLowerCase();
      if (!ROUTES.has(route)) bad(`${where}.route: «${route}» صفحه‌ای نیست که اپ دارد.`);
      return { type, route };
    }
    case 'update':
    case 'dismiss':
      return { type };
    default:
      bad(`${where}.type: «${type}» پشتیبانی نمی‌شود.`);
  }
}

/* ------------------------------------------------------------------ pieces */

function hero(raw, origin) {
  if (raw === undefined || raw === null) return null;
  if (typeof raw !== 'object') bad('hero آبجکت نیست.');
  const style = raw.style === 'banner' ? 'banner' : 'image';
  const imageUrl = image(raw.imageUrl, origin, 'hero.imageUrl');
  if (!imageUrl && style !== 'banner') bad('hero.imageUrl لازم است (یا style: "banner").');
  return {
    imageUrl,
    caption: text(raw.caption, TEXT_LIMITS.caption, 'hero.caption'),
    aspect: aspect(raw.aspect, 'hero.aspect'),
    fit: raw.fit === 'contain' ? 'contain' : 'cover',
    style,
  };
}

function options(raw) {
  const o = raw && typeof raw === 'object' ? raw : {};
  return {
    ctaSticky: o.ctaSticky !== false,
    showShare: o.showShare !== false,
    showReadTime: o.showReadTime !== false,
    theme: optional(o.theme, [...THEMES], 'options.theme') || 'auto',
    // Only the shape is checked here. Whether the colour is readable on the
    // panel it lands on depends on the reader's theme, so the app decides that.
    accent: o.accent && HEX.test(String(o.accent)) ? String(o.accent) : '',
  };
}

/**
 * Text this document may contain.
 *
 * `<` and `>` are refused outright. The app never parses HTML, so a tag here does
 * not become an injection — it becomes literal `<b>` in the middle of a sentence,
 * which is a mistake worth catching at save.
 */
function text(value, max, where) {
  if (value === undefined || value === null) return '';
  const s = String(value);
  if (s.length > max) bad(`${where}: بیش از ${max} کاراکتر.`);
  if (/<\s*\/?\s*[a-zA-Z!]/.test(s)) bad(`${where}: HTML مجاز نیست — متن ساده بنویسید.`);
  return s.trim();
}

function requiredText(value, max, where) {
  const s = text(value, max, where);
  if (!s) bad(`${where} خالی است.`);
  return s;
}

function optional(value, allowed, where) {
  if (value === undefined || value === null || value === '') return '';
  const s = String(value).toLowerCase();
  if (!allowed.includes(s)) bad(`${where}: «${s}» مجاز نیست (${allowed.join(' | ')}).`);
  return s;
}

function requiredLink(value, where) {
  const s = String(value ?? '').trim();
  if (!/^https:\/\//i.test(s)) bad(`${where}: لینک باید با https شروع شود.`);
  if (s.length > 2048) bad(`${where}: لینک بیش از ۲۰۴۸ کاراکتر.`);
  return s;
}

function optionalLink(value, where) {
  const s = String(value ?? '').trim();
  if (!s) return '';
  return requiredLink(s, where);
}

/**
 * An image on this Worker and nowhere else.
 *
 * Accepts what the panel actually has: the `/api/img/<token>` path the upload
 * endpoint returns, or that path made absolute against this Worker's origin.
 */
function image(value, origin, where) {
  const s = String(value ?? '').trim();
  if (!s) return '';
  const path = origin && s.startsWith(`${origin.replace(/\/+$/, '')}/`) ? s.slice(origin.replace(/\/+$/, '').length) : s;
  if (!/^\/api\/img\/[A-Za-z0-9_-]{1,64}$/.test(path)) {
    bad(`${where}: عکس باید از خود این ورکر باشد (/api/img/...), نه «${s.slice(0, 60)}».`);
  }
  return path;
}

function requiredImage(value, origin, where) {
  const s = image(value, origin, where);
  if (!s) bad(`${where} خالی است.`);
  return s;
}

function aspect(value, where) {
  const s = String(value ?? '').trim();
  if (!s) return '';
  const m = /^(\d{1,2})\s*[:/x]\s*(\d{1,2})$/.exec(s);
  if (!m) bad(`${where}: نسبت تصویر باید مثل «16:9» باشد.`);
  const w = Number(m[1]);
  const h = Number(m[2]);
  if (!w || !h) bad(`${where}: نسبت تصویر نامعتبر.`);
  return `${w}:${h}`;
}

function clamp(value, min, max, where) {
  if (value === undefined || value === null || value === '') return min;
  const n = Number(value);
  if (!Number.isFinite(n)) bad(`${where}: عدد نیست.`);
  return Math.min(Math.max(Math.trunc(n), min), max);
}

export { ArticleError, ROUTES };
