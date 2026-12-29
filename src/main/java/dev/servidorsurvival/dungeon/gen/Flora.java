package dev.servidorsurvival.dungeon.gen;

import static dev.servidorsurvival.dungeon.gen.Num.DIRS;
import static dev.servidorsurvival.dungeon.gen.Num.PI;
import static dev.servidorsurvival.dungeon.gen.Num.cos;
import static dev.servidorsurvival.dungeon.gen.Num.floor;
import static dev.servidorsurvival.dungeon.gen.Num.hypot;
import static dev.servidorsurvival.dungeon.gen.Num.sin;
import static dev.servidorsurvival.dungeon.gen.Shape.ball;
import static dev.servidorsurvival.dungeon.gen.Shape.limb;
import static dev.servidorsurvival.dungeon.gen.Shape.p;
import static dev.servidorsurvival.dungeon.gen.Shape.radii;
import static dev.servidorsurvival.dungeon.gen.Shape.tube;

/** Plantas, pedras e ruínas pequenas que se repetem pelas terras gigantes. */
final class Flora {
	static final Shape.Material RIB = Shape.grade(0, 40, 7, 5, 0.75, "packed_mud", "dripstone_block", "white_terracotta", "bone_block", "bone_block", "calcite");

	/** Madeira de uma árvore. `bark` mancha o tronco, `patch` mancha a copa e folha nula deixa a árvore seca. */
	record Wood(String log, String bark, String leaves, String patch) {
		Wood(String log, String leaves) {
			this(log, log, leaves, null);
		}
	}

	private Flora() {
	}

	/** Árvore colossal: tronco largo, raízes que saem do chão e copa em nuvens. */
	static void giant(Paint paint, double x, double y, double z, Rng rng, Wood wood, int tall, double r, int roots, double lean, double crown) {
		int log = Palette.of(wood.log), bark = Palette.of(wood.bark);
		Shape.Material trunk = (a, b, c, depth) -> Noise.at(a / 3.0, b / 9.0, c / 3.0, 5) > 0.6 ? bark : log;
		double[] top = {x + rng.between(-lean, lean), y + tall, z + rng.between(-lean, lean)};
		paint.fill(limb(p(x, y - 2, z), p(x, y + 9, z), r * 1.15, r), trunk);
		paint.fill(limb(p(x, y + 8, z), top, r, Math.max(1, r * 0.55)), trunk);
		for (int k = 0; k < roots; k++) {
			double a = (k + rng.between(0, 0.7)) / roots * PI * 2, reach = Math.min(r * rng.between(1.9, 2.7) + 1, r + 5.5), thick = Math.min(r, 4), high = Math.min(r * 1.6 + 1, 9);
			paint.fill(tube(new double[][] {{x + sin(a) * r * 0.75, y + high, z + cos(a) * r * 0.75}, {x + sin(a) * (r + reach) * 0.5, y + high * 0.36, z + cos(a) * (r + reach) * 0.5},
					{x + sin(a) * reach, y - 2, z + cos(a) * reach}}, radii(thick * 0.45 + 0.3, thick * 0.34 + 0.2, 0.5), 3), trunk);
		}
		int count = rng.range(4, 6);
		for (int k = 0; k < count; k++) {
			double a = (k + rng.between(0, 0.6)) / count * PI * 2, out = k > 0 ? crown * rng.between(0.7, 1.15) : 0, up = rng.between(0.66, 0.95);
			double[] stem = Shape.mix(p(x, y + 8, z), top, up), tip = {stem[0] + sin(a) * out, y + tall * up + rng.between(2, 6), stem[2] + cos(a) * out};
			paint.fill(limb(stem, tip, Math.max(0.9, r * 0.38), 0.6), wood.log);
			if (wood.leaves == null) {
				paint.fill(limb(tip, p(tip[0] + sin(a + 0.7) * 5, tip[1] + 4, tip[2] + cos(a + 0.7) * 5), 0.7, 0.3), wood.log);
				continue;
			}
			int leaves = Palette.of(wood.leaves), patch = wood.patch != null ? Palette.of(wood.patch) : leaves;
			double w = crown * rng.between(0.62, 0.9);
			paint.fill(ball(tip[0], tip[1] + 1, tip[2], w, w * 0.5, w), (a1, b, c, depth) -> depth > -2.4 && Noise.cell(a1, b, c, 9) < 0.9 && paint.air(a1, b, c)
					? patch != leaves && Noise.at(a1 / 4.0, b / 4.0, c / 4.0, 6) > 0.62 ? patch : leaves : Shape.Material.SKIP);
		}
	}

	static void small(Paint paint, int x, int y, int z, Rng rng, String log, String leaves) {
		int tall = rng.range(4, 8);
		if (leaves != null) {
			int id = Palette.of(leaves);
			paint.fill(ball(x + 0.5, y + tall, z + 0.5, 2.8, 2.3, 2.8), (a, b, c, depth) -> Noise.cell(a, b, c, 9) < 0.92 && paint.air(a, b, c) ? id : Shape.Material.SKIP);
		}
		for (int h = 0; h < tall; h++) {
			paint.put(x, y + h, z, log);
		}
		if (leaves == null) {
			for (int[] d : rng.shuffle(java.util.List.of(DIRS)).subList(0, 2)) {
				for (int h = 1; h < 4; h++) {
					paint.put(x + d[0] * h, y + tall - 3 + (h >> 1), z + d[1] * h, log);
				}
			}
		}
	}

	/** Pinheiro em saias, cada uma com neve em cima. */
	static void pine(Paint paint, int x, int y, int z, int tall) {
		double wide = tall * 0.3;
		for (int h = 2; h <= tall; h++) {
			int step = (tall - h) % 3;
			double r = wide * (1 - (double) (h - 2) / (tall - 1)) + (step == 2 ? 0.9 : step == 1 ? 0.2 : -0.5);
			for (int c = -Num.ceil(r); c <= r; c++) {
				for (int a = -Num.ceil(r); a <= r; a++) {
					if (hypot(a, c) > r + 0.3 || !paint.air(x + a, y + h, z + c)) {
						continue;
					}
					paint.put(x + a, y + h, z + c, "spruce_leaves");
					if (step == 2 && hypot(a, c) > r - 1.4) {
						paint.put(x + a, y + h + 1, z + c, "snow");
					}
				}
			}
		}
		for (int h = 0; h < tall; h++) {
			paint.put(x, y + h, z, "spruce_log");
		}
		paint.put(x, y + tall + 1, z, "snow_block");
	}

	static void spike(Paint paint, int x, int y, int z, Rng rng, Shape.Material material, int tall, double r) {
		paint.fill(limb(p(x, y - 2, z), p(x + rng.between(-3, 3), y + tall, z + rng.between(-3, 3)), r, 0.35), material);
	}

	static LandRule.Post lamp(String post, String light) {
		return (paint, x, y, z) -> {
			for (int h = 0; h < 3; h++) {
				paint.put(x, y + h, z, post);
			}
			paint.put(x, y + 3, z, light);
		};
	}

	/** Fogueira baixa: na serra, é o abrigo de quem está na estrada. */
	static void brazier(Paint paint, int x, int y, int z) {
		paint.put(x, y, z, "cobblestone");
		paint.put(x, y + 1, z, "campfire");
	}

	record House(Mix wall, String beam, String roof, int floors) {
	}

	/** Casa queimada: paredes com janelas, telhado com buracos e porta sempre aberta. */
	static void house(Vast land, Paint paint, int x, int y, int z, Rng rng, House kind) {
		int w = rng.range(3, 4), d = rng.range(3, 5), high = kind.floors * 4 + 1, door = rng.range(0, 3);
		double burnt = rng.between(0.4, 0.62);
		int side = door > 1 ? 1 : -1;
		for (int dz = -d; dz <= d; dz++) {
			for (int dx = -w; dx <= w; dx++) {
				boolean edge = Math.abs(dx) == w || Math.abs(dz) == d, corner = Math.abs(dx) == w && Math.abs(dz) == d;
				boolean entry = edge && !corner && (door % 2 != 0 ? dx == 0 && Num.sign(dz) == side : dz == 0 && Num.sign(dx) == side);
				double ruin = Noise.at((x + dx) / 4.0, 2, (z + dz) / 4.0, land.seed + 3);
				for (int h = -4; h <= high; h++) {
					int id = Shape.Material.SKIP;
					if (h < 0) {
						id = Palette.of("cobblestone");
					} else if (corner) {
						id = Palette.of(kind.beam);
					} else if (edge && h < high && ruin * high * 1.7 > h - 0.5) {
						id = h % 4 == 2 && (dx + dz) % 2 == 0 ? Palette.AIR : land.pick(kind.wall, x + dx, y + h, z + dz);
					} else if (!edge && h != 0 && h % 4 == 0 && ruin > 0.45) {
						id = Palette.of(kind.beam);
					}
					if (h >= 0 && h < 3 && entry) {
						id = Palette.AIR;
					}
					if (id >= 0) {
						paint.put(x + dx, y + h, z + dz, id);
					}
				}
				int line = w + 1 - Math.abs(dx);
				if (ruin > burnt) {
					paint.put(x + dx, y + high + line - 1, z + dz, kind.roof);
				}
				if (Math.abs(dz) == d && ruin > burnt - 0.15) {
					for (int h = high; h < high + line - 1; h++) {
						paint.put(x + dx, y + h, z + dz, land.pick(kind.wall, x + dx, y + h, z + dz));
					}
				}
			}
		}
		if (rng.chance(0.5)) {
			paint.put(x + 1, y, z + 1, "campfire");
		}
	}

	/** Coluna de rocha facetada, alta o bastante para esconder um jogador. */
	static void basalt(Paint paint, int x, int y, int z, Rng rng, String id) {
		for (int k = 0; k < rng.range(3, 6); k++) {
			int dx = rng.range(-1, 1), dz = rng.range(-1, 1), tall = rng.range(3, 9);
			for (int h = -2; h < tall; h++) {
				paint.put(x + dx, y + h, z + dz, h == tall - 1 ? "smooth_basalt" : id);
			}
		}
	}

	static void rib(Paint paint, double x, double y, double z, boolean along, double wide, double high, double r) {
		for (int side = -1; side <= 1; side += 2) {
			double[][] points = {{wide * 0.8, -3}, {wide * 1.05, high * 0.4}, {wide * 0.7, high * 0.85}, {wide * 0.1, high}};
			for (int i = 0; i < points.length; i++) {
				double out = points[i][0], up = points[i][1];
				points[i] = along ? p(x, y + up, z + side * out) : p(x + side * out, y + up, z);
			}
			paint.fill(tube(points, radii(r, r * 1.05, r * 0.8, r * 0.5), 6), RIB);
		}
	}

	static String tint(double grain, String... list) {
		return list[floor(grain * list.length * 0.999)];
	}
}
