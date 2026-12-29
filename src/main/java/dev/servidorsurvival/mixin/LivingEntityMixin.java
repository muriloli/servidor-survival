package dev.servidorsurvival.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.servidorsurvival.dungeon.play.Blows;
import dev.servidorsurvival.dungeon.play.Runs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
abstract class LivingEntityMixin {
	@WrapMethod(method = "hurtServer")
	private boolean servidorsurvival$dungeonDamage(ServerLevel level, DamageSource source, float amount, Operation<Boolean> original) {
		float adjusted = Blows.adjust((LivingEntity) (Object) this, source, amount);
		return (adjusted > 0 || amount <= 0) && original.call(level, source, adjusted);
	}

	// Os prêmios da masmorra saem das salas, não dos corpos.
	@Inject(method = "dropAllDeathLoot", at = @At("HEAD"), cancellable = true)
	private void servidorsurvival$noDungeonLoot(ServerLevel level, DamageSource source, CallbackInfo info) {
		if (Runs.isOurs((LivingEntity) (Object) this)) {
			info.cancel();
		}
	}

	@Inject(method = "randomTeleport", at = @At("HEAD"), cancellable = true)
	private void servidorsurvival$keepInRoom(double x, double y, double z, boolean showParticles, CallbackInfoReturnable<Boolean> info) {
		if (Runs.blocksWarp((LivingEntity) (Object) this, x, z)) {
			info.setReturnValue(false);
		}
	}
}
