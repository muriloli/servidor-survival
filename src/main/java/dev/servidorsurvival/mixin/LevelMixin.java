package dev.servidorsurvival.mixin;

import dev.servidorsurvival.dungeon.world.DungeonDimension;
import dev.servidorsurvival.dungeon.world.Site;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Level.class)
abstract class LevelMixin {
	// Dentro da masmorra só o próprio mod muda blocos. Mobs, fogo e líquidos não avisam por evento.
	@Inject(method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z", at = @At("HEAD"), cancellable = true)
	private void servidorsurvival$protectDungeon(BlockPos pos, BlockState state, int flags, int depth, CallbackInfoReturnable<Boolean> info) {
		Level level = (Level) (Object) this;
		if (!level.isClientSide() && DungeonDimension.is(level) && !Site.isEditing()) {
			info.setReturnValue(false);
		}
	}
}
