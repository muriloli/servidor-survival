package dev.servidorsurvival.client.graphics;

import com.khaojee05.kjgrass.GrassConfig;
import com.khaojee05.kjgrass.KJGrassClient;

final class Grass {
	private static final float LIGHT_DENSITY = 0.7f;
	private static final int LIGHT_DISTANCE = 4;

	private Grass() {
	}

	static boolean enabled() {
		return KJGrassClient.config.enabled;
	}

	static void setEnabled(boolean enabled) {
		KJGrassClient.config.enabled = enabled;
		save();
	}

	static void setFull(boolean full) {
		GrassConfig defaults = new GrassConfig();
		KJGrassClient.config.density = full ? defaults.density : LIGHT_DENSITY;
		KJGrassClient.config.renderChunks = full ? defaults.renderChunks : LIGHT_DISTANCE;
		save();
	}

	private static void save() {
		KJGrassClient.config.save();
		KJGrassClient.manager.markAllDirty();
	}
}
