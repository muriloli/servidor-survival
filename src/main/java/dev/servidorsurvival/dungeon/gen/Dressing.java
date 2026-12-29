package dev.servidorsurvival.dungeon.gen;

import static dev.servidorsurvival.dungeon.gen.Num.DIRS;
import static dev.servidorsurvival.dungeon.gen.Num.hypot;
import static dev.servidorsurvival.dungeon.gen.Num.round;

import dev.servidorsurvival.dungeon.gen.DungeonType.Decor;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Piso, desníveis, luzes e enfeites das salas. */
final class Dressing {
	private static final Set<String> FLAT = Set.of("fonte", "mercador", "altar", "blocos", "armadilhas");
	private static final Set<String> LIGHT_DECOR = Set.of("plants", "hanging", "webs", "chains");

	private final Grid grid;
	private final DungeonType.Theme theme;

	private Dressing(Grid grid) {
		this.grid = grid;
		this.theme = grid.theme;
	}

	static void dress(Grid grid, Rng rng) {
		new Dressing(grid).dress(rng);
	}

	private void dress(Rng rng) {
		List<Stage> stages = new ArrayList<>();
		for (Room room : grid.plan.rooms) {
			if (!room.wild) {
				stages.add(new Stage(grid, room, rng.fork("sala" + room.id)));
			}
		}
		for (Stage s : stages) {
			if (!s.room.secret) {
				paintFloor(s);
			}
			Props.place(grid, s);
			raiseRelief(s);
		}
		openWindows();
		for (Stage s : stages) {
			lightRoom(s);
		}
		lightCorridors();
		for (Stage s : stages) {
			if (s.room.secret) {
				continue;
			}
			List<Decor> options = new ArrayList<>(theme.decor);
			int budget = s.room.size == 'S' ? 2 : s.room.size == 'L' ? 4 : 3;
			for (int k = 0; k < budget && !options.isEmpty(); k++) {
				Decor pick = s.rng.weighted(options, Decor::weight);
				options.remove(pick);
				if (!s.room.kind.equals("blocos") || LIGHT_DECOR.contains(pick.id())) {
					Stamps.stamp(s, theme, pick);
				}
			}
		}
	}

	/** Desenho do piso. A última sala tem sempre anéis, para a pessoa se situar na luta. */
	private void paintFloor(Stage s) {
		Room room = s.room;
		String pattern = RoomKind.of(room.kind).last() ? "rings" : room.kind.equals("fonte") || room.kind.equals("mercador") ? "border"
				: s.rng.weighted("none", 5, "border", 2, "cross", 1, "checker", 1, "rings", 1);
		if (pattern.equals("none")) {
			return;
		}
		Set<Integer> border = new HashSet<>();
		s.edges.forEach(c -> border.add(c[0] * 1000 + c[1]));
		for (int[] c : s.columns) {
			int dx = c[0], dz = c[1];
			double distance = room.shape.equals("rect") ? Math.max((double) Math.abs(dx) / room.rx, (double) Math.abs(dz) / room.rz) * room.rx : hypot(dx, dz);
			int ring = round(distance);
			boolean paint = switch (pattern) {
				case "border" -> border.contains(dx * 1000 + dz);
				case "cross" -> (dx == 0 || dz == 0) && Math.abs(dx + dz) < room.rx - 1;
				case "checker" -> (dx + dz) % 4 == 0 && dx % 2 == 0;
				default -> room.pit != null ? !s.loose(dx, dz) && (ring == room.pit[0] - 1 || ring == room.pit[1] + 1) : ring == 5 || ring == room.rx - 2;
			};
			if (paint) {
				s.floor(dx, dz, theme.accent);
			}
		}
	}

	/** Desníveis: palco, degrau em volta ou passarela alta para os atiradores. */
	private void raiseRelief(Stage s) {
		Room room = s.room;
		if (room.size == 'S' || room.secret || FLAT.contains(room.kind)) {
			return;
		}
		String kind = RoomKind.of(room.kind).last() ? "none" : s.rng.weighted("none", 3, "ring", 2, "stage", 3, "ledge", room.h >= 7 ? 3 : 0);
		if (kind.equals("ring")) {
			for (int[] c : s.columns) {
				if (Math.max((double) Math.abs(c[0]) / room.rx, (double) Math.abs(c[1]) / room.rz) > 0.78 && s.state(c[0], c[1]) == 0) {
					s.put(c[0], 0, c[1], grid.pick(theme.floor, c[0], 0, c[1]));
				}
			}
			for (int[] c : s.columns) {
				if (!s.air(c[0], 0, c[1])) {
					s.take(c);
				}
			}
		} else if (!kind.equals("none")) {
			int size = 2;
			int[] spot = s.anywhere(size, 60);
			if (spot == null) {
				return;
			}
			int height = kind.equals("ledge") ? 2 : 1;
			for (int z = -size; z <= size; z++) {
				for (int x = -size; x <= size; x++) {
					int dx = spot[0] + x, dz = spot[1] + z;
					if (!room.contains(dx, dz)) {
						continue;
					}
					if (height == 2 && Math.max(Math.abs(x), Math.abs(z)) == size) {
						s.put(dx, 0, dz, theme.accent);
					} else {
						for (int y = 0; y < height; y++) {
							s.put(dx, y, dz, y == height - 1 ? Palette.of(theme.accent) : grid.pick(theme.floor, dx, y, dz));
						}
					}
					s.take(dx, dz);
				}
			}
			room.perch = new int[] {room.x + spot[0], room.y + height, room.z + spot[1]};
		}
	}

	private void hang(int x, int y, int z) {
		int top = y;
		while (grid.get(x, top, z) == Palette.AIR && top < y + 16) {
			top++;
		}
		if (grid.get(x, top, z) <= Palette.AIR || top - y < 4) {
			return;
		}
		int drop = Math.min(3, top - y - 3);
		for (int k = 1; k < drop; k++) {
			grid.set(x, top - k, z, "iron_chain");
		}
		grid.set(x, top - Math.max(1, drop), z, theme.light, 1);
	}

	private void lightRoom(Stage s) {
		Room room = s.room;
		if (room.secret) {
			grid.set(room.x - 2, room.y, room.z - 2, "candle");
			return;
		}
		int count = room.size == 'S' ? 2 : room.size == 'M' ? 3 : room.size == 'L' ? 5 : 8;
		if (theme.lightMode.equals("embed")) {
			int made = 0;
			for (int[] c : s.rng.shuffle(s.edges)) {
				if (made >= count + 1) {
					break;
				}
				int dir = s.wall(c[0], c[1]);
				int x = room.x + c[0] + DIRS[dir][0], z = room.z + c[1] + DIRS[dir][1], y = room.y + 2;
				if (Palette.opaque(grid.get(x, y, z)) && grid.areaAt(x, y, z) == 0) {
					grid.set(x, y, z, theme.light);
					made++;
				}
			}
			if (room.size != 'S' && s.hasCeiling(0, 0)) {
				grid.set(room.x, room.y + s.top(0, 0), room.z, theme.light);
			}
			return;
		}
		boolean hanging = theme.lightMode.equals("hang");
		for (int k = 0; k < count; k++) {
			int[] spot = hanging ? s.rng.pick(s.columns) : s.byWall(1, 60);
			if (spot == null || !s.air(spot[0], 0, spot[1])) {
				continue;
			}
			int x = room.x + spot[0], y = room.y, z = room.z + spot[1];
			if (hanging) {
				if (s.air(spot[0], 3, spot[1])) {
					hang(x, y, z);
				}
				continue;
			}
			if (theme.lightMode.equals("post")) {
				String post = theme.post != null ? theme.post : "cobblestone_wall";
				grid.set(x, y, z, post);
				grid.set(x, y + 1, z, post);
				grid.set(x, y + 2, z, theme.light);
			} else {
				grid.set(x, y, z, theme.light);
			}
			s.take(spot);
		}
	}

	private void lightCorridors() {
		String niche = theme.nicheLight != null ? theme.nicheLight : Set.of("campfire", "torch", "open_eyeblossom").contains(theme.light) ? "jack_o_lantern" : "glowstone";
		for (Link link : grid.plan.links) {
			if (link.path == null || link.secret) {
				continue;
			}
			for (int k = 5; k < link.path.length - 3; k += 9) {
				int[] c = link.path[k];
				int x = c[0], y = c[1], z = c[2], dir = c[3];
				boolean straight = true;
				for (int n = Math.max(0, k - 3); n < Math.min(link.path.length, k + 4); n++) {
					straight &= link.path[n][3] == dir && link.path[n][1] == y;
				}
				if (!straight) {
					continue;
				}
				int side = k / 9.0 % 2 < 1 ? 1 : -1;
				int ax = DIRS[(dir + 1) % 4][0] * side, az = DIRS[(dir + 1) % 4][1] * side;
				int wx = x + ax * 2, wz = z + az * 2;
				boolean rock = grid.areaAt(wx, y + 1, wz) == 0;
				if (theme.lightMode.equals("embed") && Palette.opaque(grid.get(wx, y + 1, wz)) && rock) {
					grid.set(wx, y + 1, wz, theme.light);
				} else if (theme.lightMode.equals("hang") && grid.get(x, y + 4, z) > Palette.AIR) {
					grid.set(x, y + 3, z, theme.light, 1);
				} else if (grid.get(wx, y + 1, wz) > Palette.AIR && rock) {
					grid.set(wx, y + 1, wz, niche);
				} else if (grid.sky.equals("open") && grid.get(x + ax, y - 1, z + az) > Palette.AIR && grid.get(x + ax, y, z + az) == Palette.AIR && k % 2 == 1) {
					grid.set(x + ax, y, z + az, theme.light.equals("end_rod") ? "end_rod" : "lantern");
				}
			}
		}
	}

	/** Janelas gradeadas para o vão central, para enxergar o caminho antes de chegar nele. */
	private void openWindows() {
		if (grid.plan.hollows.isEmpty()) {
			return;
		}
		for (Room room : grid.plan.rooms) {
			if (room.secret) {
				continue;
			}
			room.eachColumn(1, (dx, dz) -> {
				if (room.contains(dx, dz)) {
					return;
				}
				int x = room.x + dx, y = room.y + 1, z = room.z + dz;
				for (int[] d : DIRS) {
					if (!room.contains(dx + d[0], dz + d[1]) || grid.areaAt(x - d[0], y, z - d[1]) != Grid.VOID_AREA || grid.areaAt(x, y, z) != 0) {
						continue;
					}
					if ((x + z) % 3 != 0) {
						grid.set(x, y, z, "iron_bars", d[0] != 0 ? 1 : 0);
						grid.set(x, y + 1, z, "iron_bars", d[0] != 0 ? 1 : 0);
					}
				}
			});
		}
	}
}
