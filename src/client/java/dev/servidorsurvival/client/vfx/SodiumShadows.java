package dev.servidorsurvival.client.vfx;

import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.textures.GpuSampler;
import net.fabricmc.loader.api.FabricLoader;
import org.joml.Matrix4fc;
import org.jspecify.annotations.Nullable;

/** Desenha no mapa de sombras o terreno do Sodium. Não toca em classes dele, que podem não existir. */
public final class SodiumShadows {
	private static final boolean LOADED = FabricLoader.getInstance().isModLoaded("sodium");
	private static @Nullable RenderPass pass;

	private SodiumShadows() {
	}

	/** A passagem do mapa de sombras, enquanto o Sodium desenha nela. */
	public static @Nullable RenderPass pass() {
		return pass;
	}

	public static @Nullable Object renderer() {
		return LOADED ? SodiumTerrain.renderer() : null;
	}

	public static boolean supported() {
		return LOADED;
	}

	public static boolean drawing() {
		return pass != null;
	}

	public static boolean prepare(Object renderer, Matrix4fc projection, Matrix4fc view, double x, double y, double z) {
		return SodiumTerrain.prepare(renderer, projection, view, x, y, z);
	}

	public static boolean draw(Object renderer, RenderPass shadowPass, Matrix4fc projection, Matrix4fc view, double x, double y, double z,
			GpuSampler sampler) {
		pass = shadowPass;

		try {
			SodiumTerrain.draw(renderer, projection, view, x, y, z, sampler);
			return true;
		} finally {
			pass = null;
		}
	}

	/** Faz o Sodium voltar a usar a câmera do jogador. */
	public static void finish() {
		if (LOADED) {
			SodiumTerrain.forgetCamera();
		}
	}
}
