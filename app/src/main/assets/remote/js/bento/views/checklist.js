/**
 * Before you enter — kit 15. A progress ring, two context tiles, three grouped
 * check cards and the sticky "left to check" pill. Ticking writes the phone's
 * own /api/checklist sheet, with a local optimistic repaint.
 */

import { getChecklist, saveChecklist } from '../data.js';
import {
  btn, circleBtn, donut, el, flower, hint, icon, label, render, tile, titleRow,
} from '../kit.js';

const TONES = ['teal', 'violet', 'plum'];
const GLYPHS = ['trend', 'target', 'lock'];

export default async function checklistView(ctx) {
  const sheet = await getChecklist();
  const groups = sheet.groups || [];
  const total = groups.reduce((sum, group) => sum + (group.items?.length || 0), 0);
  const page = el('div', { class: 'b-stack' });
  const content = el('div', { class: 'b-stack' });

  function checked() {
    return groups.reduce((sum, group) => sum + (group.items || []).filter((item) => item.checked).length, 0);
  }

  function groupTile(group, index) {
    const done = (group.items || []).filter((item) => item.checked).length;
    return tile({ tone: TONES[index % TONES.length], wide: true, art: 'ab', pad: 'lg' },
      el('div', { class: 'b-row b-row--between' },
        el('strong', { class: 'b-tile__value b-tile__value--md', text: group.title || 'Group' }),
        el('span', { class: 'b-chip b-chip--sm', text: `${done} / ${group.items?.length || 0}` })),
      el('div', { class: 'b-stack b-stack--tight', style: { marginTop: '14px' } },
        ...(group.items || []).map((item) => el('button', {
          class: `b-check-row${item.checked ? ' is-checked' : ''}`,
          type: 'button', onClick: async () => {
            item.checked = !item.checked;
            render(content, body());
            const result = await saveChecklist({ checkedIds: groups.flatMap((entry) =>
              (entry.items || []).filter((entryItem) => entryItem.checked).map((entryItem) => entryItem.id)) });
            if (result.error) ctx.toast(result.error, { tone: 'error' });
          },
        },
          el('span', { class: 'b-check-row__box' }, item.checked ? icon('check', 14) : null),
          el('span', { class: 'b-check-row__text', text: item.label })))));
  }

  function body() {
    const done = checked();
    return el('div', { class: 'b-stack' },
      el('div', { class: 'b-grid', style: { gridTemplateColumns: '1.25fr 1fr' } },
        tile({ tone: 'lime', art: 'ac', pad: 'lg', class: 'b-tile--tall' },
          el('div', { style: { maxWidth: '150px', margin: '2px auto' } },
            donut(total ? (done / total) * 100 : 0, {
              value: String(done), label: `/ ${total}`, thickness: 10,
              track: 'var(--accent-deep)', color: 'var(--on-accent)',
            }))),
        el('div', { class: 'b-stack b-stack--tight' },
          tile({ tone: 'violet', art: 'b', pad: 'sm' },
            label('Pair'),
            el('span', { class: 'b-tile__value b-tile__value--md', text: sheet.pair || 'Gold / USD' })),
          tile({ tone: 'navy', art: 'c', pad: 'sm' },
            label('Setup'),
            el('span', { class: 'b-tile__value b-tile__value--md', text: `${sheet.setup || 'ttg'} · ${sheet.timeframe || '5M'}` })))),
      ...groups.map(groupTile),
      tile({ wide: true, pad: 'sm', class: 'b-center' },
        label(`${total - done} left to check`)),
      btn('Reset the sheet', { variant: 'quiet', wide: true, icon: 'refresh', onClick: async () => {
        groups.forEach((group) => (group.items || []).forEach((item) => { item.checked = false; }));
        render(content, body());
        await saveChecklist({ checkedIds: [] });
        ctx.toast('Checklist reset', { tone: 'ok' });
      } }));
  }

  render(page,
    titleRow('Before you enter', { right: el('div', { class: 'b-row' },
      circleBtn('pencil', { size: 'sm', variant: 'plain', label: 'Edit the sheet', onClick: () => ctx.toast('Tap a line to tick it') }),
      circleBtn('refresh', { size: 'sm', variant: 'plain', label: 'Reset', onClick: () => ctx.go('checklist') })) }),
    hint('Ten questions before the order. The sheet is saved on the phone and shared with the classic UI.'),
    content);
  render(content, body());
  return page;
}
