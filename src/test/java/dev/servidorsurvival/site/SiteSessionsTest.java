package dev.servidorsurvival.site;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SiteSessionsTest {
	private static final UUID ANA = UUID.randomUUID();
	private static final Instant NOW = Instant.parse("2027-01-01T12:00:00Z");

	private final SiteSessions sessions = new SiteSessions(Duration.ofMinutes(5), Duration.ofHours(24));

	@Test
	void linkWorksOnceAndOpensTheSessionOfItsOwner() {
		String link = sessions.createLink(ANA, NOW);
		String session = sessions.open(link, NOW).orElseThrow();
		assertEquals(Optional.of(ANA), sessions.player(session, NOW));
		assertTrue(sessions.open(link, NOW).isEmpty());
		assertTrue(sessions.player(link, NOW).isEmpty());
	}

	@Test
	void linkAndSessionExpire() {
		String late = sessions.createLink(ANA, NOW);
		assertTrue(sessions.open(late, NOW.plus(Duration.ofMinutes(5))).isEmpty());

		String session = sessions.open(sessions.createLink(ANA, NOW), NOW).orElseThrow();
		assertTrue(sessions.player(session, NOW.plus(Duration.ofHours(23))).isPresent());
		assertTrue(sessions.player(session, NOW.plus(Duration.ofHours(24))).isEmpty());
	}

	@Test
	void newLinkReplacesTheOldOneAndOldSessionsGiveWay() {
		String old = sessions.createLink(ANA, NOW);
		sessions.createLink(ANA, NOW);
		assertTrue(sessions.open(old, NOW).isEmpty());

		String first = sessions.open(sessions.createLink(ANA, NOW), NOW).orElseThrow();

		for (int i = 1; i <= 5; i++) {
			Instant later = NOW.plusSeconds(i);
			sessions.open(sessions.createLink(ANA, later), later).orElseThrow();
		}

		assertTrue(sessions.player(first, NOW.plusSeconds(6)).isEmpty());
	}
}
