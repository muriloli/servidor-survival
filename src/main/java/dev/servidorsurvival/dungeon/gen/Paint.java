package dev.servidorsurvival.dungeon.gen;

/** Esculpe formas direto nos blocos de uma terra aberta. */
final class Paint {
	private final Grid grid;

	Paint(Grid grid) {
		this.grid = grid;
	}

	void put(int x, int y, int z, int id) {
		grid.set(x, y, z, id);
	}

	void put(int x, int y, int z, String id) {
		grid.set(x, y, z, Palette.of(id));
	}

	boolean air(int x, int y, int z) {
		return !grid.has(x, y, z) || grid.get(x, y, z) == Palette.AIR;
	}

	void fill(Shape shape, String block) {
		fill(shape, Shape.Material.of(block));
	}

	void fill(Shape shape, Shape.Material material) {
		double[] box = shape.box();
		int x0 = Math.max(Num.floor(box[0]), 1), y0 = Math.max(Num.floor(box[1]), 1), z0 = Math.max(Num.floor(box[2]), 1);
		int x1 = Math.min(Num.ceil(box[3]), grid.nx - 2), y1 = Math.min(Num.ceil(box[4]), grid.ny - 2), z1 = Math.min(Num.ceil(box[5]), grid.nz - 2);
		for (int y = y0; y <= y1; y++) {
			for (int z = z0; z <= z1; z++) {
				for (int x = x0; x <= x1; x++) {
					double depth = shape.field().at(x + 0.5, y + 0.5, z + 0.5);
					if (depth > 0) {
						continue;
					}
					int id = material.at(x, y, z, depth);
					if (id >= 0) {
						grid.set(x, y, z, id);
					}
				}
			}
		}
	}
}
