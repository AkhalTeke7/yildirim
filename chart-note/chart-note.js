/**
 * chart-note.js — the sheet that replaces `window.prompt('Text note')` on the
 * candle chart.
 *
 * The browser prompt is the only piece of the dashboard that looks like it
 * belongs to a different app: a white box with the host name in it, no idea
 * where on the chart you tapped, and no memory of the notes you write every
 * day. This module is the same task, done in the dashboard's own language.
 *
 *   const text = await askTextNote({ context: snapshot.symbol });
 *   if (text) { …push the 'text' drawing with text… }
 *
 * It resolves with the trimmed note, or `null` when the user cancels: the same
 * contract as `prompt`, so the call site keeps its shape.
 *
 * Layout is chosen in CSS, not here: a centred card on a desktop, a bottom
 * sheet on a phone. This file only keeps the sheet pinned to the visual
 * viewport, so it rides above the on-screen keyboard instead of hiding under
 * it — the one thing a native <dialog> still gets wrong on mobile.
 *
 * No dependencies, no build step, no framework.
 */

const SVG_NS = 'http://www.w3.org/2000/svg';
const DEFAULT_RECENT_KEY = 'yildirim.chartNote.recent';
const RECENT_LIMIT = 6;
const CLOSE_MS = 280;

const DEFAULTS = {
  context: '',
  initial: '',
  title: 'Chart note',
  label: 'Text',
  previewLabel: 'On chart',
  recentLabel: 'Recent',
  placeholder: 'What is happening here?',
  emptyLabel: 'Nothing yet — it shows on the chart',
  maxLength: 160,
  confirmLabel: 'Add note',
  cancelLabel: 'Cancel',
  recent: true,
  recentKey: DEFAULT_RECENT_KEY,
};

/** The open sheet, if any. A second tap closes the first instead of stacking. */
let active = null;
let counter = 0;

function h(tag, attrs = {}, ...children) {
  const node = document.createElement(tag);
  for (const [key, value] of Object.entries(attrs)) {
    if (value == null || value === false) continue;
    if (key === 'class') node.className = value;
    else if (key === 'text') node.textContent = value;
    else node.setAttribute(key, value === true ? '' : String(value));
  }
  for (const child of children.flat()) {
    if (child == null || child === false) continue;
    node.append(child.nodeType ? child : document.createTextNode(String(child)));
  }
  return node;
}

function icon(path) {
  const svg = document.createElementNS(SVG_NS, 'svg');
  svg.setAttribute('viewBox', '0 0 16 16');
  svg.setAttribute('class', 'cnx__icon');
  svg.setAttribute('aria-hidden', 'true');
  const stroke = document.createElementNS(SVG_NS, 'path');
  stroke.setAttribute('d', path);
  stroke.setAttribute('fill', 'none');
  stroke.setAttribute('stroke', 'currentColor');
  stroke.setAttribute('stroke-width', '1.6');
  stroke.setAttribute('stroke-linecap', 'round');
  svg.append(stroke);
  return svg;
}

/** Notes you have already written — "BOS", "sweep", "FVG" repeat every session. */
function readRecent(key) {
  try {
    const list = JSON.parse(localStorage.getItem(key) || '[]');
    return Array.isArray(list)
      ? list.filter((item) => typeof item === 'string' && item.trim()).slice(0, RECENT_LIMIT)
      : [];
  } catch {
    return [];
  }
}

function rememberNote(key, text) {
  try {
    const list = readRecent(key).filter((item) => item !== text);
    list.unshift(text);
    localStorage.setItem(key, JSON.stringify(list.slice(0, RECENT_LIMIT)));
  } catch {
    // Private mode, or storage full: the note still lands on the chart.
  }
}

/** Scroll stays where it was; the sheet is a layer, not a page. */
function lockScroll() {
  const body = document.body;
  const before = { overflow: body.style.overflow, paddingRight: body.style.paddingRight };
  const gap = window.innerWidth - document.documentElement.clientWidth;
  body.style.overflow = 'hidden';
  if (gap > 0) body.style.paddingRight = `${gap}px`;
  return () => {
    body.style.overflow = before.overflow;
    body.style.paddingRight = before.paddingRight;
  };
}

/**
 * @param {object} [options]
 * @param {string} [options.context]  small line in the header, e.g. "EURUSD"
 * @param {string} [options.initial]  pre-filled text
 * @param {string} [options.title]    eyebrow: "Chart note"
 * @param {string} [options.label]    field label
 * @param {string} [options.placeholder]
 * @param {number} [options.maxLength] chart.js slices to 160
 * @returns {Promise<string|null>}
 */
export function askTextNote(options = {}) {
  const o = { ...DEFAULTS, ...options };
  const maxLength = Math.max(8, Math.round(Number(o.maxLength) || 160));

  active?.dismiss();

  const previousFocus = document.activeElement;
  const unlock = lockScroll();
  const id = (counter += 1);
  const titleId = `cnx-title-${id}`;
  const labelId = `cnx-label-${id}`;
  const inputId = `cnx-input-${id}`;

  let closed = false;
  let resolveNote = () => {};
  const promise = new Promise((resolve) => { resolveNote = resolve; });

  /* ------------------------------------------------------------- markup -- */

  const input = h('input', {
    id: inputId,
    class: 'cnx__input',
    type: 'text',
    dir: 'auto',
    value: o.initial,
    placeholder: o.placeholder,
    maxlength: String(maxLength),
    autocomplete: 'off',
    autocapitalize: 'sentences',
    spellcheck: 'false',
    enterkeyhint: 'done',
    'aria-labelledby': `${titleId} ${labelId}`,
  });

  const count = h('span', { class: 'cnx__count' });
  const previewText = h('span', { class: 'cnx__preview-text', dir: 'auto', text: o.emptyLabel });

  const clear = h('button', {
    class: 'cnx__clear',
    type: 'button',
    tabindex: '-1',
    'aria-label': 'Clear text',
  }, icon('M4.8 4.8l6.4 6.4M11.2 4.8l-6.4 6.4'));

  const preview = h('div', { class: 'cnx__preview is-empty', 'aria-hidden': 'true' },
    h('span', { class: 'cnx__preview-cap', text: o.previewLabel }),
    h('div', { class: 'cnx__preview-line' },
      h('span', { class: 'cnx__caret' }),
      previewText));

  const chips = h('div', { class: 'cnx__recent' });
  if (o.recent) {
    const notes = readRecent(o.recentKey);
    if (notes.length) {
      chips.append(h('span', { class: 'cnx__recent-cap', text: o.recentLabel }));
      for (const text of notes) {
        const chip = h('button', { class: 'cnx__chip', type: 'button', title: text }, text);
        chip.addEventListener('click', () => {
          input.value = text;
          sync();
          input.focus({ preventScroll: true });
          input.setSelectionRange(text.length, text.length);
        });
        chips.append(chip);
      }
    } else {
      chips.hidden = true;
    }
  } else {
    chips.hidden = true;
  }

  const cancel = h('button', { class: 'cnx__btn cnx__btn--ghost', type: 'button' }, o.cancelLabel);
  const confirm = h('button', { class: 'cnx__btn cnx__btn--primary', type: 'submit', disabled: true }, o.confirmLabel);

  const panel = h('form', {
    class: 'cnx__panel',
    role: 'dialog',
    'aria-modal': 'true',
    'aria-labelledby': titleId,
    novalidate: true,
  },
    h('span', { class: 'cnx__grab', 'aria-hidden': 'true' }),
    h('header', { class: 'cnx__head' },
      h('p', { class: 'cnx__eyebrow', id: titleId, text: o.title }),
      o.context ? h('p', { class: 'cnx__context', dir: 'auto', text: o.context }) : null),
    h('div', { class: 'cnx__body' },
      h('div', { class: 'cnx__row' },
        h('label', { class: 'cnx__label', id: labelId, for: inputId, text: o.label }),
        count),
      h('div', { class: 'cnx__field' }, input, clear),
      preview,
      chips),
    h('footer', { class: 'cnx__foot' }, cancel, confirm));

  const root = h('div', { class: 'cnx', 'data-chart-note': '' }, panel);

  /* --------------------------------------------------------------- state -- */

  function sync() {
    const value = input.value;
    const used = value.length;
    const filled = value.trim().length > 0;
    count.textContent = `${used}/${maxLength}`;
    count.classList.toggle('is-hot', used >= maxLength * 0.85);
    clear.hidden = used === 0;
    confirm.disabled = !filled;
    preview.classList.toggle('is-empty', !filled);
    previewText.textContent = filled ? value : o.emptyLabel;
  }

  /** Pin the layer to the visual viewport: the sheet sits on the keyboard, not under it. */
  function place() {
    const vv = window.visualViewport;
    const height = Math.round(vv ? vv.height : window.innerHeight);
    const top = Math.round(vv ? vv.offsetTop : 0);
    root.style.height = `${height}px`;
    root.style.top = `${top}px`;
    root.classList.toggle('is-tight', height < 430);
  }

  /* -------------------------------------------------------------- events -- */

  function close(result) {
    if (closed) return;
    closed = true;
    if (active === instance) active = null;
    window.removeEventListener('resize', place);
    window.visualViewport?.removeEventListener('resize', place);
    window.visualViewport?.removeEventListener('scroll', place);
    root.removeEventListener('keydown', onKeyDown);
    unlock();
    root.classList.remove('is-open');
    window.setTimeout(() => {
      root.remove();
      // A newer sheet may have opened in the meantime; it owns the focus now.
      if (!document.querySelector('.cnx.is-open')) {
        try { previousFocus?.focus?.({ preventScroll: true }); } catch { /* detached */ }
      }
    }, CLOSE_MS);
    resolveNote(result);
  }

  function submit() {
    const text = input.value.trim().slice(0, maxLength);
    if (!text) {
      input.focus({ preventScroll: true });
      return;
    }
    rememberNote(o.recentKey, text);
    close(text);
  }

  function focusables() {
    return [...panel.querySelectorAll('button, input, [href], [tabindex]')]
      .filter((el) => !el.disabled && el.tabIndex >= 0 && el.getClientRects().length);
  }

  function onKeyDown(event) {
    if (event.key === 'Escape') {
      event.preventDefault();
      event.stopPropagation();
      close(null);
      return;
    }
    if (event.key === 'Tab') {
      const items = focusables();
      if (items.length) {
        const first = items[0];
        const last = items[items.length - 1];
        const current = document.activeElement;
        if (event.shiftKey && (current === first || !panel.contains(current))) {
          event.preventDefault();
          last.focus();
        } else if (!event.shiftKey && current === last) {
          event.preventDefault();
          first.focus();
        }
      }
    }
    // The chart listens for Delete / Ctrl+Z on the document: a keystroke meant
    // for this field must not delete a drawing behind the sheet.
    event.stopPropagation();
  }

  // A tap that starts on the sheet and ends there is not a dismissal.
  let downOnBackdrop = false;
  root.addEventListener('pointerdown', (event) => { downOnBackdrop = event.target === root; });
  root.addEventListener('click', (event) => {
    if (downOnBackdrop && event.target === root) close(null);
    downOnBackdrop = false;
  });

  panel.addEventListener('submit', (event) => {
    event.preventDefault();
    submit();
  });
  cancel.addEventListener('click', () => close(null));
  clear.addEventListener('click', () => {
    input.value = '';
    sync();
    input.focus({ preventScroll: true });
  });
  input.addEventListener('input', sync);
  root.addEventListener('keydown', onKeyDown);

  /* --------------------------------------------------------------- mount -- */

  const instance = { dismiss: () => close(null) };
  active = instance;

  document.body.append(root);
  if (getComputedStyle(panel).direction === 'rtl') root.classList.add('is-rtl');
  sync();
  place();
  window.addEventListener('resize', place);
  window.visualViewport?.addEventListener('resize', place);
  window.visualViewport?.addEventListener('scroll', place);

  // Force one layout pass so the opening transition starts from the closed state.
  void root.offsetWidth;
  root.classList.add('is-open');

  // Focus inside the same tap that opened the sheet: that is what lets a phone
  // raise its keyboard immediately instead of waiting for a second tap.
  try { input.focus({ preventScroll: true }); } catch { input.focus(); }
  if (o.initial) {
    const end = input.value.length;
    input.setSelectionRange(end, end);
  }

  return promise;
}

/** Close the open sheet, if any. Handy when the chart re-renders underneath. */
export function closeTextNote() {
  active?.dismiss();
}
