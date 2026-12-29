package dev.servidorsurvival.dungeon.gen;

import static dev.servidorsurvival.dungeon.gen.Flora.basalt;
import static dev.servidorsurvival.dungeon.gen.Flora.giant;
import static dev.servidorsurvival.dungeon.gen.Flora.pine;
import static dev.servidorsurvival.dungeon.gen.Flora.rib;
import static dev.servidorsurvival.dungeon.gen.Flora.small;
import static dev.servidorsurvival.dungeon.gen.Flora.spike;
import static dev.servidorsurvival.dungeon.gen.Flora.tint;
import static dev.servidorsurvival.dungeon.gen.Num.cos;
import static dev.servidorsurvival.dungeon.gen.Num.floor;
import static dev.servidorsurvival.dungeon.gen.Num.hypot;
import static dev.servidorsurvival.dungeon.gen.Num.round;
import static dev.servidorsurvival.dungeon.gen.Num.sin;
import static dev.servidorsurvival.dungeon.gen.Shape.ball;
import static dev.servidorsurvival.dungeon.gen.Shape.cracked;
import static dev.servidorsurvival.dungeon.gen.Shape.limb;
import static dev.servidorsurvival.dungeon.gen.Shape.p;
import static dev.servidorsurvival.dungeon.gen.Shape.radii;
import static dev.servidorsurvival.dungeon.gen.Shape.tube;

import dev.servidorsurvival.dungeon.gen.Flora.Wood;

/** O que nasce em cada terra gigante. */
final class VastGrowth {
	private static final double RIM = -2;
	private static final Wood[] WOODS = {new Wood("dark_oak_wood", "dark_oak_leaves"), new Wood("jungle_wood", "mossy_cobblestone", "jungle_leaves", "moss_block"), new Wood("pale_oak_wood", "pale_oak_leaves")};
	private static final String[] LOGS = {"dark_oak_log", "jungle_log", "pale_oak_log"};
	private static final String[] CORAL = {"tube", "brain", "bubble", "fire", "horn"};
	private static final Mix STONES = Mix.of("stone", 3, "andesite", 2);
	private static final Mix RUBBLE = Mix.of("cobblestone", 3, "gravel", 2, "coal_block", 1, "cracked_stone_bricks", 2);
	private static final Mix TURRET = Mix.of("deepslate_bricks", 3, "cracked_deepslate_bricks", 1);
	private static final Mix SUNKEN = Mix.of("prismarine_bricks", 3, "prismarine", 2, "mossy_cobblestone", 1);
	private static final Flora.House[] HOUSES = {
			new Flora.House(Mix.of("spruce_planks", 3, "cobblestone", 3, "coal_block", 1), "stripped_dark_oak_log", "dark_oak_planks", 1),
			new Flora.House(Mix.of("bricks", 4, "cobblestone", 2, "granite", 1), "dark_oak_log", "deepslate_tiles", 2),
			new Flora.House(Mix.of("stone_bricks", 4, "cracked_stone_bricks", 3, "cobbled_deepslate", 2), "deepslate_bricks", "deepslate_tiles", 3)};

	private VastGrowth() {
	}

	private static Shape.Material block(String id) {
		return Shape.Material.of(id);
	}

	private static Shape.Material from(Vast land, Mix mix) {
		return (x, y, z, depth) -> land.pick(mix, x, y, z);
	}

	/** Pedra com manchas: o segundo bloco aparece numa parte das células. */
	private static Shape.Material speckled(String base, String spot, double share, int seed) {
		int a = Palette.of(base), b = Palette.of(spot);
		return (x, y, z, depth) -> Noise.cell(x, y, z, seed) < share ? b : a;
	}

	static void forest(Vast land, Paint paint) {
		land.scatter("gigantes", 14, 5, -8, 1, (x, y, z, rng, k, e) -> {
			giant(paint, x, y, z, rng, WOODS[k % 3], rng.range(26, 40), rng.between(1.9, 3.1), 5, 3, rng.between(6, 8.5));
			return true;
		});
		land.scatter("encosta", 12, 3, 22, 1, (x, y, z, rng, k, e) -> {
			if (e <= 5 || e >= 20) {
				return false;
			}
			giant(paint, x, y, z, rng, WOODS[k % 3], rng.range(15, 24), 1.6, 3, 3, 6);
			return true;
		});
		land.scatter("mudas", 7, 1.5, RIM, 1, (x, y, z, rng, k, e) -> {
			if (rng.chance(0.55)) {
				small(paint, x, y, z, rng, LOGS[k % 3], WOODS[k % 3].leaves());
				return true;
			}
			if (!rng.chance(0.4)) {
				return false;
			}
			paint.fill(ball(x, y, z, rng.between(1, 2.2), 1.3, rng.between(1, 2.2)), "mossy_cobblestone");
			return true;
		});
		land.carpet((k, patch, grain) -> patch <= 0.42 || grain >= 0.42 ? null : switch (k % 3) {
			case 0 -> tint(grain / 0.42, "fern", "short_grass", "fern", "brown_mushroom", "leaf_litter");
			case 1 -> tint(grain / 0.42, "fern", "short_grass", "red_mushroom", "brown_mushroom", "fern");
			default -> tint(grain / 0.42, "closed_eyeblossom", "short_grass", "open_eyeblossom", "leaf_litter");
		});
	}

	static void torn(Vast land, Paint paint) {
		land.scatter("mata", 9, 2.4, -4, 1, (x, y, z, rng, k, e) -> {
			if (k % 3 == 0) {
				if (rng.chance(0.4)) {
					Wood wood = new Wood("dark_oak_wood", rng.chance(0.6) ? "dark_oak_leaves" : null);
					giant(paint, x, y, z, rng, wood, rng.range(14, 23), 1.5, 4, 3, 5.5);
				} else {
					small(paint, x, y, z, rng, "dark_oak_log", "oak_leaves");
				}
			} else if (k % 3 == 1) {
				spike(paint, x, y, z, rng, speckled("obsidian", "crying_obsidian", 0.1, 4), rng.range(5, 15), rng.between(1.2, 2.4));
			} else if (rng.chance(0.5)) {
				small(paint, x, y, z, rng, "dark_oak_log", null);
			} else {
				basalt(paint, x, y, z, rng, "polished_deepslate");
			}
			return true;
		});
		int grass = Palette.of("grass_block"), dirt = Palette.of("dirt"), stone = Palette.of("stone");
		// Pedaços que ainda sobem, para lembrar que a terra foi arrancada.
		land.scatter("soltas", 26, 0, 40, 0.55, (x, y, z, rng, k, e) -> {
			double r = rng.between(3, 7);
			int up = y + rng.range(17, 30);
			paint.fill(Shape.of(x - r, up - r * 1.6, z - r, x + r, up + 1, z + r, (a, b, c) -> hypot(a - x, c - z) - r * (1 + Math.min(0, b - up) / (r * 1.6)) + Noise.at(a / 2, b / 2, c / 2, 3) * 1.6),
					(a, b, c, depth) -> b >= up ? grass : b > up - 3 ? dirt : stone);
			if (r > 4.5) {
				small(paint, x, up + 1, z, rng, "dark_oak_log", "oak_leaves");
			}
			return false;
		});
		land.carpet((k, patch, grain) -> k % 3 == 0 && patch > 0.4 && grain < 0.3 ? grain < 0.03 ? "allium" : "short_grass"
				: k % 3 == 1 && grain < 0.012 ? "amethyst_cluster" : k % 3 == 2 && patch > 0.55 && grain < 0.1 ? "dead_bush" : null);
	}

	static void valley(Vast land, Paint paint) {
		land.scatter("abrigos", 9, 1.8, RIM, 1, (x, y, z, rng, k, e) -> {
			if (rng.chance(0.7)) {
				basalt(paint, x, y, z, rng, k % 2 != 0 ? "basalt" : "blackstone");
			} else {
				small(paint, x, y, z, rng, "dark_oak_log", null);
			}
			return true;
		});
		land.scatter("espinhos", 19, 2.6, RIM, 1, (x, y, z, rng, k, e) -> {
			spike(paint, x, y, z, rng, cracked(block("blackstone"), "magma_block", 3, 6, 0.02), rng.range(9, 20), rng.between(1.8, 3));
			return true;
		});
		land.scatter("cume", 13, 0, 30, 1, (x, y, z, rng, k, e) -> {
			if (e <= 6) {
				return false;
			}
			spike(paint, x, y, z, rng, block("blackstone"), rng.range(6, 18), 2.4);
			return true;
		});
		land.carpet((k, patch, grain) -> grain < 0.01 ? "fire" : patch > 0.62 && grain < 0.08 ? "dead_bush" : null);
	}

	static void range(Vast land, Paint paint) {
		double[] chances = {0.85, 0.35, 0.5};
		land.scatter("pinheiros", 9, 2.6, -4, 1, (x, y, z, rng, k, e) -> {
			if (!rng.chance(chances[k % 3])) {
				return false;
			}
			pine(paint, x, y, z, rng.chance(0.3) ? rng.range(15, 22) : rng.range(7, 13));
			return true;
		});
		land.scatter("encosta", 11, 1.5, 24, 0.7, (x, y, z, rng, k, e) -> {
			if (e <= 5 || e >= 22) {
				return false;
			}
			pine(paint, x, y, z, rng.range(8, 14));
			return true;
		});
		int packed = Palette.of("packed_ice"), blue = Palette.of("blue_ice"), snow = Palette.of("snow_block");
		land.scatter("pedras", 10, 2, RIM, 1, (x, y, z, rng, k, e) -> {
			if (k % 3 == 2 || rng.chance(0.3)) {
				spike(paint, x, y, z, rng, (a, b, c, depth) -> Noise.at(a / 3.0, b / 5.0, c / 3.0, 7) > 0.5 ? packed : blue, rng.range(5, k % 3 == 2 ? 17 : 9), rng.between(1.4, 2.6));
				return true;
			}
			double r = rng.between(1.6, 3);
			paint.fill(ball(x, y, z, r, r * 0.9, r), (a, b, c, depth) -> b > y + r * 0.35 ? snow : land.pick(STONES, a, b, c));
			return true;
		});
		land.carpet((k, patch, grain) -> k % 3 == 0 && patch > 0.55 && grain < 0.08 ? grain < 0.03 ? "sweet_berry_bush" : "fern" : null);
	}

	static void city(Vast land, Paint paint) {
		land.scatter("casas", 12, 5, -6, 1, (x, y, z, rng, k, e) -> {
			Flora.house(land, paint, x, y, z, rng, HOUSES[k % 3]);
			return true;
		});
		land.scatter("restos", 7, 1.2, RIM, 1, (x, y, z, rng, k, e) -> {
			if (rng.chance(0.3)) {
				small(paint, x, y, z, rng, "dark_oak_log", null);
				return true;
			}
			paint.fill(ball(x, y - 0.4, z, rng.between(1, 2.4), rng.between(0.8, 1.8), rng.between(1, 2.4)), from(land, RUBBLE));
			if (rng.chance(0.35)) {
				paint.put(x, y + 1, z, "fire");
			}
			return true;
		});
		land.scatter("torres", 17, 3, 16, 1, (x, y, z, rng, k, e) -> {
			if (e <= 5 || e >= 13) {
				return false;
			}
			paint.fill(Shape.of(x - 4, y - 8, z - 4, x + 4, y + 12, z + 4, (a, b, c) -> Math.max(Math.abs(a - x), Math.abs(c - z)) - 3.4 - (b > y + 9 ? 0.8 : 0)),
					(a, b, c, depth) -> b > y + 10 && (a + c) % 2 != 0 ? Shape.Material.SKIP : land.pick(TURRET, a, b, c));
			return true;
		});
		land.carpet((k, patch, grain) -> grain < 0.008 ? "fire" : patch > 0.58 && grain < 0.12 ? "dead_bush" : null);
	}

	static void body(Vast land, Paint paint) {
		int light = Palette.of("shroomlight"), pink = Palette.of("pink_terracotta"), red = Palette.of("red_terracotta");
		Shape.Material lung = (a, b, c, depth) -> !paint.air(a, b, c) ? Shape.Material.SKIP : Noise.cell(a, b, c, 4) < 0.05 ? light : Noise.at(a / 3.0, b / 3.0, c / 3.0, 5) > 0.5 ? pink : red;
		land.scatter("tecido", 9, 2, -3, 1, (x, y, z, rng, k, e) -> {
			if (k % 5 == 1) {
				int tall = rng.range(8, 18);
				paint.fill(tube(new double[][] {{x, y - 2, z}, {x + rng.between(-2, 2), y + tall * 0.5, z}, {x + rng.between(-4, 4), y + tall, z + rng.between(-4, 4)}}, radii(1.6, 1, 0.8), 4), "crimson_hyphae");
				for (int n = 0; n < 4; n++) {
					paint.fill(ball(x + rng.between(-4, 4), y + tall + rng.between(-3, 3), z + rng.between(-4, 4), rng.between(1.8, 3.2)), lung);
				}
			} else if (k % 5 == 3) {
				paint.fill(tube(new double[][] {{x, y - 2, z}, {x + rng.between(-3, 3), y + 14, z + rng.between(-3, 3)}, {x + rng.between(-5, 5), y + 40, z + rng.between(-5, 5)}}, radii(2.4, 1.1, 2.2), 6), Flora.RIB);
			} else if (rng.chance(0.5)) {
				paint.fill(tube(new double[][] {{x, y - 2, z}, {x + rng.between(-2, 2), y + rng.range(5, 9), z + rng.between(-2, 2)}, {x + rng.between(-5, 5), y + rng.range(6, 13), z + rng.between(-5, 5)}},
						radii(1.5, 1, 0.4), 4), k % 5 == 4 ? Flora.RIB : block("nether_wart_block"));
			} else {
				paint.fill(ball(x, y, z, rng.between(1.4, 2.8), rng.between(1, 2), rng.between(1.4, 2.8)), "red_nether_bricks");
			}
			return true;
		});
		land.scatter("arcos", 30, 0, -12, 1, (x, y, z, rng, k, e) -> {
			if (e >= -16 || k % 5 == 3) {
				return false;
			}
			rib(paint, x, y, z, rng.chance(0.5), rng.between(13, 18), rng.between(22, 30), 2);
			return true;
		});
		land.carpet((k, patch, grain) -> patch > 0.5 && grain < 0.16 ? grain < 0.02 ? "crimson_fungus" : "crimson_roots" : null);
	}

	static void abyss(Vast land, Paint paint) {
		land.scatter("jardim", 8, 1.8, -3, 1, (x, y, z, rng, k, e) -> {
			if (k % 5 == 1) {
				int tall = rng.range(12, 30);
				for (int n = 0; n < 3; n++) {
					int a = x + rng.range(-1, 1), c = z + rng.range(-1, 1);
					for (int h = 0; h < tall - n * 4; h++) {
						paint.put(a + round(sin(h * 0.35 + n) * 0.8), y + h, c, h % 9 == 8 ? "verdant_froglight" : "dried_kelp_block");
					}
				}
			} else if (rng.chance(0.55)) {
				String coral = rng.pick(CORAL) + "_coral_block";
				int tall = rng.range(3, 9);
				paint.fill(limb(p(x, y - 1, z), p(x, y + tall, z), 1.1, 0.7), coral);
				for (int n = 0; n < 4; n++) {
					paint.fill(limb(p(x, y + tall * 0.6, z), p(x + sin(n * 1.7) * 4, y + tall + 2, z + cos(n * 1.7) * 4), 0.9, 0.7), coral);
				}
			} else if (k % 5 == 2 || k % 5 == 0) {
				int tall = rng.range(3, 12);
				paint.fill(limb(p(x, y - 2, z), p(x + rng.between(-1, 1), y + tall, z + rng.between(-1, 1)), 1.3), from(land, SUNKEN));
			} else {
				paint.fill(limb(p(x, y - 2, z), p(x, y + rng.range(4, 11), z), 2.4, 1), speckled("smooth_basalt", "magma_block", 0.1, 3));
			}
			return true;
		});
		land.scatter("recife", 14, 0, 24, 1, (x, y, z, rng, k, e) -> {
			if (e <= 5) {
				return false;
			}
			spike(paint, x, y, z, rng, block("dark_prismarine"), rng.range(5, 12), 2.2);
			return true;
		});
		land.carpet((k, patch, grain) -> patch <= 0.48 || grain >= 0.3 ? null : grain < 0.05 ? CORAL[floor(grain * 99.9)] + "_coral" : k % 5 == 4 ? null : "seagrass");
	}
}
