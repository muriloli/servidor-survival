CREATE TABLE market_listings (
	id INTEGER PRIMARY KEY AUTOINCREMENT,
	seller TEXT NOT NULL REFERENCES players (uuid),
	item_id TEXT NOT NULL,
	item_count INTEGER NOT NULL CHECK (item_count > 0),
	item_data BLOB NOT NULL,
	price INTEGER CHECK (price > 0),
	wanted_item_id TEXT,
	wanted_count INTEGER CHECK (wanted_count > 0),
	status TEXT NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'SOLD', 'CANCELLED', 'EXPIRED')),
	buyer TEXT REFERENCES players (uuid),
	created_at INTEGER NOT NULL,
	expires_at INTEGER NOT NULL,
	closed_at INTEGER,
	CHECK ((price IS NULL) <> (wanted_item_id IS NULL)),
	CHECK ((wanted_item_id IS NULL) = (wanted_count IS NULL))
) STRICT;

CREATE INDEX market_listings_active ON market_listings (status, item_id, price);
CREATE INDEX market_listings_seller ON market_listings (seller, status);

CREATE TABLE mailbox (
	id INTEGER PRIMARY KEY AUTOINCREMENT,
	owner TEXT NOT NULL REFERENCES players (uuid),
	item_id TEXT NOT NULL,
	item_count INTEGER NOT NULL CHECK (item_count > 0),
	item_data BLOB NOT NULL,
	reason TEXT NOT NULL,
	created_at INTEGER NOT NULL
) STRICT;

CREATE INDEX mailbox_owner ON mailbox (owner, id);
