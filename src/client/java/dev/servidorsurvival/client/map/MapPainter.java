package dev.servidorsurvival.client.map;

import dev.servidorsurvival.client.book.Ink;
import dev.servidorsurvival.client.book.Painting;

/**
 * Desenha uma folha do mapa como um cartógrafo: aguada, margem a tinta, ondas e um símbolo para cada tipo de terreno.
 * Tudo depende só da posição no mundo, então folhas vizinhas se encaixam. Perto do que não foi visto, sobra só o lápis.
 */
final class MapPainter {
	static final int TILE = 64;
	/** Alcance de um símbolo mais o da faixa a lápis: o que está além disto não muda a folha. */
	static final int MARGIN = 52;
	/** O traço treme até isto, em casas da cópia. */
	static final int SWAY_CELLS = 5;

	private static final int SIZE = TILE + 2 * MARGIN;
	private static final int INK = 0xFF4A2F1A;
	private static final int PENCIL = Ink.FADED;
	private static final int FAR = 9999;
	private static final int PENCIL_BLOCKS = 56;
	private static final int CAVE_PENCIL_BLOCKS = 14;
	/** De perto, a faixa a lápis não pode tomar a página nem passar da margem. */
	private static final int MAX_PENCIL = 28;
	private static final double SWAY = 4;
	private static final int CELL_WIDTH = 10;
	private static final int CELL_HEIGHT = 7;
	private static final int HIGH_GROUND = 112;
	private static final int SNOW_LINE = 128;
	private static final int CLIFF = 7;

	private final MapPatch patch;
	private final Painting page = new Painting(SIZE, SIZE);
	private final Land[] lands = new Land[SIZE * SIZE];
	private final short[] heights = new short[SIZE * SIZE];
	private final int[] fromUnknown;
	private final int[] fromBorder;
	private final double pencilWidth;
	private final int cliff;

	private MapPainter(MapPatch patch) {
		this.patch = patch;
		pencilWidth = Math.clamp((patch.cave() ? CAVE_PENCIL_BLOCKS : PENCIL_BLOCKS) / patch.blocksPerPoint(), 4, MAX_PENCIL);
		cliff = Math.clamp(Math.round(CLIFF * patch.blocksPerPoint() / 2), 3, CLIFF);
		double sway = Math.max(SWAY, 1.6 * MapAtlas.CELL / patch.blocksPerPoint());
		boolean[] unknown = new boolean[SIZE * SIZE];
		boolean[] border = new boolean[SIZE * SIZE];

		for (int y = 0; y < SIZE; y++) {
			for (int x = 0; x < SIZE; x++) {
				int worldX = patch.left() + x;
				int worldY = patch.top() + y;
				int blockX = (int) Math.floor((worldX + (Painting.cloud(worldX, worldY, 6, 41) - 0.5) * sway) * patch.blocksPerPoint());
				int blockZ = (int) Math.floor((worldY + (Painting.cloud(worldX, worldY, 6, 42) - 0.5) * sway) * patch.blocksPerPoint());
				int index = y * SIZE + x;
				lands[index] = patch.land(blockX, blockZ);
				heights[index] = (short) patch.height(blockX, blockZ);
				unknown[index] = lands[index] == Land.UNKNOWN;
			}
		}

		for (int y = 0; y < SIZE - 1; y++) {
			for (int x = 0; x < SIZE - 1; x++) {
				border[y * SIZE + x] = isBorder(x, y);
			}
		}

		fromUnknown = distances(unknown);
		fromBorder = distances(border);
	}

	static Painting paint(MapPatch patch) {
		MapPainter painter = new MapPainter(patch);
		painter.washes();
		painter.borders();
		painter.symbols();
		return painter.page.part(MARGIN, MARGIN, TILE, TILE);
	}

	/* ---- Medidas ---- */

	/** Distância de cada ponto até o alvo mais próximo, em pontos. */
	private static int[] distances(boolean[] targets) {
		int[] distance = new int[targets.length];

		for (int i = 0; i < targets.length; i++) {
			distance[i] = targets[i] ? 0 : FAR;
		}

		for (int y = 1; y < SIZE; y++) {
			for (int x = 1; x < SIZE - 1; x++) {
				int i = y * SIZE + x;
				distance[i] = Math.min(Math.min(distance[i], Math.min(distance[i - 1], distance[i - SIZE]) + 3), Math.min(distance[i - SIZE - 1], distance[i - SIZE + 1]) + 4);
			}
		}

		for (int y = SIZE - 2; y >= 0; y--) {
			for (int x = SIZE - 2; x > 0; x--) {
				int i = y * SIZE + x;
				distance[i] = Math.min(Math.min(distance[i], Math.min(distance[i + 1], distance[i + SIZE]) + 3), Math.min(distance[i + SIZE + 1], distance[i + SIZE - 1]) + 4);
			}
		}

		for (int i = 0; i < distance.length; i++) {
			distance[i] /= 3;
		}

		return distance;
	}

	/** Onde a margem é riscada: entre terra e água, ou entre o caminho e a rocha de uma caverna. */
	private boolean isBorder(int x, int y) {
		int kind = kind(lands[y * SIZE + x]);
		int right = kind(lands[y * SIZE + x + 1]);
		int below = kind(lands[(y + 1) * SIZE + x]);
		return kind > 0 && (right > 0 && right != kind || below > 0 && below != kind);
	}

	private static int kind(Land land) {
		return switch (land) {
			case UNKNOWN -> 0;
			case ROCK -> 1;
			case VOID -> 2;
			case LAVA -> 3;
			case WATER, ICE -> 4;
			default -> 5;
		};
	}

	/** 0 no que só foi avistado de longe, a lápis, até 1 no que já foi bem visto. */
	private double settled(int x, int y) {
		int worldX = patch.left() + x;
		int worldY = patch.top() + y;
		double edge = pencilWidth * (0.35 + Painting.cloud(worldX, worldY, 13, 43) * 0.65);
		return Math.clamp((fromUnknown[y * SIZE + x] - edge) / (pencilWidth * 0.5), 0, 1);
	}

	/* ---- Aguada e margens ---- */

	private void washes() {
		for (int y = MARGIN; y < MARGIN + TILE; y++) {
			for (int x = MARGIN; x < MARGIN + TILE; x++) {
				int index = y * SIZE + x;
				Land land = lands[index];
				int worldX = patch.left() + x;
				int worldY = patch.top() + y;
				double settled = settled(x, y);

				if (land == Land.UNKNOWN || land == Land.VOID || settled <= Painting.dither(worldX, worldY)) {
					continue;
				}

				double pigment = 0.3 + Painting.cloud(worldX, worldY, 17, 44) * 0.7;
				page.dot(x, y, (pigment > Painting.dither(worldX + 1, worldY + 2) ? 0x78000000 : 0x55000000) | land.wash);

				if (land == Land.WATER || land == Land.LAVA) {
					waves(x, y, worldX, worldY, land);
				} else if (land == Land.ROCK) {
					if ((worldX + worldY) % 4 == 0) {
						page.dot(x, y, 0x55000000 | INK & 0xFFFFFF);
					}
				} else if (!land.isLiquid()) {
					relief(x, y, worldX, worldY, land);
				}
			}
		}
	}

	private void waves(int x, int y, int worldX, int worldY, Land land) {
		int distance = fromBorder[y * SIZE + x];
		int line = distance / 4;

		if (distance % 4 == 0 && line >= 1 && line <= 3 && Painting.cloud(worldX, worldY, 9, 45) > 0.22 + 0.13 * line) {
			page.dot(x, y, land == Land.LAVA ? 0xC07C1710 : 0xB04F7480);
		}
	}

	/** Riscos nas encostas que dão para o sudeste, como se a luz viesse do alto da página. */
	private void relief(int x, int y, int worldX, int worldY, Land land) {
		if (land.isWooded() || patch.cave()) {
			return;
		}

		int drop = heights[(y - 2) * SIZE + x - 2] - heights[(y + 2) * SIZE + x + 2];

		if (drop >= cliff && Math.floorMod(worldX + worldY, 3) == 0 && Painting.cloud(worldX, worldY, 5, 46) > 0.36) {
			page.dot(x, y, 0x90000000 | INK & 0xFFFFFF);
		}
	}

	private void borders() {
		for (int y = MARGIN; y < MARGIN + TILE; y++) {
			for (int x = MARGIN; x < MARGIN + TILE; x++) {
				if (fromBorder[y * SIZE + x] != 0) {
					continue;
				}

				if (settled(x, y) > 0.2) {
					page.dot(x, y, INK);
				} else if (Math.floorMod(patch.left() + x + patch.top() + y, 3) != 0) {
					page.dot(x, y, PENCIL);
				}
			}
		}
	}

	/* ---- Símbolos ---- */

	/** De cima para baixo, para os da frente cobrirem os de trás. */
	private void symbols() {
		for (int row = Math.floorDiv(patch.top(), CELL_HEIGHT) + 1; row * CELL_HEIGHT < patch.top() + SIZE; row++) {
			for (int column = Math.floorDiv(patch.left(), CELL_WIDTH) + 1; column * CELL_WIDTH < patch.left() + SIZE; column++) {
				int x = column * CELL_WIDTH + (row & 1) * CELL_WIDTH / 2 + (int) (Painting.random(column, row, 51) * 5) - 2 - patch.left();
				int y = row * CELL_HEIGHT + (int) (Painting.random(column, row, 52) * 3) - patch.top();

				if (x >= 2 && y >= 2 && x < SIZE - 2 && y < SIZE - 2) {
					symbol(x, y, Painting.random(column, row, 53), Painting.random(column, row, 54));
				}
			}
		}
	}

	private void symbol(int x, int y, double chance, double variation) {
		int index = y * SIZE + x;
		Land land = lands[index];

		if (land == Land.UNKNOWN || fromUnknown[index] < 2 || fromBorder[index] < 4 || isAvoided(x, y)) {
			return;
		}

		boolean inked = settled(x, y) > 0.15;
		int line = inked ? INK : PENCIL;
		int height = heights[index];

		if (!land.isWooded() && !land.isLiquid() && !patch.cave() && land != Land.END && (land == Land.MOUNTAIN || height >= HIGH_GROUND)) {
			if (chance < 0.34) {
				mountain(x, y, line, inked, height, variation);
			}

			return;
		}

		switch (land) {
			case WATER -> {
				if (chance < 0.06 && fromBorder[index] > 15) {
					wave(x, y, inked ? 0xFF4F7480 : PENCIL);
				}
			}
			case FOREST, BLOSSOM -> {
				if (chance < 0.93) {
					tree(x, y, line, fill(land, inked, variation), 3 + (variation > 0.4 ? 1 : 0));
				}
			}
			case JUNGLE -> {
				if (chance < 0.92) {
					tree(x, y, line, fill(land, inked, variation), 4 + (variation > 0.6 ? 1 : 0));
				}
			}
			case TAIGA -> {
				if (chance < 0.84) {
					pine(x, y, line, fill(land, inked, variation), 8 + (int) (variation * 4));
				}
			}
			case SAVANNA -> {
				if (chance < 0.2) {
					acacia(x, y, line, fill(land, inked, variation));
				} else if (chance < 0.45) {
					grass(x, y, line);
				}
			}
			case SWAMP -> {
				if (chance < 0.4) {
					tree(x, y, line, fill(land, inked, variation), 3);
				} else if (chance < 0.75) {
					reeds(x, y, line);
				}
			}
			case CRIMSON, WARPED, MUSHROOM -> {
				if (chance < 0.5) {
					fungus(x, y, line, fill(land, inked, variation));
				}
			}
			case DESERT -> {
				if (chance < 0.08) {
					cactus(x, y, line, inked ? 0xFF7D9150 : paper());
				} else if (chance < 0.24) {
					dune(x, y, line);
				}
			}
			case BADLANDS -> {
				if (chance < 0.24) {
					mesa(x, y, line, fill(land, inked, variation), variation);
				}
			}
			case PLAIN -> {
				if (chance < 0.17) {
					grass(x, y, line);
				} else if (chance < 0.2) {
					tree(x, y, line, fill(Land.FOREST, inked, variation), 3);
				}
			}
			case SNOW -> {
				if (chance < 0.05) {
					pine(x, y, line, fill(Land.TAIGA, inked, variation), 9);
				} else if (chance < 0.17) {
					dune(x, y, line);
				}
			}
			case NETHER, BASALT -> {
				if (chance < 0.28) {
					spike(x, y, line, fill(land, inked, variation), 6 + (int) (variation * 6));
				}
			}
			case END -> {
				if (chance < 0.1) {
					chorus(x, y, line);
				}
			}
			case SOUL, SCULK, BEACH -> {
				if (chance < 0.35) {
					speckles(x, y, inked && land == Land.SCULK ? 0xFF2F9AA0 : line);
				}
			}
			default -> {
			}
		}
	}

	private boolean isAvoided(int x, int y) {
		int worldX = patch.left() + x;
		int worldY = patch.top() + y;
		return patch.avoided().stream().anyMatch(place -> Math.abs(worldX - place[0]) < 14 && worldY > place[1] - 16 && worldY < place[1] + 10);
	}

	private static int fill(Land land, boolean inked, double variation) {
		return inked ? tint(land.wash, 0.92 + variation * 0.22) : paper();
	}

	/** O lápis não tem cor, mas um desenho ainda esconde o de trás. */
	private static int paper() {
		return 0xD0000000 | Ink.parchment(4) & 0xFFFFFF;
	}

	private static int tint(int rgb, double strength) {
		int color = 0xFF;

		for (int shift = 16; shift >= 0; shift -= 8) {
			color = color << 8 | Math.clamp((int) ((rgb >> shift & 0xFF) * strength), 0, 255);
		}

		return color;
	}

	private static boolean isInked(int line) {
		return line == INK;
	}

	private void mountain(int x, int y, int line, boolean inked, int height, double variation) {
		int tall = Math.clamp(7 + (height - 90) / 9, 7, 16) + (int) (variation * 6) - 1;
		double leftSlope = 0.55 + Painting.random(x + patch.left(), y + patch.top(), 61) * 0.25;
		double rightSlope = 0.65 + Painting.random(x + patch.left(), y + patch.top(), 62) * 0.3;

		for (int row = 0; row <= tall; row++) {
			int rowY = y - tall + row;
			double crag = row < 2 ? 0 : (Painting.random(x + patch.left(), (rowY + patch.top()) / 2, 65) - 0.5) * 2;
			int left = x - (int) Math.round(row * leftSlope + crag);
			int right = x + (int) Math.round(row * rightSlope + crag);
			int ridge = Math.clamp(x + (int) Math.round(row * (rightSlope - leftSlope) * 0.5 - crag), left, right);
			boolean snow = height > SNOW_LINE && row < tall * 0.42 + (Math.floorMod(row * 7, 3) - 1);
			page.block(left, rowY, ridge - left + 1, 1, !inked ? paper() : snow ? 0xFFF4EEDC : 0xFFCDBB98);
			page.block(ridge + 1, rowY, Math.max(0, right - ridge), 1, !inked ? paper() : snow ? 0xFFDCD6C6 : 0xFFA18F74);

			if (inked && !snow && row > 3 && row % 2 == 0) {
				page.block(ridge + 2, rowY, Math.max(0, (right - ridge) * 2 / 3 - 1), 1, 0x80000000 | INK & 0xFFFFFF);
			}

			page.dot(left, rowY, line);
			page.dot(right, rowY, line);

			if (row > 1 && row < tall * 0.7) {
				page.dot(ridge, rowY, inked ? 0xA0000000 | INK & 0xFFFFFF : PENCIL);
			}
		}
	}

	/** Copa feita de três tufos, para nenhuma árvore sair redonda. */
	private void tree(int x, int y, int line, int leaves, int size) {
		int seedX = patch.left() + x;
		int seedY = patch.top() + y;
		int lean = Painting.random(seedX, seedY, 63) > 0.5 ? 1 : -1;
		int small = size - 1 - (Painting.random(seedX, seedY, 64) > 0.6 ? 1 : 0);
		int low = y - 1 - small;
		int[][] tufts = {{x - lean * (size - 1), low, small}, {x + lean * (size - 1), low - 1, small}, {x, y - size - 2, size - 1}};
		page.block(x, y - 2, 1, 4, line);
		page.block(x + 1, y - 1, 1, 2, line);

		for (int[] tuft : tufts) {
			page.disc(tuft[0], tuft[1], tuft[2], line);
		}

		for (int[] tuft : tufts) {
			page.disc(tuft[0], tuft[1], tuft[2] - 1, leaves);
		}

		if (isInked(line)) {
			int shade = 0x58000000 | INK & 0xFFFFFF;
			page.block(x + 1, low, size, 1, shade);
			page.block(x - size + 2, low + 1, 2 * size - 2, 1, shade);
			page.block(x + 1, y - size - 1, size - 2, 1, shade);
			page.dot(x - 1, y - size - 3, 0x90F2E2BD);
			page.dot(x, y - size - 4, 0x90F2E2BD);
		}
	}

	private void pine(int x, int y, int line, int leaves, int tall) {
		page.block(x, y - 1, 1, 2, line);

		for (int row = 0; row < tall; row++) {
			int half = Math.min(4, (row + 1) / 2 - (row % 4 == 3 ? 1 : 0));
			int rowY = y - 1 - tall + row;
			page.block(x - half, rowY, 2 * half + 1, 1, line);

			if (half > 0) {
				page.block(x - half + 1, rowY, 2 * half - 1, 1, row == tall - 1 ? line : leaves);

				if (isInked(line) && row < tall - 1) {
					page.block(x + 1, rowY, half - 1, 1, 0x60000000 | INK & 0xFFFFFF);
				}
			}
		}
	}

	private void acacia(int x, int y, int line, int leaves) {
		page.line(x, y, x - 1, y - 4, 1, line);
		page.line(x, y - 2, x + 3, y - 5, 1, line);
		page.block(x - 5, y - 7, 11, 3, line);
		page.block(x - 3, y - 8, 7, 1, line);
		page.block(x - 4, y - 7, 9, 2, leaves);
	}

	private void fungus(int x, int y, int line, int cap) {
		page.block(x, y - 4, 2, 5, line);
		page.block(x - 3, y - 7, 8, 4, line);
		page.block(x - 2, y - 8, 6, 1, line);
		page.block(x - 2, y - 7, 6, 3, cap);
		page.dot(x - 1, y - 6, 0xB0F2E2BD);
		page.dot(x + 2, y - 5, 0xB0F2E2BD);
	}

	private void cactus(int x, int y, int line, int flesh) {
		page.block(x - 1, y - 8, 4, 9, line);
		page.block(x - 4, y - 6, 4, 4, line);
		page.block(x + 2, y - 7, 4, 4, line);
		page.block(x, y - 7, 2, 7, flesh);
		page.block(x - 3, y - 5, 1, 2, flesh);
		page.block(x + 4, y - 6, 1, 2, flesh);
	}

	private void dune(int x, int y, int line) {
		page.block(x - 4, y, 2, 1, line);
		page.block(x - 2, y - 1, 4, 1, line);
		page.block(x + 2, y, 3, 1, line);
	}

	private void mesa(int x, int y, int line, int stone, double variation) {
		int tall = 6 + (int) (variation * 4);
		page.block(x - 5, y - tall, 11, tall + 1, line);
		page.block(x - 4, y - tall + 1, 9, tall, stone);
		page.block(x - 6, y - 2, 13, 3, line);
		page.block(x - 5, y - 1, 11, 1, stone);

		if (isInked(line)) {
			page.block(x - 4, y - tall + 3, 9, 1, 0x70F2E2BD);
			page.block(x + 2, y - tall + 1, 3, tall - 2, 0x50000000 | INK & 0xFFFFFF);
		}
	}

	private void spike(int x, int y, int line, int stone, int tall) {
		for (int row = 0; row <= tall; row++) {
			int half = 1 + row * 2 / tall;
			page.block(x - half, y - tall + row, 2 * half, 1, line);
			page.block(x - half + 1, y - tall + row, 2 * half - 2, 1, stone);
		}
	}

	private void chorus(int x, int y, int line) {
		page.block(x, y - 6, 1, 7, line);
		page.block(x - 3, y - 5, 4, 1, line);
		page.block(x, y - 3, 4, 1, line);
		page.block(x - 4, y - 7, 2, 2, isInked(line) ? 0xFF8A5FA8 : line);
		page.block(x + 3, y - 5, 2, 2, isInked(line) ? 0xFF8A5FA8 : line);
		page.block(x, y - 8, 2, 2, isInked(line) ? 0xFF8A5FA8 : line);
	}

	private void reeds(int x, int y, int line) {
		page.block(x - 2, y - 3, 1, 4, line);
		page.block(x, y - 5, 1, 6, line);
		page.block(x + 2, y - 4, 1, 5, line);
	}

	private void grass(int x, int y, int line) {
		page.dot(x - 2, y - 1, line);
		page.dot(x - 1, y, line);
		page.block(x, y - 2, 1, 3, line);
		page.dot(x + 1, y, line);
		page.dot(x + 2, y - 1, line);
	}

	private void speckles(int x, int y, int line) {
		page.dot(x - 3, y, line);
		page.dot(x, y - 2, line);
		page.dot(x + 2, y + 1, line);
		page.dot(x + 4, y - 1, line);
	}

	private void wave(int x, int y, int line) {
		page.dot(x - 4, y, line);
		page.block(x - 3, y - 1, 2, 1, line);
		page.block(x - 1, y, 2, 1, line);
		page.block(x + 1, y - 1, 2, 1, line);
		page.dot(x + 3, y, line);
	}
}
