package dev.servidorsurvival.site;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Freia quem tenta adivinhar senhas. O limite é por nome e geral, não por endereço, porque atrás de um proxy
 * todos chegam com o mesmo endereço.
 */
final class LoginLimiter {
	private static final int TRIES_PER_NAME = 5;
	private static final Duration NAME_WINDOW = Duration.ofMinutes(5);
	private static final int TRIES_IN_ALL = 60;
	private static final Duration ALL_WINDOW = Duration.ofMinutes(1);

	private final Map<String, Tries> byName = new HashMap<>();
	private Tries all = new Tries(0, Instant.MIN);

	private record Tries(int count, Instant until) {
		private Tries next(Instant now, Duration window) {
			return now.isBefore(until) ? new Tries(count + 1, until) : new Tries(1, now.plus(window));
		}
	}

	/** Conta a tentativa antes de conferir a senha, para pedidos simultâneos não escaparem do limite. */
	synchronized boolean tryNow(String name, Instant now) {
		byName.values().removeIf(tries -> !now.isBefore(tries.until()));
		all = all.next(now, ALL_WINDOW);

		if (all.count() > TRIES_IN_ALL) {
			return false;
		}

		return byName.merge(key(name), new Tries(1, now.plus(NAME_WINDOW)), (tries, first) -> tries.next(now, NAME_WINDOW)).count() <= TRIES_PER_NAME;
	}

	synchronized void succeeded(String name) {
		byName.remove(key(name));
	}

	private static String key(String name) {
		return name.toLowerCase(Locale.ROOT);
	}
}
