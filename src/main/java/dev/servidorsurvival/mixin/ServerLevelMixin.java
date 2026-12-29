package dev.servidorsurvival.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.servidorsurvival.dungeon.world.DungeonDimension;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(ServerLevel.class)
abstract class ServerLevelMixin {
	// Nada cresce, derrete ou pega fogo sozinho dentro da masmorra.
	@WrapMethod(method = "tickChunk")
	private void servidorsurvival$freezeDungeon(LevelChunk chunk, int tickSpeed, Operation<Void> original) {
		original.call(chunk, DungeonDimension.is((ServerLevel) (Object) this) ? 0 : tickSpeed);
	}
}
