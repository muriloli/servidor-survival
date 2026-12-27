package dev.servidorsurvival.market;

import dev.servidorsurvival.Refusal;
import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.mixin.PlayerListAccessor;
import dev.servidorsurvival.network.Requests;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.IntConsumer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/** Leva itens das entregas pendentes ao inventário e guarda de volta o que não couber. */
public final class Deliveries {
	private static final int BATCH = 36;

	private Deliveries() {
	}

	/** {@code onDone} recebe quantos itens continuam pendentes. */
	public static void claim(ServerPlayer player, IntConsumer onDone) {
		UUID owner = player.getUUID();

		if (receiver(player) == null) {
			Requests.refuse(player, new Refusal("delivery_while_dead"));
			return;
		}

		Requests.execute(player, connection -> Mailbox.take(connection, owner, BATCH), items -> {
			ServerPlayer receiver = receiver(player);
			List<StoredItem> leftovers = new ArrayList<>();

			for (StoredItem item : items) {
				ItemStack stack = receiver == null ? null : ItemStorage.load(item, receiver.registryAccess()).orElse(null);

				if (stack == null) {
					leftovers.add(item);
				} else if (!receiver.getInventory().add(stack) || !stack.isEmpty()) {
					leftovers.add(ItemStorage.store(stack, receiver.registryAccess()));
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

	/** Divide uma quantidade em pilhas que cabem no inventário. */
	public static List<ItemStack> split(ItemStack item, int amount) {
		List<ItemStack> stacks = new ArrayList<>();

		for (int left = amount; left > 0; left -= item.getMaxStackSize()) {
			stacks.add(item.copyWithCount(Math.min(left, item.getMaxStackSize())));
		}

		return stacks;
	}

	/** Devolve um item que saiu do inventário para um pedido que falhou. */
	public static void giveBack(ServerPlayer player, ItemStack stack) {
		ServerPlayer receiver = receiver(player);

		if (receiver != null && receiver.getInventory().add(stack) && stack.isEmpty()) {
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
		ServerPlayer current = current(player);

		if (current != null) {
			((PlayerListAccessor) current.level().getServer().getPlayerList()).servidorsurvival$save(current);
		}
	}

	/** Quem morreu não recebe: aquele inventário é descartado ao renascer. */
	private static @Nullable ServerPlayer receiver(ServerPlayer player) {
		ServerPlayer current = current(player);
		return current == null || current.isDeadOrDying() ? null : current;
	}

	/** Renascer cria outro {@link ServerPlayer}, então o do pedido pode já não valer. */
	private static @Nullable ServerPlayer current(ServerPlayer player) {
		ServerPlayer current = player.level().getServer().getPlayerList().getPlayer(player.getUUID());
		return current == null || current.hasDisconnected() ? null : current;
	}
}
