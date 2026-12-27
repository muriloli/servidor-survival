package dev.servidorsurvival.network;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;

public final class ModPayloads {
	/** Aumentar sempre que uma mensagem mudar de formato, for criada ou for removida. */
	public static final int PROTOCOL_VERSION = 1;

	private ModPayloads() {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundConfiguration().register(HelloPayload.TYPE, HelloPayload.CODEC);
		PayloadTypeRegistry.serverboundConfiguration().register(HelloReplyPayload.TYPE, HelloReplyPayload.CODEC);

		PayloadTypeRegistry.serverboundPlay().register(ProfileRequestPayload.TYPE, ProfileRequestPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(ProfilePayload.TYPE, ProfilePayload.CODEC);
	}
}
