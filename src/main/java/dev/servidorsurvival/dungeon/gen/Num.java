package dev.servidorsurvival.dungeon.gen;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.ToDoubleBiFunction;

/** Contas com o mesmo arredondamento do protótipo, para a mesma semente dar a mesma masmorra. */
public final class Num {
	public static final double PI = Math.PI;
	public static final double TAU = Math.PI * 2;
	/** Direções: 0 leste, 1 sul, 2 oeste, 3 norte. */
	public static final int[][] DIRS = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};

	private Num() {
	}

	public static int round(double value) {
		return (int) Math.floor(value + 0.5);
	}

	public static int floor(double value) {
		return (int) Math.floor(value);
	}

	public static int ceil(double value) {
		return (int) Math.ceil(value);
	}

	public static double sin(double angle) {
		return StrictMath.sin(angle);
	}

	public static double cos(double angle) {
		return StrictMath.cos(angle);
	}

	public static double atan2(double y, double x) {
		return StrictMath.atan2(y, x);
	}

	public static double pow(double base, double exponent) {
		return StrictMath.pow(base, exponent);
	}

	public static double hypot(double a, double b) {
		double top = Math.max(Math.abs(a), Math.abs(b));
		if (top == 0) {
			return 0;
		}
		double first = a / top, second = b / top;
		double sum = first * first;
		double part = second * second;
		return Math.sqrt(sum + part) * top;
	}

	public static double hypot(double a, double b, double c) {
		double top = Math.max(Math.max(Math.abs(a), Math.abs(b)), Math.abs(c));
		if (top == 0) {
			return 0;
		}
		double sum = 0, lost = 0;
		for (int i = 0; i < 3; i++) {
			double n = (i == 0 ? a : i == 1 ? b : c) / top;
			double part = n * n - lost;
			double next = sum + part;
			lost = next - sum - part;
			sum = next;
		}
		return Math.sqrt(sum) * top;
	}

	public static double clamp(double value, double min, double max) {
		return Math.max(min, Math.min(max, value));
	}

	public static int clamp(int value, int min, int max) {
		return Math.max(min, Math.min(max, value));
	}

	public static double lerp(double a, double b, double t) {
		return a + (b - a) * t;
	}

	public static double smooth(double a, double b, double value) {
		double t = clamp((value - a) / (b - a), 0, 1);
		return t * t * (3 - 2 * t);
	}

	public static int sign(double value) {
		return value > 0 ? 1 : value < 0 ? -1 : 0;
	}

	/** Distância de um ponto até um trecho reto. */
	public static double segment(double x, double z, double ax, double az, double bx, double bz) {
		double dx = bx - ax, dz = bz - az;
		double long2 = dx * dx + dz * dz;
		double t = clamp(((x - ax) * dx + (z - az) * dz) / (long2 == 0 ? 1 : long2), 0, 1);
		return hypot(x - ax - dx * t, z - az - dz * t);
	}

	public static <T> List<T> sorted(Collection<T> source, ToDoubleBiFunction<T, T> order) {
		List<T> list = new ArrayList<>(source);
		list.sort((a, b) -> sign(order.applyAsDouble(a, b)));
		return list;
	}
}
