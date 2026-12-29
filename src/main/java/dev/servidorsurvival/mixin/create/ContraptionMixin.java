package dev.servidorsurvival.mixin.create;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.zurrtum.create.AllBlocks;
import com.zurrtum.create.api.contraption.storage.item.MountedItemStorage;
import com.zurrtum.create.content.contraptions.Contraption;
import com.zurrtum.create.content.contraptions.MountedStorageManager;
import com.zurrtum.create.content.contraptions.StructureTransform;
import com.zurrtum.create.content.trains.entity.CarriageContraption;
import dev.servidorsurvival.compat.MachineClaims;
import dev.servidorsurvival.compat.create.MachineOrigin;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.world.Containers;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Contraption.class)
abstract class ContraptionMixin implements MachineOrigin {
	@Unique
	private static final String ORIGIN = "servidorsurvival:origin";

	@Shadow
	public BlockPos anchor;
	@Shadow
	protected MountedStorageManager storage;
	@Unique
	private @Nullable GlobalPos servidorsurvival$origin;

	@Override
	public void servidorsurvival$setOrigin(Level level, BlockPos pos) {
		servidorsurvival$origin = GlobalPos.of(level.dimension(), pos.immutable());
	}

	@Override
	public boolean servidorsurvival$allows(Level level, BlockPos target) {
		return servidorsurvival$origin == null
				? MachineClaims.allows(level, anchor, target)
				: MachineClaims.allows(servidorsurvival$origin, level, target);
	}

	@Inject(method = "write", at = @At("TAIL"))
	private void servidorsurvival$saveOrigin(ValueOutput output, boolean spawnPacket, CallbackInfo info) {
		if (!spawnPacket) {
			output.storeNullable(ORIGIN, GlobalPos.CODEC, servidorsurvival$origin);
		}
	}

	@Inject(method = "read", at = @At("TAIL"))
	private void servidorsurvival$loadOrigin(Level level, ValueInput input, boolean spawnData, CallbackInfo info) {
		servidorsurvival$origin = input.read(ORIGIN, GlobalPos.CODEC).orElse(null);
	}

	/** Ao montar, bloco de terreno alheio não pode ser arrancado do lugar. */
	@WrapOperation(method = "moveBlock", at = @At(value = "INVOKE",
			target = "Lcom/zurrtum/create/content/contraptions/Contraption;movementAllowed(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)Z"))
	private boolean servidorsurvival$assembleRespectingClaims(Contraption contraption, BlockState state, Level level, BlockPos pos,
			Operation<Boolean> original) {
		if (servidorsurvival$origin == null) {
			servidorsurvival$setOrigin(level, anchor);
		}

		return original.call(contraption, state, level, pos) && servidorsurvival$allows(level, pos);
	}

	/** Ao desmontar, o que cairia em terreno alheio vira item, como o Create já faz quando encontra um bloco indestrutível. */
	@WrapOperation(method = "addBlocksToWorld", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/level/block/state/BlockState;getDestroySpeed(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)F"))
	private float servidorsurvival$disassembleRespectingClaims(BlockState state, BlockGetter getter, BlockPos target, Operation<Float> original,
			@Local(argsOnly = true) Level level, @Local(argsOnly = true) StructureTransform transform, @Local StructureBlockInfo block) {
		if (servidorsurvival$allows(level, target) || servidorsurvival$isParkedNear(level, transform.apply(BlockPos.ZERO), target)) {
			return original.call(state, getter, target);
		}

		MountedItemStorage items = storage.getAllItemStorages().get(block.pos());

		if (items != null) {
			Containers.dropContents(level, target, items);
			items.clearContent();
		}

		return -1;
	}

	/** Trilho de trem e montador de carrinho só existem em um terreno se alguém com acesso os colocou, então o ponto de parada também vale. */
	@Unique
	private boolean servidorsurvival$isParkedNear(Level level, BlockPos stop, BlockPos target) {
		boolean parked = (Object) this instanceof CarriageContraption || level.getBlockState(stop).is(AllBlocks.CART_ASSEMBLER);
		return parked && MachineClaims.allows(level, stop, target);
	}
}
