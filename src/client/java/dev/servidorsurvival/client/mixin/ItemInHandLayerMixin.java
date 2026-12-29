package dev.servidorsurvival.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.servidorsurvival.client.firearm.FirearmHold;
import dev.servidorsurvival.client.firearm.FirearmMuzzle;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandLayer.class)
abstract class ItemInHandLayerMixin<S extends ArmedEntityRenderState, M extends EntityModel<S>> extends RenderLayer<S, M> {
	private ItemInHandLayerMixin(RenderLayerParent<S, M> renderer) {
		super(renderer);
	}

	@Inject(method = "submitArmWithItem", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
	private void servidorsurvival$aimFirearm(S state, ItemStackRenderState item, ItemStack stack, HumanoidArm arm, PoseStack pose, SubmitNodeCollector collector,
			int lightCoords, CallbackInfo info) {
		if (!(getParentModel() instanceof HumanoidModel<?> model) || !FirearmHold.aim(state, model, arm, pose)) {
			FirearmHold.carry(state, arm, pose);
		} else if (state instanceof AvatarRenderState avatar) {
			FirearmMuzzle.captureHeld(avatar.id, item, pose);
		}
	}
}
