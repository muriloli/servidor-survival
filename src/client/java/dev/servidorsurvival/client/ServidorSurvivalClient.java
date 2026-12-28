package dev.servidorsurvival.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.client.aura.ForgeStage;
import dev.servidorsurvival.client.aura.HandAuras;
import dev.servidorsurvival.client.screen.ProfileHud;
import dev.servidorsurvival.client.screen.ProfileScreen;
import dev.servidorsurvival.network.HelloPayload;
import dev.servidorsurvival.network.HelloReplyPayload;
import dev.servidorsurvival.network.ModPayloads;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationNetworking;
import net.minecraft.client.KeyMapping;

public final class ServidorSurvivalClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		ClientConfigurationNetworking.registerGlobalReceiver(HelloPayload.TYPE,
				(payload, context) -> context.responseSender().sendPacket(new HelloReplyPayload(ModPayloads.PROTOCOL_VERSION)));
		ClientState.register();
		ProfileHud.register();
		HandAuras.register();
		ForgeStage.register();
		ForgeTooltip.register();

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
