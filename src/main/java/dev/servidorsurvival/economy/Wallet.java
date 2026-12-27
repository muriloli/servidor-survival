package dev.servidorsurvival.economy;

import dev.servidorsurvival.Refusal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.UUID;

/** Único lugar que muda saldo. Toda mudança deixa uma linha em {@code money_log}. */
public final class Wallet {
	private Wallet() {
	}

	public static void credit(Connection connection, UUID player, long amount, String reason, Instant now) throws SQLException {
		if (amount < 0) {
			throw new IllegalArgumentException("Crédito negativo: " + amount);
		}

		change(connection, player, amount, reason, now);
	}

	public static void debit(Connection connection, UUID player, long amount, String reason, Instant now) throws SQLException {
		if (amount < 0) {
			throw new IllegalArgumentException("Débito negativo: " + amount);
		}

		change(connection, player, -amount, reason, now);
	}

	private static void change(Connection connection, UUID player, long delta, String reason, Instant now) throws SQLException {
		if (delta == 0) {
			return;
		}

		long balance = Math.addExact(balance(connection, player), delta);

		if (balance < 0) {
			throw new Refusal("insufficient_funds");
		}

		try (PreparedStatement statement = connection.prepareStatement("UPDATE players SET balance = ? WHERE uuid = ?")) {
			statement.setLong(1, balance);
			statement.setString(2, player.toString());
			statement.executeUpdate();
		}

		try (PreparedStatement statement = connection.prepareStatement(
				"INSERT INTO money_log (player, amount, balance_after, reason, created_at) VALUES (?, ?, ?, ?, ?)")) {
			statement.setString(1, player.toString());
			statement.setLong(2, delta);
			statement.setLong(3, balance);
			statement.setString(4, reason);
			statement.setLong(5, now.toEpochMilli());
			statement.executeUpdate();
		}
	}

	private static long balance(Connection connection, UUID player) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement("SELECT balance FROM players WHERE uuid = ?")) {
			statement.setString(1, player.toString());

			try (ResultSet result = statement.executeQuery()) {
				if (!result.next()) {
					throw new SQLException("Jogador sem cadastro: " + player);
				}

				return result.getLong(1);
			}
		}
	}
}
