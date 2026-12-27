CREATE TABLE contracts (
	id INTEGER PRIMARY KEY AUTOINCREMENT,
	author TEXT NOT NULL REFERENCES players (uuid),
	item_id TEXT NOT NULL,
	item_count INTEGER NOT NULL CHECK (item_count > 0),
	reward INTEGER NOT NULL CHECK (reward > 0),
	status TEXT NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'DONE', 'CANCELLED', 'EXPIRED')),
	worker TEXT REFERENCES players (uuid),
	created_at INTEGER NOT NULL,
	expires_at INTEGER NOT NULL,
	closed_at INTEGER
) STRICT;

CREATE INDEX contracts_active ON contracts (status, expires_at);
CREATE INDEX contracts_author ON contracts (author, status);
