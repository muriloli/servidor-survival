package dev.servidorsurvival.bag;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Junta as pilhas iguais e põe a mochila em ordem de categoria. A barra fica como está. */
public final class BagSorter {
	private static final Comparator<ItemStack> ORDER = Comparator.<ItemStack>comparingInt(stack -> ItemCategory.of(stack).ordinal())
			.thenComparingInt(stack -> Item.getId(stack.getItem()))
			.thenComparing(Comparator.comparingInt(ItemStack::getCount).reversed());

	private BagSorter() {
	}

	public static void sort(ServerPlayer player) {
		if (player.isDeadOrDying() || player.isSpectator()) {
			return;
		}

		Inventory inventory = player.getInventory();
		List<ItemStack> stacks = new ArrayList<>();

		for (int position = 0; position < Bag.BAG_SIZE; position++) {
			merge(stacks, inventory.removeItemNoUpdate(Bag.slotAt(position)));
		}

		stacks.sort(ORDER);

		for (int position = 0; position < stacks.size(); position++) {
			inventory.setItem(Bag.slotAt(position), stacks.get(position));
		}

		inventory.setChanged();
	}

	private static void merge(List<ItemStack> stacks, ItemStack stack) {
		for (ItemStack target : stacks) {
			if (ItemStack.isSameItemSameComponents(target, stack)) {
				int moved = Math.min(stack.getCount(), target.getMaxStackSize() - target.getCount());

				if (moved > 0) {
					target.grow(moved);
					stack.shrink(moved);
				}
			}
		}

		if (!stack.isEmpty()) {
			stacks.add(stack);
		}
	}
}
