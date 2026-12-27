package dev.servidorsurvival.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.client.screen.ProfileHud;
import dev.servidorsurvival.client.screen.ProfileScreen;
import dev.servidorsurvival.client.screen.SkillsScreen;
import dev.servidorsurvival.network.HelloPayload;
import dev.servidorsurvival.network.HelloReplyPayload;
import dev.servidorsurvival.network.ModPayloads;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationNetworking;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;

public final class ServidorSurvivalClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		ClientConfigurationNetworking.registerGlobalReceiver(HelloPayload.TYPE,
				(payload, context) -> context.responseSender().sendPacket(new HelloReplyPayload(ModPayloads.PROTOCOL_VERSION)));
		ClientState.register();
		ProfileHud.register();

		// Com o livro no inventário, aparece o botão da árvore acima da janela.
		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
			boolean creative = screen instanceof CreativeModeInventoryScreen;

			if (client.player == null || !creative && !(screen instanceof InventoryScreen)) {
				return;
			}

			ClassBooks.carried(client.player).ifPresent(book -> Screens.getWidgets(screen).add(Button
					.builder(Component.translatable("servidorsurvival.screen.tree." + book.key()), pressed -> client.gui.setScreen(new SkillsScreen(book)))
					.bounds(width / 2 - 60, Math.max(2, height / 2 - (creative ? 118 : 104)), 120, 18)
					.build()));
		});

		KeyMapping open = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.servidorsurvival.open", InputConstants.KEY_R,
				KeyMapping.Category.register(ServidorSurvival.id("main"))));
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (open.consumeClick()) {
				if (client.player != null && client.gui.screen() == null) {
					client.gui.setScreen(new ProfileScreen());
				}
			}
		});
	}
}
