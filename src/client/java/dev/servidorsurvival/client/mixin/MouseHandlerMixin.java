package dev.servidorsurvival.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.servidorsurvival.client.firearm.FirearmControls;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(MouseHandler.class)
abstract class MouseHandlerMixin {
	/** Com a visão aproximada, o mesmo movimento do mouse pareceria mais rápido. */
	@WrapOperation(method = "turnPlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"))
	private void servidorsurvival$steadyAim(LocalPlayer player, double yaw, double pitch, Operation<Void> turn) {
		float zoom = FirearmControls.zoom(player);
		turn.call(player, yaw / zoom, pitch / zoom);
	}
}
