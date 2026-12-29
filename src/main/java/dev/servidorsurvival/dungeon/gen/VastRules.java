package dev.servidorsurvival.dungeon.gen;

import static dev.servidorsurvival.dungeon.gen.Num.smooth;

import dev.servidorsurvival.dungeon.gen.LandRule.Beast;
import dev.servidorsurvival.dungeon.gen.LandRule.Landmark;
import dev.servidorsurvival.dungeon.gen.LandRule.Skin;

/** As sete terras gigantes. */
final class VastRules {
	private VastRules() {
	}

	static LandRule of(String type) {
		return switch (type) {
			case "arrancada" -> arrancada();
			case "mata" -> mata();
			case "serra" -> serra();
			case "vale" -> vale();
			case "cidade" -> cidade();
			case "corpo" -> corpo();
			case "fundo" -> fundo();
			default -> throw new IllegalArgumentException("Terra desconhecida: " + type);
		};
	}

	private static double river(Vast land, int x, int z, double deep, double width) {
		return -deep * (1 - smooth(width * 0.55, width * 1.5, Math.abs(Noise.at(x / 38.0, 4, z / 38.0, land.seed + 9) - 0.5)));
	}

	private static void trunk(Paint paint, int x, int y, int z, Rng rng, int zone, double r, int tall, int roots) {
		Flora.Wood wood = switch (zone % 3) {
			case 0 -> new Flora.Wood("dark_oak_wood", "dark_oak_leaves");
			case 1 -> new Flora.Wood("jungle_wood", "mossy_cobblestone", "jungle_leaves", null);
			default -> new Flora.Wood("pale_oak_wood", "pale_oak_leaves");
		};
		Flora.giant(paint, x, y, z, rng, wood, tall, r, roots, 1, 11);
	}

	private static LandRule arrancada() {
		LandRule rule = new LandRule();
		rule.mode = "vazio";
		rule.flame = "soul_campfire";
		rule.cell = 150;
		rule.radius = 69;
		rule.packs = 10;
		rule.arena = 26;
		rule.above = 26;
		rule.below = 34;
		rule.rise = 5;
		rule.blocked = new double[][] {{0.5, 0.5, 26}};
		rule.beast = new Beast("meio", 4);
		rule.relief = (land, x, z, zone) -> zone % 3 == 1 ? -5 * (1 - smooth(1.2, 3.4, Math.abs(((x + z * 0.7 + Noise.at(x / 14.0, 1, z / 14.0, 5) * 8) % 27 + 27) % 27 - 13))) : 0;
		rule.skins = new Skin[] {
				new Skin(Mix.of("grass_block", 6, "podzol", 2, "coarse_dirt", 1),
						Mix.of("dirt"), Mix.of("stone", 5, "andesite", 1, "deepslate", 1),
						Mix.of("stone", 5, "andesite", 1, "deepslate", 1), null,
						Mix.of("dirt_path", 4, "coarse_dirt", 2)),
				new Skin(Mix.of("obsidian", 2, "blackstone", 3, "coarse_dirt", 3, "purple_terracotta", 1),
						Mix.of("blackstone", 3, "obsidian", 1), Mix.of("deepslate", 4, "obsidian", 2, "crying_obsidian", 1),
						Mix.of("deepslate", 4, "obsidian", 2, "crying_obsidian", 1), null,
						Mix.of("gravel", 3, "coarse_dirt", 2)),
				new Skin(Mix.of("coarse_dirt", 3, "gravel", 2, "podzol", 2),
						Mix.of("dirt"), Mix.of("deepslate", 3, "stone", 3, "tuff", 1),
						Mix.of("deepslate", 3, "stone", 3, "tuff", 1), null,
						Mix.of("polished_deepslate", 2, "gravel", 3))};
		rule.marks = new Landmark[] {new Landmark("monolitos", 11), new Landmark("dedo", 12), new Landmark("torrePartida", 9)};
		rule.styles = new String[][] {{"ruina", "toca"}, {"torre", "ruina"}, {"ruina", "torre"}};
		rule.post = Flora.lamp("polished_blackstone_wall", "soul_lantern");
		rule.growth = VastGrowth::torn;
		return rule;
	}

	private static LandRule mata() {
		LandRule rule = new LandRule();
		rule.liquid = "water";
		rule.cell = 154;
		rule.radius = 71;
		rule.packs = 11;
		rule.arena = 24;
		rule.above = 36;
		rule.hills = 5;
		rule.tall = 20;
		rule.jump = 11;
		rule.postStep = 30;
		rule.beast = new Beast("fundo", 9);
		rule.relief = (land, x, z, zone) -> river(land, x, z, 6, 0.035);
		rule.skins = new Skin[] {
				new Skin(Mix.of("podzol", 4, "moss_block", 3, "coarse_dirt", 1),
						Mix.of("dirt"), Mix.of("stone"),
						Mix.of("stone", 4, "mossy_cobblestone", 3, "tuff", 1), Mix.of("moss_block", 3, "podzol", 2),
						Mix.of("coarse_dirt", 3, "rooted_dirt", 2, "podzol", 1)),
				new Skin(Mix.of("moss_block", 5, "mycelium", 2, "podzol", 1),
						Mix.of("dirt"), Mix.of("stone"),
						Mix.of("mossy_cobblestone", 4, "stone", 3), Mix.of("moss_block"),
						Mix.of("rooted_dirt", 3, "coarse_dirt", 2)),
				new Skin(Mix.of("pale_moss_block", 5, "podzol", 1, "gravel", 1),
						Mix.of("dirt"), Mix.of("stone"),
						Mix.of("tuff", 3, "stone", 3, "andesite", 2), Mix.of("pale_moss_block"),
						Mix.of("gravel", 3, "coarse_dirt", 1))};
		rule.marks = new Landmark[] {new Landmark("troncoCaido", 13), new Landmark("cogumelos", 11), new Landmark("gaiolas", 10)};
		rule.styles = new String[][] {{"tronco", "toca"}, {"tronco", "ruina"}, {"tronco", "ruina"}};
		rule.post = Flora.lamp("dark_oak_fence", "lantern");
		rule.tree = VastRules::trunk;
		rule.growth = VastGrowth::forest;
		return rule;
	}

	private static LandRule serra() {
		LandRule rule = new LandRule();
		rule.liquid = "packed_ice";
		rule.cell = 154;
		rule.radius = 71;
		rule.packs = 10;
		rule.arena = 26;
		rule.above = 40;
		rule.hills = 6;
		rule.rise = 4;
		rule.tall = 22;
		rule.jump = 12;
		rule.postStep = 22;
		rule.blocked = new double[][] {{0.5, 0.5, 34}};
		rule.beast = new Beast("meio", 24);
		rule.relief = (land, x, z, zone) -> river(land, x, z, 6, zone % 3 == 1 ? 0.09 : 0.03);
		rule.skins = new Skin[] {
				new Skin(Mix.of("snow_block", 8, "packed_ice", 0.4),
						Mix.of("snow_block"), Mix.of("stone"),
						Mix.of("stone", 5, "andesite", 3, "snow_block", 2), Mix.of("snow_block"),
						Mix.of("gravel", 3, "cobblestone", 2, "snow_block", 1)),
				new Skin(Mix.of("snow_block", 6, "packed_ice", 2),
						Mix.of("gravel"), Mix.of("stone"),
						Mix.of("stone", 3, "packed_ice", 3, "snow_block", 2), Mix.of("snow_block"),
						Mix.of("cobblestone", 3, "snow_block", 2)),
				new Skin(Mix.of("snow_block", 4, "packed_ice", 2, "calcite", 1),
						Mix.of("packed_ice"), Mix.of("stone"),
						Mix.of("packed_ice", 4, "blue_ice", 2, "stone", 3), Mix.of("snow_block"),
						Mix.of("gravel", 2, "stone", 3))};
		rule.marks = new Landmark[] {new Landmark("salao", 15), new Landmark("mamute", 15), new Landmark("runas", 11)};
		rule.styles = new String[][] {{"cabana", "toca"}, {"iglu", "cabana"}, {"toca", "torre"}};
		rule.post = Flora::brazier;
		rule.growth = VastGrowth::range;
		return rule;
	}

	private static LandRule vale() {
		LandRule rule = new LandRule();
		rule.liquid = "lava";
		rule.areas = 5;
		rule.cell = 142;
		rule.radius = 65;
		rule.places = 4;
		rule.arena = 24;
		rule.above = 42;
		rule.rise = 2;
		rule.tall = 22;
		rule.blocked = new double[][] {{0.5, 0.5, 27}};
		rule.beast = new Beast("meio", 24);
		rule.relief = (land, x, z, zone) -> river(land, x, z, 6, 0.028);
		rule.skins = new Skin[] {
				new Skin(Mix.of("gravel", 3, "blackstone", 3, "smooth_basalt", 3, "gray_concrete_powder", 2),
						Mix.of("blackstone"), Mix.of("basalt"),
						Mix.of("blackstone", 4, "basalt", 3, "smooth_basalt", 2, "magma_block", 0.25), null,
						Mix.of("polished_blackstone_bricks", 3, "gravel", 2, "cracked_polished_blackstone_bricks", 1))};
		rule.marks = new Landmark[] {new Landmark("muralha", 10), new Landmark("olhoMorto", 12), new Landmark("chifres", 11), new Landmark("muralha", 10), new Landmark("olhoMorto", 12)};
		rule.styles = new String[][] {{"torre", "ruina"}, {"templo", "torre"}, {"toca", "torre"}};
		rule.post = Flora.lamp("polished_blackstone_wall", "lantern");
		rule.growth = VastGrowth::valley;
		return rule;
	}

	private static LandRule cidade() {
		LandRule rule = new LandRule();
		rule.areas = 5;
		rule.cell = 142;
		rule.radius = 65;
		rule.places = 4;
		rule.arena = 26;
		rule.above = 38;
		rule.hills = 2;
		rule.bumps = 0.8;
		rule.rise = 2;
		rule.tall = 7;
		rule.beast = new Beast("meio", 62);
		rule.skins = new Skin[] {
				new Skin(Mix.of("cobblestone", 3, "gravel", 3, "coarse_dirt", 3, "gray_concrete_powder", 2),
						Mix.of("dirt"), Mix.of("stone"),
						Mix.of("deepslate_bricks", 5, "cracked_deepslate_bricks", 3, "cobbled_deepslate", 2), Mix.of("polished_deepslate"),
						Mix.of("cobblestone", 3, "polished_andesite", 2, "gravel", 1))};
		rule.marks = new Landmark[] {new Landmark("torrePartida", 9), new Landmark("estatua", 9), new Landmark("catedral", 15), new Landmark("estatua", 9), new Landmark("catedral", 15)};
		rule.styles = new String[][] {{"capela", "ruina"}, {"torre", "capela"}, {"ruina", "torre"}};
		rule.post = Flora.lamp("cobblestone_wall", "lantern");
		rule.growth = VastGrowth::city;
		return rule;
	}

	private static LandRule corpo() {
		LandRule rule = new LandRule();
		rule.mode = "corpo";
		rule.sky = "closed";
		rule.liquid = "lava";
		rule.flame = "shroomlight";
		rule.areas = 5;
		rule.cell = 150;
		rule.radius = 69;
		rule.arena = 30;
		rule.above = 24;
		rule.hills = 5;
		rule.beast = new Beast("arena", 20);
		rule.relief = (land, x, z, zone) -> zone % 5 == 2 ? river(land, x, z, 7, 0.075) : river(land, x, z, 5, 0.022);
		rule.skins = new Skin[] {
				new Skin(Mix.of("nether_wart_block", 3, "red_terracotta", 3, "netherrack", 2),
						Mix.of("netherrack"), Mix.of("netherrack"),
						Mix.of("nether_wart_block", 4, "red_terracotta", 3, "netherrack", 2, "magma_block", 0.3), null,
						Mix.of("bone_block", 3, "packed_mud", 2, "red_nether_bricks", 1)),
				new Skin(Mix.of("crimson_nylium", 4, "pink_terracotta", 2, "red_terracotta", 2),
						Mix.of("netherrack"), Mix.of("netherrack"),
						Mix.of("pink_terracotta", 3, "red_terracotta", 3, "nether_wart_block", 2), null,
						Mix.of("bone_block", 2, "packed_mud", 3)),
				new Skin(Mix.of("yellow_terracotta", 2, "orange_terracotta", 3, "red_terracotta", 2),
						Mix.of("orange_terracotta"), Mix.of("netherrack"),
						Mix.of("orange_terracotta", 3, "red_terracotta", 3, "magma_block", 0.8), null,
						Mix.of("bone_block", 3, "dripstone_block", 2)),
				new Skin(Mix.of("packed_mud", 3, "dripstone_block", 3, "bone_block", 2),
						Mix.of("dripstone_block"), Mix.of("dripstone_block"),
						Mix.of("bone_block", 3, "white_terracotta", 3, "dripstone_block", 3), null,
						Mix.of("red_terracotta", 3, "netherrack", 2)),
				new Skin(Mix.of("blackstone", 3, "nether_wart_block", 3, "magma_block", 0.5),
						Mix.of("blackstone"), Mix.of("blackstone"),
						Mix.of("blackstone", 4, "nether_wart_block", 3, "magma_block", 0.7), null,
						Mix.of("bone_block", 3, "polished_blackstone", 2))};
		rule.marks = new Landmark[] {new Landmark("costelas", 14), new Landmark("coluna", 10), new Landmark("dentes", 10), new Landmark("costelas", 14), new Landmark("coluna", 10)};
		rule.styles = new String[][] {{"orgao", "toca"}, {"orgao"}, {"orgao", "domo"}, {"domo", "orgao"}, {"orgao", "torre"}};
		rule.post = Flora.lamp("bone_block", "shroomlight");
		rule.growth = VastGrowth::body;
		return rule;
	}

	private static LandRule fundo() {
		LandRule rule = new LandRule();
		rule.ceiling = "water";
		rule.flame = "sea_lantern";
		rule.areas = 5;
		rule.cell = 152;
		rule.radius = 70;
		rule.packs = 10;
		rule.arena = 26;
		rule.above = 34;
		rule.hills = 5;
		rule.tall = 22;
		rule.blocked = new double[][] {{0.5, 0.5, 40}};
		rule.beast = new Beast("meio", -4);
		rule.skins = new Skin[] {
				new Skin(Mix.of("sand", 5, "gravel", 2, "clay", 1),
						Mix.of("sandstone"), Mix.of("stone"),
						Mix.of("prismarine", 3, "dark_prismarine", 3, "tuff", 2), null,
						Mix.of("prismarine_bricks", 3, "gravel", 2)),
				new Skin(Mix.of("moss_block", 3, "sand", 3, "gravel", 1),
						Mix.of("sandstone"), Mix.of("stone"),
						Mix.of("dark_prismarine", 4, "prismarine", 2), null,
						Mix.of("prismarine_bricks", 3, "sand", 1)),
				new Skin(Mix.of("sand", 3, "prismarine", 2, "gravel", 2),
						Mix.of("sandstone"), Mix.of("stone"),
						Mix.of("prismarine_bricks", 3, "dark_prismarine", 3, "prismarine", 2), null,
						Mix.of("dark_prismarine", 3, "prismarine_bricks", 3)),
				new Skin(Mix.of("gravel", 4, "clay", 2, "tuff", 2),
						Mix.of("tuff"), Mix.of("deepslate"),
						Mix.of("deepslate", 3, "dark_prismarine", 3, "tuff", 2), null,
						Mix.of("prismarine_bricks", 3, "gravel", 1)),
				new Skin(Mix.of("smooth_basalt", 3, "blackstone", 3, "sculk", 1),
						Mix.of("blackstone"), Mix.of("deepslate"),
						Mix.of("deepslate", 4, "blackstone", 3, "sculk", 1), null,
						Mix.of("dark_prismarine", 3, "gravel", 1))};
		rule.marks = new Landmark[] {new Landmark("navio", 15), new Landmark("baleia", 15), new Landmark("colunas", 12), new Landmark("navio", 15), new Landmark("baleia", 15)};
		rule.styles = new String[][] {{"domo", "templo"}, {"domo", "toca"}, {"templo", "domo"}, {"templo", "ruina"}, {"torre", "domo"}};
		rule.post = Flora.lamp("prismarine_wall", "sea_lantern");
		rule.growth = VastGrowth::abyss;
		return rule;
	}
}
