package dev.servidorsurvival.client.vfx;

import com.mojang.blaze3d.systems.RenderPass;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import org.jspecify.annotations.Nullable;

/** Na 26.2 cada desenho abre a própria passagem. Enquanto o mapa de sombras é feito, todos usam a dele. */
public final class ShadowPass {
	private static @Nullable RenderPass open;

	private ShadowPass() {
	}

	public static @Nullable RenderPass open() {
		return open;
	}

	public static void executeSolid(FeatureRenderDispatcher.PreparedFrame frame, RenderPass pass) {
		draw(pass, frame::executeSolid);
	}

	public static void executeTranslucent(FeatureRenderDispatcher.PreparedFrame frame, RenderPass pass) {
		draw(pass, frame::executeTranslucent);
	}

	static void draw(RenderPass pass, Runnable drawing) {
		open = pass;

		try {
			drawing.run();
		} finally {
			open = null;
		}
	}
}
