package dev.servidorsurvival.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.servidorsurvival.client.cloud.VolumetricClouds;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.environment.AtmosphericFogEnvironment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Muda a cor antes de o jogo escurecer o horizonte por causa de cavernas e efeitos. */
@Mixin(AtmosphericFogEnvironment.class)
abstract class AtmosphericFogMixin {
	@ModifyReturnValue(method = "getBaseColor", at = @At("RETURN"))
	private int servidorsurvival$tintHorizon(int color, ClientLevel level, Camera camera, int renderDistance, float partialTicks) {
		return VolumetricClouds.tintSky(color, camera, partialTicks);
	}
}
