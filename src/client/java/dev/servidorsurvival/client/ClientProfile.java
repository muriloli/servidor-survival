package dev.servidorsurvival.client;

import dev.servidorsurvival.network.ProfilePayload;
import dev.servidorsurvival.network.ProfileRequestPayload;
import java.util.Optional;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

/** Última cópia do perfil recebida do servidor, para as telas exibirem. */
public final class ClientProfile {
	private static ProfilePayload latest;

	private ClientProfile() {
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(ProfilePayload.TYPE, (payload, context) -> latest = payload);
		ClientPlayConnectionEvents.DISCONNECT.register((listener, client) -> latest = null);
	}

	public static void request() {
		ClientPlayNetworking.send(new ProfileRequestPayload());
	}

	public static Optional<ProfilePayload> latest() {
		return Optional.ofNullable(latest);
	}
}
