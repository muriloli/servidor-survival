package dev.servidorsurvival.site;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Guarda cada resposta por instantes, para recarregar a página muitas vezes não pesar no jogo. */
final class TimedCache<K, V> {
	private final Map<K, Entry<V>> entries = new ConcurrentHashMap<>();
	private final Duration age;

	private record Entry<V>(V value, Instant until) {
	}

	@FunctionalInterface
	interface Loader<V> {
		V load() throws IOException;
	}

	TimedCache(Duration age) {
		this.age = age;
	}

	V get(K key, Loader<V> loader) throws IOException {
		Entry<V> entry = entries.get(key);

		if (entry == null || !Instant.now().isBefore(entry.until())) {
			Instant now = Instant.now();
			entries.values().removeIf(old -> !now.isBefore(old.until()));
			entry = new Entry<>(loader.load(), now.plus(age));
			entries.put(key, entry);
		}

		return entry.value();
	}
}
