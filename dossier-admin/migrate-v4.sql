-- Only for databases created before articles existed.
-- Run once:  npx wrangler d1 execute dossier-admin --remote --file=./migrate-v4.sql
-- then run schema.sql again (it is idempotent).

-- The article behind an inbox card: the same JSON the phone's sheet and the web
-- dashboard render. NULL for a plain message, which is every message written
-- before this column existed — those keep working through the fallback sheet.
ALTER TABLE messages ADD COLUMN article TEXT;

-- Which call-to-action a device pressed, and when. `opened_at` already answers
-- "did they read it"; this answers "did they act on it". First click wins, the
-- same rule `opened_at` uses, so one device cannot skew a count by tapping twice.
ALTER TABLE receipts ADD COLUMN clicked_at INTEGER;
