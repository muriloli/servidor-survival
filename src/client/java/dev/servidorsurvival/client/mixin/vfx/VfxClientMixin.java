package dev.servidorsurvival.client.mixin.vfx;

import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.renderer.fog.FogData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * O Distant Horizons desliga a neblina do jogo com distâncias gigantes. O ImmersiveVFX as mistura com as dele, o
 * arredondamento zera a conta e bichos e partículas ficam cobertos pela cor do céu.
 */
@Mixin(targets = "com.shinyflvres.immersivevfx.client.VfxClient", remap = false)
abstract class VfxClientMixin {
	@Unique
	private static final float FOG_OFF = 1_000_000;

	@Inject(method = "finishFog", at = @At(value = "INVOKE", target = "Lcom/shinyflvres/immersivevfx/sky/VfxSkyFog;remember(Lnet/minecraft/client/renderer/fog/FogData;)V"))
	private void servidorsurvival$keepFogOff(CallbackInfo info, @Local(argsOnly = true) FogData fog) {
		if (fog.renderDistanceStart > FOG_OFF) {
			fog.environmentalStart = fog.renderDistanceStart;
			fog.environmentalEnd = fog.renderDistanceEnd;
		}
	}
}
