package dev.servidorsurvival.mixin.create;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.zurrtum.create.content.kinetics.base.BlockBreakingKineticBlockEntity;
import dev.servidorsurvival.compat.create.CreateMachines;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** Broca e serra paradas. */
@Mixin(BlockBreakingKineticBlockEntity.class)
abstract class BlockBreakingKineticBlockEntityMixin {
	@Shadow
	protected BlockPos breakingPos;

	@ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE",
			target = "Lcom/zurrtum/create/content/kinetics/base/BlockBreakingKineticBlockEntity;canBreak(Lnet/minecraft/world/level/block/state/BlockState;F)Z"))
	private boolean servidorsurvival$respectClaims(boolean original) {
		return original && CreateMachines.allows((BlockEntity) (Object) this, breakingPos);
	}
}
