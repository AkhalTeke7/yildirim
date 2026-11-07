-- Dossier admin panel — D1 schema. Safe to run more than once.

CREATE TABLE IF NOT EXISTS features (
  key              TEXT PRIMARY KEY,
  title            TEXT NOT NULL,
  description      TEXT NOT NULL DEFAULT '',
  enabled          INTEGER NOT NULL DEFAULT 1,
  disabled_message TEXT NOT NULL DEFAULT '',
  sort             INTEGER NOT NULL DEFAULT 0,
  updated_at       INTEGER NOT NULL DEFAULT 0,
  rollout          INTEGER NOT NULL DEFAULT 100   -- % of devices that get it while enabled
);

CREATE TABLE IF NOT EXISTS messages (
  id             INTEGER PRIMARY KEY AUTOINCREMENT,
  title          TEXT NOT NULL,
  body           TEXT NOT NULL,
  level          TEXT NOT NULL DEFAULT 'info',   -- info | warning | critical
  url            TEXT,
  audience       TEXT NOT NULL DEFAULT 'all',    -- all | devices
  target_devices TEXT,                           -- JSON array of device ids
  min_version    INTEGER NOT NULL DEFAULT 0,
  max_version    INTEGER NOT NULL DEFAULT 0,     -- 0 = no upper bound
  created_at     INTEGER NOT NULL,
  expires_at     INTEGER,
  deleted        INTEGER NOT NULL DEFAULT 0,
  image_token    TEXT,
  push           INTEGER NOT NULL DEFAULT 1,     -- 0 = inbox only, no notification
  publish_at     INTEGER NOT NULL DEFAULT 0,     -- scheduled sending
  article        TEXT                            -- NULL = plain message; else the JSON the sheet renders
);
CREATE INDEX IF NOT EXISTS idx_messages_publish ON messages(publish_at);

CREATE TABLE IF NOT EXISTS devices (
  id           TEXT PRIMARY KEY,
  version_code INTEGER NOT NULL DEFAULT 0,
  version_name TEXT NOT NULL DEFAULT '',
  sdk          INTEGER NOT NULL DEFAULT 0,
  locale       TEXT NOT NULL DEFAULT '',
  first_seen   INTEGER NOT NULL,
  last_seen    INTEGER NOT NULL,
  blocked      INTEGER NOT NULL DEFAULT 0,
  note         TEXT NOT NULL DEFAULT ''
);
CREATE INDEX IF NOT EXISTS idx_devices_last_seen ON devices(last_seen);

CREATE TABLE IF NOT EXISTS settings (
  key   TEXT PRIMARY KEY,
  value TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS login_attempts (
  ip           TEXT PRIMARY KEY,
  count        INTEGER NOT NULL,
  window_start INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS images (
  token      TEXT PRIMARY KEY,
  mime       TEXT NOT NULL,
  data       TEXT NOT NULL,          -- base64
  size       INTEGER NOT NULL,
  created_at INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS receipts (
  message_id   INTEGER NOT NULL,
  device_id    TEXT NOT NULL,
  delivered_at INTEGER NOT NULL,
  opened_at    INTEGER,
  clicked_at   INTEGER,               -- first press on an article button
  PRIMARY KEY (message_id, device_id)
);

CREATE TABLE IF NOT EXISTS audit (
  id     INTEGER PRIMARY KEY AUTOINCREMENT,
  at     INTEGER NOT NULL,
  action TEXT NOT NULL,
  detail TEXT NOT NULL DEFAULT ''
);

CREATE TABLE IF NOT EXISTS crashes (
  id           INTEGER PRIMARY KEY AUTOINCREMENT,
  device_id    TEXT NOT NULL,
  version_code INTEGER NOT NULL DEFAULT 0,
  version_name TEXT NOT NULL DEFAULT '',
  at           INTEGER NOT NULL,
  report       TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_crashes_device ON crashes(device_id, at);

CREATE TABLE IF NOT EXISTS feedback (
  id           INTEGER PRIMARY KEY AUTOINCREMENT,
  kind         TEXT NOT NULL CHECK (kind IN ('bug', 'feature')),
  message      TEXT NOT NULL,
  device_id    TEXT NOT NULL DEFAULT '',
  version_name TEXT NOT NULL DEFAULT '',
  version_code INTEGER NOT NULL DEFAULT 0,
  sdk          INTEGER NOT NULL DEFAULT 0,
  locale       TEXT NOT NULL DEFAULT '',
  platform     TEXT NOT NULL DEFAULT 'android',   -- android | web
  image_token  TEXT,
  status       TEXT NOT NULL DEFAULT 'new' CHECK (status IN ('new', 'read', 'resolved')),
  note         TEXT NOT NULL DEFAULT '',
  created_at   INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_feedback_created ON feedback(created_at DESC);

-- Every feature the Android app can switch off. Keys must match FeatureGate.kt.
INSERT OR IGNORE INTO features (key, title, description, sort) VALUES
  ('markets',       'بازارها',            'تب قیمت‌های زنده و چارت',                               1),
  ('alerts',        'هشدارها',            'تب هشدار و موتور بررسی قیمت (با خاموش شدن، هشدارها زنگ نمی‌خورند)', 2),
  ('journal',       'ژورنال',             'ژورنال معاملات و تحلیل عملکرد',                          3),
  ('news',          'اخبار',              'تقویم اقتصادی هفتگی',                                    4),
  ('sessions',      'سشن‌ها',             'ساعت سشن‌های معاملاتی',                                  5),
  ('checklist',     'چک‌لیست',            'چک‌لیست قبل از معامله',                                  6),
  ('ai',            'هوش مصنوعی',         'کنسول AI و ابزارهای آن',                                 7),
  ('remote_access', 'دسترسی از راه دور',  'سرور محلی و داشبورد مرورگر',                             8),
  ('bots',          'ربات تلگرام / بله',  'ارسال هشدار به تلگرام و بله',                            9),
  ('inbox',         'اعلان‌ها',           'صندوق اعلان‌ها در اپ و داشبورد وب',                      10);

INSERT OR IGNORE INTO settings (key, value) VALUES
  ('maintenance_enabled', '0'),
  ('maintenance_message', 'اپ موقتاً در دسترس نیست. کمی بعد دوباره امتحان کنید.'),
  ('min_supported_version', '0'),
  ('update_url', ''),
  ('poll_seconds', '60');
