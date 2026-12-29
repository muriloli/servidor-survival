package dev.servidorsurvival.client.mixin.vfx;

import com.llamalad7.mixinextras.sugar.Local;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiRenderParam;
import dev.servidorsurvival.client.vfx.DistantTerrain;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A neblina entra depois da luz. Na ordem contrária, o sol clareia a própria neblina. */
@Pseudo
@Mixin(targets = "com.seibel.distanthorizons.common.render.openGl.postProcessing.fog.GlDhFogRenderer", remap = false)
abstract class DistantHorizonsFogMixin {
	@Inject(method = "render", at = @At("HEAD"))
	private void servidorsurvival$light(CallbackInfo info, @Local(argsOnly = true) DhApiRenderParam param) {
		DistantTerrain.light(param.dhMvmProjMatrix);
	}
}
