package dev.servidorsurvival.client.mixin.compat;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.servidorsurvival.client.rain.Rain;
import java.util.List;
import net.minecraft.world.level.Level;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import pigcart.particlerain.compat.WindLinkCompat;

/** É por aqui que o Particle Rain aceita o vento de outro mod. */
@Pseudo
@Mixin(value = WindLinkCompat.class, remap = false)
abstract class WindLinkCompatMixin {
	@ModifyReturnValue(method = "isDriving", at = @At("RETURN"))
	private static boolean servidorsurvival$drive(boolean original) {
		return true;
	}

	@ModifyReturnValue(method = "target", at = @At("RETURN"))
	private static Vector3f servidorsurvival$wind(Vector3f original, Level level, double x, double y, double z, String particle) {
		return Rain.wind(x, z);
	}

	@ModifyReturnValue(method = "couple", at = @At("RETURN"))
	private static float servidorsurvival$response(float original, String particle) {
		return Rain.response(particle);
	}

	@ModifyReturnValue(method = "density", at = @At("RETURN"))
	private static float servidorsurvival$amount(float original, String particle) {
		return original * Rain.amount(particle);
	}

	@ModifyReturnValue(method = "spritesFor", at = @At("RETURN"))
	private static List<String> servidorsurvival$sprites(List<String> original, String particle) {
		List<String> sprites = Rain.sprites(particle);
		return sprites != null ? sprites : original;
	}

	@ModifyReturnValue(method = "spriteSizeFor", at = @At("RETURN"))
	private static float servidorsurvival$size(float original, String particle) {
		float size = Rain.size(particle);
		return size > 0 ? size : original;
	}
}
