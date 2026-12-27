package dev.servidorsurvival.contract;

import dev.servidorsurvival.Refusal;
import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.config.ContractRules;
import dev.servidorsurvival.market.Deliveries;
import dev.servidorsurvival.market.ItemStorage;
import dev.servidorsurvival.market.MarketService;
import dev.servidorsurvival.market.StoredItem;
import dev.servidorsurvival.network.ClientPayloads;
import dev.servidorsurvival.network.Requests;
import dev.servidorsurvival.network.ServerPayloads;
import dev.servidorsurvival.network.ServerTasks;
import dev.servidorsurvival.player.PlayerService;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** Liga os pedidos de contratos ao inventário e às regras de {@link ContractStore}. */
public final class ContractService {
	private static final int EXPIRE_INTERVAL_TICKS = 20 * 60;

	private ContractService() {
	}

	public static void register() {
		Requests.on(ClientPayloads.ContractSearch.TYPE, ContractService::search);
		Requests.on(ClientPayloads.ContractCreate.TYPE, ContractService::create);
		Requests.on(ClientPayloads.ContractFulfill.TYPE, ContractService::fulfill);
		Requests.on(ClientPayloads.ContractCancel.TYPE, ContractService::cancel);

		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % EXPIRE_INTERVAL_TICKS == 0) {
				expire(server);
			}
		});
	}

	private static void search(ServerPlayer player, ClientPayloads.ContractSearch request) {
		UUID uuid = player.getUUID();
		Instant now = Instant.now();

		Requests.execute(player, connection -> ContractStore.search(connection, request.onlyOwn() ? uuid : null, request.page(), now), page ->
				Requests.send(player, new ServerPayloads.ContractPage(page.contracts().stream()
						.map(contract -> new ServerPayloads.ContractEntry(contract.id(), contract.authorName(), contract.author().equals(uuid),
								Identifier.parse(contract.itemId()), contract.itemCount(), contract.reward(),
								Math.max(0, (contract.expiresAt() - now.toEpochMilli()) / 1000)))
						.toList(), page.page(), page.pageCount())));
	}

	private static void create(ServerPlayer player, ClientPayloads.ContractCreate request) {
		ContractRules rules = ServidorSurvival.config().contracts();

		if (plain(request.item()).isEmpty() || request.count() < 1 || request.count() > rules.maxItems()) {
			Requests.refuse(player, new Refusal("invalid_contract", rules.maxItems()));
			return;
		}

		if (request.reward() < 1 || request.reward() > ServidorSurvival.config().economy().maxPrice()) {
			Requests.refuse(player, new Refusal("invalid_price"));
			return;
		}

		Requests.execute(player, connection -> ContractStore.create(connection, rules, player.getUUID(), request.item().toString(),
				request.count(), request.reward(), Instant.now()), id -> {
			Requests.succeed(player, "contract_created");
			PlayerService.sync(player);
		});
	}

	private static void fulfill(ServerPlayer player, ClientPayloads.ContractFulfill request) {
		Requests.execute(player, connection -> ContractStore.active(connection, request.contractId(), Instant.now()), contract -> deliver(player, contract));
	}

	private static void deliver(ServerPlayer player, Contract contract) {
		ItemStack item = plain(Identifier.parse(contract.itemId()));

		if (contract.author().equals(player.getUUID())) {
			Requests.refuse(player, new Refusal("own_contract"));
			return;
		}

		if (item.isEmpty() || MarketService.countPlain(player.getInventory(), item) < contract.itemCount()) {
			Requests.refuse(player, new Refusal("missing_items", contract.itemCount(), item.getHoverName()));
			return;
		}

		MarketService.removePlain(player.getInventory(), item, contract.itemCount());
		List<ItemStack> stacks = Deliveries.split(item, contract.itemCount());
		List<StoredItem> stored = stacks.stream().map(stack -> ItemStorage.store(stack, player.registryAccess())).toList();

		Requests.execute(player, connection -> ContractStore.fulfill(connection, ServidorSurvival.config().contracts(), player.getUUID(), contract.id(),
				stored, Instant.now()), done -> {
			Deliveries.save(player);
			Requests.succeed(player, "contract_done");
			PlayerService.sync(player);
			ServerPlayer author = player.level().getServer().getPlayerList().getPlayer(done.author());

			if (author != null) {
				Requests.succeed(author, "your_contract_done", player.getGameProfile().name());
			}
		}, () -> stacks.forEach(stack -> Deliveries.giveBack(player, stack)));
	}

	private static void cancel(ServerPlayer player, ClientPayloads.ContractCancel request) {
		Requests.execute(player, connection -> ContractStore.cancel(connection, player.getUUID(), request.contractId(), Instant.now()), contract -> {
			Requests.succeed(player, "contract_cancelled");
			PlayerService.sync(player);
		});
	}

	private static void expire(MinecraftServer server) {
		ServerTasks.transaction(connection -> ContractStore.expire(connection, Instant.now()), (authors, error) -> {
			if (error != null) {
				ServidorSurvival.LOGGER.error("Falha ao encerrar contratos vencidos", error);
				return;
			}

			for (UUID uuid : authors) {
				ServerPlayer author = server.getPlayerList().getPlayer(uuid);

				if (author != null) {
					Requests.succeed(author, "contract_expired");
					PlayerService.sync(author);
				}
			}
		});
	}

	private static ItemStack plain(Identifier item) {
		return BuiltInRegistries.ITEM.getOptional(item).map(ItemStack::new).orElse(ItemStack.EMPTY);
	}
}
