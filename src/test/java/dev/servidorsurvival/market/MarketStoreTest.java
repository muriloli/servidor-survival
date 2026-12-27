package dev.servidorsurvival.market;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.servidorsurvival.DatabaseFixture;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;

class MarketStoreTest extends DatabaseFixture {
	private static final StoredItem SWORD = new StoredItem("minecraft:diamond_sword", 1, new byte[]{1, 2, 3});
	private static final StoredItem DIAMONDS = new StoredItem("minecraft:diamond", 5, new byte[]{4});
	private static final Instant EXPIRES = NOW.plus(Duration.ofHours(1));

	@Test
	void buyingMovesTheMoneyMinusTheFeeAndTheItem() {
		long id = sell(ANA, 200);
		buy(BIA, id);

		assertEquals(800, profile(BIA).balance());
		assertEquals(1190, profile(ANA).balance());
		List<StoredItem> items = run(connection -> Mailbox.take(connection, BIA, 10));
		assertEquals(1, items.size());
		assertArrayEquals(SWORD.data(), items.getFirst().data());
	}

	@Test
	void onlyOneOfTwoSimultaneousBuyersGetsTheItem() {
		long id = sell(ANA, 200);
		List<CompletableFuture<Listing>> purchases = List.of(purchase(BIA, id), purchase(CAIO, id));

		long bought = purchases.stream().filter(purchase -> purchase.handle((listing, error) -> error == null).join()).count();

		assertEquals(1, bought);
		assertEquals(1800, profile(BIA).balance() + profile(CAIO).balance());
		assertEquals(1190, profile(ANA).balance());
		assertEquals(1, mailbox(BIA) + mailbox(CAIO));
	}

	@Test
	void refusedPurchaseChangesNothing() {
		long expensive = sell(ANA, 5000);
		assertRefused("insufficient_funds", connection -> MarketStore.buy(connection, BIA, expensive, seller -> 500, NOW));
		assertRefused("own_listing", connection -> MarketStore.buy(connection, ANA, expensive, seller -> 500, NOW));
		assertRefused("listing_gone", connection -> MarketStore.buy(connection, BIA, expensive, seller -> 500, EXPIRES));

		assertEquals(1000, profile(BIA).balance());
		assertEquals(0, mailbox(BIA));
		assertEquals(1, search(null).listings().size());
	}

	@Test
	void tradeSwapsTheItems() {
		long id = run(connection -> MarketStore.offerTrade(connection, ANA, SWORD, DIAMONDS.itemId(), 5, 10, NOW, EXPIRES));
		StoredItem fewer = new StoredItem(DIAMONDS.itemId(), 4, DIAMONDS.data());

		assertRefused("listing_is_trade", connection -> MarketStore.buy(connection, BIA, id, seller -> 0, NOW));
		assertRefused("listing_changed", connection -> MarketStore.trade(connection, BIA, id, fewer, NOW));
		run(connection -> MarketStore.trade(connection, BIA, id, DIAMONDS, NOW));

		assertEquals(SWORD.itemId(), run(connection -> Mailbox.take(connection, BIA, 1)).getFirst().itemId());
		assertEquals(DIAMONDS.itemId(), run(connection -> Mailbox.take(connection, ANA, 1)).getFirst().itemId());
	}

	@Test
	void cancelledAndExpiredListingsReturnTheItemOnce() {
		long cancelled = sell(ANA, 10);
		sell(ANA, 20);
		assertRefused("not_your_listing", connection -> MarketStore.cancel(connection, BIA, cancelled, NOW));
		run(connection -> MarketStore.cancel(connection, ANA, cancelled, NOW));
		assertRefused("listing_gone", connection -> MarketStore.cancel(connection, ANA, cancelled, NOW));

		assertEquals(List.of(ANA), run(connection -> MarketStore.expire(connection, EXPIRES)));
		assertTrue(run(connection -> MarketStore.expire(connection, EXPIRES)).isEmpty());
		assertEquals(2, mailbox(ANA));
	}

	@Test
	void limitsListingsPerSeller() {
		sell(ANA, 10);
		assertRefused("too_many_listings", connection -> MarketStore.sell(connection, ANA, SWORD, 10, 1, NOW, EXPIRES));
	}

	@Test
	void searchFiltersSortsAndPaginates() {
		for (int price = 9; price > 0; price--) {
			sell(ANA, price * 10);
		}

		ListingPage first = run(connection -> MarketStore.search(connection, List.of(SWORD.itemId()), null, MarketSort.CHEAPEST, 0, NOW));
		assertEquals(MarketStore.PAGE_SIZE, first.listings().size());
		assertEquals(10, first.listings().getFirst().price());
		assertEquals(2, first.pageCount());
		assertEquals(1, run(connection -> MarketStore.search(connection, List.of(), null, MarketSort.NEWEST, 99, NOW)).page());
		assertTrue(run(connection -> MarketStore.search(connection, List.of("minecraft:dirt"), null, MarketSort.NEWEST, 0, NOW)).listings().isEmpty());
		assertTrue(search(BIA).listings().isEmpty());
	}

	@Test
	void feeRoundsUp() {
		assertEquals(0, MarketStore.afterFee(1, 500));
		assertEquals(95, MarketStore.afterFee(100, 500));
		assertEquals(100, MarketStore.afterFee(100, 0));
	}

	private long sell(UUID seller, long price) {
		return run(connection -> MarketStore.sell(connection, seller, SWORD, price, 10, NOW, EXPIRES));
	}

	private void buy(UUID buyer, long id) {
		purchase(buyer, id).join();
	}

	private CompletableFuture<Listing> purchase(UUID buyer, long id) {
		return database.transaction(connection -> MarketStore.buy(connection, buyer, id, seller -> 500, NOW));
	}

	private int mailbox(UUID owner) {
		return run(connection -> Mailbox.count(connection, owner));
	}

	private ListingPage search(UUID seller) {
		return run(connection -> MarketStore.search(connection, List.of(), seller, MarketSort.NEWEST, 0, NOW));
	}
}
