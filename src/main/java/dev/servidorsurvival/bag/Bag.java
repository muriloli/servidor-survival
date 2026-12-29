package dev.servidorsurvival.bag;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.NonNullList;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/** Os espaços da mochila além dos 36 do jogo. Fazem parte do próprio inventário, logo depois do equipamento. */
public interface Bag {
	int EXTRA_SIZE = 85;
	/** Primeiro número de espaço em {@link Inventory}. */
	int FIRST_SLOT = Inventory.INVENTORY_SIZE + 7;
	int LAST_SLOT = FIRST_SLOT + EXTRA_SIZE - 1;
	/** Posição dos espaços extras na tela de inventário, depois da segunda mão. */
	int MENU_START = 46;
	int MENU_END = MENU_START + EXTRA_SIZE;
	int BAG_SIZE = Inventory.INVENTORY_SIZE - Inventory.SELECTION_SIZE + EXTRA_SIZE;

	NonNullList<ItemStack> servidorsurvival$extraItems();

	static NonNullList<ItemStack> extraItems(Inventory inventory) {
		return ((Bag) inventory).servidorsurvival$extraItems();
	}

	static boolean isExtra(int slot) {
		return slot >= FIRST_SLOT && slot <= LAST_SLOT;
	}

	/** Barra, mochila e espaços extras, sem o equipamento. As pilhas são as do inventário, não cópias. */
	static List<ItemStack> allItems(Inventory inventory) {
		List<ItemStack> items = new ArrayList<>(inventory.getNonEquipmentItems());
		items.addAll(extraItems(inventory));
		return items;
	}

	/** Número do espaço no inventário para a posição da mochila, contando depois da barra. */
	static int slotAt(int position) {
		int slot = position + Inventory.SELECTION_SIZE;
		return slot < Inventory.INVENTORY_SIZE ? slot : slot - Inventory.INVENTORY_SIZE + FIRST_SLOT;
	}
}
