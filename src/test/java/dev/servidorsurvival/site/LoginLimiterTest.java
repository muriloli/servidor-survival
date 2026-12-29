package dev.servidorsurvival.site;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class LoginLimiterTest {
	private static final Instant NOW = Instant.parse("2027-01-01T12:00:00Z");

	private final LoginLimiter limiter = new LoginLimiter();

	@Test
	void nameIsLockedForAWhileAndOthersAreNot() {
		assertEquals(5, IntStream.range(0, 10).filter(i -> limiter.tryNow("Ana", NOW)).count());
		assertTrue(limiter.tryNow("Bia", NOW));
		assertFalse(limiter.tryNow("ANA", NOW.plus(Duration.ofMinutes(4))));
		assertTrue(limiter.tryNow("Ana", NOW.plus(Duration.ofMinutes(5))));
	}

	@Test
	void successClearsTheCount() {
		IntStream.range(0, 5).forEach(i -> limiter.tryNow("Ana", NOW));
		limiter.succeeded("Ana");
		assertTrue(limiter.tryNow("Ana", NOW));
	}

	@Test
	void tryingManyNamesAlsoHasALimit() {
		assertEquals(60, IntStream.range(0, 100).filter(i -> limiter.tryNow("nome" + i, NOW)).count());
		assertTrue(limiter.tryNow("Ana", NOW.plus(Duration.ofMinutes(1))));
	}
}
