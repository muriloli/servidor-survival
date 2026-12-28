package dev.servidorsurvival.config;

import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/** {@code requires} são os caminhos até a habilidade: basta ter uma delas. {@code drawback} descreve o que ela tira. */
public record SkillNode(String id, String branch, String name, String description, @Nullable String drawback, int cost, int level, List<String> requires, List<Effect> effects, List<String> excludes) {
	public SkillNode(String id, String branch, String name, String description, @Nullable String drawback, int cost, int level, List<String> requires, List<Effect> effects) {
		this(id, branch, name, description, drawback, cost, level, requires, effects, List.of());
	}

	public SkillNode {
		Checks.require(cost > 0 && level > 0, "Habilidade " + id + ": cost e level devem ser maiores que zero");
		requires = Checks.copy(requires);
		effects = Checks.copy(effects);
		excludes = Checks.copy(excludes);
	}

	/** Quem escolheu uma habilidade de {@code excludes} não pode aprender esta. */
	public boolean blocked(Set<String> owned) {
		return excludes.stream().anyMatch(owned::contains);
	}

	public boolean reachable(Set<String> owned) {
		return requires.isEmpty() || requires.stream().anyMatch(owned::contains);
	}
}
