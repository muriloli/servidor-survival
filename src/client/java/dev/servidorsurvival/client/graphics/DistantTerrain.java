package dev.servidorsurvival.client.graphics;

import com.seibel.distanthorizons.api.enums.rendering.EDhApiRendererMode;
import com.seibel.distanthorizons.core.config.Config;
import com.seibel.distanthorizons.core.config.types.ConfigEntry;

/** Usa o modo de desenho, e não o botão rápido do Distant Horizons, porque o botão não fica salvo ao fechar o jogo. */
final class DistantTerrain {
	private static final ConfigEntry<EDhApiRendererMode> MODE = Config.Client.Advanced.Debugging.rendererMode;

	private DistantTerrain() {
	}

	static boolean enabled() {
		return MODE.get() != EDhApiRendererMode.DISABLED;
	}

	static void setEnabled(boolean enabled) {
		MODE.set(enabled ? EDhApiRendererMode.DEFAULT : EDhApiRendererMode.DISABLED);
	}

	static void setDistance(int chunks) {
		Config.Client.Advanced.Graphics.Quality.lodChunkRenderDistanceRadius.set(chunks);
	}
}
