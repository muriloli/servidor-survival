package dev.servidorsurvival.dungeon.gen;

import static dev.servidorsurvival.dungeon.gen.Num.DIRS;
import static dev.servidorsurvival.dungeon.gen.Num.PI;
import static dev.servidorsurvival.dungeon.gen.Num.ceil;
import static dev.servidorsurvival.dungeon.gen.Num.floor;
import static dev.servidorsurvival.dungeon.gen.Num.hypot;
import static dev.servidorsurvival.dungeon.gen.Num.lerp;
import static dev.servidorsurvival.dungeon.gen.Num.pow;
import static dev.servidorsurvival.dungeon.gen.Num.round;
import static dev.servidorsurvival.dungeon.gen.Num.smooth;
import static dev.servidorsurvival.dungeon.gen.Num.sorted;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/** Terreno contínuo com construções dentro. As áreas são salas sem porta; as construções trancam quem entra. */
public final class Vast {
	static final int WALL = 3;
	static final int BOSS = 22;
	private static final double PASS = 4.6;
	// Cada área encosta na anterior. A última é a arena do chefe.
	private static final int[][] SMALL_ROUTE = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
	private static final int[][] LARGE_ROUTE = {{0, 0}, {1, 0}, {2, 0}, {2, 1}, {1, 1}, {0, 1}};
	private static final List<String> DUELS = List.of("totens", "defesa", "sobreviver", "minichefe", "ritual", "fenda", "almas", "horda");
	private static final List<String> SPARE = List.of("tesouro", "altar", "mercador", "elite", "sequencia", "horda", "tochas", "armadilhas", "elite", "blocos", "horda", "mercador", "sobreviver",
			"elite", "tesouro", "totens", "horda", "ritual");

	/** O que só existe nas terras gigantes: relevo, bandos adormecidos e o lugar da criatura. */
	public record Extras(float[] edge, float[] road, byte[] owner, int[] height, List<int[]> packs, Giant giant) {
	}

	public record Giant(String portal, double x, double y, double z, double yaw) {
	}

	private static final class Pass {
		Room a, b;
		int dir, end, at, far, x, y, z;
		int[][] cells;
		List<Link.Gate> gates;

		boolean near(int px, int pz) {
			int dx = DIRS[dir][0], dz = DIRS[dir][1];
			return Math.abs((px - x) * dx + (pz - z) * dz) <= 9 && Math.abs((px - x) * dz + (pz - z) * dx) < 7;
		}
	}

	static final class Mark {
		int zone;
		double dx, dz, r, x, z;
		int foot, y;
		String build;

		int ix() {
			return (int) x;
		}

		int iz() {
			return (int) z;
		}
	}

	private record Pad(double x, double z, double r, int y) {
	}

	private record Spot(int x, int z, double foot, String kind, char size, int r, int h, String style, int extra, String shape) {
	}

	private record Taken(double x, double z, double foot) {
	}

	final DungeonType type;
	final LandRule rule;
	final Rng rng;
	Plan plan;
	Grid grid;
	int seed;
	private Paint paint;
	private List<Room> zones;
	private List<Pass> passes;
	private List<Mark> marks;
	private List<Mark> blocked;
	private boolean cramped;
	private final List<Pad> pads = new ArrayList<>();
	private final List<List<double[]>> roads = new ArrayList<>();
	private final List<int[]> packs = new ArrayList<>();
	float[] edge;
	byte[] owner;
	float[] roadDistance;
	int[] height;
	private boolean[] busy;

	Vast(DungeonType type, Rng rng) {
		this.type = type;
		this.rule = VastRules.of(type.id);
		this.rng = rng;
	}

	Extras extras() {
		return new Extras(edge, roadDistance, owner, height, packs, giant());
	}

	/** Monta a terra inteira. Devolve o que deu errado, ou nada. */
	String build(Rarity rarity) {
		for (int t = 0; t < 60; t++) {
			cramped = false;
			layout(rng.fork("planta" + t));
			if (!cramped) {
				break;
			}
		}
		grid = new Grid(plan, type, rng.range(1, 1 << 30));
		seed = grid.seed;
		paint = new Paint(grid);
		for (Mark mark : marks) {
			mark.x = zones.get(mark.zone).x + mark.dx;
			mark.z = zones.get(mark.zone).z + mark.dz;
		}
		if (cramped) {
			return "as construções não couberam na área";
		}
		borders();
		heights();
		reserve();
		terrain();
		for (Mark mark : marks) {
			if (mark.build != null) {
				VastMarks.build(this, mark, paint);
			}
		}
		for (Room room : plan.rooms) {
			if (room.style != null) {
				raise(room);
			}
		}
		passes.forEach(this::gateway);
		posts();
		rule.growth.grow(this, paint);
		clearRoads();
		if (rule.mode.equals("corpo")) {
			seal();
		}
		claim();
		connect();
		assignKinds(rarity, rng.fork("missao"));
		if (!Mission.solvable(plan)) {
			return "missão sem solução";
		}
		Dressing.dress(grid, rng.fork("enfeite"));
		hide(rng.fork("achados"));
		String problem = fillTraps();
		if (problem == null) {
			problem = Walker.problem(grid);
		}
		return problem != null ? problem : leak();
	}

	private static List<int[]> route(int count, Rng rng) {
		int[][] cells = count == 4 ? SMALL_ROUTE : LARGE_ROUTE;
		int wide = count == 4 ? 1 : 2;
		boolean a = rng.chance(0.5), b = rng.chance(0.5), c = rng.chance(0.5);
		return Arrays.stream(cells).map(cell -> {
			int x = a ? wide - cell[0] : cell[0], z = b ? 1 - cell[1] : cell[1];
			return c ? new int[] {z, x} : new int[] {x, z};
		}).toList();
	}

	private void layout(Rng rng) {
		plan = new Plan(rng, BOSS);
		plan.sky = rule.sky;
		plan.margin = 26;
		plan.above = rule.above;
		plan.below = rule.below;
		plan.wild = true;
		zones = new ArrayList<>();
		marks = new ArrayList<>();
		passes = new ArrayList<>();
		List<int[]> cells = route(rule.areas + 1, rng);
		for (int k = 0; k < cells.size(); k++) {
			boolean last = k == rule.areas;
			Room zone = new Room();
			zone.x = cells.get(k)[0] * rule.cell;
			zone.y = k * rule.rise;
			zone.z = cells.get(k)[1] * rule.cell;
			zone.rx = last ? BOSS : rule.radius;
			zone.rz = zone.rx;
			zone.h = last ? rule.arena : 20;
			zone.size = last ? 'B' : 'L';
			zone.shape = last ? "circle" : "rect";
			zone.tag = "área " + (k + 1);
			zone.zone = k;
			zone.wild = !last;
			zone.open = true;
			zone.id = plan.rooms.size();
			plan.rooms.add(zone);
			zones.add(zone);
		}
		plan.boss = zones.getLast().id;
		for (int k = 0; k < rule.areas; k++) {
			Pass pass = new Pass();
			pass.a = zones.get(k);
			pass.b = zones.get(k + 1);
			while (DIRS[pass.dir][0] != Num.sign(pass.b.x - pass.a.x) || DIRS[pass.dir][1] != Num.sign(pass.b.z - pass.a.z)) {
				pass.dir++;
			}
			passes.add(pass);
		}
		int x0 = zones.stream().mapToInt(q -> q.x).min().orElseThrow(), x1 = zones.stream().mapToInt(q -> q.x).max().orElseThrow();
		int z0 = zones.stream().mapToInt(q -> q.z).min().orElseThrow(), z1 = zones.stream().mapToInt(q -> q.z).max().orElseThrow();
		List<Taken> taken = new ArrayList<>();
		for (double[] b : rule.blocked) {
			Mark mark = new Mark();
			mark.dx = lerp(x0, x1, b[0]) - zones.getFirst().x;
			mark.dz = lerp(z0, z1, b[1]) - zones.getFirst().z;
			mark.r = b[2];
			marks.add(mark);
			taken.add(new Taken(zones.getFirst().x + mark.dx, zones.getFirst().z + mark.dz, b[2]));
		}
		blocked = List.copyOf(marks);
		for (int k = 0; k < rule.areas; k++) {
			List<Spot> spots = null;
			for (int t = 0; t < 80 && spots == null; t++) {
				spots = settle(rng, k, new ArrayList<>(taken));
			}
			if (spots == null) {
				cramped = true;
				return;
			}
			for (Spot spot : spots) {
				taken.add(new Taken(spot.x, spot.z, spot.foot));
				if (spot.kind.equals("chegada")) {
					plan.entrance = addRoom(spot, 0, true, "chegada");
				} else if (spot.kind.equals("marco")) {
					Mark mark = new Mark();
					mark.zone = k;
					mark.dx = spot.x - zones.get(k).x;
					mark.dz = spot.z - zones.get(k).z;
					mark.foot = (int) spot.foot;
					mark.r = spot.foot;
					mark.build = rule.marks[k % rule.marks.length].build();
					marks.add(mark);
				} else {
					addRoom(spot, k, false, spot.style);
				}
			}
		}
	}

	private static Spot need(String kind, double foot) {
		return new Spot(0, 0, foot, kind, 'M', 6, 9, null, 0, "circle");
	}

	/** Acomoda tudo o que uma área precisa, do maior para o menor. */
	private List<Spot> settle(Rng rng, int k, List<Taken> taken) {
		List<Spot> wanted = new ArrayList<>();
		wanted.add(need("marco", rule.marks[k % rule.marks.length].foot()));
		if (k == 0) {
			wanted.add(need("chegada", 9));
		}
		for (int n = 0; n < rule.places; n++) {
			String style = rng.pick(rule.styles[k % rule.styles.length]);
			boolean large = n < 2 || rng.chance(0.4);
			int r = large ? rng.range(9, 11) : 7, extra = VastStyles.extra(style);
			String shape = VastStyles.shape(style);
			wanted.add(new Spot(0, 0, r + WALL + extra, "casa", large ? 'L' : 'M', r, large ? 11 : 8, style, extra, shape != null ? shape : rng.pick("circle", "oct", "rect")));
		}
		List<Spot> found = new ArrayList<>();
		for (Spot need : sorted(wanted, (a, b) -> {
			int first = (b.kind.equals("chegada") ? 1 : 0) - (a.kind.equals("chegada") ? 1 : 0);
			return first != 0 ? first : b.foot - a.foot;
		})) {
			int[] spot = place(rng, k, need.foot, taken, need.kind.equals("chegada") ? zones.get(1) : null);
			if (spot == null) {
				return null;
			}
			found.add(new Spot(spot[0], spot[1], need.foot, need.kind, need.size, need.r, need.h, need.style, need.extra, need.shape));
		}
		return found;
	}

	private int addRoom(Spot spot, int zone, boolean open, String tag) {
		Room home = zones.get(zone);
		int dx = home.x - spot.x, dz = home.z - spot.z;
		Room room = new Room();
		room.x = spot.x;
		room.y = home.y;
		room.z = spot.z;
		room.rx = spot.r;
		room.rz = spot.r;
		room.h = spot.h;
		room.size = spot.size;
		room.shape = spot.shape;
		room.ceiling = spot.shape.equals("circle") && !open ? "dome" : "flat";
		room.style = spot.style;
		room.extra = spot.extra;
		room.foot = (int) spot.foot;
		room.open = open;
		room.tag = tag;
		room.dir = Math.abs(dx) > Math.abs(dz) ? dx > 0 ? 0 : 2 : dz > 0 ? 1 : 3;
		room.zone = zone;
		room.id = plan.rooms.size();
		plan.rooms.add(room);
		return room.id;
	}

	/** Procura um lugar vago na área, fora dos caminhos que ligam uma área à outra. */
	private int[] place(Rng rng, int k, double foot, List<Taken> taken, Room away) {
		Room zone = zones.get(k);
		int reach = (int) (zone.rx - foot - 4);
		int[] best = null;
		double score = 0;
		for (int t = 0; t < 200; t++) {
			int x = zone.x + rng.range(-reach, reach), z = zone.z + rng.range(-reach, reach);
			if (pow(pow(x - zone.x, 4) + pow(z - zone.z, 4), 0.25) > zone.rx - foot - 4 || onPass(zone, x, z, foot + 4) || hypot(x - zone.x, z - zone.z) < foot + 15
					|| taken.stream().anyMatch(q -> hypot(q.x - x, q.z - z) < q.foot + foot + 6)) {
				continue;
			}
			double far = away != null ? hypot(away.x - x, away.z - z) : 0;
			if (best == null || far > score) {
				best = new int[] {x, z};
				score = far;
			}
			if (away == null) {
				break;
			}
		}
		if (best != null) {
			taken.add(new Taken(best[0], best[1], foot));
		}
		return best;
	}

	private boolean onPass(Room zone, int x, int z, double width) {
		for (Pass pass : passes) {
			if (pass.a != zone && pass.b != zone) {
				continue;
			}
			int side = pass.a == zone ? 1 : -1, dx = DIRS[pass.dir][0] * side, dz = DIRS[pass.dir][1] * side;
			if (Num.segment(x, z, zone.x + dx * (zone.rx - 16), zone.z + dz * (zone.rx - 16), zone.x + dx * zone.rx, zone.z + dz * zone.rx) < width) {
				return true;
			}
		}
		return false;
	}

	int column(int x, int z) {
		return x + z * grid.nx;
	}

	/** Até onde vai cada área: negativo por dentro, positivo na rocha ou no vazio. */
	private void borders() {
		int nx = grid.nx, nz = grid.nz;
		edge = new float[nx * nz];
		owner = new byte[nx * nz];
		for (Pass pass : passes) {
			boolean last = pass.b.id == plan.boss;
			pass.far = DIRS[pass.dir][0] != 0 ? Math.abs(pass.b.x - pass.a.x) : Math.abs(pass.b.z - pass.a.z);
			pass.end = pass.far - pass.b.rx;
			pass.at = last ? pass.end - 6 : round((pass.a.rx + pass.end) / 2.0);
		}
		List<Taken> keep = new ArrayList<>();
		plan.rooms.stream().filter(q -> q.foot > 0).forEach(q -> keep.add(new Taken(q.x, q.z, q.foot)));
		marks.stream().filter(m -> m.build != null).forEach(m -> keep.add(new Taken(m.x, m.z, m.foot)));
		for (int z = 0; z < nz; z++) {
			for (int x = 0; x < nx; x++) {
				double e = Double.POSITIVE_INFINITY, near = e;
				int own = 0;
				double rough = (Noise.at(x / 15.0, 1, z / 15.0, seed) - 0.5) * 13;
				for (int k = 0; k < zones.size(); k++) {
					Room zone = zones.get(k);
					double dx = Math.abs(x - zone.x), dz = Math.abs(z - zone.z);
					double d = zone.wild ? pow(pow(dx, 4) + pow(dz, 4), 0.25) - zone.rx + 3 + rough : hypot(dx, dz) - zone.rx - 0.3;
					e = Math.min(e, d);
					if (zone.wild && d < near) {
						near = d;
						own = k;
					}
				}
				for (Taken p : keep) {
					e = Math.min(e, hypot(x - p.x, z - p.z) - p.foot - 5);
				}
				for (Mark b : blocked) {
					e = Math.max(e, b.r + rough * 0.4 - hypot(x - b.x, z - b.z));
				}
				for (Pass pass : passes) {
					e = Math.min(e, Num.segment(x, z, pass.a.x, pass.a.z, pass.b.x, pass.b.z) - PASS);
				}
				edge[column(x, z)] = (float) e;
				owner[column(x, z)] = (byte) own;
			}
		}
	}

	private int shore(Room zone) {
		return rule.lava() ? zone.y - rule.deep : 0;
	}

	private int pad(double x, double z, double r, int y) {
		pads.add(new Pad(x, z, r, y));
		return y;
	}

	/** Altura do chão: morros suaves, terraços planos sob as construções e estradas sem degrau alto. */
	private void heights() {
		int nx = grid.nx, nz = grid.nz;
		float[] ground = new float[nx * nz], relief = new float[nx * nz];
		for (int z = 0; z < nz; z++) {
			for (int x = 0; x < nx; x++) {
				double sum = 0, weight = 0;
				for (Room zone : zones) {
					double w = 1 / pow(Math.max(1, hypot(x - zone.x, z - zone.z)), 6);
					sum += zone.y * w;
					weight += w;
				}
				int c = column(x, z);
				double hills = (Noise.at(x / 27.0, 0, z / 27.0, seed + 1) - 0.5) * 2 * rule.hills + (Noise.at(x / 9.0, 0, z / 9.0, seed + 2) - 0.5) * rule.bumps;
				double inside = smooth(1, -7, edge[c]);
				ground[c] = (float) Math.max(sum / weight + hills * inside, rule.liquid != null ? zones.get(owner[c]).y - rule.deep : 0);
				relief[c] = (float) (sum / weight + (hills + rule.relief.at(this, x, z, owner[c])) * inside);
			}
		}
		for (Room room : plan.rooms) {
			if (!room.wild) {
				boolean boss = room.id == plan.boss;
				room.y = pad(room.x, room.z, boss ? room.rx + 2 : room.foot + 1, boss ? room.y : round(ground[column(room.x, room.z)]));
			}
		}
		for (Room zone : zones) {
			if (zone.wild) {
				zone.hub = pad(zone.x, zone.z, 4, round(ground[column(zone.x, zone.z)]));
			}
		}
		for (Mark mark : marks) {
			if (mark.build != null) {
				mark.y = pad(mark.x, mark.z, mark.foot, round(ground[column(mark.ix(), mark.iz())]));
			}
		}
		layRoads();
		level(ground, relief);
	}

	private void layRoads() {
		roadDistance = new float[grid.layer];
		Arrays.fill(roadDistance, 99);
		for (Pass pass : passes) {
			int dx = DIRS[pass.dir][0], dz = DIRS[pass.dir][1];
			Room a = pass.a, b = pass.b;
			boolean last = b.id == plan.boss;
			pass.y = last ? b.y : Math.max(Math.max(round((a.hub + b.hub) / 2.0), shore(a)), shore(b));
			pass.x = a.x + dx * pass.at;
			pass.z = a.z + dz * pass.at;
			road(a.x + 0.5, a.z + 0.5, pass.x + 0.5 - dx * 8, pass.z + 0.5 - dz * 8, last ? 0.3 : 0.7);
			if (!last) {
				road(pass.x + 0.5 + dx * 8, pass.z + 0.5 + dz * 8, b.x + 0.5, b.z + 0.5, 0.7);
			}
		}
		for (Room room : plan.rooms) {
			if (room.wild || room.id == plan.boss) {
				continue;
			}
			Room zone = zones.get(room.zone);
			room.door = room.open ? 0 : doorway(room);
			int reach = room.open ? 2 : room.door + WALL + room.extra + 2;
			road(room.x + DIRS[room.dir][0] * reach + 0.5, room.z + DIRS[room.dir][1] * reach + 0.5, zone.x + 0.5, zone.z + 0.5, 1);
		}
	}

	private void road(double fromX, double fromZ, double toX, double toZ, double wiggle) {
		double length = hypot(toX - fromX, toZ - fromZ);
		double ux = (toX - fromX) / length, uz = (toZ - fromZ) / length, phase = rng.between(0, 50);
		List<double[]> line = new ArrayList<>();
		for (double s = 0; s <= length; s += 0.8) {
			double bend = (Noise.at(s / 13, phase, 0, seed + 4) - 0.5) * Math.min(20, length * 0.45) * Num.sin(s / length * PI) * wiggle;
			double x = fromX + ux * s - uz * bend, z = fromZ + uz * s + ux * bend;
			for (Pad p : pads) {
				double d = hypot(x - p.x, z - p.z), keep = p.r + 2.5;
				if (p.r > 5 && d < keep && hypot(fromX - p.x, fromZ - p.z) > keep && hypot(toX - p.x, toZ - p.z) > keep) {
					double divide = d == 0 ? 1 : d;
					x = p.x + (x - p.x) / divide * keep;
					z = p.z + (z - p.z) / divide * keep;
				}
			}
			line.add(new double[] {x, z});
		}
		roads.add(line);
		for (double[] at : line) {
			for (int dz = -7; dz <= 7; dz++) {
				for (int dx = -7; dx <= 7; dx++) {
					int cx = floor(at[0]) + dx, cz = floor(at[1]) + dz;
					if (cx >= 0 && cz >= 0 && cx < grid.nx && cz < grid.nz) {
						int c = column(cx, cz);
						roadDistance[c] = (float) Math.min(roadDistance[c], hypot(cx + 0.5 - at[0], cz + 0.5 - at[1]));
					}
				}
			}
		}
	}

	private void level(float[] ground, float[] relief) {
		int nx = grid.nx, nz = grid.nz;
		boolean[] fixed = new boolean[nx * nz];
		float[] level = ground.clone(), away = roadDistance;
		int[] wide = new int[nx * nz];
		int count = 0;
		for (int z = 1; z < nz - 1; z++) {
			for (int x = 1; x < nx - 1; x++) {
				int c = column(x, z);
				Integer flat = flat(x, z);
				if (flat != null) {
					fixed[c] = true;
					level[c] = flat;
				} else if (away[c] < 7) {
					wide[count++] = c;
				}
			}
		}
		// A estrada encosta em tudo o que é plano e se alisa entre um ponto e outro, mesmo onde duas se cruzam.
		for (int t = 0; t < 90; t++) {
			for (int k = 0; k < count; k++) {
				int c = wide[k];
				level[c] = (float) (((double) level[c - 1] + level[c + 1] + level[c - nx] + level[c + nx]) * 0.2475 + ground[c] * 0.01);
			}
		}
		height = new int[nx * nz];
		for (int z = 0; z < nz; z++) {
			for (int x = 0; x < nx; x++) {
				int c = column(x, z);
				double h = away[c] < 7 ? lerp(level[c], relief[c], smooth(2, 7, away[c])) : relief[c];
				if (!fixed[c] && away[c] > 2.6) {
					for (Pad p : pads) {
						double d = hypot(x - p.x, z - p.z);
						if (d < p.r + 7) {
							h = lerp(p.y, h, smooth(p.r + 1, p.r + 7, d));
						}
					}
				}
				height[c] = round(fixed[c] ? level[c] : away[c] < 4 ? Math.max(h, shore(zones.get(owner[c]))) : h);
			}
		}
		boolean moved = true;
		for (int t = 0; moved && t < 40; t++) {
			moved = false;
			for (int z = 1; z < nz - 1; z++) {
				for (int x = 1; x < nx - 1; x++) {
					int c = column(x, z);
					if (away[c] > 2.6) {
						continue;
					}
					for (int n : new int[] {c - 1, c + 1, c - nx, c + nx}) {
						if (away[n] <= 2.6 && !fixed[n] && height[c] - height[n] > 1) {
							height[n] = height[c] - 1;
							moved = true;
						}
					}
				}
			}
		}
	}

	private Integer flat(int x, int z) {
		for (Pass pass : passes) {
			if (pass.near(x, z)) {
				return pass.y;
			}
		}
		for (Pad p : pads) {
			if (hypot(x - p.x, z - p.z) <= p.r + 1) {
				return p.y;
			}
		}
		return null;
	}

	/** Passos do centro da sala até a parede, na direção da porta. */
	private static int doorway(Room room) {
		int dx = DIRS[room.dir][0], dz = DIRS[room.dir][1], step = 1;
		while (room.contains(dx * step, dz * step) || room.contains(dx * step - dz, dz * step - dx) || room.contains(dx * step + dz, dz * step + dx)) {
			step++;
		}
		return step;
	}

	/** Bloqueia trechos para a mata e as ruínas não caírem em cima de estrada nem de construção. */
	private void reserve() {
		busy = new boolean[grid.layer];
		for (int c = 0; c < busy.length; c++) {
			busy[c] = roadDistance[c] < 2.8;
		}
		for (Pad p : pads) {
			hold(p.x, p.z, p.r + 1);
		}
		for (Pass pass : passes) {
			hold(pass.x, pass.z, 11);
		}
	}

	private void hold(double x, double z, double r) {
		for (int dz = -ceil(r); dz <= r; dz++) {
			for (int dx = -ceil(r); dx <= r; dx++) {
				int cx = round(x) + dx, cz = round(z) + dz;
				if (cx >= 0 && cz >= 0 && cx < grid.nx && cz < grid.nz && hypot(dx, dz) <= r) {
					busy[column(cx, cz)] = true;
				}
			}
		}
	}

	private boolean free(int x, int z, double r) {
		for (int dz = -ceil(r); dz <= r; dz++) {
			for (int dx = -ceil(r); dx <= r; dx++) {
				int cx = x + dx, cz = z + dz;
				if (cx < 2 || cz < 2 || cx > grid.nx - 3 || cz > grid.nz - 3 || hypot(dx, dz) <= r && busy[column(cx, cz)]) {
					return false;
				}
			}
		}
		return true;
	}

	interface Sprout {
		/** Devolve falso quando nada nasceu e o lugar continua vago. */
		boolean at(int x, int y, int z, Rng rng, int zone, double edge);
	}

	/** Espalha coisas numa malha irregular. `rim` diz até que distância da borda elas podem chegar. */
	void scatter(String label, int spacing, double r, double rim, double chance, Sprout sprout) {
		Rng rng = this.rng.fork(label);
		for (int gz = 3; gz < grid.nz - 3; gz += spacing) {
			for (int gx = 3; gx < grid.nx - 3; gx += spacing) {
				int x = floor(gx + rng.between(0, spacing)), z = floor(gz + rng.between(0, spacing));
				double roll = rng.next();
				if (x > grid.nx - 4 || z > grid.nz - 4 || roll > chance) {
					continue;
				}
				int c = column(x, z);
				if (edge[c] > rim || !free(x, z, r)) {
					continue;
				}
				if (sprout.at(x, height[c], z, rng, owner[c], edge[c])) {
					hold(x, z, r);
				}
			}
		}
	}

	interface Ground {
		String at(int zone, double patch, double grain);
	}

	/** Vegetação rasteira: uma chance por coluna. */
	void carpet(Ground visitor) {
		for (int z = 2; z < grid.nz - 2; z++) {
			for (int x = 2; x < grid.nx - 2; x++) {
				int c = column(x, z), y = height[c];
				if (edge[c] > 0 || roadDistance[c] < 1.8 || !Palette.solid(grid.get(x, y - 1, z)) || grid.get(x, y, z) != Palette.AIR) {
					continue;
				}
				String id = visitor.at(owner[c], Noise.at(x / 6.0, 2, z / 6.0, seed + 8), Noise.cell(x, 7, z, seed));
				if (id != null) {
					grid.set(x, y, z, id);
				}
			}
		}
	}

	int pick(Mix mix, int x, int y, int z) {
		return grid.pick(mix, x, y, z);
	}

	private void terrain() {
		int nx = grid.nx, nz = grid.nz, ny = grid.ny, layer = grid.layer;
		char[] block = grid.block;
		boolean body = rule.mode.equals("corpo"), floating = rule.mode.equals("vazio");
		Arrays.fill(block, (char) (body ? Palette.VOID : Palette.AIR));
		if (rule.mode.equals("vale")) {
			for (int c = 0; c < layer; c++) {
				double e = edge[c];
				if (e > 0) {
					height[c] = Math.min(ny - 4, height[c] + rule.jump + round(smooth(0, 13, e) * rule.tall * (0.75 + Noise.at(c % nx / 11.0, 3, c / nx / 11.0, seed + 5) * 0.5)));
				}
			}
		}
		int liquid = rule.liquid != null ? Palette.of(rule.liquid) : 0;
		for (int z = 1; z < nz - 1; z++) {
			for (int x = 1; x < nx - 1; x++) {
				int c = column(x, z), k = owner[c], top = height[c];
				double e = edge[c];
				LandRule.Skin skin = rule.skin(k);
				Mix surface = roadDistance[c] < 1.8 ? skin.road() : skin.top();
				if (floating) {
					if (e > 0) {
						continue;
					}
					int deep = 3 + round(smooth(0, -26, e) * 20 * (0.5 + Noise.at(x / 8.0, 5, z / 8.0, seed + 6)) + Noise.at(x / 3.0, 6, z / 3.0, seed) * 3);
					for (int y = Math.max(1, top - deep); y < top; y++) {
						int depth = top - 1 - y;
						block[c + y * layer] = (char) pick(depth > 2 ? skin.rock() : depth > 0 ? skin.sub() : surface, x, y, z);
					}
					continue;
				}
				if (body) {
					if (e > 0) {
						continue;
					}
					int roof = Math.min(ny - 3, zones.get(k).y + 9 + round(smooth(0, -20, e) * rule.tall + Noise.at(x / 9.0, 8, z / 9.0, seed + 7) * 6));
					for (int y = top; y < roof; y++) {
						block[c + y * layer] = Palette.AIR;
					}
				}
				int low = top;
				for (int n : new int[] {c - 1, c + 1, c - nx, c + nx}) {
					low = Math.min(low, body && edge[n] > 0 ? top : height[n]);
				}
				for (int y = Math.max(1, low - 3); y < top; y++) {
					int depth = top - 1 - y;
					Mix material = e > 0.5 ? depth > 0 ? skin.cliff() : skin.summit() : depth > 2 ? skin.rock() : depth > 0 ? skin.sub() : surface;
					block[c + y * layer] = (char) pick(material, x, y, z);
				}
				if (rule.liquid != null && e <= 0) {
					for (int y = top; y < zones.get(k).y - rule.deep; y++) {
						block[c + y * layer] = (char) liquid;
					}
				}
			}
		}
		if (rule.ceiling != null) {
			Arrays.fill(block, (ny - 3) * layer, (ny - 2) * layer, (char) Palette.of(rule.ceiling));
		}
	}

	/** Cada coluna pertence à área mais próxima; as construções tomam só o próprio interior. */
	private void claim() {
		for (int y = 0; y < grid.ny; y++) {
			for (int c = 0; c < grid.layer; c++) {
				grid.area[c + y * grid.layer] = (short) (zones.get(owner[c]).id + 1);
			}
		}
		for (Room room : plan.rooms) {
			if (room.wild) {
				continue;
			}
			room.eachColumn(room.open ? 0 : WALL + 1, (dx, dz) -> {
				boolean inner = room.contains(dx, dz);
				for (int y = -4; y <= room.h + 3; y++) {
					if (grid.has(room.x + dx, room.y + y, room.z + dz)) {
						grid.area[grid.at(room.x + dx, room.y + y, room.z + dz)] = (short) (inner && y >= 0 ? room.id + 1 : 0);
					}
				}
			});
		}
	}

	/** Distância até a parede de uma sala, negativa por dentro. */
	static double wallDistance(Room room, int dx, int dz) {
		int ax = Math.abs(dx), az = Math.abs(dz);
		if (room.shape.equals("circle")) {
			return hypot(dx, dz) - room.rx - 0.3;
		}
		double flat = Math.max(ax - room.rx, az - room.rz);
		return room.shape.equals("oct") ? Math.max(flat, (ax + az - (room.rx + room.rz) * 0.72) * 0.7071) : flat;
	}

	private void raise(Room room) {
		DungeonType.Theme theme = type.theme;
		int far = room.foot + 2, top = room.y + room.h;
		Mix styled = VastStyles.wall(room.style), wall = styled != null ? styled : theme.wall;
		VastStyles.mass(this, room, paint);
		for (int dz = -far; dz <= far; dz++) {
			for (int dx = -far; dx <= far; dx++) {
				int x = room.x + dx, z = room.z + dz;
				if (wallDistance(room, dx, dz) > WALL) {
					continue;
				}
				boolean inner = room.contains(dx, dz);
				int roof = inner ? room.y + room.ceilingAt(dx, dz) : room.y;
				for (int y = room.y - 5; y < top + 2; y++) {
					if (inner && y >= room.y && y < roof) {
						grid.set(x, y, z, Palette.AIR);
					} else if (inner && y == room.y - 1) {
						grid.set(x, y, z, pick(theme.floor, x, y, z));
					} else {
						grid.set(x, y, z, pick(!inner && y < room.y + 2 && theme.base != null ? theme.base : wall, x, y, z));
					}
				}
			}
		}
		VastStyles.roof(this, room, paint, wall);
		openDoor(room);
	}

	private Mix pathMix() {
		return type.theme.path != null ? type.theme.path : type.theme.floor;
	}

	private void openDoor(Room room) {
		int dx = DIRS[room.dir][0], dz = DIRS[room.dir][1], sx = Math.abs(dz), sz = Math.abs(dx);
		int last = room.door + WALL + room.extra + 1;
		List<int[]> cells = new ArrayList<>();
		for (int s = room.door; s <= last; s++) {
			int x = room.x + dx * s, z = room.z + dz * s;
			for (int w = -2; w <= 2; w++) {
				for (int h = -1; h <= 4; h++) {
					boolean frame = Math.abs(w) == 2 || h == 4;
					if (frame && (s != room.door + WALL || h < 0)) {
						continue;
					}
					grid.set(x + sx * w, room.y + h, z + sz * w, h < 0 ? pick(pathMix(), x + w, 0, z) : frame ? Palette.of(type.theme.accent) : Palette.AIR);
				}
			}
			cells.add(new int[] {x, room.y, z, (room.dir + 2) % 4});
		}
		room.path = cells.reversed().toArray(int[][]::new);
	}

	/** Portão entre duas áreas: sete blocos de vão e nove de altura, para combinar com o portal de fora. */
	private void gateway(Pass pass) {
		DungeonType.Theme theme = type.theme;
		int dx = DIRS[pass.dir][0], dz = DIRS[pass.dir][1], sx = Math.abs(dz), sz = Math.abs(dx);
		int accent = Palette.of(theme.accent);
		for (int a = -3; a <= 3; a++) {
			for (int w = -10; w <= 10; w++) {
				int wide = Math.abs(w);
				int crown = 15 - round(wide * 0.35) + (Math.abs(a) < 2 ? 2 : 0) + (wide == 5 ? 4 : 0);
				int x = pass.x + dx * a + sx * w, z = pass.z + dz * a + sz * w;
				for (int h = rule.mode.equals("vazio") ? -9 + Math.abs(w >> 1) : -4; h < crown; h++) {
					boolean hole = wide <= 3 && h >= 0 && h < 9, trim = wide <= 4 && h >= 0 && h < 10 && Math.abs(a) == 3;
					grid.set(x, pass.y + h, z, hole ? Palette.AIR : h == -1 && wide <= 4 ? pick(pathMix(), x, 0, z) : trim || h == crown - 1 ? accent : pick(theme.wall, x, pass.y + h, z));
				}
			}
		}
		for (int side = -1; side <= 1; side += 2) {
			for (int w = -6; w <= 6; w += 12) {
				int x = pass.x + dx * side * 4 + sx * w, z = pass.z + dz * side * 4 + sz * w;
				for (int h = -3; h < 4; h++) {
					grid.set(x, pass.y + h, z, theme.pillar);
				}
				grid.set(x, pass.y + 4, z, rule.flame);
			}
		}
		List<int[]> cells = new ArrayList<>();
		for (int a = -8; a <= 8 && (pass.b.wild || pass.at + a < pass.far - BOSS); a++) {
			cells.add(new int[] {pass.x + dx * a, pass.y, pass.z + dz * a, pass.dir});
		}
		pass.cells = cells.toArray(int[][]::new);
		pass.gates = List.of(new Link.Gate(pass.a.id, wideGate(pass, -1), pass.dir), new Link.Gate(pass.b.id, wideGate(pass, 1), pass.dir));
	}

	private static int[][] wideGate(Pass pass, int a) {
		int dx = DIRS[pass.dir][0], dz = DIRS[pass.dir][1], sx = Math.abs(dz), sz = Math.abs(dx);
		List<int[]> cells = new ArrayList<>();
		for (int h = 0; h < 9; h++) {
			for (int w = -3; w <= 3; w++) {
				cells.add(new int[] {pass.x + dx * a + sx * w, pass.y + h, pass.z + dz * a + sz * w});
			}
		}
		return cells.toArray(int[][]::new);
	}

	private void posts() {
		for (List<double[]> line : roads) {
			int side = 1;
			for (int i = 14; i < line.size() - 10; i += rule.postStep, side = -side) {
				double[] at = line.get(i), next = line.get(i + 1);
				int px = floor(at[0] - (next[1] - at[1]) / 0.8 * 3.4 * side), pz = floor(at[1] + (next[0] - at[0]) / 0.8 * 3.4 * side);
				if (!free(px, pz, 0) || edge[column(px, pz)] > -2) {
					continue;
				}
				rule.post.raise(paint, px, height[column(px, pz)], pz);
				hold(px, pz, 1);
			}
		}
	}

	/** Raiz e galho não fecham estrada: a trilha passa por baixo. */
	private void clearRoads() {
		List<Room> houses = plan.rooms.stream().filter(room -> room.style != null).toList();
		for (int c = 0; c < height.length; c++) {
			if (roadDistance[c] >= 1.7 || edge[c] > 0) {
				continue;
			}
			int x = c % grid.nx, z = c / grid.nx;
			if (houses.stream().anyMatch(room -> hypot(room.x - x, room.z - z) < room.foot)) {
				continue;
			}
			for (int y = height[c]; y < height[c] + 4; y++) {
				grid.block[c + y * grid.layer] = Palette.AIR;
			}
		}
	}

	/** No corpo, tudo em volta do ar vira carne ou osso. */
	private void seal() {
		char[] block = grid.block;
		int layer = grid.layer;
		int[] steps = {1, -1, grid.nx, -grid.nx, layer, -layer};
		boolean[] shell = new boolean[block.length];
		for (int i = layer; i < block.length - layer; i++) {
			if (block[i] == Palette.AIR) {
				for (int step : steps) {
					shell[i + step] |= block[i + step] == Palette.VOID;
				}
			}
		}
		for (int i = 0; i < block.length; i++) {
			if (shell[i]) {
				int c = i % layer;
				block[i] = (char) pick(rule.skin(owner[c]).cliff(), c % grid.nx, i / layer, c / grid.nx);
			}
		}
	}

	private Giant giant() {
		LandRule.Beast beast = rule.beast;
		if (beast.at().equals("meio")) {
			double x = (zones.stream().mapToInt(q -> q.x).min().orElseThrow() + zones.stream().mapToInt(q -> q.x).max().orElseThrow()) / 2.0;
			double z = (zones.stream().mapToInt(q -> q.z).min().orElseThrow() + zones.stream().mapToInt(q -> q.z).max().orElseThrow()) / 2.0;
			return new Giant(type.portal, x, zones.getFirst().y + beast.up(), z, 0);
		}
		Room boss = zones.getLast();
		int dx = DIRS[passes.getLast().dir][0], dz = DIRS[passes.getLast().dir][1];
		int back = beast.at().equals("fundo") ? BOSS + 13 : 0;
		return new Giant(type.portal, boss.x + 0.5 + dx * back, boss.y + beast.up(), boss.z + 0.5 + dz * back, Num.atan2(-dx, -dz));
	}

	private Link addLink(int a, int b) {
		Link link = new Link(a, b);
		link.index = plan.links.size();
		plan.links.add(link);
		plan.rooms.get(a).links.add(link.index);
		plan.rooms.get(b).links.add(link.index);
		return link;
	}

	/** Portas: uma por construção, e um portão trancado entre cada área e a seguinte. */
	private void connect() {
		for (Room zone : zones) {
			if (zone.wild) {
				zone.y = zone.hub;
			}
		}
		for (Pass pass : passes) {
			Link link = addLink(pass.a.id, pass.b.id);
			link.path = pass.cells;
			link.gates = pass.gates;
			link.pass = true;
		}
		for (Room room : plan.rooms) {
			if (room.wild || room.id == plan.boss) {
				continue;
			}
			Link link = addLink(zones.get(room.zone).id, room.id);
			if (!room.open) {
				link.path = room.path;
				int[] inner = room.path[room.path.length - 2], outer = room.path[room.path.length - 3];
				link.gates = List.of(new Link.Gate(link.a, Grid.gateCells(outer), outer[3]), new Link.Gate(room.id, Grid.gateCells(inner), inner[3]));
			}
		}
	}

	private static Room take(List<Room> free, Predicate<Room> test) {
		for (Room room : free) {
			if (test.test(room)) {
				free.remove(room);
				return room;
			}
		}
		return free.removeFirst();
	}

	/** A chave do próximo portão está em uma construção da área. Os selos do chefe ficam em áreas diferentes. */
	private void assignKinds(Rarity rarity, Rng rng) {
		List<String> duels = rng.shuffle(DUELS), spare = new ArrayList<>(SPARE);
		List<Integer> seals = new ArrayList<>();
		int areas = rule.areas;
		for (Room room : plan.rooms) {
			room.depth = room.wild ? room.zone * 2 + 1 : room.id == plan.boss ? areas * 2 + 1 : room.zone * 2 + 2;
		}
		plan.rooms.get(plan.entrance).kind = "entrada";
		plan.rooms.get(plan.entrance).depth = 0;
		plan.rooms.get(plan.boss).kind = "chefe";
		for (int k = 0; k < areas; k++) {
			int zoneIndex = k;
			Room zone = zones.get(k);
			zone.kind = "campo";
			Link gate = plan.links.stream().filter(l -> l.pass && l.a == zone.id).findFirst().orElseThrow();
			int gx = gate.path[0][0], gz = gate.path[0][2];
			List<Room> free = sorted(plan.rooms.stream().filter(r -> r.zone == zoneIndex && r.style != null).toList(), (a, b) -> hypot(b.x - gx, b.z - gz) - hypot(a.x - gx, a.z - gz));
			if (k < areas - 1) {
				Room holder = take(free, r -> r.size == 'L');
				gate.lock = "key";
				gate.key = Mission.KEYS.get(k % Mission.KEYS.size());
				holder.kind = duels.get(k % duels.size());
				holder.holdsKey = gate.key;
				holder.reward = "key";
			} else {
				gate.lock = "boss";
			}
			if (k >= areas - rarity.seals()) {
				Room spot = take(free, r -> r.size == 'L');
				spot.kind = "selo";
				spot.reward = "seal";
				seals.add(spot.id);
			}
			if (!free.isEmpty()) {
				take(free, r -> r.size == 'M').kind = "fonte";
			}
			for (Room room : free) {
				String kind = spare.stream().filter(name -> room.size == 'L' || !name.equals("elite")).findFirst().orElse(spare.isEmpty() ? null : spare.getLast());
				room.kind = kind != null ? kind : "horda";
				spare.remove(kind);
			}
		}
		plan.links.stream().filter(l -> "boss".equals(l.lock)).findFirst().orElseThrow().seals = seals.size();
		Mission.giveRewards(plan.rooms.stream().filter(r -> r.style != null && r.reward == null && RoomKind.of(r.kind).heat() >= 0 && !r.kind.equals("tesouro")).toList(), rng);
		plan.seals = seals;
	}

	/** Baús longe das estradas e bandos que dormem até alguém chegar perto. */
	private void hide(Rng rng) {
		record Den(int x, int y, int z, double road, double gate) {
		}
		byte[] seen = Walker.walk(grid, true);
		List<int[]> gates = new ArrayList<>();
		for (Pass p : passes) {
			int dx = DIRS[p.dir][0], dz = DIRS[p.dir][1];
			gates.add(new int[] {p.a.x + dx * p.a.rx, p.a.z + dz * p.a.rx});
			gates.add(new int[] {p.b.x - dx * p.b.rx, p.b.z - dz * p.b.rx});
		}
		for (int k = 0; k < rule.areas; k++) {
			Room zone = zones.get(k);
			List<Den> spots = new ArrayList<>();
			for (int t = 0; t < 900; t++) {
				int x = zone.x + rng.range(-zone.rx, zone.rx), z = zone.z + rng.range(-zone.rx, zone.rx);
				if (x < 2 || z < 2 || x > grid.nx - 3 || z > grid.nz - 3) {
					continue;
				}
				int c = column(x, z), y = height[c];
				if (owner[c] != k || edge[c] > -3 || seen[grid.at(x, y, z)] == 0 || plan.rooms.stream().anyMatch(r -> !r.wild && hypot(r.x - x, r.z - z) < (r.foot > 0 ? r.foot : r.rx) + 5)) {
					continue;
				}
				spots.add(new Den(x, y, z, roadDistance[c], gates.stream().mapToDouble(g -> hypot(g[0] - x, g[1] - z)).min().orElseThrow()));
			}
			List<Den> chosen = new ArrayList<>();
			for (int n = 0; n < 2; n++) {
				int salt = n;
				Den spot = sorted(spots.stream().filter(s -> s.road > 6 && chosen.stream().allMatch(q -> hypot(q.x - s.x, q.z - s.z) > 22)
						&& Arrays.stream(DIRS).allMatch(d -> seen[grid.at(s.x + d[0], s.y, s.z + d[1])] != 0)).toList(), (a, b) -> Noise.cell(a.x, salt, a.z, seed) - Noise.cell(b.x, salt, b.z, seed))
						.stream().findFirst().orElse(null);
				if (spot == null) {
					break;
				}
				chosen.add(spot);
				Prop chest = new Prop();
				chest.id = grid.props.size();
				chest.type = "bau";
				chest.room = zone.id;
				chest.x = spot.x;
				chest.y = spot.y;
				chest.z = spot.z;
				chest.solid = true;
				grid.props.add(chest.loot("segredo"));
			}
			int made = 0;
			for (Den spot : spots) {
				if (made >= rule.packs) {
					break;
				}
				if (spot.gate > 30 && chosen.stream().allMatch(q -> hypot(q.x - spot.x, q.z - spot.z) > 17)) {
					chosen.add(spot);
					packs.add(new int[] {zone.id, spot.x, spot.y, spot.z});
					made++;
				}
			}
		}
	}

	private boolean open(int i) {
		return grid.block[i] != Palette.VOID && !Palette.solid(grid.block[i]);
	}

	/** Lugares onde alguém pode cair e de onde não volta. Lava e vazio ficam de fora: ali a pessoa morre e recomeça. */
	private List<Integer> traps() {
		char[] block = grid.block;
		int layer = grid.layer, lava = Palette.of("lava"), water = Palette.of("water");
		byte[] reached = Walker.walk(grid, true);
		boolean[] known = new boolean[reached.length];
		int[] queue = new int[1 << 16];
		int size = 0;
		for (int i = 0; i < reached.length; i++) {
			if (reached[i] != 0) {
				known[i] = true;
				if (size == queue.length) {
					queue = Arrays.copyOf(queue, size * 2);
				}
				queue[size++] = i;
			}
		}
		List<Integer> fallen = new ArrayList<>();
		Map<Integer, List<Integer>> back = new HashMap<>();
		int[] next = new int[10];
		for (int head = 0; head < size; head++) {
			int i = queue[head];
			if (i < 2 * layer || block[i] == lava) {
				continue;
			}
			boolean wet = block[i] == water, headroom = i + 2 * layer < block.length && open(i + 2 * layer);
			int count = 0;
			if (open(i - layer)) {
				next[count++] = i - layer;
			}
			if (wet && headroom) {
				next[count++] = i + layer;
			}
			if (wet || Palette.solid(block[i - layer])) {
				for (int[] d : DIRS) {
					int j = i + d[0] + d[1] * grid.nx;
					if (!open(j + layer)) {
						continue;
					}
					if (open(j)) {
						next[count++] = j;
					}
					if (headroom && open(j + 2 * layer)) {
						next[count++] = j + layer;
					}
				}
			}
			for (int n = 0; n < count; n++) {
				int j = next[n];
				if (!known[j]) {
					known[j] = true;
					if (size == queue.length) {
						queue = Arrays.copyOf(queue, size * 2);
					}
					queue[size++] = j;
					fallen.add(j);
				}
				if (reached[i] == 0) {
					back.computeIfAbsent(j, key -> new ArrayList<>()).add(i);
				}
			}
		}
		boolean[] safe = new boolean[reached.length];
		List<Integer> out = new ArrayList<>();
		for (int i : back.keySet()) {
			if (reached[i] != 0) {
				out.add(i);
			}
		}
		for (int head = 0; head < out.size(); head++) {
			for (int i : back.getOrDefault(out.get(head), List.of())) {
				if (!safe[i] && reached[i] == 0) {
					safe[i] = true;
					out.add(i);
				}
			}
		}
		return fallen.stream().filter(i -> !safe[i] && i >= 2 * layer && block[i] != lava && Palette.solid(block[i - layer])).toList();
	}

	/** Sobe o fundo de cada buraco sem saída até dar para sair dele. */
	private String fillTraps() {
		for (int pass = 0; pass <= 10; pass++) {
			List<Integer> traps = traps();
			if (traps.isEmpty()) {
				return null;
			}
			if (pass == 10) {
				int i = traps.getFirst();
				return "buraco sem saída em " + i % grid.nx + "," + i / grid.layer + "," + i % grid.layer / grid.nx;
			}
			for (int i : traps) {
				grid.block[i] = grid.block[i - grid.layer];
			}
		}
		return null;
	}

	/** Com o portão fechado, a área seguinte tem de ficar fora de alcance, senão a chave não serve para nada. */
	private String leak() {
		char stone = (char) Palette.of("stone");
		for (Link link : plan.links) {
			if (!link.pass) {
				continue;
			}
			int[] cells = Arrays.stream(link.gates.getFirst().cells()).mapToInt(c -> grid.at(c[0], c[1], c[2])).toArray();
			char[] saved = new char[cells.length];
			for (int k = 0; k < cells.length; k++) {
				saved[k] = grid.block[cells[k]];
				grid.block[cells[k]] = stone;
			}
			byte[] seen = Walker.walk(grid, false);
			for (int k = 0; k < cells.length; k++) {
				grid.block[cells[k]] = saved[k];
			}
			Room next = plan.rooms.get(link.b);
			for (int h = next.y - 4; h < next.y + 5; h++) {
				if (seen[grid.at(next.x, h, next.z)] != 0) {
					return "portão " + link.a + ">" + link.b + " contornado";
				}
			}
		}
		return null;
	}
}
