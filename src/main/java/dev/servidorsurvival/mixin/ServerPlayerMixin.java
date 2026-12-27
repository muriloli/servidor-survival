package dev.servidorsurvival.mixin;

import dev.servidorsurvival.season.SeasonService;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.portal.TeleportTransition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerPlayer.class)
abstract class ServerPlayerMixin {
	// A Fabric API só avisa depois da troca de dimensão, e aqui é preciso impedir antes.
	@Inject(method = "teleport(Lnet/minecraft/world/level/portal/TeleportTransition;)Lnet/minecraft/server/level/ServerPlayer;", at = @At("HEAD"), cancellable = true)
	private void servidorsurvival$blockClosedDimension(TeleportTransition transition, CallbackInfoReturnable<ServerPlayer> info) {
		if (SeasonService.blocksEntry((ServerPlayer) (Object) this, transition.newLevel())) {
			info.setReturnValue(null);
		}
	}
}
