/**
 * Markdown for the AI console — the web half of the same grammar the phone renders
 * (app/src/main/java/com/pricealert/dossier/ui/ai/MarkdownContent.kt).
 *
 * Subset, on purpose and in the spirit of jlevy/markform: plain text in, a strict
 * documented grammar, no raw HTML. HTML comments are invisible, spoilers (||x||)
 * are masked until clicked, and every link must be absolute http(s)/mailto.
 */
import { el } from './ui.js';

const STRIP_COMMENTS = /<!--[\s\S]*?-->/g;
const INLINE = /(`[^`\n]+`|\|\|[^|\n]+\|\||\*\*[^*\n]+\*\*|__[^_\n]+__|\*[^*\n]+\*|_[^_\n]+_|\+\+[^+\n]+\+\+|<u>[^<\n]+<\/u>|~~[^~\n]+~~|==[^=\n]{1,240}==|\[[^\]\n]+\]\([^)\s]+\)|https?:\/\/[^\s<>()[\]{}"']+)/g;
const LINK_TOKEN = /^\[([^\]]+)\]\(([^)\s]+)\)$/;
const BARE_URL = /^https?:\/\//i;
const TRAILING_PUNCT = /[.,:;!?)]+$/;

function sanitizeHref(href) {
  const value = String(href || '').trim();
  if (/^(https?:\/\/|mailto:)/i.test(value)) return value;
  return null;
}

/** Builds an inline fragment; spoilers ship masked and reveal on click. */
function inline(text) {
  const result = document.createDocumentFragment();
  let offset = 0;
  for (const match of String(text || '').matchAll(INLINE)) {
    result.append(document.createTextNode(text.slice(offset, match.index)));
    const token = match[0];
    if (token.startsWith('`')) {
      result.append(el('code', { text: token.slice(1, -1) }));
    } else if (token.startsWith('||')) {
      const spoiler = el('button', {
        class: 'spoiler', type: 'button',
        'aria-label': 'Spoiler — activate to reveal',
        onClick: (event) => { event.currentTarget.classList.toggle('spoiler--open'); },
      }, el('span', { class: 'spoiler__text', text: token.slice(2, -2) }));
      result.append(spoiler);
    } else if (token.startsWith('**')) {
      result.append(el('strong', {}, inline(token.slice(2, -2))));
    } else if (token.startsWith('__')) {
      result.append(el('strong', {}, inline(token.slice(2, -2))));
    } else if (token.startsWith('_')) {
      result.append(el('em', {}, inline(token.slice(1, -1))));
    } else if (token.startsWith('++') || token.startsWith('<u>')) {
      result.append(el('u', {}, inline(token.startsWith('<u>') ? token.slice(3, -4) : token.slice(2, -2))));
    } else if (token.startsWith('*')) {
      result.append(el('em', {}, inline(token.slice(1, -1))));
    } else if (token.startsWith('~~')) {
      result.append(el('s', {}, inline(token.slice(2, -2))));
    } else if (token.startsWith('==')) {
      result.append(el('mark', { class: 'md-mark' }, token.slice(2, -2)));
    } else if (token.startsWith('[')) {
      const matcher = token.match(LINK_TOKEN);
      const href = sanitizeHref(matcher?.[2]);
      if (href) result.append(el('a', { href, target: '_blank', rel: 'noopener noreferrer' }, inline(matcher[1])));
      else result.append(document.createTextNode(matcher?.[1] || ''));
    } else {
      const trailing = (token.match(TRAILING_PUNCT) || [''])[0];
      const href = trailing ? token.slice(0, -trailing.length) : token;
      result.append(el('a', { href, target: '_blank', rel: 'noopener noreferrer' }, href));
      if (trailing) result.append(document.createTextNode(trailing));
    }
    offset = match.index + token.length;
  }
  result.append(document.createTextNode(text.slice(offset)));
  return result;
}

const cells = (line) => line.trim().replace(/^\|/, '').replace(/\|$/, '').split('|').map((s) => s.trim());
const divider = (line) => line.includes('|') && cells(line).every((s) => /^:?-{3,}:?$/.test(s));
const columnAlign = (cell) => {
  const trimmed = String(cell || '').trim();
  if (trimmed.startsWith(':') && trimmed.endsWith(':')) return 'center';
  if (trimmed.endsWith(':')) return 'right';
  return 'start';
};
const CALLOUT_ALIASES = { summary: 'abstract', tldr: 'abstract', hint: 'tip', attention: 'warning',
  caution: 'warning', check: 'success', done: 'success', help: 'question', faq: 'question',
  fail: 'failure', missing: 'failure', error: 'danger', cite: 'quote' };
const CALLOUT_TYPES = new Set(['note', 'abstract', 'info', 'todo', 'tip', 'important', 'success', 'question',
  'warning', 'failure', 'danger', 'bug', 'example', 'quote', 'risk']);
const canonCallout = (raw) => {
  const token = String(raw || '').toLowerCase();
  const mapped = CALLOUT_ALIASES[token] || token;
  return CALLOUT_TYPES.has(mapped) ? mapped : 'note';
};
const isTask = (line) => /^\s{0,3}[-*+]\s+\[[ xX]\]\s+/.test(line);
const taskMatch = (line) => line.match(/^\s{0,3}[-*+]\s+\[([ xX])\]\s+(.*)$/);
const headingMatch = (line) => line.match(/^\s{0,3}(#{1,6})\s+(.+)$/);
const hrLine = (line) => /^\s{0,3}([-*_])(?:\s*\1){2,}\s*$/.test(line);

function codeBlock(language, code) {
  const label = (language || 'code').toUpperCase();
  const copy = el('button', {
    class: 'code-copy', type: 'button', text: 'COPY',
    onClick: () => {
      const done = () => { copy.textContent = 'COPIED'; window.setTimeout(() => { copy.textContent = 'COPY'; }, 1600); };
      const fallback = () => {
        const textarea = document.createElement('textarea');
        textarea.value = code;
        textarea.style.position = 'fixed';
        textarea.style.opacity = '0';
        document.body.append(textarea);
        textarea.select();
        try { document.execCommand('copy'); done(); } catch { copy.textContent = 'FAILED'; window.setTimeout(() => { copy.textContent = 'COPY'; }, 1600); }
        textarea.remove();
      };
      if (navigator.clipboard?.writeText) navigator.clipboard.writeText(code).then(done, fallback);
      else fallback();
    },
  });
  return el('div', { class: 'codeblock' },
    el('div', { class: 'codeblock__bar' }, el('span', { class: 'codeblock__lang', text: label }), copy),
    el('pre', {}, el('code', { text: code })));
}

/** A bounded, data-only chart format; no HTML or scripts from the model are executed. */
export function markdownChart(code) {
  if (code.length > 12000) return null;
  let data;
  try { data = JSON.parse(code); } catch { return null; }
  if (!data || !['bar', 'line'].includes(data.type) || !Array.isArray(data.labels) || !Array.isArray(data.values) ||
      data.labels.length < 1 || data.labels.length > 20 || data.labels.length !== data.values.length ||
      data.labels.some((s) => typeof s !== 'string' || s.length > 60) ||
      data.values.some((v) => typeof v !== 'number' || !Number.isFinite(v) || Math.abs(v) > 1e12)) return null;
  const ns = 'http://www.w3.org/2000/svg';
  const svg = document.createElementNS(ns, 'svg');
  svg.setAttribute('viewBox', '0 0 400 180'); svg.setAttribute('role', 'img');
  svg.setAttribute('aria-label', String(data.title || 'Data chart').slice(0, 120));
  const values = data.values; const low = Math.min(0, ...values); const high = Math.max(0, ...values);
  const span = Math.max(high - low, 1e-9); const y = v => 150 - (v - low) / span * 120;
  function shape(tag, attrs) { const n = document.createElementNS(ns, tag); for (const [k, v] of Object.entries(attrs)) n.setAttribute(k, String(v)); svg.append(n); }
  shape('line', { x1: 15, y1: y(0), x2: 385, y2: y(0), class: 'md-chart__axis' });
  const step = 360 / values.length;
  if (data.type === 'line') {
    const points = values.map((v, i) => `${20 + step * (i + .5)},${y(v)}`).join(' ');
    shape('polyline', { points, fill: 'none', class: 'md-chart__line' });
    values.forEach((v, i) => shape('circle', { cx: 20 + step * (i + .5), cy: y(v), r: 3, class: 'md-chart__point' }));
  } else values.forEach((v, i) => shape('rect', { x: 20 + step * i + step * .18, y: Math.min(y(v), y(0)), width: step * .64, height: Math.max(1, Math.abs(y(v) - y(0))), class: 'md-chart__bar' }));
  return el('figure', { class: 'md-chart' }, data.title ? el('figcaption', { text: String(data.title).slice(0, 120) }) : null, svg,
    el('div', { class: 'md-chart__legend' }, data.labels.map((label, i) => el('span', { text: `${label}: ${values[i]}` }))));
}

export function markdown(text) {
  const root = el('div', { class: 'markdown', dir: 'auto' });
  const lines = String(text || '').replace(STRIP_COMMENTS, '').replace(/\r\n?/g, '\n').split('\n');
  for (let i = 0; i < lines.length;) {
    const line = lines[i];
    if (!line.trim()) { i++; continue; }

    if (/^\s*```/.test(line)) {
      const language = line.trim().slice(3).trim();
      const code = []; i++;
      while (i < lines.length && !/^\s*```/.test(lines[i])) code.push(lines[i++]);
      if (i < lines.length) i++;
      const source = code.join('\n');
      root.append((language.toLowerCase() === 'chart' && markdownChart(source)) || codeBlock(language, source)); continue;
    }
    if (i + 1 < lines.length && divider(lines[i + 1])) {
      const headers = cells(line); const align = cells(lines[i + 1]).map(columnAlign);
      const head = el('thead', {}, el('tr', {}, headers.map((c, n) => el('th', { style: { textAlign: align[n] } }, inline(c)))));
      const body = el('tbody'); i += 2;
      while (i < lines.length && lines[i].includes('|') && lines[i].trim()) {
        const row = cells(lines[i++]);
        body.append(el('tr', {}, headers.map((_, n) => el('td', { style: { textAlign: align[n] } }, inline(row[n] || '')))));
      }
      root.append(el('div', { class: 'markdown-table' }, el('table', {}, head, body))); continue;
    }
    const heading = headingMatch(line);
    if (heading) { root.append(el(`h${heading[1].length}`, {}, inline(heading[2]))); i++; continue; }
    if (hrLine(line)) { root.append(el('hr')); i++; continue; }

    if (/^\s*>/.test(line)) {
      const quote = [];
      while (i < lines.length && /^\s*>/.test(lines[i])) quote.push(lines[i++].replace(/^\s*>\s?/, ''));
      const callout = quote[0]?.match(/^\[!([A-Za-z-]+)\]([+-]?)\s*(.*)$/);
      if (callout) {
        const canon = canonCallout(callout[1]);
        const foldable = callout[2] === '-' || callout[2] === '+';
        const folded = callout[2] === '-';
        const title = callout[3].trim();
        const body = quote.slice(1).join('\n').trim();
        const label = el('span', { class: 'callout__label', text: canon.toUpperCase() });
        const head = el('div', { class: 'callout__head' }, label, ...(title ? [el('span', { class: 'callout__title', text: title })] : []));
        const content = body ? el('div', { class: 'callout__body' }, markdown(body)) : null;
        if (foldable) {
          root.append(el('details', { class: `callout callout--${canon}`, 'data-callout': canon, ...(folded ? {} : { open: '' }) },
            el('summary', { class: 'callout__summary' }, head, el('span', { class: 'callout__fold', 'aria-hidden': 'true', text: '▸' })),
            content));
        } else {
          root.append(el('aside', { class: `callout callout--${canon}`, 'data-callout': canon, role: 'note' }, head, content));
        }
        continue;
      }
      const note = quote[0]?.match(/^\[!(NOTE|TIP|IMPORTANT|WARNING|CAUTION)\]/i);
      if (note) quote[0] = quote[0].replace(note[0], `**${note[1].toUpperCase()}**`);
      root.append(el('blockquote', {}, markdown(quote.join('\n')))); continue;
    }

    if (isTask(line)) {
      const list = el('ul', { class: 'task-list' });
      while (i < lines.length && isTask(lines[i])) {
        const match = taskMatch(lines[i++]);
        const checked = (match[1] || ' ').toLowerCase() === 'x';
        list.append(el('li', { class: `task-item${checked ? ' task-item--done' : ''}` },
          el('span', { class: 'task-box', 'aria-hidden': 'true', text: checked ? '✓' : '' }),
          el('span', { class: 'task-text' }, inline(match[2]))));
      }
      root.append(list); continue;
    }
    if (/^\s*([-*+] |\d+\. )/.test(line)) {
      const ordered = /^\s*\d+\./.test(line); const list = el(ordered ? 'ol' : 'ul');
      const rule = ordered ? /^\s*\d+\.\s+/ : /^\s*[-*+]\s+/;
      while (i < lines.length && rule.test(lines[i]) && !isTask(lines[i])) list.append(el('li', {}, inline(lines[i++].replace(rule, ''))));
      root.append(list); continue;
    }
    root.append(el('p', {}, inline(line))); i++;
  }
  return root;
}
