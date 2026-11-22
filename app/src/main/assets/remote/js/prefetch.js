/**
 * Warm lazy route modules in small idle-time batches.
 *
 * Desktop mode is served by the phone, so dumping every route module onto the
 * LAN at once competes with the page the user just opened. Keep one batch
 * in-flight, start with the current route, and pause while the tab is hidden or
 * the browser has asked us to save data. Native ES-module caching then makes
 * later navigation a local module lookup instead of another transfer.
 */
export function prefetchModules(loaders, { preferred = [], batchSize = 2, timeout = 1800 } = {}) {
  const connection = navigator.connection || navigator.mozConnection || navigator.webkitConnection;
  if (connection?.saveData || /^(slow-)?2g$/.test(connection?.effectiveType || '')) return () => {};

  const names = Object.keys(loaders).filter((name) => typeof loaders[name] === 'function');
  const priority = [...new Set(preferred)].filter((name) => names.includes(name));
  const queue = [...priority, ...names.filter((name) => !priority.includes(name))];
  let offset = 0;
  let stopped = false;
  let idleId = null;
  let timerId = null;
  let running = false;

  function warmBatch() {
    idleId = null;
    timerId = null;
    if (stopped || running || document.hidden) return;
    const batch = queue.slice(offset, offset + Math.max(1, batchSize));
    if (!batch.length) return;
    offset += batch.length;
    running = true;
    Promise.allSettled(batch.map((name) => Promise.resolve().then(() => loaders[name]())))
      .then(() => {
        running = false;
        schedule();
      });
  }

  function schedule() {
    if (stopped || running || offset >= queue.length || document.hidden) return;
    if (typeof window.requestIdleCallback === 'function') {
      idleId = window.requestIdleCallback(warmBatch, { timeout });
    } else {
      timerId = window.setTimeout(warmBatch, 700);
    }
  }

  const onVisibilityChange = () => { if (!document.hidden) schedule(); };
  document.addEventListener('visibilitychange', onVisibilityChange);
  schedule();

  return () => {
    stopped = true;
    document.removeEventListener('visibilitychange', onVisibilityChange);
    if (idleId != null) window.cancelIdleCallback?.(idleId);
    if (timerId != null) window.clearTimeout(timerId);
  };
}
