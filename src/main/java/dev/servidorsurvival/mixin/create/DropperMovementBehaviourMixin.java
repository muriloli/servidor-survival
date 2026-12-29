package dev.servidorsurvival.mixin.create;

import com.zurrtum.create.api.contraption.dispenser.MountedDispenseBehavior;
import com.zurrtum.create.content.contraptions.behaviour.MovementContext;
import com.zurrtum.create.content.contraptions.behaviour.dispenser.DropperMovementBehaviour;
import dev.servidorsurvival.compat.create.CreateMachines;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** O dispensador e o liberador móveis agem no bloco à frente, e não no lugar por onde passam. */
@Mixin(DropperMovementBehaviour.class)
abstract class DropperMovementBehaviourMixin {
	@Inject(method = "visitNewPosition", at = @At("HEAD"), cancellable = true)
	private void servidorsurvival$respectClaims(MovementContext context, BlockPos pos, CallbackInfo info) {
		if (context.world.isClientSide()) {
			return;
		}

		Direction facing = MountedDispenseBehavior.getClosestFacingDirection(MountedDispenseBehavior.getDispenserNormal(context));

		if (!CreateMachines.allows(context, pos.relative(facing))) {
			info.cancel();
		}
	}
}
