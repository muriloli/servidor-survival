package dev.servidorsurvival.client.book;

import dev.servidorsurvival.client.graphics.GraphicsFeature;
import dev.servidorsurvival.client.graphics.GraphicsPreset;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** A mesma paisagem em cada nível de gráficos, só com os efeitos que ele liga. */
public final class SceneArt {
	public static final int WIDTH = 54;
	public static final int HEIGHT = 32;

	private static final int SKY = 0xFFC9D3CB;
	private static final int FAR = 0xFF9FAFAF;
	private static final int LAND = 0xFFB9B878;
	private static final int BLADE = 0xFF5F7F37;
	private static final int CROWN = 0xFF7F9A48;
	private static final int CROWN_LIGHT = 0xFFA3B963;
	private static final int TREE_X = 38;

	private static final PaintedTexture SHEET = new PaintedTexture("scenes", WIDTH, GraphicsPreset.values().length * HEIGHT);
	private static boolean painted;

	private SceneArt() {
	}

	public static void draw(GuiGraphicsExtractor graphics, GraphicsPreset preset, int x, int y) {
		if (!painted) {
			Painting sheet = new Painting(WIDTH, GraphicsPreset.values().length * HEIGHT);

			for (GraphicsPreset each : GraphicsPreset.values()) {
				sheet.paste(paint(each), 0, each.ordinal() * HEIGHT);
			}

			SHEET.show(sheet);
			painted = true;
		}

		SHEET.draw(graphics, x, y, 0, preset.ordinal() * HEIGHT, WIDTH, HEIGHT);
	}

	private static Painting paint(GraphicsPreset preset) {
		Painting scene = new Painting(WIDTH, HEIGHT);
		scene.block(0, 0, WIDTH, HEIGHT, SKY);

		if (preset.includes(GraphicsFeature.DISTANT_TERRAIN)) {
			paintMountains(scene);
		}

		for (int column = 0; column < WIDTH; column++) {
			scene.block(column, ground(column), 1, HEIGHT, LAND);
			scene.dot(column, ground(column), Ink.BLACK);
		}

		if (preset.includes(GraphicsFeature.GRASS)) {
			paintGrass(scene, preset == GraphicsPreset.ULTRA ? 2 : 4);
		}

		paintTree(scene, preset.includes(GraphicsFeature.FOLIAGE));

		if (preset.includes(GraphicsFeature.WIND)) {
			paintGust(scene, 5, 7, 15);
			paintGust(scene, 12, 12, 11);
		}

		if (preset.includes(GraphicsFeature.LEAVES)) {
			int[][] leaves = {{27, 14}, {23, 18}, {30, 19}, {18, 21}, {47, 20}, {25, 23}};

			for (int[] leaf : leaves) {
				scene.block(leaf[0], leaf[1], 2, 1, Ink.RED);
			}
		}

		scene.outline(0, 0, WIDTH, HEIGHT, Ink.BLACK);
		return scene;
	}

	private static int ground(int column) {
		return (int) Math.round(23 - Math.sin(column / 11.0) * 2);
	}

	private static void paintMountains(Painting scene) {
		int[][] peaks = {{8, 9}, {22, 5}, {50, 8}};

		for (int[] peak : peaks) {
			for (int row = peak[1]; row < HEIGHT; row++) {
				int half = row - peak[1];
				scene.block(peak[0] - half, row, 2 * half + 1, 1, FAR);
				scene.dot(peak[0] - half, row, Ink.SEPIA);
				scene.dot(peak[0] + half, row, Ink.SEPIA);
			}
		}
	}

	private static void paintGrass(Painting scene, int gap) {
		for (int column = 1; column < WIDTH; column += gap) {
			int tall = 2 + (int) (Painting.random(column, 0, 5) * 3);
			scene.block(column, ground(column) - tall + 1, 1, tall, BLADE);
			scene.block(column, ground(column) + 4 - tall / 2, 1, tall, BLADE);
		}
	}

	private static void paintTree(Painting scene, boolean full) {
		scene.block(TREE_X - 1, 15, 3, ground(TREE_X) - 14, Ink.BLACK);

		if (!full) {
			scene.block(TREE_X - 6, 6, 13, 10, Ink.BLACK);
			scene.block(TREE_X - 5, 7, 11, 8, CROWN);
			return;
		}

		int[][] tufts = {{-6, 12, 4}, {6, 12, 4}, {-3, 8, 5}, {4, 7, 5}, {0, 12, 5}};

		for (int[] tuft : tufts) {
			scene.disc(TREE_X + tuft[0], tuft[1], tuft[2], Ink.BLACK);
		}

		for (int[] tuft : tufts) {
			scene.disc(TREE_X + tuft[0], tuft[1], tuft[2] - 1, CROWN);
		}

		for (int[] tuft : tufts) {
			scene.block(TREE_X + tuft[0] - 2, tuft[1] - tuft[2] + 2, 3, 1, CROWN_LIGHT);
		}
	}

	/** Risco com a ponta enrolada, como o vento dos mapas antigos. */
	private static void paintGust(Painting scene, int x, int y, int length) {
		scene.block(x, y, length, 1, Ink.SEPIA);
		scene.block(x + length, y - 2, 1, 2, Ink.SEPIA);
		scene.block(x + length - 2, y - 3, 2, 1, Ink.SEPIA);
	}
}
