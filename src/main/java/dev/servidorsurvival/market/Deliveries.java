package dev.servidorsurvival.market;

import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.mixin.PlayerListAccessor;
import dev.servidorsurvival.network.Requests;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.IntConsumer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** Leva itens das entregas pendentes ao inventário e guarda de volta o que não couber. */
public final class Deliveries {
	private static final int BATCH = 36;

	private Deliveries() {
	}

	/** {@code onDone} recebe quantos itens continuam pendentes. */
	public static void claim(ServerPlayer player, IntConsumer onDone) {
		UUID owner = player.getUUID();

		Requests.execute(player, connection -> Mailbox.take(connection, owner, BATCH), items -> {
			List<StoredItem> leftovers = new ArrayList<>();

			for (StoredItem item : items) {
				ItemStack stack = player.hasDisconnected() ? null : ItemStorage.load(item, player.registryAccess()).orElse(null);

				if (stack == null) {
					leftovers.add(item);
				} else if (!player.getInventory().add(stack) || !stack.isEmpty()) {
					leftovers.add(ItemStorage.store(stack, player.registryAccess()));
				}
			}

			save(player);

			Requests.execute(player, connection -> {
				for (StoredItem item : leftovers) {
					Mailbox.add(connection, owner, item, "did_not_fit", Instant.now());
				}

				return Mailbox.count(connection, owner);
			}, onDone::accept);
		});
	}

	/** Devolve um item que saiu do inventário para um pedido que falhou. */
	public static void giveBack(ServerPlayer player, ItemStack stack) {
		if (!player.hasDisconnected() && player.getInventory().add(stack) && stack.isEmpty()) {
			return;
		}

		StoredItem item = ItemStorage.store(stack, player.registryAccess());
		UUID owner = player.getUUID();

		ServidorSurvival.database().transaction(connection -> {
			Mailbox.add(connection, owner, item, "returned", Instant.now());
			return null;
		}).exceptionally(error -> {
			ServidorSurvival.LOGGER.error("Item {} x{} de {} não pôde ser devolvido", item.itemId(), item.count(), owner, error);
			return null;
		});
	}

	// O banco grava na hora e o jogador só de tempos em tempos: sem isto, uma queda duplicaria ou perderia o item.
	public static void save(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();

		if (!player.hasDisconnected()) {
			((PlayerListAccessor) server.getPlayerList()).servidorsurvival$save(player);
		}
	}
}
