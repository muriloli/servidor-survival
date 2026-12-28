package dev.servidorsurvival.forge;

import java.util.ArrayDeque;
import java.util.Deque;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Rastro que a arma deixa no mundo enquanto o dono corre. A cada pouco de caminho fica uma coluna de células do tamanho da
 * arma, parada no lugar onde passou, que se move como o poder escolhido e se apaga. O tempo é contado em segundos.
 */
public final class AuraTrail {
	private static final double CELL = 0.055;
	private static final int FEWEST_ROWS = 4;
	private static final int MOST_ROWS = 40;
	/** Acima disso foi um teleporte ou uma pausa, e não um passo. */
	private static final double LONGEST_STEP = 3;
	private static final double LONGEST_PAUSE = 0.25;
	/** Fagulhas soltas duram mais que o resto do rastro. */
	private static final float LONGEST_LIFE = 1.25f;

	private final Deque<Column> columns = new ArrayDeque<>();
	private @Nullable Vec3 lastFrom;
	private @Nullable Vec3 lastTo;
	private double lastSeconds;
	private double travelled;

	private record Column(int index, Vec3 from, Vec3 to, double born) {
		private Column atLeast(double height) {
			double rise = to.y - from.y;
			double missing = Math.max(0, height - Math.abs(rise)) / 2 * (rise < 0 ? -1 : 1);
			return new Column(index, from.add(0, -missing, 0), to.add(0, missing, 0), born);
		}
	}

	@FunctionalInterface
	public interface Sink {
		void cell(double x, double y, double z, double size, int color);
	}

	/** Recebe as duas pontas da arma no mundo, a cada quadro de corrida. */
	public void follow(Vec3 from, Vec3 to, double seconds) {
		if (lastFrom != null && lastTo != null) {
			if (to.subtract(from).dot(lastTo.subtract(lastFrom)) < 0) {
				Vec3 swap = from;
				from = to;
				to = swap;
			}

			double step = middle(from, to).distanceTo(middle(lastFrom, lastTo));

			if (step < LONGEST_STEP && seconds - lastSeconds < LONGEST_PAUSE) {
				addColumns(from, to, seconds, step);
			}
		}

		lastFrom = from;
		lastTo = to;
		lastSeconds = seconds;
	}

	private void addColumns(Vec3 from, Vec3 to, double seconds, double step) {
		double start = travelled;
		travelled += step;

		for (int index = (int) Math.floor(start / CELL) + 1; index * CELL <= travelled; index++) {
			double part = (index * CELL - start) / step;
			columns.addLast(new Column(index, lastFrom.lerp(from, part), lastTo.lerp(to, part), lastSeconds + (seconds - lastSeconds) * part));
		}
	}

	private static Vec3 middle(Vec3 from, Vec3 to) {
		return from.lerp(to, 0.5);
	}

	/** Para de deixar rastro. O que já ficou no caminho continua se apagando. */
	public void rest() {
		lastFrom = null;
		lastTo = null;
	}

	public void clear() {
		rest();
		columns.clear();
	}

	public boolean isEmpty() {
		return columns.isEmpty();
	}

	/** Do mais antigo para o mais novo, para o fim apagado nunca cobrir o começo. */
	public void draw(double seconds, AuraLook look, Sink sink) {
		while (!columns.isEmpty() && seconds - columns.peekFirst().born > look.trailSeconds() * LONGEST_LIFE) {
			columns.removeFirst();
		}

		for (Column column : columns) {
			Column tall = column.atLeast(look.trailHeight());
			int rows = Math.clamp(Math.round(tall.from.distanceTo(tall.to) / CELL), FEWEST_ROWS, MOST_ROWS);

			for (int row = 0; row < rows; row++) {
				draw(tall, row, rows, (float) (seconds - column.born), look, sink);
			}
		}
	}

	private static void draw(Column column, int row, int rows, float age, AuraLook look, Sink sink) {
		float chance = hash(column.index, row, 1);
		boolean ember = look.grand() && chance > 0.985f;
		float life = look.trailSeconds() * (ember ? LONGEST_LIFE : life(look.motion(), column.index, row, rows, age));

		if (age >= life) {
			return;
		}

		float progress = age / life;
		double spread = (ember ? 0.7 : 0.16) * age;
		Vec3 place = column.from.lerp(column.to, (row + 0.5) / rows);
		sink.cell(place.x + (hash(column.index, row, 2) - 0.5) * 2 * spread,
				place.y + (hash(column.index, row, 3) - 0.5) * 2 * spread + rise(look.motion(), age) + (ember ? 0.3 * age : 0),
				place.z + (hash(column.index, row, 4) - 0.5) * 2 * spread, CELL, AuraField.fading(look, progress));
	}

	/** Parte do tempo do rastro que a célula dura, de 0 a 1. É o que desenha cada poder. */
	private static float life(AuraMotion motion, int index, int row, int rows, float age) {
		float place = (row + 0.5f) / rows;
		float edge = Math.abs(place * 2 - 1);
		float taper = 1 - 0.45f * edge * edge;
		float jitter = hash(index, row, 5);
		float wave = (float) (0.5 + 0.25 * Math.sin(index * 0.21 + row * 0.5) + 0.25 * Math.sin(index * 0.07 - row * 0.9));
		return switch (motion) {
			case FIRE -> taper * (0.15f + 0.65f * wave + 0.2f * jitter);
			case SHADOW -> taper * (0.1f + 0.9f * (float) Math.pow(wave, 1.5));
			case FROST -> jitter < 0.45f ? taper * (0.4f + 0.6f * hash(index, row, 6)) : 0.12f;
			case BLOOD -> hash(index / 3, row / 2, 7) < 0.3f ? 0.5f + 0.5f * jitter : 0.15f * taper;
			case WIND -> hash(index / 26, row, 8) < 0.3f ? 0.55f + 0.45f * hash(index / 26, row, 9) : 0.1f;
			case WEIGHT -> Math.floorMod(index, 24) < 9 ? taper : 0.12f;
			case EDGE -> edge > 0.88f ? 1 : 0.1f + 0.12f * jitter;
			case SPARK -> onArc(index, place, 11) || onArc(index, place, 12) ? 0.6f + 0.4f * hash(index / 6, (int) (age * 12), 13) : 0.08f;
			case BUBBLES -> jitter < 0.09f ? 0.5f + 0.5f * hash(index, row, 14) : 0.08f;
			case LETTERS -> AuraField.inLetter(Math.floorDiv(index, 5) * 31 + row / 7, Math.floorMod(index, 5), row % 7) && hash(index / 5, row / 7, 15) < 0.5f ? 1 : 0.08f;
		};
	}

	/** Raio em zigue-zague: a altura salta a cada seis colunas. */
	private static boolean onArc(int index, float place, int seed) {
		float part = Math.floorMod(index, 6) / 6f;
		int corner = Math.floorDiv(index, 6);
		float height = hash(corner, 0, seed) * (1 - part) + hash(corner + 1, 0, seed) * part;
		return Math.abs(place - height) < 0.05f;
	}

	private static float rise(AuraMotion motion, float age) {
		return switch (motion) {
			case FIRE -> 0.55f * age;
			case SHADOW -> 0.25f * age;
			case BUBBLES -> 0.45f * age;
			case FROST -> -0.3f * age;
			case BLOOD -> -0.9f * age * age;
			default -> 0;
		};
	}

	/** Sorteio fixo por célula, de 0 a 1, para ela não piscar entre os quadros. */
	private static float hash(int a, int b, int seed) {
		int mixed = a * 0x9E3779B1 ^ b * 0x85EBCA77 ^ seed * 0xC2B2AE3D;
		mixed = (mixed ^ mixed >>> 15) * 0x2C1B3C6D;
		mixed = (mixed ^ mixed >>> 12) * 0x297A2D39;
		return ((mixed ^ mixed >>> 15) >>> 8) / (float) (1 << 24);
	}
}
