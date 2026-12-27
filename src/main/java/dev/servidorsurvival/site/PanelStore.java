package dev.servidorsurvival.site;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Consultas que só o painel usa. */
final class PanelStore {
	record AveragePrice(String itemId, double average, int sold) {
	}

	record Entry(long amount, String reason, long at) {
	}

	@FunctionalInterface
	private interface Row<T> {
		T read(ResultSet result) throws SQLException;
	}

	private PanelStore() {
	}

	static List<Panel.PlayerRank> topPlayers(Connection connection, int limit) throws SQLException {
		return list(connection, """
				SELECT p.name, c.tag, p.level FROM players p
				LEFT JOIN clan_members m ON m.player = p.uuid LEFT JOIN clans c ON c.id = m.clan_id
				ORDER BY p.season_xp DESC, p.name LIMIT ?
				""", result -> new Panel.PlayerRank(result.getString(1), result.getString(2), result.getInt(3)), limit);
	}

	/** Posição de quem tem {@code seasonXp}. Empates dividem a mesma posição. */
	static int rank(Connection connection, long seasonXp) throws SQLException {
		return list(connection, "SELECT COUNT(*) + 1 FROM players WHERE season_xp > ?", result -> result.getInt(1), seasonXp).getFirst();
	}

	/** As quests de clã ficam de fora, porque contam para o grupo. */
	static List<Panel.QuestRank> topQuesters(Connection connection, Instant since, int limit) throws SQLException {
		return list(connection, """
				SELECT p.name, COUNT(*) FROM quest_progress q JOIN players p ON p.uuid = q.owner
				WHERE q.completed_at >= ? GROUP BY p.uuid ORDER BY COUNT(*) DESC, p.name LIMIT ?
				""", result -> new Panel.QuestRank(result.getString(1), result.getInt(2)), since.toEpochMilli(), limit);
	}

	static List<Panel.ClanRank> topClans(Connection connection, int limit) throws SQLException {
		return list(connection, """
				SELECT c.tag, c.name, COUNT(*), c.heart_level, SUM(p.season_xp) FROM clans c
				JOIN clan_members m ON m.clan_id = c.id JOIN players p ON p.uuid = m.player
				GROUP BY c.id ORDER BY SUM(p.season_xp) DESC, c.name LIMIT ?
				""", result -> new Panel.ClanRank(result.getString(1), result.getString(2), result.getInt(3), result.getInt(4), result.getLong(5)), limit);
	}

	/** Preço médio de uma unidade nas vendas concluídas. Trocas não entram. */
	static List<AveragePrice> averagePrices(Connection connection, Instant since, int limit) throws SQLException {
		return list(connection, """
				SELECT item_id, SUM(price) * 1.0 / SUM(item_count), SUM(item_count) FROM market_listings
				WHERE status = 'SOLD' AND price IS NOT NULL AND closed_at >= ?
				GROUP BY item_id ORDER BY SUM(item_count) DESC, item_id LIMIT ?
				""", result -> new AveragePrice(result.getString(1), result.getDouble(2), result.getInt(3)), since.toEpochMilli(), limit);
	}

	static List<Entry> statement(Connection connection, UUID player, int limit) throws SQLException {
		return list(connection, "SELECT amount, reason, created_at FROM money_log WHERE player = ? ORDER BY id DESC LIMIT ?",
				result -> new Entry(result.getLong(1), result.getString(2), result.getLong(3)), player.toString(), limit);
	}

	private static <T> List<T> list(Connection connection, String sql, Row<T> row, Object... values) throws SQLException {
		List<T> rows = new ArrayList<>();

		try (PreparedStatement statement = connection.prepareStatement(sql)) {
			for (int i = 0; i < values.length; i++) {
				statement.setObject(i + 1, values[i]);
			}

			try (ResultSet result = statement.executeQuery()) {
				while (result.next()) {
					rows.add(row.read(result));
				}
			}
		}

		return rows;
	}
}
