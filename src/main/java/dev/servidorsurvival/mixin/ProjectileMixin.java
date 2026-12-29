package dev.servidorsurvival.mixin;

import dev.servidorsurvival.dungeon.play.Guard;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Projectile.class)
abstract class ProjectileMixin {
	@Inject(method = "onHitBlock", at = @At("HEAD"))
	private void servidorsurvival$hitDungeonProp(BlockHitResult hit, CallbackInfo info) {
		Projectile projectile = (Projectile) (Object) this;
		if (projectile.getOwner() instanceof ServerPlayer owner) {
			Guard.shot(owner, hit.getBlockPos(), Math.max(2, projectile.getDeltaMovement().length() * 2));
		}
	}
}
