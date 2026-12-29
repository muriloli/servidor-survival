package dev.servidorsurvival.quest;

import dev.servidorsurvival.config.QuestDefinition;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/** Nome traduzido do alvo de uma quest. */
public final class TargetNames {
	private TargetNames() {
	}

	public static Component of(QuestDefinition quest) {
		String target = quest.target();

		if (target.startsWith("#")) {
			return Component.translatableWithFallback("servidorsurvival.target." + target.substring(1).replace(':', '.'), target);
		}

		Identifier id = Identifier.parse(target);
		return switch (quest.objective()) {
			case KILL -> BuiltInRegistries.ENTITY_TYPE.getOptional(id).<Component>map(type -> type.getDescription()).orElse(Component.literal(target));
			case MINE -> BuiltInRegistries.BLOCK.getOptional(id).<Component>map(block -> block.getName()).orElse(Component.literal(target));
			case DELIVER -> BuiltInRegistries.ITEM.getOptional(id).map(item -> new ItemStack(item).getHoverName()).orElse(Component.literal(target));
			case DUNGEON -> Component.translatableWithFallback("servidorsurvival.target.dungeon." + target, target);
		};
	}
}
