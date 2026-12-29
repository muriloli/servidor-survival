package dev.servidorsurvival.mixin.create;

import com.zurrtum.create.content.kinetics.deployer.DeployerBlockEntity;
import dev.servidorsurvival.compat.create.CreateMachines;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(DeployerBlockEntity.class)
abstract class DeployerBlockEntityMixin {
	@Shadow
	protected ItemStack heldItem;

	@Inject(method = "activate", at = @At("HEAD"), cancellable = true)
	private void servidorsurvival$respectClaims(CallbackInfo info) {
		BlockEntity deployer = (BlockEntity) (Object) this;
		BlockPos target = deployer.getBlockPos().relative(deployer.getBlockState().getValue(BlockStateProperties.FACING), 2);

		if (!CreateMachines.allowsDeployer(heldItem, target, pos -> CreateMachines.allows(deployer, pos))) {
			info.cancel();
		}
	}
}
