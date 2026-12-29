package dev.servidorsurvival.client.mixin;

import dev.servidorsurvival.client.firearm.FirearmControls;
import dev.servidorsurvival.client.firearm.FirearmHold;
import dev.servidorsurvival.firearm.FirearmItem;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AvatarRenderer.class)
abstract class AvatarRendererMixin {
	/** Descarregada, a arma aponta para o chão, como a besta. A gatling fica sempre no quadril. */
	@Inject(method = "getArmPose(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/InteractionHand;)Lnet/minecraft/client/model/HumanoidModel$ArmPose;",
			at = @At("HEAD"), cancellable = true)
	private static void servidorsurvival$holdFirearm(Avatar avatar, ItemStack stack, InteractionHand hand, CallbackInfoReturnable<HumanoidModel.ArmPose> info) {
		if (hand != InteractionHand.MAIN_HAND || avatar.swinging || !(stack.getItem() instanceof FirearmItem gun)) {
			return;
		}

		boolean reloading = FirearmControls.isReloading(avatar);

		if (reloading && !gun.firearm().automatic()) {
			info.setReturnValue(HumanoidModel.ArmPose.CROSSBOW_CHARGE);
		} else if (FirearmItem.rounds(stack) > 0 || gun.firearm().automatic() || FirearmItem.isAiming(avatar)) {
			info.setReturnValue(FirearmHold.READY);
		}
	}

	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V", at = @At("TAIL"))
	private void servidorsurvival$turnBody(Avatar avatar, AvatarRenderState state, float partialTicks, CallbackInfo info) {
		FirearmHold.timeReload(avatar, state);
		FirearmHold.turnBody(state);
	}
}
