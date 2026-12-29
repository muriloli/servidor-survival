package dev.servidorsurvival.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.servidorsurvival.client.firearm.FirearmControls;
import dev.servidorsurvival.firearm.FirearmItem;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LocalPlayer.class)
abstract class LocalPlayerMixin {
	@ModifyReturnValue(method = "isSlowDueToUsingItem", at = @At("RETURN"))
	private boolean servidorsurvival$dontSprintWithBusyFirearm(boolean slow) {
		return slow || FirearmControls.isBusy((LocalPlayer) (Object) this);
	}

	/** Quem já está mirando anda devagar pelo próprio jogo. */
	@ModifyReturnValue(method = "modifyInput", at = @At("RETURN"))
	private Vec2 servidorsurvival$slowBusyFirearm(Vec2 input) {
		LocalPlayer player = (LocalPlayer) (Object) this;
		boolean slow = FirearmControls.isBusy(player) && !player.isUsingItem() && !player.isPassenger();
		return slow && player.getMainHandItem().getItem() instanceof FirearmItem gun ? input.scale(gun.firearm().usingSpeed()) : input;
	}
}
