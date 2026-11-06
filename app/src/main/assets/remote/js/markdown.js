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
const INLINE = /(`[^`\n]+`|\|\|[^|\n]+\|\||\*\*[^*\n]+\*\*|\*[^*\n]+\*|~~[^~\n]+~~|\[[^\]\n]+\]\([^)\s]+\)|https?:\/\/[^\s<>()[\]{}"']+)/g;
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
    } else if (token.startsWith('*')) {
      result.append(el('em', {}, inline(token.slice(1, -1))));
    } else if (token.startsWith('~~')) {
      result.append(el('s', {}, inline(token.slice(2, -2))));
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
      root.append(codeBlock(language, code.join('\n'))); continue;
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
