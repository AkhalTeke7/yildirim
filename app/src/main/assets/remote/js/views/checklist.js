/**
 * Pre-trade checklist — the nine questions answered before an entry.
 *
 * The sheet lives in the phone's settings, so a tick made here is the same tick
 * the Checklist screen shows, and the phone broadcasts `checklist.changed` when it
 * writes. Nothing is mirrored locally: every action is a PUT, and the server's own
 * answer replaces the page, so two open tabs can never disagree about the score.
 */

import { api } from '../api.js';
import { button, chip, el, field, modal, mono, pill, render, sectionLabel, state, toast } from '../ui.js';

export default async function checklistView(ctx, container, feature) {
  const off = [];
  const page = el('div', { class: 'checklist-page' });
  let sheet = null;
  let busy = false;

  render(container, header(feature), page);

  async function load({ quiet = false } = {}) {
    if (!quiet) render(page, state({ title: 'Reading the sheet', spin: true }));
    try {
      paint(await api.get('/api/checklist'));
    } catch (error) {
      render(page, state({ title: 'Could not read the checklist', text: error.message, tone: 'error' }));
    }
  }

  /** One write at a time; the answer replaces the sheet, it is never merged. */
  async function send(body, message = '') {
    if (busy) return;
    busy = true;
    try {
      paint(await api.put('/api/checklist', body));
      if (message) toast(message, { tone: 'ok' });
    } catch (error) {
      toast(error.message, { tone: 'error', title: 'Not saved' });
    } finally {
      busy = false;
    }
  }

  function checkedIds(view) {
    return view.groups
      .flatMap((group) => group.items)
      .filter((item) => item.checked)
      .map((item) => item.id);
  }

  function paint(view) {
    sheet = view;
    render(page,
      el('div', { class: 'checklist-head' },
        el('div', { class: 'checklist-head__titles' },
          sectionLabel('', 'Pre-trade checklist'),
          el('h1', { class: 'checklist-title', text: 'Before you enter' }),
          el('div', { class: 'checklist-chips' },
            field({
              label: 'Instrument',
              value: view.pair,
              options: view.pairs.map((pair) => [pair, pair]),
              onChange: (pair) => send({ pair }),
            }),
            el('button', {
              class: 'chip chip--button checklist-plan',
              type: 'button',
              title: 'Plan the setup and timeframe',
              onClick: () => openPlan(),
            }, el('span', { text: view.setupLabel })))),
        score(view)),
      el('div', { class: 'checklist-groups' }, view.groups.map((group) => el('section', { class: 'check-group' },
        el('div', { class: 'check-group__head' },
          mono(group.title),
          mono(`${group.done} / ${group.total}`)),
        group.items.map((item) => row(item))))));
  }

  function row(item) {
    const checked = Boolean(item.checked);
    return el('button', {
      class: `check-row${checked ? ' is-checked' : ''}`,
      type: 'button',
      'aria-pressed': String(checked),
      onClick: () => toggle(item.id, checked),
    },
    el('span', { class: 'check-box' }, checked ? checkMark() : null),
    el('span', { class: 'check-row__label', text: item.label }));
  }

  function toggle(itemId, wasChecked) {
    if (!sheet || busy) return;
    const ids = checkedIds(sheet).filter((id) => id !== itemId);
    if (!wasChecked) ids.push(itemId);
    send({ checked: ids });
  }

  function score(view) {
    return el('div', { class: 'checklist-score' },
      el('div', { class: 'checklist-score__row' },
        el('span', { class: 'checklist-score__value', text: String(view.done) }),
        mono(`/ ${view.total}`),
        el('span', { class: `checklist-verdict${view.ready ? ' is-ready' : ''}`, text: view.ready ? 'READY' : 'NOT READY' }),
        button('Reset', {
          variant: 'quiet',
          icon: 'refresh',
          onClick: () => send({ reset: true }, 'Sheet cleared'),
        })),
      el('div', { class: 'checklist-progress' },
        el('div', { class: 'checklist-bar' },
          el('span', {
            class: `checklist-bar__fill${view.ready ? ' is-ready' : ''}`,
            style: { width: `${view.total ? (view.done / view.total) * 100 : 0}%` },
          })),
        el('span', {
          class: 'checklist-left',
          text: view.remaining === 0 ? 'SHEET COMPLETE' : `${view.remaining} LEFT TO CHECK`,
        })));
  }

  /** One dialog for the whole plan: strategy, free text and timeframe. */
  function openPlan() {
    if (!sheet) return;
    const draft = { setup: sheet.setup, timeframe: sheet.timeframe };
    const setupRow = el('div', { class: 'row row--wrap' });
    const timeRow = el('div', { class: 'row row--wrap' });

    const paintSetups = () => render(setupRow,
      sheet.setups.length
        ? sheet.setups.map((name) => chip(name, {
          active: draft.setup === name,
          onClick: () => {
            draft.setup = draft.setup === name ? '' : name;
            custom.input.value = draft.setup;
            paintSetups();
          },
        }))
        : mono('No strategies yet — add one in the journal, or type it below.'));

    const paintTimes = () => render(timeRow, sheet.timeframes.map((timeframe) => chip(timeframe, {
      active: draft.timeframe === timeframe,
      onClick: () => { draft.timeframe = timeframe; paintTimes(); },
    })));

    const custom = field({
      label: 'Setup',
      value: sheet.setup,
      placeholder: 'e.g. BOS retest',
      onInput: (value) => { draft.setup = value.slice(0, 40); paintSetups(); },
    });

    paintSetups();
    paintTimes();

    const dialog = modal({
      title: 'Plan the trade',
      body: [mono('What this sheet is for'), setupRow, custom, mono('Timeframe'), timeRow],
      actions: [
        button('Cancel', { variant: 'quiet', onClick: () => dialog.close() }),
        button('Save plan', {
          icon: 'check',
          onClick: () => {
            dialog.close();
            send({ setup: draft.setup.trim(), timeframe: draft.timeframe }, 'Plan saved');
          },
        }),
      ],
    });
  }

  function checkMark() {
    const ns = 'http://www.w3.org/2000/svg';
    const svg = document.createElementNS(ns, 'svg');
    svg.setAttribute('viewBox', '0 0 24 24');
    svg.setAttribute('width', '12');
    svg.setAttribute('height', '12');
    svg.setAttribute('fill', 'none');
    svg.setAttribute('stroke', 'currentColor');
    svg.setAttribute('stroke-width', '3');
    svg.setAttribute('stroke-linecap', 'round');
    const path = document.createElementNS(ns, 'path');
    path.setAttribute('d', 'M4 12l6 6L20 6');
    svg.appendChild(path);
    return svg;
  }

  // The route that wrote the sheet answers with the whole of it; a tick made on the
  // phone arrives as a bare signal, so the page re-reads instead of guessing.
  off.push(ctx.bus.on('checklist.changed', (data) => {
    if (data?.groups) paint(data);
    else load({ quiet: true });
  }));

  await load();
  return () => off.forEach((dispose) => dispose());
}

function header(feature) {
  return el('div', { class: 'stack', style: { gap: '4px' } },
    sectionLabel(feature.rune || '𐰔', feature.title || 'Checklist'),
    el('div', { class: 'row row--wrap' },
      el('span', { class: 'hint grow', text: feature.summary || '' }),
      pill(`mirrors ${feature.screen || 'ChecklistScreen'}`)));
}
