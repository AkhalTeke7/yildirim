-- Only for databases created before the feedback table existed.
-- Run once:  npx wrangler d1 execute dossier-admin --remote --file=./migrate-v3.sql
-- then run schema.sql again (it is idempotent).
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
