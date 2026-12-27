package dev.servidorsurvival.config;

import java.util.List;

public record SkillNode(String id, String branch, String name, String description, int cost, int level, List<String> requires, List<Effect> effects) {
	public SkillNode {
		Checks.require(cost > 0 && level > 0, "Habilidade " + id + ": cost e level devem ser maiores que zero");
		requires = Checks.copy(requires);
		effects = Checks.copy(effects);
	}
}
