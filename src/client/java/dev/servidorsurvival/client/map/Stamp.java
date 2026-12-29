package dev.servidorsurvival.client.map;

import dev.servidorsurvival.client.book.Ink;
import dev.servidorsurvival.client.book.PaintedTexture;
import dev.servidorsurvival.client.book.Painting;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Desenhos que marcam lugares. O pé do desenho fica no lugar marcado. */
public enum Stamp {
	CROSS(Stamp::cross),
	HOUSE((page, x, y) -> house(page, x, y, 0xFFB5561F)),
	TOWER(Stamp::tower),
	MINE(Stamp::mine),
	CHEST(Stamp::chest),
	SKULL(Stamp::skull),
	VILLAGE(Stamp::village),
	CASTLE(Stamp::castle),
	NETHER_PORTAL(Stamp::netherPortal),
	END_PORTAL(Stamp::endPortal),
	ANCIENT_CITY(Stamp::ruins),
	TOMB(Stamp::tomb);

	/** Os que o jogador escolhe para as anotações dele. */
	public static final List<Stamp> NOTES = List.of(CROSS, HOUSE, TOWER, MINE, CHEST, SKULL);

	private static final int CELL = 34;
	private static final int FOOT = 27;
	private static final int STONE = 0xFFCFC9BA;
	private static final int STONE_SHADE = 0xFFB9B3A6;
	private static final int WALL = 0xFFEDDCB2;
	private static final PaintedTexture SHEET = new PaintedTexture("stamps", values().length * CELL, CELL);
	private static boolean painted;

	private interface Drawing {
		void paint(Painting page, int x, int y);
	}

	private final Drawing drawing;

	Stamp(Drawing drawing) {
		this.drawing = drawing;
	}

	/** {@code x} e {@code y} são o lugar marcado, na tela. */
	public void draw(GuiGraphicsExtractor graphics, int x, int y) {
		if (!painted) {
			painted = true;
			Painting sheet = new Painting(values().length * CELL, CELL);

			for (Stamp stamp : values()) {
				stamp.drawing.paint(sheet, stamp.ordinal() * CELL + CELL / 2, FOOT);
			}

			SHEET.show(sheet);
		}

		SHEET.draw(graphics, x - CELL / 2, y - FOOT, ordinal() * CELL, 0, CELL, CELL);
	}

	private static void cross(Painting page, int x, int y) {
		for (int color : new int[] {Ink.BLACK, Ink.RED}) {
			int thickness = color == Ink.BLACK ? 4 : 2;
			int inset = color == Ink.BLACK ? 0 : 1;
			page.line(x - 5 + inset, y - 8 + inset, x + 3 + inset, y + inset, thickness, color);
			page.line(x + 3 + inset, y - 8 + inset, x - 5 + inset, y + inset, thickness, color);
		}
	}

	private static void house(Painting page, int x, int y, int roof) {
		for (int row = 0; row < 4; row++) {
			page.block(x - 1 - row, y - 8 + row, 2 * row + 3, 1, Ink.BLACK);

			if (row > 0) {
				page.block(x - row, y - 8 + row, 2 * row + 1, 1, roof);
			}
		}

		page.block(x - 4, y - 4, 9, 5, Ink.BLACK);
		page.block(x - 3, y - 4, 7, 4, WALL);
		page.block(x, y - 2, 2, 2, Ink.BLACK);
	}

	private static void village(Painting page, int x, int y) {
		house(page, x - 8, y - 6, Ink.RED);
		house(page, x + 7, y - 7, Ink.RED);
		house(page, x, y, 0xFFB5561F);
	}

	private static void tower(Painting page, int x, int y) {
		page.block(x - 5, y - 15, 11, 16, Ink.BLACK);
		page.block(x - 4, y - 12, 9, 12, STONE);
		page.block(x + 2, y - 12, 3, 12, STONE_SHADE);

		for (int tooth = 0; tooth < 3; tooth++) {
			page.block(x - 5 + tooth * 4, y - 18, 3, 3, Ink.BLACK);
			page.dot(x - 4 + tooth * 4, y - 17, STONE);
			page.dot(x - 4 + tooth * 4, y - 16, STONE);
		}

		page.block(x, y - 10, 1, 3, Ink.BLACK);
		page.block(x - 1, y - 4, 3, 4, Ink.BLACK);
	}

	/** Boca de mina escorada, com a escuridão dentro. */
	private static void mine(Painting page, int x, int y) {
		for (int row = 0; row < 12; row++) {
			int half = Math.min(9, 3 + row);
			page.block(x - half, y - 11 + row, 2 * half + 1, 1, Ink.BLACK);
			page.block(x - half + 1, y - 11 + row, 2 * half - 1, 1, row % 3 == 0 ? STONE_SHADE : 0xFF9A8872);
		}

		page.block(x - 5, y - 8, 11, 9, Ink.BLACK);
		page.block(x - 4, y - 7, 9, 2, Ink.BRONZE);
		page.block(x - 4, y - 5, 2, 6, Ink.BRONZE);
		page.block(x + 3, y - 5, 2, 6, Ink.BRONZE);
	}

	private static void chest(Painting page, int x, int y) {
		page.block(x - 7, y - 10, 15, 11, Ink.BLACK);
		page.block(x - 6, y - 9, 13, 3, 0xFFB57B34);
		page.block(x - 6, y - 5, 13, 5, Ink.BRONZE);
		page.block(x - 6, y - 9, 13, 1, 0xFFD39A4E);
		page.block(x - 1, y - 7, 3, 4, Ink.BLACK);
		page.block(x, y - 6, 1, 2, Ink.LIGHT);
	}

	private static void skull(Painting page, int x, int y) {
		page.disc(x, y - 7, 6, Ink.BLACK);
		page.disc(x, y - 7, 5, 0xFFF2E9D2);
		page.block(x - 4, y - 3, 9, 4, Ink.BLACK);
		page.block(x - 3, y - 3, 7, 3, 0xFFF2E9D2);
		page.block(x - 3, y - 8, 2, 3, Ink.BLACK);
		page.block(x + 2, y - 8, 2, 3, Ink.BLACK);
		page.dot(x, y - 4, Ink.BLACK);
		page.block(x - 2, y - 2, 1, 2, Ink.BLACK);
		page.block(x, y - 2, 1, 2, Ink.BLACK);
		page.block(x + 2, y - 2, 1, 2, Ink.BLACK);
	}

	private static void castle(Painting page, int x, int y) {
		int foot = y - 4;
		page.block(x - 12, foot - 7, 25, 12, Ink.BLACK);
		page.block(x - 11, foot - 6, 23, 10, STONE_SHADE);

		for (int side : new int[] {-12, 5}) {
			page.block(x + side, foot - 14, 8, 19, Ink.BLACK);
			page.block(x + side + 1, foot - 12, 6, 16, STONE);

			for (int tooth = 0; tooth < 8; tooth += 3) {
				page.block(x + side + tooth, foot - 16, 2, 2, Ink.BLACK);
			}
		}

		page.block(x - 2, foot - 1, 5, 6, Ink.BLACK);
		page.block(x, foot - 22, 1, 15, Ink.BLACK);
		page.block(x + 1, foot - 22, 10, 6, Ink.RED);
		page.block(x + 1, foot - 22, 10, 1, Ink.BLACK);
		page.block(x + 1, foot - 16, 7, 1, Ink.BLACK);
	}

	private static void netherPortal(Painting page, int x, int y) {
		page.block(x - 5, y - 15, 11, 16, Ink.BLACK);
		page.block(x - 3, y - 13, 7, 12, 0xFF7A3FC0);
		page.block(x - 2, y - 11, 2, 1, 0xFFC79AF0);
		page.block(x + 1, y - 9, 2, 1, 0xFFC79AF0);
		page.block(x - 1, y - 6, 2, 1, 0xFFC79AF0);
		page.block(x + 2, y - 4, 1, 1, 0xFFC79AF0);
	}

	private static void endPortal(Painting page, int x, int y) {
		for (int row = -5; row <= 5; row++) {
			int half = (int) Math.round(Math.sqrt(1 - row * row / 30.0) * 11);
			page.block(x - half, y - 5 + row, 2 * half + 1, 1, Ink.BLACK);

			if (Math.abs(row) < 5) {
				page.block(x - half + 1, y - 5 + row, 2 * half - 1, 1, 0xFFDDD59A);
			}

			if (Math.abs(row) < 4) {
				page.block(x - half + 3, y - 5 + row, 2 * half - 5, 1, 0xFF14202B);
			}
		}

		page.dot(x - 4, y - 6, 0xFF6FF0E0);
		page.dot(x + 2, y - 4, 0xFFC79AF0);
		page.dot(x + 5, y - 6, 0xFF6FF0E0);
		page.dot(x - 1, y - 3, 0xFFF2E9D2);
	}

	private static void ruins(Painting page, int x, int y) {
		int foot = y - 2;
		page.block(x - 9, foot - 10, 4, 13, Ink.BLACK);
		page.block(x + 6, foot - 7, 4, 10, Ink.BLACK);
		page.block(x - 9, foot - 12, 12, 3, Ink.BLACK);
		page.block(x - 8, foot - 9, 2, 11, 0xFF23565E);
		page.block(x + 7, foot - 6, 2, 8, 0xFF23565E);
		page.block(x - 3, foot - 3, 7, 6, Ink.BLACK);
		page.block(x - 1, foot - 1, 3, 3, 0xFF6FF0E0);
	}

	private static void tomb(Painting page, int x, int y) {
		page.block(x - 4, y - 12, 9, 13, Ink.BLACK);
		page.block(x - 3, y - 13, 7, 1, Ink.BLACK);
		page.block(x - 3, y - 12, 7, 12, STONE);
		page.block(x + 2, y - 12, 2, 12, STONE_SHADE);
		page.block(x, y - 10, 1, 6, Ink.BLACK);
		page.block(x - 1, y - 8, 3, 1, Ink.BLACK);
		page.block(x - 7, y, 15, 1, Ink.BLACK);
		page.block(x - 6, y - 2, 1, 2, Ink.GREEN);
		page.block(x + 6, y - 3, 1, 3, Ink.GREEN);
	}
}
