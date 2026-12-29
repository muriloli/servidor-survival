package dev.servidorsurvival.client.mixin.vfx;

import dev.servidorsurvival.client.vfx.DistantTerrain;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "com.shinyflvres.immersivevfx.client.VfxLodLight", remap = false)
abstract class VfxLodLightMixin {
	@Inject(method = "render", at = @At("HEAD"), cancellable = true)
	private void servidorsurvival$lightOnce(CallbackInfo info) {
		if (DistantTerrain.isLit()) {
			info.cancel();
		}
	}
}
