import { el } from './ui.js';

// The journal stores calendar days, not instants: never convert through UTC.
const pad = n => String(n).padStart(2, '0');
export function journalDate(label, value, onPick, { min = '', max = '' } = {}) {
  const today = new Date();
  const current = `${today.getFullYear()}-${pad(today.getMonth() + 1)}-${pad(today.getDate())}`;
  const anchor = value || (min && current < min ? min : max && current > max ? max : current);
  let [year, month] = anchor.split('-').map(Number);
  const dialog = el('dialog', { class: 'journal-calendar', 'aria-label': `${label} date` });
  const button = (text, action, props = {}) => el('button', { type: 'button', text, onClick: action, ...props });
  const trigger = button('', () => { paint(); dialog.showModal(); }, { class: 'journal-date-trigger', 'aria-haspopup': 'dialog', 'aria-label': `${label}: ${value || 'Choose date'}` });
  trigger.append(el('small', { text: label }), el('strong', { text: value || 'Choose date' }));
  function choose(day) { dialog.close(); onPick(day); }
  function paint() {
    const focused = dialog.contains(document.activeElement) ? document.activeElement.getAttribute('aria-label') : null;
    const names = Array.from({ length: 12 }, (_, i) => new Date(2000, i, 1).toLocaleString(undefined, { month: 'long', calendar: 'gregory' }));
    const move = delta => { const d = new Date(year, month - 1 + delta, 1); year = d.getFullYear(); month = d.getMonth() + 1; paint(); };
    const grid = el('div', { class: 'journal-calendar__grid' });
    for (let i = 0; i < 7; i++) grid.append(el('small', { text: new Date(2024, 0, 1+i).toLocaleDateString(undefined, { weekday: 'short' }) }));
    for (let i = 0; i < (new Date(year, month - 1, 1).getDay() + 6) % 7; i++) grid.append(el('span'));
    const days = new Date(year, month, 0).getDate();
    for (let i = 1; i <= days; i++) {
      const day = `${year}-${pad(month)}-${pad(i)}`;
      grid.append(button(String(i), () => choose(day), { 'aria-label': day, 'aria-pressed': String(day === value), disabled: (min && day < min) || (max && day > max) || false }));
    }
    const header = el('div', { class: 'journal-calendar__head' }, button('‹', () => move(-1), { 'aria-label': 'Previous month' }),
      el('select', { 'aria-label': 'Month', onChange: e => { month = Number(e.target.value); paint(); } }, names.map((n,i) => el('option', { text:n, value:i+1, selected:i+1===month }))),
      el('select', { 'aria-label': 'Year', onChange: e => { year = Number(e.target.value); paint(); } }, Array.from({ length: 201 }, (_,i) => year-100+i).map(y => el('option', { value:y,text:String(y),selected:y===year }))),
      button('›', () => move(1), { 'aria-label': 'Next month' }));
    dialog.replaceChildren(el('small', { text: `${label} date` }), header, grid, el('footer', {}, button('Clear date', () => choose('')), button('Cancel', () => dialog.close())));
    if (focused) [...header.querySelectorAll('[aria-label]')].find(node => node.getAttribute('aria-label') === focused)?.focus();
  }
  return el('div', { class: 'journal-date-field' }, trigger, dialog);
}
