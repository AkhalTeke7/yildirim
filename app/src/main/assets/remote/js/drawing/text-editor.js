/**
 * The chart's text-note editor.
 *
 * Placing a note used to call `window.prompt`: a browser dialog that blocked the
 * page, ignored the theme, covered the spot being labelled and could not show
 * the note's font, size or colour. This is its replacement — a small card that
 * floats beside the anchor while the chart paints the note live behind it.
 *
 * The module owns the card and nothing else: its DOM, where it sits, and its
 * focus and keyboard rules. It knows nothing about candles or drawings.
 * `chart.js` hands it an anchor in the chart root's own coordinates and gets
 * plain values back:
 *
 *   onInput(value)   every keystroke and style change, for the live preview
 *   onCommit(value)  Enter, the Place/Save button, or a press outside the card
 *   onCancel()       Escape, the close button, or leaving with nothing typed
 *
 * `value` is `{ text, fontFamily, fontSize, fontWeight, fontStyle, color }`.
 *
 * Nothing is added to the page until the first `open()`, so a chart that never
 * places a note costs nothing.
 */

export const TEXT_NOTE_LIMIT = 160;

const SVG_NS = 'http://www.w3.org/2000/svg';
/** Distance kept between the card and the chart's edges. */
const EDGE = 6;
/** Card below the note: its top sits this far under the text baseline. */
const GAP_BELOW = 18;
/** Card above the note: its bottom sits this far over the top of the text. */
const GAP_ABOVE = 14;
/** Card beside the note (a host too short for the other two): this far from the anchor. */
const GAP_SIDE = 16;
/** The pointer never sits closer than this to the card's rounded corners. */
const ARROW_INSET = 20;
/** An anchor that drifts less than this (a live price rescaling) leaves the card alone. */
const FOLLOW_THRESHOLD = 8;

const clamp = (value, low, high) => Math.min(high, Math.max(low, value));

function tag(name, attributes = null, ...children) {
  const node = document.createElement(name);
  for (const [key, value] of Object.entries(attributes || {})) {
    if (value === null || value === undefined || value === false) continue;
    if (key === 'text') node.textContent = String(value);
    else node.setAttribute(key, String(value));
  }
  node.append(...children.filter((child) => child !== null && child !== undefined));
  return node;
}

function glyph(...paths) {
  const svg = document.createElementNS(SVG_NS, 'svg');
  const attributes = {
    viewBox: '0 0 24 24', width: '14', height: '14', fill: 'none', stroke: 'currentColor',
    'stroke-width': '1.8', 'stroke-linecap': 'round', 'stroke-linejoin': 'round', 'aria-hidden': 'true',
  };
  for (const [key, value] of Object.entries(attributes)) svg.setAttribute(key, value);
  for (const d of paths) {
    const path = document.createElementNS(SVG_NS, 'path');
    path.setAttribute('d', d);
    svg.append(path);
  }
  return svg;
}

export function createTextEditor(host, {
  fonts = ['Vazirmatn'],
  sizes = [16],
  limit = TEXT_NOTE_LIMIT,
  attached = false,
  focusTarget = null,
  iconFactory = null,
  colorPickerFactory = null,
  isRtl = (text) => /[\u0590-\u08ff]/.test(String(text || '')),
  onInput = null,
  onCommit = null,
  onCancel = null,
} = {}) {
  const steps = [...sizes].sort((a, b) => a - b);
  const largest = steps[steps.length - 1] || 16;
  let card = null;
  let parts = null;
  let opened = false;
  // Dragged by its header: the card stays where the user put it.
  let detached = false;
  let drag = null;
  // The font list or the colour picker was opened with a pointer, so the caret
  // goes back to the note once a value is chosen.
  let pointerPick = false;
  let anchor = { x: 0, y: 0 };
  let hostSize = { width: 0, height: 0 };
  // The two weights the Bold button switches between. A note that arrives at
  // 400 or 600 keeps that weight unless the user really changes it.
  let weights = { regular: 500, bold: 700 };
  let value = { text: '', fontFamily: fonts[0], fontSize: 16, fontWeight: 500, fontStyle: 'normal', color: '#f0b90b' };

  function build() {
    // The host supplies the chart's Classic glyphs without coupling the editor
    // to a dashboard. Standalone callers also keep plain glyphs.
    const mark = (name, ...paths) => iconFactory ? iconFactory(name, paths, 14, false, 1.8) : glyph(...paths);
    const input = tag(attached ? 'textarea' : 'input', {
      class: 'chart-text-editor__input', type: attached ? null : 'text', rows: attached ? 2 : null, dir: 'auto', maxlength: limit,
      placeholder: 'Type a note…', autocomplete: 'off', spellcheck: 'false', enterkeyhint: attached ? 'enter' : 'done',
      'aria-label': attached ? 'Drawing note text' : 'Note text',
    });
    const title = tag('span', { class: 'chart-text-editor__title' });
    const close = tag('button', { class: 'chart-text-editor__close', type: 'button', 'aria-label': 'Cancel', 'data-tip': 'Cancel' },
      mark('close', 'M6 6l12 12', 'M18 6L6 18'));
    const head = tag('div', { class: 'chart-text-editor__head' },
      tag('span', { class: 'chart-text-editor__badge', 'aria-hidden': 'true' }, mark('text', 'M5 6h14', 'M12 6v13', 'M9 19h6')),
      title, close);

    const family = tag('select', { class: 'chart-text-editor__family', 'aria-label': 'Font family' },
      ...fonts.map((name) => tag('option', { value: name, text: name })));
    const smaller = tag('button', { class: 'chart-text-editor__step', type: 'button', 'aria-label': 'Smaller text', 'data-tip': 'Smaller' },
      mark('minus', 'M6 12h12'));
    const size = tag('span', { class: 'chart-text-editor__size', 'aria-live': 'polite' });
    const larger = tag('button', { class: 'chart-text-editor__step', type: 'button', 'aria-label': 'Larger text', 'data-tip': 'Larger' },
      mark('plus', 'M12 6v12', 'M6 12h12'));
    const bold = tag('button', {
      class: 'chart-text-editor__toggle chart-text-editor__toggle--bold', type: 'button',
      'aria-pressed': 'false', 'aria-label': 'Bold', 'data-tip': 'Bold', text: 'B',
    });
    const italic = tag('button', {
      class: 'chart-text-editor__toggle chart-text-editor__toggle--italic', type: 'button',
      'aria-pressed': 'false', 'aria-label': 'Italic', 'data-tip': 'Italic', text: 'I',
    });
    const colorPicker = colorPickerFactory({ value: value.color, label: 'Text',
      variant: document.documentElement.dataset.bentoUi === 'bento' ? 'bento' : 'classic',
      onApply: (color) => { change({ color: color.toLowerCase() }); focus(); } });
    const color = colorPicker.trigger;
    color.classList.add('chart-text-editor__color');
    color.setAttribute('data-tip', 'Text color');

    const count = tag('span', { class: 'chart-text-editor__count' });
    const hint = tag('span', { class: 'chart-text-editor__hint', 'aria-hidden': 'true' });
    const submit = tag('button', { class: 'chart-text-editor__submit', type: 'button' });

    const choice = (name, options) => tag('select', { 'aria-label': `${name} text position` },
      ...options.map(v => tag('option', { value: v, text: v[0].toUpperCase() + v.slice(1) })));
    const vertical = attached ? choice('Vertical', ['top', 'middle', 'bottom']) : null;
    const horizontal = attached ? choice('Horizontal', ['left', 'center', 'right']) : null;
    for (const select of [vertical, horizontal]) select?.addEventListener('change', () => change({ notePosition: `${vertical.value}-${horizontal.value}` }));
    const alignment = attached ? tag('div', { class: 'chart-attached-note__position' },
      tag('label', {}, 'Vertical', vertical), tag('label', {}, 'Horizontal', horizontal)) : null;
    card = tag('div', { class: attached ? 'chart-text-editor chart-attached-note' : 'chart-text-editor', role: 'dialog', dir: 'ltr' },
      head,
      tag('div', { class: 'chart-text-editor__body' },
        input,
        tag('div', { class: 'chart-text-editor__tools', role: 'group', 'aria-label': 'Text style' },
          family,
          tag('div', { class: 'chart-text-editor__stepper', role: 'group', 'aria-label': 'Font size' }, smaller, size, larger),
          tag('div', { class: 'chart-text-editor__toggles' }, bold, italic),
          color),
        alignment,
        tag('div', { class: 'chart-text-editor__foot' }, count, hint, submit)));
    parts = { input, title, head, vertical, horizontal, family, smaller, size, larger, bold, italic, color, colorPicker, count, hint, submit };

    input.addEventListener('input', () => {
      if (input.value.length > limit) input.value = input.value.slice(0, limit);
      change({ text: input.value });
    });
    family.addEventListener('change', () => { change({ fontFamily: family.value }); returnCaret(); });
    smaller.addEventListener('click', () => step(-1));
    larger.addEventListener('click', () => step(1));
    bold.addEventListener('click', () => change({ fontWeight: value.fontWeight >= 600 ? weights.regular : weights.bold }));
    italic.addEventListener('click', () => change({ fontStyle: value.fontStyle === 'italic' ? 'normal' : 'italic' }));
    close.addEventListener('click', () => cancel());
    submit.addEventListener('click', () => { if (attached || value.text.trim()) commit(); });

    card.addEventListener('keydown', onKeyDown);
    // Pressing a button, the header or the card's padding must not take the
    // caret out of the note: the user keeps typing, and on a phone the keyboard
    // stays up. The native controls (text, list, colour) keep their defaults.
    card.addEventListener('mousedown', (event) => {
      if (!event.target.closest?.('input, textarea, select')) event.preventDefault();
    });
    card.addEventListener('pointerdown', (event) => {
      pointerPick = event.target === family || event.target === color;
    });

    head.addEventListener('pointerdown', (event) => {
      if ((event.button !== undefined && event.button !== 0) || event.target.closest?.('button')) return;
      drag = { id: event.pointerId, x: event.clientX, y: event.clientY, left: card.offsetLeft, top: card.offsetTop };
      head.setPointerCapture?.(event.pointerId);
    });
    head.addEventListener('pointermove', (event) => {
      if (!drag || drag.id !== event.pointerId) return;
      const maxLeft = Math.max(0, host.clientWidth - card.offsetWidth);
      const maxTop = Math.max(0, host.clientHeight - card.offsetHeight);
      card.style.left = `${Math.round(clamp(drag.left + event.clientX - drag.x, 0, maxLeft))}px`;
      card.style.top = `${Math.round(clamp(drag.top + event.clientY - drag.y, 0, maxTop))}px`;
      // Once moved by hand the card no longer points at the note.
      detached = true;
      card.dataset.arrow = 'off';
    });
    const endDrag = (event) => { if (drag?.id === event.pointerId) drag = null; };
    head.addEventListener('pointerup', endDrag);
    head.addEventListener('pointercancel', endDrag);
  }

  function onKeyDown(event) {
    // The chart listens on the document for Delete, Backspace, Escape and its
    // Alt/Ctrl chords. None of them may reach it while a note is being typed:
    // Backspace would delete the selected drawing, Escape would leave fullscreen.
    event.stopPropagation();
    if (event.isComposing || event.keyCode === 229) return;
    if (event.key === 'Escape') {
      event.preventDefault();
      // Escape on the font list only steps back to the note (a browser that
      // reports the key while its list is open is closing that list).
      if (event.target === parts.family) { focus(); return; }
      cancel();
    } else if (event.key === 'Enter' && event.target === parts.input && (!attached || event.ctrlKey || event.metaKey)) {
      event.preventDefault();
      // Like the Place button: Enter on an empty note waits for some text.
      if (attached || value.text.trim()) commit();
    }
  }

  // A press anywhere else means the user has moved on: keep what was typed.
  const onOutsidePress = (event) => {
    if (!opened || card.contains(event.target) || event.target.closest?.('.color-picker-layer')) return;
    if (attached) cancel(); else finish();
  };

  function returnCaret() {
    if (!pointerPick) return;
    pointerPick = false;
    focus();
  }

  function step(direction) {
    const next = direction > 0
      ? steps.find((entry) => entry > value.fontSize)
      : [...steps].reverse().find((entry) => entry < value.fontSize);
    if (next !== undefined) change({ fontSize: next });
  }

  function change(patch) {
    const turned = 'text' in patch && isRtl(patch.text) !== isRtl(value.text);
    value = { ...value, ...patch };
    paint();
    // Beside the note, the card keeps to the side the text does not grow into.
    if (turned && !detached && (card.dataset.side === 'left' || card.dataset.side === 'right')) place();
    onInput?.({ ...value });
  }

  /** Mirrors `value` into the controls. */
  function paint() {
    const { input, family, smaller, size, larger, bold, italic, color, count, submit } = parts;
    family.value = value.fontFamily;
    size.textContent = String(value.fontSize);
    smaller.setAttribute('aria-disabled', String(!steps.some((entry) => entry < value.fontSize)));
    larger.setAttribute('aria-disabled', String(!steps.some((entry) => entry > value.fontSize)));
    bold.setAttribute('aria-pressed', String(value.fontWeight >= 600));
    italic.setAttribute('aria-pressed', String(value.fontStyle === 'italic'));
    color.value = value.color;
    parts.colorPicker.setValue(value.color);
    // The field wears the note's typeface, weight and slant; its size and
    // colour stay the interface's own so it is readable on every theme. The
    // true size and colour are on the chart, a few pixels away.
    input.style.fontFamily = `"${value.fontFamily}", sans-serif`;
    input.style.fontWeight = String(value.fontWeight);
    input.style.fontStyle = value.fontStyle;
    count.textContent = `${value.text.length}/${limit}`;
    if (value.text.length >= limit) count.setAttribute('data-full', 'true'); else count.removeAttribute('data-full');
    submit.setAttribute('aria-disabled', String(!attached && !value.text.trim()));
  }

  /**
   * Puts the card under the note, centred on the anchor; over it when there is
   * no room below. The gap above is sized for the largest preset, so changing
   * the size never slides the buttons out from under the pointer. A host too
   * short for either gets the card beside the note instead of on top of it.
   */
  function place() {
    hostSize = { width: host.clientWidth, height: host.clientHeight };
    const width = card.offsetWidth;
    const height = card.offsetHeight;
    if (!width || !height || !hostSize.width || !hostSize.height) {
      // No layout (a hidden chart, a test DOM): keep the card near the anchor.
      card.style.left = `${Math.max(EDGE, Math.round(anchor.x))}px`;
      card.style.top = `${Math.max(EDGE, Math.round(anchor.y + GAP_BELOW))}px`;
      card.dataset.side = 'below';
      card.dataset.arrow = 'off';
      return;
    }
    const maxLeft = Math.max(EDGE, hostSize.width - width - EDGE);
    const maxTop = Math.max(EDGE, hostSize.height - height - EDGE);
    const below = anchor.y + GAP_BELOW;
    const above = anchor.y - Math.max(value.fontSize, largest) * 1.1 - GAP_ABOVE - height;
    let side;
    if (below + height <= hostSize.height - EDGE) side = 'below';
    else if (above >= EDGE) side = 'above';
    else {
      const fitsRight = anchor.x + GAP_SIDE + width <= hostSize.width - EDGE;
      const fitsLeft = anchor.x - GAP_SIDE - width >= EDGE;
      // Text runs away from its anchor: to the right in Latin, to the left in Persian.
      if (fitsRight && fitsLeft) side = isRtl(value.text) ? 'right' : 'left';
      else if (fitsRight) side = 'right';
      else if (fitsLeft) side = 'left';
      // Nothing fits: the roomier end, pushed inside. The card will cover the note.
      else side = hostSize.height - anchor.y >= anchor.y ? 'below' : 'above';
    }
    let left; let top; let arrow; let beside;
    if (side === 'below' || side === 'above') {
      const wanted = side === 'below' ? below : above;
      left = Math.round(clamp(anchor.x - width / 2, EDGE, maxLeft));
      top = Math.round(clamp(wanted, EDGE, maxTop));
      arrow = anchor.x - left;
      // The pointer is only honest while the card really sits beside the note.
      beside = Math.abs(top - wanted) < 1 && arrow >= ARROW_INSET && arrow <= width - ARROW_INSET;
    } else {
      const middle = anchor.y - value.fontSize * 0.35;
      left = Math.round(side === 'right' ? anchor.x + GAP_SIDE : anchor.x - GAP_SIDE - width);
      top = Math.round(clamp(middle - height / 2, EDGE, maxTop));
      arrow = middle - top;
      beside = arrow >= ARROW_INSET && arrow <= height - ARROW_INSET;
    }
    card.style.left = `${left}px`;
    card.style.top = `${top}px`;
    card.dataset.side = side;
    card.dataset.arrow = beside ? 'on' : 'off';
    card.style.setProperty('--chart-text-editor-arrow', `${Math.round(arrow)}px`);
  }

  function keepInside() {
    hostSize = { width: host.clientWidth, height: host.clientHeight };
    const maxLeft = Math.max(0, hostSize.width - card.offsetWidth);
    const maxTop = Math.max(0, hostSize.height - card.offsetHeight);
    card.style.left = `${Math.round(clamp(card.offsetLeft, 0, maxLeft))}px`;
    card.style.top = `${Math.round(clamp(card.offsetTop, 0, maxTop))}px`;
  }

  function focus(selectAll = false) {
    if (!opened) return;
    const { input } = parts;
    if (document.activeElement !== input) input.focus({ preventScroll: true });
    if (selectAll) input.select?.();
  }

  /**
   * Opens the card for a note anchored at `x`/`y` (the text baseline's start, in
   * the host's coordinates). `mode: 'edit'` relabels it for an existing note.
   */
  function open({ x = 0, y = 0, mode = 'new', autofocus = true, text = '', notePosition = 'top-left', fontFamily, fontSize, fontWeight, fontStyle, color } = {}) {
    if (!card) build();
    if (opened) dismiss();
    const editing = mode === 'edit';
    value = {
      text: String(text || '').slice(0, limit),
      fontFamily: fonts.includes(fontFamily) ? fontFamily : fonts[0],
      fontSize: Number(fontSize) > 0 ? Number(fontSize) : 16,
      fontWeight: Number(fontWeight) || 500,
      fontStyle: fontStyle === 'italic' ? 'italic' : 'normal',
      color: /^#[0-9a-f]{6}$/i.test(String(color)) ? String(color).toLowerCase() : '#f0b90b',
    };
    weights = { regular: value.fontWeight < 600 ? value.fontWeight : 500, bold: value.fontWeight >= 600 ? value.fontWeight : 700 };
    card.dataset.mode = editing ? 'edit' : 'new';
    parts.title.textContent = attached ? 'Drawing note' : editing ? 'Edit text' : 'Text note';
    card.setAttribute('aria-label', parts.title.textContent);
    if (attached) {
      value.notePosition = notePosition;
      [parts.vertical.value, parts.horizontal.value] = notePosition.split('-');
    }
    parts.submit.textContent = editing ? 'Save' : 'Place';
    parts.hint.replaceChildren(tag('kbd', { text: attached ? 'Ctrl+Enter' : 'Enter' }), editing ? ' save · ' : ' place · ', tag('kbd', { text: 'Esc' }), ' cancel');
    parts.input.value = value.text;
    anchor = { x, y };
    detached = false;
    drag = null;
    pointerPick = false;
    host.append(card);
    opened = true;
    paint();
    place();
    document.addEventListener('pointerdown', onOutsidePress, true);
    if (autofocus) focus(editing);
  }

  /** Closes the card without telling anyone. */
  function dismiss() {
    if (!opened) return;
    opened = false;
    drag = null;
    document.removeEventListener('pointerdown', onOutsidePress, true);
    const hadFocus = card.contains(document.activeElement);
    card.remove();
    // Hand the keyboard back to the chart, so Delete and Ctrl+Z act on the note
    // that was just placed.
    if (hadFocus) focusTarget?.focus?.({ preventScroll: true });
  }

  function commit() {
    if (!opened) return false;
    const text = value.text.trim();
    if (!text && !attached) { cancel(); return false; }
    const result = { ...value, text };
    if (attached) result.notePosition = `${parts.vertical.value}-${parts.horizontal.value}`;
    dismiss();
    onCommit?.(result);
    return true;
  }

  function cancel() {
    if (!opened) return;
    dismiss();
    onCancel?.();
  }

  /** Keeps what was typed, or just closes when nothing was. */
  function finish() {
    if (!opened) return;
    if (value.text.trim()) commit(); else cancel();
  }

  /** Follows the note when the chart is resized, zoomed or scrolled. */
  function moveTo(x, y) {
    if (!opened || !Number.isFinite(x) || !Number.isFinite(y)) return;
    const resized = host.clientWidth !== hostSize.width || host.clientHeight !== hostSize.height;
    if (!resized && Math.hypot(x - anchor.x, y - anchor.y) < FOLLOW_THRESHOLD) return;
    anchor = { x, y };
    if (detached) keepInside(); else place();
  }

  return {
    open,
    commit,
    cancel,
    finish,
    dismiss,
    moveTo,
    focus,
    isOpen: () => opened,
    contains: (node) => !!card && card.contains(node),
    destroy() { dismiss(); card = null; parts = null; },
  };
}
