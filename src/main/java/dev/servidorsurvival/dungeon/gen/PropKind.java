package dev.servidorsurvival.dungeon.gen;

import java.util.Map;

/** Aparência e resistência de cada objeto. `use` abre pelo botão de usar; `hp` quebra com golpes. */
public record PropKind(String block, boolean solid, boolean use, int hp, boolean floor, int height, boolean post) {
	public static final Map<String, PropKind> ALL = Map.ofEntries(
			Map.entry("portal", used("crying_obsidian", false)),
			Map.entry("bau", used("chest", true)),
			Map.entry("pedestal", used("lodestone", true)),
			Map.entry("totem", broken("trial_spawner", 60)),
			Map.entry("nucleo", new PropKind("beacon", true, false, 0, false, 0, false)),
			Map.entry("calice", used("cauldron", true)),
			Map.entry("alavanca", used("lever", false)),
			Map.entry("sino", used("bell", true)),
			Map.entry("braseiro", used("campfire", true)),
			Map.entry("bloco", used("chiseled_stone_bricks", true)),
			Map.entry("placa", new PropKind("heavy_weighted_pressure_plate", false, false, 0, false, 0, false)),
			Map.entry("fonte", used("water_cauldron", true)),
			Map.entry("banca", used("barrel", true)),
			Map.entry("altar", used("enchanting_table", true)),
			Map.entry("selo", used("respawn_anchor", true)),
			Map.entry("fenda", new PropKind("sculk_shrieker", false, false, 0, false, 0, false)),
			Map.entry("lanterna", new PropKind("soul_lantern", true, false, 12, false, 0, true)),
			Map.entry("seiva", ground("slime_block")),
			Map.entry("fogueira", used("campfire", true)),
			Map.entry("coracao", broken("creaking_heart", 24)),
			Map.entry("caldeirao", used("cauldron", true)),
			Map.entry("alarme", used("bell", true)),
			Map.entry("esporo", broken("shroomlight", 6)),
			Map.entry("bolhas", ground("magma_block")),
			Map.entry("comporta", used("lever", false)),
			Map.entry("nivel", used("lever", false)),
			Map.entry("folha", ground("big_dripleaf")),
			Map.entry("geiser", ground("potent_sulfur")),
			Map.entry("ouro", used("gold_block", true)),
			Map.entry("cristal", new PropKind("amethyst_block", false, false, 5, false, 5, false)),
			Map.entry("relogio", used("lever", false)),
			Map.entry("trilho", ground("rail")),
			Map.entry("passagem", used("crying_obsidian", false)));

	private static PropKind used(String block, boolean solid) {
		return new PropKind(block, solid, true, 0, false, 0, false);
	}

	private static PropKind broken(String block, int hp) {
		return new PropKind(block, true, false, hp, false, 0, false);
	}

	private static PropKind ground(String block) {
		return new PropKind(block, false, false, 0, true, 0, false);
	}

	public static PropKind of(String type) {
		return ALL.get(type);
	}
}
