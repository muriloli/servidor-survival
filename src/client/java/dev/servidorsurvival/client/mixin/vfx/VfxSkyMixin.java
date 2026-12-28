package dev.servidorsurvival.client.mixin.vfx;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** O ImmersiveVFX zera a cor das nuvens do jogo quando as dele estão desligadas, e as nossas sumiriam junto. */
@Mixin(targets = "com.shinyflvres.immersivevfx.sky.VfxSky", remap = false)
abstract class VfxSkyMixin {
	@Inject(method = "clouds", at = @At("HEAD"), cancellable = true)
	private static void servidorsurvival$keepClouds(CallbackInfo info) {
		info.cancel();
	}
}
