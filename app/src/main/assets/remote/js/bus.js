/**
 * A 40-line event bus.
 *
 * Views subscribe to what they need (`quotes.update`, `journal.changed`, …) and
 * the socket publishes whatever the phone pushes. Keeping this separate from the
 * transport means a view never knows whether an update arrived over HTTP or the
 * WebSocket — and nothing polls.
 */

const listeners = new Map();

export function on(type, handler) {
  if (!listeners.has(type)) listeners.set(type, new Set());
  listeners.get(type).add(handler);
  return () => off(type, handler);
}

export function off(type, handler) {
  listeners.get(type)?.delete(handler);
}

export function emit(type, payload) {
  listeners.get(type)?.forEach((handler) => {
    try {
      handler(payload);
    } catch (error) {
      console.error(`[bus] handler for ${type} failed`, error);
    }
  });
  // Every event also reaches the wildcard listeners (the status bar, the log).
  listeners.get('*')?.forEach((handler) => {
    try {
      handler({ type, payload });
    } catch (error) {
      console.error('[bus] wildcard handler failed', error);
    }
  });
}

export function listenerCount(type) {
  return listeners.get(type)?.size ?? 0;
}
