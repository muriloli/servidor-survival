package dev.servidorsurvival.client.mixin.vfx;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.shinyflvres.immersivevfx.fabric.FabricPipelineModifiers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.ShaderChunkRenderer", remap = false)
abstract class SodiumShaderMixin {
	@Shadow
	protected RenderPipeline activeProgram;

	@Inject(method = "begin", at = @At("TAIL"))
	private void servidorsurvival$withShadows(CallbackInfo info) {
		activeProgram = FabricPipelineModifiers.apply(activeProgram);
	}
}
