package dev.servidorsurvival.dungeon.gen;

import static dev.servidorsurvival.dungeon.gen.Num.DIRS;
import static dev.servidorsurvival.dungeon.gen.Num.PI;
import static dev.servidorsurvival.dungeon.gen.Num.cos;
import static dev.servidorsurvival.dungeon.gen.Num.hypot;
import static dev.servidorsurvival.dungeon.gen.Num.round;
import static dev.servidorsurvival.dungeon.gen.Num.sin;
import static dev.servidorsurvival.dungeon.gen.Num.sorted;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Coloca nas salas os objetos com que se interage. */
final class Props {
	private record Extra(String type, int count) {
	}

	/** O que cada mecânica coloca nas salas de luta. */
	private static final Map<String, Extra> MECHANICS = Map.ofEntries(
			Map.entry("rise", new Extra("lanterna", 1)), Map.entry("sap", new Extra("seiva", 3)), Map.entry("honey", new Extra("fogueira", 1)), Map.entry("gaze", new Extra("coracao", 1)),
			Map.entry("cold", new Extra("fogueira", 2)), Map.entry("brew", new Extra("caldeirao", 1)), Map.entry("alarm", new Extra("alarme", 1)), Map.entry("spores", new Extra("esporo", 3)),
			Map.entry("breath", new Extra("bolhas", 3)), Map.entry("sluice", new Extra("comporta", 1)), Map.entry("waterLevel", new Extra("nivel", 1)), Map.entry("dripleaf", new Extra("folha", 4)),
			Map.entry("geyser", new Extra("geiser", 5)), Map.entry("noise", new Extra("alarme", 1)), Map.entry("greed", new Extra("ouro", 2)), Map.entry("crystals", new Extra("cristal", 1)),
			Map.entry("clock", new Extra("relogio", 1)), Map.entry("pursuit", new Extra("fogueira", 1)), Map.entry("tide", new Extra("nivel", 1)));

	private final Grid grid;
	private final Stage s;
	private final Room room;

	private Props(Grid grid, Stage stage) {
		this.grid = grid;
		this.s = stage;
		this.room = stage.room;
	}

	static void place(Grid grid, Stage stage) {
		new Props(grid, stage).place();
	}

	private void place() {
		boolean last = RoomKind.of(room.kind).last();
		if (last) {
			for (int z = -3; z <= 3; z++) {
				for (int x = -3; x <= 3; x++) {
					s.take(x, z, Stage.KEEP_CLEAR);
				}
			}
		}
		placeKind();
		placePassages();
		if (!RoomKind.fight(room.kind)) {
			return;
		}
		String mechanic = grid.type.mechanic.id();
		Extra extra = MECHANICS.get(mechanic);
		if (extra != null) {
			double more = last ? 2 : room.size == 'S' ? 0 : 0.5;
			for (int k = 0; k < round(extra.count * (1 + more * (extra.count > 1 ? 0.6 : 0.5))); k++) {
				int[] spot = or(PropKind.of(extra.type).floor() ? s.anywhere(1) : s.byWall(1), 0);
				if (spot != null) {
					add(extra.type, spot);
				}
			}
		}
		if (mechanic.equals("watched") && last) {
			for (int k = 0; k < 7; k++) {
				monolith(k / 7.0 * PI * 2 + s.rng.between(-0.2, 0.2), k % 2 == 1 ? 15 : 10);
			}
		}
		if (room.pit != null) {
			for (int[] c : s.columns) {
				if (s.loose(c[0], c[1]) && s.rng.chance(0.4)) {
					s.put(c[0], -5, c[1], "pointed_dripstone");
				}
			}
		}
		if (mechanic.equals("carts")) {
			layTrack();
		}
		if (mechanic.equals("livingWalls")) {
			plantHedges();
		}
	}

	private int[] or(int[] spot, int margin) {
		return spot != null ? spot : s.anywhere(margin);
	}

	private Prop add(String type, int[] spot) {
		PropKind kind = PropKind.of(type);
		if (spot == null) {
			spot = sorted(s.columns.stream().filter(c -> s.state(c[0], c[1]) != Stage.TAKEN && s.air(c[0], 0, c[1])).toList(), (a, b) -> hypot(a[0], a[1]) - hypot(b[0], b[1])).getFirst();
		}
		Prop prop = new Prop();
		prop.id = grid.props.size();
		prop.type = type;
		prop.room = room.id;
		prop.x = room.x + spot[0];
		prop.y = room.y + kind.height();
		prop.z = room.z + spot[1];
		prop.hp = kind.hp();
		prop.maxHp = kind.hp();
		prop.solid = kind.solid();
		grid.props.add(prop);
		s.take(spot);
		if (kind.floor()) {
			for (int z = -1; z <= 1; z++) {
				for (int x = -1; x <= 1; x++) {
					s.take(spot[0] + x, spot[1] + z, Stage.KEEP_CLEAR);
				}
			}
		}
		return prop;
	}

	private int depthBeyond(Link link) {
		return grid.plan.rooms.get(link.other(room.id)).depth;
	}

	/** O ponto mais longe da porta de chegada, para quem entra ter de atravessar a sala. */
	private int[] farSpot(int margin) {
		List<Link> doors = sorted(room.links.stream().map(grid.plan.links::get).filter(l -> l.path != null).toList(), (p, q) -> depthBeyond(p) - depthBeyond(q));
		if (doors.isEmpty()) {
			return s.anywhere(margin);
		}
		Link first = doors.getFirst();
		int[] end = first.a == room.id ? first.path[0] : first.path[first.path.length - 1];
		int[] found = null;
		double best = Double.NEGATIVE_INFINITY;
		for (int[] c : s.columns) {
			if (!s.free(c[0], c[1], margin)) {
				continue;
			}
			double distance = hypot(c[0] - (end[0] - room.x), c[1] - (end[2] - room.z));
			if (distance > best) {
				found = c;
				best = distance;
			}
		}
		return found;
	}

	private static double nearest(List<int[]> spots, int[] spot) {
		double best = Double.POSITIVE_INFINITY;
		for (int[] o : spots) {
			best = Math.min(best, hypot(o[0] - spot[0], o[1] - spot[1]));
		}
		return best;
	}

	private List<int[]> around(int count, double radius) {
		List<int[]> spots = new ArrayList<>();
		double turn = s.rng.between(0, 6);
		for (int k = 0; k < count; k++) {
			double angle = turn + (double) k / count * PI * 2;
			int[] spot = null;
			for (double r = radius; r > 0.2 && spot == null; r -= 0.1) {
				int[] c = {round(cos(angle) * r * room.rx), round(sin(angle) * r * room.rz)};
				if (s.free(c[0], c[1]) && nearest(spots, c) >= 3) {
					spot = c;
				}
			}
			if (spot == null) {
				spot = sorted(s.columns.stream().filter(c -> s.free(c[0], c[1])).toList(), (a, b) -> nearest(spots, b) - nearest(spots, a)).stream().findFirst().orElse(null);
			}
			if (spot != null) {
				spots.add(spot);
				s.take(spot);
			}
		}
		return spots;
	}

	private int[] centreOr(int margin) {
		if (s.free(0, 0)) {
			return new int[] {0, 0};
		}
		return or(s.anywhere(margin), 0);
	}

	private int[] middle() {
		if (s.free(0, 0)) {
			return new int[] {0, 0};
		}
		return or(s.inMiddle(1), 0);
	}

	private void placeKind() {
		switch (room.kind) {
			case "entrada" -> add("portal", or(farSpot(1), 0));
			case "totens" -> around(room.size == 'S' ? 2 : room.size == 'L' ? 4 : 3, 0.6).forEach(spot -> add("totem", spot));
			case "defesa" -> {
				Prop core = add("nucleo", middle());
				core.hp = 100;
				core.maxHp = 100;
			}
			case "almas" -> add("calice", middle());
			case "fenda" -> add("fenda", new int[] {0, 0});
			case "armadilhas" -> placeTraps();
			case "sequencia" -> {
				int order = 0;
				for (int[] spot : around(4, 0.55)) {
					add("sino", spot).order = order++;
				}
			}
			case "tochas" -> placeBraziers();
			case "blocos" -> placeBlocks();
			case "tesouro" -> {
				Prop chest = add("bau", or(farSpot(1), 0)).loot("tesouro");
				chest.mimic = s.rng.chance(0.18);
			}
			case "segredo" -> add("bau", new int[] {0, 0}).loot("segredo");
			case "fonte" -> add("fonte", centreOr(1));
			case "mercador" -> {
				List<int[]> spots = new ArrayList<>();
				for (int x = -3; x <= 3; x += 3) {
					spots.add(s.free(x, 0) ? new int[] {x, 0} : or(s.anywhere(1), 0));
				}
				for (int k = 0; k < 3; k++) {
					add("banca", spots.get(k)).slot = k;
				}
			}
			case "altar" -> add("altar", centreOr(1));
			case "selo" -> add("selo", or(farSpot(1), 0));
			default -> {
			}
		}
	}

	private void placeBraziers() {
		around(room.size == 'S' ? 4 : room.size == 'L' ? 6 : 5, 0.7).forEach(spot -> add("braseiro", spot));
	}

	private void placeTraps() {
		int[] spot = or(farSpot(0), 0);
		add("alavanca", spot);
		boolean along = room.rx >= room.rz;
		int length = along ? room.rx : room.rz;
		int k = 0;
		for (int p = -length + 2; p <= length - 2; p += 3, k++) {
			int from = p;
			int[][] cells = s.columns.stream().filter(c -> (along ? c[0] : c[1]) == from || (along ? c[0] : c[1]) == from + 1)
					.filter(c -> spot == null || Math.abs(c[0] - spot[0]) + Math.abs(c[1] - spot[1]) > 1)
					.map(c -> new int[] {room.x + c[0], room.y, room.z + c[1]}).toArray(int[][]::new);
			grid.traps.add(new Trap(room.id, k % 3 == 2, cells, 64, k * 21 % 64));
		}
	}

	private void placeBlocks() {
		int count = room.size == 'S' ? 1 : 2, made = 0;
		for (int tries = 0; made < count && tries < 300; tries++) {
			int[] c = s.rng.pick(s.columns);
			int dir = s.rng.range(0, 3), length = s.rng.range(3, 5);
			int ix = DIRS[dir][0], iz = DIRS[dir][1];
			boolean free = true;
			for (int j = -1; j <= length && free; j++) {
				free = s.free(c[0] + ix * j, c[1] + iz * j) && s.air(c[0] + ix * j, 0, c[1] + iz * j);
			}
			if (!free) {
				continue;
			}
			Prop block = add("bloco", c);
			block.home = new int[] {room.x + c[0], room.z + c[1]};
			block.solution = new int[] {dir, length};
			add("placa", new int[] {c[0] + ix * length, c[1] + iz * length});
			for (int j = -1; j <= length; j++) {
				s.take(c[0] + ix * j, c[1] + iz * j);
			}
			made++;
		}
		if (made == 0) {
			room.kind = "tochas";
			placeBraziers();
			return;
		}
		int[] spot = or(s.byWall(0), 0);
		if (spot != null) {
			add("alavanca", spot).reset = true;
		}
	}

	private void placePassages() {
		for (int li : room.links) {
			if (!grid.plan.links.get(li).portal) {
				continue;
			}
			int[] spot = or(s.anywhere(1), 0);
			Prop pair = grid.props.stream().filter(p -> p.link == li).findFirst().orElse(null);
			Prop prop = add("passagem", spot);
			prop.link = li;
			if (pair != null) {
				pair.pair = prop.id;
				prop.pair = pair.id;
			}
		}
	}

	/** Pedra larga e alta o bastante para esconder uma pessoa do Olho. */
	private void monolith(double angle, int far) {
		int cx = round(sin(angle) * far), cz = round(cos(angle) * far);
		if (!s.free(cx, cz, 2)) {
			return;
		}
		int height = s.rng.range(8, 11);
		for (int dz = -1; dz <= 1; dz++) {
			for (int dx = -1; dx <= 1; dx++) {
				int top = height - (dx != 0 && dz != 0 ? s.rng.range(1, 3) : 0);
				for (int y = 0; y < top; y++) {
					s.put(cx + dx, y, cz + dz, y == 0 ? Palette.of(grid.theme.accent) : grid.pick(grid.theme.wall, cx + dx, y, cz + dz));
				}
				s.take(cx + dx, cz + dz);
			}
		}
	}

	private void layTrack() {
		boolean along = s.rng.chance(0.5);
		List<int[]> cells = new ArrayList<>();
		int reach = along ? room.rx : room.rz, offset = s.rng.range(-2, 2);
		for (int p = -reach; p <= reach; p++) {
			int dx = along ? p : offset, dz = along ? offset : p;
			if (!room.contains(dx, dz)) {
				continue;
			}
			cells.add(new int[] {room.x + dx, room.y, room.z + dz});
			if (s.state(dx, dz) == 0) {
				s.put(dx, 0, dz, "rail", along ? 0 : 1);
			}
			s.take(dx, dz);
		}
		room.track = new Room.Track(cells.toArray(int[][]::new), along);
	}

	private void plantHedges() {
		room.hedges = new ArrayList<>();
		for (int k = 0; k < 2; k++) {
			boolean along = k == 0;
			List<int[]> cells = new ArrayList<>();
			int at = s.rng.range(-2, 2), reach = Num.floor((along ? room.rx : room.rz) * 0.75);
			for (int p = -reach; p <= reach; p++) {
				int dx = along ? p : at, dz = along ? at : p;
				if (Math.abs(p) > 1 && room.contains(dx, dz) && s.state(dx, dz) == 0) {
					cells.add(new int[] {room.x + dx, room.y, room.z + dz});
					s.take(dx, dz, Stage.KEEP_CLEAR);
				}
			}
			room.hedges.add(cells.toArray(int[][]::new));
		}
	}
}
