package dev.servidorsurvival.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.entity.player.Inventory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** O caixão do Twilight guarda só os espaços do jogo, mas apaga todos. Os da mochila ficam de fora e caem no chão, como em qualquer morte. */
@Pseudo
@Mixin(targets = "twilightforest.listeners.CharmEventListeners", remap = false)
abstract class KeepsakeCasketMixin {
	@ModifyExpressionValue(method = "stockKeepsakeCasket", at = @At(value = "INVOKE", ordinal = 0,
			target = "Lnet/minecraft/world/entity/player/Inventory;getContainerSize()I"))
	private static int servidorsurvival$keepBag(int size) {
		return Math.min(size, Inventory.INVENTORY_SIZE + Inventory.EQUIPMENT_SLOT_MAPPING.size());
	}
}
