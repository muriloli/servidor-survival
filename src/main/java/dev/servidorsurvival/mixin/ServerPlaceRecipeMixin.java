package dev.servidorsurvival.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.servidorsurvival.bag.Bag;
import net.minecraft.recipebook.ServerPlaceRecipe;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ServerPlaceRecipe.class)
abstract class ServerPlaceRecipeMixin {
	@Shadow
	@Final
	private Inventory inventory;

	@ModifyReturnValue(method = "getAmountOfFreeSlotsInInventory", at = @At("RETURN"))
	private int servidorsurvival$freeSlotsWithExtra(int free) {
		return free + (int) Bag.extraItems(inventory).stream().filter(ItemStack::isEmpty).count();
	}
}
