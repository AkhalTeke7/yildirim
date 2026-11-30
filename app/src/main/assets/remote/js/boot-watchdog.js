/* ==========================================================================
   Yildirim · boot watchdog — the dashboard is never a blank page.

   Both documents (index.html and bento.html) are ES-module applications: the
   root element is empty in the markup and filled by `js/app.js` /
   `js/bento/app.js`. On a television browser whose engine is a few years
   behind, one unsupported call at module top level is enough for the whole
   module graph to fail *before a single node is drawn* — the page keeps its
   stylesheet background and nothing else, with no control left to press.
   That is exactly what a 75-inch set showed for Bento while Classic worked.

   So each document carries a static "starting" card inside its root, this
   classic script un-hides it, and if the application has not replaced it
   after `data-timeout` ms — or an error fires while it is still there — the
   card turns into an explanation with two ways out: reload, or open the
   other UI style. The browser's own identification is printed with it, so a
   report from the living room says which engine to test against.

   ES5 only: this has to run where the modules could not. It is loaded with
   `data-root`, `data-other-label`, `data-other-style`, `data-other-path` and
   `data-timeout` attributes set by the document that includes it.
   ========================================================================== */
(function (host) {
  'use strict';
  var doc = host.document;
  var scripts = doc.getElementsByTagName('script');
  var self = doc.currentScript || scripts[scripts.length - 1];
  if (!self) return;
  var root = doc.getElementById(self.getAttribute('data-root') || '');
  if (!root) return;
  var placeholder = root.querySelector('[data-boot-placeholder]');
  if (!placeholder) return;
  var otherLabel = self.getAttribute('data-other-label') || '';
  var otherStyle = self.getAttribute('data-other-style') || '';
  var otherPath = self.getAttribute('data-other-path') || '';
  var timeout = parseInt(self.getAttribute('data-timeout'), 10) || 12000;

  /* Without JavaScript the <noscript> block is the message; the card only
     exists for a browser that runs this and then fails further down. Both the
     attribute and the inline style are cleared: a `.gate { display: grid }`
     rule would otherwise out-rank the attribute. */
  placeholder.hidden = false;
  placeholder.style.display = '';

  var pending = function () { return root.contains(placeholder); };
  var firstError = '';
  var record = function (text) {
    if (!firstError && text) firstError = String(text).replace(/\s+/g, ' ').trim().slice(0, 240);
  };
  var describe = function (reason) {
    if (reason == null) return '';
    if (typeof reason === 'string') return reason;
    if (reason.message) {
      var where = reason.filename ? ' (' + String(reason.filename).replace(/^https?:\/\/[^/]+/, '') + ':' + reason.lineno + ')' : '';
      return String(reason.message) + where;
    }
    if (reason.target && reason.target.src) return 'Could not load ' + String(reason.target.src).replace(/^https?:\/\/[^/]+/, '');
    return String(reason);
  };

  function fail() {
    if (!pending()) return;
    var card = placeholder.querySelector('[data-boot-card]') || placeholder;
    card.setAttribute('role', 'alert');
    while (card.firstChild) card.removeChild(card.firstChild);
    var make = function (tag, props, text) {
      var node = doc.createElement(tag);
      for (var key in props) if (Object.prototype.hasOwnProperty.call(props, key)) node.setAttribute(key, props[key]);
      if (text != null) node.textContent = text;
      return node;
    };
    var buttonStyle = 'display:inline-flex;align-items:center;justify-content:center;min-height:44px;padding:10px 18px;' +
      'border-radius:14px;border:1px solid var(--hairline, rgba(127,127,127,.4));background:var(--surface-2, transparent);' +
      'color:inherit;font:inherit;cursor:pointer';
    card.appendChild(make('p', { 'class': 'b-eyebrow', style: 'margin:0 0 10px;font-size:11px;letter-spacing:.14em;text-transform:uppercase;opacity:.7' }, 'Yildirim'));
    card.appendChild(make('h1', { style: 'margin:0 0 10px;font-size:26px;line-height:1.15' }, 'This screen did not start'));
    card.appendChild(make('p', { style: 'margin:0 0 10px;line-height:1.5;opacity:.85' },
      'The dashboard code could not run in this browser, so there was nothing to press. ' +
      (firstError ? 'It stopped at: ' + firstError + '.' : 'It did not answer in time.')));
    card.appendChild(make('p', { style: 'margin:0 0 18px;line-height:1.5;font-size:12px;opacity:.6;word-break:break-all' },
      'Browser: ' + String(navigator.userAgent || 'unknown')));
    var row = make('div', { style: 'display:flex;flex-wrap:wrap;gap:10px' });
    var retry = make('button', { type: 'button', style: buttonStyle + ';background:var(--accent, #c9ff36);color:var(--on-accent, #111);border-color:transparent;font-weight:600' }, 'Try again');
    retry.onclick = function () { host.location.reload(); };
    row.appendChild(retry);
    if (otherPath && otherStyle) {
      var other = make('button', { type: 'button', style: buttonStyle }, otherLabel || 'Open the other UI');
      other.onclick = function () {
        try { host.localStorage.setItem('yildirim.ui.style', otherStyle); } catch (e) { /* private mode */ }
        try { doc.cookie = 'yildirim_ui_style=' + otherStyle + '; path=/; max-age=31536000; samesite=strict'; } catch (e) { /* cookies refused */ }
        host.location.href = otherPath;
      };
      row.appendChild(other);
    }
    card.appendChild(row);
  }

  /* A script that fails to parse or run is fatal for the module graph, so it
     is answered at once. A missing font or image is only noted: it must not
     pre-empt a boot that is about to succeed. */
  host.addEventListener('error', function (event) {
    var target = event && event.target;
    var script = Boolean(event && event.message) || Boolean(target && target.tagName === 'SCRIPT');
    record(describe(event && (event.message || event.error)) || describe(event));
    if (script && pending()) fail();
  }, true);
  host.addEventListener('unhandledrejection', function (event) {
    record(describe(event && event.reason));
    if (pending()) fail();
  });
  host.setTimeout(fail, timeout);
})(window);
