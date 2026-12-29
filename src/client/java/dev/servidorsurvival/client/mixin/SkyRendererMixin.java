package dev.servidorsurvival.client.mixin;

import dev.servidorsurvival.client.cloud.VolumetricClouds;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SkyRenderer.class)
abstract class SkyRendererMixin {
	@Inject(method = "extractRenderState", at = @At("TAIL"))
	private void servidorsurvival$tintSky(ClientLevel level, float partialTicks, Camera camera, SkyRenderState state, CallbackInfo info) {
		state.skyColor = VolumetricClouds.tintSky(state.skyColor, camera, partialTicks);
		state.sunriseAndSunsetColor = VolumetricClouds.fadeSunset(state.sunriseAndSunsetColor, partialTicks);
	}
}
