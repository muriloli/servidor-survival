package com.khaojee05.kjgrass.fabric;

import com.khaojee05.kjgrass.KJGrassClient;
import com.khaojee05.kjgrass.Platform;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.loader.api.FabricLoader;
import com.khaojee05.kjgrass.GrassConfigScreen;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;

import java.nio.file.Path;

/**
 * Fabric (26.3): the entry point; everything real is in the common code (KJGrassClient).
 * Fabric has no event inside the main render pass: the grass is drawn there by LevelRendererMixin (right after the opaque terrain, like the terrain
 * itself, which is what shader packs need). The event below is only the fallback when that mixin is not active: a render pass of its own, opened
 * right after the main pass is closed (same colour + depth target, nothing cleared).
 */
public final class KJGrassFabric implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        KeyMapping.Category category = KeyMapping.Category.register(KJGrassClient.keyCategoryId());

        KJGrassClient.init(new Platform() {
            @Override
            public Path configDir() {
                return FabricLoader.getInstance().getConfigDir();
            }

            @Override
            public boolean isModLoaded(String id) {
                return FabricLoader.getInstance().isModLoaded(id);
            }
        }, category);

        KeyMappingHelper.registerKeyMapping(KJGrassClient.openSettingsKey);

        ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloadListener(
                Identifier.fromNamespaceAndPath(KJGrassClient.MOD_ID, "pack_tint"),
                (ResourceManagerReloadListener) KJGrassClient::onResourceReload);

        ClientTickEvents.END_CLIENT_TICK.register(KJGrassClient::onClientTick);

        LevelRenderEvents.AFTER_OPAQUE_TERRAIN.register(context ->
                KJGrassClient.renderInOwnPass(context.gameRenderer().mainRenderTarget(), context.levelState().cameraRenderState));

        // the settings are reachable without Mod Menu too: a small button in the corner of the pause menu and of the title screen (and the key G, /kjgrass gui)
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (screen instanceof PauseScreen || screen instanceof TitleScreen) {
                try {
                    Screens.getWidgets(screen).add(Button.builder(Component.literal("KJ Foliage"), b -> client.gui.setScreen(new GrassConfigScreen(screen)))
                            .bounds(6, 6, 88, 20).build());
                } catch (Throwable t) {
                    KJGrassClient.LOGGER.warn("KJ Foliage: could not add the settings button", t);
                }
            }
        });

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, buildContext) ->
                KJGrassClient.<FabricClientCommandSource>registerCommands(dispatcher,
                        (c, msg) -> c.getSource().sendFeedback(Component.literal(msg))));
    }
}
