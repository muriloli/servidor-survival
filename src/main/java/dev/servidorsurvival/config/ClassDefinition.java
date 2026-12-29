package dev.servidorsurvival.config;

import java.util.List;
import java.util.Optional;

public record ClassDefinition(String id, String name, String description, String icon, List<Effect> effects, List<ItemGrant> startingItems,
		List<StartingWeapon> startingWeapons) {
	public record ItemGrant(String item, int count) {
	}

	/** O jogador leva só uma, com a munição dela. */
	public record StartingWeapon(String item, ItemGrant ammo) {
	}

	public ClassDefinition {
		effects = Checks.copy(effects);
		startingItems = Checks.copy(startingItems);
		startingWeapons = Checks.copy(startingWeapons);
		Checks.require(startingWeapons.stream().allMatch(weapon -> weapon.item() != null && weapon.ammo() != null),
				"classes.json: " + id + " precisa de item e ammo em startingWeapons");
	}

	/** Vazio quando a classe não tem armas para escolher ou quando a pedida não é uma delas. */
	public Optional<StartingWeapon> startingWeapon(String item) {
		return startingWeapons.stream().filter(weapon -> weapon.item().equals(item)).findFirst();
	}
}
