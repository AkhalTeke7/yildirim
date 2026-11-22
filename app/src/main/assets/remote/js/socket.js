/**
 * The live channel: one WebSocket, automatic reconnect, topic subscriptions.
 *
 * The server pushes an envelope `{type, at, data}`; this module republishes it on
 * the bus under its own name and under `*`, and reports the connection state so
 * the top bar can show an honest indicator. Nothing here falls back to polling —
 * if the socket is down, the UI says so.
 */

import { emit } from './bus.js';
import { session } from './api.js';

const BACKOFF_START = 600;
const BACKOFF_MAX = 8000;
const PING_MS = 20000;

// The phone keeps state; an open browser only needs live deltas for the route
// the person is looking at. Keep the small server/theme signals for the shell,
// and add the feature feeds required by each live view.
const ROUTE_TOPICS = {
  markets: ['quotes', 'chart', 'alerts', 'indicators', 'settings'],
  alerts: ['quotes', 'alerts'],
  journal: ['journal'],
  analysis: ['journal'],
  checklist: ['checklist'],
  indicators: ['chart', 'indicators'],
  'chart-style': ['settings'],
  ai: ['ai', 'settings'],
  settings: ['settings'],
  remote: ['devices', 'server'],
  server: ['devices', 'server'],
};

export function topicsForRoute(routeId) {
  return [...new Set(['server', 'theme', ...(ROUTE_TOPICS[routeId] || [])])];
}

export function createSocket() {
  let socket = null;
  let attempt = 0;
  let reconnectTimer = 0;
  let pingTimer = 0;
  let stopped = false;
  let topics = [];
  let state = 'idle';
  let lastPong = 0;
  let lastLatency = null;

  function setState(next, detail) {
    if (state === next) return;
    state = next;
    emit('socket:state', { state, detail: detail || null });
  }

  function address() {
    const scheme = location.protocol === 'https:' ? 'wss' : 'ws';
    return `${scheme}://${location.host}/ws?token=${encodeURIComponent(session.token)}`;
  }

  function subscribe() {
    if (!socket || socket.readyState !== WebSocket.OPEN) return;
    socket.send(JSON.stringify({ type: 'subscribe', topics }));
  }

  function connect() {
    if (stopped || !session.token) return;
    try {
      socket = new WebSocket(address());
    } catch (error) {
      setState('offline', error.message);
      scheduleReconnect();
      return;
    }
    setState('connecting');

    socket.onopen = () => {
      attempt = 0;
      setState('live');
      subscribe();
      pingTimer = window.setInterval(() => {
        if (socket?.readyState === WebSocket.OPEN) {
          lastPong = Date.now();
          socket.send(JSON.stringify({ type: 'ping' }));
        }
      }, PING_MS);
    };

    socket.onmessage = (event) => {
      let message;
      try {
        message = JSON.parse(event.data);
      } catch {
        return;
      }
      if (message.type === 'pong') {
        lastLatency = lastPong ? Date.now() - lastPong : null;
        emit('socket:latency', lastLatency);
      }
      emit(message.type, message.data ?? null);
      emit('*', message);
    };

    socket.onclose = (event) => {
      window.clearInterval(pingTimer);
      pingTimer = 0;
      socket = null;
      if (stopped) {
        setState('idle');
        return;
      }
      // 1008 is what the server sends when the token is unknown or revoked.
      if (event.code === 1008) {
        setState('refused', event.reason || 'Pairing required');
        emit('auth:required', { status: 401, message: event.reason || 'Pairing required' });
        return;
      }
      setState('offline', event.reason || `closed (${event.code})`);
      scheduleReconnect();
    };

    socket.onerror = () => {
      // onclose follows and carries the detail; nothing to do here.
    };
  }

  function scheduleReconnect() {
    window.clearTimeout(reconnectTimer);
    const wait = Math.min(BACKOFF_START * 2 ** attempt, BACKOFF_MAX);
    attempt += 1;
    reconnectTimer = window.setTimeout(connect, wait);
  }

  return {
    connect() {
      stopped = false;
      attempt = 0;
      connect();
    },
    close() {
      stopped = true;
      window.clearTimeout(reconnectTimer);
      window.clearInterval(pingTimer);
      try {
        socket?.close(1000, 'Dashboard closed');
      } catch {
        /* already gone */
      }
      socket = null;
      setState('idle');
    },
    /** Narrows the stream; an empty list means "everything". */
    setTopics(next) {
      topics = Array.isArray(next) ? next : [];
      subscribe();
    },
    send(message) {
      if (socket?.readyState === WebSocket.OPEN) socket.send(JSON.stringify(message));
    },
    get state() {
      return state;
    },
    get latency() {
      return lastLatency;
    },
  };
}
