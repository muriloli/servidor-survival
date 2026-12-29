package dev.servidorsurvival.client.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.servidorsurvival.client.firearm.FirearmMotion;
import dev.servidorsurvival.client.firearm.FirearmMuzzle;
import dev.servidorsurvival.firearm.FirearmItem;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandRenderer.class)
abstract class ItemInHandRendererMixin {
	@Shadow
	private ItemStack mainHandItem;

	/** O jogo abaixa o item depois de cada uso, e isso esconderia o coice. */
	@Inject(method = "itemUsed", at = @At("HEAD"), cancellable = true)
	private void servidorsurvival$keepFirearmUp(InteractionHand hand, CallbackInfo info) {
		if (hand == InteractionHand.MAIN_HAND && mainHandItem.getItem() instanceof FirearmItem) {
			info.cancel();
		}
	}

	@Inject(method = "renderItem", at = @At("HEAD"))
	private void servidorsurvival$moveFirearm(LivingEntity mob, ItemStack stack, ItemDisplayContext type, PoseStack pose, SubmitNodeCollector collector,
			int lightCoords, CallbackInfo info) {
		if (type.firstPerson()) {
			FirearmMotion.apply(pose, mob, stack, type == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND);
		}
	}

	@Inject(method = "renderItem", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
	private void servidorsurvival$findMuzzle(LivingEntity mob, ItemStack stack, ItemDisplayContext type, PoseStack pose, SubmitNodeCollector collector,
			int lightCoords, CallbackInfo info, @Local ItemStackRenderState item) {
		if (type.firstPerson() && stack.getItem() instanceof FirearmItem) {
			FirearmMuzzle.captureFirstPerson(mob.getId(), item, pose);
		}
	}
}
