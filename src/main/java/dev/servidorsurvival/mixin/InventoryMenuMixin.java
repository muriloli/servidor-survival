package dev.servidorsurvival.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.servidorsurvival.bag.Bag;
import dev.servidorsurvival.bag.BagSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Prioridade menor que a do Trinkets (500): ele tira e recoloca os próprios espaços, que por isso precisam ficar no fim da lista.
@Mixin(value = InventoryMenu.class, priority = 400)
abstract class InventoryMenuMixin extends AbstractContainerMenu {
	private InventoryMenuMixin(@Nullable MenuType<?> menuType, int containerId) {
		super(menuType, containerId);
	}

	@Inject(method = "<init>", at = @At("RETURN"))
	private void servidorsurvival$addExtraSlots(Inventory inventory, boolean active, Player owner, CallbackInfo info) {
		for (int slot = Bag.FIRST_SLOT; slot <= Bag.LAST_SLOT; slot++) {
			addSlot(new BagSlot(inventory, slot));
		}
	}

	@WrapOperation(method = "quickMoveStack", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/inventory/InventoryMenu;moveItemStackTo(Lnet/minecraft/world/item/ItemStack;IIZ)Z"))
	private boolean servidorsurvival$quickMoveWithExtra(InventoryMenu menu, ItemStack stack, int start, int end, boolean backwards,
			Operation<Boolean> original, @Local(argsOnly = true) int clicked) {
		if (start != InventoryMenu.INV_SLOT_START) {
			return original.call(menu, stack, start, end, backwards);
		} else if (clicked >= Bag.MENU_START && clicked < Bag.MENU_END) {
			return servidorsurvival$wear(stack) || original.call(menu, stack, InventoryMenu.USE_ROW_SLOT_START, InventoryMenu.USE_ROW_SLOT_END, false);
		}

		boolean moved = original.call(menu, stack, start, end, backwards);
		return !stack.isEmpty() && moveItemStackTo(stack, Bag.MENU_START, Bag.MENU_END, false) || moved;
	}

	/** Os espaços de outros mods, como os do Trinkets, só conhecem os itens dos espaços do jogo. */
	@Unique
	private boolean servidorsurvival$wear(ItemStack stack) {
		for (int i = Bag.MENU_END; i < slots.size(); i++) {
			Slot slot = slots.get(i);

			if (!slot.hasItem() && slot.mayPlace(stack) && moveItemStackTo(stack, i, i + 1, false)) {
				return true;
			}
		}

		return false;
	}
}
