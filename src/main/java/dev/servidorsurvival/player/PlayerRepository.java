package dev.servidorsurvival.player;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public final class PlayerRepository {
	private PlayerRepository() {
	}

	public static void recordJoin(Connection connection, UUID uuid, String name, Instant now) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement("""
				INSERT INTO players (uuid, name, created_at, last_seen_at) VALUES (?, ?, ?, ?)
				ON CONFLICT (uuid) DO UPDATE SET name = excluded.name, last_seen_at = excluded.last_seen_at
				""")) {
			statement.setString(1, uuid.toString());
			statement.setString(2, name);
			statement.setLong(3, now.toEpochMilli());
			statement.setLong(4, now.toEpochMilli());
			statement.executeUpdate();
		}
	}

	public static Optional<PlayerProfile> find(Connection connection, UUID uuid) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement("SELECT name, balance FROM players WHERE uuid = ?")) {
			statement.setString(1, uuid.toString());

			try (ResultSet result = statement.executeQuery()) {
				return result.next()
						? Optional.of(new PlayerProfile(uuid, result.getString("name"), result.getLong("balance")))
						: Optional.empty();
			}
		}
	}
}
