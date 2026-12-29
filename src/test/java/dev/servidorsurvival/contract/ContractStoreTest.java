package dev.servidorsurvival.contract;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.servidorsurvival.DatabaseFixture;
import dev.servidorsurvival.market.Mailbox;
import dev.servidorsurvival.market.StoredItem;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ContractStoreTest extends DatabaseFixture {
	private static final String IRON = "minecraft:iron_ingot";
	private static final List<StoredItem> DELIVERY = List.of(new StoredItem(IRON, 64, new byte[]{1}), new StoredItem(IRON, 36, new byte[]{1}));

	@BeforeEach
	void raiseLevels() {
		sql("UPDATE players SET level = 5");
	}

	@Test
	void paymentIsHeldAndPaidMinusTheFee() {
		long id = create(ANA, 400);
		assertEquals(600, profile(ANA).balance());

		fulfill(BIA, id, DELIVERY);

		assertEquals(600, profile(ANA).balance());
		assertEquals(1380, profile(BIA).balance());
		assertEquals(100, run(connection -> Mailbox.take(connection, ANA, 10)).stream().mapToInt(StoredItem::count).sum());
	}

	@Test
	void skillsLowerTheFeeOfTheWorker() {
		sql("INSERT INTO player_skills (player, skill_id) SELECT uuid, 'contrato_justo' FROM players");
		fulfill(BIA, create(ANA, 400), DELIVERY);
		assertEquals(1384, profile(BIA).balance());

		sql("INSERT INTO player_skills (player, skill_id) SELECT uuid, 'mecenas' FROM players");
		fulfill(CAIO, create(ANA, 400), DELIVERY);
		assertEquals(1392, profile(CAIO).balance());
	}

	@Test
	void onlyOneOfTwoSimultaneousWorkersIsPaid() {
		long id = create(ANA, 400);
		List<CompletableFuture<Contract>> deliveries = Stream.of(BIA, CAIO).map(worker -> database.transaction(connection ->
				ContractStore.fulfill(connection, config, worker, id, DELIVERY, NOW))).toList();

		assertEquals(1, deliveries.stream().filter(delivery -> delivery.handle((contract, error) -> error == null).join()).count());
		assertEquals(2380, profile(BIA).balance() + profile(CAIO).balance());
		assertEquals(2, (int) run(connection -> Mailbox.count(connection, ANA)));
	}

	@Test
	void cancellingAndExpiringReturnThePaymentOnce() {
		long cancelled = create(ANA, 400);
		run(connection -> ContractStore.cancel(connection, ANA, cancelled, NOW));
		assertEquals(1000, profile(ANA).balance());
		assertRefused("contract_gone", connection -> ContractStore.cancel(connection, ANA, cancelled, NOW));

		long expired = create(ANA, 300);
		Instant later = NOW.plus(Duration.ofHours(config.contracts().hours()));
		assertRefused("contract_gone", connection -> ContractStore.fulfill(connection, config, BIA, expired, DELIVERY, later));
		assertEquals(List.of(ANA), run(connection -> ContractStore.expire(connection, later)));
		assertEquals(List.of(), run(connection -> ContractStore.expire(connection, later)));
		assertEquals(1000, profile(ANA).balance());
	}

	@Test
	void refusedRequestsChangeNothing() {
		long id = create(ANA, 400);
		assertRefused("own_contract", connection -> ContractStore.fulfill(connection, config, ANA, id, DELIVERY, NOW));
		assertRefused("contract_gone", connection -> ContractStore.fulfill(connection, config, BIA, id, DELIVERY.subList(0, 1), NOW));
		assertRefused("not_your_contract", connection -> ContractStore.cancel(connection, BIA, id, NOW));
		assertRefused("insufficient_funds", connection -> ContractStore.create(connection, config.contracts(), BIA, IRON, 1, 1001, NOW));
		sql("UPDATE players SET level = 4");
		assertRefused("level_required", connection -> ContractStore.fulfill(connection, config, BIA, id, DELIVERY, NOW));

		assertEquals(1000, profile(BIA).balance());
		assertEquals(1, run(connection -> ContractStore.search(connection, null, 5, NOW)).contracts().size());
		assertEquals(0, run(connection -> ContractStore.search(connection, BIA, 0, NOW)).contracts().size());
	}

	private long create(UUID author, long reward) {
		return run(connection -> ContractStore.create(connection, config.contracts(), author, IRON, 100, reward, NOW));
	}

	private void fulfill(UUID worker, long id, List<StoredItem> items) {
		run(connection -> ContractStore.fulfill(connection, config, worker, id, items, NOW));
	}
}
