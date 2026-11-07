-- Only for databases created with the FIRST version of schema.sql.
--
-- RUN THIS THROUGH `npm run migrate`, NOT DIRECTLY. D1 runs a file as one batch
-- and stops at the first error: on a database that already has any of these
-- columns the batch aborts, and every later file — including the one that adds
-- `messages.article` — is skipped. `scripts/migrate.mjs` runs each statement on
-- its own and treats "duplicate column" as already done.
--
-- Used directly, it is one-shot:  npx wrangler d1 execute dossier-admin --remote --file=./migrate-v2.sql
ALTER TABLE features ADD COLUMN rollout INTEGER NOT NULL DEFAULT 100;
ALTER TABLE messages ADD COLUMN image_token TEXT;
ALTER TABLE messages ADD COLUMN push INTEGER NOT NULL DEFAULT 1;
ALTER TABLE messages ADD COLUMN publish_at INTEGER NOT NULL DEFAULT 0;
UPDATE messages SET publish_at = created_at WHERE publish_at = 0;
ALTER TABLE devices ADD COLUMN blocked INTEGER NOT NULL DEFAULT 0;
ALTER TABLE devices ADD COLUMN note TEXT NOT NULL DEFAULT '';
