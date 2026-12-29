package dev.servidorsurvival.mixin.create;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.zurrtum.create.content.contraptions.behaviour.MovementContext;
import com.zurrtum.create.content.kinetics.saw.SawMovementBehaviour;
import com.zurrtum.create.content.kinetics.saw.TreeCutter.Tree;
import dev.servidorsurvival.compat.create.CreateMachines;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(SawMovementBehaviour.class)
abstract class SawMovementBehaviourMixin {
	@ModifyExpressionValue(method = "onBlockBroken", at = @At(value = "INVOKE",
			target = "Lcom/zurrtum/create/content/kinetics/saw/TreeCutter;findTree(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Lcom/zurrtum/create/content/kinetics/saw/TreeCutter$Tree;"))
	private Tree servidorsurvival$respectClaims(Tree tree, @Local(argsOnly = true) MovementContext context) {
		return CreateMachines.keepAllowed(tree, pos -> CreateMachines.allows(context, pos));
	}
}
