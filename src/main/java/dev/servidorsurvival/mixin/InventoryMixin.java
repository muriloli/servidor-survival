package dev.servidorsurvival.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.servidorsurvival.bag.Bag;
import java.util.function.Predicate;
import net.minecraft.core.Holder;
import net.minecraft.core.NonNullList;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.ItemStackWithSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.StackedItemContents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Os espaços extras ficam no inventário do jogo para que morte, receitas, mercado e outros mods já saibam lidar com eles. */
@Mixin(Inventory.class)
abstract class InventoryMixin implements Bag {
	@Shadow
	@Final
	public Player player;

	@Unique
	private final NonNullList<ItemStack> servidorsurvival$extra = NonNullList.withSize(Bag.EXTRA_SIZE, ItemStack.EMPTY);

	@Shadow
	protected abstract boolean hasRemainingSpaceForItem(ItemStack slotItemStack, ItemStack newItemStack);

	@Override
	public NonNullList<ItemStack> servidorsurvival$extraItems() {
		return servidorsurvival$extra;
	}

	@Unique
	private int servidorsurvival$orExtra(int slot, Predicate<ItemStack> wanted) {
		if (slot != Inventory.NOT_FOUND_INDEX) {
			return slot;
		}

		for (int i = 0; i < Bag.EXTRA_SIZE; i++) {
			if (wanted.test(servidorsurvival$extra.get(i))) {
				return Bag.FIRST_SLOT + i;
			}
		}

		return Inventory.NOT_FOUND_INDEX;
	}

	@ModifyReturnValue(method = "getFreeSlot", at = @At("RETURN"))
	private int servidorsurvival$freeExtra(int slot) {
		return servidorsurvival$orExtra(slot, ItemStack::isEmpty);
	}

	@ModifyReturnValue(method = "getSlotWithRemainingSpace", at = @At("RETURN"))
	private int servidorsurvival$extraWithSpace(int slot, @Local(argsOnly = true) ItemStack added) {
		return servidorsurvival$orExtra(slot, stack -> hasRemainingSpaceForItem(stack, added));
	}

	@ModifyReturnValue(method = "findSlotMatchingItem", at = @At("RETURN"))
	private int servidorsurvival$matchingExtra(int slot, @Local(argsOnly = true) ItemStack wanted) {
		return servidorsurvival$orExtra(slot, stack -> !stack.isEmpty() && ItemStack.isSameItemSameComponents(wanted, stack));
	}

	@ModifyReturnValue(method = "findSlotMatchingCraftingIngredient", at = @At("RETURN"))
	private int servidorsurvival$ingredientInExtra(int slot, @Local(argsOnly = true) Holder<Item> item, @Local(argsOnly = true) ItemStack existing) {
		return servidorsurvival$orExtra(slot, stack -> !stack.isEmpty() && stack.is(item) && Inventory.isUsableForCrafting(stack)
				&& (existing.isEmpty() || ItemStack.isSameItemSameComponents(existing, stack)));
	}

	@WrapOperation(method = {"add(ILnet/minecraft/world/item/ItemStack;)Z", "pickSlot", "addAndPickItem"},
			at = @At(value = "INVOKE", target = "Lnet/minecraft/core/NonNullList;set(ILjava/lang/Object;)Ljava/lang/Object;"))
	private Object servidorsurvival$setExtra(NonNullList<ItemStack> items, int slot, Object stack, Operation<Object> original) {
		return Bag.isExtra(slot) ? servidorsurvival$extra.set(slot - Bag.FIRST_SLOT, (ItemStack) stack) : original.call(items, slot, stack);
	}

	@WrapOperation(method = {"add(ILnet/minecraft/world/item/ItemStack;)Z", "pickSlot"},
			at = @At(value = "INVOKE", target = "Lnet/minecraft/core/NonNullList;get(I)Ljava/lang/Object;"))
	private Object servidorsurvival$getExtra(NonNullList<ItemStack> items, int slot, Operation<Object> original) {
		return Bag.isExtra(slot) ? servidorsurvival$extra.get(slot - Bag.FIRST_SLOT) : original.call(items, slot);
	}

	@ModifyReturnValue(method = "getItem", at = @At("RETURN"))
	private ItemStack servidorsurvival$extraItem(ItemStack original, @Local(argsOnly = true) int slot) {
		return Bag.isExtra(slot) ? servidorsurvival$extra.get(slot - Bag.FIRST_SLOT) : original;
	}

	@Inject(method = "setItem", at = @At("TAIL"))
	private void servidorsurvival$setExtraItem(int slot, ItemStack stack, CallbackInfo info) {
		if (Bag.isExtra(slot)) {
			servidorsurvival$extra.set(slot - Bag.FIRST_SLOT, stack);
		}
	}

	@Inject(method = "removeItem(II)Lnet/minecraft/world/item/ItemStack;", at = @At("HEAD"), cancellable = true)
	private void servidorsurvival$removeFromExtra(int slot, int count, CallbackInfoReturnable<ItemStack> info) {
		if (Bag.isExtra(slot)) {
			info.setReturnValue(ContainerHelper.removeItem(servidorsurvival$extra, slot - Bag.FIRST_SLOT, count));
		}
	}

	@Inject(method = "removeItem(Lnet/minecraft/world/item/ItemStack;)V", at = @At("HEAD"), cancellable = true)
	private void servidorsurvival$removeExtraStack(ItemStack stack, CallbackInfo info) {
		for (int i = 0; i < Bag.EXTRA_SIZE; i++) {
			if (!stack.isEmpty() && servidorsurvival$extra.get(i) == stack) {
				servidorsurvival$extra.set(i, ItemStack.EMPTY);
				info.cancel();
				return;
			}
		}
	}

	@Inject(method = "removeItemNoUpdate", at = @At("HEAD"), cancellable = true)
	private void servidorsurvival$takeExtra(int slot, CallbackInfoReturnable<ItemStack> info) {
		if (Bag.isExtra(slot)) {
			info.setReturnValue(servidorsurvival$extra.set(slot - Bag.FIRST_SLOT, ItemStack.EMPTY));
		}
	}

	@ModifyReturnValue(method = "getContainerSize", at = @At("RETURN"))
	private int servidorsurvival$sizeWithExtra(int size) {
		return size + Bag.EXTRA_SIZE;
	}

	@ModifyReturnValue(method = "isEmpty", at = @At("RETURN"))
	private boolean servidorsurvival$emptyWithExtra(boolean empty) {
		return empty && servidorsurvival$extra.stream().allMatch(ItemStack::isEmpty);
	}

	@Inject(method = "tick", at = @At("TAIL"))
	private void servidorsurvival$tickExtra(CallbackInfo info) {
		for (ItemStack stack : servidorsurvival$extra) {
			if (!stack.isEmpty()) {
				stack.inventoryTick(player.level(), player, null);
			}
		}
	}

	@Inject(method = "clearContent", at = @At("TAIL"))
	private void servidorsurvival$clearExtra(CallbackInfo info) {
		servidorsurvival$extra.clear();
	}

	@Inject(method = "dropAll", at = @At("HEAD"))
	private void servidorsurvival$dropExtra(CallbackInfo info) {
		for (int i = 0; i < Bag.EXTRA_SIZE; i++) {
			ItemStack stack = servidorsurvival$extra.set(i, ItemStack.EMPTY);

			if (!stack.isEmpty()) {
				player.drop(stack, true, false);
			}
		}
	}

	@Inject(method = "fillStackedContents", at = @At("TAIL"))
	private void servidorsurvival$countExtra(StackedItemContents contents, CallbackInfo info) {
		servidorsurvival$extra.forEach(contents::accountSimpleStack);
	}

	@Inject(method = "save", at = @At("TAIL"))
	private void servidorsurvival$saveExtra(ValueOutput.TypedOutputList<ItemStackWithSlot> output, CallbackInfo info) {
		for (int i = 0; i < Bag.EXTRA_SIZE; i++) {
			ItemStack stack = servidorsurvival$extra.get(i);

			if (!stack.isEmpty()) {
				output.add(new ItemStackWithSlot(Bag.FIRST_SLOT + i, stack));
			}
		}
	}

	@Inject(method = "load", at = @At("TAIL"))
	private void servidorsurvival$loadExtra(ValueInput.TypedInputList<ItemStackWithSlot> input, CallbackInfo info) {
		servidorsurvival$extra.clear();

		for (ItemStackWithSlot item : input) {
			if (Bag.isExtra(item.slot())) {
				servidorsurvival$extra.set(item.slot() - Bag.FIRST_SLOT, item.stack());
			}
		}
	}
}
