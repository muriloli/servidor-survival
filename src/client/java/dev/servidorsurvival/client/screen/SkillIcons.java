package dev.servidorsurvival.client.screen;

import dev.servidorsurvival.config.Effect;
import dev.servidorsurvival.config.SkillNode;
import java.util.Map;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Item que representa cada habilidade, escolhido pelo primeiro bônus dela. */
final class SkillIcons {
	private static final Map<String, Item> ICONS = Map.ofEntries(
			Map.entry("minecraft:attack_damage", Items.IRON_SWORD),
			Map.entry("minecraft:attack_speed", Items.GOLDEN_SWORD),
			Map.entry("minecraft:attack_knockback", Items.PISTON),
			Map.entry("minecraft:knockback_resistance", Items.ANVIL),
			Map.entry("minecraft:entity_interaction_range", Items.TRIDENT),
			Map.entry("minecraft:block_interaction_range", Items.SCAFFOLDING),
			Map.entry("minecraft:block_break_speed", Items.IRON_PICKAXE),
			Map.entry("minecraft:submerged_mining_speed", Items.PRISMARINE_CRYSTALS),
			Map.entry("minecraft:oxygen_bonus", Items.TURTLE_HELMET),
			Map.entry("minecraft:armor", Items.IRON_CHESTPLATE),
			Map.entry("minecraft:armor_toughness", Items.DIAMOND_CHESTPLATE),
			Map.entry("minecraft:max_health", Items.GOLDEN_APPLE),
			Map.entry("minecraft:burning_time", Items.MAGMA_CREAM),
			Map.entry("minecraft:safe_fall_distance", Items.FEATHER),
			Map.entry("minecraft:sneaking_speed", Items.LEATHER_BOOTS),
			Map.entry("minecraft:movement_speed", Items.SUGAR),
			Map.entry("minecraft:sweeping_damage_ratio", Items.DIAMOND_AXE),
			Map.entry("minecraft:step_height", Items.OAK_STAIRS),
			Map.entry("minecraft:water_movement_efficiency", Items.HEART_OF_THE_SEA),
			Map.entry("minecraft:movement_efficiency", Items.SOUL_SAND),
			Map.entry("minecraft:explosion_knockback_resistance", Items.TNT),
			Map.entry("minecraft:luck", Items.RABBIT_FOOT),
			Map.entry("ranged_weapon:damage", Items.BOW),
			Map.entry("ranged_weapon:haste", Items.SPECTRAL_ARROW),
			Map.entry("spell_power:arcane", Items.AMETHYST_SHARD),
			Map.entry("spell_power:fire", Items.BLAZE_POWDER),
			Map.entry("spell_power:frost", Items.SNOWBALL),
			Map.entry("spell_power:healing", Items.GLISTERING_MELON_SLICE),
			Map.entry("spell_power:haste", Items.CLOCK),
			Map.entry(Effect.PERK_HEALING_AURA, Items.TOTEM_OF_UNDYING),
			Map.entry("spell:servidorsurvival:smite", Items.GOLDEN_SWORD),
			Map.entry("spell:servidorsurvival:julgamento", Items.NETHERITE_SWORD),
			Map.entry("spell:servidorsurvival:pulso_sagrado", Items.BEACON),
			Map.entry("spell:servidorsurvival:santuario", Items.BELL),
			Map.entry(Effect.PERK_MARKET_FEE, Items.EMERALD),
			Map.entry(Effect.PERK_MARKET_LISTINGS, Items.CHEST),
			Map.entry(Effect.PERK_LISTING_HOURS, Items.BARREL),
			Map.entry(Effect.PERK_CONTRACT_FEE, Items.PAPER),
			Map.entry(Effect.PERK_QUEST_MONEY, Items.GOLD_INGOT));

	private SkillIcons() {
	}

	static ItemStack of(SkillNode node) {
		return new ItemStack(node.effects().stream().findFirst()
				.map(effect -> ICONS.get(effect.attribute() == null ? effect.perk() : effect.attribute())).orElse(Items.NETHER_STAR));
	}
}
