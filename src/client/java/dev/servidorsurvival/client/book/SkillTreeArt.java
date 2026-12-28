package dev.servidorsurvival.client.book;

import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/** Árvore de um ramo de habilidades. Os galhos que o jogador já percorreu ganham casca, e as habilidades aprendidas ganham folhas. */
public final class SkillTreeArt {
	public static final int RADIUS = 11;
	public static final int MASTER_RADIUS = 13;

	private static final int BARK_DARK = 0xFF3A2415;
	private static final int BARK = 0xFF6B4526;
	private static final int BARK_LIGHT = 0xFF8D6136;
	private static final int TUFTS = 34;
	private static final int[][] ROOTS = {{-34, 26}, {-20, 30}, {18, 30}, {36, 25}};

	/** Uma habilidade no desenho. {@code parents} são os números das habilidades de onde saem os galhos até ela. */
	public record Knot(int x, int y, boolean master, List<Integer> parents, boolean owned, boolean available) {
		public int radius() {
			return master ? MASTER_RADIUS : RADIUS;
		}
	}

	private SkillTreeArt() {
	}

	public static void paint(Painting page, List<Knot> knots, BookLook look) {
		trunk(page, knots.getFirst());

		for (Knot knot : knots) {
			knot.parents().forEach(parent -> branch(page, knots.get(parent), knot, knots.indexOf(knot)));
		}

		crowns(page, IntStream.range(1, knots.size()).filter(i -> knots.get(i).owned()).boxed().flatMap(i -> tufts(knots.get(i), i)).toList(), look);

		for (Knot knot : knots) {
			int radius = knot.radius();
			page.disc(knot.x(), knot.y(), radius, Ink.BLACK);
			page.disc(knot.x(), knot.y(), radius - 1, knot.owned() ? Ink.GOLD : knot.available() ? Ink.LIGHT : 0xFFB3955F);
			page.disc(knot.x(), knot.y(), radius - 3, knot.owned() ? look.field() : Ink.PARCHMENT[knot.available() ? 6 : 3]);
		}
	}

	private static void trunk(Painting page, Knot root) {
		int x = root.x();
		int y = root.y() + 8;

		for (int row = 0; row < 14; row++) {
			int half = 6 + (row * row >> 4);
			page.block(x - half, y + row, 2 * half, 1, BARK_DARK);
			page.block(x - half + 1, y + row, 2 * half - 2, 1, BARK);
			page.block(x - half + 2, y + row, 2, 1, BARK_LIGHT);
		}

		for (int[] end : ROOTS) {
			page.line(x + end[0] / 4, y + 10, x + end[0], y + end[1] - 11, 2, BARK_DARK);
		}

		for (int blade = -52; blade < 54; blade += 5) {
			page.block(x + blade, y + 13 + (int) (Painting.random(blade, 3, 0) * 3), 1, 2, Ink.GREEN);
		}
	}

	private static void branch(Painting page, Knot from, Knot to, int number) {
		int thickness = from.parents().isEmpty() ? 7 : from.parents().size() > 1 ? 3 : 5;

		for (int step = 0; step <= 60; step++) {
			double t = step / 60.0;
			int x = (int) Math.round(from.x() + (to.x() - from.x()) * Painting.smooth(t) + Math.sin(step / 5.0 + number) * 1.2);
			int y = (int) Math.round(from.y() + (to.y() - from.y()) * t);
			int width = Math.max(1, (int) Math.round(thickness * (1 - t * 0.5)));

			if (from.owned() && to.owned()) {
				page.block(x - width / 2 - 1, y, width + 2, 1, BARK_DARK);
				page.block(x - width / 2, y, width, 1, BARK);
				page.dot(x - width / 2, y, BARK_LIGHT);
			} else if (step % 2 == 1) {
				page.dot(x - width / 2, y, Ink.FADED);
				page.dot(x + width / 2 + 1, y, Ink.FADED);
			}
		}
	}

	private static Stream<int[]> tufts(Knot knot, int number) {
		return IntStream.range(0, TUFTS).mapToObj(i -> {
			double angle = i * 2.4 + number;
			double reach = 16 * Math.sqrt((i + 1) / (double) TUFTS) + Painting.random(number, i, 10) * 3;
			return new int[] {(int) Math.round(knot.x() + Math.cos(angle) * reach * 1.3), (int) Math.round(knot.y() + Math.sin(angle) * reach * 0.8)};
		});
	}

	/** Todas as copas de uma vez, para as que se encostam virarem uma só. */
	private static void crowns(Painting page, List<int[]> tufts, BookLook look) {
		tufts.forEach(tuft -> page.disc(tuft[0], tuft[1], 5, BARK_DARK));
		tufts.forEach(tuft -> page.disc(tuft[0], tuft[1], 4, look.leafDark()));

		for (int i = 0; i < tufts.size(); i++) {
			int x = tufts.get(i)[0];
			int y = tufts.get(i)[1];
			page.block(x - 2, y - 3, 2, 1, look.leafLight());

			if (i % 2 == 1) {
				page.block(x, y - 2, 2, 1, look.leafLight());
			}

			if (i % 3 == 0) {
				page.block(x + 1, y + 2, 2, 1, BARK_DARK);
			}
		}
	}
}
