package dev.servidorsurvival.dungeon.gen;

import static dev.servidorsurvival.dungeon.gen.Num.DIRS;
import static dev.servidorsurvival.dungeon.gen.Num.PI;
import static dev.servidorsurvival.dungeon.gen.Num.atan2;
import static dev.servidorsurvival.dungeon.gen.Num.cos;
import static dev.servidorsurvival.dungeon.gen.Num.floor;
import static dev.servidorsurvival.dungeon.gen.Num.hypot;
import static dev.servidorsurvival.dungeon.gen.Num.round;
import static dev.servidorsurvival.dungeon.gen.Num.sin;
import static dev.servidorsurvival.dungeon.gen.Shape.ball;
import static dev.servidorsurvival.dungeon.gen.Shape.limb;
import static dev.servidorsurvival.dungeon.gen.Shape.p;
import static dev.servidorsurvival.dungeon.gen.Shape.radii;
import static dev.servidorsurvival.dungeon.gen.Shape.tube;
import static dev.servidorsurvival.dungeon.gen.Vast.WALL;

/** Construções que trancam: por dentro são salas, por fora precisam aparecer de longe. */
final class VastStyles {
	private static final Mix CABIN = Mix.of("spruce_planks");
	private static final Mix IGLOO = Mix.of("snow_block", 5, "packed_ice", 2);

	private interface Test {
		boolean at(double distance, int rise, int dx, int dz);
	}

	private VastStyles() {
	}

	/** Quantos blocos a mais a construção ocupa em volta da parede. */
	static int extra(String style) {
		return switch (style) {
			case "toca" -> 4;
			case "tronco", "orgao" -> 3;
			case "templo" -> 2;
			case "iglu", "domo" -> 1;
			default -> 0;
		};
	}

	/** Formato obrigatório da sala, ou nada quando qualquer um serve. */
	static String shape(String style) {
		return switch (style) {
			case "torre", "tronco", "iglu", "domo", "orgao" -> "circle";
			case "templo", "capela", "cabana" -> "rect";
			default -> null;
		};
	}

	static Mix wall(String style) {
		return style.equals("cabana") ? CABIN : style.equals("iglu") ? IGLOO : null;
	}

	private static Shape.Material from(Vast land, Mix mix) {
		return (x, y, z, depth) -> land.pick(mix, x, y, z);
	}

	private static void shell(Room room, Paint paint, int high, Shape.Material material, Test test) {
		int far = room.foot + 1, base = room.y + room.h + 2;
		for (int y = base; y < base + high; y++) {
			for (int dz = -far; dz <= far; dz++) {
				for (int dx = -far; dx <= far; dx++) {
					if (test.at(Vast.wallDistance(room, dx, dz), y - base, dx, dz)) {
						paint.put(room.x + dx, y, room.z + dz, material.at(room.x + dx, y, room.z + dz, 0));
					}
				}
			}
		}
	}

	/** O que é esculpido antes de abrir o interior. */
	static void mass(Vast land, Room room, Paint paint) {
		switch (room.style) {
			case "toca" -> {
				LandRule.Skin skin = land.rule.skin(room.zone);
				int r = room.foot + 1;
				paint.fill(Shape.of(room.x - r, room.y - 4, room.z - r, room.x + r, room.y + room.h + 7, room.z + r,
						(x, y, z) -> (hypot((x - room.x) / r, (z - room.z) / r, Math.max(0, y - room.y + 2) / (room.h + 8)) - 1) * r + Noise.at(x / 6, y / 6, z / 6, land.seed) * 3 - 1),
						(x, y, z, depth) -> land.pick(depth > -1.3 ? skin.top() : skin.sub(), x, y, z));
			}
			case "tronco" -> land.rule.tree.raise(paint, room.x, room.y, room.z, land.rng.fork("tronco" + room.id), room.zone, room.rx + WALL + 1.5, 34, 8);
			case "templo" -> {
				for (int y = -4; y < 2; y++) {
					for (int z = -room.foot; z <= room.foot; z++) {
						for (int x = -room.foot; x <= room.foot; x++) {
							int ring = Math.max(Math.abs(x), Math.abs(z));
							if (ring <= room.foot - Math.max(0, y) && (y < 0 || ring > room.rx)) {
								paint.put(room.x + x, room.y + y, room.z + z, land.pick(land.type.theme.floor, room.x + x, y, room.z + z));
							}
						}
					}
				}
			}
			case "orgao" -> {
				double r = room.foot;
				paint.fill(ball(room.x, room.y + room.h * 0.35, room.z, r, room.h + 3, r), from(land, land.type.theme.wall));
				for (int k = 0; k < 7; k++) {
					double a = k / 7.0 * PI * 2 + 0.4;
					double[][] points = {{-3, r + 1}, {6, r + 1.5}, {room.h + 2, r * 0.72}, {room.h + 5, 2}};
					for (int i = 0; i < points.length; i++) {
						points[i] = p(room.x + sin(a) * points[i][1], room.y + points[i][0], room.z + cos(a) * points[i][1]);
					}
					paint.fill(tube(points, radii(1.4, 1.5, 1.2, 0.8), 5), "bone_block");
				}
				paint.fill(tube(new double[][] {{room.x, room.y + room.h + 2, room.z}, {room.x + 4, room.y + room.h + 12, room.z - 3}, {room.x - 2, room.y + room.h + 30, room.z + 4}}, radii(3, 2, 2.6), 6),
						from(land, land.type.theme.ceil));
			}
			default -> {
			}
		}
	}

	/** O que vai por cima, com a sala já aberta. */
	static void roof(Vast land, Room room, Paint paint, Mix walls) {
		Shape.Material wall = from(land, walls);
		switch (room.style) {
			case "ruina" -> shell(room, paint, 8, wall, (d, rise, dx, dz) -> d <= WALL && d > 0.8 && rise < Noise.at((room.x + dx) / 5.0, 1, (room.z + dz) / 5.0, land.seed) * 9 - 1 && (rise < 2 || (dx + dz) % 3 != 0));
			case "torre" -> tower(land, room, paint, wall);
			case "toca" -> {
				for (int k = 0; k < 5; k++) {
					double a = k * 1.3 + room.x;
					int r = room.rx + 2;
					paint.fill(limb(p(room.x + sin(a) * r, room.y + room.h - 1, room.z + cos(a) * r), p(room.x + sin(a) * (r + 3), room.y + room.h + 8 + k % 3 * 3, room.z + cos(a) * (r + 3)), 1.5, 0.4), land.type.theme.pillar);
				}
			}
			case "templo" -> temple(land, room, paint, wall);
			case "capela" -> chapel(land, room, paint, wall);
			case "cabana" -> cabin(room, paint, wall);
			case "iglu" -> igloo(room, paint);
			case "domo" -> dome(land, room, paint, wall);
			default -> {
			}
		}
	}

	private static void tower(Vast land, Room room, Paint paint, Shape.Material wall) {
		int accent = Palette.of(land.type.theme.accent);
		shell(room, paint, 24, (x, y, z, depth) -> (y - room.y) % 9 == 0 ? accent : wall.at(x, y, z, depth),
				(d, rise, dx, dz) -> rise < 9 ? d <= WALL - 1 && d > -2 : d <= WALL + 1.5 - (rise - 9) * 1.05 && d > -1.5 - (rise - 9) * 1.05);
		for (int k = 0; k < 6; k++) {
			double a = k / 6.0 * PI * 2;
			int r = room.rx + WALL, up = room.y + room.h;
			paint.fill(tube(new double[][] {{room.x + sin(a) * r, up + 8, room.z + cos(a) * r}, {room.x + sin(a) * (r + 4), up + 13, room.z + cos(a) * (r + 4)}, {room.x + sin(a) * (r + 2), up + 20, room.z + cos(a) * (r + 2)}},
					radii(1.6, 1.2, 0.4), 4), land.type.theme.accent);
		}
	}

	private static void temple(Vast land, Room room, Paint paint, Shape.Material wall) {
		int accent = Palette.of(land.type.theme.accent), r = room.rx + WALL;
		shell(room, paint, 14, (x, y, z, depth) -> (y - room.y) % 3 == 2 ? accent : wall.at(x, y, z, depth), (d, rise, dx, dz) -> d <= WALL - rise / 3 * 2.4 && d > -3 - rise / 3 * 2.4);
		for (int k = -r; k <= r; k += 4) {
			for (int[] c : new int[][] {{k, r + 1}, {k, -r - 1}, {r + 1, k}, {-r - 1, k}}) {
				for (int y = 0; y < room.h + 1; y++) {
					paint.put(room.x + c[0], room.y + y, room.z + c[1], land.type.theme.pillar);
				}
			}
		}
	}

	private static void chapel(Vast land, Room room, Paint paint, Shape.Material wall) {
		DungeonType.Theme theme = land.type.theme;
		int accent = Palette.of(theme.accent), pillar = Palette.of(theme.pillar), r = room.rx + WALL;
		boolean along = room.dir % 2 == 0;
		shell(room, paint, 16, (x, y, z, depth) -> (y - room.y) % 5 == 0 ? pillar : land.pick(theme.roof, x, y, z), (d, rise, dx, dz) -> {
			int side = Math.abs(along ? dz : dx), end = Math.abs(along ? dx : dz);
			double line = r + 1 - rise * 1.1;
			return end <= r && (Math.abs(side - line) < 1.1 || end > r - 2 && side < line) && Noise.at((room.x + dx) / 6.0, 4, (room.z + dz) / 6.0, land.seed) <= 0.62;
		});
		int tx = room.x - DIRS[room.dir][0] * (r - 2), tz = room.z - DIRS[room.dir][1] * (r - 2);
		for (int y = room.h; y < room.h + 26; y++) {
			for (int z = -3; z <= 3; z++) {
				for (int x = -3; x <= 3; x++) {
					int ring = Math.max(Math.abs(x), Math.abs(z));
					double wide = y < room.h + 17 ? 3 : 3 - (y - room.h - 17) * 0.4;
					if (ring > wide || ring <= wide - 1 && y <= room.h + 16) {
						continue;
					}
					boolean window = ring != 0 && (x == 0 || z == 0) && y > room.h + 11 && y < room.h + 15;
					paint.put(tx + x, room.y + y, tz + z, y > room.h + 16 ? accent : window ? Palette.AIR : wall.at(tx + x, room.y + y, tz + z, 0));
				}
			}
		}
	}

	private static void cabin(Room room, Paint paint, Shape.Material wall) {
		int r = room.rx + WALL;
		boolean along = room.dir % 2 == 0;
		double slope = 1.25;
		shell(room, paint, 20, wall, (d, rise, dx, dz) -> {
			int side = Math.abs(along ? dz : dx), end = Math.abs(along ? dx : dz);
			return end <= r - 1 && end > r - 3 && side * slope + rise < (r + 1) * slope;
		});
		String[] layers = {"spruce_planks", "snow_block"};
		for (int layer = 0; layer < 2; layer++) {
			double lift = layer * 1.7;
			shell(room, paint, 20, Shape.Material.of(layers[layer]), (d, rise, dx, dz) -> {
				int side = Math.abs(along ? dz : dx), end = Math.abs(along ? dx : dz);
				return end <= r + 1 && Math.abs(side * slope + rise - (r + 1) * slope - lift) < 0.9;
			});
		}
		double top = room.y + room.h + 2 + (r + 1) * slope;
		for (int end = -r - 1; end <= r + 1; end += 2 * r + 2) {
			for (int side = -1; side <= 1; side += 2) {
				double[] low = along ? p(room.x + end, top - 4, room.z + side * 3) : p(room.x + side * 3, top - 4, room.z + end);
				double[] high = along ? p(room.x + end, top + 4, room.z - side * 3) : p(room.x - side * 3, top + 4, room.z + end);
				paint.fill(limb(low, high, 0.8, 0.5), "stripped_spruce_wood");
			}
		}
	}

	private static void igloo(Room room, Paint paint) {
		double r = room.rx + WALL + 1.5, low = room.y + room.h * 0.35, tall = room.h * 0.65 + 9;
		int ice = Palette.of("packed_ice"), snow = Palette.of("snow_block");
		paint.fill(Shape.of(room.x - r, room.y - 2, room.z - r, room.x + r + 1, low + tall, room.z + r + 1,
				(x, y, z) -> hypot(x - room.x - 0.5, z - room.z - 0.5) < room.rx + 1.5 && y < room.y + room.h + 2 ? 1 : (hypot((x - room.x - 0.5) / r, (z - room.z - 0.5) / r, Math.max(0, y - low) / tall) - 1) * r),
				(x, y, z, depth) -> {
					double turn = atan2(z - room.z, x - room.x) * r + y / 3 % 2 * 2.5;
					return y % 3 == 0 || floor(turn) % 5 == 0 ? ice : snow;
				});
	}

	private static void dome(Vast land, Room room, Paint paint, Shape.Material wall) {
		int accent = Palette.of(land.type.theme.accent), r = room.rx + WALL + 1;
		paint.fill(Shape.of(room.x - r, room.y + room.h + 1, room.z - r, room.x + r + 1, room.y + room.h + 12, room.z + r + 1,
				(x, y, z) -> hypot((x - room.x - 0.5) / r, (z - room.z - 0.5) / r, (y - room.y - room.h) / 10) - 1),
				(x, y, z, depth) -> round(atan2(z - room.z, x - room.x) * 8 / PI * 2) % 4 == 0 ? accent : wall.at(x, y, z, depth));
		for (int k = 0; k < 8; k++) {
			double a = k / 8.0 * PI * 2;
			paint.fill(limb(p(room.x + sin(a) * r, room.y - 2, room.z + cos(a) * r), p(room.x + sin(a) * r, room.y + room.h + 3, room.z + cos(a) * r), 1.3, 1), land.type.theme.accent);
		}
	}
}
