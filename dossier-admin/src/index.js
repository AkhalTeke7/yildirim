import { ArticleError, validateArticle } from './article.js';
// Dossier admin — Cloudflare Worker.
//
//   /api/*        what the Android app talks to   (header X-App-Key, except /api/img/*)
//   /admin/api/*  what the admin panel talks to   (session cookie)
//   everything else is the static panel in ./public

const enc = new TextEncoder();

const SESSION_TTL = 12 * 3600; // seconds
const LOGIN_MAX = 5;
const LOGIN_WINDOW = 15 * 60; // seconds
const DEVICE_TOUCH_EVERY = 15 * 60; // don't write a device row more often than this
const SNAPSHOT_MS = 10_000; // how long the shared config snapshot is reused
const BACKLOG_DAYS = 30; // what a freshly installed app sees in its inbox
const MAX_BATCH = 50;
const MAX_IMAGE = 600 * 1024; // bytes, after the panel has already shrunk it
const MAX_CRASH_CHARS = 20_000;
const MAX_FEEDBACK_CHARS = 4000;
const FEEDBACK_HOURLY_CAP = 10; // per device
const FEEDBACK_STATUS = new Set(['new', 'read', 'resolved']);
const LEVELS = new Set(['info', 'warning', 'critical']);
const IMAGE_TYPES = {
  'image/jpeg': (b) => b[0] === 0xff && b[1] === 0xd8,
  'image/png': (b) => b[0] === 0x89 && b[1] === 0x50 && b[2] === 0x4e && b[3] === 0x47,
  'image/webp': (b) => b[0] === 0x52 && b[1] === 0x49 && b[8] === 0x57 && b[9] === 0x45,
};

/* ------------------------------------------------------------------ helpers */

const now = () => Math.floor(Date.now() / 1000);

function json(data, status = 200, headers = {}) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { 'content-type': 'application/json; charset=utf-8', 'cache-control': 'no-store', ...headers },
  });
}
const fail = (status, error) => json({ error }, status);

async function hmac(secret, data) {
  const key = await crypto.subtle.importKey('raw', enc.encode(secret), { name: 'HMAC', hash: 'SHA-256' }, false, ['sign']);
  return new Uint8Array(await crypto.subtle.sign('HMAC', key, enc.encode(data)));
}
const toHex = (bytes) => [...bytes].map((b) => b.toString(16).padStart(2, '0')).join('');

/** Constant-time string comparison (both sides are hashed first, so length doesn't leak). */
async function safeEqual(a, b) {
  const [x, y] = await Promise.all([hmac('cmp', String(a)), hmac('cmp', String(b))]);
  let diff = 0;
  for (let i = 0; i < x.length; i++) diff |= x[i] ^ y[i];
  return diff === 0;
}

function getCookie(request, name) {
  const raw = request.headers.get('cookie') || '';
  for (const part of raw.split(';')) {
    const [k, ...v] = part.trim().split('=');
    if (k === name) return v.join('=');
  }
  return null;
}

async function makeSession(env) {
  const exp = now() + SESSION_TTL;
  const sig = toHex(await hmac(env.SESSION_SECRET, `s.${exp}`));
  return `${exp}.${sig}`;
}
async function validSession(request, env) {
  const token = getCookie(request, 'dossier_session');
  if (!token) return false;
  const [exp, sig] = token.split('.');
  if (!exp || !sig || Number(exp) < now()) return false;
  return safeEqual(sig, toHex(await hmac(env.SESSION_SECRET, `s.${exp}`)));
}
function cookie(value, maxAge) {
  return `dossier_session=${value}; Path=/; HttpOnly; Secure; SameSite=Strict; Max-Age=${maxAge}`;
}

async function readJson(request) {
  try {
    const body = await request.json();
    return body && typeof body === 'object' ? body : null;
  } catch {
    return null;
  }
}

const clip = (v, max) => String(v ?? '').trim().slice(0, max);

/** Stored JSON back to a value. A row written by a broken client must not 500 the sync. */
function safeParse(value) {
  try {
    return JSON.parse(value);
  } catch {
    return null;
  }
}
const int = (v, d = 0) => (Number.isFinite(Number(v)) ? Math.trunc(Number(v)) : d);

function toBase64(bytes) {
  let s = '';
  for (let i = 0; i < bytes.length; i += 0x8000) s += String.fromCharCode(...bytes.subarray(i, i + 0x8000));
  return btoa(s);
}
function fromBase64(b64) {
  const s = atob(b64);
  const out = new Uint8Array(s.length);
  for (let i = 0; i < s.length; i++) out[i] = s.charCodeAt(i);
  return out;
}

/** Stable 0..99 bucket of (device, feature): the same device always lands on the same side of a rollout. */
function bucket(deviceId, key) {
  let h = 0x811c9dc5;
  for (const ch of `${deviceId}:${key}`) {
    h ^= ch.charCodeAt(0);
    h = Math.imul(h, 0x01000193) >>> 0;
  }
  return h % 100;
}

async function audit(db, action, detail = '') {
  await db.prepare('INSERT INTO audit (at, action, detail) VALUES (?,?,?)').bind(now(), action, clip(detail, 300)).run();
}

/* ----------------------------------------------------------- shared config */

const SETTING_KEYS = ['maintenance_enabled', 'maintenance_message', 'min_supported_version', 'update_url', 'poll_seconds'];

async function loadSettings(db) {
  const { results } = await db.prepare('SELECT key, value FROM settings').all();
  const s = Object.fromEntries(results.map((r) => [r.key, r.value]));
  return {
    maintenance_enabled: s.maintenance_enabled === '1',
    maintenance_message: s.maintenance_message ?? '',
    min_supported_version: int(s.min_supported_version),
    update_url: s.update_url ?? '',
    poll_seconds: Math.min(3600, Math.max(15, int(s.poll_seconds, 60))),
  };
}

// Every app polls; the data they all share is read once per isolate every few seconds.
// `at` doubles as the message cursor: anything published after it is found by the next sync.
let snap = { ms: 0, value: null };
function bust() {
  snap = { ms: 0, value: null };
}
async function loadSnapshot(db) {
  if (snap.value && Date.now() - snap.ms < SNAPSHOT_MS) return snap.value;
  const at = now();
  const [settings, feats, pub, revoked] = await Promise.all([
    loadSettings(db),
    db.prepare('SELECT key, enabled, disabled_message, rollout FROM features').all(),
    db.prepare('SELECT COALESCE(MAX(publish_at), 0) AS t FROM messages WHERE deleted = 0 AND publish_at <= ?').bind(at).first(),
    db.prepare('SELECT id FROM messages WHERE deleted = 1 AND publish_at > ?').bind(at - BACKLOG_DAYS * 86400).all(),
  ]);
  const value = { at, settings, features: feats.results, maxPublish: pub.t, revoked: revoked.results.map((r) => r.id) };
  snap = { ms: Date.now(), value };
  return value;
}

/* --------------------------------------------------------------- app: auth */

const DEVICE_ID = /^[A-Za-z0-9_-]{8,64}$/;

async function appIdentity(request, env) {
  const key = request.headers.get('x-app-key') || '';
  if (!env.APP_KEY || !(await safeEqual(key, env.APP_KEY))) return { error: fail(401, 'unauthorized') };
  const deviceId = request.headers.get('x-device-id') || '';
  if (!DEVICE_ID.test(deviceId)) return { error: fail(400, 'bad device id') };
  return {
    deviceId,
    versionCode: int(request.headers.get('x-version-code')),
    versionName: clip(request.headers.get('x-version-name'), 32),
    sdk: int(request.headers.get('x-sdk')),
    locale: clip(request.headers.get('x-locale'), 16),
  };
}

/* --------------------------------------------------------------- app: sync */

async function handleSync(request, env, url) {
  const me = await appIdentity(request, env);
  if (me.error) return me.error;
  const { deviceId, versionCode } = me;
  const db = env.DB;
  const t = now();

  const known = await db.prepare('SELECT last_seen, version_code, blocked FROM devices WHERE id = ?').bind(deviceId).first();
  if (!known) {
    await db
      .prepare('INSERT OR IGNORE INTO devices (id, version_code, version_name, sdk, locale, first_seen, last_seen) VALUES (?,?,?,?,?,?,?)')
      .bind(deviceId, versionCode, me.versionName, me.sdk, me.locale, t, t)
      .run();
  } else if (t - known.last_seen > DEVICE_TOUCH_EVERY || known.version_code !== versionCode) {
    await db
      .prepare('UPDATE devices SET version_code=?, version_name=?, sdk=?, locale=?, last_seen=? WHERE id=?')
      .bind(versionCode, me.versionName, me.sdk, me.locale, t, deviceId)
      .run();
  }

  const s = await loadSnapshot(db);
  const features = {};
  for (const f of s.features) {
    const inRollout = f.rollout >= 100 || bucket(deviceId, f.key) < f.rollout;
    features[f.key] = { enabled: f.enabled === 1 && inRollout, message: f.disabled_message || '' };
  }
  const blocked = known?.blocked === 1;
  const config = {
    maintenance: blocked
      ? { enabled: true, message: 'دسترسی این دستگاه توسط مدیر مسدود شده است.' }
      : { enabled: s.settings.maintenance_enabled, message: s.settings.maintenance_message },
    minVersion: s.settings.min_supported_version,
    updateUrl: s.settings.update_url,
    pollSeconds: s.settings.poll_seconds,
    features,
  };
  if (blocked) return json({ serverTime: t, cursor: s.at, config, messages: [], revoked: [] });

  const sinceParam = url.searchParams.get('since');
  const backlog = sinceParam === null;
  const since = backlog ? 0 : Math.max(0, int(sinceParam));
  let rows = [];
  if (backlog) {
    // Fresh install: the last few weeks, so the inbox isn't empty. The app never notifies for these.
    ({ results: rows } = await db
      .prepare(
        `SELECT * FROM messages WHERE deleted = 0 AND publish_at <= ? AND publish_at >= ? AND (expires_at IS NULL OR expires_at > ?)
          ORDER BY publish_at DESC, id DESC LIMIT 80`,
      )
      .bind(s.at, s.at - BACKLOG_DAYS * 86400, t)
      .all());
    rows.reverse();
  } else if (since <= s.maxPublish) {
    ({ results: rows } = await db
      .prepare(
        `SELECT * FROM messages WHERE deleted = 0 AND publish_at >= ? AND publish_at <= ? AND (expires_at IS NULL OR expires_at > ?)
          ORDER BY publish_at ASC, id ASC LIMIT 200`,
      )
      .bind(since, s.at, t)
      .all());
  }
  const messages = rows
    .filter((m) => {
      if (m.min_version && versionCode < m.min_version) return false;
      if (m.max_version && versionCode > m.max_version) return false;
      if (m.audience === 'devices') {
        try {
          return JSON.parse(m.target_devices || '[]').includes(deviceId);
        } catch {
          return false;
        }
      }
      return true;
    })
    .slice(backlog ? -20 : -MAX_BATCH)
    .map((m) => ({
      id: m.id,
      title: m.title,
      body: m.body,
      level: m.level,
      url: m.url || '',
      imageUrl: m.image_token ? `/api/img/${m.image_token}` : '',
      push: m.push === 1,
      publishedAt: m.publish_at,
      // Parsed back into an object: the column is TEXT, but the app reads this
      // field as a document. `hasArticle` lets a future client fetch a long
      // article lazily instead of carrying it through every sync.
      ...(m.article ? { article: safeParse(m.article), hasArticle: true } : {}),
    }));

  return json({ serverTime: t, cursor: s.at, backlog, config, messages, revoked: s.revoked });
}

async function handleReceipt(request, env) {
  const me = await appIdentity(request, env);
  if (me.error) return me.error;
  const body = await readJson(request);
  if (!body) return fail(400, 'bad json');
  const ids = (list) => (Array.isArray(list) ? list : []).map((x) => int(x)).filter((x) => x > 0).slice(0, MAX_BATCH);
  const delivered = ids(body.delivered);
  const opened = ids(body.opened);
  // Only sent by app builds that draw article buttons; older Workers ignored the
  // key, which is why the app treats a lost click as acceptable.
  const clicked = ids(body.clicked);
  const t = now();
  const stmts = [
    ...delivered.map((id) =>
      env.DB.prepare('INSERT OR IGNORE INTO receipts (message_id, device_id, delivered_at) VALUES (?,?,?)').bind(id, me.deviceId, t),
    ),
    ...opened.flatMap((id) => [
      env.DB.prepare('INSERT OR IGNORE INTO receipts (message_id, device_id, delivered_at) VALUES (?,?,?)').bind(id, me.deviceId, t),
      env.DB.prepare('UPDATE receipts SET opened_at = COALESCE(opened_at, ?) WHERE message_id = ? AND device_id = ?').bind(t, id, me.deviceId),
    ]),
    ...clicked.flatMap((id) => [
      env.DB.prepare('INSERT OR IGNORE INTO receipts (message_id, device_id, delivered_at) VALUES (?,?,?)').bind(id, me.deviceId, t),
      // First click wins, like `opened_at`: ten taps are still one reader acting.
      env.DB.prepare('UPDATE receipts SET clicked_at = COALESCE(clicked_at, ?) WHERE message_id = ? AND device_id = ?').bind(t, id, me.deviceId),
    ]),
  ];
  if (stmts.length) await env.DB.batch(stmts);
  return json({ ok: true, clicked: clicked.length });
}

async function handleCrash(request, env) {
  const me = await appIdentity(request, env);
  if (me.error) return me.error;
  const body = await readJson(request);
  const report = clip(body?.report, MAX_CRASH_CHARS);
  if (!report) return fail(400, 'empty report');
  const t = now();
  const recent = await env.DB.prepare('SELECT COUNT(*) AS n FROM crashes WHERE device_id = ? AND at > ?').bind(me.deviceId, t - 3600).first();
  if (recent.n >= 5) return fail(429, 'too many reports');
  await env.DB
    .prepare('INSERT INTO crashes (device_id, version_code, version_name, at, report) VALUES (?,?,?,?,?)')
    .bind(me.deviceId, me.versionCode, me.versionName, t, report)
    .run();
  return json({ ok: true });
}

/**
 * A user's bug report (optionally with a screenshot) or feature request, filed from
 * the Android app or the web dashboard. The admin reads these in the panel's «بازخورد» tab.
 */
async function handleFeedback(request, env) {
  const me = await appIdentity(request, env);
  if (me.error) return me.error;
  const body = await readJson(request);
  if (!body) return fail(400, 'bad json');
  const kind = body.kind === 'bug' || body.kind === 'feature' ? body.kind : null;
  if (!kind) return fail(400, 'kind must be bug or feature');
  const message = clip(body.message, MAX_FEEDBACK_CHARS);
  if (message.length < 3) return fail(400, 'message is too short');
  const t = now();
  const recent = await env.DB.prepare('SELECT COUNT(*) AS n FROM feedback WHERE device_id = ? AND created_at > ?').bind(me.deviceId, t - 3600).first();
  if (recent.n >= FEEDBACK_HOURLY_CAP) return fail(429, 'too many reports from this device; try again later');

  // An optional screenshot rides along as { mime, data } with data in base64.
  let imageToken = null;
  if (body.image && typeof body.image === 'object') {
    const mime = clip(body.image.mime, 40);
    const check = IMAGE_TYPES[mime];
    if (!check) return fail(400, 'فقط JPEG، PNG یا WebP پذیرفته می‌شود.');
    let bytes = null;
    try {
      bytes = fromBase64(String(body.image.data ?? ''));
    } catch {
      return fail(400, 'bad image data');
    }
    if (!bytes.length || bytes.length > MAX_IMAGE) return fail(413, 'حجم عکس باید کمتر از ۶۰۰ کیلوبایت باشد.');
    if (!check(bytes)) return fail(400, 'محتوای عکس با نوع آن نمی‌خواند.');
    imageToken = toHex(crypto.getRandomValues(new Uint8Array(12)));
    await env.DB.prepare('INSERT INTO images (token, mime, data, size, created_at) VALUES (?,?,?,?,?)').bind(imageToken, mime, toBase64(bytes), bytes.length, t).run();
  }

  const platform = body.platform === 'web' ? 'web' : 'android';
  const res = await env.DB
    .prepare('INSERT INTO feedback (kind, message, device_id, version_name, version_code, sdk, locale, platform, image_token, created_at) VALUES (?,?,?,?,?,?,?,?,?,?)')
    .bind(kind, message, me.deviceId, me.versionName, me.versionCode, me.sdk, me.locale, platform, imageToken, t)
    .run();
  return json({ ok: true, id: res.meta.last_row_id });
}

async function handleImage(env, token) {
  if (!/^[a-f0-9]{24}$/.test(token)) return fail(404, 'not found');
  const row = await env.DB.prepare('SELECT mime, data FROM images WHERE token = ?').bind(token).first();
  if (!row) return fail(404, 'not found');
  return new Response(fromBase64(row.data), {
    headers: {
      'content-type': row.mime,
      'cache-control': 'public, max-age=31536000, immutable',
      'x-content-type-options': 'nosniff',
    },
  });
}

/* ------------------------------------------------------------- admin: auth */

async function handleLogin(request, env) {
  const ip = request.headers.get('cf-connecting-ip') || 'unknown';
  const t = now();
  const row = await env.DB.prepare('SELECT count, window_start FROM login_attempts WHERE ip = ?').bind(ip).first();
  if (row && t - row.window_start < LOGIN_WINDOW && row.count >= LOGIN_MAX) {
    return fail(429, 'تعداد تلاش‌ها زیاد بود؛ چند دقیقه بعد دوباره امتحان کنید.');
  }
  const body = await readJson(request);
  const ok = !!body && !!env.ADMIN_PASSWORD && (await safeEqual(body.password ?? '', env.ADMIN_PASSWORD));
  if (!ok) {
    const fresh = !row || t - row.window_start >= LOGIN_WINDOW;
    await env.DB
      .prepare(
        `INSERT INTO login_attempts (ip, count, window_start) VALUES (?, 1, ?)
         ON CONFLICT(ip) DO UPDATE SET count = ${fresh ? '1' : 'count + 1'}, window_start = ${fresh ? 'excluded.window_start' : 'window_start'}`,
      )
      .bind(ip, t)
      .run();
    return fail(401, 'رمز عبور اشتباه است.');
  }
  await env.DB.prepare('DELETE FROM login_attempts WHERE ip = ?').bind(ip).run();
  await audit(env.DB, 'login', ip);
  return json({ ok: true }, 200, { 'set-cookie': cookie(await makeSession(env), SESSION_TTL) });
}

/* ------------------------------------------------------------ admin: state */

async function stats(db) {
  const t = now();
  const [total, d1, online, blocked, crashes, feedbackNew, byVersion] = await Promise.all([
    db.prepare('SELECT COUNT(*) AS n FROM devices').first(),
    db.prepare('SELECT COUNT(*) AS n FROM devices WHERE last_seen > ?').bind(t - 86400).first(),
    db.prepare('SELECT COUNT(*) AS n FROM devices WHERE last_seen > ?').bind(t - 20 * 60).first(),
    db.prepare('SELECT COUNT(*) AS n FROM devices WHERE blocked = 1').first(),
    db.prepare('SELECT COUNT(*) AS n FROM crashes WHERE at > ?').bind(t - 86400).first(),
    db.prepare("SELECT COUNT(*) AS n FROM feedback WHERE status = 'new'").first(),
    db
      .prepare('SELECT version_name, version_code, COUNT(*) AS n FROM devices WHERE last_seen > ? GROUP BY version_code ORDER BY version_code DESC LIMIT 8')
      .bind(t - 7 * 86400)
      .all(),
  ]);
  return { total: total.n, active24h: d1.n, online: online.n, blocked: blocked.n, crashes24h: crashes.n, feedbackNew: feedbackNew.n, versions: byVersion.results };
}

async function handleAdmin(request, env, url) {
  const path = url.pathname.replace(/^\/admin\/api/, '');
  const method = request.method;

  if (path === '/login' && method === 'POST') return handleLogin(request, env);
  if (path === '/logout' && method === 'POST') return json({ ok: true }, 200, { 'set-cookie': cookie('', 0) });

  if (!(await validSession(request, env))) return fail(401, 'unauthenticated');
  // SameSite=Strict already blocks cross-site posts; this header is a second lock.
  if (method !== 'GET' && request.headers.get('x-requested-with') !== 'dossier-admin') return fail(403, 'forbidden');

  const db = env.DB;
  let m;

  if (path === '/state' && method === 'GET') {
    const [features, settings, st] = await Promise.all([
      db.prepare('SELECT key, title, description, enabled, disabled_message, rollout, updated_at FROM features ORDER BY sort, key').all(),
      loadSettings(db),
      stats(db),
    ]);
    return json({ features: features.results.map((f) => ({ ...f, enabled: f.enabled === 1 })), settings, stats: st });
  }

  if ((m = path.match(/^\/features\/([a-z_]+)$/)) && method === 'PUT') {
    const body = await readJson(request);
    if (!body) return fail(400, 'bad json');
    const cur = await db.prepare('SELECT key FROM features WHERE key = ?').bind(m[1]).first();
    if (!cur) return fail(404, 'not found');
    const rollout = Math.min(100, Math.max(0, int(body.rollout, 100)));
    await db
      .prepare('UPDATE features SET enabled = ?, disabled_message = ?, rollout = ?, updated_at = ? WHERE key = ?')
      .bind(body.enabled ? 1 : 0, clip(body.disabled_message, 300), rollout, now(), m[1])
      .run();
    await audit(db, 'feature', `${m[1]} → ${body.enabled ? 'روشن' : 'خاموش'}${body.enabled && rollout < 100 ? ` (${rollout}٪)` : ''}`);
    bust();
    return json({ ok: true });
  }

  if (path === '/settings' && method === 'PUT') {
    const body = await readJson(request);
    if (!body) return fail(400, 'bad json');
    const updateUrl = clip(body.update_url, 300);
    if (updateUrl && !/^https:\/\//i.test(updateUrl)) return fail(400, 'لینک آپدیت باید با https شروع شود.');
    const next = {
      maintenance_enabled: body.maintenance_enabled ? '1' : '0',
      maintenance_message: clip(body.maintenance_message, 300),
      min_supported_version: String(Math.max(0, int(body.min_supported_version))),
      update_url: updateUrl,
      poll_seconds: String(Math.min(3600, Math.max(15, int(body.poll_seconds, 60)))),
    };
    const before = await loadSettings(db);
    await db.batch(
      SETTING_KEYS.map((k) =>
        db.prepare('INSERT INTO settings (key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value').bind(k, next[k]),
      ),
    );
    if (before.maintenance_enabled !== (next.maintenance_enabled === '1')) {
      await audit(db, 'maintenance', next.maintenance_enabled === '1' ? 'روشن' : 'خاموش');
    } else {
      await audit(db, 'settings', 'تنظیمات همگام‌سازی ذخیره شد');
    }
    bust();
    return json({ ok: true });
  }

  /* images */
  if (path === '/images' && method === 'POST') {
    const mime = (request.headers.get('content-type') || '').split(';')[0].trim();
    const check = IMAGE_TYPES[mime];
    if (!check) return fail(400, 'فقط JPEG، PNG یا WebP پذیرفته می‌شود.');
    const bytes = new Uint8Array(await request.arrayBuffer());
    if (!bytes.length || bytes.length > MAX_IMAGE) return fail(413, 'حجم عکس بعد از فشرده‌سازی باید کمتر از ۶۰۰ کیلوبایت باشد.');
    if (!check(bytes)) return fail(400, 'محتوای فایل با نوع آن نمی‌خواند.');
    const token = toHex(crypto.getRandomValues(new Uint8Array(12)));
    await db.prepare('INSERT INTO images (token, mime, data, size, created_at) VALUES (?,?,?,?,?)').bind(token, mime, toBase64(bytes), bytes.length, now()).run();
    return json({ ok: true, token, url: `/api/img/${token}` });
  }

  /* messages */
  if (path === '/messages' && method === 'GET') {
    const { results } = await db
      .prepare(
        `SELECT m.id, m.title, m.body, m.level, m.url, m.audience, m.target_devices, m.min_version, m.max_version,
                m.created_at, m.publish_at, m.expires_at, m.deleted, m.image_token, m.push,
                (m.article IS NOT NULL AND m.article != '') AS has_article,
                (SELECT COUNT(*) FROM receipts r WHERE r.message_id = m.id) AS delivered,
                (SELECT COUNT(*) FROM receipts r WHERE r.message_id = m.id AND r.opened_at IS NOT NULL) AS opened,
                (SELECT COUNT(*) FROM receipts r WHERE r.message_id = m.id AND r.clicked_at IS NOT NULL) AS clicked
           FROM messages m ORDER BY m.id DESC LIMIT 100`,
      )
      .all();
    return json({ messages: results });
  }

  if (path === '/messages' && method === 'POST') {
    const body = await readJson(request);
    if (!body) return fail(400, 'bad json');
    const title = clip(body.title, 100);
    const text = clip(body.body, 1000);
    if (!title || !text) return fail(400, 'عنوان و متن پیام الزامی است.');
    const level = LEVELS.has(body.level) ? body.level : 'info';
    const link = clip(body.url, 300);
    if (link && !/^https:\/\//i.test(link)) return fail(400, 'لینک باید با https شروع شود.');
    let imageToken = null;
    if (body.image_token) {
      imageToken = clip(body.image_token, 24);
      if (!(await db.prepare('SELECT token FROM images WHERE token = ?').bind(imageToken).first())) return fail(400, 'عکس پیدا نشد؛ دوباره آپلود کنید.');
    }
    let audience = 'all';
    let targets = null;
    if (body.audience === 'devices') {
      const ids = (Array.isArray(body.target_devices) ? body.target_devices : [])
        .map((x) => String(x).trim())
        .filter((x) => DEVICE_ID.test(x))
        .slice(0, 200);
      if (!ids.length) return fail(400, 'حداقل یک شناسه دستگاه معتبر لازم است.');
      audience = 'devices';
      targets = JSON.stringify(ids);
    }
    let article = null;
    try {
      article = validateArticle(body.article, new URL(request.url).origin);
    } catch (err) {
      if (err instanceof ArticleError) return fail(400, err.message);
      throw err;
    }
    const t = now();
    const requested = int(body.publish_at);
    if (requested > t + 90 * 86400) return fail(400, 'زمان‌بندی حداکثر ۹۰ روز بعد ممکن است.');
    const publishAt = requested > t ? requested : t;
    const ttlHours = int(body.expires_in_hours);
    const expires = ttlHours > 0 ? publishAt + Math.min(ttlHours, 24 * 90) * 3600 : null;
    const push = body.push === false ? 0 : 1;
    const res = await db
      .prepare(
        `INSERT INTO messages (title, body, level, url, audience, target_devices, min_version, max_version, created_at, publish_at, expires_at, image_token, push, article)
         VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)`,
      )
      .bind(title, text, level, link || null, audience, targets, Math.max(0, int(body.min_version)), Math.max(0, int(body.max_version)), t, publishAt, expires, imageToken, push, article)
      .run();
    await audit(db, 'message', `#${res.meta.last_row_id} «${title}»${publishAt > t ? ' (زمان‌بندی‌شده)' : ''}${push ? '' : ' (فقط صندوق)'}${article ? ' [مقاله]' : ''}`);
    bust();
    return json({ ok: true, id: res.meta.last_row_id });
  }

  if ((m = path.match(/^\/messages\/(\d+)$/)) && method === 'DELETE') {
    await db.prepare('UPDATE messages SET deleted = 1 WHERE id = ?').bind(Number(m[1])).run();
    await audit(db, 'message-delete', `#${m[1]}`);
    bust();
    return json({ ok: true });
  }

  /* devices */
  if (path === '/devices' && method === 'GET') {
    const { results } = await db
      .prepare('SELECT id, version_code, version_name, sdk, locale, first_seen, last_seen, blocked, note FROM devices ORDER BY last_seen DESC LIMIT 200')
      .all();
    return json({ devices: results });
  }
  if ((m = path.match(/^\/devices\/([A-Za-z0-9_-]{8,64})$/)) && method === 'PUT') {
    const body = await readJson(request);
    if (!body) return fail(400, 'bad json');
    const res = await db.prepare('UPDATE devices SET blocked = ?, note = ? WHERE id = ?').bind(body.blocked ? 1 : 0, clip(body.note, 100), m[1]).run();
    if (!res.meta.changes) return fail(404, 'not found');
    await audit(db, body.blocked ? 'device-block' : 'device-unblock', m[1]);
    return json({ ok: true });
  }

  /* crashes */
  if (path === '/crashes' && method === 'GET') {
    const { results } = await db
      .prepare('SELECT id, device_id, version_code, version_name, at, SUBSTR(report, 1, 20000) AS report FROM crashes ORDER BY id DESC LIMIT 50')
      .all();
    return json({ crashes: results });
  }
  if (path === '/crashes' && method === 'DELETE') {
    await db.prepare('DELETE FROM crashes').run();
    await audit(db, 'crashes-clear', '');
    return json({ ok: true });
  }
  if ((m = path.match(/^\/crashes\/(\d+)$/)) && method === 'DELETE') {
    await db.prepare('DELETE FROM crashes WHERE id = ?').bind(Number(m[1])).run();
    return json({ ok: true });
  }

  /* feedback */
  if (path === '/feedback' && method === 'GET') {
    const kind = url.searchParams.get('kind');
    const status = url.searchParams.get('status');
    let sql = `SELECT id, kind, message, device_id, version_name, version_code, sdk, locale, platform,
                      image_token, status, note, created_at FROM feedback`;
    const clauses = [];
    if (kind === 'bug' || kind === 'feature') clauses.push("kind = '" + kind + "'");
    if (FEEDBACK_STATUS.has(status)) clauses.push("status = '" + status + "'");
    if (clauses.length) sql += ' WHERE ' + clauses.join(' AND ');
    sql += ' ORDER BY id DESC LIMIT 100';
    const { results } = await db.prepare(sql).all();
    return json({ feedback: results });
  }
  if ((m = path.match(/^\/feedback\/(\d+)$/)) && method === 'PUT') {
    const body = await readJson(request);
    if (!body) return fail(400, 'bad json');
    const status = FEEDBACK_STATUS.has(body.status) ? body.status : null;
    if (!status) return fail(400, 'status must be new, read or resolved');
    const res = await db
      .prepare('UPDATE feedback SET status = ?, note = ? WHERE id = ?')
      .bind(status, clip(body.note, 300), Number(m[1]))
      .run();
    if (!res.meta.changes) return fail(404, 'not found');
    await audit(db, 'feedback', `#${m[1]} → ${status}`);
    return json({ ok: true });
  }
  if ((m = path.match(/^\/feedback\/(\d+)$/)) && method === 'DELETE') {
    const row = await db.prepare('SELECT image_token FROM feedback WHERE id = ?').bind(Number(m[1])).first();
    if (!row) return fail(404, 'not found');
    await db.prepare('DELETE FROM feedback WHERE id = ?').bind(Number(m[1])).run();
    if (row.image_token) await db.prepare('DELETE FROM images WHERE token = ?').bind(row.image_token).run();
    await audit(db, 'feedback-delete', `#${m[1]}`);
    return json({ ok: true });
  }

  if (path === '/audit' && method === 'GET') {
    const { results } = await db.prepare('SELECT id, at, action, detail FROM audit ORDER BY id DESC LIMIT 100').all();
    return json({ audit: results });
  }

  return fail(404, 'not found');
}

/* -------------------------------------------------------------------- entry */

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    try {
      const p = url.pathname;
      if (p === '/api/sync' && request.method === 'GET') return await handleSync(request, env, url);
      if (p === '/api/receipt' && request.method === 'POST') return await handleReceipt(request, env);
      if (p === '/api/crash' && request.method === 'POST') return await handleCrash(request, env);
      if (p === '/api/feedback' && request.method === 'POST') return await handleFeedback(request, env);
      if (p === '/api/health') return json({ ok: true });
      if (p.startsWith('/api/img/') && request.method === 'GET') return await handleImage(env, p.slice('/api/img/'.length));
      if (p.startsWith('/admin/api/')) return await handleAdmin(request, env, url);
      if (p.startsWith('/api/')) return fail(404, 'not found');
      return env.ASSETS.fetch(request);
    } catch (err) {
      console.error('unhandled', err);
      return fail(500, 'internal error');
    }
  },
};
