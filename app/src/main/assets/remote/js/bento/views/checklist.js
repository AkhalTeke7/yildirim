import { region, renderWorkspace } from '../desktop.js';
/**
 * Checklist — the phone's sheet, Bento's tiles.
 *
 * Ticks, plan, reset, default restore and the full group/item editor all send
 * Classic's exact `PUT /api/checklist` bodies and redraw from the server answer.
 */

import { getChecklist, saveChecklist, report } from '../actions.js';
import {
  btn, chip, circleBtn, el, hint, input, label, mono, openSheet, render,
  scrollRow, tile, titleRow, donut,
} from '../kit.js';

export default async function checklistView(ctx) {
  const page = el('div', { class: 'b-stack' });
  let sheet = null;

  async function send(body, message = '') {
    const answer = await report(ctx, () => saveChecklist(body), message);
    if (answer.ok) { sheet = answer.result; paint(); }
    return answer;
  }
  async function reload() { sheet = await getChecklist(); paint(); }

  function checkMark(checked) {
    return el('span', {
      class: `b-chip${checked ? ' b-chip--active' : ''}`,
      text: checked ? '✓' : '—',
    });
  }

  function groupTile(group) {
    const rows = (group.items || []).map((item) => el('button', {
      class: 'b-list-row', type: 'button',
      onClick: () => send({ toggleItem: item.id }),
    }, checkMark(Boolean(item.checked)), el('span', { class: 'b-grow', text: item.label })));
    return tile({ wide: true, pad: 'lg' },
      el('div', { class: 'b-row b-row--between' }, label(group.title),
        mono(`${group.done ?? 0}/${group.total ?? (group.items || []).length}`)),
      ...rows);
  }

  function paint() {
    if (!sheet) return;
    renderWorkspace(page, 'checklist',
      region('heading', titleRow('Before you enter', { right: circleBtn('pencil', { size: 'sm', variant: 'plain', label: 'Edit list', onClick: editor }) })),
      region('plan', tile({ tone: 'violet', wide: true, art: 'ab', pad: 'lg' },
        label(`${sheet.done ?? 0} / ${sheet.total ?? 0}`),
        el('span', { class: 'b-tile__value', text: sheet.ready ? 'READY' : 'NOT READY' }),
        hint(`${sheet.pair || '—'} · ${sheet.setupLabel || sheet.setup || 'No setup'} · ${sheet.timeframe || '—'}`),
        el('div', { class: 'b-row b-row--wrap', style: { marginTop: '12px' } },
          chip(sheet.pair || 'Instrument', { onClick: pairSheet }),
          chip(sheet.setupLabel || 'Plan', { onClick: planSheet }),
          btn('Reset', { sm: true, variant: 'quiet', onClick: () => send({ reset: true }, 'Sheet cleared') }),
          btn('Restore defaults', { sm: true, variant: 'ghost', onClick: () => send({ restoreDefaults: true }, 'Default sheet restored') })))),
      region('groups', ...(sheet.groups || []).map(groupTile)));
    const desktopPlan = el('div', { class: 'b-desktop-only b-checklist-desktop-plan' },
      tile({ tone: 'lime', wide: true, art: 'bc', pad: 'lg' }, label('Your score'),
        donut(sheet.total ? 100 * sheet.done / sheet.total : 0, { value: String(sheet.done || 0), label: `/ ${sheet.total || 0}`, thickness: 10,
          parts: [{ value: sheet.done || 0, color: 'var(--on-accent)' }, { value: Math.max(0, (sheet.total || 0) - (sheet.done || 0)), color: '#0002' }] }),
        hint(sheet.ready ? 'Ready to enter' : 'Finish your pre-trade checks')),
      tile({ tone: 'violet', wide: true, art: 'ab', pad: 'lg' }, titleRow('Plan the trade'),
        chip(sheet.pair || 'Instrument', { onClick: pairSheet }),
        chip(sheet.timeframe || 'Timeframe', { onClick: planSheet }),
        hint(sheet.setupLabel || sheet.setup || 'Choose your setup'),
        btn('Edit plan', { wide: true, onClick: planSheet }),
        btn('Reset checks', { variant: 'ghost', wide: true, onClick: () => send({ reset: true }, 'Sheet cleared') }),
        btn('Restore defaults', { variant: 'quiet', wide: true, onClick: () => send({ restoreDefaults: true }, 'Default sheet restored') })));
    page.querySelector('[data-region="plan"]').append(desktopPlan);
  }

  function pairSheet() {
    const choice = input({ value: sheet.pair || '', label: 'Instrument' });
    openSheet({ eyebrow: 'Checklist', title: 'Instrument', body: el('div', { class: 'b-stack' },
      tile({ wide: true, pad: 'lg' }, label('Instrument'), choice,
        scrollRow(...(sheet.pairs || []).map((pair) => chip(pair, { onClick: () => { choice.value = pair; } })))),
      btn('Save instrument', { wide: true, onClick: async () => {
        const answer = await send({ pair: choice.value.trim() }, 'Instrument saved');
        if (answer.ok) ctx.closeSheet();
      } })) });
  }

  function planSheet() {
    const setup = input({ value: sheet.setup || '', label: 'Setup' });
    const setups = el('div', { class: 'b-row b-row--wrap' });
    const times = el('div', { class: 'b-row b-row--wrap' });
    let timeframe = sheet.timeframe || '';
    const paintSetups = () => render(setups, ...(sheet.setups || []).map((name) => chip(name, {
      active: setup.value === name,
      onClick: () => { setup.value = name; paintSetups(); },
    })));
    const paintTimes = () => render(times, ...(sheet.timeframes || []).map((name) => chip(name, {
      active: timeframe === name,
      onClick: () => { timeframe = name; paintTimes(); },
    })));
    paintSetups();
    paintTimes();
    openSheet({ eyebrow: 'Checklist', title: 'Plan the trade', body: el('div', { class: 'b-stack' },
      tile({ wide: true, pad: 'lg' }, label('Setup'), setup, setups, label('Timeframe'), times),
      btn('Save plan', { wide: true, onClick: async () => {
        const answer = await send({ setup: setup.value.trim(), timeframe }, 'Plan saved');
        if (answer.ok) ctx.closeSheet();
      } })) });
  }

  function editor() {
    const rows = (sheet.groups || []).map((group) => ({
      id: group.id, title: group.title,
      items: (group.items || []).map((item) => ({ id: item.id, label: item.label })), draft: '',
    }));
    const sheetUi = openSheet({ eyebrow: 'Checklist', title: 'The questions', body: el('div', { class: 'b-stack' }) });
    const root = sheetUi.body.firstElementChild;
    const nextId = (prefix) => `${prefix}${Date.now().toString(36)}${Math.random().toString(36).slice(2, 8)}`;
    function repaint() {
      const newGroup = input({ label: 'New group', placeholder: 'Psychology' });
      render(root,
        titleRow('The questions'),
        ...rows.map((group) => tile({ wide: true, pad: 'lg' },
          input({ value: group.title, label: 'Group name', onInput: (value) => { group.title = value.slice(0, 60); } }),
          ...group.items.map((item, index) => el('div', { class: 'b-row' },
            input({ value: item.label, label: 'Question', onInput: (value) => { item.label = value.slice(0, 60); } }),
            btn('×', { sm: true, variant: 'quiet', onClick: () => { group.items.splice(index, 1); repaint(); } }))),
          input({ value: group.draft, label: 'New question', placeholder: 'Volume agrees…',
            onInput: (value) => { group.draft = value.slice(0, 60); } }),
          btn('Add question', { sm: true, variant: 'ghost', onClick: () => {
            if (!group.draft.trim()) return;
            group.items.push({ id: nextId('u'), label: group.draft.trim() });
            group.draft = '';
            repaint();
          } }),
          btn('Remove group', { sm: true, variant: 'quiet', onClick: () => {
            if (!window.confirm(`Remove ${group.title} and its questions?`)) return;
            rows.splice(rows.indexOf(group), 1);
            repaint();
          } }))),
        newGroup,
        btn('Add group', { sm: true, variant: 'ghost', onClick: () => {
          const title = newGroup.value.trim();
          if (!title) return;
          rows.push({ id: nextId('g'), title, items: [], draft: '' });
          repaint();
        } }),
        btn('Save list', { icon: 'check', wide: true, onClick: async () => {
          if (rows.some((group) => !group.title.trim())) { ctx.toast('Every group needs a name', { tone: 'error' }); return; }
          const groups = rows.map((group) => ({ id: group.id, title: group.title.trim() }));
          const items = rows.flatMap((group) => group.items.filter((item) => item.label.trim())
            .map((item) => ({ id: item.id, group: group.id, label: item.label.trim() })));
          const answer = await send({ groups, items }, 'Sheet saved');
          if (answer.ok) ctx.closeSheet();
        } }));
    }
    repaint();
    return sheetUi;
  }

  await reload();
  const off = [ctx.on?.('checklist.changed', () => reload().catch(() => {}))].filter(Boolean);
  return { node: page, dispose: () => off.forEach((dispose) => dispose()) };
}
