CREATE TABLE clans (
	id INTEGER PRIMARY KEY AUTOINCREMENT,
	name TEXT NOT NULL UNIQUE COLLATE NOCASE,
	tag TEXT NOT NULL UNIQUE COLLATE NOCASE,
	vault INTEGER NOT NULL DEFAULT 0 CHECK (vault >= 0),
	heart_level INTEGER NOT NULL DEFAULT 1,
	heart_health INTEGER,
	heart_dimension TEXT,
	heart_x INTEGER,
	heart_y INTEGER,
	heart_z INTEGER,
	created_at INTEGER NOT NULL,
	CHECK ((heart_dimension IS NULL) = (heart_health IS NULL))
) STRICT;

CREATE TABLE clan_members (
	player TEXT PRIMARY KEY REFERENCES players (uuid),
	clan_id INTEGER NOT NULL REFERENCES clans (id) ON DELETE CASCADE,
	role TEXT NOT NULL CHECK (role IN ('LEADER', 'OFFICER', 'MEMBER')),
	joined_at INTEGER NOT NULL
) STRICT;

CREATE INDEX clan_members_clan ON clan_members (clan_id);

CREATE TABLE clan_invites (
	clan_id INTEGER NOT NULL REFERENCES clans (id) ON DELETE CASCADE,
	player TEXT NOT NULL REFERENCES players (uuid),
	created_at INTEGER NOT NULL,
	PRIMARY KEY (clan_id, player)
) STRICT;
