package dev.servidorsurvival.client;

import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.client.screen.ModScreen;
import dev.servidorsurvival.config.ConfigFiles;
import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.network.ClientPayloads;
import dev.servidorsurvival.network.ServerPayloads;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.jspecify.annotations.Nullable;

/** Última cópia do que o servidor enviou, só para as telas exibirem. Tudo é esquecido ao sair. */
public final class ClientState {
	private static @Nullable GameConfig config;
	private static ServerPayloads.@Nullable Season season;
	private static ServerPayloads.@Nullable Profile profile;
	private static ServerPayloads.@Nullable MarketPage market;
	private static ServerPayloads.@Nullable Quests quests;
	private static ServerPayloads.@Nullable ClanInfo clan;
	private static ServerPayloads.@Nullable ContractPage contracts;
	private static ServerPayloads.@Nullable MapInfo map;
	private static ServerPayloads.@Nullable Notice notice;

	private ClientState() {
	}

	static void register() {
		receive(ServerPayloads.Config.TYPE, payload -> {
			try {
				config = ConfigFiles.fromJson(payload.json());
			} catch (RuntimeException e) {
				ServidorSurvival.LOGGER.error("Configuração enviada pelo servidor não pôde ser lida", e);
			}
		});
		receive(ServerPayloads.Season.TYPE, payload -> season = payload);
		receive(ServerPayloads.Profile.TYPE, payload -> profile = payload);
		receive(ServerPayloads.MarketPage.TYPE, payload -> market = payload);
		receive(ServerPayloads.Quests.TYPE, payload -> quests = payload);
		receive(ServerPayloads.ClanInfo.TYPE, payload -> clan = payload);
		receive(ServerPayloads.ContractPage.TYPE, payload -> contracts = payload);
		receive(ServerPayloads.MapInfo.TYPE, payload -> map = payload);
		ClientPlayNetworking.registerGlobalReceiver(ServerPayloads.Notice.TYPE, (payload, context) -> {
			notice = payload;

			if (context.client().gui.screen() instanceof ModScreen screen) {
				screen.showNotice(payload);
			} else {
				context.player().sendSystemMessage(payload.message());
			}
		});
		ClientPlayConnectionEvents.DISCONNECT.register((listener, client) -> {
			config = null;
			season = null;
			profile = null;
			market = null;
			quests = null;
			clan = null;
			contracts = null;
			map = null;
			notice = null;
		});
	}

	public static void request(ClientPayloads.Simple request) {
		send(new ClientPayloads.SimpleRequest(request));
	}

	public static void send(CustomPacketPayload payload) {
		if (ClientPlayNetworking.canSend(payload.type())) {
			ClientPlayNetworking.send(payload);
		}
	}

	public static @Nullable GameConfig config() {
		return config;
	}

	public static ServerPayloads.@Nullable Season season() {
		return season;
	}

	public static ServerPayloads.@Nullable Profile profile() {
		return profile;
	}

	public static ServerPayloads.@Nullable MarketPage market() {
		return market;
	}

	public static ServerPayloads.@Nullable Quests quests() {
		return quests;
	}

	public static ServerPayloads.@Nullable ClanInfo clan() {
		return clan;
	}

	public static ServerPayloads.@Nullable ContractPage contracts() {
		return contracts;
	}

	public static ServerPayloads.@Nullable MapInfo map() {
		return map;
	}

	public static ServerPayloads.@Nullable Notice notice() {
		return notice;
	}

	private static <T extends CustomPacketPayload> void receive(CustomPacketPayload.Type<T> type, Consumer<T> store) {
		ClientPlayNetworking.registerGlobalReceiver(type, (payload, context) -> {
			store.accept(payload);
			refreshScreen(context.client());
		});
	}

	private static void refreshScreen(Minecraft client) {
		if (client.gui.screen() instanceof ModScreen screen) {
			screen.dataChanged();
		}
	}
}
