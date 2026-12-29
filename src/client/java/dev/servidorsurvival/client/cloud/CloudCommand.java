package dev.servidorsurvival.client.cloud;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.network.chat.Component;

/** Comando só do cliente: mostra o céu de cada clima sem mudar o clima do servidor. */
final class CloudCommand {
	private CloudCommand() {
	}

	static void register(CommandDispatcher<FabricClientCommandSource> dispatcher) {
		LiteralArgumentBuilder<FabricClientCommandSource> command = ClientCommands.literal("nuvens");

		for (CloudWeather weather : CloudWeather.values()) {
			command.then(ClientCommands.literal(weather.command()).executes(context -> {
				VolumetricClouds.preview(weather);
				context.getSource().sendFeedback(Component.translatable("servidorsurvival.clouds.preview", Component.translatable(weather.translationKey())));
				return 1;
			}));
		}

		dispatcher.register(command.then(ClientCommands.literal("auto").executes(context -> {
			VolumetricClouds.preview(null);
			context.getSource().sendFeedback(Component.translatable("servidorsurvival.clouds.auto"));
			return 1;
		})));
	}
}
