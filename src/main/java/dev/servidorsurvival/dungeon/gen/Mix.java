package dev.servidorsurvival.dungeon.gen;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonElement;
import java.lang.reflect.Type;

/** Mistura de materiais com pesos. No arquivo pode ser um nome só ou uma lista de pares. */
public final class Mix {
	private final int[] blocks;
	private final double[] weights;
	private final double total;

	private Mix(int[] blocks, double[] weights) {
		this.blocks = blocks;
		this.weights = weights;
		double sum = 0;
		for (double weight : weights) {
			sum += weight;
		}
		total = sum;
	}

	public static Mix of(String name) {
		return new Mix(new int[] {Palette.of(name)}, new double[] {1});
	}

	public static Mix of(Object... pairs) {
		int[] blocks = new int[pairs.length / 2];
		double[] weights = new double[blocks.length];
		for (int i = 0; i < blocks.length; i++) {
			blocks[i] = Palette.of((String) pairs[i * 2]);
			weights[i] = ((Number) pairs[i * 2 + 1]).doubleValue();
		}
		return new Mix(blocks, weights);
	}

	/** Mistura em manchas, não bloco a bloco, para não virar granulado. */
	public int pick(int x, int y, int z, int seed) {
		if (blocks.length == 1) {
			return blocks[0];
		}
		double patch = Noise.at(x * 0.19, y * 0.19, z * 0.19, seed);
		double grain = Noise.cell(x, y, z, seed);
		double roll = Num.clamp((patch - 0.5) * 1.7 + 0.5, 0, 0.999) * 0.62 + grain * 0.38;
		roll *= total;
		for (int i = 0; i < blocks.length; i++) {
			roll -= weights[i];
			if (roll < 0) {
				return blocks[i];
			}
		}
		return blocks[blocks.length - 1];
	}

	public static final class Reader implements JsonDeserializer<Mix> {
		@Override
		public Mix deserialize(JsonElement json, Type type, JsonDeserializationContext context) {
			if (json.isJsonPrimitive()) {
				return of(json.getAsString());
			}
			Object[] pairs = new Object[json.getAsJsonArray().size() * 2];
			int i = 0;
			for (JsonElement entry : json.getAsJsonArray()) {
				pairs[i++] = entry.getAsJsonArray().get(0).getAsString();
				pairs[i++] = entry.getAsJsonArray().get(1).getAsDouble();
			}
			return of(pairs);
		}
	}
}
