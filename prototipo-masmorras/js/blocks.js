(function () {
	const D = globalThis.Dungeon;

	/** Formato de desenho e colisão de cada família de bloco. */
	const SHAPES = [
		[/_stairs$/, 'stairs'], [/_slab$/, 'slab'], [/carpet$|^snow$|^pink_petals$|^leaf_litter$|^wildflowers$|^lily_pad$|pressure_plate$|^rail$|_rail$|^resin_clump$|^sculk_vein$|^glow_lichen$/, 'carpet'],
		[/_bars$|_pane$/, 'pane'], [/_chain$/, 'chain'], [/lantern$/, 'lantern'], [/torch$/, 'torch'], [/candle$/, 'candle'],
		[/_fence$|_wall$/, 'post'], [/^(end_rod|lightning_rod|bamboo|chorus_plant)$/, 'post'],
		[/^(cobweb|short_grass|fern|dead_bush|bush|short_dry_grass|tall_dry_grass|firefly_bush|sweet_berry_bush|.*_fungus|.*_roots|nether_sprouts|.*_tulip|poppy|dandelion|allium|azure_bluet|cornflower|oxeye_daisy|lily_of_the_valley|blue_orchid|wither_rose|open_eyeblossom|closed_eyeblossom|torchflower|brown_mushroom|red_mushroom|amethyst_cluster|sulfur_spike|pointed_dripstone|.*_coral|.*_coral_fan|seagrass|kelp|vine|cave_vines|weeping_vines|twisting_vines|pale_hanging_moss|fire|soul_fire|sugar_cane|nether_wart|sea_pickle|spore_blossom|hanging_roots|big_dripleaf)$/, 'cross'],
		[/^(anvil|bell|brewing_stand|decorated_pot|flower_pot|skeleton_skull|wither_skeleton_skull|dragon_head|heavy_core|turtle_egg|sniffer_egg|lever|grindstone|copper_golem_statue|conduit|dried_ghast)$/, 'small'],
	];
	const FULL_EXCEPTIONS = new Set(['muddy_mangrove_roots', 'mangrove_roots', 'red_mushroom_block', 'brown_mushroom_block', 'sea_lantern', 'jack_o_lantern']);
	const SOFT = new Set(['carpet', 'chain', 'lantern', 'torch', 'candle', 'cross']);
	const LIGHT = {
		lantern: 15, soul_lantern: 10, copper_lantern: 15, torch: 14, soul_torch: 10, copper_torch: 14, redstone_torch: 7, sea_lantern: 15, glowstone: 15, shroomlight: 15,
		ochre_froglight: 15, verdant_froglight: 15, pearlescent_froglight: 15, jack_o_lantern: 15, magma_block: 5, crying_obsidian: 10, end_rod: 14, campfire: 15,
		soul_campfire: 10, fire: 15, soul_fire: 10, candle: 9, lava: 15, amethyst_cluster: 5, glow_lichen: 7, cave_vines: 10, redstone_lamp: 15, copper_bulb: 15,
		waxed_copper_bulb: 15, beacon: 15, respawn_anchor: 11, sculk_catalyst: 6, open_eyeblossom: 6, creaking_heart: 5, conduit: 15, sea_pickle: 8, end_portal: 15,
		firefly_bush: 6, trial_spawner: 6, vault: 8, enchanting_table: 7, end_gateway: 15, torchflower: 5, furnace: 9, blast_furnace: 9, spore_blossom: 5,
	};
	const TRANSPARENT = /glass|^ice$|^slime_block$|^honey_block$|leaves$|grate$|^spawner$|^trial_spawner$|^vault$|^scaffolding$|^mangrove_roots$/;

	const list = [{ id: 'void', shape: 'void', solid: false, opaque: false, light: 0 }, { id: 'air', shape: 'air', solid: false, opaque: false, light: 0 }];
	const index = new Map([['void', 0], ['air', 1]]);

	function shapeOf(id) {
		if (id === 'water' || id === 'lava') return 'fluid';
		if (FULL_EXCEPTIONS.has(id)) return 'cube';
		for (const [pattern, shape] of SHAPES) {
			if (pattern.test(id)) return shape;
		}
		return 'cube';
	}

	const B = D.Blocks = {
		VOID: 0,
		AIR: 1,
		list,

		get(id) {
			let i = index.get(id);
			if (i === undefined) {
				const shape = shapeOf(id);
				i = list.length;
				list.push({
					id, shape,
					solid: shape !== 'fluid' && !SOFT.has(shape),
					opaque: shape === 'cube' && !TRANSPARENT.test(id),
					light: LIGHT[id] ?? 0,
				});
				index.set(id, i);
			}
			return i;
		},

		id: (i) => list[i].id,
		solid: (i) => list[i].solid,
		opaque: (i) => list[i].opaque,
	};
})();
