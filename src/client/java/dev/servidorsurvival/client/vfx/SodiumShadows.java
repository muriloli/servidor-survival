package dev.servidorsurvival.client.vfx;

import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.textures.GpuSampler;
import net.fabricmc.loader.api.FabricLoader;
import org.joml.Matrix4fc;
import org.jspecify.annotations.Nullable;

/** Desenha no mapa de sombras o terreno do Sodium. Não toca em classes dele, que podem não existir. */
public final class SodiumShadows {
	private static final boolean LOADED = FabricLoader.getInstance().isModLoaded("sodium");
	private static boolean drawing;

	private SodiumShadows() {
	}

	public static @Nullable Object renderer() {
		return LOADED ? SodiumTerrain.renderer() : null;
	}

	public static boolean supported() {
		return LOADED;
	}

	public static boolean drawing() {
		return drawing;
	}

	public static boolean prepare(Object renderer, Matrix4fc projection, Matrix4fc view, double x, double y, double z) {
		return SodiumTerrain.prepare(renderer, projection, view, x, y, z);
	}

	public static boolean draw(Object renderer, RenderPass shadowPass, Matrix4fc projection, Matrix4fc view, double x, double y, double z,
			GpuSampler sampler) {
		drawing = true;

		try {
			ShadowPass.draw(shadowPass, () -> SodiumTerrain.draw(renderer, projection, view, x, y, z, sampler));
			return true;
		} finally {
			drawing = false;
		}
	}

	/** Faz o Sodium voltar a usar a câmera do jogador. */
	public static void finish() {
		if (LOADED) {
			SodiumTerrain.forgetCamera();
		}
	}
}
