package dev.servidorsurvival.client;

import dev.servidorsurvival.network.HelloPayload;
import dev.servidorsurvival.network.HelloReplyPayload;
import dev.servidorsurvival.network.ModPayloads;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationNetworking;

public final class ServidorSurvivalClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		ClientConfigurationNetworking.registerGlobalReceiver(HelloPayload.TYPE,
				(payload, context) -> context.responseSender().sendPacket(new HelloReplyPayload(ModPayloads.PROTOCOL_VERSION)));
		ClientProfile.register();
	}
}
