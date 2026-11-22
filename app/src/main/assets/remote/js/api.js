/**
 * The only place that talks HTTP to the phone.
 *
 * Relative paths, because the dashboard is served by the very server it calls —
 * no host configuration, no CORS, and nothing that could point a browser at a
 * different machine. Errors keep the server's own shape
 * (`{error, status, description}`) so a view can show the real reason.
 */

import { emit } from './bus.js';

const TOKEN_KEY = 'yildirim.remote.token';
const NAME_KEY = 'yildirim.remote.device';

export class ApiError extends Error {
  constructor(status, message, body) {
    super(message || `Request failed (${status})`);
    this.name = 'ApiError';
    this.status = status;
    this.body = body || {};
  }

  /** True when the token is gone or was revoked on the phone. */
  get unauthorised() {
    return this.status === 401 || this.status === 403;
  }
}

export const session = {
  get token() {
    try {
      return localStorage.getItem(TOKEN_KEY) || '';
    } catch {
      return '';
    }
  },
  set token(value) {
    try {
      if (value) localStorage.setItem(TOKEN_KEY, value);
      else localStorage.removeItem(TOKEN_KEY);
    } catch {
      /* private mode: the pairing simply will not survive a reload */
    }
  },
  get name() {
    try {
      return localStorage.getItem(NAME_KEY) || '';
    } catch {
      return '';
    }
  },
  set name(value) {
    try {
      if (value) localStorage.setItem(NAME_KEY, value);
      else localStorage.removeItem(NAME_KEY);
    } catch {
      /* ignored, same reason as above */
    }
  },
  get paired() {
    return Boolean(this.token);
  },
  clear() {
    this.token = '';
  },
};

function headers(body) {
  const out = { Accept: 'application/json' };
  if (session.token) out.Authorization = `Bearer ${session.token}`;
  if (body !== undefined) out['Content-Type'] = 'application/json';
  return out;
}

function parse(text) {
  if (!text) return {};
  try {
    return JSON.parse(text);
  } catch {
    return { raw: text };
  }
}

async function send(method, path, body, options = {}) {
  let response;
  try {
    response = await fetch(path, {
      method,
      cache: 'no-store',
      signal: options.signal,
      headers: headers(body),
      body: body === undefined ? undefined : JSON.stringify(body),
    });
  } catch (network) {
    throw new ApiError(0, `Cannot reach the phone (${network.message || 'network error'})`);
  }
  const text = await response.text();
  const payload = parse(text);
  if (!response.ok) {
    const error = new ApiError(response.status, payload.error || payload.message, payload);
    if (error.unauthorised) emit('auth:required', error);
    throw error;
  }
  return payload;
}

export const api = {
  get: (path, options) => send('GET', path, undefined, options),
  post: (path, body = {}) => send('POST', path, body),
  put: (path, body = {}) => send('PUT', path, body),
  del: (path, body) => send('DELETE', path, body),

  /** Text endpoints (the journal export) stay text. */
  async text(path) {
    const response = await fetch(path, { cache: 'no-store', headers: headers() });
    const text = await response.text();
    if (!response.ok) {
      const payload = parse(text);
      const error = new ApiError(response.status, payload.error || response.statusText, payload);
      if (error.unauthorised) emit('auth:required', error);
      throw error;
    }
    return text;
  },

  /** Binary endpoints (chart images, journal images, the QR) keep the token. */
  url(path) {
    return `${path}${path.includes('?') ? '&' : '?'}token=${encodeURIComponent(session.token)}`;
  },
};

/** `?a=1&b=2`, skipping empty values. */
export function query(params) {
  const search = new URLSearchParams();
  Object.entries(params || {}).forEach(([key, value]) => {
    if (value === undefined || value === null || value === '') return;
    search.set(key, String(value));
  });
  const text = search.toString();
  return text ? `?${text}` : '';
}

/** Exchanges a one-time pairing code for the token this browser keeps. */
export async function pairDevice(code, name) {
  const result = await send('POST', '/api/auth/pair', { code, name });
  session.token = result.token || '';
  if (result.device?.name) session.name = result.device.name;
  return result;
}

export async function logoutDevice() {
  try {
    await send('POST', '/api/auth/logout', {});
  } catch (error) {
    // A revoked token answers 401; the local state goes either way.
    if (!(error instanceof ApiError) || error.status !== 401) throw error;
  } finally {
    session.clear();
  }
}
