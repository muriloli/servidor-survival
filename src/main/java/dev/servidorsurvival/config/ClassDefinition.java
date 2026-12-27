package dev.servidorsurvival.config;

import java.util.List;

public record ClassDefinition(String id, String name, String description, String icon, List<Effect> effects, List<ItemGrant> startingItems) {
	public record ItemGrant(String item, int count) {
	}

	public ClassDefinition {
		effects = Checks.copy(effects);
		startingItems = Checks.copy(startingItems);
	}
}
