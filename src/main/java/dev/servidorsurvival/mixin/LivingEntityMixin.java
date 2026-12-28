package dev.servidorsurvival.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.servidorsurvival.forge.ForgeCombat;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LivingEntity.class)
abstract class LivingEntityMixin {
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
