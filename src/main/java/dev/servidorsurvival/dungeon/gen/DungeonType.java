package dev.servidorsurvival.dungeon.gen;

import java.util.List;
import java.util.Map;

/** Um tipo de masmorra, lido do arquivo de tipos. Os nomes dos campos são os do arquivo. */
public final class DungeonType {
	public record Mechanic(String id, String name, String danger, String trick) {
	}

	public record Boss(String name, String mob, double scale, List<String> attacks, String text) {
	}

	/** Enfeite com peso e, quando precisa, os blocos que usa. */
	public record Decor(String id, double weight, List<String> blocks) {
		String block() {
			return blocks.getFirst();
		}
	}

	public static final class Theme {
		public Mix floor, wall, ceil, path, bridge, base, roof;
		public String stairs, pillar, accent, light, lightMode, post, nicheLight, fog, sky, liquid;
		public int ambient;
		public boolean flooded;
		public double islandDepth = 0.8;
		public Map<String, String> tint = Map.of();
		public List<Decor> decor = List.of();
	}

	public String id;
	public String name;
	public String form;
	public String dimension;
	public List<String> biomes = List.of();
	public String pitch;
	public Mechanic mechanic;
	public Theme theme;
	public Map<String, List<String>> mobs;
	public Map<String, Double> rooms = Map.of();
	public Boss boss;
	public String rarity;
	public String portal;
	public int week = 1;
	public double minutes;
	public List<String> areas = List.of();
	Forms.Params params;

	public boolean vast() {
		return portal != null;
	}
}
