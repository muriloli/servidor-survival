ALTER TABLE players ADD COLUMN level INTEGER NOT NULL DEFAULT 1 CHECK (level >= 1);
ALTER TABLE players ADD COLUMN season_xp INTEGER NOT NULL DEFAULT 0 CHECK (season_xp >= 0);
ALTER TABLE players ADD COLUMN total_xp INTEGER NOT NULL DEFAULT 0 CHECK (total_xp >= 0);
ALTER TABLE players ADD COLUMN class_id TEXT;

CREATE TABLE player_statuses (
	player TEXT NOT NULL REFERENCES players (uuid),
	status_id TEXT NOT NULL,
	level INTEGER NOT NULL CHECK (level > 0),
	PRIMARY KEY (player, status_id)
) STRICT;

CREATE TABLE player_skills (
	player TEXT NOT NULL REFERENCES players (uuid),
	skill_id TEXT NOT NULL,
	PRIMARY KEY (player, skill_id)
) STRICT;

CREATE TABLE money_log (
	id INTEGER PRIMARY KEY,
	player TEXT NOT NULL REFERENCES players (uuid),
	amount INTEGER NOT NULL,
	balance_after INTEGER NOT NULL,
	reason TEXT NOT NULL,
	created_at INTEGER NOT NULL
) STRICT;

CREATE INDEX money_log_player ON money_log (player, id);
