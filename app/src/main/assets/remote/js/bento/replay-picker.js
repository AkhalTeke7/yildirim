/** Bento's replay clock. Dates are calendar days in Dukascopy's fixed UTC−5,
 * not browser-local timestamps. The API still receives YYYY-MM-DD / HH:mm. */
import { el, icon, input, label, mono, render, select } from './kit.js';

const pad = (value) => String(value).padStart(2, '0');
const iso = (year, month, day) => `${year}-${pad(month + 1)}-${pad(day)}`;
const parts = (value) => {
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(value || '');
  if (!match) return null;
  const [year, month, day] = match.slice(1).map(Number);
  const date = new Date(Date.UTC(year, month - 1, day));
  return date.getUTCFullYear() === year && date.getUTCMonth() === month - 1 && date.getUTCDate() === day
    ? { year, month: month - 1, day } : null;
};

export function replayPicker(initialDate = '2000-01-01', initialTime = '00:00') {
  let selectedDate = initialDate, selectedEndDate = initialDate, selectedTime = initialTime, min = '', max = '', endMin = '', endMax = '';
  let { year, month } = parts(selectedDate) || { year: 2000, month: 0 };
  let opened = '';
  const dateValue = el('strong');
  const timeValue = el('strong');
  const endValue = el('strong');
  const endButton = el('button', { type: 'button', class: 'b-replay-picker__field',
    'aria-expanded': 'false', 'aria-label': 'Choose replay end date', onClick: () => toggle('end') },
    el('span', { class: 'b-replay-picker__badge' }, icon('calendar', 38)),
    el('span', { class: 'b-replay-picker__copy' }, label('End date · UTC−5'), endValue),
    el('span', { class: 'b-replay-picker__chev' }, icon('chevd', 28)));
  const dateButton = el('button', { type: 'button', class: 'b-replay-picker__field',
    'aria-expanded': 'false', 'aria-label': 'Choose replay start date', onClick: () => toggle('date') },
    el('span', { class: 'b-replay-picker__badge' }, icon('calendar', 38)),
    el('span', { class: 'b-replay-picker__copy' }, label('Start date · UTC−5'), dateValue),
    el('span', { class: 'b-replay-picker__chev' }, icon('chevd', 28)));
  const timeButton = el('button', { type: 'button', class: 'b-replay-picker__field',
    'aria-expanded': 'false', 'aria-label': 'Choose replay start time', onClick: () => toggle('time') },
    el('span', { class: 'b-replay-picker__badge' }, icon('clock', 38)),
    el('span', { class: 'b-replay-picker__copy' }, label('Start time · UTC−5'), timeValue),
    el('span', { class: 'b-replay-picker__chev' }, icon('chevd', 28)));
  const panel = el('div', {
    class: 'b-replay-picker__panel',
    hidden: true,
    onClick: (event) => {
      if (event.target === panel) {
        opened = '';
        paint();
      }
    },
  });
  const node = el('div', { class: 'b-replay-picker' },
    el('div', { class: 'b-replay-picker__fields' }, dateButton, timeButton, endButton), panel);

  function updateButtons() {
    const chosen = parts(selectedDate);
    dateValue.textContent = chosen ? new Intl.DateTimeFormat('en', { timeZone: 'UTC', day: 'numeric', month: 'short', year: 'numeric' })
      .format(new Date(Date.UTC(chosen.year, chosen.month, chosen.day))) : 'Choose a date';
    const end = parts(selectedEndDate);
    endValue.textContent = end ? new Intl.DateTimeFormat('en', { timeZone: 'UTC', day: 'numeric', month: 'short', year: 'numeric' })
      .format(new Date(Date.UTC(end.year, end.month, end.day))) : 'Choose a date';
    endButton.setAttribute('aria-expanded', String(opened === 'end'));
    timeValue.textContent = `${selectedTime || '00:00'} · UTC−5`;
    dateButton.setAttribute('aria-expanded', String(opened === 'date'));
    timeButton.setAttribute('aria-expanded', String(opened === 'time'));
  }
  function toggle(next) {
    opened = opened === next ? '' : next;
    if (opened === 'date' || opened === 'end') ({ year, month } = parts(opened === 'end' ? selectedEndDate : selectedDate) || { year, month });
    paint();
  }
  function monthShift(amount) {
    const next = new Date(Date.UTC(year, month + amount, 1));
    year = next.getUTCFullYear(); month = next.getUTCMonth(); paint();
  }
  function canVisit(y, m) {
    const first = iso(y, m, 1);
    const last = iso(y, m, new Date(Date.UTC(y, m + 1, 0)).getUTCDate());
    const lower = opened === 'end' ? endMin : min, upper = opened === 'end' ? endMax : max;
    return (!lower || last >= lower) && (!upper || first <= upper);
  }
  function calendar() {
    const previous = new Date(Date.UTC(year, month - 1, 1));
    const next = new Date(Date.UTC(year, month + 1, 1));
    const arrow = (direction, enabled) => el('button', { type: 'button', class: 'b-replay-calendar__arrow',
      'aria-label': direction < 0 ? 'Previous month' : 'Next month', disabled: !enabled,
      onClick: () => monthShift(direction) }, icon(direction < 0 ? 'chevronLeft' : 'chevronRight', 18, { bare: true }));
    const monthSelect = select(Array.from({ length: 12 }, (_, i) => ({ id: String(i),
      label: new Intl.DateTimeFormat('en', { month: 'long', timeZone: 'UTC' }).format(new Date(Date.UTC(2020, i, 1))) })),
    String(month), (value) => { month = Number(value); paint(); }, { label: 'Month', icon: 'calendar', badgeSize: 22 });
    const lowerLimit = opened === 'end' ? endMin : min, upperLimit = opened === 'end' ? endMax : max;
    const activeDate = opened === 'end' ? selectedEndDate : selectedDate;
    const lower = Math.min(year, parts(lowerLimit)?.year ?? 1900), upper = Math.max(year, parts(upperLimit)?.year ?? new Date().getUTCFullYear() + 1);
    const yearSelect = select(Array.from({ length: Math.min(501, upper - lower + 1) }, (_, i) => ({ id: String(lower + i), label: String(lower + i) })),
      String(year), (value) => { year = Number(value); paint(); }, { label: 'Year', icon: 'calendar', badgeSize: 22 });
    const grid = el('div', { class: 'b-replay-calendar__grid', role: 'group', 'aria-label': 'Days of the selected month' },
      ...['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'].map((day) => el('span', { class: 'b-replay-calendar__weekday', text: day })));
    const leading = new Date(Date.UTC(year, month, 1)).getUTCDay();
    for (let i = 0; i < leading; i += 1) grid.append(el('span'));
    const total = new Date(Date.UTC(year, month + 1, 0)).getUTCDate();
    for (let day = 1; day <= total; day += 1) {
      const value = iso(year, month, day);
      const enabled = (!lowerLimit || value >= lowerLimit) && (!upperLimit || value <= upperLimit);
      grid.append(el('button', { type: 'button', class: `b-replay-calendar__day${value === activeDate ? ' is-selected' : ''}`,
        disabled: !enabled, 'aria-label': value, 'aria-pressed': String(value === activeDate), text: day,
        onClick: () => { const isEnd = opened === 'end'; if (isEnd) selectedEndDate = value; else selectedDate = value; opened = ''; paint(); (isEnd ? endButton : dateButton).focus(); } }));
    }
    return [el('div', { class: 'b-replay-calendar__head' },
      arrow(-1, canVisit(previous.getUTCFullYear(), previous.getUTCMonth())), monthSelect, yearSelect,
      arrow(1, canVisit(next.getUTCFullYear(), next.getUTCMonth()))), grid,
    mono('DUKASCOPY · FIXED UTC−5')];
  }
  function clock() {
    const [h, m] = selectedTime.split(':');
    const hour = input({ type: 'number', value: h || '00', label: 'Hour in UTC minus five', icon: 'clock', mono: true, badgeSize: 22 });
    const minute = input({ type: 'number', value: m || '00', label: 'Minute', icon: 'clock', mono: true, badgeSize: 22 });
    hour.min = 0; hour.max = 23; hour.step = 1;
    minute.min = 0; minute.max = 59; minute.step = 1;
    const notice = el('span', { class: 'b-replay-clock__notice', role: 'status' });
    const apply = () => {
      const hh = Number(hour.value), mm = Number(minute.value);
      if (hour.value.trim() === '' || minute.value.trim() === '' || !Number.isInteger(hh) || !Number.isInteger(mm) || hh < 0 || hh > 23 || mm < 0 || mm > 59) {
        notice.textContent = 'Use hours 00–23 and minutes 00–59.'; return;
      }
      selectedTime = `${pad(hh)}:${pad(mm)}`; opened = ''; paint(); timeButton.focus();
    };
    [hour, minute].forEach((field) => field.addEventListener('keydown', (event) => { if (event.key === 'Enter') { event.preventDefault(); apply(); } }));
    return [el('div', { class: 'b-replay-clock__inputs' }, hour, el('strong', { text: ':' }), minute),
      el('div', { class: 'b-replay-clock__shortcuts' }, ...[0, 15, 30, 45].map((value) => el('button', {
        type: 'button', text: `:${pad(value)}`, onClick: () => { minute.value = pad(value); },
      }))), notice, el('button', { type: 'button', class: 'b-btn b-btn--wide b-replay-clock__apply', text: 'Set time', onClick: apply })];
  }
  function modalDialog() {
    if (!opened) return [];
    const title = opened === 'end' ? 'End date' : opened === 'time' ? 'Start time' : 'Start date';
    const body = opened === 'date' || opened === 'end' ? calendar() : clock();
    return [el('div', { class: 'b-replay-picker__dialog', role: 'dialog', 'aria-label': title },
      el('div', { class: 'b-replay-picker__modal-head' },
        el('div', { class: 'b-replay-picker__modal-copy' },
          mono('DUKASCOPY · UTC−5'),
          el('strong', { class: 'b-replay-picker__modal-title', text: title })),
        el('button', {
          type: 'button', class: 'b-replay-picker__modal-close', 'aria-label': 'Close picker',
          onClick: () => { opened = ''; paint(); },
        }, icon('close', 20, { bare: true, plain: true }))),
      ...body)];
  }
  function paint() {
    updateButtons(); panel.hidden = !opened;
    render(panel, ...modalDialog());
  }
  const date = {
    get value() { return selectedDate; },
    set value(value) { selectedDate = String(value || ''); const chosen = parts(selectedDate); if (chosen) ({ year, month } = chosen); paint(); },
    get min() { return min; }, set min(value) { min = String(value || ''); paint(); },
    get max() { return max; }, set max(value) { max = String(value || ''); paint(); },
    removeAttribute(name) { if (name === 'min') min = ''; if (name === 'max') max = ''; paint(); },
  };
  const endDate = {
    get value() { return selectedEndDate; }, set value(value) { selectedEndDate = String(value || ''); paint(); },
    get min() { return endMin; }, set min(value) { endMin = String(value || ''); paint(); },
    get max() { return endMax; }, set max(value) { endMax = String(value || ''); paint(); },
    removeAttribute(name) { if (name === 'min') endMin = ''; if (name === 'max') endMax = ''; paint(); },
  };
  const time = { get value() { return selectedTime; }, set value(value) { selectedTime = String(value || '00:00'); paint(); } };
  paint();
  return { node, date, time, endDate };
}
