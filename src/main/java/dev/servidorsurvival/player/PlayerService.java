package dev.servidorsurvival.player;

import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.network.ProfilePayload;
import dev.servidorsurvival.network.ProfileRequestPayload;
import dev.servidorsurvival.network.RequestLimiter;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

public final class PlayerService {
	private static final RequestLimiter PROFILE_LIMITER = new RequestLimiter(5, Duration.ofSeconds(1));

	private PlayerService() {
	}

	public static void register() {
		ServerPlayConnectionEvents.JOIN.register((listener, sender, server) -> recordJoin(listener.player));
		ServerPlayConnectionEvents.DISCONNECT.register((listener, server) -> PROFILE_LIMITER.forget(listener.player.getUUID()));
		ServerPlayNetworking.registerGlobalReceiver(ProfileRequestPayload.TYPE, PlayerService::sendProfile);
	}

	private static void recordJoin(ServerPlayer player) {
		UUID uuid = player.getUUID();
		String name = player.getGameProfile().name();

		ServidorSurvival.database().transaction(connection -> {
			PlayerRepository.recordJoin(connection, uuid, name, ServidorSurvival.config().economy().startingBalance(), Instant.now());
			return null;
		}).exceptionally(error -> {
			ServidorSurvival.LOGGER.error("Falha ao registrar a entrada de {}", name, error);
			return null;
		});
	}

	private static void sendProfile(ProfileRequestPayload request, ServerPlayNetworking.Context context) {
		ServerPlayer player = context.player();
		UUID uuid = player.getUUID();

		if (!PROFILE_LIMITER.tryAcquire(uuid)) {
			return;
		}

		ServidorSurvival.database()
				.transaction(connection -> PlayerRepository.find(connection, uuid).orElseThrow())
				.whenCompleteAsync((profile, error) -> {
					if (error != null) {
						ServidorSurvival.LOGGER.error("Falha ao ler o perfil de {}", uuid, error);
					} else if (!player.hasDisconnected()) {
						ServerPlayNetworking.send(player, new ProfilePayload(profile.balance()));
					}
				}, context.server());
	}
}
