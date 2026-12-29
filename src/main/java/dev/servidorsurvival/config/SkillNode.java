package dev.servidorsurvival.config;

import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/** {@code requires} são os caminhos até a habilidade: basta ter uma delas. {@code drawback} descreve o que ela tira. */
public record SkillNode(String id, String branch, String name, String description, @Nullable String drawback, int cost, int level, List<String> requires, List<Effect> effects) {
	public SkillNode {
		Checks.require(cost > 0 && level > 0, "Habilidade " + id + ": cost e level devem ser maiores que zero");
		requires = Checks.copy(requires);
		effects = Checks.copy(effects);
	}

	public boolean reachable(Set<String> owned) {
		return requires.isEmpty() || requires.stream().anyMatch(owned::contains);
	}
}
