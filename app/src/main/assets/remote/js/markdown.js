/** Safe, local Markdown rendering. Raw HTML is text, never executable markup. */
import { el } from './ui.js';

const INLINE = /(`[^`]+`|\*\*[^*]+\*\*|__[^_]+__|~~[^~]+~~|\*[^*]+\*|\[[^\]]+\]\([^)]+\))/g;

function inline(text) {
  const result = document.createDocumentFragment();
  let offset = 0;
  for (const match of text.matchAll(INLINE)) {
    result.append(document.createTextNode(text.slice(offset, match.index)));
    const token = match[0];
    if (token.startsWith('`')) result.append(el('code', { text: token.slice(1, -1) }));
    else if (token.startsWith('**') || token.startsWith('__')) result.append(el('strong', {}, inline(token.slice(2, -2))));
    else if (token.startsWith('~~')) result.append(el('del', {}, inline(token.slice(2, -2))));
    else if (token.startsWith('*')) result.append(el('em', {}, inline(token.slice(1, -1))));
    else {
      const [, label, href] = token.match(/^\[([^\]]+)\]\(([^)]+)\)$/);
      if (/^(https?:\/\/|mailto:)/i.test(href)) result.append(el('a', { href, target: '_blank', rel: 'noopener noreferrer' }, inline(label)));
      else result.append(document.createTextNode(label));
    }
    offset = match.index + token.length;
  }
  result.append(document.createTextNode(text.slice(offset)));
  return result;
}
const cells = (line) => line.trim().replace(/^\|/, '').replace(/\|$/, '').split('|').map((s) => s.trim());
const divider = (line) => line.includes('|') && cells(line).every((s) => /^:?-{3,}:?$/.test(s));
const heading = (line) => /^(#{1,6})\s+(.+)$/.exec(line);
const listRule = (ordered) => (ordered ? /^\s*\d+[.)]\s+/ : /^\s*[-*+]\s+/);
const blockStart = (lines, i) => {
  const line = lines[i];
  if (/^\s*```/.test(line) || /^\s*>/.test(line) || heading(line)) return true;
  if (/^\s*(?:[-*+] |\d+[.)] )/.test(line)) return true;
  if (/^\s*([-*_])(?:\s*\1){2,}\s*$/.test(line)) return true;
  return i + 1 < lines.length && divider(lines[i + 1]);
};
export function markdown(text) {
  const root = el('div', { class: 'markdown', dir: 'auto' });
  const lines = String(text || '').replace(/\r\n?/g, '\n').split('\n');
  for (let i = 0; i < lines.length;) {
    const line = lines[i];
    if (!line.trim()) { i++; continue; }
    if (/^\s*```/.test(line)) {
      const language = line.trim().slice(3).trim();
      const code = []; i++;
      while (i < lines.length && !/^\s*```/.test(lines[i])) code.push(lines[i++]);
      if (i < lines.length) i++;
      root.append(el('pre', {}, el('code', { 'data-language': language, text: code.join('\n') }))); continue;
    }
    if (i + 1 < lines.length && divider(lines[i + 1])) {
      const headers = cells(line); const align = cells(lines[i + 1]);
      const head = el('thead', {}, el('tr', {}, headers.map((c) => el('th', {}, inline(c)))));
      const body = el('tbody'); i += 2;
      while (i < lines.length && lines[i].includes('|') && lines[i].trim()) {
        const row = cells(lines[i++]);
        body.append(el('tr', {}, headers.map((_, n) => el('td', { style: { textAlign: align[n]?.endsWith(':') ? (align[n].startsWith(':') ? 'center' : 'right') : 'start' } }, inline(row[n] || '')))));
      }
      root.append(el('div', { class: 'markdown-table' }, el('table', {}, head, body))); continue;
    }
    const head = heading(line);
    if (head) { root.append(el(`h${head[1].length}`, {}, inline(head[2]))); i++; continue; }
    if (/^\s*>/.test(line)) {
      const quote = [];
      while (i < lines.length && /^\s*>/.test(lines[i])) quote.push(lines[i++].replace(/^\s*>\s?/, ''));
      const note = quote[0]?.match(/^\[!(NOTE|TIP|IMPORTANT|WARNING|CAUTION|RISK)\]\s*/i);
      if (note) {
        quote[0] = quote[0].slice(note[0].length);
        const label = note[1].toUpperCase();
        root.append(el('blockquote', { class: `callout callout--${label.toLowerCase()}` },
          el('div', { class: 'callout__label', text: label }),
          markdown(quote.join('\n')))); continue;
      }
      root.append(el('blockquote', {}, markdown(quote.join('\n')))); continue;
    }
    if (/^\s*(?:[-*+] |\d+[.)] )/.test(line)) {
      const ordered = /^\s*\d+[.)]/.test(line); const list = el(ordered ? 'ol' : 'ul');
      const rule = listRule(ordered);
      while (i < lines.length && rule.test(lines[i])) {
        const item = lines[i++].replace(rule, '');
        const task = /^\[([ xX])\]\s+(.*)$/.exec(item);
        if (task) {
          list.classList.add('task-list');
          list.append(el('li', { class: 'task' }, el('label', {},
            el('input', { type: 'checkbox', checked: task[1].toLowerCase() === 'x', disabled: true }),
            el('span', {}, inline(task[2])))));
        } else list.append(el('li', {}, inline(item)));
      }
      root.append(list); continue;
    }
    if (/^\s*([-*_])(?:\s*\1){2,}\s*$/.test(line)) { root.append(el('hr')); i++; continue; }
    // Consecutive plain lines are one paragraph, the way Markdown reads them.
    // Rendering each source line separately turned normal prose into a stack of
    // paragraphs with a gap after every line.
    const paragraph = [];
    while (i < lines.length && lines[i].trim() && !blockStart(lines, i)) paragraph.push(lines[i++].trim());
    if (paragraph.length) { root.append(el('p', {}, inline(paragraph.join(' ')))); continue; }
    root.append(el('p', {}, inline(line))); i++;
  }
  return root;
}
