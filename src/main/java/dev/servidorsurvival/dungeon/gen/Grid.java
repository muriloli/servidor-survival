package dev.servidorsurvival.dungeon.gen;

import static dev.servidorsurvival.dungeon.gen.Num.DIRS;

import dev.servidorsurvival.dungeon.gen.Plan.Hollow;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Os blocos da masmorra, em coordenadas próprias, e a escavação das salas e dos corredores. */
public final class Grid {
	public static final int VOID_AREA = 30000;
	private static final int CORRIDOR_HEIGHT = 4;

	/** Uma saída possível: células em linha reta até fora da zona da sala. */
	private record Port(int dir, int[][] cells, int gate) {
		int[] end() {
			return cells[cells.length - 1];
		}
	}

	record Path(int[][] cells, int gateA, int gateB) {
	}

	public final Plan plan;
	public final DungeonType type;
	final DungeonType.Theme theme;
	final int seed;
	final String sky;
	public final int nx;
	public final int ny;
	public final int nz;
	public final int layer;
	public final char[] block;
	public final byte[] meta;
	/** Sala dona de cada bloco mais um; negativo é corredor; a partir de VOID_AREA é vão. */
	public final short[] area;
	private short[] roomZone;
	private byte[] corridorZone;
	public final List<Prop> props = new ArrayList<>();
	public final List<Trap> traps = new ArrayList<>();

	private float[] cost;
	private int[] from;
	private byte[] move;
	private int[] stamp;
	private int tick;

	Grid(Plan plan, DungeonType type, int seed) {
		this.plan = plan;
		this.type = type;
		this.theme = type.theme;
		this.seed = seed;
		this.sky = plan.sky;
		int x0 = Integer.MAX_VALUE, y0 = x0, z0 = x0, x1 = Integer.MIN_VALUE, y1 = x1, z1 = x1;
		for (Room r : plan.rooms) {
			x0 = Math.min(x0, r.x - r.rx);
			x1 = Math.max(x1, r.x + r.rx);
			z0 = Math.min(z0, r.z - r.rz);
			z1 = Math.max(z1, r.z + r.rz);
			y0 = Math.min(y0, r.y);
			y1 = Math.max(y1, r.y + r.h);
		}
		int ox = plan.margin - x0, oy = plan.below - y0, oz = plan.margin - z0;
		for (Room r : plan.rooms) {
			r.x += ox;
			r.y += oy;
			r.z += oz;
		}
		for (Hollow v : plan.hollows) {
			v.x0 += ox;
			v.x1 += ox;
			v.z0 += oz;
			v.z1 += oz;
			v.x += ox;
			v.z += oz;
			v.y0 += oy;
			v.y1 += oy;
		}
		nx = x1 - x0 + plan.margin * 2 + 1;
		ny = y1 - y0 + plan.below + plan.above;
		nz = z1 - z0 + plan.margin * 2 + 1;
		layer = nx * nz;
		int size = layer * ny;
		block = new char[size];
		meta = new byte[size];
		area = new short[size];
		if (!plan.wild) {
			roomZone = new short[size];
			corridorZone = new byte[size];
		}
	}

	public int at(int x, int y, int z) {
		return x + z * nx + y * layer;
	}

	public boolean has(int x, int y, int z) {
		return x >= 0 && y >= 0 && z >= 0 && x < nx && y < ny && z < nz;
	}

	public int get(int x, int y, int z) {
		return has(x, y, z) ? block[at(x, y, z)] : Palette.VOID;
	}

	public void set(int x, int y, int z, int id) {
		set(x, y, z, id, 0);
	}

	void set(int x, int y, int z, int id, int data) {
		if (has(x, y, z)) {
			int i = at(x, y, z);
			block[i] = (char) id;
			meta[i] = (byte) data;
		}
	}

	void set(int x, int y, int z, String id) {
		set(x, y, z, Palette.of(id), 0);
	}

	void set(int x, int y, int z, String id, int data) {
		set(x, y, z, Palette.of(id), data);
	}

	public int areaAt(int x, int y, int z) {
		return has(x, y, z) ? area[at(x, y, z)] : 0;
	}

	int pick(Mix mix, int x, int y, int z) {
		return mix.pick(x, y, z, seed);
	}

	/** Dá para ficar de pé aqui? Dois blocos livres sobre um piso firme. */
	public boolean canStand(int x, int y, int z) {
		return Palette.solid(get(x, y - 1, z)) && !Palette.solid(get(x, y, z)) && get(x, y, z) != Palette.VOID && !Palette.solid(get(x, y + 1, z));
	}

	void carveRoom(Room room, int id) {
		room.id = id;
		room.links = new ArrayList<>();
		room.eachColumn(0, (dx, dz) -> {
			int top = room.ceilingAt(dx, dz);
			for (int y = 0; y < top; y++) {
				int i = at(room.x + dx, room.y + y, room.z + dz);
				block[i] = Palette.AIR;
				area[i] = (short) (id + 1);
			}
		});
		room.eachColumn(2, (dx, dz) -> {
			for (int y = -6; y <= room.h + 1; y++) {
				if (!has(room.x + dx, room.y + y, room.z + dz)) {
					continue;
				}
				int i = at(room.x + dx, room.y + y, room.z + dz);
				roomZone[i] = (short) (roomZone[i] != 0 && roomZone[i] != id + 1 ? 9999 : id + 1);
			}
		});
	}

	private void carveHollow(Hollow v) {
		boolean box = v.kind.equals("box");
		int fromX = box ? v.x0 : v.x - v.r, toX = box ? v.x1 : v.x + v.r;
		int fromZ = box ? v.z0 - 4 : v.z - v.r, toZ = box ? v.z1 + 4 : v.z + v.r;
		for (int y = v.y0; y <= v.y1; y++) {
			for (int z = fromZ; z <= toZ; z++) {
				for (int x = fromX; x <= toX; x++) {
					if (!has(x, y, z) || x < 2 || z < 2 || y < 2 || x > nx - 3 || z > nz - 3 || y > ny - 3) {
						continue;
					}
					if (box) {
						double wave = v.wavy ? (Noise.at(x * 0.09, y * 0.12, z > (v.z0 + v.z1) / 2.0 ? 1 : 5, seed) - 0.5) * 7 : 0;
						if (z < v.z0 + wave || z > v.z1 - wave) {
							continue;
						}
					} else {
						double t = v.kind.equals("cone") ? Num.lerp(v.r, v.top, (double) (y - v.y0) / (v.y1 - v.y0)) : v.r;
						double rough = (Noise.at(x * 0.2, y * 0.15, z * 0.2, seed) - 0.5) * 3;
						if (Num.hypot(x - v.x, z - v.z) > t + rough) {
							continue;
						}
					}
					int i = at(x, y, z);
					if (block[i] != Palette.VOID || roomZone[i] != 0 && nearRoom(x, y, z)) {
						continue;
					}
					block[i] = Palette.AIR;
					area[i] = VOID_AREA;
				}
			}
		}
	}

	private boolean nearRoom(int x, int y, int z) {
		return plan.rooms.stream().anyMatch(r -> y >= r.y - 2 && y <= r.y + r.h + 1 && r.contains(x - r.x, z - r.z, 1));
	}

	/** Saídas possíveis de uma sala: até três por lado, sempre retas até sair da zona dela. */
	private List<Port> ports(Room room) {
		List<Port> found = new ArrayList<>();
		for (int dir = 0; dir < 4; dir++) {
			int dx = DIRS[dir][0], dz = DIRS[dir][1];
			int wide = dx != 0 ? room.rz : room.rx;
			List<Integer> offsets = new ArrayList<>(wide >= 13 ? List.of(0, -8, 8) : wide >= 10 ? List.of(0, -7, 7) : wide >= 8 ? List.of(0, -5, 5) : List.of(0));
			for (int far = 16; far <= wide - 3; far += 8) {
				offsets.add(far);
				offsets.add(-far);
			}
			for (int offset : offsets) {
				int px = dx != 0 ? 0 : offset, pz = dx != 0 ? offset : 0;
				int first = 1;
				while (room.contains(px + dx * first, pz + dz * first)) {
					first++;
				}
				int gate = first;
				while (!clear(room, px, pz, dir, gate) && gate < first + 6) {
					gate++;
				}
				List<int[]> cells = new ArrayList<>();
				for (int end = first; end < first + 9; end++) {
					int x = room.x + px + dx * end, z = room.z + pz + dz * end;
					if (!has(x, room.y, z) || x < 4 || z < 4 || x > nx - 5 || z > nz - 5) {
						break;
					}
					cells.add(new int[] {x, room.y, z, dir});
					int i = at(x, room.y, z);
					if (end > gate + 1 && roomZone[i] == 0 && corridorZone[i] == 0) {
						found.add(new Port(dir, cells.toArray(int[][]::new), gate - first));
						break;
					}
					if (corridorZone[i] != 0 || roomZone[i] != 0 && roomZone[i] != room.id + 1 && roomZone[i] != 9999) {
						break;
					}
				}
			}
		}
		return found;
	}

	private static boolean clear(Room room, int px, int pz, int dir, int step) {
		int dx = DIRS[dir][0], dz = DIRS[dir][1];
		for (int side = -2; side <= 2; side++) {
			if (room.contains(px + dx * step + (dx != 0 ? 0 : side), pz + dz * step + (dx != 0 ? side : 0))) {
				return false;
			}
		}
		return true;
	}

	/** Os quatro blocos ao lado de uma célula do caminho encostam na sala? */
	private static boolean brushes(Room room, int x, int z, int dir) {
		for (int k : new int[] {-2, -1, 1, 2}) {
			int sx = DIRS[dir][0] != 0 ? 0 : k, sz = DIRS[dir][0] != 0 ? k : 0;
			if (room.contains(x + sx - room.x, z + sz - room.z)) {
				return true;
			}
		}
		return false;
	}

	/** Passagem reta entre salas vizinhas. */
	private Path directPath(Room a, Room b) {
		for (int dir = 0; dir < 4; dir++) {
			int dx = DIRS[dir][0], dz = DIRS[dir][1];
			int aligned = dx != 0 ? b.z - a.z : b.x - a.x;
			for (int offset : new int[] {0, -3, 3, -5, 5, -7, 7, aligned}) {
				int wide = dx != 0 ? a.rz : a.rx;
				if (Math.abs(offset) > wide - 2) {
					continue;
				}
				int px = dx != 0 ? 0 : offset, pz = dx != 0 ? offset : 0;
				int step = 1;
				while (a.contains(px + dx * step, pz + dz * step)) {
					step++;
				}
				List<int[]> cells = new ArrayList<>();
				boolean reached = false;
				for (int s = step; s < step + 15 && !reached; s++) {
					int x = a.x + px + dx * s, z = a.z + pz + dz * s;
					reached = b.contains(x - b.x, z - b.z);
					if (!reached) {
						cells.add(new int[] {x, a.y, z, dir});
					}
				}
				int rise = b.y - a.y, count = cells.size();
				if (!reached || count < 3 || Math.abs(rise) > count - 4) {
					continue;
				}
				int gateA = 0, gateB = count - 1;
				while (gateA < count - 1 && brushes(a, cells.get(gateA)[0], cells.get(gateA)[2], dir)) {
					gateA++;
				}
				while (gateB > 0 && brushes(b, cells.get(gateB)[0], cells.get(gateB)[2], dir)) {
					gateB--;
				}
				if (gateA >= gateB || Math.abs(rise) > gateB - gateA - 1 || cells.stream().anyMatch(cell -> obstructed(a, b, cell[0], cell[2]))) {
					continue;
				}
				int y = a.y;
				for (int i = gateA + 1; i < count; i++) {
					if (y != b.y && i < gateB + 1) {
						y += Num.sign(rise);
					}
					cells.get(i)[1] = y;
				}
				if (y == b.y) {
					return new Path(cells.toArray(int[][]::new), gateA, gateB);
				}
			}
		}
		return null;
	}

	private boolean obstructed(Room a, Room b, int x, int z) {
		int low = Math.min(a.y, b.y), high = Math.max(a.y, b.y);
		for (int y = low; y <= high; y++) {
			if (corridorZone[at(x, y, z)] != 0) {
				return true;
			}
		}
		return plan.rooms.stream().anyMatch(r -> r != a && r != b && low - 2 <= r.y + r.h && high + 5 >= r.y - 2 && r.contains(x - r.x, z - r.z, 3));
	}

	/** Fila de prioridade igual à do protótipo: o empate depende da ordem de entrada. */
	private static final class Heap {
		private double[] keys = new double[1024];
		private int[] values = new int[1024];
		private int size;

		void push(double key, int value) {
			if (size == keys.length) {
				keys = Arrays.copyOf(keys, size * 2);
				values = Arrays.copyOf(values, size * 2);
			}
			int i = size++;
			while (i > 0) {
				int parent = i - 1 >> 1;
				if (keys[parent] <= key) {
					break;
				}
				keys[i] = keys[parent];
				values[i] = values[parent];
				i = parent;
			}
			keys[i] = key;
			values[i] = value;
		}

		int pop() {
			int top = values[0];
			double key = keys[--size];
			int value = values[size];
			int i = 0;
			for (;;) {
				int child = 2 * i + 1;
				if (child >= size) {
					break;
				}
				if (child + 1 < size && keys[child + 1] < keys[child]) {
					child++;
				}
				if (keys[child] >= key) {
					break;
				}
				keys[i] = keys[child];
				values[i] = values[child];
				i = child;
			}
			keys[i] = key;
			values[i] = value;
			return top;
		}
	}

	private static double estimate(int[][] targets, int x, int y, int z) {
		int best = Integer.MAX_VALUE;
		for (int[] t : targets) {
			best = Math.min(best, Math.max(Math.abs(t[0] - x) + Math.abs(t[2] - z), Math.abs(t[1] - y)));
		}
		return best * 1.25;
	}

	/** Menor caminho entre duas salas, desviando de tudo o que já existe. */
	private Path route(Room a, Room b, double winding) {
		List<Port> starts = ports(a), goals = ports(b);
		if (starts.isEmpty() || goals.isEmpty()) {
			return null;
		}
		if (cost == null) {
			cost = new float[block.length];
			from = new int[block.length];
			move = new byte[block.length];
			stamp = new int[block.length];
		}
		tick++;
		Heap heap = new Heap();
		Map<Integer, Port> goalAt = new LinkedHashMap<>();
		for (Port port : goals) {
			goalAt.put(at(port.end()[0], port.end()[1], port.end()[2]), port);
		}
		int[][] targets = goalAt.keySet().stream().map(i -> new int[] {i % nx, i / layer, i % layer / nx}).toArray(int[][]::new);
		Map<Integer, Port> startAt = new LinkedHashMap<>();
		for (Port port : starts) {
			int[] end = port.end();
			int i = at(end[0], end[1], end[2]);
			cost[i] = port.cells.length;
			stamp[i] = tick;
			from[i] = -1;
			move[i] = (byte) end[3];
			startAt.put(i, port);
			heap.push(cost[i] + estimate(targets, end[0], end[1], end[2]), i);
		}
		int expanded = 0;
		while (heap.size > 0 && expanded < 120000) {
			int i = heap.pop();
			if ((move[i] & 128) != 0) {
				continue;
			}
			int x = i % nx, y = i / layer, z = i % layer / nx;
			int dir = move[i] & 3;
			boolean slope = (move[i] & 4) != 0;
			Port goal = goalAt.get(i);
			if (goal != null) {
				return trace(i, goal, startAt);
			}
			move[i] |= (byte) 128;
			expanded++;
			for (int d = 0; d < 4; d++) {
				if (d == (dir + 2) % 4 || d != dir && slope) {
					continue;
				}
				int x2 = x + DIRS[d][0], z2 = z + DIRS[d][1];
				if (x2 < 4 || z2 < 4 || x2 > nx - 5 || z2 > nz - 5) {
					continue;
				}
				for (int dy = -1; dy <= 1; dy++) {
					int y2 = y + dy;
					if (dy != 0 && d != dir || y2 < 5 || y2 > ny - 9) {
						continue;
					}
					int j = at(x2, y2, z2);
					if (roomZone[j] != 0 || corridorZone[j] != 0 || stamp[j] == tick && (move[j] & 128) != 0) {
						continue;
					}
					Port arrival = goalAt.get(j);
					if (arrival != null && (d == arrival.dir || dy != 0 && d != (arrival.dir + 2) % 4)) {
						continue;
					}
					double noise = 0;
					if (winding > 0) {
						double wave = Noise.at(x2 * 0.22, y2 * 0.2, z2 * 0.22, seed + 5);
						noise = wave * wave * winding;
					}
					double next = (double) cost[i] + 1 + (d != dir ? 1.6 : 0) + (dy != 0 ? 0.5 : 0) + noise;
					if (stamp[j] == tick && cost[j] <= next || touchesTrail(i, x2, y2, z2)) {
						continue;
					}
					stamp[j] = tick;
					cost[j] = (float) next;
					from[j] = i;
					move[j] = (byte) (d | (dy != 0 ? 4 : 0));
					heap.push(next + estimate(targets, x2, y2, z2), j);
				}
			}
		}
		return null;
	}

	private Path trace(int end, Port goal, Map<Integer, Port> startAt) {
		List<int[]> middle = new ArrayList<>();
		int node = end;
		for (;;) {
			middle.add(new int[] {node % nx, node / layer, node % layer / nx, move[node] & 3});
			if (from[node] == -1) {
				break;
			}
			node = from[node];
		}
		Port start = startAt.get(node);
		List<int[]> cells = new ArrayList<>(Arrays.asList(start.cells).subList(0, start.cells.length - 1));
		cells.addAll(middle.reversed());
		for (int k = goal.cells.length - 2; k >= 0; k--) {
			int[] c = goal.cells[k];
			cells.add(new int[] {c[0], c[1], c[2], (goal.dir + 2) % 4});
		}
		int[][] all = cells.toArray(int[][]::new);
		return crossesItself(all) ? null : new Path(all, start.gate, all.length - 1 - goal.gate);
	}

	/** O próximo passo encostaria no próprio corredor? Evita curvas em U apertadas. */
	private boolean touchesTrail(int i, int x, int y, int z) {
		int node = i;
		for (int back = 1; back < 34 && node != -1; back++, node = from[node]) {
			if (back >= 6 && Math.abs(node % nx - x) <= 2 && Math.abs(node % layer / nx - z) <= 2 && Math.abs(node / layer - y) < 7) {
				return true;
			}
		}
		return false;
	}

	private static boolean crossesItself(int[][] cells) {
		for (int i = 0; i < cells.length; i++) {
			for (int j = i + 6; j < cells.length; j++) {
				int[] p = cells[i], q = cells[j];
				if (Math.max(Math.abs(p[0] - q[0]), Math.abs(p[2] - q[2])) <= 2 && Math.abs(p[1] - q[1]) < 7) {
					return true;
				}
			}
		}
		return false;
	}

	private void carveCorridor(int[][] cells, int code) {
		List<int[]> stairs = new ArrayList<>();
		Mix bridge = theme.bridge != null ? theme.bridge : theme.floor;
		for (int k = 0; k < cells.length; k++) {
			int[] cell = cells[k], next = k + 1 < cells.length ? cells[k + 1] : null, previous = k > 0 ? cells[k - 1] : null;
			int x = cell[0], y = cell[1], z = cell[2], dir = cell[3];
			boolean turning = next != null && next[3] != dir || previous != null && previous[3] != dir;
			boolean slope = next != null && next[1] != y || previous != null && previous[1] != y;
			int height = CORRIDOR_HEIGHT + (slope ? 1 : 0);
			for (int s = -1; s <= 1; s++) {
				for (int t = turning ? -1 : 0; t <= (turning ? 1 : 0); t++) {
					int sx = turning ? s : DIRS[dir][1] != 0 ? s : 0, sz = turning ? t : DIRS[dir][0] != 0 ? s : 0;
					for (int h = 0; h < height; h++) {
						int i = at(x + sx, y + h, z + sz);
						if (area[i] > 0 && area[i] < VOID_AREA || h == 0 && area[i] == code && block[i] > Palette.AIR) {
							continue;
						}
						block[i] = Palette.AIR;
						area[i] = (short) code;
					}
					int f = at(x + sx, y - 1, z + sz);
					if (area[f] == VOID_AREA || sky.equals("open") && block[f] == Palette.VOID) {
						block[f] = (char) pick(bridge, x + sx, y, z + sz);
						area[f] = VOID_AREA + 1;
					}
				}
			}
			if (next != null && next[1] > y) {
				stairs.add(new int[] {next[0], next[1], next[2], next[3]});
			}
			if (next != null && next[1] < y) {
				stairs.add(new int[] {x, y, z, (next[3] + 2) % 4});
			}
		}
		for (int[] step : stairs) {
			boolean alongX = DIRS[step[3]][0] != 0;
			for (int s = -1; s <= 1; s++) {
				set(step[0] + (alongX ? 0 : s), step[1] - 1, step[2] + (alongX ? s : 0), theme.stairs, step[3]);
			}
		}
		for (int[] cell : cells) {
			for (int dz = -3; dz <= 3; dz++) {
				for (int dx = -3; dx <= 3; dx++) {
					for (int dy = -6; dy <= 6; dy++) {
						if (has(cell[0] + dx, cell[1] + dy, cell[2] + dz)) {
							corridorZone[at(cell[0] + dx, cell[1] + dy, cell[2] + dz)] = 1;
						}
					}
				}
			}
		}
	}

	static int[][] gateCells(int[] cell) {
		boolean alongX = DIRS[cell[3]][0] != 0;
		int[][] cells = new int[3 * CORRIDOR_HEIGHT][];
		int i = 0;
		for (int s = -1; s <= 1; s++) {
			for (int h = 0; h < CORRIDOR_HEIGHT; h++) {
				cells[i++] = new int[] {cell[0] + (alongX ? 0 : s), cell[1] + h, cell[2] + (alongX ? s : 0)};
			}
		}
		return cells;
	}

	private boolean connect(Link link, int index) {
		Room a = plan.rooms.get(link.a), b = plan.rooms.get(link.b);
		if (!link.portal) {
			Path path = directPath(a, b);
			if (path == null) {
				path = route(a, b, plan.winding);
			}
			if (path == null && plan.winding > 0) {
				path = route(a, b, 0);
			}
			if (path == null) {
				return false;
			}
			carveCorridor(path.cells, -(index + 1));
			link.path = path.cells;
			int[] first = path.cells[path.gateA], second = path.cells[path.gateB];
			link.gates = List.of(new Link.Gate(link.a, gateCells(first), first[3]), new Link.Gate(link.b, gateCells(second), second[3]));
		}
		link.index = index;
		a.links.add(index);
		b.links.add(index);
		return true;
	}

	/** Um fosso em volta do meio da sala, coberto pelo mesmo piso solto das pontes. */
	void digPit(Room room) {
		room.pit = new int[] {4, Num.round(room.rx * 0.62)};
		room.eachColumn(0, (dx, dz) -> {
			int far = Num.round(Num.hypot(dx, dz));
			if (far < room.pit[0] || far > room.pit[1]) {
				return;
			}
			int x = room.x + dx, z = room.z + dz;
			for (int y = room.y - 5; y < room.y; y++) {
				if (block[at(x, y, z)] != Palette.VOID) {
					return;
				}
			}
			for (int y = room.y - 5; y < room.y - 1; y++) {
				block[at(x, y, z)] = Palette.AIR;
				area[at(x, y, z)] = VOID_AREA;
			}
			// Algumas tábuas já caíram: por elas se vê o fundo.
			boolean gone = Noise.cell(x, 1, z, seed) < 0.1;
			int i = at(x, room.y - 1, z);
			block[i] = (char) (gone ? Palette.AIR : pick(theme.bridge, x, room.y - 1, z));
			area[i] = (short) (gone ? VOID_AREA : VOID_AREA + 1);
		});
	}

	/** Sala escondida atrás de uma parede rachada. */
	void addSecret(Rng rng) {
		for (Room room : rng.shuffle(plan.rooms)) {
			if (room.size == 'B' || room.secret) {
				continue;
			}
			for (Port port : rng.shuffle(ports(room))) {
				int dx = DIRS[port.dir][0], dz = DIRS[port.dir][1];
				int[] door = port.cells[port.gate];
				int cx = door[0] + dx * 5, cz = door[2] + dz * 5;
				if (!freeForSecret(room, cx, cz)) {
					continue;
				}
				Room secret = new Room();
				secret.x = cx;
				secret.y = room.y;
				secret.z = cz;
				secret.rx = 3;
				secret.rz = 3;
				secret.h = 4;
				secret.size = 'S';
				secret.tag = "segredo";
				secret.secret = true;
				plan.rooms.add(secret);
				int id = plan.rooms.size() - 1;
				carveRoom(secret, id);
				List<int[]> cells = new ArrayList<>();
				for (int k = 0; k <= 12; k++) {
					int x = port.cells[0][0] + dx * k, z = port.cells[0][2] + dz * k;
					if (secret.contains(x - cx, z - cz)) {
						break;
					}
					cells.add(new int[] {x, room.y, z, port.dir});
				}
				Link link = new Link(room.id, id);
				link.required = false;
				link.secret = true;
				plan.links.add(link);
				link.index = plan.links.size() - 1;
				link.path = cells.toArray(int[][]::new);
				carveCorridor(link.path, -(link.index + 1));
				link.gates = List.of(new Link.Gate(room.id, gateCells(cells.get(Math.min(port.gate, cells.size() - 1))), port.dir));
				room.links.add(link.index);
				secret.links.add(link.index);
				return;
			}
		}
	}

	private boolean freeForSecret(Room room, int cx, int cz) {
		if (cx <= 8 || cz <= 8 || cx >= nx - 9 || cz >= nz - 9) {
			return false;
		}
		for (int z = -5; z <= 5; z++) {
			for (int x = -5; x <= 5; x++) {
				for (int y = -1; y <= 5; y++) {
					int i = at(cx + x, room.y + y, cz + z);
					if (corridorZone[i] != 0 || block[i] != Palette.VOID && area[i] != room.id + 1 || roomZone[i] != 0 && roomZone[i] != room.id + 1) {
						return false;
					}
				}
			}
		}
		return true;
	}

	/** Corredores sem saída, para as formas que querem confundir. */
	void addDeadEnds(int count, Rng rng) {
		List<Link> paths = plan.links.stream().filter(l -> l.path != null && l.path.length > 14).toList();
		for (int k = 0; k < count && !paths.isEmpty(); k++) {
			Link link = rng.pick(paths);
			int[] cell = link.path[rng.range(6, link.path.length - 7)];
			boolean bent = Arrays.stream(link.path).anyMatch(c -> Math.abs(c[0] - cell[0]) + Math.abs(c[2] - cell[2]) < 4 && (c[1] != cell[1] || c[3] != cell[3]));
			if (bent) {
				continue;
			}
			int d = (cell[3] + (rng.chance(0.5) ? 1 : 3)) % 4;
			int x = cell[0], y = cell[1], z = cell[2];
			List<int[]> cells = new ArrayList<>();
			for (int s = 1; s <= 3; s++) {
				cells.add(new int[] {x + DIRS[d][0] * s, y, z + DIRS[d][1] * s, d});
			}
			x += DIRS[d][0] * 3;
			z += DIRS[d][1] * 3;
			int length = rng.range(6, 16);
			for (int s = 0; s < length; s++) {
				if (s > 3 && rng.chance(0.22)) {
					d = (d + (rng.chance(0.5) ? 1 : 3)) % 4;
				}
				int nextX = x + DIRS[d][0], nextZ = z + DIRS[d][1];
				if (nextX <= 5 || nextZ <= 5 || nextX >= nx - 6 || nextZ >= nz - 6 || roomZone[at(nextX, y, nextZ)] != 0 || corridorZone[at(nextX, y, nextZ)] != 0) {
					break;
				}
				x = nextX;
				z = nextZ;
				cells.add(new int[] {x, y, z, d});
			}
			int[][] all = cells.toArray(int[][]::new);
			if (all.length >= 7 && !crossesItself(all)) {
				carveCorridor(Arrays.copyOfRange(all, 1, all.length), -(link.index + 1));
			}
		}
	}

	/** Fecha tudo o que foi aberto: piso, parede e teto em volta do ar. */
	void buildShell() {
		boolean open = sky.equals("open"), roofless = sky.equals("roofless");
		byte[] kind = new byte[block.length];
		int[] shell = new int[1 << 16];
		int count = 0;
		for (int i = 0; i < block.length; i++) {
			if (block[i] != Palette.AIR) {
				continue;
			}
			int x = i % nx, z = i % layer / nx, y = i / layer;
			if (x < 1 || z < 1 || y < 1 || x > nx - 2 || z > nz - 2 || y > ny - 2) {
				continue;
			}
			for (int dy = -1; dy <= (open ? -1 : roofless ? 0 : 1); dy++) {
				for (int dz = open ? 0 : -1; dz <= (open ? 0 : 1); dz++) {
					for (int dx = open ? 0 : -1; dx <= (open ? 0 : 1); dx++) {
						int j = i + dx + dz * nx + dy * layer;
						if (block[j] != Palette.VOID) {
							continue;
						}
						byte value = (byte) (dx != 0 || dz != 0 || dy == 0 ? 2 : dy < 0 ? 1 : 3);
						if (kind[j] == 0) {
							if (count == shell.length) {
								shell = Arrays.copyOf(shell, count * 2);
							}
							shell[count++] = j;
						}
						if (kind[j] == 0 || value < kind[j]) {
							kind[j] = value;
						}
					}
				}
			}
		}
		for (int k = 0; k < count; k++) {
			int i = shell[k];
			Mix material;
			if (kind[i] == 1) {
				material = area[i + layer] < 0 && theme.path != null ? theme.path : theme.floor;
			} else if (kind[i] == 3) {
				material = theme.ceil != null ? theme.ceil : theme.wall;
			} else {
				material = theme.base != null && (i < layer || kind[i - layer] != 2) ? theme.base : theme.wall;
			}
			block[i] = (char) pick(material, i % nx, i / layer, i % layer / nx);
		}
		if (open) {
			buildIslands();
		}
	}

	/** Corpo de rocha sob cada plataforma a céu aberto. */
	private void buildIslands() {
		for (Room room : plan.rooms) {
			room.eachColumn(1, (dx, dz) -> {
				double edge = Num.hypot((double) dx / (room.rx + 1), (double) dz / (room.rz + 1));
				double rough = Noise.at((room.x + dx) * 0.25, 0, (room.z + dz) * 0.25, seed + 3);
				int depth = Math.max(1, Num.round((1 - edge * edge) * (room.rx * theme.islandDepth) * (0.6 + rough * 0.8)));
				for (int k = 1; k <= depth; k++) {
					int x = room.x + dx, y = room.y - k, z = room.z + dz;
					if (has(x, y, z) && get(x, y, z) == Palette.VOID) {
						set(x, y, z, pick(k == 1 ? theme.floor : theme.wall, x, y, z));
					}
				}
			});
		}
	}

	/** Solta o que só serve para escavar. */
	void freeHelpers() {
		roomZone = null;
		corridorZone = null;
		cost = null;
		from = null;
		move = null;
		stamp = null;
	}

	/** Monta salas e corredores. Devolve a ligação obrigatória que não coube, ou nada quando deu certo. */
	Link carve() {
		for (int id = 0; id < plan.rooms.size(); id++) {
			carveRoom(plan.rooms.get(id), id);
		}
		List<Link> order = Num.sorted(plan.links, (p, q) -> {
			int need = (q.required ? 1 : 0) - (p.required ? 1 : 0);
			return need != 0 ? need : plan.distance(p.a, p.b) - plan.distance(q.a, q.b);
		});
		List<Link> kept = new ArrayList<>();
		for (Link link : order) {
			if (connect(link, kept.size())) {
				kept.add(link);
			} else if (link.required) {
				return link;
			}
		}
		plan.links = kept;
		plan.hollows.forEach(this::carveHollow);
		for (Link link : kept) {
			if (link.path != null) {
				carveCorridor(link.path, -(link.index + 1));
			}
		}
		return null;
	}
}
