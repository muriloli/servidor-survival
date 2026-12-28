package dev.servidorsurvival.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.client.screen.HotbarHider;
import dev.servidorsurvival.client.screen.ProfileHud;
import dev.servidorsurvival.client.screen.ProfileScreen;
import dev.servidorsurvival.config.ClientSettings;
import dev.servidorsurvival.config.ConfigFiles;
import dev.servidorsurvival.network.HelloPayload;
import dev.servidorsurvival.network.HelloReplyPayload;
import dev.servidorsurvival.network.ModPayloads;
import java.io.IOException;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;

public final class ServidorSurvivalClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		ClientConfigurationNetworking.registerGlobalReceiver(HelloPayload.TYPE,
				(payload, context) -> context.responseSender().sendPacket(new HelloReplyPayload(ModPayloads.PROTOCOL_VERSION)));
		ClientState.register();
		ProfileHud.register();
		HotbarHider.register(settings().hotbarSeconds());

		KeyMapping open = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.servidorsurvival.open", InputConstants.KEY_G,
				KeyMapping.Category.register(ServidorSurvival.id("main"))));
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (open.consumeClick()) {
				if (client.player != null && client.gui.screen() == null) {
					client.gui.setScreen(new ProfileScreen());
				}
			}
		});
	}

	private static ClientSettings settings() {
		try {
			return ConfigFiles.loadClient(FabricLoader.getInstance().getConfigDir().resolve(ServidorSurvival.MOD_ID));
		} catch (IOException e) {
			ServidorSurvival.LOGGER.error("Preferências do jogador não puderam ser lidas, usando o padrão", e);
			return ClientSettings.DEFAULT;
		}
	}
}
