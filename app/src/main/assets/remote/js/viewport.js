/**
 * Viewport helpers that know about the UI scale.
 *
 * `js/ui-scale.js` (a classic script in <head>) may put a CSS `zoom` on the
 * root element so a television reads the dashboard from across the room. Zoom
 * is the right tool — every px in both stylesheets grows, media queries keep
 * describing the real window, fixed sheets keep covering it — but it makes
 * the geometry APIs speak two languages, and Chromium changed which one in
 * version 128:
 *
 * | API | Chromium ≥ 128 | older Chromium (most TVs) |
 * | --- | --- | --- |
 * | `getBoundingClientRect()` | visual px (zoom included) | layout px (zoom divided out) |
 * | `offsetWidth` / `clientWidth` / computed style | layout px | layout px |
 * | `clientX` / `innerWidth` | visual px | visual px |
 *
 * "Layout px" are the px a stylesheet writes and `style.left = …` expects;
 * "visual px" are the px the window is made of (`innerWidth` of them). The
 * factor between the two is `YildirimScale.factor()`. Code that subtracts a
 * rect from a pointer or compares a rect to `innerWidth` goes through
 * `layoutRect()` / `viewportWidth()` here, so it is right on both engines and
 * collapses to the plain values when no scale is applied.
 */

/** The scale as a factor (visual px per layout px); 1 without a scale. */
export function uiZoom() {
  const scale = typeof window !== 'undefined' ? window.YildirimScale : null;
  const factor = scale && typeof scale.factor === 'function' ? Number(scale.factor()) : 1;
  return Number.isFinite(factor) && factor > 0 ? factor : 1;
}

/** The window in layout px — the width a stylesheet's `100%` has to fill. */
export function viewportWidth() {
  return (window.innerWidth || 0) / uiZoom();
}
export function viewportHeight() {
  return (window.innerHeight || 0) / uiZoom();
}

/**
 * An element's rect in layout px, whichever space the engine reports rects in.
 * Under zoom, a modern engine's rect width is `clientWidth × zoom`, an older
 * engine's is `clientWidth`; the closer match wins. Without zoom it is the
 * plain rect.
 */
export function layoutRect(element) {
  const rect = element.getBoundingClientRect();
  const zoom = uiZoom();
  if (zoom === 1) return rect;
  const clientWidth = element.clientWidth || 0;
  let visual = true;
  if (clientWidth > 0) {
    /* Borders are in the rect but not in clientWidth; they shift both
       candidates by the same few px, so the closer match is still right. */
    const visualError = Math.abs(rect.width - clientWidth * zoom);
    const layoutError = Math.abs(rect.width - clientWidth);
    visual = visualError <= layoutError;
  }
  const scale = visual ? 1 / zoom : 1;
  return {
    x: rect.x * scale, y: rect.y * scale,
    left: rect.left * scale, top: rect.top * scale,
    right: rect.right * scale, bottom: rect.bottom * scale,
    width: rect.width * scale, height: rect.height * scale,
  };
}

/**
 * A pointer event's position inside `element`, in the element's layout px —
 * the coordinates the chart and the drawing tools draw in. `clientX` is visual
 * px on every engine, so it is converted first and the rect after.
 */
export function layoutPoint(event, element) {
  const rect = layoutRect(element);
  const zoom = uiZoom();
  return { x: event.clientX / zoom - rect.left, y: event.clientY / zoom - rect.top };
}

/**
 * `MediaQueryList.addEventListener('change')` arrived in Chromium 93; a
 * television browser is often older, and calling it there throws — at module
 * top level that is a blank page. `addListener` is deprecated but universal.
 * Returns an unsubscribe function.
 */
export function onMediaChange(query, handler) {
  if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') return () => {};
  const media = window.matchMedia(query);
  const listener = () => handler(media);
  if (typeof media.addEventListener === 'function') {
    media.addEventListener('change', listener);
    return () => media.removeEventListener('change', listener);
  }
  if (typeof media.addListener === 'function') {
    media.addListener(listener);
    return () => media.removeListener(listener);
  }
  return () => {};
}

/** The last entry of an array-like (the reason: `Array.prototype.at` is Chromium 92+). */
export function last(items) {
  return items && items.length ? items[items.length - 1] : undefined;
}

/**
 * The backing-store ratio a canvas needs to be crisp: device pixels per
 * layout px. A zoomed canvas is displayed at `zoom ×` its layout size, so
 * without the factor the browser upscales a half-resolution bitmap.
 */
export function canvasPixelRatio() {
  const reported = window.devicePixelRatio || 1;
  return (Number.isFinite(reported) && reported > 0 ? reported : 1) * uiZoom();
}
