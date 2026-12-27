package dev.servidorsurvival.player;

import dev.servidorsurvival.config.Effect;
import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.config.SkillNode;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/** {@code classId} fica vazio até o jogador escolher uma classe. */
public record PlayerProfile(UUID uuid, String name, long balance, int level, long seasonXp, long totalXp, String classId,
		Map<String, Integer> statuses, Set<String> skills) {
	public PlayerProfile {
		statuses = Map.copyOf(statuses);
		skills = Set.copyOf(skills);
	}

	public int availablePoints(GameConfig config) {
		int spent = skills.stream().flatMap(id -> config.skill(id).stream()).mapToInt(SkillNode::cost).sum();
		return Math.max(0, config.progression().skillPoints(level) - spent);
	}

	public double perk(GameConfig config, String perk) {
		return effects(config).filter(effect -> perk.equals(effect.perk())).mapToDouble(Effect::amount).sum();
	}

	private Stream<Effect> effects(GameConfig config) {
		return Stream.concat(
				skills.stream().flatMap(id -> config.skill(id).stream()).flatMap(node -> node.effects().stream()),
				config.classById(classId).stream().flatMap(type -> type.effects().stream()));
	}
}
