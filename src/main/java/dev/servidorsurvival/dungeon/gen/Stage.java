package dev.servidorsurvival.dungeon.gen;

import static dev.servidorsurvival.dungeon.gen.Num.DIRS;

import java.util.ArrayList;
import java.util.List;

/** Mapa de ocupação de uma sala, para objetos e enfeites não se atropelarem nem fecharem portas. */
final class Stage {
	static final int TAKEN = 1;
	static final int KEEP_CLEAR = 2;

	final Grid grid;
	final Room room;
	final Rng rng;
	final List<int[]> columns = new ArrayList<>();
	final List<int[]> edges;
	private final int width;
	private final byte[] taken;

	Stage(Grid grid, Room room, Rng rng) {
		this.grid = grid;
		this.room = room;
		this.rng = rng;
		width = room.rx * 2 + 1;
		taken = new byte[width * (room.rz * 2 + 1)];
		room.eachColumn(0, (dx, dz) -> columns.add(new int[] {dx, dz}));
		edges = columns.stream().filter(c -> wall(c[0], c[1]) >= 0).toList();
		keepDoors();
		if (room.pit != null) {
			for (int[] c : columns) {
				if (loose(c[0], c[1])) {
					take(c[0], c[1], KEEP_CLEAR);
				}
			}
		}
	}

	/** Direção da parede encostada nesta coluna, ou menos um no meio da sala. */
	int wall(int dx, int dz) {
		for (int dir = 0; dir < 4; dir++) {
			if (!room.contains(dx + DIRS[dir][0], dz + DIRS[dir][1])) {
				return dir;
			}
		}
		return -1;
	}

	/** Piso que cai quando alguém pisa. */
	boolean loose(int dx, int dz) {
		return grid.areaAt(room.x + dx, room.y - 1, room.z + dz) >= Grid.VOID_AREA;
	}

	private int index(int dx, int dz) {
		return dx + room.rx + (dz + room.rz) * width;
	}

	int state(int dx, int dz) {
		return Math.abs(dx) > room.rx || Math.abs(dz) > room.rz ? 0 : taken[index(dx, dz)];
	}

	private void keepDoors() {
		for (int li : room.links) {
			Link link = grid.plan.links.get(li);
			if (link.path == null) {
				continue;
			}
			int[] end = link.a == room.id ? link.path[0] : link.path[link.path.length - 1];
			int dir = link.a == room.id ? (end[3] + 2) % 4 : end[3];
			int ix = DIRS[dir][0], iz = DIRS[dir][1];
			for (int k = 0; k <= 5; k++) {
				for (int s = -2; s <= 2; s++) {
					take(end[0] - room.x + ix * k + (ix != 0 ? 0 : s), end[2] - room.z + iz * k + (ix != 0 ? s : 0), KEEP_CLEAR);
				}
			}
		}
	}

	void take(int dx, int dz) {
		take(dx, dz, TAKEN);
	}

	void take(int[] spot) {
		take(spot[0], spot[1], TAKEN);
	}

	void take(int dx, int dz, int value) {
		if (Math.abs(dx) > room.rx || Math.abs(dz) > room.rz) {
			return;
		}
		int i = index(dx, dz);
		if (taken[i] != TAKEN) {
			taken[i] = (byte) value;
		}
	}

	void takeSquare(int dx, int dz, int reach) {
		for (int z = -reach; z <= reach; z++) {
			for (int x = -reach; x <= reach; x++) {
				take(dx + x, dz + z);
			}
		}
	}

	boolean free(int dx, int dz, int margin) {
		for (int z = dz - margin; z <= dz + margin; z++) {
			for (int x = dx - margin; x <= dx + margin; x++) {
				if (!room.contains(x, z)) {
					if (x == dx && z == dz) {
						return false;
					}
				} else if (taken[index(x, z)] != 0) {
					return false;
				}
			}
		}
		return true;
	}

	boolean free(int dx, int dz) {
		return free(dx, dz, 0);
	}

	int[] anywhere(int margin) {
		return find(columns, false, margin, 40);
	}

	int[] anywhere(int margin, int tries) {
		return find(columns, false, margin, tries);
	}

	int[] byWall(int margin) {
		return find(edges, false, margin, 40);
	}

	int[] byWall(int margin, int tries) {
		return find(edges, false, margin, tries);
	}

	int[] inMiddle(int margin) {
		return find(columns, true, margin, 40);
	}

	private int[] find(List<int[]> source, boolean middle, int margin, int tries) {
		for (int k = 0; k < tries; k++) {
			int[] spot = rng.pick(source);
			if (middle && Num.hypot((double) spot[0] / room.rx, (double) spot[1] / room.rz) > 0.72) {
				continue;
			}
			if (free(spot[0], spot[1], margin)) {
				return spot;
			}
		}
		return null;
	}

	int get(int dx, int y, int dz) {
		return grid.get(room.x + dx, room.y + y, room.z + dz);
	}

	boolean air(int dx, int y, int dz) {
		return get(dx, y, dz) == Palette.AIR;
	}

	boolean firm(int dx, int dz) {
		return Palette.solid(get(dx, -1, dz));
	}

	/** Só enche ar: nunca cava parede nem piso. */
	void put(int dx, int y, int dz, int id, int meta) {
		if (air(dx, y, dz)) {
			grid.set(room.x + dx, room.y + y, room.z + dz, id, meta);
		}
	}

	void put(int dx, int y, int dz, int id) {
		put(dx, y, dz, id, 0);
	}

	void put(int dx, int y, int dz, String id) {
		put(dx, y, dz, Palette.of(id), 0);
	}

	void put(int dx, int y, int dz, String id, int meta) {
		put(dx, y, dz, Palette.of(id), meta);
	}

	void floor(int dx, int dz, String id) {
		if (get(dx, -1, dz) > Palette.AIR && air(dx, 0, dz)) {
			grid.set(room.x + dx, room.y - 1, room.z + dz, id);
		}
	}

	int top(int dx, int dz) {
		int y = 0;
		while (y < 40 && air(dx, y, dz)) {
			y++;
		}
		return y;
	}

	int top(int[] spot) {
		return top(spot[0], spot[1]);
	}

	boolean hasCeiling(int dx, int dz) {
		return get(dx, top(dx, dz), dz) > Palette.AIR;
	}
}
