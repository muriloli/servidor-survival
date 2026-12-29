package dev.servidorsurvival.dungeon.gen;

import static dev.servidorsurvival.dungeon.gen.Num.DIRS;
import static dev.servidorsurvival.dungeon.gen.Num.PI;
import static dev.servidorsurvival.dungeon.gen.Num.TAU;
import static dev.servidorsurvival.dungeon.gen.Num.atan2;
import static dev.servidorsurvival.dungeon.gen.Num.ceil;
import static dev.servidorsurvival.dungeon.gen.Num.cos;
import static dev.servidorsurvival.dungeon.gen.Num.floor;
import static dev.servidorsurvival.dungeon.gen.Num.hypot;
import static dev.servidorsurvival.dungeon.gen.Num.round;
import static dev.servidorsurvival.dungeon.gen.Num.sin;
import static dev.servidorsurvival.dungeon.gen.Num.sorted;
import static dev.servidorsurvival.dungeon.gen.Plan.look;

import dev.servidorsurvival.dungeon.gen.Plan.Hollow;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntUnaryOperator;
import java.util.stream.IntStream;

/** O desenho geral de cada masmorra: onde ficam as salas e quem liga com quem. */
final class Forms {
	/** Ajustes que um tipo pode fazer na própria forma. */
	static final class Params {
		String sky, shape;
		Double winding, loops;
		Integer depth, step, spread;
		boolean inverted, cellar, slim, taper;
	}

	private interface Builder {
		void build(Plan plan, int n, Params params);
	}

	private record Form(Builder builder, String sky, double winding, int deadEnds) {
		Form(Builder builder) {
			this(builder, "closed", 0, 0);
		}
	}

	private record Cell(int x, int z) {
	}

	private static final Map<String, Form> ALL = Map.ofEntries(
			Map.entry("catacumba", new Form(Forms::catacomb)),
			Map.entry("tronco", new Form(Forms::trunk)),
			Map.entry("labirinto", new Form(Forms::maze, "closed", 7, 9)),
			Map.entry("colmeia", new Form(Forms::honeycomb)),
			Map.entry("mansao", new Form(Forms::mansion)),
			Map.entry("jardim", new Form(Forms::garden, "closed", 4, 5)),
			Map.entry("terracos", new Form(Forms::terraces)),
			Map.entry("caverna", new Form(Forms::cave, "closed", 2, 0)),
			Map.entry("serpente", new Form(Forms::serpent)),
			Map.entry("floco", new Form(Forms::snowflake)),
			Map.entry("torre", new Form(Forms::tower)),
			Map.entry("navio", new Form(Forms::ship)),
			Map.entry("piramide", new Form(Forms::pyramid)),
			Map.entry("mina", new Form(Forms::mine)),
			Map.entry("ravina", new Form(Forms::ravine)),
			Map.entry("coliseu", new Form(Forms::colosseum)),
			Map.entry("ossada", new Form(Forms::skeleton)),
			Map.entry("arquipelago", new Form(Forms::archipelago, "open", 0, 0)),
			Map.entry("raizes", new Form(Forms::roots, "closed", 2, 0)),
			Map.entry("fortaleza", new Form(Forms::fortress)),
			Map.entry("cubo", new Form(Forms::cube)),
			Map.entry("espiral", new Form(Forms::spiral)),
			Map.entry("canais", new Form(Forms::canals)),
			Map.entry("colonia", new Form(Forms::colony)),
			Map.entry("poco", new Form(Forms::well)),
			Map.entry("simetrica", new Form(Forms::symmetric)),
			Map.entry("pontes", new Form(Forms::bridges, "open", 0, 0)),
			Map.entry("espelho", new Form(Forms::mirror, "closed", 1, 0)),
			Map.entry("vulcao", new Form(Forms::volcano)),
			Map.entry("obeliscos", new Form(Forms::obelisks, "open", 0, 0)),
			Map.entry("torres", new Form(Forms::towers)),
			Map.entry("relogio", new Form(Forms::clock)));

	private Forms() {
	}

	static Plan build(DungeonType type, int count, int bossRadius, Rng rng, double stretch) {
		Form form = ALL.get(type.form);
		Params params = type.params != null ? type.params : new Params();
		Plan plan = new Plan(rng, bossRadius);
		form.builder.build(plan, count, params);
		for (Room room : plan.rooms) {
			room.x = round(room.x * stretch);
			room.z = round(room.z * stretch);
		}
		plan.relax(type.form.equals("colmeia") ? 4 : 7);
		plan.repair();
		plan.sky = params.sky != null ? params.sky : form.sky;
		plan.winding = params.winding != null ? params.winding : form.winding;
		plan.deadEnds = form.deadEnds;
		return plan;
	}

	private static double px(double angle, double radius) {
		return cos(angle) * radius;
	}

	private static double pz(double angle, double radius) {
		return sin(angle) * radius;
	}

	private static double orOne(double value) {
		return value == 0 ? 1 : value;
	}

	private static List<Integer> numbers(int count) {
		return IntStream.range(0, count).boxed().toList();
	}

	private static List<Integer> nearest(Plan plan, Collection<Integer> rooms, int to) {
		return sorted(rooms, (a, b) -> plan.distance(a, to) - plan.distance(b, to));
	}

	private static List<Integer> farthest(Plan plan, Collection<Integer> rooms, int to) {
		return sorted(rooms, (a, b) -> plan.distance(b, to) - plan.distance(a, to));
	}

	/** Liga em roda. Uma das ligações vira opcional, para a roda não ser caminho único. */
	private static void ring(Plan plan, List<Integer> ring, int gap) {
		for (int i = 0; i < ring.size(); i++) {
			plan.join(i == gap, ring.get(i), ring.get((i + 1) % ring.size()));
		}
	}

	/** Malha irregular de câmaras com um segundo andar enterrado. */
	private static void catacomb(Plan plan, int n, Params p) {
		int upper = Math.max(5, ceil(n * 0.62));
		int lower = Math.max(1, n - upper - 1);
		catacombLayer(plan, upper, 0, 0, 0, p);
		int top = plan.farthestFrom(0);
		Room a = plan.rooms.get(top);
		int first = plan.rooms.size();
		double angle = atan2(a.z, orOne(a.x));
		catacombLayer(plan, lower, -14, a.x + round(cos(angle) * 24), a.z + round(sin(angle) * 24), p);
		plan.link(top, first);
		int far = first;
		for (int i = first; i < plan.rooms.size(); i++) {
			if (plan.distance(first, i) > plan.distance(first, far)) {
				far = i;
			}
		}
		Room f = plan.rooms.get(far);
		double out = atan2(f.z - a.z, orOne(f.x - a.x));
		plan.boss = plan.room(f.x + cos(out) * 34, -20, f.z + sin(out) * 34, 'B', look().shape("oct").dome());
		plan.link(far, plan.boss);
	}

	private static void catacombLayer(Plan plan, int count, int y, int startX, int startZ, Params p) {
		Rng r = plan.rng;
		int step = 23;
		Map<Cell, Integer> cells = new LinkedHashMap<>();
		cells.put(new Cell(0, 0), plan.room(startX, y, startZ, 'M'));
		List<Cell> order = new ArrayList<>(List.of(new Cell(0, 0)));
		while (cells.size() < count) {
			Cell from = r.pick(order.subList(Math.max(0, order.size() - 5), order.size()));
			int[] d = r.pick(DIRS);
			Cell to = new Cell(from.x + d[0], from.z + d[1]);
			if (cells.containsKey(to) || Math.abs(to.x) > 3 || Math.abs(to.z) > 3) {
				if (r.chance(0.2)) {
					order.add(r.pick(order));
				}
				continue;
			}
			int id = plan.room(startX + to.x * step, y, startZ + to.z * step, r.chance(0.55) ? 'S' : 'M', look().shape(r.chance(0.25) ? "oct" : "rect"));
			plan.link(cells.get(from), id);
			cells.put(to, id);
			order.add(to);
		}
		for (Map.Entry<Cell, Integer> entry : cells.entrySet()) {
			for (int k = 0; k < 2; k++) {
				Integer other = cells.get(new Cell(entry.getKey().x + DIRS[k][0], entry.getKey().z + DIRS[k][1]));
				if (other != null && r.chance(p.loops != null ? p.loops : 0.45)) {
					plan.loop(entry.getValue(), other);
				}
			}
		}
	}

	/** Um tronco central com galhos: sobe-se por dentro e cada galho leva a uma copa. */
	private static void trunk(Plan plan, int n, Params p) {
		Rng r = plan.rng;
		int levels = Math.max(3, round((n - 1) / 3.2));
		int left = n - 1 - levels;
		int previous = -1;
		double angle = r.between(0, TAU);
		List<Integer> branches = new ArrayList<>();
		for (int i = 0; i < levels; i++) {
			int y = i * 15;
			int trunk = plan.room(0, y, 0, 'M', look().shape("circle").rx(10 - Math.min(2, i / 2)).tag("tronco"));
			if (previous >= 0) {
				plan.link(previous, trunk);
			}
			previous = trunk;
			int share = round((double) left / (levels - i));
			for (int b = 0; b < share; b++) {
				angle += TAU * 0.381966;
				double radius = r.between(31, 36);
				int branch = plan.room(px(angle, radius), y + r.range(1, 5), pz(angle, radius), r.chance(0.5) ? 'S' : 'M', look().shape("organic").tag("copa"));
				plan.link(trunk, branch);
				Integer below = branches.stream().filter(id -> plan.distance(id, branch) < 34).findFirst().orElse(null);
				if (below != null && r.chance(0.6)) {
					plan.loop(below, branch);
				}
				branches.add(branch);
			}
			left -= share;
		}
		plan.boss = plan.room(0, levels * 15 + 3, 0, 'B', look().shape("organic").dome().tag("copa"));
		plan.link(previous, plan.boss);
	}

	/** Clareiras separadas por corredores que serpenteiam e enganam. */
	private static void maze(Plan plan, int n, Params p) {
		Rng r = plan.rng;
		int step = p.step != null ? p.step : 30;
		int side = ceil(Math.sqrt(n));
		int last = side * side - 1;
		List<Integer> inner = numbers(side * side).stream().filter(i -> i > 0 && i < last).toList();
		Set<Integer> drop = new HashSet<>(r.shuffle(inner).subList(0, side * side - n));
		for (int i = 0; i <= last; i++) {
			if (drop.contains(i)) {
				continue;
			}
			int push = i == last ? 8 : 0;
			double x = i % side * step + r.range(-3, 3) + push, z = i / side * step + r.range(-3, 3) + push;
			char size = i == last ? 'B' : r.chance(0.6) ? 'S' : 'M';
			plan.room(x, 0, z, size, look().shape(p.shape != null ? p.shape : r.pick("rect", "circle", "oct")).h(6));
			if (i == last) {
				plan.boss = plan.rooms.size() - 1;
			}
		}
		plan.connectNearest(round(n * 0.35), step * 1.35);
	}

	private static final int[][] HEX = {{1, 0}, {0, 1}, {-1, 1}, {-1, 0}, {0, -1}, {1, -1}};

	private static int hexRadius(Cell cell) {
		return Math.max(Math.max(Math.abs(cell.x), Math.abs(cell.z)), Math.abs(cell.x + cell.z));
	}

	/** Favos hexagonais encostados uns nos outros. */
	private static void honeycomb(Plan plan, int n, Params p) {
		Rng r = plan.rng;
		int size = 21;
		int boss = plan.room(0, -3, 0, 'B', look().shape("hex").dome());
		plan.boss = boss;
		List<Cell> ring = new ArrayList<>();
		for (int radius = 2; ring.size() < n + 6 && radius < 7; radius++) {
			for (int q = -radius; q <= radius; q++) {
				for (int s = -radius; s <= radius; s++) {
					Cell cell = new Cell(q, s);
					if (hexRadius(cell) == radius) {
						ring.add(cell);
					}
				}
			}
		}
		List<Cell> open = new ArrayList<>();
		open.add(r.pick(ring.stream().filter(cell -> hexRadius(cell) == 2).toList()));
		Map<Cell, Integer> ids = new LinkedHashMap<>();
		while (ids.size() < n - 1 && !open.isEmpty()) {
			Cell cell = open.remove(r.range(0, open.size() - 1));
			if (ids.containsKey(cell)) {
				continue;
			}
			ids.put(cell, plan.room(size * (cell.x + cell.z / 2.0), r.range(0, 1), size * 0.8660254 * cell.z, 'S', look().shape("hex").rx(7).dome()));
			for (int[] d : HEX) {
				Cell next = new Cell(cell.x + d[0], cell.z + d[1]);
				if (ring.contains(next)) {
					open.add(next);
				}
			}
		}
		Set<Integer> joined = new HashSet<>();
		for (Map.Entry<Cell, Integer> entry : ids.entrySet()) {
			int id = entry.getValue();
			for (int[] d : HEX) {
				Integer other = ids.get(new Cell(entry.getKey().x + d[0], entry.getKey().z + d[1]));
				if (other == null || other > id) {
					continue;
				}
				if (joined.add(id)) {
					plan.link(other, id);
				} else if (r.chance(0.35)) {
					plan.loop(other, id);
				}
			}
		}
		plan.entrance = 1;
		int door = 1;
		int deep = plan.farthestFrom(1);
		for (int i = 1; i < plan.rooms.size(); i++) {
			if (plan.distance(boss, i) * 2 + plan.distance(deep, i) < plan.distance(boss, door) * 2 + plan.distance(deep, door)) {
				door = i;
			}
		}
		plan.link(door, boss);
	}

	/** Casarão: salão comprido no meio, quartos dos dois lados e outro andar por cima. */
	private static void mansion(Plan plan, int n, Params p) {
		Rng r = plan.rng;
		int floors = n > 12 ? 2 : 1;
		int perFloor = ceil((double) (n - 1 - floors) / floors);
		int previousHall = -1, stairRoom = -1, made = 0, length = 0;
		for (int f = 0; f < floors; f++) {
			length = ceil(perFloor / 2.0) * 19;
			int y = f * 13;
			int hall = plan.room(length / 2.0, y, f * 6, 'L', look().rx(round(length / 2.0) + 2).rz(5).h(8).tag("salao"));
			if (previousHall >= 0) {
				plan.link(stairRoom, hall);
			} else {
				plan.entrance = hall;
			}
			previousHall = hall;
			List<List<Integer>> rows = List.of(new ArrayList<>(), new ArrayList<>());
			for (int i = 0; i < perFloor && made < n - 1 - floors; i++, made++) {
				List<Integer> row = rows.get(i % 2);
				int x = 10 + i / 2 * 19 + r.range(-1, 1);
				char size = r.chance(0.6) ? 'S' : 'M';
				int id = plan.room(x, y, f * 6 + (i % 2 == 1 ? 22 : -22), size, look().rx(r.range(5, 6)).rz(r.range(5, 7)));
				if (row.isEmpty() || r.chance(0.75)) {
					plan.link(hall, id);
				} else {
					plan.link(row.getLast(), id);
				}
				if (!row.isEmpty() && r.chance(0.35)) {
					plan.loop(row.getLast(), id);
				}
				row.add(id);
			}
			stairRoom = rows.get(1).isEmpty() ? hall : rows.get(1).getLast();
		}
		plan.boss = plan.room(length + plan.bossRadius + 14, (floors - 1) * 13, (floors - 1) * 6, 'B', look().tag("baile"));
		plan.link(previousHall, plan.boss);
	}

	/** Anéis de jardins em volta de um centro fechado. */
	private static void garden(Plan plan, int n, Params p) {
		Rng r = plan.rng;
		int inner = Math.max(4, round((n - 1) * 0.36));
		List<List<Integer>> rings = new ArrayList<>();
		double radius = 36;
		for (int count : new int[] {inner, n - 1 - inner}) {
			double phase = r.between(0, TAU);
			radius = Math.max(radius, count * 24 / TAU);
			List<Integer> ring = new ArrayList<>();
			for (int i = 0; i < count; i++) {
				double angle = phase + (double) i / count * TAU, far = radius + r.between(-3, 3);
				ring.add(plan.room(px(angle, far), 0, pz(angle, far), r.chance(0.5) ? 'S' : 'M', look().shape(r.pick("circle", "organic")).h(7)));
			}
			rings.add(ring);
			radius += 30;
		}
		for (List<Integer> ring : rings) {
			ring(plan, ring, r.range(0, ring.size() - 1));
		}
		for (int id : r.shuffle(rings.get(1)).stream().limit(2).toList()) {
			plan.link(nearest(plan, rings.get(0), id).getFirst(), id);
		}
		plan.entrance = r.pick(rings.get(1));
		plan.boss = plan.room(0, 0, 0, 'B', look().shape("circle"));
		plan.link(farthest(plan, rings.get(0), plan.entrance).getFirst(), plan.boss);
	}

	/** Escadaria de terraços em zigue-zague até o topo. */
	private static void terraces(Plan plan, int n, Params p) {
		Rng r = plan.rng;
		int main = ceil((n - 1) * 0.62);
		int previous = -1;
		List<Integer> steps = new ArrayList<>();
		for (int i = 0; i < main; i++) {
			int side = i % 2 == 1 ? 1 : -1;
			int id = plan.room(side * 13 + r.range(-2, 2), i * 6, i * 21, i % 3 == 2 ? 'L' : 'M', look().h(8).rx(r.range(8, 11)).tag("terraco"));
			if (previous >= 0) {
				plan.link(previous, id);
			}
			previous = id;
			steps.add(id);
		}
		List<Integer> shrines = new ArrayList<>();
		int spare = n - 1 - main;
		for (int i = 0; i < spare; i++) {
			int base = steps.get(Math.min(steps.size() - 1, 1 + floor((i + 0.5) * (steps.size() - 1) / Math.max(1, spare))));
			Room b = plan.rooms.get(base);
			int side = b.x == 0 ? 1 : Num.sign(b.x);
			int id = plan.room(b.x + side * 26, b.y + r.range(-2, 3), b.z + r.range(-2, 2), 'S', look().shape("oct").h(7).tag("santuario"));
			plan.link(base, id);
			shrines.stream().filter(s -> plan.distance(s, id) < 52 && Num.sign(plan.rooms.get(s).x) == side).findFirst().ifPresent(mate -> plan.loop(mate, id));
			shrines.add(id);
		}
		plan.boss = plan.room(0, main * 6 + 4, main * 21 + 16, 'B', look().h(12).tag("topo"));
		plan.link(previous, plan.boss);
	}

	/** Câmaras naturais espalhadas em profundidade, ligadas às vizinhas. */
	private static void cave(Plan plan, int n, Params p) {
		Rng r = plan.rng;
		double spread = 21 * Math.sqrt(n) * 0.62;
		int depth = p.depth != null ? p.depth : 12;
		int guard = 0;
		while (plan.rooms.size() < n - 1 && guard++ < 4000) {
			double angle = r.between(0, TAU), far = Math.sqrt(r.next()) * (spread + guard * 0.02);
			double x = px(angle, far), z = pz(angle, far);
			int y = -round(r.next() * depth);
			if (plan.rooms.stream().allMatch(o -> hypot(o.x - x, o.z - z) > 23 + Math.min(6, Math.abs(o.y - y) * 0.3))) {
				plan.room(x, y, z, r.weighted("S", 4, "M", 5, "L", 2).charAt(0), look().shape("organic").dome().h(r.range(6, 9)));
			}
		}
		plan.connectNearest(round(n * 0.3), 44);
		int west = 0;
		for (int i = 0; i < plan.rooms.size(); i++) {
			if (plan.rooms.get(i).x < plan.rooms.get(west).x) {
				west = i;
			}
		}
		plan.entrance = west;
		beyond(plan, plan.farthestFrom(west), 34, -5, look().shape("organic").dome().h(13));
	}

	/** Última sala mais para fora do que a escolhida, na mesma direção. */
	private static void beyond(Plan plan, int from, double distance, int rise, Plan.Look look) {
		Room f = plan.rooms.get(from);
		double angle = atan2(f.z, orOne(f.x)), far = hypot(f.x, f.z) + distance;
		plan.boss = plan.room(px(angle, far), f.y + rise, pz(angle, far), 'B', look);
		plan.link(from, plan.boss);
	}

	/** Um caminho só, longo e sinuoso, com poucos desvios. Feita para perseguição. */
	private static void serpent(Plan plan, int n, Params p) {
		Rng r = plan.rng;
		int main = ceil((n - 1) * 0.75);
		double swing = r.between(24, 32);
		double phase = r.between(0, TAU);
		int previous = -1;
		List<Integer> chain = new ArrayList<>();
		double x = 0;
		for (int i = 0; i < main; i++) {
			double z = sin(phase + i * 0.85) * swing;
			int id = plan.room(x, round(sin(i * 0.6) * 4), z, i % 2 == 1 ? 'S' : 'M', look().shape("organic").dome().h(7));
			if (previous >= 0) {
				plan.link(previous, id);
			}
			previous = id;
			chain.add(id);
			double step = sin(phase + (i + 1) * 0.85) * swing - z;
			x += Math.max(15, Math.sqrt(Math.max(0, 27 * 27 - step * step)));
		}
		int spare = n - 1 - main;
		for (int i = 0; i < spare; i++) {
			int base = chain.get(Math.min(chain.size() - 2, 1 + i * (chain.size() - 2) / Math.max(1, spare)));
			Room b = plan.rooms.get(base);
			plan.link(base, plan.room(b.x, b.y - 3, b.z + (b.z >= 0 ? 25 : -25), 'S', look().shape("organic").dome()));
		}
		plan.boss = plan.room(x + 14, 0, 0, 'B', look().shape("organic").dome());
		plan.link(previous, plan.boss);
	}

	/** Floco de neve: centro e seis braços ramificados. A última sala fica embaixo do centro. */
	private static void snowflake(Plan plan, int n, Params p) {
		Rng r = plan.rng;
		int arms = n >= 12 ? 6 : 4;
		int hub = plan.room(0, 0, 0, 'L', look().shape("hex").rx(10).dome().h(10).tag("centro"));
		int[] ends = new int[arms];
		java.util.Arrays.fill(ends, hub);
		int[] radius = new int[arms];
		int left = n - 2;
		for (int step = 0; left > 0; step++) {
			boolean forking = step % 3 == 2 && left > arms;
			for (int a = 0; a < arms && left > 0; a++) {
				double angle = (double) a / arms * TAU + PI / 6;
				if (forking) {
					Room tip = plan.rooms.get(ends[a]);
					double turned = angle + (a % 2 == 1 ? 1 : -1) * PI / 3;
					plan.link(ends[a], plan.room(tip.x + px(turned, 24), tip.y, tip.z + pz(turned, 24), 'S', look().shape("hex").rx(6)));
				} else {
					radius[a] += step == 0 ? 27 : 24;
					boolean odd = step % 2 == 1;
					int id = plan.room(px(angle, radius[a]), r.range(0, 1) * 2, pz(angle, radius[a]), odd ? 'M' : 'S', look().shape("hex").rx(odd ? 7 : 6));
					plan.link(ends[a], id);
					ends[a] = id;
				}
				left--;
			}
		}
		plan.entrance = r.pick(java.util.Arrays.stream(ends).boxed().toList());
		double angle = PI / 6 + PI / arms;
		plan.boss = plan.room(px(angle, 30), -20, pz(angle, 30), 'B', look().shape("hex").dome());
		plan.link(hub, plan.boss);
	}

	/** Andares empilhados. Cada volta da escada passa por fora da torre. */
	private static void tower(Plan plan, int n, Params p) {
		Rng r = plan.rng;
		String shape = p.shape != null ? p.shape : "rect";
		int cellar = p.cellar ? Math.min(4, n / 4) : 0;
		int floors = Math.max(3, ceil((n - 1 - cellar) * (p.slim ? 0.72 : 0.55)));
		int sides = n - 1 - cellar - floors;
		int previous = -1, first = 0;
		int angle = r.range(0, 3);
		for (int i = 0; i < floors; i++) {
			int radius = p.taper ? Math.max(6, 11 - i * 5 / floors) : p.slim ? 7 : 8;
			int id = plan.room(0, i * 12, 0, 'M', look().shape(shape).rx(radius).rz(radius).h(7).tag("andar"));
			if (previous >= 0) {
				plan.link(previous, id);
			} else {
				first = id;
			}
			previous = id;
			if (sides > 0 && i > 0 && r.next() < (double) sides / (floors - i)) {
				angle = (angle + r.range(1, 3)) % 4;
				plan.link(id, plan.room(DIRS[angle][0] * 27, i * 12 + 1, DIRS[angle][1] * 27, 'S', look().shape(shape.equals("rect") ? "rect" : "circle").tag("anexo")));
				sides--;
			}
		}
		for (int i = 0; i < cellar; i++) {
			double turned = i * 1.9 + angle;
			int id = plan.room(px(turned, 25 + i * 5), -13 - i * 3, pz(turned, 25 + i * 5), i == cellar - 1 ? 'M' : 'S', look().shape("organic").dome().tag("gruta"));
			plan.link(i > 0 ? id - 1 : first, id);
		}
		if (cellar > 0) {
			plan.entrance = plan.rooms.size() - 1;
		}
		int radius = Math.min(plan.bossRadius, 13);
		plan.boss = plan.room(0, floors * 12 + 2, 0, 'B', look().shape(shape).rx(radius).rz(radius).h(11).tag("topo"));
		plan.link(previous, plan.boss);
	}

	/** Casco com três conveses que encolhem para baixo e a cabine do capitão na popa. */
	private static void ship(Plan plan, int n, Params p) {
		Rng r = plan.rng;
		int[] decks = new int[3];
		double[] shares = {0.42, 0.34, 0.24};
		int sum = 0;
		for (int i = 0; i < 3; i++) {
			sum += decks[i] = Math.max(1, round((n - 1) * shares[i]));
		}
		decks[0] += n - 1 - sum;
		List<List<Integer>> all = new ArrayList<>();
		for (int deck = 0; deck < 3; deck++) {
			int count = decks[deck];
			boolean wide = deck == 1 && count > 4;
			List<Integer> row = new ArrayList<>();
			for (int i = 0; i < count; i++) {
				int z = wide ? i % 2 == 1 ? 11 : -11 : 0;
				int along = wide ? i / 2 * 21 + i % 2 * 5 : i * 21;
				double offset = (decks[0] * 21 - (wide ? ceil(count / 2.0) : count) * 21) / 2.0;
				row.add(plan.room(offset + along, -deck * 11, z, r.chance(0.5) ? 'M' : 'S', look().rx(r.range(6, 7)).rz(wide ? 6 : 8 - deck).h(6).tag("conves" + deck)));
			}
			for (int i = 1; i < row.size(); i++) {
				plan.link(row.get(i - 1), row.get(i));
			}
			if (row.size() > 3) {
				plan.loop(row.get(0), row.get(2));
			}
			all.add(row);
		}
		plan.link(all.get(0).getLast(), all.get(1).getLast());
		plan.link(all.get(1).getFirst(), all.get(2).getFirst());
		if (all.get(1).size() > 2) {
			plan.loop(all.get(0).getFirst(), all.get(1).get(1));
		}
		plan.entrance = all.get(0).getFirst();
		int end = all.get(2).getLast();
		plan.boss = plan.room(plan.rooms.get(end).x + plan.bossRadius + 16, -26, 0, 'B', look().rz(11).tag("porao"));
		plan.link(end, plan.boss);
	}

	/** Camadas quadradas que encolhem. Para cima é templo, para baixo é tumba. */
	private static void pyramid(Plan plan, int n, Params p) {
		Rng r = plan.rng;
		int step = 24, down = p.inverted ? -1 : 1;
		int[] sizes = n >= 27 ? new int[] {4, 3, 2} : n >= 16 ? new int[] {4, 2, 2} : n >= 12 ? new int[] {3, 2} : new int[] {3, 1};
		int left = n - 1;
		List<Integer> below = null;
		for (int level = 0; level < sizes.length; level++) {
			int size = sizes[level];
			int quota = level == sizes.length - 1 ? left : Math.min(left - (sizes.length - 1 - level), round(size * size * 0.92));
			List<Integer> ids = new ArrayList<>();
			for (int spot : r.shuffle(numbers(size * size)).subList(0, Math.min(quota, size * size))) {
				ids.add(plan.room((spot % size - (size - 1) / 2.0) * step, down * level * 14, (spot / size - (size - 1) / 2.0) * step, r.chance(0.6) ? 'S' : 'M', look().tag("camada" + level)));
			}
			left -= ids.size();
			List<Integer> joined = new ArrayList<>(List.of(ids.getFirst()));
			for (int id : nearest(plan, ids.subList(1, ids.size()), ids.getFirst())) {
				List<Integer> near = nearest(plan, joined, id);
				plan.link(near.getFirst(), id);
				if (near.size() > 1 && plan.distance(near.get(1), id) < step * 1.2 && r.chance(0.5)) {
					plan.loop(near.get(1), id);
				}
				joined.add(id);
			}
			if (below != null) {
				int from = -1, to = -1;
				double best = Double.POSITIVE_INFINITY;
				for (int a : below) {
					for (int b : ids) {
						double gap = Math.abs(plan.distance(a, b) - 27);
						if (gap < best) {
							from = a;
							to = b;
							best = gap;
						}
					}
				}
				plan.link(from, to);
			} else {
				plan.entrance = sorted(ids, (a, b) -> plan.rooms.get(a).z - plan.rooms.get(b).z).getFirst();
			}
			below = ids;
		}
		int from = plan.farthestFrom(plan.entrance);
		int last = below.contains(from) ? from : below.getFirst();
		plan.boss = plan.room(0, down * (sizes.length * 14 + 5), 0, 'B', pyramidTop());
		plan.link(last, plan.boss);
	}

	private static Plan.Look pyramidTop() {
		Plan.Look look = look().shape("rect").h(12);
		look.ceiling = "pyramid";
		return look;
	}

	/** Galerias retas e compridas que se cruzam em alturas diferentes. */
	private static void mine(Plan plan, int n, Params p) {
		Rng r = plan.rng;
		int lines = Math.max(2, round(Math.sqrt(n)) - 1);
		int per = ceil((double) (n - 1) / lines);
		List<List<Integer>> rows = new ArrayList<>();
		int made = 0;
		for (int l = 0; l < lines; l++) {
			List<Integer> row = new ArrayList<>();
			for (int i = 0; i < per && made < n - 1; i++, made++) {
				boolean big = r.chance(0.4);
				row.add(plan.room(i * 34 + l % 2 * 14, -l * 9, l * 27 + r.range(-3, 3), big ? 'M' : 'S', look().rx(big ? 11 : 6).rz(big ? 5 : r.range(5, 7)).h(6)));
			}
			for (int i = 1; i < row.size(); i++) {
				plan.link(row.get(i - 1), row.get(i));
			}
			if (l > 0) {
				List<Integer> above = rows.get(l - 1);
				int common = Math.min(row.size(), above.size());
				int a = r.range(0, common - 1);
				plan.link(above.get(a), row.get(a));
				int b = (a + 2) % common;
				if (b != a) {
					plan.loop(above.get(b), row.get(b));
				}
			}
			rows.add(row);
		}
		int end = rows.getLast().getLast();
		Room last = plan.rooms.get(end);
		plan.boss = plan.room(last.x + 10, last.y - 12, last.z + plan.bossRadius + 24, 'B', look().shape("organic").dome().h(13));
		plan.link(end, plan.boss);
	}

	/** Desfiladeiro: vão profundo no meio, salas nas duas paredes e pontes cruzando. */
	private static void ravine(Plan plan, int n, Params p) {
		Rng r = plan.rng;
		int rows = ceil((n - 1) / 2.0);
		List<List<Integer>> walls = List.of(new ArrayList<>(), new ArrayList<>());
		int y = 0;
		for (int i = 0; i < n - 1; i++) {
			int side = i % 2, row = i / 2;
			if (side == 0) {
				y = round(sin(row * 0.9 + r.next()) * 7);
			}
			int lift = y + (side == 1 ? r.range(-3, 3) : 0);
			walls.get(side).add(plan.room(row * 25 + side * 9, lift, side == 1 ? 25 : -25, r.chance(0.5) ? 'S' : 'M', look().shape("organic").dome().rx(r.range(6, 8))));
		}
		Hollow gap = Hollow.box(-14, rows * 25 + 4, -9, 9, -34, 20);
		gap.wavy = true;
		plan.hollows.add(gap);
		for (int row = 0; row < rows; row++) {
			boolean pair = row < walls.get(1).size(), nextPair = row + 1 < walls.get(1).size();
			if (pair) {
				plan.bridge(false, walls.get(0).get(row), walls.get(1).get(row));
			}
			if (row + 1 < rows) {
				int side = r.range(0, 1);
				if (row + 1 >= walls.get(side).size()) {
					side = 0;
				}
				plan.link(walls.get(side).get(row), walls.get(side).get(row + 1));
				if (r.chance(0.3) && (side == 1 || nextPair)) {
					plan.loop(walls.get(1 - side).get(row), walls.get(1 - side).get(row + 1));
				}
			}
		}
		plan.boss = plan.room(rows * 25 + plan.bossRadius + 14, 0, 0, 'B', look().shape("organic").dome().h(14));
		plan.link(walls.get(0).getLast(), plan.boss);
	}

	/** Arena no centro e dois anéis de galerias em volta, ligados por portões. */
	private static void colosseum(Plan plan, int n, Params p) {
		Rng r = plan.rng;
		plan.boss = plan.room(0, -5, 0, 'B', look().shape("circle").h(14).tag("arena"));
		int inner = Math.max(4, round((n - 1) * 0.4));
		int outer = n - 1 - inner;
		double r1 = Math.max(37, inner * 23 / TAU);
		double r2 = Math.max(r1 + 27, outer * 23 / TAU);
		List<Integer> a = gallery(plan, inner, r1, 0, 'S', 0);
		List<Integer> b = gallery(plan, outer, r2, 6, 'M', PI / Math.max(3, outer));
		ring(plan, a, 0);
		ring(plan, b, 0);
		List<Integer> gates = r.shuffle(b).stream().limit(2).toList();
		for (int id : gates) {
			plan.link(id, nearest(plan, a, id).getFirst());
		}
		plan.entrance = farthest(plan, b, gates.getFirst()).getFirst();
		plan.link(farthest(plan, a, plan.entrance).getFirst(), plan.boss);
	}

	private static List<Integer> gallery(Plan plan, int count, double radius, int y, char size, double phase) {
		List<Integer> made = new ArrayList<>();
		for (int i = 0; i < count; i++) {
			double angle = phase + (double) i / count * TAU;
			made.add(plan.room(px(angle, radius) * 1.18, y, pz(angle, radius), size, look().shape("oct").rx(size == 'S' ? 6 : 7)));
		}
		return made;
	}

	/** Esqueleto gigante: coluna de vértebras, costelas dos lados e o crânio no fim. */
	private static void skeleton(Plan plan, int n, Params p) {
		Rng r = plan.rng;
		int spine = Math.max(4, ceil((n - 1) * 0.45));
		double curve = r.between(-0.1, 0.1);
		double angle = 0, x = 0, z = 0;
		int left = n - 1 - spine;
		List<Integer> chain = new ArrayList<>();
		List<List<Integer>> ribs = List.of(new ArrayList<>(), new ArrayList<>());
		for (int i = 0; i < spine; i++) {
			double bulge = sin((i + 0.5) / spine * PI);
			int id = plan.room(x, round(bulge * 5), z, 'M', look().shape("oct").rx(7).h(7).tag("vertebra"));
			if (i > 0) {
				plan.link(chain.get(i - 1), id);
			}
			chain.add(id);
			for (int side : new int[] {1, -1}) {
				if (left <= 0 || i == 0 && spine > 4) {
					continue;
				}
				double reach = 24 + bulge * 6;
				double nx = cos(angle + side * PI / 2) * reach, nz = sin(angle + side * PI / 2) * reach;
				int rib = plan.room(x + nx + cos(angle) * 5, round(bulge * 5) - 5, z + nz + sin(angle) * 5, 'S', look().shape("circle").dome().tag("costela"));
				plan.link(id, rib);
				List<Integer> list = ribs.get(side > 0 ? 0 : 1);
				if (!list.isEmpty() && r.chance(0.4)) {
					plan.loop(list.getLast(), rib);
				}
				list.add(rib);
				left--;
			}
			angle += curve;
			x += cos(angle) * 24;
			z += sin(angle) * 24;
		}
		int previous = chain.getLast();
		while (left-- > 0) {
			int id = plan.room(x, 0, z, 'S', look().shape("oct").tag("pescoco"));
			plan.link(previous, id);
			previous = id;
			angle += curve;
			x += cos(angle) * 22;
			z += sin(angle) * 22;
		}
		plan.boss = plan.room(x + cos(angle) * 12, 0, z + sin(angle) * 12, 'B', look().shape("oct").dome().h(13).tag("cranio"));
		plan.link(previous, plan.boss);
	}

	/** Ilhas soltas ligadas por pontes. Cair é o maior perigo. */
	private static void archipelago(Plan plan, int n, Params p) {
		Rng r = plan.rng;
		int spread = p.spread != null ? p.spread : 3;
		int guard = 0;
		double area = 25 * Math.sqrt(n) * 0.6;
		while (plan.rooms.size() < n - 1 && guard++ < 4000) {
			double angle = r.between(0, TAU), far = Math.sqrt(r.next()) * (area + guard * 0.02);
			double x = px(angle, far), z = pz(angle, far);
			if (plan.rooms.stream().allMatch(o -> hypot(o.x - x, o.z - z) > 26)) {
				plan.room(x, r.range(-spread, spread), z, r.weighted("S", 5, "M", 4, "L", 1).charAt(0), look().shape("organic").h(9));
			}
		}
		plan.connectNearest(round(n * 0.35), 42);
		int start = 0;
		for (int i = 0; i < plan.rooms.size(); i++) {
			if (plan.rooms.get(i).z < plan.rooms.get(start).z) {
				start = i;
			}
		}
		plan.entrance = start;
		beyond(plan, plan.farthestFrom(start), 38, Math.min(6, spread), look().shape("organic").h(14));
	}

	/** Raízes que se dividem conforme descem, com encontros entre pontas vizinhas. */
	private static void roots(Plan plan, int n, Params p) {
		record Tip(int room, double angle, int depth) {
		}
		Rng r = plan.rng;
		int top = plan.room(0, 0, 0, 'M', look().shape("circle").dome());
		List<Tip> open = new ArrayList<>();
		open.add(new Tip(top, r.between(0, TAU), 0));
		int guard = 0;
		while (plan.rooms.size() < n - 1 && guard++ < 3000) {
			int pick = Math.min(open.size() - 1, floor(Num.pow(r.next(), 1.4) * open.size()));
			Tip tip = open.get(pick);
			Room o = plan.rooms.get(tip.room);
			double next = tip.angle + r.between(-0.9, 0.9) + (tip.depth == 0 ? r.between(-PI, PI) : 0);
			double far = r.between(23, 28);
			double x = o.x + px(next, far), z = o.z + pz(next, far);
			int y = o.y - r.range(5, 9);
			if (!plan.rooms.stream().allMatch(q -> hypot(q.x - x, q.z - z) > 21 || Math.abs(q.y - y) > 16)) {
				continue;
			}
			int id = plan.room(x, y, z, r.chance(0.6) ? 'S' : 'M', look().shape("organic").dome());
			plan.link(tip.room, id);
			open.add(new Tip(id, next, tip.depth + 1));
			if (plan.links.stream().filter(l -> l.a == tip.room).count() >= (tip.depth == 0 ? 3 : 2)) {
				open.remove(pick);
			}
		}
		for (int a = 1; a < plan.rooms.size(); a++) {
			for (int b = a + 1; b < plan.rooms.size(); b++) {
				if (plan.distance(a, b) < 34 && r.chance(0.3)) {
					plan.loop(a, b);
				}
			}
		}
		int deep = 0;
		for (int i = 0; i < plan.rooms.size(); i++) {
			if (plan.rooms.get(i).y < plan.rooms.get(deep).y) {
				deep = i;
			}
		}
		beyond(plan, deep, 32, -8, look().shape("organic").dome().h(13));
	}

	/** Muralha com torres nos cantos, pátio aberto e a torre de menagem no fundo. */
	private static void fortress(Plan plan, int n, Params p) {
		Rng r = plan.rng;
		int wall = Math.max(4, n - 7);
		int[] perSide = new int[4];
		int most = 0;
		for (int s = 0; s < 4; s++) {
			perSide[s] = ceil((wall - s) / 4.0);
			most = Math.max(most, perSide[s]);
		}
		int half = Math.max(36, (most + 1) * 12);
		List<Integer> corners = new ArrayList<>();
		for (int[] c : new int[][] {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}}) {
			corners.add(plan.room(c[0] * half, 7, c[1] * half, 'S', look().shape("circle").rx(6).h(8).tag("torre")));
		}
		List<Integer> loop = new ArrayList<>();
		for (int s = 0; s < 4; s++) {
			loop.add(corners.get(s));
			Room a = plan.rooms.get(corners.get(s)), b = plan.rooms.get(corners.get((s + 1) % 4));
			for (int i = 0; i < perSide[s] && plan.rooms.size() < n - 3; i++) {
				double t = (i + 1.0) / (perSide[s] + 1);
				boolean alongX = s % 2 == 0;
				loop.add(plan.room(Num.lerp(a.x, b.x, t), 0, Num.lerp(a.z, b.z, t), 'S', look().rx(alongX ? 7 : 5).rz(alongX ? 5 : 7).tag("muralha")));
			}
		}
		ring(plan, loop, r.range(0, loop.size() - 1));
		int yard = plan.room(-half * 0.32, 0, 0, 'L', look().rx(11).rz(12).h(12).tag("patio"));
		List<Integer> near = nearest(plan, loop, yard);
		plan.link(yard, near.getFirst());
		int nearZ = plan.rooms.get(near.getFirst()).z;
		plan.loop(yard, near.stream().filter(id -> plan.rooms.get(id).z * nearZ < 0).findFirst().orElse(near.get(1)));
		int keep = plan.room(half * 0.42, 5, -half * 0.3, 'M', look().h(7).tag("menagem"));
		plan.link(yard, keep);
		List<Integer> front = sorted(loop.stream().filter(id -> !corners.contains(id)).toList(), (a, b) -> plan.rooms.get(a).x - plan.rooms.get(b).x);
		plan.entrance = front.stream().filter(id -> !id.equals(near.getFirst())).findFirst().orElse(front.getFirst());
		int radius = Math.min(13, plan.bossRadius);
		plan.boss = plan.room(half * 0.36, 19, half * 0.36, 'B', look().rx(radius).rz(radius).tag("trono"));
		plan.link(keep, plan.boss);
	}

	/** Cubo de câmaras: três camadas deslocadas, todas vizinhas entre si. */
	private static void cube(Plan plan, int n, Params p) {
		record Spot(int x, int layer, int z) {
		}
		Rng r = plan.rng;
		int step = 25;
		int side = n > 19 ? 3 : 2;
		int layers = Math.max(2, ceil((double) (n - 1) / (side * side)));
		Map<Spot, Integer> ids = new LinkedHashMap<>();
		int made = 0;
		for (int l = 0; l < layers; l++) {
			for (int i : r.shuffle(numbers(side * side))) {
				if (made >= n - 1) {
					break;
				}
				int cx = i % side, cz = i / side;
				char size = r.chance(0.5) ? 'S' : 'M';
				ids.put(new Spot(cx, l, cz), plan.room(cx * step + l % 2 * 13, l * 13, cz * step + l % 2 * 13, size, look().rx(r.range(6, 7)).rz(r.range(6, 7)).h(7)));
				made++;
			}
		}
		List<int[]> edges = new ArrayList<>();
		for (Map.Entry<Spot, Integer> entry : ids.entrySet()) {
			Spot at = entry.getKey();
			for (int[] d : new int[][] {{1, 0, 0}, {0, 0, 1}, {0, 1, 0}}) {
				Integer other = ids.get(new Spot(at.x + d[0], at.layer + d[1], at.z + d[2]));
				if (other != null) {
					edges.add(new int[] {entry.getValue(), other});
				}
			}
		}
		Set<Integer> joined = new LinkedHashSet<>(List.of(0));
		List<int[]> order = r.shuffle(edges);
		for (int pass = 0; pass < order.size() && joined.size() < ids.size(); pass++) {
			for (int[] edge : order) {
				if (joined.contains(edge[0]) != joined.contains(edge[1])) {
					plan.link(edge[0], edge[1]);
					joined.add(edge[0]);
					joined.add(edge[1]);
				}
			}
		}
		for (int id : ids.values()) {
			if (!joined.contains(id)) {
				plan.link(nearest(plan, joined, id).getFirst(), id);
				joined.add(id);
			}
		}
		for (int[] edge : order) {
			if (r.chance(0.25)) {
				plan.loop(edge[0], edge[1]);
			}
		}
		plan.entrance = sorted(ids.values(), (a, b) -> plan.rooms.get(b).y - plan.rooms.get(a).y).getFirst();
		int base = farthest(plan, ids.values().stream().filter(id -> plan.rooms.get(id).y == 0).toList(), plan.entrance).getFirst();
		Room b = plan.rooms.get(base);
		plan.boss = plan.room((side - 1) * step / 2.0, -17, b.z > step / 2.0 ? (side - 1) * step + 34 : -34, 'B', look().h(12).dome());
		plan.link(base, plan.boss);
	}

	/** Concha: câmaras que crescem em espiral de dentro para fora. */
	private static void spiral(Plan plan, int n, Params p) {
		Rng r = plan.rng;
		List<Integer> chain = new ArrayList<>();
		double angle = r.between(0, TAU);
		double radius = 16;
		int turn = r.chance(0.5) ? 1 : -1;
		for (int i = 0; i < n - 1; i++) {
			double grow = (double) i / (n - 1);
			int id = plan.room(px(angle, radius), round(-i * 0.7), pz(angle, radius), grow < 0.4 ? 'S' : 'M', look().shape("circle").rx(5 + round(grow * 3)).dome().h(5 + round(grow * 4)));
			if (i > 0) {
				plan.link(chain.get(i - 1), id);
			}
			if (chain.size() > 1) {
				int inner = nearest(plan, chain.subList(0, chain.size() - 1), id).getFirst();
				if (i > 6 && plan.distance(inner, id) < 40 && r.chance(0.35)) {
					plan.loop(inner, id);
				}
			}
			chain.add(id);
			double step = Math.min(1.25, 22.5 / radius);
			angle += turn * step;
			radius += step * 27 / TAU;
		}
		double last = angle + turn * 0.25;
		plan.boss = plan.room(px(last, radius + 14), round(-n * 0.7) - 3, pz(last, radius + 14), 'B', look().shape("circle").dome().h(13));
		plan.link(chain.getLast(), plan.boss);
	}

	/** Três canais paralelos com casas de máquinas entre eles e passarelas. */
	private static void canals(Plan plan, int n, Params p) {
		Rng r = plan.rng;
		int strips = 3;
		int per = ceil((double) (n - 1) / strips);
		List<List<Integer>> rows = List.of(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
		for (int i = 0; i < n - 1; i++) {
			int s = i % strips, c = i / strips;
			int x = c * 25 + r.range(-1, 1);
			char size = r.chance(0.5) ? 'S' : 'M';
			rows.get(s).add(plan.room(x, s * -3, s * 32, size, look().rx(r.range(6, 8)).rz(6).tag("comporta")));
		}
		for (int s = 0; s < strips - 1; s++) {
			plan.hollows.add(Hollow.box(-10, (per - 1) * 25 + 10, s * 32 + 13, s * 32 + 19, -14, 6));
		}
		for (int s = 0; s < strips; s++) {
			List<Integer> row = rows.get(s);
			for (int i = 1; i < row.size(); i++) {
				boolean firm = r.chance(0.8) || s == 0;
				plan.join(!firm, row.get(i - 1), row.get(i));
			}
		}
		for (int s = 0; s < strips - 1; s++) {
			int count = Math.min(rows.get(s).size(), rows.get(s + 1).size());
			for (int i = 0; i < count; i++) {
				if (i == (s == 0 ? count - 1 : 0)) {
					plan.bridge(false, rows.get(s).get(i), rows.get(s + 1).get(i));
				} else if (r.chance(0.35)) {
					plan.bridge(true, rows.get(s).get(i), rows.get(s + 1).get(i));
				}
			}
		}
		plan.entrance = rows.getFirst().getFirst();
		int last = rows.get(2).getLast();
		Room end = plan.rooms.get(last);
		plan.boss = plan.room(end.x + plan.bossRadius + 18, end.y - 4, end.z, 'B', look().tag("represa"));
		plan.link(last, plan.boss);
	}

	/** Colônias: três cúpulas grandes, cada uma cercada de câmaras pequenas. */
	private static void colony(Plan plan, int n, Params p) {
		Rng r = plan.rng;
		List<Integer> hubs = new ArrayList<>();
		double spin = r.between(0, TAU);
		int count = n < 12 ? 2 : 3;
		int satellites = n - 1 - count;
		int orbitRadius = 27;
		int share = Math.min(6, ceil((double) satellites / count));
		double reach = 8 + orbitRadius + share * 2.4;
		for (int i = 0; i < count; i++) {
			double angle = spin + (double) i / count * TAU, far = count == 2 ? reach + 8 : reach + 18;
			hubs.add(plan.room(px(angle, far), -i * 5, pz(angle, far), 'L', look().shape("circle").rx(10).dome().h(11).tag("cupula")));
			if (i > 0) {
				plan.link(hubs.get(i - 1), hubs.get(i));
			}
		}
		if (count == 3) {
			plan.loop(hubs.get(0), hubs.get(2));
		}
		List<List<Integer>> orbit = new ArrayList<>();
		hubs.forEach(hub -> orbit.add(new ArrayList<>()));
		for (int i = 0; i < satellites; i++) {
			int h = i % count, turn = i / count, slot = turn % 6;
			Room hub = plan.rooms.get(hubs.get(h));
			double angle = atan2(hub.z, hub.x) + (share == 1 ? 0 : ((double) slot / (share - 1) - 0.5) * Math.min(3.5, share * 0.85));
			double far = orbitRadius + slot % 2 * 3 + (turn > 5 ? 22 : 0);
			int id = plan.room(hub.x + px(angle, far), hub.y + r.range(-2, 3), hub.z + pz(angle, far), 'S', look().shape("circle").dome().tag("esporo"));
			plan.link(turn > 5 ? orbit.get(h).get(slot) : hubs.get(h), id);
			if (!orbit.get(h).isEmpty() && r.chance(0.4)) {
				plan.loop(orbit.get(h).getLast(), id);
			}
			orbit.get(h).add(id);
		}
		plan.entrance = orbit.getFirst().isEmpty() ? hubs.getFirst() : orbit.getFirst().getFirst();
		int last = orbit.getLast().isEmpty() ? hubs.getLast() : orbit.getLast().getLast();
		Room l = plan.rooms.get(last);
		double angle = atan2(l.z, l.x), far = hypot(l.x, l.z) + 34;
		plan.boss = plan.room(px(angle, far), l.y - 6, pz(angle, far), 'B', look().shape("circle").dome().h(14));
		plan.link(last, plan.boss);
	}

	/** Poço: salas em hélice em volta de um vão que desce até a última sala. */
	private static void well(Plan plan, int n, Params p) {
		Rng r = plan.rng;
		List<Integer> chain = new ArrayList<>();
		double angle = r.between(0, TAU);
		int turn = r.chance(0.5) ? 1 : -1;
		for (int i = 0; i < n - 1; i++) {
			double far = 31 + i % 2 * 3;
			int id = plan.room(px(angle, far), -i * 5, pz(angle, far), r.chance(0.55) ? 'S' : 'M', look().shape(r.pick("circle", "oct")).rx(r.range(5, 7)));
			if (i > 0) {
				plan.link(chain.get(i - 1), id);
			}
			if (i > 4 && r.chance(0.3)) {
				plan.bridge(true, chain.get(i - 4), id);
			}
			chain.add(id);
			angle += turn * r.between(0.82, 0.95);
		}
		int bottom = -(n - 1) * 5 - 9;
		plan.hollows.add(Hollow.round("cylinder", 13, 13, bottom + 22, 9));
		plan.boss = plan.room(0, bottom, 0, 'B', look().shape("circle").dome().h(14));
		plan.link(chain.getLast(), plan.boss);
	}

	/** Cidade simétrica: uma avenida central e bairros espelhados dos dois lados. */
	private static void symmetric(Plan plan, int n, Params p) {
		Rng r = plan.rng;
		int axis = Math.max(3, round((n - 1) / 4.0));
		List<Integer> chain = new ArrayList<>();
		for (int i = 0; i < axis; i++) {
			boolean odd = i % 2 == 1;
			int id = plan.room(i * 30, -i * 2, 0, odd ? 'L' : 'M', look().rx(odd ? 10 : 8).rz(odd ? 9 : 7).h(10).tag("avenida"));
			if (i > 0) {
				plan.link(chain.get(i - 1), id);
			}
			chain.add(id);
		}
		int pairs = (n - 1 - axis) / 2;
		List<List<Integer>> sides = List.of(new ArrayList<>(), new ArrayList<>());
		for (int i = 0; pairs > 0; i++, pairs--) {
			int column = i % axis, ring = i / axis;
			if (ring > 3) {
				break;
			}
			Room base = plan.rooms.get(chain.get(column));
			char size = r.chance(0.5) ? 'S' : 'M';
			int rx = r.range(5, 8), rz = r.range(5, 7);
			int raise = r.range(0, 2) * 2;
			for (int s = 0; s < 2; s++) {
				List<Integer> list = sides.get(s);
				int id = plan.room(base.x, base.y + raise, (s == 0 ? 1 : -1) * (27 + ring * 23), size, look().rx(rx).rz(rz).tag("bairro"));
				plan.link(ring > 0 ? list.get(i - axis) : chain.get(column), id);
				if (column > 0 && r.chance(0.35)) {
					plan.loop(list.get(i - 1), id);
				}
				list.add(id);
			}
		}
		if (plan.rooms.size() < n - 1) {
			Room base = plan.rooms.get(chain.getFirst());
			int gate = plan.room(base.x - 27, 2, 0, 'S', look().tag("portico"));
			plan.link(gate, chain.getFirst());
			plan.entrance = gate;
		}
		Room last = plan.rooms.get(chain.getLast());
		plan.boss = plan.room(last.x + plan.bossRadius + 24, last.y - 4, 0, 'B', look().h(14).tag("portal"));
		plan.link(chain.getLast(), plan.boss);
	}

	/** Malha de pontes suspensas entre plataformas, sobre um mar de lava. */
	private static void bridges(Plan plan, int n, Params p) {
		Rng r = plan.rng;
		int step = 28;
		int cols = ceil(Math.sqrt(n * 1.5));
		int[] heights = new int[cols + 1];
		for (int i = 0; i <= cols; i++) {
			heights[i] = r.range(0, 3) * 2;
		}
		IntUnaryOperator exists = i -> i < n - 1 ? i : -1;
		for (int i = 0; i < n - 1; i++) {
			int c = i % cols, w = i / cols;
			plan.room(c * step, heights[c] + w * 2, w * step, r.chance(0.6) ? 'S' : 'M', look().shape(r.chance(0.3) ? "oct" : "rect").h(8).tag("plataforma"));
		}
		for (int i = 0; i < n - 1; i++) {
			int c = i % cols, w = i / cols;
			int right = c + 1 < cols ? exists.applyAsInt(i + 1) : -1, down = exists.applyAsInt(i + cols);
			if (right >= 0) {
				plan.link(i, right);
			}
			if (down >= 0) {
				if (c == (w % 2 == 1 ? 0 : cols - 1) || exists.applyAsInt((w + 1) * cols + cols - 1) < 0 && c == 0) {
					plan.link(i, down);
				} else if (r.chance(0.3)) {
					plan.loop(i, down);
				}
			}
		}
		int last = plan.farthestFrom(0);
		Room l = plan.rooms.get(last);
		plan.boss = plan.room(l.x, l.y + 4, l.z + plan.bossRadius + 24, 'B', look().h(14).tag("fortaleza"));
		plan.link(last, plan.boss);
	}

	/** Duas versões do mesmo lugar, uma sob a outra, trocadas por portais. */
	private static void mirror(Plan plan, int n, Params p) {
		Rng r = plan.rng;
		int half = (n - 1) / 2;
		int depth = 34;
		Plan base = new Plan(r, plan.bossRadius);
		int guard = 0;
		double area = 23 * Math.sqrt(half) * 0.62;
		while (base.rooms.size() < half && guard++ < 4000) {
			double angle = r.between(0, TAU), far = Math.sqrt(r.next()) * (area + guard * 0.02);
			double x = px(angle, far), z = pz(angle, far);
			if (base.rooms.stream().allMatch(o -> hypot(o.x - x, o.z - z) > 25)) {
				base.room(x, r.range(0, 2) * 2, z, r.chance(0.5) ? 'S' : 'M', look().shape(r.pick("oct", "circle")));
			}
		}
		base.connectNearest(0, 40);
		for (int world = 0; world < 2; world++) {
			for (Room room : base.rooms) {
				Room copy = room.copy();
				copy.y -= world * depth;
				copy.tag = world == 1 ? "avesso" : "direito";
				plan.rooms.add(copy);
			}
		}
		List<Integer> cut = r.shuffle(numbers(base.links.size()));
		int cuts = floor(base.links.size() * 0.4);
		for (int i = 0; i < base.links.size(); i++) {
			Link l = base.links.get(i);
			int at = cut.indexOf(i);
			int missing = at < cuts ? at % 2 : -1;
			if (missing != 0) {
				plan.link(l.a, l.b);
			}
			if (missing != 1) {
				plan.link(l.a + half, l.b + half);
			}
		}
		Plan.Groups groups = new Plan.Groups(half * 2);
		for (Link l : plan.links) {
			groups.join(l.a, l.b);
		}
		for (int i : r.shuffle(numbers(half))) {
			if (!groups.same(i, i + half)) {
				plan.portal(i, i + half);
				groups.join(i, i + half);
			}
		}
		int far = half;
		for (int i = half; i < half * 2; i++) {
			if (plan.distance(half, i) > plan.distance(half, far)) {
				far = i;
			}
		}
		beyond(plan, far, 34, -5, look().shape("oct").dome().tag("avesso"));
	}

	/** Vulcão: anéis de forjas em volta da chaminé, cada um menor que o de baixo. */
	private static void volcano(Plan plan, int n, Params p) {
		Rng r = plan.rng;
		int levels = n >= 20 ? 4 : n >= 11 ? 3 : 2;
		int[] counts = new int[levels];
		double[] shares = {0.42, 0.45, 0.5};
		int left = n - 1;
		for (int l = 0; l < levels; l++) {
			counts[l] = l == levels - 1 ? left : Math.max(2, round(left * shares[Math.min(2, l)]));
			left -= counts[l];
		}
		List<Integer> previous = null;
		double wide = Math.max(44, counts[0] * 25 / TAU);
		for (int level = 0; level < levels; level++) {
			int count = counts[level];
			double radius = Math.max(Math.max(wide - level * 8, count * 23 / TAU), 28);
			double phase = r.between(0, TAU);
			double arc = Math.min(TAU, count * 24 / radius);
			List<Integer> ring = new ArrayList<>();
			for (int i = 0; i < count; i++) {
				double angle = phase + (double) i / count * arc;
				ring.add(plan.room(px(angle, radius), level * 14, pz(angle, radius), r.chance(0.5) ? 'S' : 'M', look().shape("oct").rx(r.range(5, 7))));
			}
			for (int i = 1; i < count; i++) {
				plan.link(ring.get(i - 1), ring.get(i));
			}
			if (count > 3 && arc > 5.5) {
				plan.loop(ring.getFirst(), ring.getLast());
			}
			if (previous != null) {
				int from = previous.getLast();
				plan.link(from, sorted(ring, (a, b) -> Math.abs(plan.distance(a, from) - 30) - Math.abs(plan.distance(b, from) - 30)).getFirst());
			} else {
				plan.entrance = ring.getFirst();
			}
			previous = ring;
		}
		plan.hollows.add(Hollow.round("cone", 15, 10, -8, levels * 14 - 4));
		plan.boss = plan.room(0, levels * 14 + 4, 0, 'B', look().shape("circle").h(13).tag("cratera"));
		plan.link(previous.getLast(), plan.boss);
	}

	/** Círculo de pilares de alturas diferentes em volta da ilha central. */
	private static void obelisks(Plan plan, int n, Params p) {
		Rng r = plan.rng;
		plan.boss = plan.room(0, 0, 0, 'B', look().shape("circle").h(18).tag("ilha"));
		int first = round((n - 1) * 0.42);
		int[] rings = n > 18 ? new int[] {first, n - 1 - first} : new int[] {n - 1};
		List<Integer> previous = null, inner = null;
		double radius = 42;
		for (int count : rings) {
			radius = Math.max(radius, count * 25 / TAU);
			double phase = r.between(0, TAU);
			int y = r.range(2, 8);
			List<Integer> ring = new ArrayList<>();
			for (int i = 0; i < count; i++) {
				y = Num.clamp(y + r.range(-6, 6), 0, 16);
				double angle = phase + (double) i / count * TAU;
				ring.add(plan.room(px(angle, radius), y, pz(angle, radius), 'S', look().shape("circle").rx(r.range(5, 7)).h(9).tag("obelisco")));
			}
			ring(plan, ring, count - 1);
			if (previous != null) {
				for (int id : r.shuffle(ring).stream().limit(2).toList()) {
					plan.link(nearest(plan, previous, id).getFirst(), id);
				}
			} else {
				inner = ring;
			}
			previous = ring;
			radius += 30;
		}
		plan.entrance = r.pick(previous);
		int door = sorted(inner, (a, b) -> plan.distance(b, plan.entrance) - plan.distance(a, plan.entrance) + plan.rooms.get(a).y - plan.rooms.get(b).y).getFirst();
		plan.link(door, plan.boss);
	}

	/** Torres finas e altas, ligadas por passarelas nos andares de cima. */
	private static void towers(Plan plan, int n, Params p) {
		Rng r = plan.rng;
		int count = n >= 18 ? 4 : 3;
		double spin = r.between(0, TAU);
		List<List<Integer>> towers = new ArrayList<>();
		int left = n - 1;
		for (int t = 0; t < count; t++) {
			int floors = ceil((double) left / (count - t));
			left -= floors;
			double angle = spin + (double) t / count * TAU, far = count == 4 ? 30 : 25;
			List<Integer> tower = new ArrayList<>();
			for (int f = 0; f < floors; f++) {
				boolean top = f == floors - 1;
				int id = plan.room(px(angle, far) + f % 2 * 3, t * 7 + f * 12, pz(angle, far), top ? 'M' : 'S', look().rx(top ? 7 : 5).rz(top ? 7 : 5).h(6).tag("torre"));
				if (f > 0) {
					plan.link(tower.get(f - 1), id);
				}
				tower.add(id);
			}
			towers.add(tower);
		}
		for (int t = 1; t < count; t++) {
			int from = -1, to = -1;
			double best = Double.POSITIVE_INFINITY;
			for (int a : towers.get(t - 1)) {
				for (int b : towers.get(t)) {
					double gap = Math.abs(plan.rooms.get(a).y - plan.rooms.get(b).y) - plan.rooms.get(a).y * 0.12;
					if (gap < best) {
						from = a;
						to = b;
						best = gap;
					}
				}
			}
			plan.bridge(false, from, to);
			int usedFrom = from, usedTo = to;
			List<Integer> before = towers.get(t - 1);
			for (int b : towers.get(t)) {
				Integer mate = b == usedTo ? null : before.stream().filter(a -> a != usedFrom && Math.abs(plan.rooms.get(a).y - plan.rooms.get(b).y) < 8).findFirst().orElse(null);
				if (mate != null) {
					plan.bridge(true, mate, b);
					break;
				}
			}
		}
		plan.entrance = towers.getFirst().getFirst();
		int top = towers.getLast().getLast();
		plan.boss = plan.room(0, plan.rooms.get(top).y + 14, 0, 'B', look().h(12).tag("nau"));
		plan.link(top, plan.boss);
	}

	/** Mostrador: doze horas em círculo e dois ponteiros que abrem caminho ao centro. */
	private static void clock(Plan plan, int n, Params p) {
		Rng r = plan.rng;
		int hours = Math.min(12, n - 1);
		double radius = Math.max(40, hours * 23 / TAU);
		List<Integer> ring = new ArrayList<>();
		for (int i = 0; i < hours; i++) {
			double angle = (double) i / hours * TAU - PI / 2;
			ring.add(plan.room(px(angle, radius), 0, pz(angle, radius), 'S', look().shape("circle").rx(i % 3 != 0 ? 5 : 7).tag("hora")));
		}
		int cut = r.range(0, hours - 1);
		ring(plan, ring, cut);
		for (int i = 0; i < n - 1 - hours; i++) {
			boolean outer = i >= hours;
			int hour = (i * 5 + 1) % hours;
			double angle = (double) hour / hours * TAU - PI / 2, far = radius + (outer ? 50 : 27);
			int id = plan.room(px(angle, far), -7 + i % 2 * 14, pz(angle, far), 'S', look().shape("oct").tag("engrenagem"));
			plan.link(outer ? id - hours : ring.get(hour), id);
		}
		plan.boss = plan.room(0, 0, 0, 'B', look().shape("circle").h(13).tag("mostrador"));
		plan.entrance = ring.get((cut + 1) % hours);
		plan.link(ring.get((cut + 1 + floor(hours * 0.6)) % hours), plan.boss);
	}
}
