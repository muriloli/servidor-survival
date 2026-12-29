package dev.servidorsurvival.mixin.create;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.zurrtum.create.content.contraptions.actors.roller.RollerMovementBehaviour;
import com.zurrtum.create.content.contraptions.behaviour.MovementContext;
import dev.servidorsurvival.compat.create.CreateMachines;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Em trens, o rolo quebra e pavimenta a largura toda do trilho, além da posição visitada. */
@Mixin(RollerMovementBehaviour.class)
abstract class RollerMovementBehaviourMixin {
	@ModifyReturnValue(method = "testBreakerTarget", at = @At("RETURN"))
	private boolean servidorsurvival$breakRespectingClaims(boolean original, @Local(argsOnly = true) MovementContext context,
			@Local(argsOnly = true) BlockPos target) {
		return original && CreateMachines.allows(context, target);
	}

	// Posição não carregada já faz o rolo desistir daquele bloco.
	@ModifyExpressionValue(method = "tryFill", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/level/Level;isLoaded(Lnet/minecraft/core/BlockPos;)Z"))
	private boolean servidorsurvival$paveRespectingClaims(boolean loaded, @Local(argsOnly = true) MovementContext context,
			@Local(argsOnly = true) BlockPos target) {
		return loaded && CreateMachines.allows(context, target);
	}
}
