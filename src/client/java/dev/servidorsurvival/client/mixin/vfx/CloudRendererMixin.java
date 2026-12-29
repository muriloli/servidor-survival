package dev.servidorsurvival.client.mixin.vfx;

import com.shinyflvres.immersivevfx.sky.VfxClouds;
import net.minecraft.client.renderer.CloudRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CloudRenderer.class)
abstract class CloudRendererMixin {
	@Inject(method = "render", at = @At("HEAD"), cancellable = true)
	private void servidorsurvival$drawOnce(CallbackInfo info) {
		if (((VfxCloudsAccessor) (Object) VfxClouds.get()).servidorsurvival$wanted()) {
			info.cancel();
		}
	}
}
