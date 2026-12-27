CREATE TABLE players (
	uuid TEXT PRIMARY KEY,
	name TEXT NOT NULL,
	balance INTEGER NOT NULL DEFAULT 0 CHECK (balance >= 0),
	created_at INTEGER NOT NULL,
	last_seen_at INTEGER NOT NULL
) STRICT;
