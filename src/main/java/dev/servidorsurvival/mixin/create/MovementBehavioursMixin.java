package dev.servidorsurvival.mixin.create;

import com.zurrtum.create.content.contraptions.actors.harvester.HarvesterMovementBehaviour;
import com.zurrtum.create.content.contraptions.actors.plough.PloughMovementBehaviour;
import com.zurrtum.create.content.contraptions.actors.roller.RollerMovementBehaviour;
import com.zurrtum.create.content.contraptions.behaviour.MovementContext;
import com.zurrtum.create.content.kinetics.base.BlockBreakingMovementBehaviour;
import dev.servidorsurvival.compat.create.CreateMachines;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Ferramentas presas em estruturas móveis. A interface portátil fica de fora, para o trem poder descarregar em outro terreno. */
@Mixin({BlockBreakingMovementBehaviour.class, PloughMovementBehaviour.class, RollerMovementBehaviour.class,
		HarvesterMovementBehaviour.class})
abstract class MovementBehavioursMixin {
	@Inject(method = "visitNewPosition", at = @At("HEAD"), cancellable = true)
	private void servidorsurvival$respectClaims(MovementContext context, BlockPos pos, CallbackInfo info) {
		if (!CreateMachines.allows(context, pos)) {
			info.cancel();
		}
	}
}
