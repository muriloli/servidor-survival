package dev.servidorsurvival.client.mixin;

import dev.servidorsurvival.client.aura.AuraLooks;
import dev.servidorsurvival.client.aura.ForgedItemState;
import dev.servidorsurvival.client.aura.HandAuras;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemModelResolver.class)
abstract class ItemModelResolverMixin {
	@Inject(method = "updateForTopItem", at = @At("TAIL"))
	private void servidorsurvival$rememberForge(ItemStackRenderState output, ItemStack item, ItemDisplayContext displayContext, @Nullable Level level,
			@Nullable ItemOwner owner, int seed, CallbackInfo info) {
		if (owner != null && HandAuras.isHand(displayContext)) {
			((ForgedItemState) output).servidorsurvival$setForge(AuraLooks.of(item).orElse(null), owner.asLivingEntity());
		}
	}
}
