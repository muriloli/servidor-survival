package dev.servidorsurvival.network;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;

/** Limita os pedidos de cada jogador por janela de tempo. Usar só na thread do servidor. */
public final class RequestLimiter {
	private final int maxRequests;
	private final long windowNanos;
	private final LongSupplier clock;
	private final Map<UUID, Window> windows = new HashMap<>();

	public RequestLimiter(int maxRequests, Duration window) {
		this(maxRequests, window, System::nanoTime);
	}

	RequestLimiter(int maxRequests, Duration window, LongSupplier clock) {
		this.maxRequests = maxRequests;
		this.windowNanos = window.toNanos();
		this.clock = clock;
	}

	public boolean tryAcquire(UUID player) {
		long now = clock.getAsLong();
		Window window = windows.get(player);

		if (window == null || now - window.startedAt >= windowNanos) {
			window = new Window(now);
			windows.put(player, window);
		}

		return ++window.requests <= maxRequests;
	}

	public void forget(UUID player) {
		windows.remove(player);
	}

	private static final class Window {
		private final long startedAt;
		private int requests;

		private Window(long startedAt) {
			this.startedAt = startedAt;
		}
	}
}
