package dev.servidorsurvival.mixin.create;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.zurrtum.create.content.kinetics.saw.SawBlockEntity;
import com.zurrtum.create.content.kinetics.saw.TreeCutter.Tree;
import dev.servidorsurvival.compat.create.CreateMachines;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A serra derruba a árvore inteira, que pode atravessar a divisa. */
@Mixin(SawBlockEntity.class)
abstract class SawBlockEntityMixin {
	@ModifyExpressionValue(method = "onBlockBroken", at = @At(value = "INVOKE",
			target = "Lcom/zurrtum/create/content/kinetics/saw/TreeCutter;findTree(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Lcom/zurrtum/create/content/kinetics/saw/TreeCutter$Tree;"))
	private Tree servidorsurvival$respectClaims(Tree tree) {
		return CreateMachines.keepAllowed(tree, pos -> CreateMachines.allows((BlockEntity) (Object) this, pos));
	}
}
