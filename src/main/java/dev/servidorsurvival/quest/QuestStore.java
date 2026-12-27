package dev.servidorsurvival.quest;

import dev.servidorsurvival.clan.Clan;
import dev.servidorsurvival.clan.ClanStore;
import dev.servidorsurvival.config.Effect;
import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.config.QuestDefinition;
import dev.servidorsurvival.economy.Wallet;
import dev.servidorsurvival.player.PlayerProfile;
import dev.servidorsurvival.player.PlayerRepository;
import dev.servidorsurvival.progress.Xp;
import dev.servidorsurvival.progress.XpGain;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Progresso e recompensa das quests. Cada método roda dentro de uma transação do chamador. */
public final class QuestStore {
	/** {@code gains} só vem preenchido quando este avanço concluiu a quest. */
	public record Advance(QuestState state, List<XpGain> gains) {
	}

	private QuestStore() {
	}

	/** Quests que o jogador pode ver agora: as sorteadas do nível dele e a próxima da história. */
	public static List<QuestState> available(Connection connection, GameConfig config, UUID player, Instant now, ZoneId zone) throws SQLException {
		PlayerProfile profile = PlayerRepository.get(connection, player);
		Long clanId = ClanStore.of(connection, player).map(Clan::id).orElse(null);
		List<QuestState> states = new ArrayList<>();
		Optional<QuestState> story = story(connection, config, player);

		if (story.isPresent() && profile.level() >= story.get().offer().quest().level()) {
			states.add(story.get());
		}

		for (QuestOffer offer : QuestRotation.offers(config.quests(), now.atZone(zone).toLocalDate(), player, clanId)) {
			if (profile.level() >= offer.quest().level()) {
				states.add(state(connection, offer));
			}
		}

		return states;
	}

	/** Soma progresso e, ao completar, entrega a recompensa na mesma transação. Repetir depois de completa não faz nada. */
	public static Advance advance(Connection connection, GameConfig config, QuestOffer offer, UUID player, int amount, Instant now) throws SQLException {
		QuestState before = state(connection, offer);

		if (before.completed() || amount <= 0) {
			return new Advance(before, List.of());
		}

		QuestDefinition quest = offer.quest();
		int progress = Math.min(quest.count(), before.progress() + amount);
		boolean completed = progress >= quest.count();

		try (PreparedStatement statement = connection.prepareStatement("""
				INSERT INTO quest_progress (owner, quest_id, period, progress, completed_at) VALUES (?, ?, ?, ?, ?)
				ON CONFLICT (owner, quest_id, period) DO UPDATE SET progress = excluded.progress, completed_at = excluded.completed_at
				""")) {
			bindKey(statement, offer);
			statement.setInt(4, progress);
			statement.setObject(5, completed ? now.toEpochMilli() : null);
			statement.executeUpdate();
		}

		if (quest.kind() == QuestDefinition.Kind.CLAN) {
			addContributor(connection, offer, player);
		}

		QuestState after = new QuestState(offer, progress, completed);
		return new Advance(after, completed ? reward(connection, config, offer, player, now) : List.of());
	}

	private static List<XpGain> reward(Connection connection, GameConfig config, QuestOffer offer, UUID player, Instant now) throws SQLException {
		QuestDefinition quest = offer.quest();

		if (quest.kind() != QuestDefinition.Kind.CLAN) {
			pay(connection, config, quest, player, now);
			return Xp.award(connection, config, player, quest.xp(), now);
		}

		List<XpGain> gains = new ArrayList<>();

		for (UUID contributor : contributors(connection, offer)) {
			pay(connection, config, quest, contributor, now);
			gains.add(Xp.grant(connection, config, contributor, quest.xp()));
		}

		return gains;
	}

	private static void pay(Connection connection, GameConfig config, QuestDefinition quest, UUID player, Instant now) throws SQLException {
		double bonus = PlayerRepository.get(connection, player).perk(config, Effect.PERK_QUEST_MONEY);
		Wallet.credit(connection, player, Math.round(quest.money() * (1 + bonus / 100)), "quest:" + quest.id(), now);

		try (PreparedStatement statement = connection.prepareStatement("UPDATE players SET last_quest_at = ? WHERE uuid = ?")) {
			statement.setLong(1, now.toEpochMilli());
			statement.setString(2, player.toString());
			statement.executeUpdate();
		}
	}

	private static Optional<QuestState> story(Connection connection, GameConfig config, UUID player) throws SQLException {
		for (QuestDefinition quest : config.quests().ofKind(QuestDefinition.Kind.STORY)) {
			QuestState state = state(connection, new QuestOffer(quest, QuestRotation.STORY_PERIOD, player.toString()));

			if (!state.completed()) {
				return Optional.of(state);
			}
		}

		return Optional.empty();
	}

	private static QuestState state(Connection connection, QuestOffer offer) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"SELECT progress, completed_at FROM quest_progress WHERE owner = ? AND quest_id = ? AND period = ?")) {
			bindKey(statement, offer);

			try (ResultSet result = statement.executeQuery()) {
				return result.next()
						? new QuestState(offer, result.getInt(1), result.getObject(2) != null)
						: new QuestState(offer, 0, false);
			}
		}
	}

	private static void addContributor(Connection connection, QuestOffer offer, UUID player) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"INSERT OR IGNORE INTO quest_contributors (owner, quest_id, period, player) VALUES (?, ?, ?, ?)")) {
			bindKey(statement, offer);
			statement.setString(4, player.toString());
			statement.executeUpdate();
		}
	}

	private static List<UUID> contributors(Connection connection, QuestOffer offer) throws SQLException {
		List<UUID> players = new ArrayList<>();

		try (PreparedStatement statement = connection.prepareStatement(
				"SELECT player FROM quest_contributors WHERE owner = ? AND quest_id = ? AND period = ?")) {
			bindKey(statement, offer);

			try (ResultSet result = statement.executeQuery()) {
				while (result.next()) {
					players.add(UUID.fromString(result.getString(1)));
				}
			}
		}

		return players;
	}

	private static void bindKey(PreparedStatement statement, QuestOffer offer) throws SQLException {
		statement.setString(1, offer.owner());
		statement.setString(2, offer.quest().id());
		statement.setString(3, offer.period());
	}
}
