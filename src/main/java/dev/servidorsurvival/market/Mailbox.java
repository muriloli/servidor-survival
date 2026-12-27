package dev.servidorsurvival.market;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Entregas pendentes. Todo item que muda de dono passa por aqui, então inventário cheio ou queda não perde nada. */
public final class Mailbox {
	private Mailbox() {
	}

	public static void add(Connection connection, UUID owner, StoredItem item, String reason, Instant now) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"INSERT INTO mailbox (owner, item_id, item_count, item_data, reason, created_at) VALUES (?, ?, ?, ?, ?, ?)")) {
			statement.setString(1, owner.toString());
			statement.setString(2, item.itemId());
			statement.setInt(3, item.count());
			statement.setBytes(4, item.data());
			statement.setString(5, reason);
			statement.setLong(6, now.toEpochMilli());
			statement.executeUpdate();
		}
	}

	public static int count(Connection connection, UUID owner) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement("SELECT COUNT(*) FROM mailbox WHERE owner = ?")) {
			statement.setString(1, owner.toString());

			try (ResultSet result = statement.executeQuery()) {
				return result.getInt(1);
			}
		}
	}

	/** Retira do banco os itens mais antigos. Quem chama deve entregá-los ou devolvê-los com {@link #add}. */
	public static List<StoredItem> take(Connection connection, UUID owner, int limit) throws SQLException {
		List<StoredItem> items = new ArrayList<>();

		try (PreparedStatement statement = connection.prepareStatement("""
				DELETE FROM mailbox WHERE id IN (SELECT id FROM mailbox WHERE owner = ? ORDER BY id LIMIT ?)
				RETURNING item_id, item_count, item_data
				""")) {
			statement.setString(1, owner.toString());
			statement.setInt(2, limit);

			try (ResultSet result = statement.executeQuery()) {
				while (result.next()) {
					items.add(new StoredItem(result.getString(1), result.getInt(2), result.getBytes(3)));
				}
			}
		}

		return items;
	}
}
