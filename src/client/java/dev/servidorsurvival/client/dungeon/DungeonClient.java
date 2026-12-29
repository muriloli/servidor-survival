package dev.servidorsurvival.client.dungeon;

import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/** Liga o lado do jogador das masmorras. */
public final class DungeonClient {
	private DungeonClient() {
	}

	public static void register(KeyMapping.Category category) {
		DungeonKeys.register(category);
		DungeonState.register();
		DungeonHud.register();
		LevelRenderEvents.COLLECT_SUBMITS.register(context -> {
			Minecraft client = Minecraft.getInstance();
			if (client.player != null && client.level != null) {
				float partial = client.getDeltaTracker().getGameTimeDeltaPartialTick(false);
				RigRenderer.draw(context, partial);
				DangerRenderer.draw(context, partial);
			}
		});
	}
}
