package dev.servidorsurvival.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.servidorsurvival.client.aura.ForgedItemState;
import dev.servidorsurvival.client.aura.HandAuras;
import dev.servidorsurvival.forge.AuraLook;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemStackRenderState.class)
abstract class ItemStackRenderStateMixin implements ForgedItemState {
	@Shadow
	ItemDisplayContext displayContext;

	@Unique
	private @Nullable AuraLook servidorsurvival$look;
	@Unique
	private @Nullable LivingEntity servidorsurvival$holder;

	@Override
	public void servidorsurvival$setForge(@Nullable AuraLook look, @Nullable LivingEntity holder) {
		servidorsurvival$look = look;
		servidorsurvival$holder = holder;
	}

	@Inject(method = "clear", at = @At("HEAD"))
	private void servidorsurvival$forget(CallbackInfo info) {
		servidorsurvival$setForge(null, null);
	}

	@Inject(method = "submit", at = @At("TAIL"))
	private void servidorsurvival$drawAura(PoseStack poseStack, SubmitNodeCollector collector, int light, int overlay, int outline, CallbackInfo info) {
		if (servidorsurvival$look != null && servidorsurvival$holder != null) {
			HandAuras.submit((ItemStackRenderState) (Object) this, displayContext, servidorsurvival$look, servidorsurvival$holder, poseStack, collector);
		}
	}
}
