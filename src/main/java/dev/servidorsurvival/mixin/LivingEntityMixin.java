package dev.servidorsurvival.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.servidorsurvival.dungeon.play.Blows;
import dev.servidorsurvival.dungeon.play.Runs;
import dev.servidorsurvival.forge.ForgeCombat;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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

	// O evento da Fabric API não deixa mudar o dano nem avisa quando o golpe mata.
	@WrapMethod(method = "hurtServer")
	private boolean servidorsurvival$forgedStrike(ServerLevel level, DamageSource source, float damage, Operation<Boolean> original) {
		LivingEntity self = (LivingEntity) (Object) this;
		ForgeCombat.Strike strike = ForgeCombat.strike(self, source, damage);

		if (strike == null) {
			return original.call(level, source, damage);
		}

		float before = self.getHealth() + self.getAbsorptionAmount();
		boolean hurt = original.call(level, source, strike.damage());

		if (hurt) {
			strike.land(level, before - self.getHealth() - self.getAbsorptionAmount());
		}

		return hurt;
	}

	@ModifyReturnValue(method = "applyItemBlocking", at = @At("RETURN"))
	private float servidorsurvival$defended(float blocked) {
		if (blocked > 0 && (Object) this instanceof ServerPlayer player) {
			ForgeCombat.defended(player);
		}

		return blocked;
	}
}
