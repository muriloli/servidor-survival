package dev.servidorsurvival.dungeon.gen;

/** Ruído inteiro: não depende da máquina nem da versão do Java. */
public final class Noise {
	private Noise() {
	}

	public static int hash(String text) {
		int h = 0x811c9dc5;
		for (int i = 0; i < text.length(); i++) {
			h ^= text.charAt(i);
			h *= 0x01000193;
		}
		return h;
	}

	public static double cell(int x, int y, int z, int seed) {
		int h = x * 374761393 ^ y * 668265263 ^ z * 2147483647 ^ seed;
		h = (h ^ h >>> 13) * 1274126177;
		return Integer.toUnsignedLong(h ^ h >>> 16) / 4294967296.0;
	}

	/** Ruído de valor suave, entre 0 e 1. */
	public static double at(double x, double y, double z, int seed) {
		int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y), z0 = (int) Math.floor(z);
		double fx = x - x0, fy = y - y0, fz = z - z0;
		double sx = fx * fx * (3 - 2 * fx), sy = fy * fy * (3 - 2 * fy), sz = fz * fz * (3 - 2 * fz);
		return mix(plane(x0, y0, z0, sx, sy, seed), plane(x0, y0, z0 + 1, sx, sy, seed), sz);
	}

	private static double plane(int x, int y, int z, double sx, double sy, int seed) {
		return mix(mix(cell(x, y, z, seed), cell(x + 1, y, z, seed), sx), mix(cell(x, y + 1, z, seed), cell(x + 1, y + 1, z, seed), sx), sy);
	}

	private static double mix(double a, double b, double t) {
		return a + (b - a) * t;
	}
}
