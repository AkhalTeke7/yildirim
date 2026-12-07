/*
 * Small compatibility shims for television browsers that ship an older Chromium.
 *
 * Keep this file ES5-only and load it as a classic script before either ES-module
 * graph. In particular, ChildNode.replaceChildren() arrived after the Chrome 83
 * engine still found in some TV browsers; the dashboards use it throughout their
 * render helpers, so one missing method otherwise stops whole screens from drawing.
 */
(function (host) {
  'use strict';
  if (!host || !host.document) return;

  function replaceChildren() {
    var doc = this.nodeType === 9 ? this : this.ownerDocument || host.document;
    var fragment = doc.createDocumentFragment();
    var index;
    var value;

    /* Build the replacement first. This also moves existing child nodes into the
       fragment before the remaining old children are removed, like the native API. */
    for (index = 0; index < arguments.length; index += 1) {
      value = arguments[index];
      fragment.appendChild(value && typeof value.nodeType === 'number'
        ? value
        : doc.createTextNode(String(value)));
    }

    while (this.firstChild) this.removeChild(this.firstChild);
    this.appendChild(fragment);
  }

  function install(prototype) {
    if (!prototype || typeof prototype.replaceChildren === 'function') return;
    try {
      Object.defineProperty(prototype, 'replaceChildren', {
        configurable: true,
        writable: true,
        value: replaceChildren,
      });
    } catch (error) {
      /* A few embedded browsers expose non-configurable host prototypes. */
      try { prototype.replaceChildren = replaceChildren; } catch (ignored) { /* unavailable */ }
    }
  }

  install(host.Element && host.Element.prototype);
  install(host.DocumentFragment && host.DocumentFragment.prototype);
  install(host.Document && host.Document.prototype);
})(typeof window !== 'undefined' ? window : null);
