package dev.servidorsurvival.progress;

import dev.servidorsurvival.Refusal;
import dev.servidorsurvival.config.ClassDefinition;
import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.config.Progression;
import dev.servidorsurvival.config.SkillNode;
import dev.servidorsurvival.config.StatusDefinition;
import dev.servidorsurvival.economy.Wallet;
import dev.servidorsurvival.player.PlayerProfile;
import dev.servidorsurvival.player.PlayerRepository;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Instant;
import java.util.UUID;

/** Status comprados com dinheiro, habilidades compradas com pontos e escolha de classe. */
public final class ProgressStore {
	private ProgressStore() {
	}

	public static void requireUnlock(GameConfig config, PlayerProfile profile, String feature) {
		int required = config.progression().unlockLevel(feature);

		if (profile.level() < required) {
			throw new Refusal("level_required", required);
		}
	}

	public static void buyStatus(Connection connection, GameConfig config, UUID player, String statusId, Instant now) throws SQLException {
		StatusDefinition status = config.status(statusId).orElseThrow(() -> new Refusal("unknown_option"));
		PlayerProfile profile = PlayerRepository.get(connection, player);
		int next = profile.statuses().getOrDefault(statusId, 0) + 1;

		if (next > status.maxLevel()) {
			throw new Refusal("status_maxed");
		}

		if (next > config.progression().maxStatusLevel(profile.level())) {
			throw new Refusal("status_tier_locked");
		}

		Wallet.debit(connection, player, status.cost(next), "status:" + statusId + ":" + next, now);

		try (PreparedStatement statement = connection.prepareStatement("""
				INSERT INTO player_statuses (player, status_id, level) VALUES (?, ?, ?)
				ON CONFLICT (player, status_id) DO UPDATE SET level = excluded.level
				""")) {
			statement.setString(1, player.toString());
			statement.setString(2, statusId);
			statement.setInt(3, next);
			statement.executeUpdate();
		}
	}

	public static void unlockSkill(Connection connection, GameConfig config, UUID player, String skillId) throws SQLException {
		SkillNode node = config.skill(skillId).orElseThrow(() -> new Refusal("unknown_option"));
		PlayerProfile profile = PlayerRepository.get(connection, player);
		String branchClass = config.branch(node).classId();

		if (profile.skills().contains(skillId)) {
			throw new Refusal("skill_owned");
		}

		if (branchClass != null && !branchClass.equals(profile.classId())) {
			throw new Refusal("skill_other_class");
		}

		if (profile.level() < node.level()) {
			throw new Refusal("level_required", node.level());
		}

		if (!node.reachable(profile.skills())) {
			throw new Refusal("skill_requires_previous");
		}

		if (node.blocked(profile.skills())) {
			throw new Refusal("skill_excluded");
		}

		if (profile.availablePoints(config) < node.cost()) {
			throw new Refusal("not_enough_points");
		}

		try (PreparedStatement statement = connection.prepareStatement("INSERT INTO player_skills (player, skill_id) VALUES (?, ?)")) {
			statement.setString(1, player.toString());
			statement.setString(2, skillId);
			statement.executeUpdate();
		}
	}

	public static void resetSkills(Connection connection, GameConfig config, UUID player, Instant now) throws SQLException {
		if (PlayerRepository.get(connection, player).skills().isEmpty()) {
			throw new Refusal("no_skills_to_reset");
		}

		Wallet.debit(connection, player, config.progression().skillResetCost(), "skill_reset", now);

		try (PreparedStatement statement = connection.prepareStatement("DELETE FROM player_skills WHERE player = ?")) {
			statement.setString(1, player.toString());
			statement.executeUpdate();
		}
	}

	public static ClassDefinition chooseClass(Connection connection, GameConfig config, UUID player, String classId) throws SQLException {
		ClassDefinition type = config.classById(classId).orElseThrow(() -> new Refusal("unknown_option"));
		PlayerProfile profile = PlayerRepository.get(connection, player);
		requireUnlock(config, profile, Progression.CLASS);

		if (!profile.classId().isEmpty()) {
			throw new Refusal("class_already_chosen");
		}

		try (PreparedStatement statement = connection.prepareStatement("UPDATE players SET class_id = ? WHERE uuid = ?")) {
			statement.setString(1, classId);
			statement.setString(2, player.toString());
			statement.executeUpdate();
		}

		return type;
	}
}
