package dev.servidorsurvival.client.mixin.vfx;

import com.llamalad7.mixinextras.sugar.Local;
import com.shinyflvres.immersivevfx.bedrock.ParticleSystem;
import com.shinyflvres.immersivevfx.profile.SunProbe;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Raios de luz só de dia. O ImmersiveVFX também cria raios de lua, e os do sol duram uns 10 s depois que a hora muda.
 * No pôr do sol, só param de nascer, e os que existem somem aos poucos.
 */
@Mixin(targets = "com.shinyflvres.immersivevfx.client.AmbientDirector", remap = false)
abstract class AmbientDirectorMixin {
	@Unique
	private static final int DAY_TICKS = 24000;
	@Unique
	private static final int SUNSET = 12000;
	@Unique
	private static final int NIGHT = 13000;
	@Unique
	private static final int SUNRISE = 23000;

	@Inject(method = "tick", at = @At("HEAD"))
	private void servidorsurvival$raysOnlyByDay(CallbackInfo info, @Local(argsOnly = true) ParticleSystem particles) {
		Level level = Minecraft.getInstance().level;

		if (level == null) {
			return;
		}

		long time = Math.floorMod(SunProbe.clock(level), DAY_TICKS);

		if (time >= SUNSET && time < SUNRISE) {
			particles.discard(effect -> servidorsurvival$isRay(effect, time >= NIGHT));
		}
	}

	/** O spawner fica, porque o mod só o cria uma vez e sem ele os raios não voltariam de manhã. */
	@Unique
	private static boolean servidorsurvival$isRay(String effect, boolean visible) {
		return effect.contains("light_shaft_probe") || visible && effect.contains("light_shaft_beam");
	}
}
