package dev.servidorsurvival.player;

import dev.servidorsurvival.economy.Wallet;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public final class PlayerRepository {
	private PlayerRepository() {
	}

	/** Cadastra na primeira entrada, com o dinheiro inicial, e só atualiza nome e data nas seguintes. */
	public static void recordJoin(Connection connection, UUID uuid, String name, long startingBalance, Instant now) throws SQLException {
		boolean known;

		try (PreparedStatement statement = connection.prepareStatement("UPDATE players SET name = ?, last_seen_at = ? WHERE uuid = ?")) {
			statement.setString(1, name);
			statement.setLong(2, now.toEpochMilli());
			statement.setString(3, uuid.toString());
			known = statement.executeUpdate() > 0;
		}

		if (known) {
			return;
		}

		try (PreparedStatement statement = connection.prepareStatement(
				"INSERT INTO players (uuid, name, created_at, last_seen_at) VALUES (?, ?, ?, ?)")) {
			statement.setString(1, uuid.toString());
			statement.setString(2, name);
			statement.setLong(3, now.toEpochMilli());
			statement.setLong(4, now.toEpochMilli());
			statement.executeUpdate();
		}

		Wallet.credit(connection, uuid, startingBalance, "starting_balance", now);
	}

	public static PlayerProfile get(Connection connection, UUID uuid) throws SQLException {
		return find(connection, uuid).orElseThrow(() -> new SQLException("Jogador sem cadastro: " + uuid));
	}

	public static Optional<PlayerProfile> find(Connection connection, UUID uuid) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"SELECT name, balance, level, season_xp, total_xp, class_id FROM players WHERE uuid = ?")) {
			statement.setString(1, uuid.toString());

			try (ResultSet result = statement.executeQuery()) {
				if (!result.next()) {
					return Optional.empty();
				}

				String classId = result.getString(6);
				return Optional.of(new PlayerProfile(uuid, result.getString(1), result.getLong(2), result.getInt(3), result.getLong(4), result.getLong(5),
						classId == null ? "" : classId, statuses(connection, uuid), skills(connection, uuid)));
			}
		}
	}

	public static Optional<UUID> findByName(Connection connection, String name) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"SELECT uuid FROM players WHERE name = ? COLLATE NOCASE ORDER BY last_seen_at DESC LIMIT 1")) {
			statement.setString(1, name);

			try (ResultSet result = statement.executeQuery()) {
				return result.next() ? Optional.of(UUID.fromString(result.getString(1))) : Optional.empty();
			}
		}
	}

	/** Diferencia maiúsculas, para o login do site nunca abrir a conta de um nome parecido. */
	public static Optional<UUID> findByExactName(Connection connection, String name) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement("SELECT uuid FROM players WHERE name = ? ORDER BY last_seen_at DESC LIMIT 1")) {
			statement.setString(1, name);

			try (ResultSet result = statement.executeQuery()) {
				return result.next() ? Optional.of(UUID.fromString(result.getString(1))) : Optional.empty();
			}
		}
	}

	private static Map<String, Integer> statuses(Connection connection, UUID uuid) throws SQLException {
		Map<String, Integer> statuses = new HashMap<>();

		try (PreparedStatement statement = connection.prepareStatement("SELECT status_id, level FROM player_statuses WHERE player = ?")) {
			statement.setString(1, uuid.toString());

			try (ResultSet result = statement.executeQuery()) {
				while (result.next()) {
					statuses.put(result.getString(1), result.getInt(2));
				}
			}
		}

		return statuses;
	}

	private static Set<String> skills(Connection connection, UUID uuid) throws SQLException {
		Set<String> skills = new HashSet<>();

		try (PreparedStatement statement = connection.prepareStatement("SELECT skill_id FROM player_skills WHERE player = ?")) {
			statement.setString(1, uuid.toString());

			try (ResultSet result = statement.executeQuery()) {
				while (result.next()) {
					skills.add(result.getString(1));
				}
			}
		}

		return skills;
	}
}
