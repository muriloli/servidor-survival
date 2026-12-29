package dev.servidorsurvival.client.mixin.vfx;

import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiRenderParam;
import dev.servidorsurvival.client.vfx.DistantTerrain;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.seibel.distanthorizons.common.render.openGl.GlDhMetaRenderer", remap = false)
abstract class DistantHorizonsLightMixin {
	@Inject(method = "runRenderPassSetup", at = @At("HEAD"))
	private void servidorsurvival$begin(CallbackInfo info) {
		DistantTerrain.begin();
	}

	/** Só chega aqui sem luz quando a neblina do Distant Horizons está desligada. */
	@Inject(method = "copyToMcTexture", at = @At("HEAD"))
	private void servidorsurvival$light(DhApiRenderParam param, CallbackInfo info) {
		DistantTerrain.light(param.dhMvmProjMatrix);
	}
}
