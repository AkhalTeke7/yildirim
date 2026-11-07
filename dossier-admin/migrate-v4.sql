-- Only for databases created before articles existed.
--
-- RUN THIS THROUGH `npm run migrate`. Directly, D1 executes the file as one
-- batch: if `messages.article` already exists the whole file aborts and
-- `receipts.clicked_at` is never created. `scripts/migrate.mjs` handles both
-- cases per statement.
--
-- Used directly, it is one-shot:  npx wrangler d1 execute dossier-admin --remote --file=./migrate-v4.sql

-- The article behind an inbox card: the same JSON the phone's sheet and the web
-- dashboard render. NULL for a plain message, which is every message written
-- before this column existed — those keep working through the fallback sheet.
ALTER TABLE messages ADD COLUMN article TEXT;

-- Which call-to-action a device pressed, and when. `opened_at` already answers
-- "did they read it"; this answers "did they act on it". First click wins, the
-- same rule `opened_at` uses, so one device cannot skew a count by tapping twice.
ALTER TABLE receipts ADD COLUMN clicked_at INTEGER;
