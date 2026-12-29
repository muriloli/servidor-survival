package dev.servidorsurvival.compat;

import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.storage.loot.LootTable;

/** O Warden existe desde a semana 1, então não solta os itens de fim de jogo do Arsenal e do Armory. */
public final class WardenLoot {
	private static final TagKey<Item> WEAPONS = endgame("weapons");
	private static final TagKey<Item> ARMORS = endgame("armors");

	private WardenLoot() {
	}

	public static void register() {
		ResourceKey<LootTable> warden = EntityTypes.WARDEN.getDefaultLootTable().orElseThrow();
		LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> {
			if (table.is(warden)) {
				drops.removeIf(stack -> stack.is(WEAPONS) || stack.is(ARMORS));
			}
		});
	}

	private static TagKey<Item> endgame(String kind) {
		return TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("rpg_series", "loot_tier/tier_5_" + kind));
	}
}
