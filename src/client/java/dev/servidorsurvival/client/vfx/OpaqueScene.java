package dev.servidorsurvival.client.vfx;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.shinyflvres.immersivevfx.client.VfxReflections;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.state.level.LevelRenderState;

/** A foto do que está atrás da água. Sem ela, o ImmersiveVFX desenha a água opaca, sem reflexo e sem luz no fundo. */
public final class OpaqueScene {
	private OpaqueScene() {
	}

	public static void capture(LevelRenderState state) {
		DistantTerrain.join(state.cameraRenderState);
		RenderTarget target = Minecraft.getInstance().gameRenderer.mainRenderTarget();
		RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "Survival opaque scene",
				target.getColorTextureView(), Optional.empty(), target.getDepthTextureView(), OptionalDouble.empty());

		// Na 26.3 a etapa inteira divide um só passe, e o mod o troca por outro. Na 26.2 cada desenho abre o seu.
		VfxReflections.get().split(pass, state.cameraRenderState, state.skyRenderState).close();
	}
}
