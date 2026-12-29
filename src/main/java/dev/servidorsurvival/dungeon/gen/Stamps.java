package dev.servidorsurvival.dungeon.gen;

import static dev.servidorsurvival.dungeon.gen.Num.DIRS;
import static dev.servidorsurvival.dungeon.gen.Num.floor;
import static dev.servidorsurvival.dungeon.gen.Num.round;

import dev.servidorsurvival.dungeon.gen.DungeonType.Decor;
import dev.servidorsurvival.dungeon.gen.DungeonType.Theme;
import java.util.List;
import java.util.stream.Stream;

/** Enfeites das salas. */
final class Stamps {
	private Stamps() {
	}

	static void stamp(Stage s, Theme theme, Decor decor) {
		switch (decor.id()) {
			case "pillars" -> pillars(s, theme);
			case "brokenPillars" -> brokenPillars(s, theme);
			case "tombs" -> tombs(s, theme, decor.blocks());
			case "webs" -> webs(s);
			case "skulls" -> skulls(s, theme);
			case "plants" -> plants(s, decor.blocks());
			case "carpetPatch" -> carpetPatch(s, decor.block());
			case "hanging" -> hanging(s, decor.block());
			case "roots" -> roots(s, theme);
			case "logs" -> logs(s, theme);
			case "mushroomGiant" -> mushroomGiant(s);
			case "trees" -> trees(s, decor.blocks().get(0), decor.blocks().get(1));
			case "statues" -> column(s, s.byWall(1), theme.accent, theme.pillar, theme.pillar, "carved_pumpkin");
			case "fountain" -> fountain(s, theme);
			case "hedges" -> hedges(s);
			case "honey" -> honey(s);
			case "hives" -> column(s, s.byWall(1), "stripped_birch_wood", "bee_nest");
			case "shelves" -> shelves(s);
			case "rugs" -> rugs(s, decor.block());
			case "tables" -> tables(s, theme);
			case "pots" -> {
				for (int k = 0; k < 3 && column(s, s.byWall(0), "decorated_pot"); k++) {
				}
			}
			case "barrels" -> barrels(s);
			case "hammocks" -> hammocks(s);
			case "chains" -> chains(s);
			case "iceSpikes" -> iceSpikes(s);
			case "stalagmites" -> stalagmites(s, decor.block());
			case "boulders" -> boulders(s, decor.block());
			case "rubble" -> rubble(s, decor.block());
			case "bones" -> bones(s);
			case "ribs" -> ribs(s);
			case "torii" -> torii(s);
			case "lanternPosts" -> column(s, s.byWall(1), "cherry_fence", "cherry_fence", "lantern");
			case "bells" -> bells(s);
			case "candles" -> {
				for (int k = 0; k < 5; k++) {
					int[] spot = s.byWall(0);
					if (spot != null) {
						s.put(spot[0], 0, spot[1], "candle");
					}
				}
			}
			case "beams" -> beams(s, decor.blocks().get(0), decor.blocks().get(1));
			case "ores" -> ores(s, decor.block());
			case "rails" -> rails(s);
			case "cages" -> cages(s);
			case "banners" -> banners(s, decor.block());
			case "dummies" -> column(s, s.anywhere(1), "oak_fence", "hay_block", "carved_pumpkin");
			case "bambooClump" -> bamboo(s);
			case "huts" -> huts(s);
			case "cauldrons" -> column(s, s.anywhere(1), "cauldron");
			case "corals" -> corals(s);
			case "sponges" -> column(s, s.byWall(1), "wet_sponge");
			case "pools" -> pools(s, theme, decor.block());
			case "pipes" -> pipes(s);
			case "gears" -> gears(s);
			case "sporePods" -> column(s, s.anywhere(1), "shroomlight");
			case "sculkPatches" -> sculkPatches(s);
			case "brazier" -> column(s, s.byWall(1), theme.accent, "fire");
			case "soulFire" -> soulFire(s);
			case "goldPiles" -> goldPiles(s);
			case "forge" -> {
				if (column(s, s.byWall(1), "blast_furnace", theme.accent)) {
					column(s, s.anywhere(1), "anvil");
				}
			}
			case "crystals" -> crystals(s, decor.block());
			case "chorus" -> chorus(s);
			default -> throw new IllegalArgumentException("Enfeite desconhecido: " + decor.id());
		}
	}

	/** Empilha blocos num lugar livre. Devolve falso quando não havia lugar. */
	private static boolean column(Stage s, int[] spot, String... blocks) {
		if (spot == null) {
			return false;
		}
		for (int y = 0; y < blocks.length; y++) {
			s.put(spot[0], y, spot[1], blocks[y]);
		}
		s.take(spot);
		return true;
	}

	private static void pillars(Stage s, Theme theme) {
		int rx = s.room.rx;
		int px = Math.max(3, round(rx * 0.55)), pz = Math.max(3, round(s.room.rz * 0.55));
		int[][] spots = {{px, pz}, {-px, pz}, {px, -pz}, {-px, -pz}, {px, 0}, {-px, 0}};
		for (int k = 0; k < (rx >= 9 ? 6 : 4); k++) {
			int dx = spots[k][0], dz = spots[k][1];
			if (!s.free(dx, dz, 1)) {
				continue;
			}
			int top = Math.min(s.top(dx, dz), 14);
			for (int y = 0; y < top; y++) {
				s.put(dx, y, dz, y == 0 || y == top - 1 ? theme.accent : theme.pillar);
			}
			s.take(dx, dz);
		}
	}

	private static void brokenPillars(Stage s, Theme theme) {
		for (int k = 0; k < 3; k++) {
			int[] spot = s.inMiddle(1);
			if (spot == null) {
				return;
			}
			int height = s.rng.range(1, 3);
			for (int y = 0; y < height; y++) {
				s.put(spot[0], y, spot[1], theme.pillar);
			}
			s.take(spot);
		}
	}

	private static void tombs(Stage s, Theme theme, List<String> lid) {
		for (int k = 0; k < s.rng.range(2, 5); k++) {
			int[] spot = s.anywhere(2);
			if (spot == null) {
				return;
			}
			int dx = spot[0], dz = spot[1];
			s.put(dx, 0, dz, theme.accent);
			s.put(dx, 0, dz + 1, theme.accent);
			if (!lid.isEmpty() && k == 0) {
				s.put(dx, 1, dz, lid.getFirst());
			} else {
				s.put(dx, 1, dz, s.rng.chance(0.4) ? "candle" : theme.stairs, 1);
			}
			s.take(dx, dz);
			s.take(dx, dz + 1);
		}
	}

	private static void webs(Stage s) {
		for (int[] c : s.rng.shuffle(s.edges).stream().limit(5).toList()) {
			int top = s.top(c) - 1;
			if (top > 2 && s.hasCeiling(c[0], c[1])) {
				s.put(c[0], top, c[1], "cobweb");
			}
		}
	}

	private static void skulls(Stage s, Theme theme) {
		for (int k = 0; k < 2 && column(s, s.byWall(1), theme.pillar, "skeleton_skull"); k++) {
		}
	}

	private static void plants(Stage s, List<String> list) {
		for (int[] c : s.columns) {
			int dx = c[0], dz = c[1];
			double patch = Noise.at((s.room.x + dx) * 0.3, 3, (s.room.z + dz) * 0.3, s.grid.seed + 11);
			if (patch < 0.52 || !s.rng.chance(0.34) || !s.air(dx, 0, dz) || s.loose(dx, dz) || s.state(dx, dz) == Stage.TAKEN || !s.firm(dx, dz)) {
				continue;
			}
			s.put(dx, 0, dz, list.get(floor(patch * 97) % list.size()));
		}
	}

	private static void carpetPatch(Stage s, String id) {
		for (int[] c : s.columns) {
			double patch = Noise.at((s.room.x + c[0]) * 0.22, 7, (s.room.z + c[1]) * 0.22, s.grid.seed + 23);
			if (patch > 0.55 && s.air(c[0], 0, c[1]) && s.state(c[0], c[1]) != Stage.TAKEN && s.firm(c[0], c[1])) {
				s.put(c[0], 0, c[1], id);
			}
		}
	}

	private static void hanging(Stage s, String id) {
		for (int[] c : s.columns) {
			if (!s.rng.chance(0.13)) {
				continue;
			}
			int top = s.top(c);
			if (top < 5 || !s.hasCeiling(c[0], c[1])) {
				continue;
			}
			int length = s.rng.range(1, Math.min(4, top - 3));
			for (int k = 1; k <= length; k++) {
				s.put(c[0], top - k, c[1], id, 1);
			}
		}
	}

	private static void roots(Stage s, Theme theme) {
		for (int k = 0; k < 3; k++) {
			int[] spot = s.byWall(1);
			if (spot == null) {
				return;
			}
			int dx = spot[0], dz = spot[1], dir = (s.wall(dx, dz) + 2) % 4;
			int top = Math.min(s.top(dx, dz), 5);
			for (int y = 0; y < top; y++) {
				s.put(dx, y, dz, theme.pillar);
			}
			s.take(dx, dz);
			dx += DIRS[dir][0];
			dz += DIRS[dir][1];
			if (s.free(dx, dz)) {
				s.put(dx, 0, dz, theme.pillar);
				s.take(dx, dz);
			}
		}
	}

	private static void logs(Stage s, Theme theme) {
		int[] spot = s.anywhere(2);
		if (spot == null) {
			return;
		}
		boolean along = s.rng.chance(0.5);
		for (int k = -1; k <= 1; k++) {
			int dx = spot[0] + (along ? k : 0), dz = spot[1] + (along ? 0 : k);
			s.put(dx, 0, dz, theme.pillar, along ? 1 : 2);
			s.take(dx, dz);
		}
	}

	private static void mushroomGiant(Stage s) {
		int[] spot = s.anywhere(2);
		if (spot == null) {
			return;
		}
		int dx = spot[0], dz = spot[1], top = s.top(spot);
		if (top < 5) {
			return;
		}
		int height = Math.min(top - 2, s.rng.range(3, 6));
		String cap = s.rng.chance(0.5) ? "red_mushroom_block" : "brown_mushroom_block";
		for (int y = 0; y < height; y++) {
			s.put(dx, y, dz, "mushroom_stem");
		}
		for (int z = -2; z <= 2; z++) {
			for (int x = -2; x <= 2; x++) {
				if (Math.abs(x) + Math.abs(z) < 4) {
					s.put(dx + x, height, dz + z, cap);
				}
			}
		}
		s.take(dx, dz);
	}

	private static void trees(Stage s, String log, String leaves) {
		int count = s.room.size == 'S' ? 1 : 2;
		for (int k = 0; k < count; k++) {
			int[] spot = s.anywhere(2);
			if (spot == null) {
				return;
			}
			int dx = spot[0], dz = spot[1];
			int height = Math.min(s.top(spot) - 2, s.rng.range(4, 7));
			if (height < 3) {
				return;
			}
			for (int y = 0; y < height; y++) {
				s.put(dx, y, dz, log);
			}
			for (int y = height - 2; y <= height + 1; y++) {
				int r = y >= height ? 1 : 2;
				for (int z = -r; z <= r; z++) {
					for (int x = -r; x <= r; x++) {
						if (y >= 3 && (Math.abs(x) + Math.abs(z) < r * 2 || s.rng.chance(0.4))) {
							s.put(dx + x, y, dz + z, leaves);
						}
					}
				}
			}
			s.take(dx, dz);
		}
	}

	private static void fountain(Stage s, Theme theme) {
		int[] spot = s.inMiddle(2);
		if (spot == null) {
			return;
		}
		int dx = spot[0], dz = spot[1];
		for (int z = -1; z <= 1; z++) {
			for (int x = -1; x <= 1; x++) {
				if (x != 0 || z != 0) {
					s.put(dx + x, 0, dz + z, theme.stairs, x != 0 ? x > 0 ? 2 : 0 : z > 0 ? 3 : 1);
				}
				s.take(dx + x, dz + z);
			}
		}
		s.put(dx, 0, dz, theme.accent);
		s.put(dx, 1, dz, "water");
	}

	private static void hedges(Stage s) {
		for (int k = 0; k < 2; k++) {
			int[] spot = s.anywhere(2);
			if (spot == null) {
				return;
			}
			boolean along = s.rng.chance(0.5);
			for (int j = -1; j <= 1; j++) {
				int dx = spot[0] + (along ? j : 0), dz = spot[1] + (along ? 0 : j);
				s.put(dx, 0, dz, "azalea_leaves");
				s.put(dx, 1, dz, "flowering_azalea_leaves");
				s.take(dx, dz);
			}
		}
	}

	private static void honey(Stage s) {
		for (int[] c : s.edges) {
			if (!s.rng.chance(0.22)) {
				continue;
			}
			int top = s.top(c);
			if (s.hasCeiling(c[0], c[1])) {
				for (int k = 1; k <= s.rng.range(1, 2); k++) {
					if (top - k > 2) {
						s.put(c[0], top - k, c[1], "honey_block");
					}
				}
			}
		}
	}

	private static void shelves(Stage s) {
		for (int[] c : s.edges) {
			if (s.state(c[0], c[1]) != 0 || !s.rng.chance(0.6)) {
				continue;
			}
			int top = Math.min(3, s.top(c) - 1);
			for (int y = 0; y < top; y++) {
				s.put(c[0], y, c[1], y == 1 && s.rng.chance(0.2) ? "chiseled_bookshelf" : "bookshelf");
			}
			s.take(c);
		}
	}

	private static void rugs(Stage s, String id) {
		int rx = Math.max(2, floor(s.room.rx * 0.45)), rz = Math.max(2, floor(s.room.rz * 0.45));
		for (int z = -rz; z <= rz; z++) {
			for (int x = -rx; x <= rx; x++) {
				if (s.state(x, z) != Stage.TAKEN && s.air(x, 0, z) && s.firm(x, z)) {
					s.put(x, 0, z, id);
				}
			}
		}
	}

	private static void tables(Stage s, Theme theme) {
		int[] spot = s.anywhere(2);
		if (column(s, spot, "crafting_table", "candle")) {
			s.put(spot[0] + 1, 0, spot[1], theme.stairs, 0);
			s.take(spot[0] + 1, spot[1]);
		}
	}

	private static void barrels(Stage s) {
		for (int k = 0; k < 2; k++) {
			int[] spot = s.byWall(1);
			if (spot == null) {
				return;
			}
			int dx = spot[0], dz = spot[1];
			s.put(dx, 0, dz, "barrel");
			if (s.rng.chance(0.6)) {
				s.put(dx, 1, dz, s.rng.pick("barrel", "hay_block", "composter"));
			}
			s.take(dx, dz);
			for (int[] d : DIRS) {
				if (s.free(dx + d[0], dz + d[1]) && s.rng.chance(0.4)) {
					s.put(dx + d[0], 0, dz + d[1], "barrel");
					s.take(dx + d[0], dz + d[1]);
					break;
				}
			}
		}
	}

	private static void hammocks(Stage s) {
		int[] spot = s.anywhere(1);
		if (spot == null || s.top(spot) < 5) {
			return;
		}
		for (int k = -1; k <= 1; k++) {
			s.put(spot[0] + k, 2, spot[1], "white_wool");
		}
	}

	private static void chains(Stage s) {
		for (int k = 0; k < 4; k++) {
			int[] c = s.rng.pick(s.columns);
			int top = s.top(c);
			if (top < 6 || !s.hasCeiling(c[0], c[1])) {
				continue;
			}
			for (int j = 1; j <= s.rng.range(1, top - 4); j++) {
				s.put(c[0], top - j, c[1], "iron_chain");
			}
		}
	}

	private static void iceSpikes(Stage s) {
		for (int k = 0; k < 3; k++) {
			int[] spot = s.anywhere(1);
			if (spot == null) {
				return;
			}
			int height = s.rng.range(2, Math.max(2, Math.min(5, s.top(spot) - 2)));
			for (int y = 0; y < height; y++) {
				s.put(spot[0], y, spot[1], y > height / 2.0 ? "blue_ice" : "packed_ice");
			}
			s.take(spot);
		}
	}

	private static void stalagmites(Stage s, String id) {
		for (int k = 0; k < 4; k++) {
			int[] spot = s.anywhere(1);
			if (spot == null) {
				return;
			}
			int top = s.top(spot);
			boolean full = top < 9 && s.rng.chance(0.2);
			int height = full ? top : s.rng.range(1, 3);
			for (int y = 0; y < height; y++) {
				s.put(spot[0], y, spot[1], id);
			}
			if (!full && s.hasCeiling(spot[0], spot[1])) {
				for (int y = 1; y <= s.rng.range(1, 2); y++) {
					if (top - y > height + 2) {
						s.put(spot[0], top - y, spot[1], id);
					}
				}
			}
			s.take(spot);
		}
	}

	private static void boulders(Stage s, String id) {
		for (int k = 0; k < 2; k++) {
			int[] spot = s.anywhere(2);
			if (spot == null) {
				return;
			}
			int dx = spot[0], dz = spot[1];
			for (int[] c : new int[][] {{dx, dz}, {dx + 1, dz}, {dx, dz + 1}}) {
				s.put(c[0], 0, c[1], id);
			}
			if (s.rng.chance(0.6)) {
				s.put(dx, 1, dz, id);
			}
			s.take(dx, dz);
			s.take(dx + 1, dz);
			s.take(dx, dz + 1);
		}
	}

	private static void rubble(Stage s, String id) {
		for (int[] c : s.edges) {
			if (Noise.at(c[0] * 0.4, 1, c[1] * 0.4, s.grid.seed + s.room.id) > 0.58 && s.free(c[0], c[1])) {
				s.put(c[0], 0, c[1], id);
				if (s.rng.chance(0.3)) {
					s.put(c[0], 1, c[1], id);
				}
				s.take(c);
			}
		}
	}

	private static void bones(Stage s) {
		int[] spot = s.anywhere(1);
		if (spot == null) {
			return;
		}
		int height = Math.min(4, s.top(spot) - 1);
		for (int y = 0; y < height; y++) {
			s.put(spot[0], y, spot[1], "bone_block");
		}
		s.put(spot[0] + 1, height - 1, spot[1], "bone_block");
		s.put(spot[0] + 2, height - 1, spot[1], "bone_block");
		s.take(spot);
	}

	/** Última coluna da sala nesta direção, de dentro para fora. */
	private static int edgeOf(Stage s, int x, int side) {
		int edge = s.room.rz;
		while (edge > 2 && !s.room.contains(x, edge * side)) {
			edge--;
		}
		return edge;
	}

	private static void ribs(Stage s) {
		for (int k = -1; k <= 1; k++) {
			int x = round(k * s.room.rx * 0.5);
			for (int side = 1; side >= -1; side -= 2) {
				int edge = edgeOf(s, x, side);
				if (!s.free(x, edge * side)) {
					continue;
				}
				int top = Math.min(s.top(x, edge * side), 6);
				for (int y = 0; y < top; y++) {
					s.put(x, y, edge * side, "bone_block");
				}
				for (int j = 1; j < edge - 1; j++) {
					int height = s.top(x, (edge - j) * side) - 1;
					if (height > 4 && j < 4) {
						s.put(x, height, (edge - j) * side, "bone_block");
					}
				}
				s.take(x, edge * side);
			}
		}
	}

	private static void torii(Stage s) {
		for (int li : s.room.links.stream().limit(2).toList()) {
			Link link = s.grid.plan.links.get(li);
			if (link.path == null) {
				continue;
			}
			int[] end = link.a == s.room.id ? link.path[0] : link.path[link.path.length - 1];
			int dir = link.a == s.room.id ? (end[3] + 2) % 4 : end[3];
			int ix = DIRS[dir][0], iz = DIRS[dir][1];
			int ox = end[0] - s.room.x + ix * 3, oz = end[2] - s.room.z + iz * 3;
			int sx = ix != 0 ? 0 : 1, sz = ix != 0 ? 1 : 0;
			if (!Stream.of(-3, 3).allMatch(k -> s.room.contains(ox + sx * k, oz + sz * k) && s.top(ox + sx * k, oz + sz * k) > 5)) {
				continue;
			}
			for (int k = -3; k <= 3; k += 6) {
				for (int y = 0; y < 5; y++) {
					s.put(ox + sx * k, y, oz + sz * k, "red_concrete");
				}
				s.take(ox + sx * k, oz + sz * k);
			}
			for (int k = -4; k <= 4; k++) {
				s.put(ox + sx * k, 5, oz + sz * k, "red_concrete");
			}
		}
	}

	private static void bells(Stage s) {
		int[] spot = s.anywhere(1);
		if (spot == null || s.top(spot) < 5) {
			return;
		}
		for (int y = s.top(spot) - 1; y > 3; y--) {
			s.put(spot[0], y, spot[1], "iron_chain");
		}
		s.put(spot[0], 3, spot[1], "bell", 1);
	}

	private static void beams(Stage s, String log, String fence) {
		int rz = s.room.rz;
		for (int k = -1; k <= 1; k++) {
			int x = round(k * s.room.rx * 0.6);
			int height = s.top(x, 0) - 1;
			if (height < 3) {
				continue;
			}
			for (int z = -rz; z <= rz; z++) {
				if (s.room.contains(x, z)) {
					s.put(x, height, z, log, 2);
				}
			}
			for (int side = 1; side >= -1; side -= 2) {
				int edge = edgeOf(s, x, side);
				if (!s.free(x, edge * side)) {
					continue;
				}
				for (int y = 0; y < height; y++) {
					s.put(x, y, edge * side, fence);
				}
				s.take(x, edge * side);
			}
		}
	}

	private static void ores(Stage s, String id) {
		for (int[] c : s.edges) {
			if (!s.rng.chance(0.12)) {
				continue;
			}
			int dir = s.wall(c[0], c[1]);
			int x = s.room.x + c[0] + DIRS[dir][0], z = s.room.z + c[1] + DIRS[dir][1], y = s.room.y + s.rng.range(1, 3);
			if (Palette.opaque(s.grid.get(x, y, z)) && s.grid.areaAt(x, y, z) == 0) {
				s.grid.set(x, y, z, id);
			}
		}
	}

	private static void rails(Stage s) {
		int z = s.rng.range(-1, 1);
		for (int x = -s.room.rx; x <= s.room.rx; x++) {
			if (s.room.contains(x, z)) {
				s.put(x, 0, z, "rail");
			}
		}
	}

	private static void cages(Stage s) {
		int[] spot = s.byWall(2);
		if (spot == null) {
			return;
		}
		int cx = spot[0], cz = spot[1];
		for (int z = -1; z <= 1; z++) {
			for (int x = -1; x <= 1; x++) {
				if (!s.room.contains(cx + x, cz + z) || !s.free(cx + x, cz + z)) {
					continue;
				}
				if (x != 0 || z != 0) {
					for (int y = 0; y < 3; y++) {
						s.put(cx + x, y, cz + z, "iron_bars");
					}
				} else {
					s.put(cx, 0, cz, "skeleton_skull");
				}
				s.put(cx + x, 3, cz + z, "polished_deepslate");
			}
		}
		s.takeSquare(cx, cz, 1);
	}

	private static void banners(Stage s, String id) {
		for (int[] c : s.rng.shuffle(s.edges).stream().limit(4).toList()) {
			int dir = s.wall(c[0], c[1]);
			if (s.top(c) < 5) {
				continue;
			}
			int x = s.room.x + c[0] + DIRS[dir][0], z = s.room.z + c[1] + DIRS[dir][1];
			for (int y = 2; y <= 4; y++) {
				if (Palette.opaque(s.grid.get(x, s.room.y + y, z))) {
					s.grid.set(x, s.room.y + y, z, id);
				}
			}
		}
	}

	private static void bamboo(Stage s) {
		for (int k = 0; k < 5; k++) {
			int[] spot = s.byWall(0);
			if (spot == null) {
				return;
			}
			int top = Math.min(6, s.top(spot) - 1);
			for (int y = 0; y < top; y++) {
				s.put(spot[0], y, spot[1], "bamboo");
			}
			s.take(spot);
		}
	}

	private static void huts(Stage s) {
		int[] spot = s.room.size == 'S' ? null : s.byWall(3, 60);
		if (spot == null) {
			return;
		}
		int cx = spot[0], cz = spot[1];
		for (int z = -2; z <= 2; z++) {
			for (int x = -2; x <= 2; x++) {
				boolean corner = Math.abs(x) == 2 && Math.abs(z) == 2;
				if (corner) {
					for (int y = 0; y < 4; y++) {
						s.put(cx + x, y, cz + z, "spruce_log");
					}
				}
				s.put(cx + x, 4, cz + z, "spruce_planks");
				if (Math.abs(x) < 2 && Math.abs(z) < 2) {
					s.put(cx + x, 5, cz + z, "dark_oak_planks");
				}
				if (corner) {
					s.take(cx + x, cz + z);
				}
			}
		}
	}

	private static void corals(Stage s) {
		for (int k = 0; k < 4; k++) {
			int[] spot = s.anywhere(1);
			if (spot == null) {
				return;
			}
			String kind = s.rng.pick("tube", "brain", "bubble", "fire", "horn");
			int height = s.rng.range(1, 3);
			for (int y = 0; y < height; y++) {
				s.put(spot[0], y, spot[1], kind + "_coral_block");
			}
			s.put(spot[0], height, spot[1], kind + "_coral");
			if (s.free(spot[0] + 1, spot[1])) {
				s.put(spot[0] + 1, 0, spot[1], kind + "_coral_fan");
			}
			s.take(spot);
		}
	}

	private static void pools(Stage s, Theme theme, String liquid) {
		int[] spot = s.anywhere(2, 60);
		if (spot == null) {
			return;
		}
		Grid grid = s.grid;
		for (int z = -1; z <= 1; z++) {
			for (int x = -1; x <= 1; x++) {
				int dx = spot[0] + x, dz = spot[1] + z;
				if (!s.room.contains(dx, dz) || !s.free(dx, dz)) {
					continue;
				}
				int wx = s.room.x + dx, wz = s.room.z + dz, y = s.room.y - 1;
				if (grid.get(wx, y, wz) <= Palette.AIR) {
					continue;
				}
				grid.set(wx, y, wz, liquid);
				if (grid.get(wx, y - 1, wz) == Palette.VOID) {
					grid.set(wx, y - 1, wz, grid.pick(theme.wall, wx, y, wz));
				}
				for (int[] d : DIRS) {
					if (grid.get(wx + d[0], y, wz + d[1]) == Palette.VOID) {
						grid.set(wx + d[0], y, wz + d[1], grid.pick(theme.wall, wx, y, wz));
					}
				}
			}
		}
		s.takeSquare(spot[0], spot[1], 1);
	}

	private static void pipes(Stage s) {
		for (int k = 0; k < 2; k++) {
			int[] spot = s.byWall(0);
			if (spot == null) {
				return;
			}
			int top = s.top(spot);
			for (int y = 0; y < top; y++) {
				s.put(spot[0], y, spot[1], y % 3 == 1 ? "waxed_oxidized_copper" : "lightning_rod");
			}
			s.take(spot);
		}
	}

	private static void gears(Stage s) {
		int[] wall = s.rng.shuffle(s.edges).stream().filter(c -> s.top(c) > 5).findFirst().orElse(null);
		if (wall == null) {
			return;
		}
		int dir = s.wall(wall[0], wall[1]), ix = DIRS[dir][0], iz = DIRS[dir][1];
		for (int a = -2; a <= 2; a++) {
			for (int y = 0; y <= 4; y++) {
				int ring = Math.max(Math.abs(a), Math.abs(y - 2));
				if (ring == 2 && (a + y) % 2 != 0) {
					continue;
				}
				int x = s.room.x + wall[0] + ix + (ix != 0 ? 0 : a), z = s.room.z + wall[1] + iz + (ix != 0 ? a : 0);
				if (Palette.opaque(s.grid.get(x, s.room.y + y, z))) {
					s.grid.set(x, s.room.y + y, z, ring == 0 ? "waxed_copper_bulb" : ring == 1 ? "waxed_cut_copper" : "waxed_copper_block");
				}
			}
		}
	}

	private static void sculkPatches(Stage s) {
		for (int[] c : s.columns) {
			if (Noise.at((s.room.x + c[0]) * 0.2, 5, (s.room.z + c[1]) * 0.2, s.grid.seed + 31) > 0.58) {
				s.floor(c[0], c[1], s.rng.chance(0.05) ? "sculk_catalyst" : "sculk");
			}
		}
	}

	private static void soulFire(Stage s) {
		for (int k = 0; k < 2; k++) {
			int[] spot = s.byWall(1);
			if (spot == null) {
				return;
			}
			s.floor(spot[0], spot[1], "soul_sand");
			s.put(spot[0], 0, spot[1], "soul_fire");
			s.take(spot);
		}
	}

	private static void goldPiles(Stage s) {
		int[] spot = s.byWall(1);
		if (spot == null) {
			return;
		}
		s.put(spot[0], 0, spot[1], "gold_block");
		if (s.rng.chance(0.5)) {
			s.put(spot[0], 1, spot[1], "raw_gold_block");
		}
		s.take(spot);
	}

	private static void crystals(Stage s, String id) {
		for (int k = 0; k < 2; k++) {
			int[] spot = s.anywhere(1);
			if (spot == null) {
				return;
			}
			int height = s.rng.range(1, 3);
			for (int y = 0; y < height; y++) {
				s.put(spot[0], y, spot[1], id);
			}
			if (id.equals("amethyst_block")) {
				s.put(spot[0], height, spot[1], "amethyst_cluster");
			}
			s.take(spot);
		}
	}

	private static void chorus(Stage s) {
		for (int k = 0; k < 2; k++) {
			int[] spot = s.anywhere(1);
			if (spot == null) {
				return;
			}
			int height = Math.min(s.top(spot) - 1, s.rng.range(3, 6));
			for (int y = 0; y < height; y++) {
				s.put(spot[0], y, spot[1], "chorus_plant");
			}
			s.put(spot[0], height, spot[1], "chorus_flower");
			s.put(spot[0] + 1, height - 1, spot[1], "chorus_flower");
			s.take(spot);
		}
	}
}
