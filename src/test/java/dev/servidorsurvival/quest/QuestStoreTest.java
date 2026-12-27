package dev.servidorsurvival.quest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.servidorsurvival.DatabaseFixture;
import dev.servidorsurvival.clan.ClanStore;
import dev.servidorsurvival.config.QuestDefinition;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class QuestStoreTest extends DatabaseFixture {
	@Test
	void offersThreeDaysOfDailiesTheWeekliesAndTheNextStoryStep() {
		List<QuestState> states = available(ANA, NOW);
		assertEquals(9, count(states, QuestDefinition.Kind.DAILY));
		assertEquals(3, count(states, QuestDefinition.Kind.WEEKLY));
		assertEquals(0, count(states, QuestDefinition.Kind.CLAN));
		assertEquals("h_01", states.getFirst().offer().quest().id());
	}

	@Test
	void rotationIsStableDuringTheDayAndChangesLater() {
		LocalDate day = LocalDate.of(2026, 12, 27);
		assertEquals(QuestRotation.offers(config.quests(), day, ANA, null), QuestRotation.offers(config.quests(), day, ANA, null));
		assertNotEquals(QuestRotation.offers(config.quests(), day, ANA, null), QuestRotation.offers(config.quests(), day.plusDays(1), ANA, null));
	}

	@Test
	void rewardIsPaidExactlyOnce() {
		QuestOffer story = available(ANA, NOW).getFirst().offer();
		assertTrue(advance(story, ANA, 31).gains().isEmpty());
		assertEquals(1, advance(story, ANA, 500).gains().size());
		assertTrue(advance(story, ANA, 500).gains().isEmpty());

		assertEquals(200, profile(ANA).seasonXp());
		assertEquals(1100, profile(ANA).balance());
		assertEquals("h_02", available(ANA, NOW).getFirst().offer().quest().id());
	}

	@Test
	void clanQuestPaysEveryoneWhoHelped() {
		sql("UPDATE players SET balance = 5000");
		run(connection -> ClanStore.create(connection, config.clans(), ANA, "Lobos", "LOB", NOW));

		for (String name : List.of("Bia", "Caio")) {
			run(connection -> ClanStore.invite(connection, ANA, name, NOW));
			run(connection -> ClanStore.accept(connection, config.clans(), name.equals("Bia") ? BIA : CAIO, "LOB", NOW));
		}

		QuestOffer offer = available(ANA, NOW).stream().map(QuestState::offer)
				.filter(candidate -> candidate.quest().kind() == QuestDefinition.Kind.CLAN).findFirst().orElseThrow();
		advance(offer, ANA, 1);
		assertEquals(2, advance(offer, BIA, 100_000).gains().size());

		assertEquals(offer.quest().xp(), profile(ANA).seasonXp());
		assertEquals(offer.quest().xp(), profile(BIA).seasonXp());
		assertEquals(0, profile(CAIO).seasonXp());
	}

	@Test
	void oldDailiesExpire() {
		List<String> today = periods(NOW);
		assertTrue(today.contains("2026-12-25"));
		assertTrue(!periods(NOW.plus(Duration.ofDays(1))).contains("2026-12-25"));
	}

	private List<String> periods(Instant now) {
		return available(ANA, now).stream().map(state -> state.offer().period()).toList();
	}

	private List<QuestState> available(UUID player, Instant now) {
		return run(connection -> QuestStore.available(connection, config, player, now, ZoneOffset.UTC));
	}

	private QuestStore.Advance advance(QuestOffer offer, UUID player, int amount) {
		return run(connection -> QuestStore.advance(connection, config, offer, player, amount, NOW));
	}

	private static long count(List<QuestState> states, QuestDefinition.Kind kind) {
		return states.stream().filter(state -> state.offer().quest().kind() == kind).count();
	}
}
