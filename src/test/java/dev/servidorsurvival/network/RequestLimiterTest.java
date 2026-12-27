package dev.servidorsurvival.network;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class RequestLimiterTest {
	private static final UUID FIRST = new UUID(0, 1);
	private static final UUID SECOND = new UUID(0, 2);

	private final AtomicLong clock = new AtomicLong();
	private final RequestLimiter limiter = new RequestLimiter(2, Duration.ofNanos(100), clock::get);

	@Test
	void blocksExcessUntilTheWindowEnds() {
		assertTrue(limiter.tryAcquire(FIRST));
		assertTrue(limiter.tryAcquire(FIRST));
		assertFalse(limiter.tryAcquire(FIRST));

		clock.set(100);
		assertTrue(limiter.tryAcquire(FIRST));
	}

	@Test
	void countsEachPlayerSeparately() {
		limiter.tryAcquire(FIRST);
		limiter.tryAcquire(FIRST);

		assertFalse(limiter.tryAcquire(FIRST));
		assertTrue(limiter.tryAcquire(SECOND));
	}
}
