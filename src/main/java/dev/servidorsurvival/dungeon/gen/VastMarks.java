package dev.servidorsurvival.dungeon.gen;

import static dev.servidorsurvival.dungeon.gen.Num.PI;
import static dev.servidorsurvival.dungeon.gen.Num.cos;
import static dev.servidorsurvival.dungeon.gen.Num.floor;
import static dev.servidorsurvival.dungeon.gen.Num.hypot;
import static dev.servidorsurvival.dungeon.gen.Num.pow;
import static dev.servidorsurvival.dungeon.gen.Num.round;
import static dev.servidorsurvival.dungeon.gen.Num.sin;
import static dev.servidorsurvival.dungeon.gen.Shape.ball;
import static dev.servidorsurvival.dungeon.gen.Shape.cracked;
import static dev.servidorsurvival.dungeon.gen.Shape.cut;
import static dev.servidorsurvival.dungeon.gen.Shape.grade;
import static dev.servidorsurvival.dungeon.gen.Shape.limb;
import static dev.servidorsurvival.dungeon.gen.Shape.melt;
import static dev.servidorsurvival.dungeon.gen.Shape.mix;
import static dev.servidorsurvival.dungeon.gen.Shape.p;
import static dev.servidorsurvival.dungeon.gen.Shape.radii;
import static dev.servidorsurvival.dungeon.gen.Shape.slab;
import static dev.servidorsurvival.dungeon.gen.Shape.tube;

/** Marcos: a coisa grande que dá nome a cada área e serve de referência de longe. */
final class VastMarks {
	private static final Mix CATHEDRAL = Mix.of("stone_bricks", 4, "cracked_stone_bricks", 3, "cobbled_deepslate", 2);
	private static final Mix KEEP = Mix.of("deepslate_bricks", 4, "cracked_deepslate_bricks", 3, "cobbled_deepslate", 2);
	private static final Mix STATUE = Mix.of("polished_andesite", 4, "stone", 2, "andesite", 2);
	private static final Mix HULL = Mix.of("spruce_planks", 4, "dark_oak_planks", 3, "mossy_cobblestone", 1);
	private static final Mix MENHIR = Mix.of("stone", 4, "andesite", 2, "cobblestone", 1);

	private final Vast land;
	private final Paint paint;
	private final int mx, my, mz, foot;

	private VastMarks(Vast land, Vast.Mark mark, Paint paint) {
		this.land = land;
		this.paint = paint;
		mx = mark.ix();
		my = mark.y;
		mz = mark.iz();
		foot = mark.foot;
	}

	static void build(Vast land, Vast.Mark mark, Paint paint) {
		VastMarks m = new VastMarks(land, mark, paint);
		switch (mark.build) {
			case "troncoCaido" -> m.fallenTrunk();
			case "cogumelos" -> m.mushrooms();
			case "gaiolas" -> m.cages();
			case "dedo" -> m.finger();
			case "monolitos" -> m.monoliths();
			case "olhoMorto" -> m.deadEye();
			case "chifres" -> m.horns();
			case "muralha" -> m.rampart();
			case "catedral" -> m.cathedral();
			case "torrePartida" -> m.brokenTower();
			case "estatua" -> m.statue();
			case "costelas" -> m.ribs();
			case "coluna" -> m.spine();
			case "dentes" -> m.teeth();
			case "navio" -> m.ship();
			case "salao" -> m.hall();
			case "mamute" -> m.mammoth();
			case "runas" -> m.runes();
			case "baleia" -> m.whale();
			case "colunas" -> m.columns();
			default -> throw new IllegalArgumentException("Marco desconhecido: " + mark.build);
		}
	}

	private Shape.Material from(Mix mix) {
		return (x, y, z, depth) -> land.pick(mix, x, y, z);
	}

	private void fallenTrunk() {
		double a = land.rng.fork("caido").between(0, PI), s = sin(a), c = cos(a);
		int out = foot;
		double[] start = p(mx - s * out, my + 4, mz - c * out), end = p(mx + s * out, my + 4.5, mz + c * out);
		int moss = Palette.of("moss_block"), stone = Palette.of("mossy_cobblestone"), wood = Palette.of("dark_oak_wood");
		paint.fill(cut(limb(start, end, 5.6, 4.6), limb(mix(end, start, 1.3), mix(start, end, 1.3), 4, 3.4)),
				(x, y, z, depth) -> y > my + 7 && Noise.cell(x, y, z, 2) < 0.6 ? moss : Noise.at(x / 3.0, y / 3.0, z / 3.0, 8) > 0.6 ? stone : wood);
		for (int t = -out; t <= out; t++) {
			for (int w = -2; w <= 2; w++) {
				paint.put(round(mx + s * t + c * w), my - 1, round(mz + c * t - s * w), "rooted_dirt");
			}
		}
	}

	private void mushrooms() {
		Rng rng = land.rng.fork("roda");
		for (int k = 0; k < 7; k++) {
			double a = k / 7.0 * PI * 2, x = mx + sin(a) * (foot - 2), z = mz + cos(a) * (foot - 2);
			int tall = rng.range(12, 22);
			double cap = rng.between(4, 6.5);
			paint.fill(limb(p(x, my - 2, z), p(x + rng.between(-2, 2), my + tall, z + rng.between(-2, 2)), 1.4, 1), "mushroom_stem");
			paint.fill(cut(ball(x, my + tall - 1, z, cap, cap * 0.6, cap), slab(x - 9, my, z - 9, x + 9, my + tall - 1, z + 9)), k % 2 != 0 ? "red_mushroom_block" : "brown_mushroom_block");
			paint.put(round(x), my + tall - 2, round(z + 2), "shroomlight");
		}
	}

	private void cages() {
		Rng rng = land.rng.fork("gaiolas");
		Flora.giant(paint, mx, my, mz, rng, new Flora.Wood("pale_oak_wood", "stripped_pale_oak_wood", null, null), 28, 3.4, 7, 3, 11);
		for (int k = 0; k < 6; k++) {
			double a = k / 6.0 * PI * 2 + 0.3;
			int x = round(mx + sin(a) * 7), z = round(mz + cos(a) * 7), y = my + rng.range(6, 13);
			for (int h = 0; h < 4; h++) {
				for (int dz = -1; dz <= 1; dz++) {
					for (int dx = -1; dx <= 1; dx++) {
						if (h == 0 || h == 3) {
							paint.put(x + dx, y + h, z + dz, "dark_oak_planks");
						} else if (dx != 0 || dz != 0) {
							paint.put(x + dx, y + h, z + dz, "iron_bars");
						}
					}
				}
			}
			paint.put(x, y + 1, z, k % 2 != 0 ? "skeleton_skull" : "soul_lantern");
			for (int h = 4; y + h < my + 25; h++) {
				paint.put(x, y + h, z, "iron_chain");
			}
		}
	}

	private double[] turned(double a, double out, double up) {
		return p(mx + sin(a) * out, my + up, mz + cos(a) * out);
	}

	private void finger() {
		double a = land.rng.fork("dedo").between(0, PI * 2);
		Shape.Material skin = cracked(grade(0, 30, 4, 6, 0.8, "obsidian", "blackstone", "polished_blackstone", "deepslate_tiles", "cobbled_deepslate"), "crying_obsidian", 6, 8, 0.02);
		double[] knuckle = turned(a, -5, 17);
		paint.fill(melt(2, limb(turned(a, -11, 2), turned(a, -6, 15), 4, 3.6), ball(knuckle[0], knuckle[1], knuckle[2], 4.6), limb(turned(a, -5, 17), turned(a, 6, 12), 3.6, 3)), skin);
		int nail = Palette.of("amethyst_block"), dark = Palette.of("purpur_block");
		paint.fill(limb(turned(a, 4, 13), turned(a, 11, -2), 2.8, 0.4), (x, y, z, depth) -> Noise.at(x / 3.0, y / 3.0, z / 3.0, 3) > 0.5 ? nail : dark);
	}

	private void monoliths() {
		Rng rng = land.rng.fork("monolitos");
		int crying = Palette.of("crying_obsidian"), chiseled = Palette.of("chiseled_deepslate"), polished = Palette.of("polished_deepslate");
		for (int k = 0; k < 6; k++) {
			double a = k / 6.0 * PI * 2, x = mx + sin(a) * (foot - 3), z = mz + cos(a) * (foot - 3);
			int up = rng.range(-2, 6), tall = rng.range(9, 17);
			paint.fill(Shape.of(x - 3, my + up, z - 3, x + 3, my + up + tall, z + 3, (px, py, pz) -> Math.max(Math.abs(px - x), Math.abs(pz - z)) - 1.9 + Math.abs((py - my - up) / tall - 0.5) * 1.6),
					(px, py, pz, depth) -> Noise.cell(px, py, pz, 5) < 0.08 ? crying : Noise.at(px / 3.0, py / 3.0, pz / 3.0, 9) > 0.55 ? chiseled : polished);
		}
		paint.fill(ball(mx, my + 13, mz, 3), "amethyst_block");
		paint.fill(ball(mx, my + 13, mz, 1.4), "crying_obsidian");
	}

	private void deadEye() {
		int black = Palette.of("black_concrete"), gray = Palette.of("gray_terracotta"), brown = Palette.of("brown_terracotta");
		int vein = Palette.of("nether_wart_block"), calcite = Palette.of("calcite"), bone = Palette.of("bone_block");
		paint.fill(ball(mx, my + 5, mz, 10), (x, y, z, depth) -> {
			double front = hypot(x - mx, y - my - 7);
			int c = z - mz;
			if (c > 4 && front < 3) {
				return black;
			}
			if (c > 3 && front < 6) {
				return Noise.at(x / 2.0, y / 2.0, z / 2.0, 4) > 0.5 ? gray : brown;
			}
			return Math.abs(Noise.at(x / 6.0, y / 6.0, z / 6.0, 3) - 0.5) < 0.05 ? vein : Noise.cell(x, y, z, 2) < 0.6 ? calcite : bone;
		});
		for (int k = 0; k < 5; k++) {
			double a = k * 1.3 + 2.5;
			paint.fill(tube(new double[][] {turned(a, 9, 4), turned(a, 12, 10), turned(a, 11, 17)}, radii(1.8, 1.3, 0.4), 4), "blackstone");
		}
	}

	private void horns() {
		for (int k = 0; k < 7; k++) {
			double a = k / 7.0 * PI * 2;
			paint.fill(tube(new double[][] {turned(a, foot - 3, -3), turned(a, foot - 1, 8), turned(a, foot - 4, 17), turned(a, 3, 22)}, radii(2.4, 2, 1.4, 0.4), 5),
					cracked(Shape.Material.of("blackstone"), "magma_block", k, 7, 0.02));
		}
		for (int h = 6; h < 22; h++) {
			paint.put(mx, my + h, mz, "iron_chain");
		}
		paint.fill(ball(mx, my + 5, mz, 2.2, 1.8, 2.2), "gilded_blackstone");
		paint.fill(ball(mx, my + 5, mz, 1), "magma_block");
	}

	private void rampart() {
		boolean along = land.rng.fork("muralha").range(0, 1) == 1;
		for (int t = -foot; t <= foot; t++) {
			for (int w = -1; w <= 1; w++) {
				int x = mx + (along ? t : w), z = mz + (along ? w : t);
				double top = 5 + Noise.at(t / 5.0, 1, mx, land.seed) * 13;
				boolean gap = Math.abs(t) < 3;
				for (int h = gap ? 7 : -2; h < top; h++) {
					paint.put(x, my + h, z, !gap && h % 5 == 0 ? "gilded_blackstone" : "polished_blackstone_bricks");
				}
			}
		}
	}

	private void cathedral() {
		int w = 7, d = foot - 1;
		for (int dz = -d; dz <= d; dz++) {
			for (int dx = -w; dx <= w; dx++) {
				boolean side = Math.abs(dx) == w, end = dz == -d;
				paint.put(mx + dx, my - 1, mz + dz, (dx + dz) % 2 != 0 ? "polished_deepslate" : "polished_andesite");
				if (!side && !end) {
					continue;
				}
				double top = 8 + Noise.at((mx + dx) / 6.0, 3, (mz + dz) / 6.0, land.seed) * 17;
				for (int h = -3; h < top; h++) {
					boolean arch = side ? Math.abs((dz + 40) % 6 - 3) < 1.6 && h > 3 && h < 12 : hypot(dx, h - 14) < 4;
					boolean door = side && h < 4 && h >= 0 && (dz + 40) % 12 == 3;
					if (!arch && !door) {
						paint.put(mx + dx, my + h, mz + dz, land.pick(CATHEDRAL, mx + dx, my + h, mz + dz));
					} else if (end) {
						paint.put(mx + dx, my + h, mz + dz, (Math.abs(dx) + h) % 3 != 0 ? "red_stained_glass" : "orange_stained_glass");
					}
				}
				if (side && (dz + 40) % 6 == 0) {
					for (int k = 1; k < 5; k++) {
						for (int h = -3; h < 15 - k * 3; h++) {
							paint.put(mx + dx + Num.sign(dx) * k, my + h, mz + dz, "deepslate_bricks");
						}
					}
				}
			}
		}
		paint.put(mx, my, mz - d + 3, "chiseled_deepslate");
		paint.put(mx, my + 1, mz - d + 3, "fire");
	}

	private void brokenTower() {
		paint.fill(Shape.of(mx - 7, my - 3, mz - 7, mx + 7, my + 34, mz + 7, (x, y, z) -> {
			double r = hypot(x - mx, z - mz), top = 15 + (x - mx) * 1.8 + Noise.at(x, 2, z, 3) * 5;
			boolean window = y > my + 6 && floor((y - my) / 7) % 2 != 0 && Math.abs(x - mx) < 1.2;
			return window || y < my + 4 && y > my && Math.abs(z - mz) < 1.6 ? 1 : Math.max(Math.abs(r - 5.4) - 1.2, y - my - top);
		}), from(KEEP));
		paint.fill(limb(p(mx - 5, my + 1, mz - 6), p(mx - 1, my + 3, mz + 8), 2.2), from(KEEP));
	}

	private void statue() {
		Shape.Material stone = from(STATUE);
		double x = mx + 0.5, y = my, z = mz + 0.5;
		paint.fill(slab(x - 5, y - 2, z - 5, x + 5, y + 2, z + 5), "polished_deepslate");
		paint.fill(melt(1.5, limb(p(x - 2, y + 2, z), p(x - 1.6, y + 9, z), 1.8), limb(p(x + 2, y + 2, z), p(x + 1.6, y + 9, z), 1.8), limb(p(x, y + 9, z), p(x, y + 17, z), 3, 3.6),
				limb(p(x - 4, y + 17, z), p(x + 4, y + 17, z), 1.8), limb(p(x + 4.5, y + 17, z), p(x + 4, y + 11, z + 4), 1.4)), stone);
		paint.fill(limb(p(x + 4, y + 2, z + 5), p(x + 4, y + 23, z + 5), 0.9, 0.6), "iron_block");
		paint.fill(limb(p(x - 3, y + 2, z + 7), p(x - 1, y + 3, z + 7), 2.3), stone);
	}

	private void ribs() {
		for (int k = -2; k <= 2; k++) {
			Flora.rib(paint, mx, my, mz + k * 5, false, 11, 19 - Math.abs(k), 1.8);
		}
		paint.fill(limb(p(mx, my + 20, mz - 14), p(mx, my + 20, mz + 14), 1.9), Flora.RIB);
	}

	private void spine() {
		for (int k = 0; k < 9; k++) {
			double y = my - 2 + k * 5, x = mx + sin(k * 0.6) * 2, z = mz + cos(k * 0.6) * 2;
			paint.fill(ball(x, y, z, 5, 2.6, 5), Flora.RIB);
			for (int s = -1; s <= 1; s += 2) {
				paint.fill(limb(p(x + s * 4, y, z), p(x + s * 9, y + 3, z - 2), 1.5, 0.4), "bone_block");
			}
			paint.fill(limb(p(x, y, z - 4), p(x, y - 1, z - 10), 1.6, 0.4), "bone_block");
		}
	}

	private void teeth() {
		for (int k = 0; k < 11; k++) {
			double a = k / 11.0 * PI * 2;
			paint.fill(limb(turned(a, foot - 2, -3), turned(a, foot - 5, 9 + k % 3 * 3), 2.1, 0.4), k % 4 != 0 ? "calcite" : "bone_block");
		}
		paint.fill(ball(mx, my - 1, mz, 4, 1.6, 4), "magma_block");
	}

	private void ship() {
		boolean along = land.rng.fork("navio").chance(0.5);
		int d = foot;
		for (int a = -d; a <= d; a++) {
			for (int w = -6; w <= 6; w++) {
				for (int h = -2; h < 11; h++) {
					double wide = 5.6 * Math.sqrt(Math.max(0, 1 - pow(a / (d + 0.5), 4))) * Math.min(1, 0.45 + h * 0.09);
					if (Math.abs(w) > wide || Noise.at(a / 4.0, h / 4.0, w > 0 ? 2 : 9, land.seed) > 0.66) {
						continue;
					}
					int x = mx + (along ? a : w), z = mz + (along ? w : a);
					if (Math.abs(w) > wide - 1.2 || h == 6 || h < 0) {
						paint.put(x, my + h + round(w * 0.25), z, land.pick(HULL, x, my + h, z));
					}
				}
			}
		}
		for (int[] mast : new int[][] {{-5, 16}, {4, 21}}) {
			int x = mx + (along ? mast[0] : 0), z = mz + (along ? 0 : mast[0]), tall = mast[1];
			paint.fill(limb(p(x, my, z), p(x + 3, my + tall, z + 3), 0.9, 0.7), "stripped_spruce_wood");
			paint.fill(limb(p(x - 4, my + tall - 5, z - 4), p(x + 8, my + tall - 6, z + 6), 0.6), "stripped_spruce_wood");
		}
	}

	private void hall() {
		boolean along = land.rng.fork("salao").chance(0.5);
		int d = foot - 1;
		for (int end = -d; end <= d; end++) {
			for (int side = -8; side <= 8; side++) {
				int x = mx + (along ? end : side), z = mz + (along ? side : end), top = round(15 - Math.abs(side) * 1.7);
				if (Math.abs(side) < 7) {
					paint.put(x, my - 1, z, Math.abs(side) < 2 ? "cobblestone" : "spruce_planks");
				}
				if (top < 0 || Noise.at(end / 5.0, 3, side / 5.0 + 9, land.seed) > 0.56) {
					continue;
				}
				paint.put(x, my + top, z, "spruce_planks");
				paint.put(x, my + top - 1, z, "spruce_planks");
				paint.put(x, my + top + 1, z, "snow_block");
			}
		}
		for (int end = -d; end <= d; end += 7) {
			for (int side = -1; side <= 1; side += 2) {
				double[] low = along ? p(mx + end, my - 2, mz + side * 9) : p(mx + side * 9, my - 2, mz + end);
				double[] high = along ? p(mx + end, my + 18.5, mz - side * 2) : p(mx - side * 2, my + 18.5, mz + end);
				paint.fill(limb(low, high, 0.8), "stripped_spruce_wood");
			}
		}
		for (int end = -7; end <= 7; end += 7) {
			paint.put(mx + (along ? end : 0), my, mz + (along ? 0 : end), "campfire");
		}
	}

	private static double[] laid(int mx, int my, int mz, boolean along, double end, double up, double side) {
		return along ? p(mx + end, my + up, mz + side) : p(mx + side, my + up, mz + end);
	}

	private double[] laid(boolean along, double end, double up, double side) {
		return laid(mx, my, mz, along, end, up, side);
	}

	private static Shape ballAt(double[] at, double rx, double ry, double rz) {
		return ball(at[0], at[1], at[2], rx, ry, rz);
	}

	private void mammoth() {
		boolean along = land.rng.fork("mamute").range(0, 1) == 1;
		for (int z = -foot; z <= foot; z++) {
			for (int x = -foot; x <= foot; x++) {
				if (hypot(x, z) < foot - Noise.at(x / 3.0, 1, z / 3.0, land.seed) * 3) {
					paint.put(mx + x, my - 1, mz + z, Noise.at(x / 4.0, 2, z / 4.0, land.seed) > 0.55 ? "blue_ice" : "packed_ice");
				}
			}
		}
		for (int k = -2; k <= 1; k++) {
			double[] at = laid(along, k * 4, 0, 0);
			Flora.rib(paint, at[0], my, at[2], along, 7 - Math.abs(k) * 0.5, 13, 1.2);
		}
		paint.fill(tube(new double[][] {laid(along, -11, 4, 0), laid(along, -6, 13, 0), laid(along, 4, 14, 0), laid(along, 9, 11, 0)}, radii(0.8, 1.7, 1.8, 1.8), 6), Flora.RIB);
		paint.fill(cut(melt(2, ballAt(laid(along, 11, 9, 0), 4.6, 4.6, 4.6), limb(laid(along, 12, 7, 0), laid(along, 14, 3, 0), 2.6, 1.8)), ballAt(laid(along, 13.4, 9.6, 2.6), 1.5, 1.5, 1.5),
				ballAt(laid(along, 13.4, 9.6, -2.6), 1.5, 1.5, 1.5)), Flora.RIB);
		for (int side = -1; side <= 1; side += 2) {
			paint.fill(tube(new double[][] {laid(along, 13, 5, side * 2), laid(along, 18, 1, side * 5), laid(along, 22, 5, side * 5), laid(along, 21, 11, side * 2.5)}, radii(1.5, 1.4, 1.1, 0.4), 6), "bone_block");
		}
	}

	private void runes() {
		for (int k = 0; k < 7; k++) {
			double a = k / 7.0 * PI * 2 + 0.2, s = sin(a), c = cos(a), x = mx + s * (foot - 2.5), z = mz + c * (foot - 2.5);
			int tall = 7 + k * 5 % 4;
			paint.fill(limb(p(x, my - 3, z), p(x - s, my + tall, z - c), 1.9, 1.4), from(MENHIR));
			paint.put(round(x - s), my + tall + 1, round(z - c), "snow_block");
			for (int h = 2; h < tall - 1; h += h % 2 != 0 ? 1 : 2) {
				paint.put(round(x - s * 2.1), my + h, round(z - c * 2.1), "sea_lantern");
			}
		}
		paint.fill(slab(mx - 2, my - 1, mz - 2, mx + 3, my + 1, mz + 3), "polished_andesite");
		for (int x = -2; x <= 2; x += 4) {
			for (int z = -2; z <= 2; z += 4) {
				paint.put(mx + x, my + 1, mz + z, "skeleton_skull");
			}
		}
		paint.put(mx, my + 1, mz, "campfire");
	}

	private void whale() {
		boolean along = land.rng.fork("baleia").chance(0.5);
		int d = foot;
		paint.fill(tube(new double[][] {laid(along, -d - 3, 2, 0), laid(along, -d * 0.4, 13, 0), laid(along, d * 0.5, 13, 0), laid(along, d, 8, 0)}, radii(0.8, 1.8, 2.2, 2.4), 7), Flora.RIB);
		for (int k = -2; k <= 3; k++) {
			double[] at = laid(along, k * 3.6, 0, 0);
			Flora.rib(paint, at[0], my, at[2], along, 7.5 - Math.abs(k - 0.5) * 0.8, 13, 1.2);
		}
		paint.fill(cut(ballAt(laid(along, d - 1, 5, 0), along ? 7 : 5, 4.6, along ? 5 : 7), ballAt(laid(along, d - 2, 5, 0), along ? 5 : 3.4, 3, along ? 3.4 : 5)), Flora.RIB);
	}

	private void columns() {
		Rng rng = land.rng.fork("colunas");
		for (int z = -foot + 2; z <= foot - 2; z++) {
			for (int x = -foot + 2; x <= foot - 2; x++) {
				paint.put(mx + x, my - 1, mz + z, (x + z) % 4 != 0 ? "prismarine_bricks" : "dark_prismarine");
			}
		}
		for (int z = -8; z <= 8; z += 4) {
			for (int x = -7; x <= 7; x += 14) {
				int tall = rng.range(4, 15);
				paint.fill(limb(p(mx + x, my, mz + z), p(mx + x, my + tall, mz + z), 1.3), land.type.theme.pillar);
				if (tall > 11) {
					paint.fill(slab(mx + x - 2, my + tall, mz + z - 2, mx + x + 3, my + tall + 2, mz + z + 3), land.type.theme.accent);
				}
			}
		}
		paint.fill(ball(mx, my + 3, mz, 3, 2.6, 3), "dark_prismarine");
		paint.put(mx, my + 6, mz, "sea_lantern");
	}
}
