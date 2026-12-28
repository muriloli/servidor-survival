package dev.servidorsurvival.client.map;

import java.util.List;

/**
 * Cópia do atlas em volta de uma folha do mapa, para pintar fora da thread do jogo.
 * {@code left} e {@code top} são o primeiro ponto da folha, já com a margem, contados a partir do zero do mundo.
 */
record MapPatch(int left, int top, int blocksPerPoint, int firstCellX, int firstCellZ, int cells, byte[] lands, short[] heights, boolean cave, List<int[]> avoided) {
	static MapPatch copy(MapAtlas atlas, int left, int top, int size, int blocksPerPoint, List<int[]> avoided) {
		int firstCellX = Math.floorDiv(left * blocksPerPoint, MapAtlas.CELL) - MapPainter.SWAY_CELLS;
		int firstCellZ = Math.floorDiv(top * blocksPerPoint, MapAtlas.CELL) - MapPainter.SWAY_CELLS;
		int cells = size * blocksPerPoint / MapAtlas.CELL + 2 * MapPainter.SWAY_CELLS + 1;
		byte[] lands = new byte[cells * cells];
		short[] heights = new short[cells * cells];

		for (int z = 0; z < cells; z++) {
			for (int x = 0; x < cells; x++) {
				lands[z * cells + x] = (byte) atlas.land(firstCellX + x, firstCellZ + z).ordinal();
				heights[z * cells + x] = (short) atlas.height(firstCellX + x, firstCellZ + z);
			}
		}

		dropSpecks(lands, cells);
		return new MapPatch(left, top, blocksPerPoint, firstCellX, firstCellZ, cells, lands, heights, atlas.isCave(), avoided);
	}

	/** Poça ou pedra solta, menor que um traço de pena, viraria só um borrão. */
	private static void dropSpecks(byte[] lands, int cells) {
		byte[] original = lands.clone();

		for (int z = 1; z < cells - 1; z++) {
			for (int x = 1; x < cells - 1; x++) {
				int index = z * cells + x;
				boolean liquid = Land.byId(original[index]).isLiquid();
				int alike = 0;
				byte other = original[index];

				for (int neighborZ = -1; neighborZ <= 1; neighborZ++) {
					for (int neighborX = -1; neighborX <= 1; neighborX++) {
						byte neighbor = original[index + neighborZ * cells + neighborX];

						if (Land.byId(neighbor).isLiquid() == liquid) {
							alike++;
						} else if (neighbor != 0) {
							other = neighbor;
						}
					}
				}

				if (original[index] != 0 && alike <= 4) {
					lands[index] = other;
				}
			}
		}
	}

	Land land(int blockX, int blockZ) {
		return Land.byId(lands[index(blockX, blockZ)]);
	}

	int height(int blockX, int blockZ) {
		return heights[index(blockX, blockZ)];
	}

	private int index(int blockX, int blockZ) {
		int x = Math.clamp(Math.floorDiv(blockX, MapAtlas.CELL) - firstCellX, 0, cells - 1);
		int z = Math.clamp(Math.floorDiv(blockZ, MapAtlas.CELL) - firstCellZ, 0, cells - 1);
		return z * cells + x;
	}
}
