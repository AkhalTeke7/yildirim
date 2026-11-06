-- Only for databases created with the FIRST version of schema.sql.
-- Run once:  npx wrangler d1 execute dossier-admin --remote --file=./migrate-v2.sql
-- then run schema.sql again (it adds the new tables and the "inbox" feature).
ALTER TABLE features ADD COLUMN rollout INTEGER NOT NULL DEFAULT 100;
ALTER TABLE messages ADD COLUMN image_token TEXT;
ALTER TABLE messages ADD COLUMN push INTEGER NOT NULL DEFAULT 1;
ALTER TABLE messages ADD COLUMN publish_at INTEGER NOT NULL DEFAULT 0;
UPDATE messages SET publish_at = created_at WHERE publish_at = 0;
ALTER TABLE devices ADD COLUMN blocked INTEGER NOT NULL DEFAULT 0;
ALTER TABLE devices ADD COLUMN note TEXT NOT NULL DEFAULT '';
