package dev.servidorsurvival.progress;

import dev.servidorsurvival.clan.ClanStore;
import dev.servidorsurvival.config.GameConfig;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Único lugar que calcula e entrega XP. */
public final class Xp {
	private Xp() {
	}

	/** XP de quest individual: parte vai para os colegas de clã ativos, e quem fez fica com o resto. */
	public static List<XpGain> award(Connection connection, GameConfig config, UUID author, long amount, Instant now) throws SQLException {
		List<UUID> sharers = ClanStore.xpSharers(connection, author, config.clans(), now);
		long share = sharers.isEmpty() ? 0 : amount * config.clans().xpSharePercent() / 100 / sharers.size();
		List<XpGain> gains = new ArrayList<>();
		gains.add(grant(connection, config, author, amount - share * sharers.size()));

		if (share > 0) {
			for (UUID sharer : sharers) {
				gains.add(grant(connection, config, sharer, share));
			}
		}

		return gains;
	}

	/** Entrega sem dividir, para XP recebido do clã e quests coletivas. */
	public static XpGain grant(Connection connection, GameConfig config, UUID player, long amount) throws SQLException {
		if (amount < 0) {
			throw new IllegalArgumentException("XP negativo: " + amount);
		}

		int oldLevel;
		long seasonXp;

		try (PreparedStatement statement = connection.prepareStatement("""
				UPDATE players SET season_xp = season_xp + ?, total_xp = total_xp + ? WHERE uuid = ? RETURNING level, season_xp
				""")) {
			statement.setLong(1, amount);
			statement.setLong(2, amount);
			statement.setString(3, player.toString());

			try (ResultSet result = statement.executeQuery()) {
				if (!result.next()) {
					throw new SQLException("Jogador sem cadastro: " + player);
				}

				oldLevel = result.getInt(1);
				seasonXp = result.getLong(2);
			}
		}

		// Nunca rebaixa, mesmo que a curva fique mais cara no arquivo de configuração.
		int newLevel = Math.max(oldLevel, config.progression().levelFor(seasonXp));

		if (newLevel > oldLevel) {
			try (PreparedStatement statement = connection.prepareStatement("UPDATE players SET level = ? WHERE uuid = ?")) {
				statement.setInt(1, newLevel);
				statement.setString(2, player.toString());
				statement.executeUpdate();
			}
		}

		return new XpGain(player, amount, oldLevel, newLevel);
	}
}
