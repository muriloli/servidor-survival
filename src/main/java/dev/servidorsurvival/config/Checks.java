package dev.servidorsurvival.config;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

final class Checks {
	private Checks() {
	}

	static void require(boolean condition, String message) {
		if (!condition) {
			throw new IllegalArgumentException(message);
		}
	}

	static <T> List<T> copy(List<T> values) {
		return values == null ? List.of() : List.copyOf(values);
	}

	static <T> void uniqueIds(Collection<T> values, Function<T, String> id, String file) {
		Set<String> seen = new HashSet<>();

		for (T value : values) {
			String current = id.apply(value);
			require(current != null && current.matches("[a-z0-9_]{1,64}"), file + ": id inválido: " + current);
			require(seen.add(current), file + ": id repetido: " + current);
		}
	}
}
