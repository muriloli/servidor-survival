package dev.servidorsurvival.mixin.create;

import com.zurrtum.create.content.kinetics.belt.BeltBlock;
import com.zurrtum.create.content.kinetics.belt.BeltBlockEntity.CasingType;
import com.zurrtum.create.content.kinetics.belt.BeltPart;
import com.zurrtum.create.content.schematics.cannon.SchematicannonBlockEntity;
import dev.servidorsurvival.compat.create.CreateMachines;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SchematicannonBlockEntity.class)
abstract class SchematicannonBlockEntityMixin {
	@Inject(method = "shouldPlace", at = @At("HEAD"), cancellable = true)
	private void servidorsurvival$respectClaims(BlockPos pos, BlockState state, BlockEntity blockEntity, BlockState toReplace,
			BlockState toReplaceOther, boolean isNormalCube, CallbackInfoReturnable<Boolean> info) {
		if (!CreateMachines.allows((BlockEntity) (Object) this, pos)) {
			info.setReturnValue(false);
		}
	}

	// A esteira sai inteira de uma vez, a partir de uma das pontas.
	@Inject(method = "launchBelt", at = @At("HEAD"), cancellable = true)
	private void servidorsurvival$beltRespectingClaims(BlockPos target, BlockState state, int length, CasingType[] casings, CallbackInfo info) {
		BlockPos step = BeltBlock.nextSegmentPosition(state, BlockPos.ZERO, state.getValue(BeltBlock.PART) == BeltPart.START);

		for (int segment = 1; step != null && segment < length; segment++) {
			if (!CreateMachines.allows((BlockEntity) (Object) this, target.offset(step.multiply(segment)))) {
				info.cancel();
				return;
			}
		}
	}
}
