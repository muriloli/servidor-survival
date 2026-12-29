package dev.servidorsurvival.client;

import dev.servidorsurvival.config.ForgeRules;
import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.forge.ForgeData;
import dev.servidorsurvival.forge.ForgeItems;
import dev.servidorsurvival.forge.ForgeTier;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** Mostra nos itens o que a Forja fez na arma e para que serve cada núcleo. */
final class ForgeTooltip {
	private ForgeTooltip() {
	}

	static void register() {
		ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> {
			GameConfig config = ClientState.config();

			if (config != null && !lines.isEmpty()) {
				describe(config.forge(), stack, lines);
			}
		});
	}

	private static void describe(ForgeRules rules, ItemStack stack, List<Component> lines) {
		ForgeItems.tierOfCore(stack).ifPresent(tier -> {
			lines.set(0, lines.getFirst().copy().withColor(tier.textColor()));
			lines.add(1, Component.translatable("servidorsurvival.forge.core_use", tier.displayName()).withStyle(ChatFormatting.GRAY));
			lines.add(2, Component.translatable("servidorsurvival.forge.core_source", rules.level(tier).source()).withStyle(ChatFormatting.GRAY));
		});

		ForgeData data = ForgeItems.data(stack);

		if (data.level() == 0) {
			return;
		}

		ForgeTier tier = ForgeTier.ofLevel(data.level());
		List<Component> added = new ArrayList<>();
		added.add(tier.displayName());

		for (int i = 0; i < data.level(); i++) {
			int color = ForgeTier.ofLevel(i + 1).textColor();
			rules.power(data.powers().get(i)).ifPresent(power -> added.add(Component.literal(power.name()).withColor(color)
					.append(Component.literal(": " + power.description()).withStyle(ChatFormatting.GRAY))));
		}

		lines.set(0, lines.getFirst().copy().withColor(tier.textColor()));
		lines.addAll(1, added);
	}
}
