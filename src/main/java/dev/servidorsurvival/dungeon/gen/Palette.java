package dev.servidorsurvival.dungeon.gen;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/** Número de cada bloco dentro das plantas, com o que a geração precisa saber dele: barra o passo, tapa a vista. */
public final class Palette {
	public static final int VOID = 0;
	public static final int AIR = 1;

	private static final Pattern CARPET = Pattern.compile("carpet$|^snow$|^pink_petals$|^leaf_litter$|^wildflowers$|^lily_pad$|pressure_plate$|^rail$|_rail$|^resin_clump$|^sculk_vein$|^glow_lichen$");
	private static final Pattern THIN = Pattern.compile("_chain$|lantern$|torch$|candle$");
	private static final Pattern PLANT = Pattern.compile("^(cobweb|short_grass|fern|dead_bush|bush|short_dry_grass|tall_dry_grass|firefly_bush|sweet_berry_bush|.*_fungus|.*_roots|nether_sprouts|.*_tulip|poppy|dandelion|allium|azure_bluet|cornflower|oxeye_daisy|lily_of_the_valley|blue_orchid|wither_rose|open_eyeblossom|closed_eyeblossom|torchflower|brown_mushroom|red_mushroom|amethyst_cluster|sulfur_spike|pointed_dripstone|.*_coral|.*_coral_fan|seagrass|kelp|vine|cave_vines|weeping_vines|twisting_vines|pale_hanging_moss|fire|soul_fire|sugar_cane|nether_wart|sea_pickle|spore_blossom|hanging_roots|big_dripleaf)$");
	private static final Pattern PARTIAL = Pattern.compile("_stairs$|_slab$|_bars$|_pane$|_fence$|_wall$|^(end_rod|lightning_rod|bamboo|chorus_plant|anvil|bell|brewing_stand|decorated_pot|flower_pot|skeleton_skull|wither_skeleton_skull|dragon_head|heavy_core|turtle_egg|sniffer_egg|lever|grindstone|copper_golem_statue|conduit|dried_ghast)$");
	private static final Pattern CLEAR = Pattern.compile("glass|^ice$|^slime_block$|^honey_block$|leaves$|grate$|^spawner$|^trial_spawner$|^vault$|^scaffolding$|^mangrove_roots$");
	private static final Set<String> FULL = Set.of("muddy_mangrove_roots", "mangrove_roots", "red_mushroom_block", "brown_mushroom_block", "sea_lantern", "jack_o_lantern");

	private static final Map<String, Integer> INDEX = new ConcurrentHashMap<>();
	private static volatile String[] names = {"void", "air"};
	private static volatile boolean[] solid = {false, false};
	private static volatile boolean[] opaque = {false, false};

	static {
		INDEX.put("void", VOID);
		INDEX.put("air", AIR);
	}

	private Palette() {
	}

	public static int of(String name) {
		Integer known = INDEX.get(name);
		return known != null ? known : register(name);
	}

	private static synchronized int register(String name) {
		Integer known = INDEX.get(name);
		if (known != null) {
			return known;
		}
		boolean fluid = name.equals("water") || name.equals("lava");
		boolean full = FULL.contains(name);
		boolean partial = !full && PARTIAL.matcher(name).find();
		boolean soft = !full && !partial && (CARPET.matcher(name).find() || THIN.matcher(name).find() || PLANT.matcher(name).find());
		int index = names.length;
		solid = append(solid, !fluid && !soft);
		opaque = append(opaque, !fluid && !soft && !partial && !CLEAR.matcher(name).find());
		String[] longer = java.util.Arrays.copyOf(names, index + 1);
		longer[index] = name;
		names = longer;
		INDEX.put(name, index);
		return index;
	}

	private static boolean[] append(boolean[] list, boolean value) {
		boolean[] longer = java.util.Arrays.copyOf(list, list.length + 1);
		longer[list.length] = value;
		return longer;
	}

	public static String name(int index) {
		return names[index];
	}

	public static int size() {
		return names.length;
	}

	public static boolean solid(int index) {
		return solid[index];
	}

	public static boolean opaque(int index) {
		return opaque[index];
	}
}
