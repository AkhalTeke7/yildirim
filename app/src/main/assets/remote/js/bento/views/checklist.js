import { region, renderWorkspace } from '../desktop.js';
/**
 * Checklist — the pre-trade sheet as the design's document: one score card, one
 * plan card, and a card per group whose colour, mark and ornament change with
 * the group. Ticks, plan, reset, default restore and the full group/item editor
 * all send Classic's exact `PUT /api/checklist` bodies and redraw from the
 * phone's answer.
 *
 * Every colour here is a palette token, never a hex from the drawing: the six
 * group voices are --teal / --navy / --plum / --rose / --violet / --accent with
 * their own on-* inks, so the card is a redraw on Day, Dawn, Navy and Custom
 * rather than a dark card pasted into a light page.
 */

import { getChecklist, saveChecklist, report } from '../actions.js';
import {
  btn, chip, circleBtn, continuous, el, eyebrow, hint, icon, input, label, mono,
  openSheet, render, select, svgEl, tile,
} from '../kit.js';

// Six voices, in the order the sheet grows. The drawing names the last three
// "Style 04 · Rust", "Style 05 · Slate" and "Style 06 · Olive": the 4th, 5th
// and 6th group you add arrive with their own card colour, their own pale title
// and their own ornament instead of repeating the first three.
const GROUP_VOICES = ['teal', 'navy', 'plum', 'rust', 'slate', 'olive'];
const GROUP_GLYPHS = ['markets', 'analyze', 'warn', 'target', 'journal', 'ai'];
const voiceFor = (index) => GROUP_VOICES[index % GROUP_VOICES.length];
const glyphFor = (index) => GROUP_GLYPHS[index % GROUP_GLYPHS.length];
const rtlText = (value) => /[\u0600-\u06ff\u0750-\u077f\u08a0-\u08ff]/.test(String(value || ''));

/* ------------------------------------------------------------------- artwork */

/** The lime score card: three thin rings and four corner dots, as in the sheet. */
function scoreArt() {
  return el('div', { class: 'b-tile__art' },
    svgEl('svg', { viewBox: '0 0 400 290', preserveAspectRatio: 'xMidYMid slice', class: 'b-check-art', 'aria-hidden': 'true' },
      svgEl('g', { fill: 'none', stroke: 'currentColor', 'stroke-opacity': '.13', 'stroke-width': 2 },
        ...[104, 138, 176].map((r) => svgEl('circle', { cx: 200, cy: 143, r }))),
      svgEl('g', { fill: 'currentColor', 'fill-opacity': '.16' },
        ...[[64, 48], [336, 52], [52, 236], [348, 232]].map(([cx, cy]) => svgEl('circle', { cx, cy, r: 4 })))));
}

/** A quiet trading-plan motif, confined to the top right behind the heading. */
function planArt() {
  return el('div', { class: 'b-tile__art b-check-plan__art' },
    svgEl('svg', { viewBox: '220 0 240 135', preserveAspectRatio: 'xMidYMid meet', class: 'b-check-art', 'aria-hidden': 'true' },
      svgEl('g', { fill: 'none', stroke: 'currentColor', 'stroke-opacity': '.12', 'stroke-width': 1 },
        svgEl('path', { d: 'M230 28H440M230 67H440M230 106H440M264 12V120M320 12V120M376 12V120M432 12V120' })),
      svgEl('rect', { x: 315, y: 30, width: 105, height: 62, rx: 18, fill: 'currentColor', 'fill-opacity': '.08',
        stroke: 'currentColor', 'stroke-opacity': '.26', 'stroke-width': 1.5 }),
      svgEl('path', { d: 'M245 99 L282 78 L310 88 L350 51 L395 34', fill: 'none', stroke: 'var(--accent)',
        'stroke-opacity': '.72', 'stroke-width': 3, 'stroke-linecap': 'round', 'stroke-linejoin': 'round' }),
      svgEl('circle', { cx: 350, cy: 51, r: 4, fill: 'var(--accent)' }),
      svgEl('circle', { cx: 395, cy: 34, r: 5, fill: 'var(--accent)' })));
}

/** A simple check inside the row's own circle — no nested badge or tiny mark. */
function tickMark(on) {
  return svgEl('svg', { viewBox: '0 0 24 24', width: 17, height: 17, 'aria-hidden': 'true' },
    on ? svgEl('path', { d: 'M5 12.5l4.4 4.4L19 7', fill: 'none', stroke: 'currentColor',
      'stroke-width': 3, 'stroke-linecap': 'round', 'stroke-linejoin': 'round' }) : null);
}

/**
 * One ornament per group, drawn exactly as the drawing prints it: in the voice's
 * pale accent — the same hue as the group's title — over the 300×210 sheet,
 * anchored to the card's top-right corner.
 */
function groupArt(index) {
  const line = (d, extra = {}) => svgEl('path', {
    d, fill: 'none', stroke: 'currentColor', 'stroke-linecap': 'round', 'stroke-linejoin': 'round', ...extra,
  });
  const shapes = {
    // 1 · candles
    0: [
      svgEl('g', { fill: 'currentColor', 'fill-opacity': '.14', stroke: 'currentColor', 'stroke-opacity': '.3', 'stroke-width': 2 },
        svgEl('path', { d: 'M170 60v100M210 40v100M250 24v90M130 90v80' }),
        svgEl('rect', { x: 158, y: 86, width: 24, height: 46, rx: 6 }),
        svgEl('rect', { x: 198, y: 64, width: 24, height: 54, rx: 6 }),
        svgEl('rect', { x: 238, y: 40, width: 24, height: 44, rx: 6 }),
        svgEl('rect', { x: 118, y: 110, width: 24, height: 34, rx: 6 })),
    ],
    // 2 · structure, the level it retests, and the lime mark it left
    1: [
      line('M70 160 L120 110 L160 138 L220 66 L270 96', { 'stroke-opacity': '.45', 'stroke-width': 3.5 }),
      line('M160 138H300', { 'stroke-opacity': '.4', 'stroke-width': 2, 'stroke-dasharray': '6 5' }),
      svgEl('circle', { cx: 220, cy: 66, r: 8, fill: 'var(--accent)', 'fill-opacity': '.75' }),
    ],
    // 3 · the risk gauge
    2: [
      line('M80 180A90 90 0 0 1 260 180', { 'stroke-opacity': '.22', 'stroke-width': 16 }),
      line('M80 180A90 90 0 0 1 118 106', { 'stroke-opacity': '.5', 'stroke-width': 16 }),
      line('M170 180 208 112', { 'stroke-opacity': '.7', 'stroke-width': 4 }),
      svgEl('circle', { cx: 170, cy: 180, r: 9, fill: 'currentColor', 'fill-opacity': '.75' }),
    ],
    // 4 · targets
    3: [
      svgEl('g', { fill: 'none', stroke: 'currentColor', 'stroke-width': 3 },
        svgEl('circle', { cx: 150, cy: 105, r: 34, 'stroke-opacity': '.4' }),
        svgEl('circle', { cx: 150, cy: 105, r: 64, 'stroke-opacity': '.25' }),
        svgEl('circle', { cx: 150, cy: 105, r: 94, 'stroke-opacity': '.14' })),
      svgEl('circle', { cx: 150, cy: 105, r: 12, fill: 'currentColor', 'fill-opacity': '.7' }),
    ],
    // 5 · notes, tilted like the sheet's three bars
    4: [
      svgEl('g', { fill: 'none', stroke: 'currentColor', 'stroke-opacity': '.28', 'stroke-width': 3, transform: 'rotate(-8 200 100)' },
        svgEl('rect', { x: 110, y: 40, width: 170, height: 30, rx: 15 }),
        svgEl('rect', { x: 150, y: 84, width: 130, height: 30, rx: 15 }),
        svgEl('rect', { x: 90, y: 128, width: 150, height: 30, rx: 15 })),
    ],
    // 6 · waves
    5: [
      ...[
        [70, '.3'], [110, '.2'], [150, '.12'],
      ].map(([y, opacity]) => line(`M60 ${y}q30-34 60 0t60 0 60 0 60 0`, {
        'stroke-opacity': opacity, 'stroke-width': 3,
      })),
    ],
  };
  return el('div', { class: 'b-tile__art' },
    svgEl('svg', { viewBox: '-10 -10 320 230', preserveAspectRatio: 'xMidYMid meet', class: 'b-check-group__art', 'aria-hidden': 'true' },
      ...(shapes[index % 6] || shapes[0])));
}

/**
 * The score ring: one arc per question, lit up to the number answered. Segments
 * (not a filled donut) so a 9-question sheet reads as nine, and a 20-question
 * sheet still reads as a ring.
 */
function scoreRing(done, total) {
  const n = Math.max(1, Number(total) || 0);
  const answered = Math.max(0, Math.min(n, Number(done) || 0));
  const R = 50, C = 60, gap = 6;
  const point = (degrees) => {
    const angle = ((degrees - 90) * Math.PI) / 180;
    return [(C + R * Math.cos(angle)).toFixed(2), (C + R * Math.sin(angle)).toFixed(2)];
  };
  const arcs = [];
  for (let i = 0; i < n; i += 1) {
    const step = 360 / n;
    const [x0, y0] = point(i * step + gap / 2);
    const [x1, y1] = point((i + 1) * step - gap / 2);
    arcs.push(svgEl('path', {
      d: `M${x0} ${y0} A${R} ${R} 0 0 1 ${x1} ${y1}`,
      fill: 'none',
      stroke: i < answered ? 'currentColor' : 'currentColor',
      'stroke-opacity': i < answered ? '1' : '.2',
      'stroke-width': 9,
      'stroke-linecap': 'round',
    }));
  }
  return el('div', { class: 'b-check-score__ring' },
    svgEl('svg', { viewBox: '0 0 120 120', role: 'img', 'aria-label': `Score ${answered} of ${n}` }, ...arcs),
    el('div', { class: 'b-check-score__center' },
      el('span', { class: 'b-check-score__value', text: String(answered) }),
      el('span', { class: 'b-check-score__max', text: `/ ${n}` })));
}

/* --------------------------------------------------------------------- view */

export default async function checklistView(ctx) {
  const page = el('div', { class: 'b-stack b-check' });
  let sheet = null;
  let confirmed = null;
  let loadVersion = 0;
  let pendingWrites = 0;
  let refreshAfterWrite = false;
  let disposed = false;
  let saving = Promise.resolve();
  const pendingTicks = [];
  const copySheet = (value) => JSON.parse(JSON.stringify(value));

  // Every mutation shares one queue. Socket echoes and earlier GETs must never
  // overwrite a tap that is still waiting for the phone to acknowledge it.
  function enqueue(write) {
    pendingWrites += 1;
    ++loadVersion;
    const result = saving.then(write);
    saving = result.catch(() => {}).then(() => {
      pendingWrites -= 1;
      if (!pendingWrites && refreshAfterWrite && !disposed) {
        refreshAfterWrite = false;
        reload().catch(() => {});
      }
    });
    return result;
  }

  function projectConfirmed() {
    if (!confirmed || disposed) return;
    const next = copySheet(confirmed);
    // Reapply taps made after the acknowledged write, in their original order.
    for (const { id, checked } of pendingTicks) {
      const item = (next.groups || []).flatMap((group) => group.items || []).find((row) => row.id === id);
      if (item) item.checked = checked;
    }
    const all = (next.groups || []).flatMap((group) => {
      group.done = (group.items || []).filter((item) => item.checked).length;
      return group.items || [];
    });
    next.done = all.filter((item) => item.checked).length;
    next.remaining = Math.max(0, (next.total ?? all.length) - next.done);
    next.ready = all.length > 0 && next.done === all.length;
    if (sheet) reconcile(next); else { sheet = next; paint(); }
  }

  async function send(body, message = '') {
    return enqueue(async () => {
      const answer = await report(ctx, () => saveChecklist(body), message);
      if (answer.ok) { confirmed = answer.result; projectConfirmed(); }
      return answer;
    });
  }
  async function reload() {
    const version = ++loadVersion;
    const next = await getChecklist();
    if (disposed || version !== loadVersion) return;
    if (pendingWrites) { refreshAfterWrite = true; return; }
    confirmed = next;
    projectConfirmed();
  }

  function rowFor(item) {
    const on = Boolean(item.checked);
    return el('button', {
      class: `b-check-row${on ? ' is-done' : ''}`,
      type: 'button',
      'aria-pressed': String(on),
      dataset: { item: item.id },
      onClick: () => tick(item.id),
    },
    el('span', { class: 'b-check-row__box' }, tickMark(on)),
    el('span', { class: `b-check-row__label${rtlText(item.label) ? ' b-check-text--fa' : ''}`, dir: 'auto', text: item.label }));
  }

  function groupCard(group, index) {
    const items = group.items || [];
    return el('section', {
      class: `b-check-group b-check-group--${voiceFor(index)}`,
      dataset: { group: String(group.id ?? index) },
    },
      groupArt(index),
      el('div', { class: 'b-check-group__head' },
        el('span', { class: 'b-check-group__badge' }, icon(glyphFor(index), 22, { bare: true })),
        el('span', { class: `b-check-group__label${rtlText(group.title) ? ' b-check-text--fa' : ''}`, dir: 'auto', text: String(group.title || '').toUpperCase() }),
        mono(`${group.done ?? items.filter((item) => item.checked).length} / ${group.total ?? items.length}`, 'b-check-group__count')),
      el('div', { class: 'b-check-group__rows' },
        ...(items.length ? items.map(rowFor) : [hint('No questions in this group yet')])));
  }

  function scoreCard() {
    const done = sheet.done ?? 0;
    const total = sheet.total ?? 0;
    return tile({ tone: 'lime', wide: true, class: 'b-check-score', pad: 'lg' },
      scoreArt(),
      label('Your score'),
      scoreRing(done, total),
      hint(sheet.ready ? 'Ready to enter' : 'Finish your pre-trade checks'));
  }

  function planCard() {
    const pair = sheet.pairLabel || sheet.pair || 'Instrument';
    return tile({ tone: 'violet', wide: true, class: 'b-check-plan', pad: 'lg' },
      planArt(),
      el('h2', { class: 'b-check-plan__title', text: 'Plan the trade' }),
      el('div', { class: 'b-check-plan__pills' },
        el('span', { class: 'b-check-pill', text: pair }),
        el('span', { class: 'b-check-pill', text: sheet.timeframe || 'Timeframe' })),
      mono(`${pair} · ${sheet.setup || 'No setup'} · ${sheet.timeframe || '—'}`, 'b-check-plan__note'),
      el('div', { class: 'b-check-plan__actions' },
        btn('Edit plan', { class: 'b-check-plan__edit', onClick: planSheet }),
        btn('Reset checks', { class: 'b-check-plan__reset', onClick: () => send({ reset: true }, 'Sheet cleared') }),
        btn('Restore defaults', {
          class: 'b-check-plan__restore',
          disabled: sheet.isDefault !== false,
          onClick: () => send({ restoreDefaults: true }, 'Default sheet restored'),
        })));
  }

  /* ------------------------------------------------------------ the tick */

  /**
   * A tick must feel like a tick. The row, its group's count, the ring and the
   * footer are painted in place from a local mirror of the sheet, and only then
   * is the toggle sent; the phone's answer is reconciled when it arrives. A
   * failed write puts the tick back and says so. Nothing here rebuilds the
   * document, so a tap costs one class change instead of forty nodes.
   */
  const shapeOf = (next) => JSON.stringify({
    pair: next.pair, setup: next.setup, timeframe: next.timeframe, isDefault: next.isDefault,
    groups: (next.groups || []).map((group) => ({
      id: group.id, title: group.title,
      items: (group.items || []).map((item) => ({ id: item.id, label: item.label })),
    })),
  });

  const rowNodes = () => {
    const rows = new Map();
    page.querySelectorAll('.b-check-row[data-item]').forEach((node) => rows.set(node.dataset.item, node));
    return rows;
  };
  const rowNode = (id, rows = rowNodes()) => rows.get(String(id)) || null;

  function findItem(id) {
    for (const group of sheet.groups || []) {
      const item = (group.items || []).find((row) => row.id === id);
      if (item) return { group, item };
    }
    return null;
  }

  /** Paint one row's state without touching the rest of the card. */
  function paintRow(id, on) {
    const node = rowNode(id);
    if (!node) return;
    node.classList.toggle('is-done', on);
    node.setAttribute('aria-pressed', String(on));
    const box = node.querySelector('.b-check-row__box');
    if (box) render(box, tickMark(on));
  }

  /** The figures that follow the ticks: ring, score, per-group count, footer. */
  function paintNumbers() {
    const done = Number(sheet.done) || 0;
    const remaining = Number(sheet.remaining) || 0;
    const value = page.querySelector('.b-check-score__value');
    if (value) value.textContent = String(done);
    page.querySelectorAll('.b-check-score__ring path').forEach((arc, index) => {
      arc.setAttribute('stroke-opacity', index < done ? '1' : '.2');
    });
    const ready = page.querySelector('.b-check-score .b-hint');
    if (ready) ready.textContent = sheet.ready ? 'Ready to enter' : 'Finish your pre-trade checks';
    const cards = new Map();
    page.querySelectorAll('.b-check-group[data-group]').forEach((node) => cards.set(node.dataset.group, node));
    (sheet.groups || []).forEach((group) => {
      const count = cards.get(String(group.id))?.querySelector('.b-check-group__count');
      if (count) count.textContent = `${group.done ?? 0} / ${group.total ?? (group.items || []).length}`;
    });
    const status = page.querySelector('.b-check-status .b-mono');
    if (status) status.textContent = remaining === 0 ? 'READY TO ENTER' : `${remaining} LEFT TO CHECK`;
  }

  /** Move the local mirror, then the pixels. */
  function moveTick(id, on) {
    const hit = findItem(id);
    if (!hit) return;
    hit.item.checked = on;
    hit.group.done = (hit.group.items || []).filter((row) => row.checked).length;
    const all = (sheet.groups || []).flatMap((group) => group.items || []);
    sheet.done = all.filter((row) => row.checked).length;
    sheet.remaining = Math.max(0, (sheet.total ?? all.length) - sheet.done);
    sheet.ready = all.length > 0 && sheet.done === all.length;
    paintRow(id, on);
    paintNumbers();
  }

  function tick(id) {
    const hit = findItem(id);
    if (!hit) return;
    const operation = { id, checked: !hit.item.checked };
    pendingTicks.push(operation);
    moveTick(id, operation.checked);
    enqueue(async () => {
      try {
        confirmed = await saveChecklist({ setItem: operation });
      } catch (error) {
        ctx?.toast?.(error?.message || String(error), { tone: 'error' });
      } finally {
        const index = pendingTicks.indexOf(operation);
        if (index !== -1) pendingTicks.splice(index, 1);
        if (!disposed) projectConfirmed();
      }
    });
  }

  /** The phone's answer: same questions → patch the ticks, otherwise redraw. */
  function reconcile(answer) {
    if (!answer || typeof answer !== 'object') return;
    const sameQuestions = shapeOf(answer) === shapeOf(sheet);
    sheet = answer;
    if (!sameQuestions) { paint(); return; }
    const rows = rowNodes();
    (sheet.groups || []).forEach((group) => (group.items || []).forEach((item) => {
      const node = rowNode(item.id, rows);
      if (node && node.classList.contains('is-done') !== Boolean(item.checked)) paintRow(item.id, Boolean(item.checked));
    }));
    paintNumbers();
  }

  function paint() {
    if (!sheet) return;
    const groups = sheet.groups || [];
    const groupsRegion = region('groups');
    groupsRegion.classList.add('b-check-groups');
    renderWorkspace(page, 'checklist',
      region('heading', el('div', { class: 'b-check-head' },
        el('div', { class: 'b-check-head__text' },
          eyebrow('Trading journal'),
          el('h1', { class: 'b-title', text: 'Checklist' })),
        el('div', { class: 'b-check-head__actions' },
          el('span', { class: 'b-check-live' }, el('i', { 'aria-hidden': 'true' }), 'Live'),
          circleBtn('pencil', { label: 'Edit the questions', onClick: editor })))),
      region('plan', el('div', { class: 'b-check-hero' }, scoreCard(), planCard())),
      groupsRegion);
    groups.forEach((group, index) => groupsRegion.append(groupCard(group, index)));
    groupsRegion.append(el('div', { class: 'b-check-status' },
      mono(sheet.remaining === 0 ? 'READY TO ENTER' : `${sheet.remaining ?? 0} LEFT TO CHECK`)));
  }

  function planSheet() {
    let pair = sheet.pair || '';
    let timeframe = sheet.timeframe || '';
    let setup = sheet.setup || '';
    const pairs = [...new Set([pair, ...(sheet.pairs || [])].filter(Boolean))];
    const times = el('div', { class: 'b-plan-editor__times' });
    const summary = el('strong', { class: 'b-plan-editor__summary-value' });
    const updateSummary = () => { summary.textContent = [pair || 'Pick an instrument', setup.trim() || 'No setup', timeframe || '—'].join(' · '); };
    const paintTimes = () => render(times, ...(sheet.timeframes || []).map((name) => chip(name, {
      active: timeframe === name,
      onClick: () => { timeframe = name; paintTimes(); updateSummary(); },
    })));
    const instrument = select(pairs, pair, (value) => { pair = value; updateSummary(); }, { label: 'Instrument', icon: 'markets' });
    const setupField = input({ value: setup, label: 'Setup', placeholder: 'Describe your setup', maxlength: 80,
      onInput: (value) => { setup = value; updateSummary(); } });
    paintTimes(); updateSummary();
    const plan = el('div', { class: 'b-plan-editor' },
      el('section', { class: 'b-plan-editor__instrument' }, label('Instrument'), instrument),
      el('section', { class: 'b-plan-editor__setup' }, label('Setup'), setupField),
      el('section', { class: 'b-plan-editor__timeframe' }, label('Timeframe'), times),
      el('div', { class: 'b-plan-editor__summary' }, label('Your plan'), summary),
      btn('Save plan', { class: 'b-plan-editor__save', onClick: async () => {
        const answer = await send({ pair: pair.trim(), setup: setup.trim(), timeframe }, 'Plan saved');
        if (answer.ok) sheetUi.close();
      } }));
    const sheetUi = openSheet({ eyebrow: 'Checklist', title: 'Plan the trade', body: plan });
    sheetUi.panel.classList.add('b-plan-sheet');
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
        hint('Organise the checks you want to answer before entering a trade.'),
        ...rows.map((group, groupIndex) => tile({ wide: true, pad: 'lg', class: 'b-question-editor' },
          el('div', { class: 'b-question-editor__heading' }, icon(glyphFor(groupIndex), 22, { bare: true }), label(`Group ${groupIndex + 1}`)),
          input({ value: group.title, label: 'Group name', icon: 'folder', badgeSize: 22, onInput: (value) => { group.title = value.slice(0, 60); } }),
          ...group.items.map((item, index) => el('div', { class: 'b-question-editor__row' },
            input({ value: item.label, label: `Question ${index + 1}`, icon: 'check', badgeSize: 22, onInput: (value) => { item.label = value.slice(0, 60); } }),
            circleBtn('trash', { size: 'sm', label: `Remove question ${index + 1}`, onClick: () => { group.items.splice(index, 1); repaint(); } }))),
          continuous(input({ value: group.draft, label: 'New question', icon: 'plus', badgeSize: 22, placeholder: 'Volume agrees…',
            onInput: (value) => { group.draft = value.slice(0, 60); } }),
          btn('Add question', { sm: true, icon: 'plus', onClick: () => {
            if (!group.draft.trim()) return;
            group.items.push({ id: nextId('u'), label: group.draft.trim() });
            group.draft = '';
            repaint();
          } })),
          btn('Remove group', { sm: true, icon: 'trash', variant: 'quiet', onClick: () => {
            if (!window.confirm(`Remove ${group.title} and its questions?`)) return;
            rows.splice(rows.indexOf(group), 1);
            repaint();
          } }))),
        continuous(newGroup, btn('Add group', { sm: true, icon: 'plus', onClick: () => {
          const title = newGroup.value.trim();
          if (!title) return;
          rows.push({ id: nextId('g'), title, items: [], draft: '' });
          repaint();
        } })),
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

  // Broadcasts can arrive out of order, including echoes of our own writes.
  // Fetch the current phone state instead of trusting an older event payload;
  // defer that read until all local changes have landed.
  const off = [ctx.on?.('checklist.changed', () => {
    if (pendingWrites) { refreshAfterWrite = true; return; }
    reload().catch(() => {});
  })].filter(Boolean);
  return { node: page, dispose: () => { disposed = true; ++loadVersion; off.forEach((dispose) => dispose()); } };
}
