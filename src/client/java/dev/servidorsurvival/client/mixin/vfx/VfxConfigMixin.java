package dev.servidorsurvival.client.mixin.vfx;

import com.shinyflvres.immersivevfx.VfxSettings;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Sem feixes de luz, no ar e dentro da água, mesmo que a configuração do ImmersiveVFX os ligue. */
@Mixin(targets = "com.shinyflvres.immersivevfx.config.ImmersiveVFXConfig", remap = false)
abstract class VfxConfigMixin {
	@Inject(method = "apply", at = @At("RETURN"))
	private static void servidorsurvival$noLightRays(CallbackInfo info) {
		VfxSettings.lightRays = false;
		VfxSettings.underwaterLightRays = false;
	}
}
