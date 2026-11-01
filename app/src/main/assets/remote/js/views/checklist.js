/**
 * Pre-trade checklist — the nine questions answered before an entry.
 *
 * The sheet lives in the phone's settings, so a tick made here is the same tick
 * the Checklist screen shows, and the phone broadcasts `checklist.changed` when it
 * writes. Nothing is mirrored locally: every action is a PUT, and the server's own
 * answer replaces the page, so two open tabs can never disagree about the score.
 */

import { api } from '../api.js';
import {
  button, chip, el, field, iconButton, modal, mono, pill, render, renderKeepingPlace,
  sectionLabel, state, toast,
} from '../ui.js';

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
    // Ticking a question repaints the sheet, and a plain re-render dropped the page back
    // to the top: the box filled and the scroll position was gone. The place is kept.
    renderKeepingPlace(page,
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
      addSection(view),
      el('div', { class: 'checklist-groups' }, view.groups.map((group) => el('section', { class: 'check-group' },
        el('div', { class: 'check-group__head' },
          mono(group.title),
          mono(`${group.done} / ${group.total}`)),
        group.items.map((item) => row(item))))));
  }

  /**
   * The add section — open all the time, between the score and the questions, because
   * a sheet you cannot see how to extend is a sheet you stop using. One field, the
   * heading it will be filed under, and the phone's own bank of suggestions a tap away.
   * The phone filters that bank against the sheet, so nothing is ever offered twice.
   */
  function addSection(view) {
    const draft = { group: view.groups[0]?.id || 'market', label: '' };
    const question = field({
      label: 'Question',
      placeholder: 'e.g. Volume agrees with the break',
      onInput: (value) => { draft.label = value.slice(0, 60); },
    });
    const groups = el('div', { class: 'check-add__groups' });

    const add = (label, group) => {
      const clean = String(label || '').trim().slice(0, 60);
      if (!clean) return;
      draft.label = '';
      question.input.value = '';
      send({ addItem: { group, label: clean } }, 'Question added');
    };

    const paintGroups = () => render(groups, view.groups.map((group) => chip(group.title, {
      active: draft.group === group.id,
      onClick: () => { draft.group = group.id; paintGroups(); },
    })));
    paintGroups();

    const offers = (view.suggestions || []).slice(0, 6);
    return el('section', { class: 'check-add' },
      el('div', { class: 'check-add__head' },
        mono('ADD A QUESTION'),
        mono(`${view.total} / ${view.limit ?? 40}`)),
      el('div', { class: 'check-add__row' },
        question,
        button('Add', { icon: 'plus', onClick: () => add(draft.label, draft.group) })),
      groups,
      offers.length
        ? el('div', { class: 'check-add__suggest' },
          mono('SUGGESTED'),
          el('div', { class: 'check-add__chips' }, offers.map((offer) => chip(offer.label, {
            onClick: () => add(offer.label, offer.group),
          }))))
        : null);
  }

  /**
   * One question. The check mark is always in the DOM and the label carries its own
   * rule, so ticking animates: the box fills and a red line draws through the text
   * while the phone is told what happened.
   */
  function row(item) {
    const checked = Boolean(item.checked);
    const node = el('div', {
      class: `check-row${checked ? ' is-checked' : ''}`,
      'data-item': item.id,
    },
    el('button', {
      class: 'check-row__main',
      type: 'button',
      'aria-pressed': String(checked),
      // The repaint after a tick rebuilds this button, so it says where it was: focus
      // (and with it the reading position) comes back to the same question.
      'data-place': item.id,
      onClick: () => toggle(item.id, node),
    },
    el('span', { class: 'check-box' }, checkMark()),
    el('span', { class: 'check-row__label', text: item.label })));
    return node;
  }

  function toggle(itemId, node) {
    if (!sheet || busy) return;
    const wasChecked = node.classList.contains('is-checked');
    // Paint the answer before asking, so the animation is not waiting on the phone.
    node.classList.toggle('is-checked', !wasChecked);
    node.querySelector('.check-row__main').setAttribute('aria-pressed', String(!wasChecked));
    const ids = checkedIds(sheet).filter((id) => id !== itemId);
    if (!wasChecked) ids.push(itemId);
    send({ checked: ids });
  }

  /**
   * The list itself. One dialog for all three groups: every question is an input
   * (rename), a bin (remove), and each group ends with a line to add one. Saving
   * sends the whole list, so the phone validates it once and answers with the sheet.
   */
  function openEditor() {
    if (!sheet) return;
    const rows = sheet.groups.map((group) => ({
      id: group.id,
      title: group.title,
      items: group.items.map((item) => ({ id: item.id, label: item.label })),
      draft: '',
    }));
    const body = el('div', { class: 'check-editor' });
    const dialog = modal({
      title: 'The questions on this sheet',
      body,
      actions: [
        button('Cancel', { variant: 'quiet', onClick: () => dialog.close() }),
        button('Restore defaults', {
          variant: 'ghost',
          icon: 'refresh',
          onClick: () => { dialog.close(); send({ restoreDefaults: true }, 'Default sheet restored'); },
        }),
        button('Save list', {
          icon: 'check',
          onClick: () => {
            dialog.close();
            const items = rows.flatMap((group) => group.items
              .filter((item) => item.label.trim())
              .map((item) => ({ id: item.id, group: group.id, label: item.label.trim() })));
            send({ items }, 'Sheet saved');
          },
        }),
      ],
    });
    paintEditor(body, rows);
    return dialog;
  }

  function paintEditor(body, rows) {
    render(body, rows.map((group) => el('section', { class: 'check-editor__group' },
      el('div', { class: 'check-editor__head' }, mono(group.title), mono(`${group.items.length}`)),
      group.items.length
        ? group.items.map((item, index) => el('div', { class: 'check-editor__row' },
          field({
            label: 'Question',
            value: item.label,
            onInput: (value) => { item.label = value.slice(0, 60); },
          }),
          iconButton('trash', {
            title: 'Remove this question',
            onClick: () => { group.items.splice(index, 1); paintEditor(body, rows); },
          })))
        : el('p', { class: 'hint', text: 'No questions in this group yet.' }),
      el('div', { class: 'check-editor__add' },
        field({
          label: 'New question',
          value: group.draft,
          placeholder: 'e.g. Volume agrees with the break',
          onInput: (value) => { group.draft = value.slice(0, 60); },
        }),
        iconButton('plus', {
          title: 'Add this question',
          onClick: () => {
            const label = group.draft.trim();
            if (!label) return;
            group.items.push({ id: `u${Date.now().toString(36)}${group.items.length}`, label });
            group.draft = '';
            paintEditor(body, rows);
          },
        })))) ,
    el('p', { class: 'hint hint--dim', text: 'Ticking a question never changes this list — only this dialog does.' }));
  }

  function score(view) {
    return el('div', { class: 'checklist-score' },
      el('div', { class: 'checklist-score__row' },
        el('span', { class: 'checklist-score__value', text: String(view.done) }),
        mono(`/ ${view.total}`),
        el('span', { class: `checklist-verdict${view.ready ? ' is-ready' : ''}`, text: view.ready ? 'READY' : 'NOT READY' }),
        button('Edit list', {
          variant: 'quiet',
          icon: 'pencil',
          title: 'Add, rename or remove the questions on this sheet',
          onClick: () => openEditor(),
        }),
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
