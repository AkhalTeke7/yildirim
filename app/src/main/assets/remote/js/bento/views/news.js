/**
 * Weekly events — kit 17. The week hero, the saved-copy warning, the day strip
 * and the event cards. A day tap opens the bento day sheet (not in the kit,
 * drawn in the same language).
 */

import { getNews, SAMPLE } from '../data.js';
import {
  btn, chip, circleBtn, el, eyebrow, flower, hint, icon, label, openSheet,
  render, scrollRow, tile, titleRow,
} from '../kit.js';

export default async function newsView(ctx) {
  const view = await getNews();
  const page = el('div', { class: 'b-stack' });
  const days = view.days?.length ? view.days : SAMPLE.news.days;
  const events = view.events?.length ? view.events : SAMPLE.news.events;
  let day = days[1] || days[0];
  let importance = 'Medium+';
  let country = 'All countries';

  function dayPill(entry) {
    return tile({
      tone: entry.key === day.key ? 'lime' : '', pad: 'sm',
      style: entry.key === day.key ? null : { background: 'var(--ghost)' },
      click: () => { day = entry; repaint(); },
      class: 'b-center',
    },
      label(entry.label),
      el('span', { class: 'b-tile__value b-tile__value--md', text: entry.num }));
  }

  function eventCard(event, index) {
    return tile({ tone: event.tone || ['navy', 'teal', 'violet'][index % 3], wide: true, art: 'bc', pad: 'lg' },
      el('div', { class: 'b-row b-row--wrap', style: { gap: '12px' } },
        el('span', { class: 'b-tile__value', text: event.time || '—' }),
        hint(event.utc || ''),
        el('div', { class: 'b-grow' }),
        el('span', { style: { color: 'var(--accent)' } }, icon('chart', 20)),
        chip(event.country || 'US', { sm: true })),
      el('div', { style: { marginTop: '12px' } },
        el('strong', { class: 'b-tile__value b-tile__value--md', text: event.title || 'Economic release' }),
        el('span', { class: 'b-hint', style: { fontFamily: 'Fraunces, serif', fontStyle: 'italic' }, text: ` ${event.period || ''}` })),
      el('div', { class: 'b-grid b-grid--three', style: { marginTop: '16px' } },
        ...[['Actual', event.actual], ['Forecast', event.forecast], ['Previous', event.previous]].map(([name, value]) =>
          tile({ flat: true, pad: 'sm' }, label(name), el('span', { class: 'b-tile__value b-tile__value--md', text: String(value ?? '—') })))));
  }

  function daySheet() {
    openSheet({
      eyebrow: `${day.label} · Nov ${day.num}`, title: 'Day sheet',
      body: el('div', { class: 'b-stack' },
        tile({ tone: 'violet', wide: true, art: 'ab', pad: 'lg' },
          label('Week 01 //'), el('span', { class: 'b-tile__value', text: `Nov ${day.num}` }),
          hint(`${events.length} events · Asia/Tehran · saved copy`)),
        ...events.slice(0, 2).map((event, index) => eventCard(event, index)),
        btn('Open the calendar', { icon: 'calendar', wide: true, variant: 'ghost', onClick: () => ctx.closeSheet() })),
    });
  }

  function repaint() {
    render(page,
      titleRow('Weekly events', { right: circleBtn('refresh', { size: 'sm', variant: 'plain', label: 'Refresh the week',
        onClick: () => { ctx.go('news'); ctx.toast('Week refreshed', { tone: 'ok' }); } }) }),
      tile({ tone: 'violet', wide: true, art: 'ab', pad: 'lg' },
        label(`01 // Week`),
        el('span', { class: 'b-tile__value b-tile__value--xl', text: view.week || 'Nov 9 – 15' }),
        hint(`${view.count || 146} events · ${view.timeZone || 'Asia/Tehran'} · ${view.stale ? 'saved copy' : 'live'}`),
        el('div', { class: 'b-grid', style: { gridTemplateColumns: 'repeat(7, minmax(0, 1fr))', gap: '6px', marginTop: '16px' } },
          ...days.map(dayPill))),
      el('div', { class: 'b-row b-row--wrap' },
        chip(`IMP  ${importance}  ${view.count || 146}`, { onClick: () => {
          importance = importance === 'Medium+' ? 'All' : 'Medium+'; repaint();
        } }),
        chip(`${country} ⌄`, { onClick: () => { country = 'US'; repaint(); } })),
      view.stale !== false
        ? tile({ tone: 'plum', wide: true, art: 'ab', pad: 'lg' },
            el('div', { class: 'b-row', style: { gap: '12px' } },
              flower({ glyphIcon: 'alert', color: 'var(--rose)', size: 46, glyphColor: 'var(--on-rose)' }),
              el('div', { class: 'b-grow' },
                el('strong', { class: 'b-tile__value b-tile__value--md', text: 'Calendar unreachable' }),
                hint("Couldn't resolve chartevents-reuters.tradingview.com. Showing saved events."))),
            el('div', { class: 'b-row b-row--wrap', style: { marginTop: '14px' } },
              chip('Retry', { active: true, onClick: () => ctx.toast('Retrying the calendar…') }),
              chip('Open calendar', { onClick: daySheet })))
        : null,
      el('div', { class: 'b-row b-row--between' },
        label(`02 // ${day.label} · Nov ${day.num}`), chip('Today', { sm: true, active: true })),
      ...events.map(eventCard),
      hint('Importance and country filters are the same ones the phone sends to the calendar.'));
  }

  repaint();
  if (ctx.parts[0] === 'day') daySheet();
  return page;
}
