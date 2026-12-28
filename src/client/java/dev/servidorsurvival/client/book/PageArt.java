package dev.servidorsurvival.client.book;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/** Desenhos feitos nas páginas: títulos, escudos, selos, medalhões e os enfeites de margem. */
public final class PageArt {
	public static final int LETTER_SIZE = 48;
	public static final int SEAL_RADIUS = 9;
	public static final int ANVIL_WIDTH = 96;

	private static final String[] HEART = {
			"..XX...XX..", ".XXXX.XXXX.", "XXXXXXXXXXX", "XXXXXXXXXXX", "XXXXXXXXXXX", ".XXXXXXXXX.", "..XXXXXXX..", "...XXXXX...", "....XXX....", ".....X....."};
	private static final int[][] LEAF = {{0, 1}, {0, 2}, {0, 3}, {1, 2}, {1, 3}, {1, 4}, {-1, 2}, {-1, 3}, {0, 4}, {0, 5}};
	private static final int MEDAL_RADIUS = 13;

	/** Pintura de cada mundo, com o centro do medalhão em 0,0. */
	private interface World {
		int colorAt(int x, int y);
	}

	private static final World LAST_WEEK = (x, y) -> Math.abs(x - y) < 2 || Math.abs(x + y) < 2 ? y > 4 ? Ink.BRONZE : 0xFFE6E2D6 : 0xFF7C1710;
	private static final Map<String, World> WORLDS = Map.of(
			"minecraft:overworld", (x, y) -> y > 3 + Math.sin(x / 3.0) * 2 ? y > 7 ? 0xFF3F7030 : 0xFF5B9440 : Math.hypot(x - 5, y + 5) < 3 ? 0xFFFFE48A : 0xFF86B4D8,
			"minecraft:the_nether", (x, y) -> y > 5 ? Painting.random(x, y >> 1, 1) > 0.5 ? 0xFFFF9A2E : 0xFFE0641A
					: y < -6 + Painting.random(x >> 1, 0, 2) * 5 ? 0xFF4A1612 : 0xFF86261B,
			"servidorsurvival:warden_depths", (x, y) -> Math.abs(x) == 4 && y > -3 && y < 1 ? 0xFF6FF0E0
					: y > 4 || Painting.random(x, y, 4) > 0.86 ? 0xFF0F4C55 : 0xFF0A2229,
			"twilightforest:twilight_forest", (x, y) -> y > 6 ? 0xFF24402F : (Math.abs(x + 4) < 2 || x == 5) && y > -4 ? 0xFF2A1C26
					: Math.hypot(x + 4, y + 4) < 5 || Math.hypot(x - 5, y + 2) < 4 ? 0xFF2F6A4C : 0xFF6F5A94,
			"minecraft:the_end", (x, y) -> y > 3 + Math.abs(x) / 5.0 && y < 8 ? 0xFFE2DFA2 : x == 3 && y > -5 && y <= 3 ? 0xFF4C2F66
					: Painting.random(x, y, 8) > 0.95 ? 0xFFC9A8E8 : 0xFF150D1E);

	private PageArt() {
	}

	/** Título com a primeira letra em azul e o resto em vermelho, como nos manuscritos. */
	public static void title(Painting page, String text, int x, int y) {
		int first = text.offsetByCodePoints(0, 1);
		int width = Quill.write(page, text.substring(0, first), x, y + 13, 1, Ink.BLUE);
		Quill.write(page, text.substring(first), x + width, y + 13, 1, Ink.RED);
	}

	public static void rule(Painting page, int x, int y, int width) {
		page.block(x, y, width, 1, Ink.SEPIA);

		for (int knot : new int[] {0, width / 2, width - 1}) {
			page.block(x + knot - 1, y - 1, 3, 3, Ink.SEPIA);
			page.dot(x + knot, y, Ink.PARCHMENT[5]);
		}
	}

	static void coin(Painting painting, int x, int y) {
		painting.disc(x + 3, y + 3, 3, Ink.BRONZE);
		painting.disc(x + 3, y + 3, 2, Ink.GOLD);
		painting.block(x + 2, y + 1, 2, 1, Ink.LIGHT);
		painting.block(x + 3, y + 2, 1, 3, Ink.BRONZE);
	}

	/** Cera com a marca de feito. */
	static void seal(Painting painting, int x, int y) {
		for (int i = 0; i < 26; i++) {
			double reach = SEAL_RADIUS + (Painting.random(i, 3, 3) - 0.4) * 3 - 3;
			painting.disc((int) Math.round(x + Math.cos(i * 0.2417) * reach), (int) Math.round(y + Math.sin(i * 0.2417) * reach), 2, 0xFF6F140E);
		}

		painting.disc(x, y, SEAL_RADIUS - 1, 0xFFA3231A);
		painting.disc(x, y, SEAL_RADIUS - 3, 0xFF8A1A13);
		painting.line(x - SEAL_RADIUS + 4, y - 3, x - 3, y - SEAL_RADIUS + 4, 1, 0xFFD8584A);

		for (int step = 0; step < 8; step++) {
			int markX = x - 4 + step;
			int markY = y + (step < 3 ? step : 4 - step);
			painting.block(markX, markY, 2, 2, 0xFFD8584A);
			painting.block(markX, markY + 2, 2, 1, 0xFF6F140E);
		}
	}

	/** {@code full} vai de 0 a 1 e enche de baixo para cima. */
	public static void heart(Painting painting, int x, int y, int scale, double full, int empty) {
		for (int row = -1; row <= HEART.length; row++) {
			for (int column = -1; column <= HEART[0].length(); column++) {
				if (isHeart(column, row)) {
					int blood = row < 3 && column > 0 && column < 4 ? 0xFFD8503F : column + row > 12 ? 0xFF7C1710 : 0xFFB02A1C;
					painting.block(x + column * scale, y + row * scale, scale, scale, row >= HEART.length * (1 - full) ? blood : empty);
				} else if (isHeart(column - 1, row) || isHeart(column + 1, row) || isHeart(column, row - 1) || isHeart(column, row + 1)) {
					painting.block(x + column * scale, y + row * scale, scale, scale, Ink.BLACK);
				}
			}
		}
	}

	private static boolean isHeart(int column, int row) {
		return row >= 0 && row < HEART.length && column >= 0 && column < HEART[row].length() && HEART[row].charAt(column) == 'X';
	}

	public static void shield(Painting page, int x, int y, int width, int field) {
		int height = (int) Math.round(width * 1.18);

		for (int row = 0; row < height; row++) {
			double down = row / (double) height;
			int half = (int) Math.round(width / 2.0 * (down < 0.5 ? 1 : Math.sqrt(1 - Math.pow((down - 0.5) / 0.5, 2))));
			int left = x + width / 2 - half;
			page.block(left, y + row, 2 * half, 1, Ink.BLACK);

			if (row > 0 && row < height - 1) {
				page.block(left + 1, y + row, 2 * half - 2, 1, row < 2 ? Ink.LIGHT : Ink.GOLD);
			}

			if (row > 2 && row < height - 3) {
				page.block(left + 3, y + row, 2 * half - 6, 1, field);
			}
		}
	}

	/** Ramo da margem, que passa pelos pontos dados. As folhas que já nasceram são o XP deste nível. */
	public static void vine(Painting page, int[][] path, double grown) {
		List<int[]> steps = new ArrayList<>();

		for (int i = 1; i < path.length; i++) {
			int[] from = path[i - 1];
			int[] to = path[i];
			boolean vertical = from[0] == to[0];
			int length = Math.abs(to[0] - from[0]) + Math.abs(to[1] - from[1]);

			for (int step = 0; step < length; step++) {
				int sway = (int) Math.round(Math.sin(steps.size() / 7.0) * 1.6);
				int x = from[0] + Integer.signum(to[0] - from[0]) * step;
				int y = from[1] + Integer.signum(to[1] - from[1]) * step;
				steps.add(new int[] {vertical ? x + sway : x, vertical ? y : y + sway, vertical ? 1 : 0});
			}
		}

		int until = (int) Math.round(steps.size() * Math.clamp(grown, 0, 1));

		for (int i = 0; i < steps.size(); i++) {
			if (i < until) {
				page.block(steps.get(i)[0], steps.get(i)[1], 2, 2, i % 5 == 0 ? 0xFF5C8A43 : Ink.GREEN);
			} else if (i % 3 != 0) {
				page.dot(steps.get(i)[0], steps.get(i)[1], Ink.FADED);
			}
		}

		for (int i = 6; i < steps.size(); i += 9) {
			leaf(page, steps.get(i), i / 9, i < until);
		}

		if (until < steps.size()) {
			page.block(steps.get(until)[0] - 1, steps.get(until)[1] - 1, 3, 3, Ink.LIGHT);
			page.dot(steps.get(until)[0], steps.get(until)[1], Ink.GOLD);
		}
	}

	private static void leaf(Painting page, int[] step, int number, boolean born) {
		boolean vertical = step[2] == 1;
		int side = number % 2 == 0 ? -1 : 1;

		for (int i = 0; i < LEAF.length; i++) {
			int x = step[0] + (vertical ? LEAF[i][1] * side : LEAF[i][0]);
			int y = step[1] + (vertical ? LEAF[i][0] : LEAF[i][1] * side);

			if (born) {
				page.dot(x, y, i % 3 == 0 ? 0xFF7BA955 : Ink.GREEN);
			} else if (i == 5 || i == 7 || i == 9) {
				page.dot(x, y, Ink.FADED);
			}
		}

		if (born && number % 4 == 3) {
			int x = step[0] - (vertical ? 4 * side : 0);
			int y = step[1] - (vertical ? 0 : 4 * side);
			page.block(x - 1, y, 3, 1, Ink.RED);
			page.block(x, y - 1, 1, 3, Ink.RED);
			page.dot(x, y, Ink.LIGHT);
		}
	}

	/** Primeira letra do nome, em ouro sobre azul, com {@link #LETTER_SIZE} de lado. */
	public static void illuminated(Painting page, String letter, int x, int y) {
		page.block(x, y, 48, 48, Ink.BLACK);
		page.block(x + 1, y + 1, 46, 46, Ink.GOLD);
		page.block(x + 1, y + 1, 46, 1, Ink.LIGHT);
		page.block(x + 3, y + 3, 42, 42, Ink.BLACK);
		page.block(x + 4, y + 4, 40, 40, Ink.BLUE);

		for (int row = 0; row < 40; row++) {
			for (int column = 0; column < 40; column++) {
				if ((column + row) % 8 == 0 || (column - row + 40) % 8 == 0) {
					page.dot(x + 4 + column, y + 4 + row, 0xFF1B3A6C);
				} else if (column % 8 == 4 && row % 8 == 0) {
					page.dot(x + 4 + column, y + 4 + row, 0xFFC9D6EA);
				}
			}
		}

		int left = x + 24 - (Quill.width(letter, 3) - 9) / 2;
		Quill.write(page, letter, left + 1, y + 40, 3, 0xFF142A50);
		Quill.write(page, letter, left, y + 39, 3, Ink.LIGHT);
		Quill.write(page, letter, left, y + 40, 3, Ink.GOLD);
	}

	public enum Medal {
		PAST, CURRENT, FUTURE
	}

	/** Medalhão de uma semana da temporada. {@code dimension} vazio é a semana em que nada mais abre. */
	public static void medal(Painting page, String dimension, int centerX, int centerY, Medal medal) {
		boolean current = medal == Medal.CURRENT;
		World world = WORLDS.getOrDefault(dimension, LAST_WEEK);
		page.disc(centerX, centerY, MEDAL_RADIUS, current ? Ink.GOLD : Ink.BLACK);
		page.disc(centerX, centerY, MEDAL_RADIUS - 1, current ? Ink.LIGHT : medal == Medal.PAST ? Ink.SEPIA : Ink.PARCHMENT[4]);
		page.disc(centerX, centerY, MEDAL_RADIUS - 2, Ink.BLACK);

		for (int y = -10; y <= 10; y++) {
			for (int x = -10; x <= 10; x++) {
				if (x * x + y * y <= 106) {
					int covered = (x + y) % 4 == 0 ? Ink.PARCHMENT[2] : Ink.PARCHMENT[4];
					page.dot(centerX + x, centerY + y, medal == Medal.FUTURE ? covered : world.colorAt(x, y));
				}
			}
		}
	}

	/** Desenho de margem das quests: o cavaleiro de galinha contra o slime. */
	public static void joust(Painting page, int x, int y) {
		page.line(x - 4, y + 26, x + 120, y + 26, 1, Ink.SEPIA);
		IntStream.iterate(0, i -> i < 120, i -> i + 7).forEach(i -> page.block(x + i, (int) (y + 25 - Painting.random(i, 1, 0) * 2), 1, 2, Ink.GREEN));
		int[][] chicken = {
				{7, 12, 13, 9, Ink.BLACK}, {8, 13, 11, 7, 0xFFF4ECD8}, {5, 11, 4, 6, Ink.BLACK}, {6, 12, 3, 4, 0xFFF4ECD8}, {10, 15, 6, 3, 0xFFD8C8A4},
				{17, 6, 7, 9, Ink.BLACK}, {18, 7, 5, 8, 0xFFF4ECD8}, {23, 9, 4, 3, Ink.BLACK}, {23, 10, 3, 1, Ink.GOLD}, {21, 8, 1, 2, Ink.BLACK},
				{22, 12, 2, 3, Ink.RED}, {11, 21, 1, 5, Ink.GOLD}, {15, 21, 1, 5, Ink.GOLD}, {11, 25, 3, 1, Ink.GOLD}, {15, 25, 3, 1, Ink.GOLD}};
		int[][] rider = {
				{9, 4, 7, 9, Ink.BLACK}, {10, 6, 5, 6, 0xFF2B8C96}, {8, -4, 9, 9, Ink.BLACK}, {9, -3, 7, 7, 0xFF5F9A4A}, {9, -3, 7, 2, 0xFF8D8F94},
				{12, -7, 2, 4, Ink.RED}, {11, 0, 2, 1, Ink.BLACK}, {14, 0, 2, 1, Ink.BLACK}, {10, 12, 3, 5, 0xFF3A3F8F}};
		int[][] pennant = {{62, 12, 4, 3, 0xFF8D8F94}, {44, 13, 9, 5, Ink.RED}, {53, 14, 2, 2, Ink.RED}};
		int[][] slime = {
				{84, 9, 19, 17, Ink.BLACK}, {85, 10, 17, 15, 0xFF76B85C}, {88, 13, 11, 9, 0xFF4F8F3E}, {86, 11, 15, 1, 0xFFB5E39A},
				{87, 14, 3, 3, Ink.BLACK}, {94, 14, 3, 3, Ink.BLACK}, {91, 20, 2, 1, Ink.BLACK}};
		blocks(page, chicken, x, y);
		blocks(page, rider, x, y);
		page.line(x + 13, y + 8, x + 62, y + 13, 2, Ink.BLACK);
		page.line(x + 13, y + 8, x + 62, y + 13, 1, 0xFFB98A4A);
		blocks(page, pennant, x, y);
		blocks(page, slime, x, y);
		shield(page, x + 74, y + 9, 12, Ink.BLUE);
	}

	private static void blocks(Painting page, int[][] blocks, int x, int y) {
		for (int[] block : blocks) {
			page.block(x + block[0], y + block[1], block[2], block[3], block[4]);
		}
	}

	public static void anvil(Painting page, int x, int y) {
		int[][] parts = {{14, 0, 80, 5, 0xFF6B6E76}, {2, 5, 92, 9, 0xFF565961}, {18, 14, 66, 6, 0xFF6B6E76}, {34, 20, 34, 10, 0xFF44474E}, {30, 30, 42, 5, 0xFF565961}, {20, 35, 62, 9, 0xFF6B6E76}};

		for (int[] part : parts) {
			page.block(x + part[0] - 1, y + part[1] - 1, part[2] + 2, part[3] + 2, Ink.BLACK);
			page.block(x + part[0], y + part[1], part[2], part[3], part[4]);
			page.block(x + part[0], y + part[1], part[2], 1, 0xFF9A9DA6);

			for (int dent = 0; dent < part[2] - 3; dent += 4) {
				page.block(x + part[0] + dent + (part[1] >> 1) % 3, y + part[1] + part[3] - 2, 2, 1, 0xFF33353B);
			}
		}
	}

	/** Moldura de quadro em volta de um item grande. */
	public static void frame(Painting page, int x, int y, int size) {
		page.block(x, y, size, size, Ink.BLACK);
		page.block(x + 1, y + 1, size - 2, size - 2, Ink.GOLD);
		page.block(x + 3, y + 3, size - 6, size - 6, 0xFFE9D5A8);
	}

	/** Barra riscada à pena e preenchida conforme o progresso. */
	public static void bar(Painting page, int x, int y, int width, double fraction, int color) {
		page.block(x, y, width, 4, Ink.SEPIA);
		page.block(x + 1, y + 1, width - 2, 2, Ink.PARCHMENT[5]);
		page.block(x + 1, y + 1, (int) Math.round((width - 2) * Math.clamp(fraction, 0, 1)), 2, color);
	}
}
