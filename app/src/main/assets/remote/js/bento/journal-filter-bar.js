/** Shared compact filters for the journal and its analysis workspace. */
import { el, icon } from './kit.js';

export function journalFilterBar({ search, onSearch, filters, className = '' }) {
  const input = el('input', {
    type: 'search', class: 'b-filter-bar__search-input', value: search,
    placeholder: 'Search pair, strategy, notes…', 'aria-label': 'Search trades',
    dataset: { focusKey: 'journal-filter-search' }, onInput: event => onSearch(event.target.value),
  });
  const searchField = el('div', { class: 'b-filter-bar__search' }, icon('search', 20, { bare: true }), input);
  const controls = filters.map(journalFilterSelect);
  const bar = el('div', { class: `b-filter-bar ${className}` }, searchField, ...controls);
  bar.inputEl = input;
  return bar;
}

/** A compact native select, shared by both rows of journal filters. */
export function journalFilterSelect({ label, options, value, onChange }) {
  const select = el('select', { class: 'b-filter-bar__select', 'aria-label': label,
    dataset: { focusKey: `filter-${label}` }, onChange: event => onChange(event.target.value) },
  ...options.map(item => el('option', { value: item.id, text: item.label })));
  select.value = value;
  return select;
}
