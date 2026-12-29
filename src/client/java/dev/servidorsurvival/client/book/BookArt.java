package dev.servidorsurvival.client.book;

import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** O livro em si: papel, couro, ferragens, fitas e as folhas soltas guardadas dentro dele. */
public final class BookArt {
	public static final int BOOK_WIDTH = 373;
	public static final int BOOK_HEIGHT = 224;
	public static final int PAGE_WIDTH = 180;
	public static final int PAGE_HEIGHT = 210;
	public static final int SPREAD_WIDTH = 2 * PAGE_WIDTH;
	/** Onde as duas páginas começam dentro da capa. */
	public static final int SPREAD_X = 6;
	public static final int SPREAD_Y = 6;
	public static final int COVER_WIDTH = BOOK_WIDTH / 2;

	/** Sobra em volta da capa na pintura do corpo, para as folhas soltas em cima e a sombra embaixo. */
	static final int BODY_TOP = 5;
	static final int BODY_WIDTH = BOOK_WIDTH + 2;
	static final int BODY_HEIGHT = BODY_TOP + BOOK_HEIGHT + 8;
	static final int EDGE_STAGES = 4;

	static final int RIBBON_HEIGHT = 21;
	static final int RIBBON_LENGTH = 22;
	static final int RIBBON_HOVERED = 25;
	static final int RIBBON_CURRENT = 26;

	private static final int FOLD = BOOK_WIDTH / 2;
	private static final int[] RIBBONS = {0xFF9C2418, 0xFFC98A1C, 0xFF3F7A3A, 0xFF2C5796, 0xFF6D3F96, 0xFF1F7F73, 0xFFB5561F, 0xFF7D1F3D, 0xFF5B6B2A, 0xFF46606E};
	private static final Map<BookLook, Painting> BODIES = new ConcurrentHashMap<>();

	private BookArt() {
	}

	/** O papel é a parte mais demorada de pintar e é igual para todos os livros. */
	private static final class Paper {
		private static final Painting BLANK = paint();

		private static Painting paint() {
			Painting spread = new Painting(SPREAD_WIDTH, PAGE_HEIGHT);
			paintPage(spread, 0, -1);
			paintPage(spread, PAGE_WIDTH, 1);
			return spread;
		}
	}

	/** Pinta o papel antes de alguém abrir o livro. */
	public static void prepare() {
		blankSpread();
	}

	public static Painting blankSpread() {
		return Paper.BLANK.copy();
	}

	/** Folhas que passam entre dois capítulos: só linhas escritas, sem dar para ler. */
	static Painting writtenSpread() {
		Painting spread = blankSpread();

		for (int row = 0; row < 17; row++) {
			spread.block(20, 18 + row * 10, 120 + (int) (Painting.random(row, 1, 0) * 28), 1, 0xFFA88A57);
			spread.block(PAGE_WIDTH + 16, 18 + row * 10, 120 + (int) (Painting.random(row, 2, 0) * 28), 1, 0xFFA88A57);
		}

		return spread;
	}

	/** {@code side} -1 é a página da esquerda. A sombra cai na dobra e a borda de fora é gasta. */
	private static void paintPage(Painting spread, int left, int side) {
		for (int y = 0; y < PAGE_HEIGHT; y++) {
			for (int x = 0; x < PAGE_WIDTH; x++) {
				int fromFold = side < 0 ? PAGE_WIDTH - 1 - x : x;
				int fromEdge = Math.min(PAGE_WIDTH - 1 - fromFold, Math.min(y, PAGE_HEIGHT - 1 - y));

				if (fromEdge < 1 && Painting.cloud(x, y, 7, 7) > 0.6) {
					spread.dot(left + x, y, Ink.PARCHMENT[3]);
					continue;
				}

				double value = 0.8 + (Painting.cloud(x, y, 38, 3 + side) - 0.5) * 0.3 + (Painting.cloud(x, y, 9, 5 + side) - 0.5) * 0.13;
				value -= Math.pow(Math.max(0, 1 - fromFold / 20.0), 2) * 0.75;
				value += Math.max(0, 1 - Math.abs(fromFold - 34) / 22.0) * 0.06;
				value -= Math.max(0, 1 - fromEdge / 9.0) * 0.22 * (0.5 + Painting.cloud(x, y, 6, 11));

				if (Painting.random(x, y, 21) > 0.9985) {
					value -= 0.3;
				}

				spread.dot(left + x, y, Painting.shade(Ink.PARCHMENT, value, x, y));
			}
		}
	}

	private static void leather(Painting painting, int left, int top, int width, int height, BookLook look) {
		for (int y = 0; y < height; y++) {
			for (int x = 0; x < width; x++) {
				int fromSide = Math.min(x, width - 1 - x);
				int fromEnd = Math.min(y, height - 1 - y);

				if (fromSide + fromEnd < 2) {
					continue;
				}

				double value = 0.52 + (Painting.cloud(x, y, 14, 31) - 0.5) * 0.4 + (Painting.cloud(x, y, 3, 32) - 0.5) * 0.35
						- Math.max(0, 1 - Math.min(fromSide, fromEnd) / 3.0) * 0.3 + (y < 2 ? 0.3 : 0);
				painting.dot(left + x, top + y, Painting.shade(look.leather(), value, x, y));
			}
		}
	}

	/** Livro aberto, sem as páginas. {@code stage} cresce conforme as folhas passam da pilha da direita para a da esquerda. */
	static Painting body(BookLook look, int stage) {
		Painting body = BODIES.computeIfAbsent(look, BookArt::paintBody).copy();
		int spreadLeft = FOLD - PAGE_WIDTH;
		int spreadTop = BODY_TOP + SPREAD_Y;

		for (int sheet = 0; sheet < 6; sheet++) {
			int color = Ink.PARCHMENT[sheet % 2 == 0 ? 4 : 1];

			if (sheet < 2 + stage) {
				body.block(spreadLeft - sheet - 1, spreadTop + 2 + sheet / 2, 1, PAGE_HEIGHT - 2, color);
			}

			if (sheet < 6 - stage) {
				body.block(spreadLeft + SPREAD_WIDTH + sheet, spreadTop + 2 + sheet / 2, 1, PAGE_HEIGHT - 2, color);
			}
		}

		return body;
	}

	private static Painting paintBody(BookLook look) {
		Painting body = new Painting(BODY_WIDTH, BODY_HEIGHT);
		int bottom = BODY_TOP + BOOK_HEIGHT;
		body.block(3, bottom, BOOK_WIDTH - 2, 3, 0x88000000);
		bookmark(body, FOLD - 46, bottom - 2, 9, 5, 0xFF8E1F14);
		bookmark(body, FOLD - 34, bottom - 2, 8, 4, 0xFF2C5796);
		leather(body, 0, BODY_TOP, BOOK_WIDTH, BOOK_HEIGHT, look);

		for (int row = 0; row < 15; row++) {
			int width = 15 - row;
			int color = row < 1 ? Ink.LIGHT : row % 5 == 4 ? Ink.BRONZE : Ink.GOLD;
			body.block(0, BODY_TOP + row, width, 1, color);
			body.block(BOOK_WIDTH - width, BODY_TOP + row, width, 1, color);
			body.block(0, bottom - 1 - row, width, 1, color);
			body.block(BOOK_WIDTH - width, bottom - 1 - row, width, 1, color);
		}

		looseSheet(body, new int[][] {{FOLD + 88, 0}, {FOLD + 158, 3}, {FOLD + 156, 25}, {FOLD + 86, 25}}, 0xFFD9C08C, 0xFFA88A57);
		looseSheet(body, new int[][] {{FOLD - 172, 2}, {FOLD - 128, 0}, {FOLD - 126, 25}, {FOLD - 172, 25}}, 0xFF7F9CB8, 0xFF5D7A98);
		body.block(FOLD - 5, BODY_TOP, 10, BOOK_HEIGHT, look.leather()[0]);
		body.block(FOLD - PAGE_WIDTH, BODY_TOP + SPREAD_Y + PAGE_HEIGHT, SPREAD_WIDTH, 1, Ink.PARCHMENT[1]);
		body.block(FOLD - PAGE_WIDTH, BODY_TOP + SPREAD_Y + PAGE_HEIGHT + 1, SPREAD_WIDTH, 1, Ink.PARCHMENT[3]);
		return body;
	}

	/** Ponta de fita que sai por baixo do livro, cortada em V. */
	private static void bookmark(Painting body, int x, int y, int length, int cutStart, int color) {
		for (int row = 0; row < length; row++) {
			int cut = Math.max(0, row - cutStart);
			body.block(x, y + row, 8, 1, color);
			body.block(x + 4 - cut, y + row, 2 * cut, 1, 0xFF0D0A08);
			body.dot(x, y + row, Ink.BLACK);
			body.dot(x + 7, y + row, Ink.BLACK);
		}
	}

	private static void looseSheet(Painting body, int[][] corners, int color, int writing) {
		int top = Arrays.stream(corners).mapToInt(corner -> corner[1]).min().orElseThrow();
		int bottom = Arrays.stream(corners).mapToInt(corner -> corner[1]).max().orElseThrow();

		for (int y = top; y <= bottom; y++) {
			double from = Double.MAX_VALUE;
			double to = -Double.MAX_VALUE;

			for (int i = 0; i < corners.length; i++) {
				int[] start = corners[i];
				int[] end = corners[(i + 1) % corners.length];

				if (start[1] != end[1] && y >= Math.min(start[1], end[1]) && y <= Math.max(start[1], end[1])) {
					double x = start[0] + (end[0] - start[0]) * (y - start[1]) / (double) (end[1] - start[1]);
					from = Math.min(from, x);
					to = Math.max(to, x);
				}
			}

			int left = (int) Math.round(from);
			int width = (int) Math.round(to) - left;
			body.block(left, y, width, 1, color);

			if ((y - top) % 3 == 2) {
				body.block(left + 4, y, Math.max(0, width - 9), 1, writing);
			}
		}

		for (int i = 0; i < corners.length; i++) {
			int[] end = corners[(i + 1) % corners.length];
			body.line(corners[i][0], corners[i][1], end[0], end[1], 1, Ink.BLACK);
		}
	}

	/** Capa da frente, com o nome do dono. O símbolo da classe entra depois, porque é o modelo do item. */
	static Painting cover(BookLook look, String owner) {
		int width = COVER_WIDTH;
		int height = BOOK_HEIGHT;
		Painting cover = new Painting(width, height);
		int[] leather = look.leather();
		leather(cover, 0, 0, width, height, look);
		cover.outline(9, 9, width - 18, height - 18, Ink.BRONZE);
		cover.outline(10, 10, width - 20, height - 20, leather[0]);
		cover.outline(13, 13, width - 26, height - 26, Ink.GOLD);
		cover.outline(14, 14, width - 28, height - 28, leather[0]);
		coverCorners(cover);

		int centerX = width / 2;
		int centerY = height / 2;

		for (int i = 0; i < 32; i++) {
			double angle = i / 32.0 * 2 * Math.PI;
			cover.disc((int) Math.round(centerX + Math.cos(angle) * 40), (int) Math.round(centerY + Math.sin(angle) * 40), i % 4 == 0 ? 2 : 0, Ink.GOLD);
		}

		cover.disc(centerX, centerY, 33, Ink.BLACK);
		cover.disc(centerX, centerY, 32, Ink.GOLD);
		cover.disc(centerX, centerY, 30, Ink.BRONZE);
		cover.disc(centerX, centerY, 28, leather[1]);

		if (Quill.canWrite(owner)) {
			Quill.write(cover, owner, centerX - Quill.width(owner, 1) / 2, height - 36, 1, Ink.GOLD);
		}

		clasp(cover, width - 26, centerY - 8, leather[3]);
		return cover;
	}

	private static void coverCorners(Painting cover) {
		for (int corner = 0; corner < 4; corner++) {
			boolean right = corner % 2 == 1;
			boolean low = corner > 1;
			int x = right ? cover.width() : 0;
			int y = low ? cover.height() : 0;

			for (int row = 0; row < 26; row++) {
				int width = 26 - row;
				int color = row < 1 || width < 2 ? Ink.BLACK : row < 2 ? Ink.LIGHT : (row + 2) % 9 == 0 ? Ink.BRONZE : Ink.GOLD;
				cover.block(right ? x - width : x, low ? y - row - 1 : y + row, width, 1, color);
			}

			cover.disc(x + (right ? -8 : 8), y + (low ? -8 : 8), 3, Ink.BRONZE);
			cover.disc(x + (right ? -8 : 8), y + (low ? -8 : 8), 1, Ink.LIGHT);
		}
	}

	private static void clasp(Painting cover, int x, int y, int color) {
		cover.block(x, y, 27, 16, Ink.BLACK);
		cover.block(x + 1, y + 1, 26, 14, color);
		cover.block(x + 1, y + 1, 26, 1, 0x30FFFFFF);
		cover.block(x + 1, y + 3, 10, 10, Ink.GOLD);
		cover.block(x + 3, y + 5, 6, 6, Ink.BRONZE);
		cover.block(x + 5, y + 7, 2, 2, Ink.BLACK);
	}

	/** Fita de tecido presa na beira em {@code edge}. {@code side} -1 sai para a esquerda. */
	static void ribbon(Painting painting, int index, int edge, int top, int side, int length) {
		boolean bright = length > RIBBON_LENGTH;

		for (int row = 0; row < RIBBON_HEIGHT; row++) {
			int cut = Math.max(0, (int) (5 - Math.abs(row - 10) / 2.0));
			int width = length - cut;
			int x = side < 0 ? edge - width : edge;
			int y = top + row;

			if (row == 0 || row == RIBBON_HEIGHT - 1) {
				painting.block(x, y, width, 1, Ink.BLACK);
				continue;
			}

			painting.block(x, y, width, 1, RIBBONS[index % RIBBONS.length]);
			painting.dot(side < 0 ? x : x + width - 1, y, Ink.BLACK);

			if (row == 1 || row == RIBBON_HEIGHT - 2) {
				for (int stitch = 0; stitch < width - 2; stitch += 3) {
					painting.block((side < 0 ? x + 2 : x) + stitch, y, 2, 1, bright ? Ink.LIGHT : Ink.GOLD);
				}
			} else if (Painting.random(row, index, 5) > 0.4) {
				painting.block(x + 1, y, width - 2, 1, row % 2 == 0 ? 0x21000000 : 0x21FFFFFF);
			}
		}

		painting.block(side < 0 ? edge - 2 : edge, top + 1, 2, RIBBON_HEIGHT - 2, 0x59000000);
	}
}
