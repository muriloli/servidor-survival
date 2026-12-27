package dev.servidorsurvival.site;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;
import net.minecraft.world.level.ChunkPos;

/** Áreas que um jogador pode ver no mapa, por dimensão. */
public record Territory(Map<String, Set<ChunkPos>> chunks) {
	public static final Territory EMPTY = new Territory(Map.of());

	public record Base(String dimension, Set<ChunkPos> chunks) {
		/** O chunk mais perto do meio, para nunca apontar para fora da base. */
		public ChunkPos middle() {
			double x = chunks.stream().mapToInt(ChunkPos::x).average().orElseThrow();
			double z = chunks.stream().mapToInt(ChunkPos::z).average().orElseThrow();
			return chunks.stream().min(Comparator.comparingDouble(chunk -> Math.hypot(chunk.x() - x, chunk.z() - z))).orElseThrow();
		}
	}

	public Territory {
		chunks = Map.copyOf(chunks);
	}

	public Set<ChunkPos> in(String dimension) {
		return chunks.getOrDefault(dimension, Set.of());
	}

	public Territory plus(Territory other) {
		Map<String, Set<ChunkPos>> sum = new HashMap<>();
		chunks.forEach((dimension, positions) -> sum.put(dimension, new HashSet<>(positions)));
		other.chunks.forEach((dimension, positions) -> sum.computeIfAbsent(dimension, key -> new HashSet<>()).addAll(positions));
		return new Territory(sum);
	}

	public int size() {
		return chunks.values().stream().mapToInt(Set::size).sum();
	}

	/** Chunks vizinhos formam uma base só. A maior vem primeiro. */
	public List<Base> bases() {
		List<Base> bases = new ArrayList<>();
		chunks.forEach((dimension, own) -> {
			Set<ChunkPos> left = new HashSet<>(own);

			while (!left.isEmpty()) {
				bases.add(new Base(dimension, takeConnected(left)));
			}
		});
		bases.sort(Comparator.comparingInt((Base base) -> base.chunks().size()).reversed());
		return bases;
	}

	private static Set<ChunkPos> takeConnected(Set<ChunkPos> left) {
		Set<ChunkPos> connected = new HashSet<>();
		Deque<ChunkPos> pending = new ArrayDeque<>(List.of(left.iterator().next()));

		while (!pending.isEmpty()) {
			ChunkPos chunk = pending.pop();

			if (left.remove(chunk)) {
				connected.add(chunk);
				pending.add(new ChunkPos(chunk.x() + 1, chunk.z()));
				pending.add(new ChunkPos(chunk.x() - 1, chunk.z()));
				pending.add(new ChunkPos(chunk.x(), chunk.z() + 1));
				pending.add(new ChunkPos(chunk.x(), chunk.z() - 1));
			}
		}

		return connected;
	}

	/** Este território e os chunks em volta dele, menos os escondidos. */
	public Territory withSurroundings(int distance, BiPredicate<String, ChunkPos> hidden) {
		Map<String, Set<ChunkPos>> wider = new HashMap<>();
		chunks.forEach((dimension, own) -> {
			Set<ChunkPos> positions = new HashSet<>();

			for (ChunkPos chunk : own) {
				for (int x = -distance; x <= distance; x++) {
					for (int z = -distance; z <= distance; z++) {
						positions.add(new ChunkPos(chunk.x() + x, chunk.z() + z));
					}
				}
			}

			positions.removeIf(position -> !own.contains(position) && hidden.test(dimension, position));
			wider.put(dimension, positions);
		});
		return new Territory(wider);
	}
}
