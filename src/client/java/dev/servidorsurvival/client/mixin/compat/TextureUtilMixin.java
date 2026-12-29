package dev.servidorsurvival.client.mixin.compat;

import dev.servidorsurvival.client.rain.Rain;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.core.BlockPos;
import org.joml.Vector3fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pigcart.particlerain.TextureUtil;

@Pseudo
@Mixin(value = TextureUtil.class, remap = false)
abstract class TextureUtilMixin {
	@Inject(method = "copyRainTint", at = @At("TAIL"))
	private static void servidorsurvival$tintSplash(SingleQuadParticle splash, ClientLevel level, BlockPos pos, CallbackInfo info) {
		Vector3fc color = Rain.dropColor();
		splash.setColor(color.x(), color.y(), color.z());
	}
}
