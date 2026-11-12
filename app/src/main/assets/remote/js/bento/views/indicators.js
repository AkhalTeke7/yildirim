import { region, renderWorkspace, onDesktopEnter } from '../desktop.js';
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
  btn, chip, circleBtn, crumb, el, hint, input, label, mono, openSheet, render,
  scrollRow, tile, titleRow, toggle, textarea, select,
} from '../kit.js';

const DEFAULT_CODE = '//@version=6\nindicator("My study", overlay = true)\nplot(close, "Close")\n';

export default async function indicatorsView(ctx) {
  const page = el('div', { class: `b-stack${ctx.embeddedChart ? ' b-chart-embedded' : ''}` });
  const editorHost = el('div', { class: 'b-desktop-only b-pine-editor' });
  let disposed = false;
  let editorGeneration = 0;
  let target = { symbol: '', interval: '' };
  let library = [];
  let attached = [];
  let hidden = new Set();
  let compatibility = {};
  let issues = [];

  async function reload() {
    const [chartPayload, libraryPayload, compat] = await Promise.all([
      getChart().catch(() => ({})), getLibrary(), getCompatibility(),
    ]);
    target = { symbol: ctx.chartTarget?.symbol || chartPayload.symbol || '', interval: ctx.chartTarget?.interval || chartPayload.interval || '' };
    library = libraryPayload.scripts || libraryPayload.library || [];
    compatibility = compat || {};
    if (target.symbol) {
      const payload = await getAttached(target);
      attached = payload.attached || [];
      hidden = new Set(payload.hidden || []);
    } else {
      attached = [];
      hidden = new Set();
    }
    paint();
  }
  async function act(call, message) {
    const answer = await report(ctx, call, message);
    if (answer.ok) await reload();
    return answer;
  }

  function attachedCard(item) {
    return tile({ wide: true, pad: 'lg' },
      el('div', { class: 'b-row b-row--between' },
        el('strong', { class: 'b-tile__value b-tile__value--md', text: item.title || item.name || 'Study' }),
        chip(item.visible === false ? 'Hidden' : 'Visible', { sm: true, active: item.visible !== false })),
      hint(`${item.scriptId ? 'from the library' : 'one-off code'} · ${Object.keys(item.settings || {}).length} inputs`),
      el('div', { class: 'b-row b-row--wrap' },
        btn('Settings', { sm: true, variant: 'ghost', onClick: () => attachmentSettings(item) }),
        btn('Run', { sm: true, variant: 'ghost', onClick: () => run(item) }),
        btn(item.visible === false ? 'Show' : 'Hide', { sm: true, variant: 'ghost', onClick: () => act(
          () => updateAttachment(item.id, { visible: item.visible === false }), 'Visibility updated') }),
        btn('Detach', { sm: true, variant: 'quiet', onClick: () => act(
          () => detachIndicator(item.id), 'Study detached') })));
  }

  function libraryCard(script) {
    const builtin = Boolean(script.builtin || script.builtIn);
    const actions = [
      btn('Attach', { sm: true, onClick: () => attach(script) }),
      btn('Edit', { sm: true, variant: 'ghost', onClick: () => scriptEditor(script) }),
      btn('Rename', { sm: true, variant: 'ghost', onClick: () => rename(script) }),
    ];
    if (!builtin) actions.push(btn('Delete', { sm: true, variant: 'quiet', onClick: () => act(
      () => deleteScript(script.id), 'Script deleted') }));
    return tile({ wide: true, pad: 'lg' },
      el('div', { class: 'b-row b-row--between' },
        el('strong', { class: 'b-tile__value b-tile__value--md', text: script.name || script.title || 'Script' }),
        chip(builtin ? 'Built-in' : 'Custom', { sm: true })),
      el('div', { class: 'b-row b-row--wrap' }, ...actions));
  }

  function paint() {
    const attachedCards = attached.length ? attached.map(attachedCard) : [hint('Nothing attached to this chart.')];
    const libraryCards = library.length ? library.map(libraryCard) : [hint('The library is empty.')];
    renderWorkspace(page, 'indicators',
      region('crumb', crumb('Markets', () => ctx.go('markets'))),
      region('heading', titleRow('Indicators', { right: circleBtn('plus', { variant: 'accent', size: 'sm', label: 'New script', onClick: () => scriptEditor(null) }) })),
      region('intro', hint(`Engine ${compatibility.engine || '—'} · v${(compatibility.versions || []).join('/v') || '—'} · ${target.symbol || 'no chart open'} ${target.interval || ''}`)),
      region('issues', issues.length ? tile({ tone: 'plum', wide: true, pad: 'lg' }, label('Run issues'), ...issues.map((issue) => hint(issue))) : null),
      region('attachments', tile({ wide: true, pad: 'lg' }, label('On this chart'), ...attachedCards)),
      region('library', tile({ wide: true, pad: 'lg' }, label('Library'), ...libraryCards)),
      region('editor', editorHost),
      region('actions', btn('New script', { icon: 'plus', wide: true, onClick: () => scriptEditor(null) })));
  }

  async function attach(script) {
    if (!target.symbol) {
      ctx.toast('Open a chart first — indicators attach to a symbol across timeframes', { tone: 'error' });
      return;
    }
    await act(() => attachIndicator({ scriptId: script.id, ...target }), `${script.name || script.title} attached`);
  }

  async function run(item) {
    if (!target.symbol) { ctx.toast('Open a chart first', { tone: 'error' }); return; }
    try {
      const answer = await runIndicator({ attachmentId: item.id, ...target, settings: item.settings || {} });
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
          if (answer.ok) { ctx.closeSheet(); await reload(); }
        } }));
    if (window.matchMedia('(min-width: 721px)').matches) {
      render(editorHost, titleRow(full?.name || 'My study'), body,
        btn('Run it now', { icon: 'trend', wide: true, onClick: async () => {
          const answer = await report(ctx, () => runIndicator({ code: code.value, ...target }), 'Script evaluated');
          if (answer.ok && answer.result?.error) ctx.toast(answer.result.error.message || 'Script failed', { tone: 'error' });
        } }));
    } else openSheet({ eyebrow: script ? 'Edit script' : 'New script', title: full?.name || 'Pine Script', body });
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
    const code = textarea({ value: full.code || '', label: 'Code snapshot' });
    code.style.minHeight = '180px';
    let specs = [];
    try {
      const answer = await runIndicator({ attachmentId: item.id, symbol: full.symbol || target.symbol,
        interval: full.interval || target.interval, settings: draftSettings });
      specs = answer.inputs || [];
    } catch { /* plain key/value fields still work */ }
    const controls = Object.entries(draftSettings).map(([key, value]) => tile({ pad: 'sm' }, label(key),
      input({ value: String(value), mono: true, label: key, onInput: (next) => { draftSettings[key] = next; } })));
    for (const spec of specs) {
      if (!spec.id || draftSettings[spec.id] !== undefined) continue;
      const kind = String(spec.kind || '');
      if (kind === 'BOOL') {
        controls.push(tile({ pad: 'sm' }, label(spec.title || spec.id),
          toggle(String(spec.default) === 'true', (value) => { draftSettings[spec.id] = String(value); })));
      } else if ((spec.options || []).length) {
        const options = spec.options.map((option) => ({ id: String(option), label: String(option) }));
        controls.push(tile({ pad: 'sm' }, label(spec.title || spec.id),
          scrollRow(...options.map((option) => chip(option.label, { sm: true,
            active: String(spec.default) === option.id,
            onClick: () => { draftSettings[spec.id] = option.id; } })))));
      } else {
        const numeric = kind === 'INT' || kind === 'FLOAT';
        controls.push(tile({ pad: 'sm' }, label(spec.title || spec.id),
          input({ type: numeric ? 'number' : 'text', value: String(spec.default ?? ''), label: spec.id,
            onInput: (value) => { draftSettings[spec.id] = value; } })));
      }
    }
    if (disposed) return;
    openSheet({ eyebrow: 'Attached study', title: item.title || item.name || 'Settings',
      body: el('div', { class: 'b-stack' },
        tile({ wide: true, pad: 'lg' }, label('Inputs'),
          ...(controls.length ? controls : [hint('No declared inputs.')]), label('Code'), code),
        btn('Overlay', { wide: true, variant: 'ghost', onClick: async () => {
          const answer = await act(() => updateAttachment(item.id, { overlay: !full.overlay }), 'Overlay updated');
          if (answer.ok) ctx.closeSheet();
        } }),
        btn('Hide on this chart', { wide: true, variant: 'ghost', onClick: async () => {
          const answer = await act(() => hideAttachment(item.id, {
            symbol: full.symbol || target.symbol, interval: full.interval || target.interval,
            hidden: !hidden.has(item.id),
          }), 'Visibility updated');
          if (answer.ok) ctx.closeSheet();
        } }),
        btn('Save settings', { icon: 'check', wide: true, onClick: async () => {
          const answer = await report(ctx, () => updateAttachment(item.id,
            { settings: draftSettings, ...(code.value.trim() ? { code: code.value } : {}) }), 'Study settings saved');
          if (!answer.ok) return;
          await runIndicator({ attachmentId: item.id, symbol: full.symbol || target.symbol,
            interval: full.interval || target.interval, settings: draftSettings }).catch(() => {});
          ctx.closeSheet();
          await reload();
        } })) });
  }

  await reload();
  if (window.matchMedia('(min-width: 721px)').matches) await scriptEditor(library[0] || null);
  const off = [onDesktopEnter(() => { if (!editorHost.childElementCount) scriptEditor(library[0] || null); }),ctx.on?.('indicators.changed', () => reload().catch(() => {}))].filter(Boolean);
  return { node: page, dispose: () => { disposed = true; ++editorGeneration; off.forEach((dispose) => dispose()); } };
}
