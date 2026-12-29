package dev.servidorsurvival.mixin.create;

import com.zurrtum.create.content.fluids.OpenEndedPipe;
import com.zurrtum.create.infrastructure.fluids.FluidStack;
import dev.servidorsurvival.compat.MachineClaims;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(OpenEndedPipe.class)
abstract class OpenEndedPipeMixin {
	@Shadow
	private Level world;
	@Shadow
	@Final
	private BlockPos pos;
	@Shadow
	@Final
	private BlockPos outputPos;

	@Inject(method = "removeFluidFromSpace", at = @At("HEAD"), cancellable = true)
	private void servidorsurvival$drainRespectingClaims(boolean simulate, CallbackInfoReturnable<FluidStack> info) {
		if (servidorsurvival$isBlocked()) {
			info.setReturnValue(FluidStack.EMPTY);
		}
	}

	@Inject(method = "provideFluidToSpace", at = @At("HEAD"), cancellable = true)
	private void servidorsurvival$pourRespectingClaims(FluidStack fluid, boolean simulate, CallbackInfoReturnable<Boolean> info) {
		if (servidorsurvival$isBlocked()) {
			info.setReturnValue(false);
		}
	}

	@Unique
	private boolean servidorsurvival$isBlocked() {
		return world != null && !MachineClaims.allows(world, pos, outputPos);
	}
}
