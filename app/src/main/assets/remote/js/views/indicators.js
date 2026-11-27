/**
 * Indicators — the Pine Script library, per-chart attachments and the interpreter.
 *
 * Scripts and attachments live in Room through `IndicatorStore`, the same store the
 * IndicatorsPanel uses, so a script saved here shows up on the phone's chart and an
 * attachment made there shows up here. `Run` executes the script over the candles
 * the shared chart feed already loaded — if no chart is open, the answer says so
 * instead of inventing a series.
 */

import { api, query } from '../api.js';
import { tableLayout } from '../pine-table-layout.js';
import {
  button, card, chip, el, field, fmt, iconButton, modal, mono, pill, render, sectionLabel, state, table, toast,
} from '../ui.js';

export default async function indicatorsView(ctx, container, feature) {
  const off = [];

  let library = [];
  let attachments = [];
  let compatibility = { supported: [], notSupported: [], versions: [], engine: '' };
  const chartTarget = ctx.chartTarget ? { symbol: ctx.chartTarget.symbol || '', interval: ctx.chartTarget.interval || '', paneIndex: ctx.chartTarget.paneIndex ?? 0 } : null;
  let target = { symbol: '', interval: '', paneIndex: 0 };
  let lastRun = null;
  let chartRequest = 0;

  const libraryRoot = el('div', { class: 'stack' });
  const chartRoot = el('div', { class: 'stack' });
  const runRoot = el('div', { class: 'stack' });
  const compatRoot = el('div', { class: 'stack' });
  const targetRow = el('div', { class: 'row row--wrap' });

  render(container,
    header(feature),
    card({ title: 'Chart', rune: '𐰀', actions: targetRow }, chartRoot),
    el('div', { class: 'grid grid--2' },
      card({ title: 'Library', rune: '𐰀', actions: newScriptButton() }, libraryRoot),
      card({ title: 'Run a script', rune: '𐰀' }, runRoot)),
    card({ title: 'What the interpreter really supports', rune: '𐰀' }, compatRoot));

  async function loadLibrary() {
    try {
      const payload = await api.get('/api/indicators/library');
      library = payload.scripts || [];
      renderLibrary();
    } catch (error) {
      render(libraryRoot, state({ title: 'Could not load the library', text: error.message, tone: 'error' }));
    }
  }

  async function loadChart() {
    const request = ++chartRequest;
    render(chartRoot, state({ title: 'Loading chart attachments', spin: true }));
    try {
      const chart = chartTarget || await api.get('/api/markets/chart');
      if (request !== chartRequest) return;
      target = { symbol: chart.symbol || '', interval: chart.interval || '15', paneIndex: chartTarget?.paneIndex ?? 0 };
      const payload = await api.get(`/api/indicators/chart${query(target)}`);
      if (request !== chartRequest) return;
      attachments = payload.attached || [];
      renderTarget();
      renderAttachments();
    } catch (error) {
      if (request !== chartRequest) return;
      renderTarget();
      render(chartRoot, state({
        title: 'No chart is open on the phone',
        text: `${error.message} — open an instrument on the Markets page first; indicators stay attached to a symbol across timeframes.`,
        tone: 'error',
      }));
    }
  }

  async function loadCompatibility() {
    try {
      compatibility = await api.get('/api/indicators/compatibility');
      renderCompatibility();
    } catch (error) {
      render(compatRoot, state({ title: 'Could not read the compatibility list', text: error.message, tone: 'error' }));
    }
  }

  function renderTarget() {
    render(targetRow,
      mono(target.symbol ? `${target.symbol} · ${target.interval} · pane ${target.paneIndex + 1}` : 'no chart open'),
      button('Reload', { variant: 'quiet', icon: 'refresh', onClick: loadChart }));
  }

  // ------------------------------------------------------------------ library

  function renderLibrary() {
    if (!library.length) {
      render(libraryRoot, state({
        title: 'The library is empty',
        text: 'Bundled samples seed themselves the first time the library is read; add your own script to start.',
        action: button('New script', { icon: 'plus', onClick: () => openEditor(null) }),
      }));
      return;
    }
    render(libraryRoot,
      mono(`${library.length} script(s) · engine ${compatibility.engine || '—'} · v${(compatibility.versions || []).join('/v')}`),
      table({
        columns: [
          { key: 'name', label: 'Script' },
          { key: 'version', label: 'Ver', numeric: true },
          { key: 'lines', label: 'Lines', numeric: true },
          { key: 'updated', label: 'Updated' },
          { key: 'actions', label: '', numeric: true },
        ],
        rows: library,
        render: (script) => ({
          name: el('div', { class: 'stack', style: { gap: '2px' } },
            el('span', { text: script.name }),
            script.builtIn ? chip('bundled') : null),
          version: script.version,
          lines: script.lines,
          updated: mono(fmt.relative(script.updatedAt)),
          actions: el('div', { class: 'row', style: { justifyContent: 'flex-end', gap: '6px' } },
            iconButton('code', { title: 'Open the code', onClick: () => openScript(script) }),
            iconButton('attach', { title: 'Attach to the open chart', onClick: () => attach(script) }),
            iconButton('pencil', { title: 'Edit', onClick: () => openEditor(script) }),
            iconButton('text', { title: 'Rename', onClick: () => renameScript(script) }),
            iconButton('trash', { title: 'Delete', danger: true, onClick: () => removeScript(script) })),
        }),
      }));
  }

  function newScriptButton() {
    return button('New script', { variant: 'ghost', icon: 'plus', onClick: () => openEditor(null) });
  }

  async function openScript(script) {
    try {
      const full = await api.get(`/api/indicators/library/${encodeURIComponent(script.id)}`);
      modal({
        title: full.name,
        rune: '𐰀',
        body: [
          el('div', { class: 'row row--wrap' },
            pill(`Pine v${full.version}`),
            full.builtIn ? chip('bundled sample') : null,
            mono(`${full.lines} lines · updated ${fmt.relative(full.updatedAt)}`)),
          el('pre', {
            style: {
              fontFamily: '"JetBrains Mono", monospace',
              fontSize: '11.5px',
              lineHeight: '1.6',
              background: 'var(--panel-2)',
              border: '1px solid var(--line)',
              borderRadius: '4px',
              padding: '12px',
              overflow: 'auto',
              maxHeight: '46vh',
              whiteSpace: 'pre',
            },
            text: full.code || '',
          }),
        ],
        actions: [
          button('Attach to chart', { variant: 'ghost', icon: 'attach', onClick: () => attach(full) }),
          button('Edit a copy', { icon: 'pencil', onClick: () => openEditor(full) }),
        ],
      });
    } catch (error) {
      toast(error.message, { tone: 'error' });
    }
  }

  function openEditor(script) {
    const draft = { name: script?.name || '', code: script?.code || '//@version=6\nindicator("My study", overlay = true)\nplot(close, "Close", color = color.new(color.teal, 0))\n' };
    const body = el('div', { class: 'stack' },
      field({ label: 'Name', value: draft.name, onInput: (value) => { draft.name = value; } }),
      field({
        label: 'Pine Script',
        value: draft.code,
        rows: 18,
        spellcheck: false,
        onInput: (value) => { draft.code = value; },
      }),
      script?.builtIn
        ? el('div', { class: 'hint hint--dim' }, 'This is a bundled sample: saving creates a copy and leaves the original untouched.')
        : el('div', { class: 'hint hint--dim' }, 'Stored on the phone; charts that already attached it keep their own snapshot of the code.'));
    const dialog = modal({
      title: script ? `Edit · ${script.name}` : 'New script',
      rune: '𐰀',
      body,
      actions: [
        button('Cancel', { variant: 'quiet', onClick: () => dialog.close() }),
        button('Save', {
          icon: 'check',
          onClick: async (event) => {
            if (!draft.code.trim()) {
              toast('A script needs code', { tone: 'error' });
              return;
            }
            const buttonEl = event.currentTarget;
            buttonEl.disabled = true;
            try {
              const saved = await api.post('/api/indicators/library', {
                id: script?.id || undefined,
                name: draft.name,
                code: draft.code,
              });
              dialog.close();
              toast(saved.copied ? `Saved as a copy: ${saved.name}` : `Saved ${saved.name}`, { tone: 'ok' });
              await loadLibrary();
            } catch (error) {
              toast(error.message, { tone: 'error' });
              buttonEl.disabled = false;
            }
          },
        }),
      ],
    });
  }

  async function renameScript(script) {
    const draft = { name: script.name };
    const dialog = modal({
      title: 'Rename script',
      rune: '𐰀',
      body: field({ label: 'Name', value: draft.name, onInput: (value) => { draft.name = value; } }),
      actions: [
        button('Cancel', { variant: 'quiet', onClick: () => dialog.close() }),
        button('Rename', {
          icon: 'check',
          onClick: async (event) => {
            if (!draft.name.trim()) {
              toast('A script needs a name', { tone: 'error' });
              return;
            }
            const buttonEl = event.currentTarget;
            buttonEl.disabled = true;
            try {
              await api.put(`/api/indicators/library/${encodeURIComponent(script.id)}`, { name: draft.name });
              dialog.close();
              toast(`Renamed to ${draft.name}`, { tone: 'ok' });
              await loadLibrary();
            } catch (error) {
              toast(error.message, { tone: 'error' });
              buttonEl.disabled = false;
            }
          },
        }),
      ],
    });
  }

  async function attach(script) {
    if (!target.symbol) {
      toast('Open a chart first — indicators attach to a symbol across timeframes', { tone: 'error' });
      return;
    }
    try {
      await api.post('/api/indicators/chart', { scriptId: script.id, ...target });
      toast(`${script.name} attached to ${target.symbol} · ${target.interval}`, { tone: 'ok' });
      await loadChart();
    } catch (error) {
      toast(error.message, { tone: 'error' });
    }
  }

  async function removeScript(script) {
    try {
      await api.del(`/api/indicators/library/${encodeURIComponent(script.id)}`);
      toast(`${script.name} deleted from the library`, { tone: 'ok' });
      await loadLibrary();
    } catch (error) {
      toast(error.message, { tone: 'error' });
    }
  }

  // -------------------------------------------------------------- attachments

  function renderAttachments() {
    if (!attachments.length) {
      render(chartRoot, state({
        title: 'Nothing attached to this chart',
        text: 'Attach a library script, or run one first to see what it draws.',
      }));
      return;
    }
    render(chartRoot,
      table({
        columns: [
          { key: 'title', label: 'Indicator' },
          { key: 'visible', label: 'Visible' },
          { key: 'overlay', label: 'Overlay' },
          { key: 'inputs', label: 'Inputs', numeric: true },
          { key: 'actions', label: '', numeric: true },
        ],
        rows: attachments,
        render: (item) => ({
          title: el('div', { class: 'stack', style: { gap: '2px' } },
            el('span', { text: item.title }),
            mono(item.scriptId ? 'from the library' : 'one-off code')),
          visible: toggleChip(item.visible, () => update(item, { visible: !item.visible })),
          overlay: toggleChip(item.overlay, () => update(item, { overlay: !item.overlay })),
          inputs: Object.keys(item.settings || {}).length,
          actions: el('div', { class: 'row', style: { justifyContent: 'flex-end', gap: '6px' } },
            iconButton('sliders', { title: 'Inputs and code', onClick: () => openAttachment(item) }),
            iconButton('play', { title: 'Run it now', onClick: (event) => runAttachment(event.currentTarget, item) }),
            iconButton('trash', { title: 'Detach', danger: true, onClick: () => detach(item) })),
        }),
      }));
  }

  function toggleChip(active, onClick) {
    return el('button', {
      class: `chip chip--button${active ? ' chip--active' : ''}`,
      type: 'button',
      'aria-pressed': String(active),
      onClick,
      text: active ? 'on' : 'off',
    });
  }

  async function update(item, patch) {
    try {
      await api.put(`/api/indicators/chart/${encodeURIComponent(item.id)}`, patch);
      await loadChart();
    } catch (error) {
      toast(error.message, { tone: 'error' });
    }
  }

  async function detach(item) {
    try {
      await api.del(`/api/indicators/chart/${encodeURIComponent(item.id)}`);
      toast(`${item.title} removed from the chart`, { tone: 'ok' });
      await loadChart();
    } catch (error) {
      toast(error.message, { tone: 'error' });
    }
  }

  /**
   * The attachment's own settings sheet — the browser twin of the phone's
   * `AttachedRow` settings block.
   *
   * The phone asks the Pine engine for the script's declared `input.*` specs and
   * draws a switch, a slider-step or a colour swatch for each one. The dashboard
   * only has the stored key/value map, so it renders the same specs from
   * `POST /api/indicators/run` (whose payload carries `inputs`) and falls back to
   * plain fields for values the engine did not describe. Without this the web had
   * no settings at all for an attached indicator — only a free-text code box.
   */
  async function openAttachment(item) {
    let full = item;
    try {
      full = await api.get(`/api/indicators/chart/${encodeURIComponent(item.id)}`);
    } catch (error) {
      toast(error.message, { tone: 'error', title: 'Could not load the attachment' });
      return;
    }
    // The code snapshot stays in the dialog (it is part of "settings" on the
    // phone too), but the declared inputs are what the user actually tunes.
    const draft = { settings: { ...(full.settings || {}) }, code: full.code || '', codeTouched: false };
    let specs = Array.isArray(full.inputs) ? full.inputs : [];
    const inputsRoot = el('div', { class: 'stack indicator-settings__groups' });
    const loading = mono('Reading the script inputs…');
    const paintInputs = () => {
      if (!specs.length) {
        const keys = Object.keys(draft.settings);
        render(inputsRoot, keys.length
          ? el('div', { class: 'grid grid--2' }, keys.map((key) => field({
            label: key,
            value: String(draft.settings[key] ?? ''),
            onInput: (next) => { draft.settings[key] = next; },
          })))
          : el('p', { class: 'hint hint--dim', text: 'This script declares no input.* settings.' }));
        return;
      }
      const groups = new Map();
      specs.forEach((spec) => {
        const key = spec.group || 'Inputs';
        if (!groups.has(key)) groups.set(key, []);
        groups.get(key).push(spec);
      });
      const declared = new Set(specs.map((spec) => spec.id));
      const extra = Object.keys(draft.settings).filter((key) => !declared.has(key));
      render(inputsRoot, [...groups.entries()].map(([group, entries]) => el('section', { class: 'indicator-settings__group' },
        el('div', { class: 'indicator-settings__group-label', text: group.toUpperCase() }),
        el('div', { class: 'indicator-settings__grid' }, entries.map((spec) => inputControl(spec))))),
      extra.length ? el('section', { class: 'indicator-settings__group' },
        el('div', { class: 'indicator-settings__group-label', text: 'SAVED VALUES' }),
        el('div', { class: 'indicator-settings__grid' }, extra.map((key) => field({ label: key,
          value: String(draft.settings[key] ?? ''), onInput: (next) => { draft.settings[key] = next; } })))) : null);
    };
    const inputControl = (spec) => {
      const value = draft.settings[spec.id] ?? spec.default ?? '';
      const commit = (next) => { draft.settings[spec.id] = String(next); paintInputs(); };
      const label = el('div', { class: 'indicator-settings__label' },
        el('span', { text: spec.title || spec.id }),
        spec.tooltip ? el('span', { class: 'indicator-settings__hint', text: spec.tooltip }) : null);
      const kind = String(spec.kind || '').toUpperCase();
      if (kind === 'BOOL') {
        const on = String(value).toLowerCase() === 'true';
        return el('div', { class: 'indicator-settings__row' }, label,
          el('button', {
            class: `indicator-switch${on ? ' is-on' : ''}`, type: 'button',
            role: 'switch', 'aria-checked': String(on), 'aria-label': spec.title || spec.id,
            onClick: () => commit(on ? 'false' : 'true'),
          }, el('i')));
      }
      if (kind === 'COLOR') {
        return el('div', { class: 'indicator-settings__row' }, label,
          el('div', { class: 'indicator-settings__colors' }, (spec.options || []).length
            ? spec.options.map((hex) => el('button', {
              class: `indicator-swatch${String(value).toLowerCase() === String(hex).toLowerCase() ? ' is-on' : ''}`,
              type: 'button', title: hex, 'aria-label': hex, style: { background: hex },
              onClick: () => commit(hex),
            }))
            : [el('input', { class: 'indicator-settings__color', type: 'color', value: /^#[0-9a-f]{6}$/i.test(String(value)) ? String(value) : '#2962ff',
              'aria-label': spec.title || spec.id, onInput: (event) => { draft.settings[spec.id] = event.target.value; } })]));
      }
      if (kind === 'TIMEFRAME') {
        return el('div', { class: 'indicator-settings__row' }, label,
          el('div', { class: 'indicator-settings__chips' }, ['1', '5', '15', '60', '240', '1D', '1W'].map((tf) => el('button', {
            class: `indicator-chip${String(value) === tf ? ' is-on' : ''}`, type: 'button', text: tf,
            'aria-pressed': String(String(value) === tf),
            onClick: () => commit(tf),
          }))));
      }
      if ((spec.options || []).length) {
        return el('div', { class: 'indicator-settings__row' }, label,
          el('div', { class: 'indicator-settings__chips' }, spec.options.map((option) => el('button', {
            class: `indicator-chip${String(value) === String(option) ? ' is-on' : ''}`, type: 'button', text: String(option),
            'aria-pressed': String(String(value) === String(option)),
            onClick: () => commit(option),
          }))));
      }
      const numeric = kind === 'INT' || kind === 'FLOAT';
      return el('div', { class: 'indicator-settings__row' }, label,
        el('input', {
          class: 'indicator-settings__input',
          type: numeric ? 'number' : 'text',
          value: String(value),
          step: numeric ? String(spec.step ?? (kind === 'INT' ? 1 : 0.1)) : null,
          'aria-label': spec.title || spec.id,
          onInput: (event) => { draft.settings[spec.id] = event.target.value; },
        }));
    };
    paintInputs();
    const dialog = modal({
      title: full.title,
      rune: '𐰀',
      body: el('div', { class: 'stack indicator-settings' },
        el('div', { class: 'row row--wrap' },
          pill(`${full.symbol} · all timeframes`),
          chip(full.overlay ? 'overlay' : 'separate pane'),
          chip(full.visible ? 'visible' : 'hidden'),
          mono(`attached ${fmt.relative(full.createdAt)}`)),
        sectionLabel('', 'Inputs'),
        loading, inputsRoot,
        el('details', { class: 'indicator-settings__code' },
          el('summary', { text: 'Code snapshot' }),
          field({
            label: 'Replaces the script this attachment runs',
            value: draft.code,
            rows: 10,
            spellcheck: false,
            placeholder: 'Paste a script here only to replace the stored snapshot',
            onInput: (value) => { draft.code = value; draft.codeTouched = true; },
          }))),
      actions: [
        button('Cancel', { variant: 'quiet', onClick: () => dialog.close() }),
        button('Run and save', {
          icon: 'check',
          onClick: async (event) => {
            const buttonEl = event.currentTarget;
            buttonEl.disabled = true;
            try {
              const patch = { settings: draft.settings };
              if (draft.codeTouched && draft.code.trim()) patch.code = draft.code;
              await api.put(`/api/indicators/chart/${encodeURIComponent(item.id)}`, patch);
              // Running once here is what makes the change visible on the plot:
              // the phone redraws from the same stored settings on its own, but
              // the browser only learns the new numbers from a run payload.
              await api.post('/api/indicators/run', {
                attachmentId: item.id, symbol: full.symbol || target.symbol, interval: target.interval, paneIndex: target.paneIndex,
                settings: draft.settings,
              }).then((result) => { lastRun = result; }).catch(() => {});
              dialog.close();
              toast('Settings saved', { tone: 'ok' });
              await loadChart();
              renderRun();
            } catch (error) {
              toast(error.message, { tone: 'error' });
              buttonEl.disabled = false;
            }
          },
        }),
      ],
    });
    // Enrich the detail's declarations with a live run if one is available.
    try {
      const probe = await api.post('/api/indicators/run', {
        attachmentId: item.id, symbol: full.symbol || target.symbol, interval: target.interval, paneIndex: target.paneIndex,
        settings: draft.settings,
      });
      const combined = [...new Map([...specs, ...(probe.inputs || [])].map((spec) => [spec.id, spec])).values()];
      const changed = JSON.stringify(combined) !== JSON.stringify(specs);
      specs = combined;
      lastRun = probe;
      if (changed && inputsRoot.contains(document.activeElement)) {
        const onBlur = () => queueMicrotask(() => {
          if (!inputsRoot.isConnected || !inputsRoot.contains(document.activeElement)) {
            inputsRoot.removeEventListener('focusout', onBlur);
            if (inputsRoot.isConnected) paintInputs();
          }
        });
        inputsRoot.addEventListener('focusout', onBlur);
      } else if (changed && inputsRoot.isConnected) paintInputs();
    } catch { /* retain declarations from the attachment detail */ }
    loading.remove();
  }

  // ---------------------------------------------------------------------- run

  function renderRun() {
    const options = library.map((script) => [script.id, script.name]);
    let scriptId = options[0]?.[0] || '';
    const body = el('div', { class: 'stack' },
      options.length
        ? field({
          label: 'Script',
          value: scriptId,
          options,
          onChange: (value) => { scriptId = value; },
        })
        : mono('the library is empty — add a script first'),
      el('div', { class: 'row row--wrap' },
        button('Run over the loaded candles', {
          icon: 'play',
          disabled: !options.length,
          onClick: (event) => runScript(event.currentTarget, null, scriptId),
        }),
        mono(target.symbol ? `${target.symbol} · ${target.interval}` : 'no chart open')),
      lastRun ? runResult(lastRun) : state({
        title: 'Nothing run yet',
        text: 'A run executes the script on the phone, over the candles the chart feed already loaded — up to 320 bars, with no extra network call.',
      }));
    render(runRoot, body);
  }

  async function runAttachment(buttonNode, item) {
    if (buttonNode) buttonNode.disabled = true;
    try {
      const result = await api.post('/api/indicators/run', {
        attachmentId: item.id,
        symbol: item.symbol || target.symbol,
        interval: target.interval, paneIndex: target.paneIndex,
        settings: item.settings || {},
      });
      lastRun = result;
      renderRun();
    } catch (error) {
      toast(error.message, { tone: 'error', title: 'Run failed' });
    } finally {
      if (buttonNode) buttonNode.disabled = false;
    }
  }

  async function runScript(buttonNode, code, scriptId) {
    if (buttonNode) buttonNode.disabled = true;
    try {
      const payload = code ? { code, ...target } : { scriptId, ...target };
      const result = await api.post('/api/indicators/run', payload);
      lastRun = result;
      renderRun();
    } catch (error) {
      toast(error.message, { tone: 'error', title: 'Run failed' });
    } finally {
      if (buttonNode) buttonNode.disabled = false;
    }
  }

  function runResult(result) {
    if (result.error) {
      return el('div', { class: 'stack' },
        el('div', { class: 'state state--error', style: { padding: '16px 0' } },
          el('div', { class: 'state__title', text: result.error.message }),
          el('div', { class: 'state__text', text: `line ${result.error.line}, column ${result.error.column}` }),
          result.error.hint ? el('div', { class: 'state__text', text: result.error.hint }) : null),
        result.error.pretty
          ? el('pre', {
            style: {
              fontFamily: '"JetBrains Mono", monospace', fontSize: '11px', background: 'var(--panel-2)',
              border: '1px solid var(--line)', borderRadius: '4px', padding: '10px', overflow: 'auto',
            },
            text: result.error.pretty,
          })
          : null);
    }
    const run = result.result;
    if (!run) return state({ title: 'No result', text: 'The interpreter returned nothing for this script.' });
    return el('div', { class: 'stack' },
      el('div', { class: 'row row--wrap' },
        pill(run.title || 'study'),
        chip(run.overlay ? 'overlay' : 'separate pane'),
        mono(`${run.barsEvaluated} bars · ${run.elapsedMs} ms · v${result.version}`)),
      el('div', { class: 'grid grid--3' },
        countCell('plots', run.plots?.length),
        countCell('lines', run.lines?.length),
        countCell('boxes', run.boxes?.length),
        countCell('labels', run.labels?.length),
        countCell('hlines', run.hlines?.length),
        countCell('bg colours', run.bgcolors?.length)),
      (run.plots || []).length
        ? table({
          columns: [
            { key: 'title', label: 'Plot' },
            { key: 'kind', label: 'Kind' },
            { key: 'color', label: 'Colour' },
            { key: 'last', label: 'Last value', numeric: true },
            { key: 'points', label: 'Points', numeric: true },
          ],
          rows: run.plots,
          render: (plot) => {
            const values = (plot.values || []).filter((value) => value !== null);
            return {
              title: plot.title,
              kind: mono(plot.kind),
              color: el('span', { class: 'row', style: { gap: '6px' } },
                el('span', { style: { width: '10px', height: '10px', borderRadius: '2px', background: plot.color } }),
                mono(plot.color)),
              last: values.length ? fmt.number(values[values.length - 1]) : '—',
              points: values.length,
            };
          },
        })
        : null,
      run.table?.cells?.length
        ? el('div', { class: 'stack', style: { gap: '4px' } },
          mono(`table · ${run.table.position}`),
          el('div', { class: 'row row--wrap' }, run.table.cells.filter((cell) => !tableLayout(run.table, run.table.columns, run.table.rows).covered(cell.column, cell.row)).map((cell) => pill(cell.text))))
        : null,
      (run.warnings || []).length
        ? el('div', { class: 'stack', style: { gap: '4px' } },
          mono('warnings'),
          run.warnings.map((warning) => el('div', { class: 'hint', text: warning })))
        : null,
      (result.inputs || []).length
        ? el('div', { class: 'stack', style: { gap: '4px' } },
          mono('declared inputs'),
          el('div', { class: 'row row--wrap' }, result.inputs.map((input) =>
            chip(`${input.id}: ${input.default ?? ''}`, { title: input.title }))))
        : null);
  }

  function countCell(label, count) {
    return el('div', { class: 'stat' }, mono(label),
      el('span', { class: 'stat__value', text: String(count || 0) }));
  }

  // ------------------------------------------------------------ compatibility

  /** One compatibility column: a tick or a cross per line the engine reports. */
  function compatColumn(title, mark, tone, lines) {
    return el('div', { class: 'stack' },
      sectionLabel('', title),
      (lines || []).map((line) => el('div', { class: 'row', style: { gap: '8px' } },
        mono(mark, tone),
        el('span', { class: 'hint', text: line }))));
  }

  function renderCompatibility() {
    render(compatRoot,
      el('div', { class: 'grid grid--2' },
        compatColumn('Implemented', '\u2713', 'up', compatibility.supported),
        compatColumn('Not implemented', '\u2715', 'red', compatibility.notSupported)),
      el('div', { class: 'hint hint--dim' },
        `This is the interpreter's own statement, served by GET /api/indicators/compatibility \u2014 engine ${compatibility.engine || '\u2014'}, Pine ${(compatibility.versions || []).join(' and ') || '\u2014'}.`));
    renderRun();
  }

  off.push(ctx.bus.on('indicators.changed', async (data) => {
    if (!data) return;
    if (data.scripts) await loadLibrary();
    if (data.symbol === target.symbol) await loadChart();
  }));

  off.push(ctx.bus.on('chart.update', (data) => {
    if (chartTarget || !data?.symbol) return;
    if (data.symbol !== target.symbol || data.interval !== target.interval) {
      target = { symbol: data.symbol, interval: data.interval };
      loadChart();
    }
  }));

  await Promise.all([loadCompatibility(), loadLibrary(), loadChart()]);
  renderRun();

  return () => { chartRequest += 1; off.forEach((dispose) => dispose()); };
}

function header(feature) {
  return el('div', { class: 'stack', style: { gap: '4px' } },
    sectionLabel(feature.rune || '𐰀', feature.title || 'Indicators'),
    el('div', { class: 'row row--wrap' },
      el('span', { class: 'hint grow', text: feature.summary || '' }),
      pill(`mirrors ${feature.screen || 'IndicatorsPanel'}`)));
}
