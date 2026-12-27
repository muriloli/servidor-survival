package dev.servidorsurvival.network;

import dev.servidorsurvival.Refusal;
import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.database.SqlWork;
import java.time.Duration;
import java.util.concurrent.CompletionException;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

/** Caminho comum de todo pedido: limite por jogador, transação no banco e resposta na thread do servidor. */
public final class Requests {
	private static final RequestLimiter LIMITER = new RequestLimiter(15, Duration.ofSeconds(1));

	private Requests() {
	}

	public static void register() {
		ServerPlayConnectionEvents.DISCONNECT.register((listener, server) -> LIMITER.forget(listener.player.getUUID()));
	}

	public static <T extends CustomPacketPayload> void on(CustomPacketPayload.Type<T> type, BiConsumer<ServerPlayer, T> handler) {
		ServerPlayNetworking.registerGlobalReceiver(type, (payload, context) -> {
			if (LIMITER.tryAcquire(context.player().getUUID())) {
				handler.accept(context.player(), payload);
			}
		});
	}

	/** {@code onSuccess} roda na thread do servidor, mesmo que o jogador já tenha saído. */
	public static <T> void execute(ServerPlayer player, SqlWork<T> work, Consumer<T> onSuccess) {
		execute(player, work, onSuccess, () -> {
		});
	}

	/** {@code onFailure} desfaz o que já saiu do inventário quando a transação não foi gravada. */
	public static <T> void execute(ServerPlayer player, SqlWork<T> work, Consumer<T> onSuccess, Runnable onFailure) {
		ServidorSurvival.database().transaction(work).whenCompleteAsync((result, error) -> {
			if (error == null) {
				onSuccess.accept(result);
				return;
			}

			onFailure.run();
			Throwable cause = error instanceof CompletionException ? error.getCause() : error;

			if (cause instanceof Refusal refusal) {
				refuse(player, refusal);
			} else {
				ServidorSurvival.LOGGER.error("Falha em um pedido de {}", player.getGameProfile().name(), cause);
				notify(player, false, Component.translatable("servidorsurvival.refusal.internal"));
			}
		}, player.level().getServer());
	}

	public static void refuse(ServerPlayer player, Refusal refusal) {
		notify(player, false, refusal.toComponent());
	}

	public static void succeed(ServerPlayer player, String key, Object... arguments) {
		notify(player, true, Component.translatable("servidorsurvival.notice." + key, arguments));
	}

	public static void send(ServerPlayer player, CustomPacketPayload payload) {
		if (!player.hasDisconnected()) {
			ServerPlayNetworking.send(player, payload);
		}
	}

	private static void notify(ServerPlayer player, boolean success, Component message) {
		send(player, new ServerPayloads.Notice(success, message));
	}
}
