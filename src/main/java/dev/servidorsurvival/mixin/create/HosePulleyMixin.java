package dev.servidorsurvival.mixin.create;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.zurrtum.create.api.behaviour.BlockEntityBehaviour;
import com.zurrtum.create.content.fluids.transfer.FluidFillingBehaviour;
import com.zurrtum.create.content.fluids.transfer.FluidManipulationBehaviour;
import dev.servidorsurvival.compat.create.CreateMachines;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A polia de mangueira se espalha pelo líquido até um raio máximo. Terreno alheio conta como fora do raio. */
@Mixin({FluidManipulationBehaviour.class, FluidFillingBehaviour.class})
abstract class HosePulleyMixin {
	@WrapOperation(method = {"search", "tryDeposit"}, at = @At(value = "INVOKE",
			target = "Lnet/minecraft/core/BlockPos;distSqr(Lnet/minecraft/core/Vec3i;)D"))
	private double servidorsurvival$respectClaims(BlockPos target, Vec3i root, Operation<Double> original) {
		boolean allowed = CreateMachines.allows(((BlockEntityBehaviour<?>) (Object) this).blockEntity, target);
		return allowed ? original.call(target, root) : Double.MAX_VALUE;
	}
}
