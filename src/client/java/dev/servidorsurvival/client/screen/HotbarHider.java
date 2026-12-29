package dev.servidorsurvival.client.screen;

import dev.servidorsurvival.client.ClientState;
import dev.servidorsurvival.client.compat.SpellCasting;
import dev.servidorsurvival.client.mixin.KeyMappingAccessor;
import dev.servidorsurvival.network.ServerPayloads;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/** Desce a hotbar para fora da tela depois de um tempo sem uso. As barras acima dela ocupam o lugar que sobra. */
public final class HotbarHider {
	private static final int HEIGHT = 22;
	private static final float SLIDE_PER_TICK = 0.25F;

	private static final List<Identifier> BARS = List.of(VanillaHudElements.ARMOR_BAR, VanillaHudElements.HEALTH_BAR, VanillaHudElements.FOOD_BAR,
			VanillaHudElements.AIR_BAR, VanillaHudElements.MOUNT_HEALTH, VanillaHudElements.INFO_BAR, VanillaHudElements.EXPERIENCE_LEVEL);

	private static final Item[] items = new Item[Inventory.getSelectionSize() + 1];
	private static @Nullable LocalPlayer player;
	private static int slot;
	private static int heldCount;
	private static int level;
	private static long balance;

	private static int idleTicks;
	private static float previousHidden;
	private static float hidden;

	private HotbarHider() {
	}

	public static void register(int visibleSeconds) {
		if (visibleSeconds == 0) {
			return;
		}

		HudElementRegistry.replaceElement(VanillaHudElements.HOTBAR, HotbarHider::sliding);
		BARS.forEach(bar -> HudElementRegistry.replaceElement(bar, HotbarHider::lowering));
		ClientTickEvents.START_CLIENT_TICK.register(client -> tick(client, visibleSeconds * 20));
	}

	public static boolean isHidden() {
		return hidden == 1;
	}

	static HudElement sliding(HudElement element) {
		HudElement lowered = lowering(element);
		return (graphics, delta) -> {
			if (amount(delta) < 1) {
				lowered.extractRenderState(graphics, delta);
			}
		};
	}

	private static HudElement lowering(HudElement element) {
		return (graphics, delta) -> {
			graphics.pose().pushMatrix();
			graphics.pose().translate(0, amount(delta) * HEIGHT);
			element.extractRenderState(graphics, delta);
			graphics.pose().popMatrix();
		};
	}

	private static float amount(DeltaTracker delta) {
		return Mth.lerp(delta.getGameTimeDeltaPartialTick(true), previousHidden, hidden);
	}

	private static void tick(Minecraft client, int visibleTicks) {
		if (client.player == null) {
			player = null;
			return;
		}

		idleTicks = changed(client.player) || slotKeyPressed(client) || SpellCasting.isCasting(client.player) ? 0 : idleTicks + 1;
		previousHidden = hidden;
		hidden = Mth.clamp(hidden + (idleTicks > visibleTicks ? SLIDE_PER_TICK : -SLIDE_PER_TICK), 0, 1);
	}

	/**
	 * A quantidade só conta para o item na mão: ao construir ela interessa, mas minerar enche outros espaços
	 * o tempo todo. O desgaste da ferramenta também fica de fora.
	 */
	private static boolean changed(LocalPlayer current) {
		Inventory inventory = current.getInventory();
		ItemStack held = inventory.getSelectedItem();
		boolean changed = current != player || inventory.getSelectedSlot() != slot || held.getCount() != heldCount;
		player = current;
		slot = inventory.getSelectedSlot();
		heldCount = held.getCount();

		for (int i = 0; i < items.length; i++) {
			Item item = (i < Inventory.getSelectionSize() ? inventory.getItem(i) : current.getOffhandItem()).getItem();
			changed |= item != items[i];
			items[i] = item;
		}

		ServerPayloads.Profile profile = ClientState.profile();

		if (profile != null) {
			changed |= profile.level() != level || profile.balance() != balance;
			level = profile.level();
			balance = profile.balance();
		}

		return changed;
	}

	/** Conta os cliques antes de o jogo consumi-los no tick, para não perder um toque rápido. */
	private static boolean slotKeyPressed(Minecraft client) {
		for (KeyMapping key : client.options.keyHotbarSlots) {
			if (((KeyMappingAccessor) key).servidorsurvival$clickCount() > 0) {
				return true;
			}
		}

		return false;
	}
}
