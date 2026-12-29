package dev.servidorsurvival.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.client.aura.ForgeStage;
import dev.servidorsurvival.client.aura.HandAuras;
import dev.servidorsurvival.client.bag.BagScreen;
import dev.servidorsurvival.client.book.BookArt;
import dev.servidorsurvival.client.book.PagePress;
import dev.servidorsurvival.client.cloud.VolumetricClouds;
import dev.servidorsurvival.client.dungeon.DungeonClient;
import dev.servidorsurvival.client.firearm.FirearmMotion;
import dev.servidorsurvival.client.map.Surveyor;
import dev.servidorsurvival.client.rain.Rain;
import dev.servidorsurvival.client.screen.BookScreen;
import dev.servidorsurvival.client.screen.ClosingBook;
import dev.servidorsurvival.client.screen.HotbarHider;
import dev.servidorsurvival.client.screen.ProfileHud;
import dev.servidorsurvival.config.ClientSettings;
import dev.servidorsurvival.config.ConfigFiles;
import dev.servidorsurvival.network.HelloPayload;
import dev.servidorsurvival.network.HelloReplyPayload;
import dev.servidorsurvival.network.ModPayloads;
import java.io.IOException;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

public final class ServidorSurvivalClient implements ClientModInitializer {
	private static final String MUTE_KEY = "key.mute_microphone";

	private static KeyMapping openKey;
	private static KeyMapping mapKey;

	public static KeyMapping openKey() {
		return openKey;
	}

	public static KeyMapping mapKey() {
		return mapKey;
	}

	@Override
	public void onInitializeClient() {
		ClientConfigurationNetworking.registerGlobalReceiver(HelloPayload.TYPE,
				(payload, context) -> context.responseSender().sendPacket(new HelloReplyPayload(ModPayloads.PROTOCOL_VERSION)));
		ClientState.register();
		ProfileHud.register();
		FirearmMotion.register();
		HandAuras.register();
		ForgeStage.register();
		BagScreen.register();
		ForgeTooltip.register();
		PagePress.register();
		ClosingBook.register();
		Surveyor.register();
		Thread.ofPlatform().daemon().name("Book paper").start(BookArt::prepare);
		VolumetricClouds.register();
		Rain.register();
		HotbarHider.register(settings().hotbarSeconds());

		KeyMapping.Category category = KeyMapping.Category.register(ServidorSurvival.id("main"));
		openKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.servidorsurvival.open", InputConstants.KEY_R, category));
		mapKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.servidorsurvival.map", InputConstants.KEY_M, category));
		ClientLifecycleEvents.CLIENT_STARTED.register(ServidorSurvivalClient::freeMapKey);
		DungeonClient.register(category);
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (openKey.consumeClick()) {
				if (client.player != null && client.gui.screen() == null) {
					BookScreen.openBook(client);
				}
			}

			while (mapKey.consumeClick()) {
				if (client.player != null && client.gui.screen() == null) {
					BookScreen.openMap(client);
				}
			}
		});
	}

	/** O chat de voz também vem no M, e abrir o mapa desligaria o microfone. Quem já escolheu outra tecla fica com a dela. */
	private static void freeMapKey(Minecraft client) {
		KeyMapping mute = KeyMapping.get(MUTE_KEY);

		if (mute != null && mute.isDefault() && mute.same(mapKey)) {
			mute.setKey(InputConstants.Type.KEYSYM.getOrCreate(InputConstants.KEY_J));
			KeyMapping.resetMapping();
			client.options.save();
		}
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
