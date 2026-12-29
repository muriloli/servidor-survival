package dev.servidorsurvival.client.mixin;

import dev.servidorsurvival.client.cloud.VolumetricClouds;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.renderer.CloudRenderer;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Troca só as nuvens detalhadas. Na opção Rápidas, o jogo continua com as originais. */
@Mixin(CloudRenderer.class)
abstract class CloudRendererMixin {
	@Inject(method = "render", at = @At("HEAD"), cancellable = true)
	private void servidorsurvival$renderVolumetric(int color, CloudStatus status, float bottomY, int range, Vec3 camera, long gameTime,
			float partialTicks, CallbackInfo info) {
		if (status == CloudStatus.FANCY && VolumetricClouds.render(color, bottomY, range, camera, gameTime, partialTicks)) {
			info.cancel();
		}
	}
}
