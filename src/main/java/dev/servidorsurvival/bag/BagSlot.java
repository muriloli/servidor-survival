package dev.servidorsurvival.bag;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

/** Só a tela da mochila mostra estes espaços: para as outras, como a do modo criativo, eles não existem. */
public final class BagSlot extends Slot {
	public BagSlot(Inventory inventory, int slot) {
		super(inventory, slot, 0, 0);
	}

	@Override
	public boolean isActive() {
		return false;
	}
}
