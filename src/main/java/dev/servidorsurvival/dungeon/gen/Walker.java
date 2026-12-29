package dev.servidorsurvival.dungeon.gen;

import static dev.servidorsurvival.dungeon.gen.Num.DIRS;

import java.util.Arrays;
import java.util.BitSet;
import java.util.List;

/** Anda pela masmorra inteira com todas as portas abertas, para garantir que nada ficou fora de alcance. */
final class Walker {
	private final Grid grid;
	private final BitSet blocked = new BitSet();
	private final int lava;
	private final byte[] seen;
	private int[] queue = new int[1 << 14];
	private int size;

	private Walker(Grid grid, boolean dry) {
		this.grid = grid;
		lava = dry ? Palette.of("lava") : -1;
		seen = new byte[grid.block.length];
		for (Prop prop : grid.props) {
			if (prop.solid) {
				blocked.set(grid.at(prop.x, prop.y, prop.z));
			}
		}
	}

	/** `dry` proíbe pisar em lava. */
	static byte[] walk(Grid grid, boolean dry) {
		Walker walker = new Walker(grid, dry);
		walker.enter();
		walker.spread();
		return walker.seen;
	}

	private boolean push(int x, int y, int z) {
		int i = grid.at(x, y, z);
		if (!grid.has(x, y, z) || seen[i] != 0 || blocked.get(i) || grid.block[i] == lava || !grid.canStand(x, y, z)) {
			return false;
		}
		seen[i] = 1;
		if (size == queue.length) {
			queue = Arrays.copyOf(queue, size * 2);
		}
		queue[size++] = i;
		return true;
	}

	private void enter() {
		Room entry = grid.plan.rooms.get(grid.plan.entrance);
		for (int r = 0; r < entry.rx; r++) {
			for (int z = -r; z <= r; z++) {
				for (int x = -r; x <= r; x++) {
					if (push(entry.x + x, entry.y, entry.z + z)) {
						return;
					}
				}
			}
		}
	}

	private void spread() {
		List<Prop> passages = grid.props.stream().filter(p -> p.type.equals("passagem") && p.pair >= 0).toList();
		for (int head = 0; head < size; head++) {
			int i = queue[head];
			int x = i % grid.nx, y = i / grid.layer, z = i % grid.layer / grid.nx;
			for (int[] d : DIRS) {
				push(x + d[0], y, z + d[1]);
				if (!Palette.solid(grid.get(x, y + 2, z))) {
					push(x + d[0], y + 1, z + d[1]);
				}
				if (!Palette.solid(grid.get(x + d[0], y + 1, z + d[1]))) {
					push(x + d[0], y - 1, z + d[1]);
				}
			}
			for (Prop p : passages) {
				if (Math.abs(p.x - x) <= 1 && Math.abs(p.z - z) <= 1 && Math.abs(p.y - y) <= 1) {
					Prop target = grid.props.get(p.pair);
					push(target.x, target.y, target.z);
				}
			}
		}
	}

	/** Diz o que ficou fora de alcance, ou nada quando está tudo certo. */
	static String problem(Grid grid) {
		byte[] seen = walk(grid, grid.plan.wild);
		for (Room room : grid.plan.rooms) {
			if (room.wild) {
				continue;
			}
			int[] count = new int[2];
			room.eachColumn(0, (dx, dz) -> {
				for (int y = 0; y <= 2; y++) {
					if (grid.canStand(room.x + dx, room.y + y, room.z + dz)) {
						count[0]++;
						count[1] += seen[grid.at(room.x + dx, room.y + y, room.z + dz)];
						return;
					}
				}
			});
			if (count[0] == 0 || (double) count[1] / count[0] < 0.8) {
				return "sala " + room.id + " (" + room.kind + ") alcançada " + count[1] + "/" + count[0];
			}
		}
		for (Link link : grid.plan.links) {
			if (link.path == null) {
				continue;
			}
			for (int[] c : link.path) {
				if (seen[grid.at(c[0], c[1], c[2])] == 0) {
					return "corredor " + link.index + " interrompido em " + c[0] + "," + c[1] + "," + c[2];
				}
			}
		}
		for (Prop prop : grid.props) {
			PropKind kind = PropKind.of(prop.type);
			if ((kind.use() || kind.hp() > 0) && !near(grid, seen, prop)) {
				return prop.type + " fora de alcance na sala " + prop.room;
			}
		}
		return null;
	}

	private static boolean near(Grid grid, byte[] seen, Prop prop) {
		for (int dy = -6; dy <= 1; dy++) {
			if (seen[grid.at(prop.x, prop.y + dy, prop.z)] != 0) {
				return true;
			}
			for (int[] d : DIRS) {
				if (seen[grid.at(prop.x + d[0], prop.y + dy, prop.z + d[1])] != 0) {
					return true;
				}
			}
		}
		return false;
	}
}
