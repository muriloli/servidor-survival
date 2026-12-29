package dev.servidorsurvival.mixin.create;

import com.zurrtum.create.content.contraptions.behaviour.MovementContext;
import com.zurrtum.create.content.kinetics.deployer.DeployerBlockEntity;
import com.zurrtum.create.content.kinetics.deployer.DeployerMovementBehaviour;
import com.zurrtum.create.content.kinetics.deployer.DeployerPlayer;
import dev.servidorsurvival.compat.create.CreateMachines;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(DeployerMovementBehaviour.class)
abstract class DeployerMovementBehaviourMixin {
	@Inject(method = "activate", at = @At("HEAD"), cancellable = true)
	private void servidorsurvival$respectClaims(MovementContext context, BlockPos pos, DeployerPlayer player, DeployerBlockEntity.Mode mode,
			CallbackInfo info) {
		if (!CreateMachines.allowsDeployer(player.cast().getMainHandItem(), pos, target -> CreateMachines.allows(context, target))) {
			player.setBlockBreakingProgress(null);
			info.cancel();
		}
	}
}
