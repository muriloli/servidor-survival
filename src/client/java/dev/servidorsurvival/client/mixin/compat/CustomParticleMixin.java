package dev.servidorsurvival.client.mixin.compat;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.servidorsurvival.client.rain.Rain;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.phys.BlockHitResult;
import org.joml.Vector3fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pigcart.particlerain.config.ParticleData;
import pigcart.particlerain.particle.CustomParticle;

@Pseudo
@Mixin(value = CustomParticle.class, remap = false)
abstract class CustomParticleMixin extends SingleQuadParticle {
	@Shadow
	public ParticleData data;

	@Shadow
	float distance;

	private CustomParticleMixin(ClientLevel level, double x, double y, double z, TextureAtlasSprite sprite) {
		super(level, x, y, z, sprite);
	}

	@Inject(method = "<init>", at = @At("TAIL"))
	private void servidorsurvival$tint(CallbackInfo info) {
		Vector3fc color = Rain.color(data.id);

		if (color != null) {
			setColor(color.x(), color.y(), color.z());
		}
	}

	@Inject(method = "tickFading", at = @At("TAIL"))
	private void servidorsurvival$fadeNear(CallbackInfo info) {
		if (Rain.color(data.id) != null) {
			alpha *= Rain.nearFade(data.id, distance);
		}
	}

	/** Sem isso, a gota atravessa telhados finos antes de sumir. */
	@Inject(method = "onCollision", at = @At("TAIL"))
	private void servidorsurvival$stop(BlockHitResult hit, CallbackInfo info) {
		if (Rain.isDrop(data.id)) {
			remove();
		}
	}

	/** O filtro normal corta tudo o que é quase transparente e deixaria a poeira com borda dura. */
	@ModifyReturnValue(method = "getLayer", at = @At("RETURN"))
	private SingleQuadParticle.Layer servidorsurvival$softHaze(SingleQuadParticle.Layer original) {
		return Rain.isHaze(data.id) ? ParticleData.RenderType.BLENDED.get() : original;
	}
}
