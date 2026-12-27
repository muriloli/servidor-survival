package dev.servidorsurvival.season;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.servidorsurvival.DatabaseFixture;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class SeasonStoreTest extends DatabaseFixture {
	@Test
	void weeksCountFromTheStart() {
		assertTrue(run(SeasonStore::startedAt).isEmpty());
		assertEquals(1, SeasonStore.week(null, NOW));
		assertEquals(1, SeasonStore.week(NOW, NOW.minusSeconds(1)));
		assertEquals(1, SeasonStore.week(NOW, NOW.plus(Duration.ofDays(7)).minusSeconds(1)));
		assertEquals(2, SeasonStore.week(NOW, NOW.plus(Duration.ofDays(7))));
	}

	@Test
	void dimensionsOpenInTheConfiguredWeek() {
		assertEquals(2, config.season().opensInWeek("minecraft:the_nether"));
		assertEquals(0, config.season().opensInWeek("outro:mundo"));
		assertEquals(80, config.season().rules(99).mobHealthPercent());
	}
}
