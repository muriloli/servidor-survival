package dev.servidorsurvival.dungeon.gen;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToDoubleFunction;

/** Sorteio com semente. Cada parte da masmorra usa um galho próprio, para uma mudança não embaralhar o resto. */
public final class Rng {
	private int state;

	public Rng(String seed) {
		this(Noise.hash(seed));
	}

	public Rng(int seed) {
		state = seed;
	}

	public double next() {
		state += 0x6d2b79f5;
		int t = state;
		t = (t ^ t >>> 15) * (t | 1);
		t ^= t + (t ^ t >>> 7) * (t | 61);
		return Integer.toUnsignedLong(t ^ t >>> 14) / 4294967296.0;
	}

	public int range(int min, int max) {
		return min + (int) Math.floor(next() * (max - min + 1));
	}

	public double between(double min, double max) {
		return min + next() * (max - min);
	}

	public boolean chance(double probability) {
		return next() < probability;
	}

	public <T> T pick(List<T> list) {
		return list.get((int) Math.floor(next() * list.size()));
	}

	@SafeVarargs
	public final <T> T pick(T... list) {
		return list[(int) Math.floor(next() * list.length)];
	}

	public <T> T weighted(List<T> entries, ToDoubleFunction<T> weight) {
		double total = 0;
		for (T entry : entries) {
			total += weight.applyAsDouble(entry);
		}
		double roll = next() * total;
		for (T entry : entries) {
			roll -= weight.applyAsDouble(entry);
			if (roll < 0) {
				return entry;
			}
		}
		return entries.getLast();
	}

	public String weighted(Object... pairs) {
		double total = 0;
		for (int i = 1; i < pairs.length; i += 2) {
			total += ((Number) pairs[i]).doubleValue();
		}
		double roll = next() * total;
		for (int i = 0; i < pairs.length; i += 2) {
			roll -= ((Number) pairs[i + 1]).doubleValue();
			if (roll < 0) {
				return (String) pairs[i];
			}
		}
		return (String) pairs[pairs.length - 2];
	}

	public <T> List<T> shuffle(List<T> list) {
		List<T> copy = new ArrayList<>(list);
		for (int i = copy.size() - 1; i > 0; i--) {
			int j = (int) Math.floor(next() * (i + 1));
			T held = copy.get(i);
			copy.set(i, copy.get(j));
			copy.set(j, held);
		}
		return copy;
	}

	public Rng fork(String label) {
		return new Rng(Noise.hash(label) ^ state * 0x9e3779b1);
	}
}
