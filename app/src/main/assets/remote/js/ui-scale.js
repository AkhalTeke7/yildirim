/* ==========================================================================
   Yildirim · UI scale — one knob for the whole dashboard document.

   The dashboard is drawn in CSS pixels, so on a phone-sized window every
   label is the size it was designed to be. A television is a different
   screen: a 75-inch panel usually reports a 1280–1920 px viewport to its
   browser and is read from three metres away, which makes a 13–16 px label
   a few millimetres tall on the wall. Nothing in the stylesheets can know
   that, so this script decides the scale of the *document* once, before the
   first paint, and the two UI styles simply follow it.

   How it works: a CSS `zoom` on the root element. Every px, rem and em in
   both stylesheets grows at once, media queries keep describing the real
   window, and `position: fixed` sheets and scrims keep covering it. The
   stylesheets divide their viewport units (`vh`, `vw`, `dvh`) by the same
   `--ui-zoom` factor, so a full-height panel is still exactly one screen tall.
   This script publishes the measured, unzoomed height as `--ui-viewport-height`
   too; TV engines that misreport `vh` or predate `dvh` can use that directly.
   The chart (`chart.js`) multiplies its backing-store ratio by the same factor,
   so lines stay crisp instead of being upscaled.

   This is a classic (non-module) script on purpose: it has to run in <head>,
   before any stylesheet or module, and it is also the one piece of the
   dashboard that a very old television browser still executes. ES5 only.

   The value lives in this browser (`yildirim.ui.scale`, like the UI style):
   it is about this screen, not about the phone. `auto` (the default) scales
   only on a television; Settings → Appearance offers the same steps by hand.
   ========================================================================== */
(function (host) {
  'use strict';
  if (!host || !host.document) return;

  var KEY = 'yildirim.ui.scale';
  var STEPS = [100, 125, 150, 175, 200, 250];
  /* Every television browser names itself somewhere: the platform (Tizen,
     webOS, NetCast, HbbTV, Viera, NetTV, BRAVIA, Fire TV's AFT* models,
     Chromecast's CrKey, Android TV, tvOS) or the word "SmartTV". A plain
     Android build on a big touch-less screen is an Android TV box whose
     vendor forgot the label. */
  var TV_UA = /(SmartTV|SMART-TV|Tizen|Web0S|NetCast|BRAVIA|HbbTV|CrKey|\bAFT[A-Z]{1,3}\b|FireTV|Fire TV|Android\s+TV|TV\s+Safari|AppleTV|Viera|NETTV|Philips|SHIELD|Sky\s?Glass|GoogleTV|Google\s+TV|Xiaomi\s*TV|MiTV)/i;
  var currentPercent = 100;

  /* Viewport units are unreliable in some embedded TV browsers (and 100dvh is
     newer than Chrome 83). Publish the measured, unzoomed viewport height so
     full-screen workspaces can fill the visible page on old and new engines. */
  function syncViewportHeight() {
    var root = host.document.documentElement;
    var height = host.innerHeight || (host.screen && host.screen.height) || 0;
    var factor = currentPercent / 100;
    if (root && root.style && height > 0 && factor > 0) {
      root.style.setProperty('--ui-viewport-height', (height / factor).toFixed(2) + 'px');
    }
  }

  function read() {
    try { return String(host.localStorage.getItem(KEY) || 'auto'); } catch (e) { return 'auto'; }
  }
  function write(value) {
    try { host.localStorage.setItem(KEY, String(value)); } catch (e) { /* private mode */ }
  }

  function isTv() {
    if (TV_UA.test(String(navigator.userAgent || ''))) return true;
    /* Android/ARM without a touchscreen at a living-room width: a TV box.
       Some TV browsers spoof a desktop user-agent but keep the Linux ARM
       platform, so check that separately from `userAgent`. */
    var android = /Android/i.test(String(navigator.userAgent || ''));
    var arm = /(?:arm|aarch64)/i.test(String(navigator.platform || ''));
    var touch = (navigator.maxTouchPoints || 0) > 0 || 'ontouchstart' in host;
    var width = host.innerWidth || (host.screen && host.screen.width) || 0;
    return Boolean((android || arm) && !touch && width >= 1280);
  }

  /** The automatic step for a television: 175 % on a 1080p-class viewport,
      150 % on a 720p one, so the layout keeps a ≥ 1000 px column to work in. */
  function autoPercent() {
    var width = host.innerWidth || (host.screen && host.screen.width) || 1920;
    return width >= 1600 ? 175 : 150;
  }

  function supportsZoom() {
    try {
      if (typeof host.CSS === 'object' && typeof host.CSS.supports === 'function') {
        return host.CSS.supports('zoom', '1.5');
      }
    } catch (e) { /* fall through */ }
    return 'zoom' in host.document.documentElement.style;
  }

  /** The step this screen uses: the saved one, or `auto`'s answer. */
  function percent() {
    var saved = read();
    if (saved === 'auto') return isTv() ? autoPercent() : 100;
    var step = parseInt(saved, 10);
    return STEPS.indexOf(step) >= 0 ? step : 100;
  }

  function apply() {
    var root = host.document.documentElement;
    var step = supportsZoom() ? percent() : 100;
    currentPercent = step;
    var factor = step / 100;
    /* An empty value removes the property, so 100 % is the document's own
       style, not an inline `zoom: 1` left on the root. */
    root.style.zoom = factor === 1 ? '' : String(factor);
    root.style.setProperty('--ui-zoom', String(factor));
    syncViewportHeight();
    root.setAttribute('data-ui-scale', String(step));
    return step;
  }

  /** The same choice the other modules read: `factor()` is visual px per
      layout px, `viewportWidth()` the window in layout px. */
  var api = {
    STEPS: STEPS,
    KEY: KEY,
    isTv: isTv,
    supportsZoom: supportsZoom,
    stored: read,
    percent: percent,
    current: function () { return currentPercent; },
    factor: function () { return currentPercent / 100; },
    viewportWidth: function () { return (host.innerWidth || 0) / (currentPercent / 100); },
    viewportHeight: function () { return (host.innerHeight || 0) / (currentPercent / 100); },
    /** Pick a step (`'auto'` or a number in STEPS), persist and apply it. */
    set: function (value) {
      var next = value === 'auto' ? 'auto' : parseInt(value, 10);
      if (next !== 'auto' && STEPS.indexOf(next) < 0) next = 100;
      write(next);
      apply();
      /* Everything that measures the window (the chart's backing store, the
         desktop column planner, tooltips) re-reads it on `resize`; a scale
         change is a resize of the layout viewport, so say so. */
      try { host.dispatchEvent(new host.Event('resize')); } catch (e) { /* old engines */ }
      try { host.dispatchEvent(new host.CustomEvent('ui:scale', { detail: { percent: currentPercent } })); }
      catch (e) { /* old engines */ }
      return currentPercent;
    },
  };
  host.YildirimScale = api;
  host.addEventListener('resize', syncViewportHeight);
  host.addEventListener('orientationchange', syncViewportHeight);
  apply();
})(typeof window !== 'undefined' ? window : null);
