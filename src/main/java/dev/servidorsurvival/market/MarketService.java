package dev.servidorsurvival.market;

import dev.servidorsurvival.Refusal;
import dev.servidorsurvival.ServidorSurvival;
import dev.servidorsurvival.bag.Bag;
import dev.servidorsurvival.config.Economy;
import dev.servidorsurvival.config.Effect;
import dev.servidorsurvival.config.GameConfig;
import dev.servidorsurvival.config.Progression;
import dev.servidorsurvival.network.ClientPayloads;
import dev.servidorsurvival.network.Requests;
import dev.servidorsurvival.network.ServerPayloads;
import dev.servidorsurvival.network.ServerTasks;
import dev.servidorsurvival.player.PlayerProfile;
import dev.servidorsurvival.player.PlayerRepository;
import dev.servidorsurvival.player.PlayerService;
import dev.servidorsurvival.progress.ProgressStore;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Liga os pedidos do mercado ao inventário e às regras de {@link MarketStore}. */
public final class MarketService {
	// Uma página cheia destes itens continua bem abaixo do limite de tamanho de uma mensagem.
	private static final int MAX_ITEM_BYTES = 16 * 1024;
	private static final int EXPIRE_INTERVAL_TICKS = 20 * 60;

	private record Page(ListingPage listings, int mailboxCount) {
	}

	private MarketService() {
	}

	public static void register() {
		Requests.on(ClientPayloads.MarketSearch.TYPE, MarketService::search);
		Requests.on(ClientPayloads.MarketSell.TYPE, MarketService::sell);
		Requests.on(ClientPayloads.MarketOffer.TYPE, MarketService::offer);
		Requests.on(ClientPayloads.MarketBuy.TYPE, MarketService::buy);
		Requests.on(ClientPayloads.MarketCancel.TYPE, MarketService::cancel);

		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % EXPIRE_INTERVAL_TICKS == 0) {
				expire(server);
			}
		});
	}

	public static void claimMailbox(ServerPlayer player) {
		Deliveries.claim(player, remaining -> {
			if (remaining > 0) {
				Requests.refuse(player, new Refusal("inventory_full", remaining));
			} else {
				Requests.succeed(player, "mailbox_claimed");
			}
		});
	}

	private static void search(ServerPlayer player, ClientPayloads.MarketSearch request) {
		UUID uuid = player.getUUID();
		List<String> items = request.items().stream().map(Identifier::toString).toList();
		Instant now = Instant.now();

		Requests.execute(player, connection -> new Page(
				MarketStore.search(connection, items, request.onlyOwn() ? uuid : null, request.sort(), request.page(), now),
				Mailbox.count(connection, uuid)), page -> {
			List<ServerPayloads.MarketEntry> entries = new ArrayList<>();

			for (Listing listing : page.listings().listings()) {
				ItemStorage.load(listing.item(), player.registryAccess()).ifPresent(stack -> entries.add(new ServerPayloads.MarketEntry(
						listing.id(), listing.sellerName(), listing.seller().equals(uuid), stack, listing.price(), wantedStack(listing),
						Math.max(0, (listing.expiresAt() - now.toEpochMilli()) / 1000))));
			}

			Requests.send(player, new ServerPayloads.MarketPage(entries, page.listings().page(), page.listings().pageCount(), page.mailboxCount()));
		});
	}

	private static void sell(ServerPlayer player, ClientPayloads.MarketSell request) {
		if (request.price() < 1 || request.price() > ServidorSurvival.config().economy().maxPrice()) {
			Requests.refuse(player, new Refusal("invalid_price"));
			return;
		}

		publish(player, request.slot(), request.item(), request.count(), (connection, item, limit, now, expires) ->
				MarketStore.sell(connection, player.getUUID(), item, request.price(), limit, now, expires));
	}

	private static void offer(ServerPlayer player, ClientPayloads.MarketOffer request) {
		Item wanted = BuiltInRegistries.ITEM.getOptional(request.wantedItem()).orElse(null);

		if (wanted == null || new ItemStack(wanted).isEmpty() || request.wantedCount() < 1 || request.wantedCount() > new ItemStack(wanted).getMaxStackSize()) {
			Requests.refuse(player, new Refusal("invalid_wanted_item"));
			return;
		}

		publish(player, request.slot(), request.item(), request.count(), (connection, item, limit, now, expires) ->
				MarketStore.offerTrade(connection, player.getUUID(), item, request.wantedItem().toString(), request.wantedCount(), limit, now, expires));
	}

	private static void publish(ServerPlayer player, int slot, Identifier expected, int count, Publication publication) {
		Inventory inventory = player.getInventory();

		if (slot < 0 || slot >= inventory.getNonEquipmentItems().size()) {
			Requests.refuse(player, new Refusal("item_changed"));
			return;
		}

		ItemStack source = inventory.getItem(slot);

		if (source.isEmpty() || !BuiltInRegistries.ITEM.getKey(source.getItem()).equals(expected) || count < 1 || count > source.getCount()) {
			Requests.refuse(player, new Refusal("item_changed"));
			return;
		}

		StoredItem item = ItemStorage.store(source.copyWithCount(count), player.registryAccess());

		if (item.data().length > MAX_ITEM_BYTES) {
			Requests.refuse(player, new Refusal("item_too_big"));
			return;
		}

		ItemStack removed = source.split(count);
		inventory.setChanged();
		GameConfig config = ServidorSurvival.config();
		Instant now = Instant.now();

		Requests.execute(player, connection -> {
			PlayerProfile seller = PlayerRepository.get(connection, player.getUUID());
			ProgressStore.requireUnlock(config, seller, Progression.MARKET_SELL);
			int limit = config.economy().maxListingsPerPlayer() + (int) seller.perk(config, Effect.PERK_MARKET_LISTINGS);
			long hours = config.economy().listingHours() + (long) seller.perk(config, Effect.PERK_LISTING_HOURS);
			return publication.insert(connection, item, limit, now, now.plus(Duration.ofHours(hours)));
		}, id -> {
			Deliveries.save(player);
			Requests.succeed(player, "listing_created", removed.getHoverName());
		}, () -> Deliveries.giveBack(player, removed));
	}

	private static void buy(ServerPlayer player, ClientPayloads.MarketBuy request) {
		Requests.execute(player, connection -> MarketStore.active(connection, request.listingId(), Instant.now()), listing -> {
			if (listing.isTrade()) {
				trade(player, listing);
			} else {
				buyWithMoney(player, listing);
			}
		});
	}

	private static void buyWithMoney(ServerPlayer player, Listing listing) {
		GameConfig config = ServidorSurvival.config();

		Requests.execute(player, connection -> MarketStore.buy(connection, player.getUUID(), listing.id(),
				seller -> feeBasisPoints(config, PlayerRepository.get(connection, seller)), Instant.now()), bought -> completed(player, bought));
	}

	private static void trade(ServerPlayer player, Listing listing) {
		ItemStack wanted = wantedStack(listing);

		if (wanted.isEmpty()) {
			Requests.refuse(player, new Refusal("listing_changed"));
			return;
		}

		if (!removeExactly(player.getInventory(), wanted)) {
			Requests.refuse(player, new Refusal("missing_items", wanted.getCount(), wanted.getHoverName()));
			return;
		}

		StoredItem payment = ItemStorage.store(wanted, player.registryAccess());
		Requests.execute(player, connection -> MarketStore.trade(connection, player.getUUID(), listing.id(), payment, Instant.now()),
				traded -> completed(player, traded),
				() -> Deliveries.giveBack(player, wanted));
	}

	private static void completed(ServerPlayer buyer, Listing listing) {
		Requests.succeed(buyer, listing.isTrade() ? "traded" : "bought");
		Deliveries.claim(buyer, remaining -> {
			if (remaining > 0) {
				Requests.refuse(buyer, new Refusal("inventory_full", remaining));
			}
		});
		PlayerService.sync(buyer);

		ServerPlayer seller = buyer.level().getServer().getPlayerList().getPlayer(listing.seller());

		if (seller != null) {
			Requests.succeed(seller, listing.isTrade() ? "your_item_traded" : "your_item_sold", buyer.getGameProfile().name());
			PlayerService.sync(seller);
		}
	}

	private static void cancel(ServerPlayer player, ClientPayloads.MarketCancel request) {
		Requests.execute(player, connection -> MarketStore.cancel(connection, player.getUUID(), request.listingId(), Instant.now()), listing -> {
			Requests.succeed(player, "listing_cancelled");
			claimMailbox(player);
		});
	}

	private static void expire(MinecraftServer server) {
		ServerTasks.transaction(connection -> MarketStore.expire(connection, Instant.now()), (sellers, error) -> {
			if (error != null) {
				ServidorSurvival.LOGGER.error("Falha ao encerrar anúncios vencidos", error);
				return;
			}

			for (UUID uuid : sellers) {
				ServerPlayer seller = server.getPlayerList().getPlayer(uuid);

				if (seller != null) {
					Requests.succeed(seller, "listing_expired");
				}
			}
		});
	}

	private static int feeBasisPoints(GameConfig config, PlayerProfile seller) {
		Economy economy = config.economy();
		return (int) Math.max(0, Math.round((economy.marketFeePercent() - seller.perk(config, Effect.PERK_MARKET_FEE)) * 100));
	}

	private static ItemStack wantedStack(Listing listing) {
		if (!listing.isTrade()) {
			return ItemStack.EMPTY;
		}

		return BuiltInRegistries.ITEM.getOptional(Identifier.parse(listing.wantedItemId()))
				.map(item -> new ItemStack(item, listing.wantedCount()))
				.orElse(ItemStack.EMPTY);
	}

	/** Retira a quantidade pedida só se houver tudo. Itens gastos, nomeados ou encantados não contam. */
	public static boolean removeExactly(Inventory inventory, ItemStack wanted) {
		if (countPlain(inventory, wanted) < wanted.getCount()) {
			return false;
		}

		removePlain(inventory, wanted, wanted.getCount());
		return true;
	}

	public static int countPlain(Inventory inventory, ItemStack wanted) {
		return Bag.allItems(inventory).stream().filter(matches(wanted)).mapToInt(ItemStack::getCount).sum();
	}

	public static void removePlain(Inventory inventory, ItemStack wanted, int count) {
		int missing = count;

		for (ItemStack stack : Bag.allItems(inventory)) {
			if (missing > 0 && matches(wanted).test(stack)) {
				int taken = Math.min(missing, stack.getCount());
				stack.shrink(taken);
				missing -= taken;
			}
		}

		inventory.setChanged();
	}

	private static Predicate<ItemStack> matches(ItemStack wanted) {
		return stack -> ItemStack.isSameItemSameComponents(stack, wanted);
	}

	@FunctionalInterface
	private interface Publication {
		long insert(Connection connection, StoredItem item, int limit, Instant now, Instant expires) throws SQLException;
	}
}
