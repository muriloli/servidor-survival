package dev.servidorsurvival.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.servidorsurvival.client.bag.BagScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Na mochila cada espaço muda de lugar conforme a página, e a posição de um {@link Slot} é fixa. */
@Mixin(AbstractContainerScreen.class)
abstract class AbstractContainerScreenMixin {
	@ModifyReturnValue(method = "getHoveredSlot", at = @At("RETURN"))
	private @Nullable Slot servidorsurvival$slotInBag(@Nullable Slot slot, @Local(argsOnly = true, ordinal = 0) double x, @Local(argsOnly = true, ordinal = 1) double y) {
		return (Object) this instanceof BagScreen bag ? bag.slotAt(x, y) : slot;
	}
}
