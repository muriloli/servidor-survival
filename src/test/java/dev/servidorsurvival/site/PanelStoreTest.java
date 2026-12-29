package dev.servidorsurvival.site;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.servidorsurvival.DatabaseFixture;
import dev.servidorsurvival.clan.ClanStore;
import dev.servidorsurvival.market.MarketStore;
import dev.servidorsurvival.market.StoredItem;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

class PanelStoreTest extends DatabaseFixture {
	@Test
	void rankingsFollowTheSeasonXp() {
		sql("UPDATE players SET balance = 5000, season_xp = 300, level = 2 WHERE name = 'Bia'");
		sql("UPDATE players SET season_xp = 100 WHERE name = 'Caio'");
		run(connection -> ClanStore.create(connection, config.clans(), BIA, "Lobos", "LOB", NOW));

		assertEquals(List.of(new Panel.PlayerRank("Bia", "LOB", 2), new Panel.PlayerRank("Caio", null, 1)), run(connection -> PanelStore.topPlayers(connection, 2)));
		assertEquals(List.of(new Panel.ClanRank("LOB", "Lobos", 1, 1, 300)), run(connection -> PanelStore.topClans(connection, 10)));
		assertEquals(List.of(3, 1), run(connection -> List.of(PanelStore.rank(connection, 0), PanelStore.rank(connection, 300))));
	}

	@Test
	void questersCountOnlyOwnQuestsOfTheSeason() {
		long now = NOW.toEpochMilli();
		sql("INSERT INTO quest_progress VALUES ('%s', 'a', 'p', 1, %d), ('%s', 'b', 'p', 1, %d), ('%s', 'c', 'p', 1, %d), ('%s', 'd', 'p', 1, NULL), ('clan:1', 'e', 'p', 1, %d)"
				.formatted(ANA, now, ANA, now, BIA, now - 1, BIA, now));
		assertEquals(List.of(new Panel.QuestRank("Ana", 2)), run(connection -> PanelStore.topQuesters(connection, NOW, 10)));
	}

	@Test
	void averagePriceIsPerUnitAndIgnoresWhatWasNotSold() {
		sell(10, 100);
		sell(30, 100);
		sell(1, 999);
		run(connection -> MarketStore.buy(connection, BIA, 1, seller -> 0, NOW));
		run(connection -> MarketStore.buy(connection, BIA, 2, seller -> 0, NOW));

		assertEquals(List.of(new PanelStore.AveragePrice("minecraft:iron_ingot", 5, 40)), run(connection -> PanelStore.averagePrices(connection, NOW, 10)));
		assertTrue(run(connection -> PanelStore.averagePrices(connection, NOW.plusMillis(1), 10)).isEmpty());
		assertEquals(List.of(new PanelStore.Entry(-100, "market_buy:2", NOW.toEpochMilli())), run(connection -> PanelStore.statement(connection, BIA, 1)));
		assertEquals(1, run(connection -> MarketStore.newest(connection, 10, NOW)).size());
	}

	private void sell(int count, long price) {
		run(connection -> MarketStore.sell(connection, ANA, new StoredItem("minecraft:iron_ingot", count, new byte[0]), price, 10, NOW, NOW.plus(Duration.ofDays(1))));
	}
}
