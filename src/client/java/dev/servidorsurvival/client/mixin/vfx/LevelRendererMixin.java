package dev.servidorsurvival.client.mixin.vfx;

import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.framegraph.FrameGraphBuilder;
import com.shinyflvres.immersivevfx.client.VfxColoredLight;
import com.shinyflvres.immersivevfx.client.VfxShadows;
import com.shinyflvres.immersivevfx.fabric.FabricHooks;
import com.shinyflvres.immersivevfx.sky.VfxClouds;
import com.shinyflvres.immersivevfx.sky.VfxSky;
import com.shinyflvres.immersivevfx.sky.VfxSkyLut;
import dev.servidorsurvival.client.vfx.ChangedSections;
import dev.servidorsurvival.client.vfx.OpaqueScene;
import dev.servidorsurvival.client.vfx.SodiumShadows;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.util.profiling.ProfilerFiller;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Na 26.2 as etapas do quadro têm outra ordem. O mapa de sombras é feito logo antes do desenho principal. */
@Mixin(LevelRenderer.class)
abstract class LevelRendererMixin {
	@Shadow
	@Final
	private LevelRenderState levelRenderState;

	@Inject(method = "render", at = @At("HEAD"))
	private void servidorsurvival$beforeRender(CallbackInfo info) {
		VfxShadows.get().beforeRender(levelRenderState);
	}

	@Inject(method = "addMainPass", at = @At("HEAD"))
	private void servidorsurvival$drawShadowMap(FrameGraphBuilder graph, FeatureRenderDispatcher.PreparedFrame features, GpuBufferSlice fog,
			LevelRenderState state, ProfilerFiller profiler, ChunkSectionsToRender sections, CallbackInfo info) {
		VfxShadows shadows = VfxShadows.get();
		ChangedSections.sendTo(shadows);
		VfxSkyLut.get().bake(VfxSky.realisticMatrix(), state.cameraRenderState);
		VfxColoredLight.get().prepareFrame(state.cameraRenderState);
		shadows.beforeMainPass((LevelRenderer) (Object) this, state, features);
		SodiumShadows.finish();
	}

	@Inject(method = "lambda$addSkyPass$0", at = @At("RETURN"))
	private void servidorsurvival$afterSky(CallbackInfo info) {
		FabricHooks.afterSky();
	}

	/** Neste ponto tudo o que é opaco já foi desenhado e a água ainda não. */
	@Inject(method = "lambda$addMainPass$0", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher$PreparedFrame;executeTranslucent()V"))
	private void servidorsurvival$captureOpaque(CallbackInfo info) {
		OpaqueScene.capture(levelRenderState);
	}

	/** O mod apaga as nuvens do jogo, e a 26.2 pula a etapa inteira delas. As dele entram antes, depois da água. */
	@Inject(method = "lambda$addMainPass$0", at = @At("RETURN"))
	private void servidorsurvival$drawClouds(CallbackInfo info) {
		VfxClouds.get().renderBeforeOit(levelRenderState);
	}

	@Inject(method = "render", at = @At("RETURN"))
	private void servidorsurvival$afterRender(CallbackInfo info) {
		VfxShadows.get().afterLevel();
		VfxShadows.get().afterRender();
	}
}
