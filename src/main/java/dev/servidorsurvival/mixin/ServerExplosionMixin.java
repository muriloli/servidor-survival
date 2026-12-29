package dev.servidorsurvival.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.servidorsurvival.dungeon.world.DungeonDimension;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ServerExplosion;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ServerExplosion.class)
abstract class ServerExplosionMixin {
	@Shadow
	@Final
	private ServerLevel level;

	@ModifyReturnValue(method = "interactsWithBlocks", at = @At("RETURN"))
	private boolean servidorsurvival$spareDungeon(boolean interacts) {
		return interacts && !DungeonDimension.is(level);
	}
}
