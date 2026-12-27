package dev.servidorsurvival.season;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

public final class SeasonStore {
	private SeasonStore() {
	}

	public static Optional<Instant> startedAt(Connection connection) throws SQLException {
		try (Statement statement = connection.createStatement(); ResultSet result = statement.executeQuery("SELECT started_at FROM season")) {
			return result.next() ? Optional.of(Instant.ofEpochMilli(result.getLong(1))) : Optional.empty();
		}
	}

	public static void start(Connection connection, Instant startedAt) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"INSERT INTO season (id, started_at) VALUES (1, ?) ON CONFLICT (id) DO UPDATE SET started_at = excluded.started_at")) {
			statement.setLong(1, startedAt.toEpochMilli());
			statement.executeUpdate();
		}
	}

	/** Semana 1 até a temporada começar; depois, uma nova a cada 7 dias. */
	public static int week(Instant startedAt, Instant now) {
		return startedAt == null || now.isBefore(startedAt) ? 1 : (int) (Duration.between(startedAt, now).toDays() / 7) + 1;
	}
}
