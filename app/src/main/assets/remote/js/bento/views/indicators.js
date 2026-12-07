import { indicatorInputName, indicatorInputHelp } from '../../indicator-input-labels.js';
import { region, renderWorkspace } from '../desktop.js';
/**
 * Indicators & Pine — the shared library, per-chart attachments and interpreter.
 *
 * Classic's `/api/indicators/library`, `/api/indicators/chart`, `/api/indicators/run`
 * and `/api/indicators/compatibility` contracts are used unchanged. Editors,
 * attach/detach, visibility/overlay, settings and import are Bento sheets.
 */
import {
  report, getChart, getAttached, getLibrary, getCompatibility, getScript,
  getAttachmentDetail, attachIndicator, updateAttachment, detachIndicator,
  saveScript, updateScript, deleteScript, runIndicator, hideAttachment,
} from '../actions.js';
import {
  btn, chip, circleBtn, crumb, el, hint, icon, input, label, mono, openSheet, render,
  scrollRow, tile, titleRow, toggle, textarea, select,
} from '../kit.js';

const DEFAULT_CODE = '//@version=6\nindicator("My study", overlay = true)\nplot(close, "Close")\n';

export default async function indicatorsView(ctx) {
  const page = el('div', { class: `b-stack${ctx.embeddedChart ? ' b-chart-embedded' : ''}` });
  const editorHost = el('div', { class: 'b-desktop-only b-pine-editor' });
  let disposed = false;
  let editorGeneration = 0;
  let reloadGeneration = 0;
  let target = { symbol: '', interval: '' };
  const paneIndex = Number.isInteger(ctx.chartTarget?.paneIndex) ? ctx.chartTarget.paneIndex : 0;
  let library = [];
  let attached = [];
  let hidden = new Set();
  let compatibility = {};
  let issues = [];
  let tab = 'chart';
  let term = '';
  let newName = '';
  let newCode = '';
  let savedDraftId = null;
  const cardsHost = el('div', { class: 'b-indicator-cards' });

  async function reload() {
    const ticket = ++reloadGeneration;
    const [chartPayload, libraryPayload, compat] = await Promise.all([
      getChart().catch(() => ({})), getLibrary(), getCompatibility(),
    ]);
    const nextTarget = ctx.chartTarget
      ? { symbol: ctx.chartTarget.symbol || '', interval: ctx.chartTarget.interval || '', paneIndex }
      : { symbol: chartPayload.symbol || '', interval: chartPayload.interval || '', paneIndex };
    const payload = nextTarget.symbol ? await getAttached(nextTarget) : {};
    if (disposed || ticket !== reloadGeneration) return;
    target = nextTarget;
    library = libraryPayload.scripts || libraryPayload.library || [];
    compatibility = compat || {};
    attached = payload.attached || [];
    hidden = new Set(payload.hidden || []);
    paint();
  }
  async function act(call, message) {
    const answer = await report(ctx, call, message);
    if (answer.ok) await reload();
    else if (!disposed) paint(); // revert a switch if the phone refused the update
    return answer;
  }

  function attachedCard(item, index) {
    const visible = item.visible !== false;
    const control = toggle(visible, (value) => act(() => updateAttachment(item.id, { visible: value }), 'Visibility updated'));
    control.setAttribute('aria-label', `Show ${item.title || item.name || 'study'}`);
    return tile({ tone: ['violet', 'teal', 'navy'][index % 3], art: 'ab', wide: true, pad: 'lg', class: 'b-indicator-card' },
      el('div', { class: 'b-indicator-card__head' }, icon('analyze', 34),
        el('strong', { text: item.title || item.name || 'Study' }), control),
      el('div', { class: 'b-indicator-card__tags' },
        chip(item.scriptId ? 'Library' : 'Custom', { sm: true }),
        item.overlay === undefined ? null : chip(item.overlay ? 'Overlay' : 'Pane', { sm: true }),
        chip(!visible ? 'Paused' : hidden.has(item.id) ? 'Hidden on chart' : 'Active', { sm: true })),
      el('div', { class: 'b-indicator-card__actions' },
        btn('Edit code', { sm: true, variant: 'quiet', onClick: () => attachmentCode(item) }),
        btn('Settings', { sm: true, variant: 'quiet', onClick: () => attachmentSettings(item) }),
        btn('Run', { sm: true, variant: 'quiet', onClick: () => run(item) }),
        circleBtn('trash', { label: `Detach ${item.title || item.name || 'study'}`, onClick: () => act(
          () => detachIndicator(item.id), 'Study detached') })));
  }

  function libraryCard(script, index) {
    const builtin = Boolean(script.builtin || script.builtIn);
    const name = script.name || script.title || 'Script';
    return tile({ tone: ['violet', 'teal', 'navy'][index % 3], art: 'bc', wide: true, pad: 'lg', class: 'b-indicator-card' },
      el('div', { class: 'b-indicator-card__head' }, icon('code', 34),
        el('div', { class: 'b-indicator-card__name' }, el('strong', { text: name }),
          hint(`${builtin ? 'Built-in' : 'Custom'} · Pine platform`)),
        circleBtn('plus', { label: `Attach ${name}`, variant: 'accent', onClick: () => attach(script) })),
      el('div', { class: 'b-indicator-card__actions' },
        btn('Attach', { sm: true, variant: 'quiet', onClick: () => attach(script) }),
        btn('Edit', { sm: true, variant: 'quiet', onClick: () => scriptEditor(script) }),
        btn('Rename', { sm: true, variant: 'quiet', onClick: () => rename(script) }),
        builtin ? null : btn('Delete', { sm: true, variant: 'quiet', onClick: () => act(
          () => deleteScript(script.id), 'Script deleted') })));
  }

  function paintCards() {
    const query = term.trim().toLocaleLowerCase();
    if (tab === 'chart') {
      const shown = attached.filter((item) => `${item.title || item.name || ''}`.toLocaleLowerCase().includes(query));
      render(cardsHost, ...(shown.length ? shown.map(attachedCard) : [tile({ wide: true, pad: 'sm', class: 'b-indicator-empty' },
        label(query ? 'No matching studies' : 'No studies on chart'),
        hint(query ? 'Try another search.' : 'Attach one from the library to draw it on the live chart.'))]),
      tile({ dashed: true, wide: true, pad: 'lg', class: 'b-indicator-add-library', click: () => { tab = 'library'; term = ''; paint(); } },
        icon('plus', 30), el('span', {}, el('strong', { text: 'Add from library' }), hint(`${library.length} available`))));
    } else if (tab === 'library') {
      const shown = library.filter((item) => `${item.name || item.title || ''}`.toLocaleLowerCase().includes(query));
      render(cardsHost, ...(shown.length ? shown.map(libraryCard) : [tile({ wide: true, pad: 'lg' },
        label('No studies found'), hint(query ? 'Try another search.' : 'The library is empty.'))]));
    }
  }

  function addForm() {
    const name = input({ value: newName, label: 'Study title', placeholder: 'My custom study',
      onInput: (value) => { newName = value; savedDraftId = null; } });
    const code = textarea({ value: newCode, label: 'Pine source', placeholder: '//@version=6\nindicator("Study", overlay=true)',
      onInput: (value) => { newCode = value; savedDraftId = null; } });
    const file = el('input', { type: 'file', accept: '.pine,.txt,text/plain', hidden: true });
    file.addEventListener('change', async () => {
      const picked = file.files?.[0];
      if (!picked) return;
      try { newCode = await picked.text(); code.value = newCode; savedDraftId = null; }
      catch (error) { ctx.toast(error.message || 'Could not read that file', { tone: 'error' }); }
    });
    let busy = false;
    const attachButton = btn('Attach to chart', { icon: 'plus', onClick: async () => {
      if (busy) return;
      if (!target.symbol) { ctx.toast('Open a chart first', { tone: 'error' }); return; }
      if (!newCode.trim()) { ctx.toast('A script needs code', { tone: 'error' }); return; }
      busy = true; attachButton.disabled = true;
      const answer = await report(ctx, async () => {
        if (!savedDraftId) {
          const saved = await saveScript({ name: newName.trim() || 'Custom study', code: newCode });
          savedDraftId = saved.id || null;
        }
        return attachIndicator(savedDraftId ? { scriptId: savedDraftId, ...target }
          : { title: newName.trim() || 'Custom study', code: newCode, ...target });
      }, 'Added to chart');
      busy = false; attachButton.disabled = false;
      if (answer.ok) { newName = ''; newCode = ''; savedDraftId = null; tab = 'chart'; await reload(); }
    } });
    return tile({ wide: true, pad: 'lg', class: 'b-indicator-add-form' },
      label('Add Pine script'), name, code, file,
      el('div', { class: 'b-row b-row--wrap' }, attachButton,
        btn('Import file', { icon: 'code', variant: 'ghost', onClick: () => file.click() })));
  }

  function selectTab(next) {
    tab = next; term = '';
    paint();
    page.querySelector('[role="tab"][aria-selected="true"]')?.focus({ preventScroll: true });
  }

  function paint() {
    paintCards();
    const tabs = el('div', { class: 'b-segment b-indicator-tabs', role: 'tablist', 'aria-label': 'Indicators' },
      ...[['chart', `On chart · ${attached.length}`], ['library', `Library · ${library.length}`], ['add', 'Add']]
        .map(([id, text]) => el('button', { class: `b-segment__item${tab === id ? ' is-active' : ''}`,
          type: 'button', role: 'tab', 'aria-selected': String(tab === id), text,
          onClick: () => selectTab(id),
          onKeydown: (event) => {
            const order = ['chart', 'library', 'add'];
            const index = order.indexOf(id);
            let next = index;
            if (event.key === 'ArrowRight') next = (index + 1) % order.length;
            else if (event.key === 'ArrowLeft') next = (index + order.length - 1) % order.length;
            else if (event.key === 'Home') next = 0;
            else if (event.key === 'End') next = order.length - 1;
            else return;
            event.preventDefault(); selectTab(order[next]);
          } })));

    const search = tab === 'add' ? null : input({ value: term, label: 'Search indicators', placeholder: 'Search indicators',
      onInput: (value) => { term = value; paintCards(); } });
    renderWorkspace(page, 'indicators',
      region('crumb', crumb('Markets', () => ctx.go('markets'))),
      region('heading', titleRow('Indicators')),
      region('intro', hint(`${target.symbol || 'No chart open'} ${target.interval || ''} · ${attached.length} on chart · Engine ${compatibility.engine || '—'}`)),
      region('issues', issues.length ? tile({ tone: 'plum', wide: true, pad: 'lg' }, label('Run issues'), ...issues.map((issue) => hint(issue))) : null),
      region('tabs', tabs), region('search', search),
      region('attachments', tab === 'chart' ? cardsHost : null),
      region('library', tab === 'library' ? cardsHost : null),
      region('add', tab === 'add' && !editorHost.childElementCount ? addForm() : null),
      region('editor', tab === 'add' && editorHost.childElementCount ? editorHost : null));
  }

  async function attach(script) {
    if (!target.symbol) {
      ctx.toast('Open a chart first — indicators attach to a symbol across timeframes', { tone: 'error' });
      return;
    }
    const answer = await act(() => attachIndicator({ scriptId: script.id, ...target }), `${script.name || script.title} attached`);
    if (answer.ok) { tab = 'chart'; term = ''; paint(); }
  }

  async function attachmentCode(item) {
    let full;
    try { full = { ...item, ...(await getAttachmentDetail(item.id)) }; }
    catch (error) { ctx.toast(error.message, { tone: 'error' }); return; }
    if (disposed) return;
    const code = textarea({ value: full.code || '', label: 'Code snapshot' });
    code.style.minHeight = '260px';
    openSheet({ eyebrow: 'Attached study', title: item.title || item.name || 'Edit code',
      body: el('div', { class: 'b-stack' }, tile({ wide: true, pad: 'lg' }, label('Pine source'), code,
        hint('Changes apply to this chart snapshot. The library original is unchanged.')),
      btn('Save code', { icon: 'check', wide: true, onClick: async () => {
        if (!code.value.trim()) { ctx.toast('A script needs code', { tone: 'error' }); return; }
        const answer = await report(ctx, () => updateAttachment(item.id, { code: code.value }), 'Code saved');
        if (answer.ok) { ctx.closeSheet(); await reload(); }
      } })) });
  }

  async function run(item) {
    if (!target.symbol) { ctx.toast('Open a chart first', { tone: 'error' }); return; }
    try {
      const answer = await runIndicator({ attachmentId: item.id, ...target, paneIndex, settings: item.settings || {} });
      issues = [];
      if (answer?.error) issues.push(`${item.title || item.name}: ${answer.error.message || 'Run failed'}`);
      else if (!answer?.result) issues.push(`${item.title || item.name}: No result returned`);
      else ctx.toast('Indicator run on the phone', { tone: 'ok' });
      paint();
    } catch (error) {
      ctx.toast(error.message, { tone: 'error' });
    }
  }

  async function scriptEditor(script) {
    const ticket = ++editorGeneration;
    let full = script;
    if (script?.id) {
      try { full = { ...script, ...(await getScript(script.id)) }; }
      catch (error) { ctx.toast(error.message, { tone: 'error' }); }
    }
    if (disposed || ticket !== editorGeneration) return;
    const builtin = Boolean(script?.builtin || script?.builtIn);
    let editorSheet = null;
    const name = input({ value: full?.name || '', label: 'Name' });
    const code = textarea({ value: full?.code || DEFAULT_CODE, label: 'Pine Script' });
    code.style.minHeight = '260px';
    const file = el('input', { type: 'file', accept: '.pine,.txt,text/plain', hidden: true });
    file.addEventListener('change', async () => {
      const picked = file.files?.[0];
      if (!picked) return;
      code.value = await picked.text();
    });
    const body = el('div', { class: 'b-stack' },
        tile({ wide: true, pad: 'lg' }, label('Name'), name, label('Code'), code, file,
          btn('Import .pine', { sm: true, variant: 'ghost', onClick: () => file.click() }),
          hint(builtin ? 'A bundled sample: saving creates a copy and leaves the original untouched.'
            : 'Stored on the phone; attached charts keep their own snapshot of the code.')),
        btn('Save', { icon: 'check', wide: true, onClick: async () => {
          if (!code.value.trim()) { ctx.toast('A script needs code', { tone: 'error' }); return; }
          const answer = await report(ctx, () => saveScript({
            id: builtin ? undefined : script?.id,
            name: name.value.trim() || 'Untitled',
            code: code.value,
          }), 'Script saved');
          if (answer.ok) { editorSheet?.close(); await reload(); }
        } }));
    if (window.matchMedia('(min-width: 721px)').matches) {
      render(editorHost, titleRow(full?.name || 'My study'), body,
        btn('Run it now', { icon: 'play', wide: true, onClick: async () => {
          const answer = await report(ctx, () => runIndicator({ code: code.value, ...target, paneIndex }), 'Script evaluated');
          if (answer.ok && answer.result?.error) ctx.toast(answer.result.error.message || 'Script failed', { tone: 'error' });
        } }));
      tab = 'add';
      term = '';
      paint();
    } else editorSheet = openSheet({ eyebrow: script ? 'Edit script' : 'New script', title: full?.name || 'Pine Script', body });
  }

  function rename(script) {
    const name = input({ value: script.name || '', label: 'Name' });
    openSheet({ eyebrow: 'Library', title: 'Rename script', body: el('div', { class: 'b-stack' },
      tile({ wide: true, pad: 'lg' }, label('Name'), name),
      btn('Rename', { wide: true, onClick: async () => {
        if (!name.value.trim()) { ctx.toast('A script needs a name', { tone: 'error' }); return; }
        const answer = await report(ctx, () => updateScript(script.id, { name: name.value.trim() }), 'Renamed');
        if (answer.ok) { ctx.closeSheet(); await reload(); }
      } })) });
  }

  async function attachmentSettings(item) {
    let full = item;
    try { full = { ...item, ...(await getAttachmentDetail(item.id)) }; }
    catch (error) { ctx.toast(error.message, { tone: 'error' }); return; }
    if (disposed) return;
    const draftSettings = { ...(full.settings || {}) };
    const targetAtOpen = { ...target, paneIndex };
    // Paint the phone's declarations immediately; a slow live run must never
    // hold the settings sheet hostage. The run can enrich them afterwards.
    let specs = Array.isArray(full.inputs) ? full.inputs : [];
    const controlsRoot = el('div', { class: 'b-stack b-indicator-inputs' });
    function paintInputs() {
      const controls = [];
      const declared = new Set();
      for (const spec of specs) {
        if (!spec.id || declared.has(spec.id)) continue;
        declared.add(spec.id);
        const kind = String(spec.kind || '').toUpperCase();
        const title = indicatorInputName(spec.title || spec.id);
        const current = String(draftSettings[spec.id] ?? spec.default ?? '');
        if (kind === 'BOOL') {
          const control = toggle(current.toLowerCase() === 'true', (value) => { draftSettings[spec.id] = String(value); });
          control.setAttribute('aria-label', title);
          controls.push(tile({ pad: 'sm' }, label(title), control));
        } else if ((Array.isArray(spec.options) && spec.options.length) || kind === 'TIMEFRAME') {
          const values = (spec.options?.length ? spec.options : ['1', '5', '15', '60', '240', '1D', '1W']).map(String);
          if (current && !values.includes(current)) values.push(current);
          const row = scrollRow();
          row.setAttribute('role', 'group');
          row.setAttribute('aria-label', title);
          const paintOptions = (focus = null) => {
            const buttons = values.map((value) => {
              const active = String(draftSettings[spec.id] ?? spec.default ?? '') === value;
              const button = chip(value, { sm: true, active, onClick: () => {
                draftSettings[spec.id] = value;
                paintOptions(value);
              } });
              button.setAttribute('aria-pressed', String(active));
              return button;
            });
            render(row, ...buttons);
            if (focus !== null) buttons.find((button) => button.textContent === focus)?.focus({ preventScroll: true });
          };
          paintOptions();
          controls.push(tile({ pad: 'sm' }, label(title), row));
        } else {
          const numeric = kind === 'INT' || kind === 'FLOAT';
          controls.push(tile({ pad: 'sm' }, label(title),
            input({ type: numeric ? 'number' : 'text', value: current, label: title,
              onInput: (value) => { draftSettings[spec.id] = value; } })));
        }
        const help = indicatorInputHelp(spec);
        if (help) controls[controls.length - 1].append(el('button', { type: 'button', class: 'b-indicator-help',
          title: help, 'data-tip': help, 'aria-label': `About ${title}` }, '?'));
        controls[controls.length - 1].dataset.settingsGroup = spec.group || 'Inputs';
      }
      // Preserve values for declarations this interpreter cannot yet describe.
      for (const [key, value] of Object.entries(draftSettings)) {
        if (declared.has(key)) continue;
        controls.push(tile({ pad: 'sm' }, label(key),
          input({ value: String(value), mono: true, label: key, onInput: (next) => { draftSettings[key] = next; } })));
      }
      const groups = new Map();
      for (const control of controls) {
        const name = control.dataset.settingsGroup || 'Saved values';
        if (!groups.has(name)) groups.set(name, []);
        groups.get(name).push(control);
      }
      render(controlsRoot, ...(controls.length ? [...groups].map(([name, fields]) =>
        el('section', { class: 'b-indicator-input-group', 'aria-label': name },
          label(indicatorInputName(name)), el('div', { class: 'b-stack b-indicator-input-group__fields' }, ...fields))) : [hint('No declared inputs.')]));
    }
    paintInputs();
    const sheetUi = openSheet({ eyebrow: 'Attached study', title: item.title || item.name || 'Settings',
      body: el('div', { class: 'b-stack' },
        tile({ wide: true, pad: 'lg' }, label('Inputs'), controlsRoot),
        btn('Overlay', { wide: true, variant: 'ghost', onClick: async () => {
          const answer = await act(() => updateAttachment(item.id, { overlay: !full.overlay }), 'Overlay updated');
          if (answer.ok) sheetUi.close();
        } }),
        btn(hidden.has(item.id) ? 'Show on this chart' : 'Hide on this chart', { wide: true, variant: 'ghost', onClick: async () => {
          const answer = await act(() => hideAttachment(item.id, {
            symbol: targetAtOpen.symbol, interval: targetAtOpen.interval, hidden: !hidden.has(item.id),
          }), 'Visibility updated');
          if (answer.ok) sheetUi.close();
        } }),
        btn('Save settings', { icon: 'check', wide: true, onClick: async (event) => {
          const buttonEl = event.currentTarget;
          buttonEl.disabled = true;
          const answer = await report(ctx, () => updateAttachment(item.id,
            { settings: draftSettings }), 'Study settings saved');
          if (!answer.ok) { buttonEl.disabled = false; return; }
          sheetUi.close();
          runIndicator({ attachmentId: item.id, ...targetAtOpen, settings: draftSettings }).catch(() => {});
          await reload();
        } })) });

    runIndicator({ attachmentId: item.id, ...targetAtOpen, settings: { ...draftSettings } }).then((answer) => {
      if (disposed || !sheetUi.panel.isConnected || !answer.inputs?.length) return;
      const combined = [...new Map([...specs, ...answer.inputs].map((spec) => [spec.id, spec])).values()];
      if (JSON.stringify(combined) === JSON.stringify(specs)) return;
      specs = combined;
      if (controlsRoot.contains(document.activeElement)) {
        const onBlur = () => queueMicrotask(() => {
          if (!controlsRoot.isConnected || !controlsRoot.contains(document.activeElement)) {
            controlsRoot.removeEventListener('focusout', onBlur);
            if (controlsRoot.isConnected) paintInputs();
          }
        });
        controlsRoot.addEventListener('focusout', onBlur);
      } else paintInputs();
    }).catch(() => { /* declared inputs and saved fields stay editable offline */ });
  }

  await reload();
  const off = [ctx.on?.('indicators.changed', () => reload().catch(() => {}))].filter(Boolean);
  return { node: page, dispose: () => { disposed = true; ++editorGeneration; ++reloadGeneration; off.forEach((dispose) => dispose()); } };
}
