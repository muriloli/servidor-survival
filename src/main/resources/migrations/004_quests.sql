ALTER TABLE players ADD COLUMN last_quest_at INTEGER;

CREATE TABLE quest_progress (
	owner TEXT NOT NULL,
	quest_id TEXT NOT NULL,
	period TEXT NOT NULL,
	progress INTEGER NOT NULL CHECK (progress >= 0),
	completed_at INTEGER,
	PRIMARY KEY (owner, quest_id, period)
) STRICT;

CREATE TABLE quest_contributors (
	owner TEXT NOT NULL,
	quest_id TEXT NOT NULL,
	period TEXT NOT NULL,
	player TEXT NOT NULL REFERENCES players (uuid),
	PRIMARY KEY (owner, quest_id, period, player)
) STRICT;
