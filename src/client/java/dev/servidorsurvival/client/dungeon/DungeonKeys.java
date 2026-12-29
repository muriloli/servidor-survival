package dev.servidorsurvival.client.dungeon;

import com.mojang.blaze3d.platform.InputConstants;
import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.network.ClientPayloads;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;

/** Teclas que só valem dentro da masmorra. */
public final class DungeonKeys {
	static KeyMapping FLASK;
	static KeyMapping MAP;

	private DungeonKeys() {
	}

	static void register(KeyMapping.Category category) {
		FLASK = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.servidorsurvival.flask", InputConstants.KEY_H, category));
		MAP = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.servidorsurvival.dungeon_map", InputConstants.KEY_M, category));
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			boolean ready = DungeonState.entered() != null && client.player != null && client.gui.screen() == null;
			while (FLASK.consumeClick()) {
				if (ready) {
					ClientState.request(ClientPayloads.Simple.DRINK_FLASK);
				}
			}
			while (MAP.consumeClick()) {
				if (ready) {
					client.gui.setScreen(new DungeonMapScreen());
				}
			}
		});
	}
}
