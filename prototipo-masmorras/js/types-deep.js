(function () {
	const D = globalThis.Dungeon;

	D.Types.push(
		{
			id: 'mangue', name: 'Raízes Afogadas', form: 'raizes', dimension: 'overworld', biomes: ['mangrove_swamp'],
			pitch: 'As raízes bebem o rio por uma ponta e devolvem por outra.',
			mechanic: { id: 'waterLevel', name: 'O nível da água', danger: 'Parte das salas está alagada e cheia de afogados.', trick: 'As alavancas mudam o nível em três alturas. Seque para lutar, encha para alcançar o alto.', from: 'Zelda: Ocarina of Time (Templo da Água)' },
			theme: {
				floor: [['mud', 4], ['muddy_mangrove_roots', 2], ['moss_block', 1]], wall: [['muddy_mangrove_roots', 3], ['mangrove_wood', 3], ['mud', 1]], ceil: [['mangrove_wood', 3], ['muddy_mangrove_roots', 2]], stairs: 'mangrove_stairs', pillar: 'mangrove_log', accent: 'stripped_mangrove_wood',
				light: ['verdant_froglight', 'embed'], fog: '#1c2a1e', ambient: 4, liquid: 'water', tint: { grass: '#6a7039', leaves: '#8db127', water: '#3a7a6a' },
				decor: [['roots', 4], ['hanging', 2, 'hanging_roots'], ['plants', 2, ['fern', 'brown_mushroom']], ['carpetPatch', 2, 'moss_carpet']],
			},
			mobs: { melee: ['drowned', 'slime'], ranged: ['bogged'], swarm: ['cave_spider', 'silverfish'], brute: ['drowned', 'creaking'], special: ['witch'] },
		},
		{
			id: 'saqueadores', name: 'Fortaleza dos Saqueadores', form: 'fortaleza', dimension: 'overworld', biomes: ['windswept_hills', 'windswept_gravelly_hills', 'windswept_forest'],
			pitch: 'Um sino, duzentos ouvidos.',
			mechanic: { id: 'alarm', name: 'O alarme', danger: 'O sentinela corre até o sino. Se tocar, chega uma onda a mais.', trick: 'Derrube o sentinela primeiro, ou chegue ao sino antes e toque você: eles vão para a porta errada.', from: 'Metal Gear, Far Cry' },
			theme: {
				floor: [['cobblestone', 3], ['stone_bricks', 3], ['dark_oak_planks', 1]], wall: [['cobblestone', 4], ['stone_bricks', 3]], ceil: 'dark_oak_planks', base: 'polished_andesite', stairs: 'cobblestone_stairs', pillar: 'dark_oak_log', accent: 'gray_wool',
				light: ['torch', 'floor'], fog: '#20262b', ambient: 5, decor: [['barrels', 3], ['banners', 3, 'white_wool'], ['cages', 2], ['tables', 2], ['dummies', 2]],
			},
			mobs: { melee: ['vindicator'], ranged: ['pillager', 'pillager'], swarm: ['vex', 'wolf'], brute: ['ravager'], special: ['evoker', 'illusioner'] },
		},
		{
			id: 'micelio', name: 'Reino do Micélio', form: 'colonia', dimension: 'overworld', biomes: ['mushroom_fields'],
			pitch: 'Na ilha onde nenhum monstro nasce, eles brotam embaixo.',
			mechanic: { id: 'spores', name: 'Esporos', danger: 'Os bolsões de esporos estouram e curam os mobs por perto.', trick: 'Estoure um bolsão com flecha antes da luta: sem mobs por perto, a cura vai para você.', from: 'The Last of Us, Hollow Knight' },
			theme: {
				floor: [['mycelium', 5], ['dirt', 1], ['mushroom_stem', 1]], wall: [['mushroom_stem', 3], ['brown_mushroom_block', 3], ['dirt', 1]], ceil: [['red_mushroom_block', 3], ['brown_mushroom_block', 2]], stairs: 'birch_stairs', pillar: 'mushroom_stem', accent: 'red_mushroom_block',
				light: ['shroomlight', 'embed'], fog: '#2a1f2c', ambient: 5, decor: [['mushroomGiant', 5], ['plants', 4, ['red_mushroom', 'brown_mushroom']], ['sporePods', 2]],
			},
			mobs: { melee: ['zombie', 'slime'], ranged: ['bogged'], swarm: ['silverfish', 'endermite'], brute: ['mooshroom'], special: ['creeper', 'witch'] },
		},
		{
			id: 'monumento', name: 'Monumento Afundado', form: 'cubo', dimension: 'overworld', biomes: ['ocean', 'deep_ocean', 'cold_ocean', 'deep_cold_ocean'],
			pitch: 'Câmaras iguais, empilhadas no escuro. O mar decide qual delas é a saída.',
			mechanic: { id: 'breath', name: 'Fôlego', danger: 'Tudo está debaixo d’água e o fôlego acaba.', trick: 'As colunas de bolhas devolvem o ar e empurram para cima. Nade para lutar em três dimensões.', from: 'Zelda, Subnautica' },
			theme: {
				floor: [['prismarine_bricks', 4], ['prismarine', 2]], wall: [['prismarine', 3], ['prismarine_bricks', 4]], ceil: 'prismarine_bricks', base: 'dark_prismarine', stairs: 'prismarine_brick_stairs', pillar: 'dark_prismarine', accent: 'dark_prismarine',
				light: ['sea_lantern', 'embed'], fog: '#0b3a4a', ambient: 6, fogDistance: 30, flooded: true, liquid: 'water', tint: { water: '#2f7f9f' }, decor: [['pillars', 3], ['sponges', 1], ['plants', 3, ['seagrass', 'kelp']], ['statues', 1]],
			},
			mobs: { melee: ['drowned'], ranged: ['guardian'], swarm: ['pufferfish'], brute: ['zombie_nautilus'], special: ['guardian', 'elder_guardian'] },
		},
		{
			id: 'nautilo', name: 'Concha do Náutilo', form: 'espiral', dimension: 'overworld', biomes: ['warm_ocean', 'lukewarm_ocean', 'deep_lukewarm_ocean'],
			pitch: 'Você entra pela câmara mais antiga e sai pela que ainda tem dono.',
			mechanic: { id: 'current', name: 'Correnteza', danger: 'A corrente da espiral empurra tudo em uma direção e muda de sentido.', trick: 'A favor da corrente você corre e bate mais forte. Lute esperando a virada.', from: 'Ori, Zelda: Echoes of Wisdom' },
			theme: {
				floor: [['sand', 3], ['smooth_sandstone', 2], ['brain_coral_block', 1]], wall: [['white_terracotta', 3], ['calcite', 3], ['pink_terracotta', 1]], ceil: [['calcite', 3], ['white_terracotta', 2]], stairs: 'sandstone_stairs', pillar: 'tube_coral_block', accent: 'pink_terracotta',
				light: ['pearlescent_froglight', 'embed'], fog: '#1f6a7a', ambient: 7, tint: { water: '#43d5ee' }, decor: [['corals', 5], ['pots', 1], ['pools', 2, 'water'], ['plants', 1, ['sea_pickle']]],
			},
			mobs: { melee: ['drowned'], ranged: ['guardian', 'bogged'], swarm: ['pufferfish', 'silverfish'], brute: ['zombie_nautilus'], special: ['breeze'] },
		},
		{
			id: 'comportas', name: 'Comportas do Rio Velho', form: 'canais', dimension: 'overworld', biomes: ['river'],
			pitch: 'A represa quebrou ao contrário: ela só abre para quem não quer.',
			mechanic: { id: 'sluice', name: 'Comportas', danger: 'Uma enxurrada varre a sala de um lado ao outro quando a comporta abre.', trick: 'A alavanca da sala solta a enxurrada na hora que você quiser. Suba em algo e lave a horda.', from: 'Zelda: A Link to the Past' },
			theme: {
				floor: [['stone_bricks', 3], ['mossy_stone_bricks', 3], ['clay', 1]], wall: [['stone_bricks', 3], ['mossy_stone_bricks', 3], ['mud_bricks', 1]], ceil: [['stone_bricks', 3], ['mossy_cobblestone', 2]], base: 'waxed_oxidized_cut_copper', bridge: [['waxed_oxidized_cut_copper', 2], ['waxed_weathered_cut_copper', 2]], stairs: 'mossy_stone_brick_stairs', pillar: 'waxed_weathered_copper', accent: 'waxed_oxidized_copper',
				light: ['copper_lantern', 'hang'], fog: '#16262a', ambient: 4, liquid: 'water', liquidLevel: -6, decor: [['pipes', 4], ['barrels', 1], ['pools', 2, 'water'], ['gears', 2], ['hanging', 1, 'vine']],
			},
			mobs: { melee: ['drowned', 'zombie'], ranged: ['bogged', 'skeleton'], swarm: ['silverfish', 'pufferfish'], brute: ['copper_golem', 'drowned'], special: ['witch', 'creeper'] },
		},
		{
			id: 'farol', name: 'Farol Apagado', form: 'torre', params: { shape: 'circle', slim: true, cellar: true }, dimension: 'overworld', biomes: ['beach', 'stony_shore'],
			pitch: 'O farol apagou e alguma coisa gostou do escuro.',
			mechanic: { id: 'lighthouse', name: 'O feixe', danger: 'No escuro, os mobs ficam translúcidos e quase não sofrem dano.', trick: 'O feixe do farol gira pela sala. O que ele toca fica sólido e leva dano dobrado.', from: 'Alan Wake, Zelda' },
			theme: {
				floor: [['stone_bricks', 3], ['smooth_stone', 2], ['oak_planks', 1]], wall: [['white_concrete', 4], ['stone_bricks', 2]], ceil: 'oak_planks', base: 'red_concrete', path: [['stone', 2], ['stone_bricks', 3]], stairs: 'stone_brick_stairs', pillar: 'stone_bricks', accent: 'red_concrete',
				light: ['lantern', 'hang'], fog: '#0a1018', ambient: 2, decor: [['barrels', 3], ['chains', 2], ['shelves', 1], ['webs', 1], ['pots', 1]],
			},
			mobs: { melee: ['drowned', 'zombie'], ranged: ['skeleton'], swarm: ['phantom', 'silverfish'], brute: ['drowned', 'vindicator'], special: ['phantom', 'witch'] },
		},
		{
			id: 'enterrado', name: 'Jardim Enterrado', form: 'caverna', params: { depth: 16 }, dimension: 'overworld', biomes: ['lush_caves'],
			pitch: 'Nenhum sol chega aqui. As flores aprenderam a viver de outra coisa.',
			mechanic: { id: 'dripleaf', name: 'Folhas que cedem', danger: 'Partes do piso são folhas grandes: seguram um instante e tombam sobre espinhos.', trick: 'As folhas também tombam sob os mobs. As flores de esporos curam quem espera embaixo.', from: 'Minecraft, Zelda: Skyward Sword' },
			theme: {
				floor: [['moss_block', 5], ['clay', 2], ['rooted_dirt', 1]], wall: [['stone', 3], ['moss_block', 3], ['rooted_dirt', 1]], ceil: [['moss_block', 4], ['azalea_leaves', 1], ['stone', 1]], stairs: 'mossy_cobblestone_stairs', pillar: 'oak_log', accent: 'flowering_azalea_leaves',
				light: ['verdant_froglight', 'embed'], fog: '#1a2b18', ambient: 5, tint: { grass: '#79c05a', leaves: '#59ae30' },
				decor: [['hanging', 5, 'cave_vines'], ['plants', 4, ['short_grass', 'fern', 'bush', 'firefly_bush']], ['pools', 3, 'water'], ['carpetPatch', 3, 'moss_carpet'], ['trees', 1, ['oak_log', 'flowering_azalea_leaves']]],
			},
			mobs: { melee: ['zombie', 'spider'], ranged: ['bogged'], swarm: ['bee', 'cave_spider'], brute: ['creaking', 'panda'], special: ['witch', 'creeper'] },
		},
		{
			id: 'garganta', name: 'Garganta de Pedra', form: 'ravina', params: {}, dimension: 'overworld', biomes: ['dripstone_caves'],
			pitch: 'A caverna tem dentes em cima e embaixo, e está com fome.',
			mechanic: { id: 'stalactite', name: 'Dentes que caem', danger: 'Estalactites despencam. A poeira no chão mostra onde.', trick: 'Golpes pesados fazem mais delas caírem. Escolha embaixo de quem.', from: 'Minecraft, Monster Hunter' },
			theme: {
				floor: [['dripstone_block', 4], ['stone', 2], ['granite', 1]], wall: [['dripstone_block', 5], ['stone', 2]], bridge: [['spruce_planks', 3], ['stripped_spruce_wood', 1]], stairs: 'granite_stairs', pillar: 'dripstone_block', accent: 'polished_granite',
				light: ['lantern', 'hang'], fog: '#1f1712', ambient: 3, decor: [['stalagmites', 5, 'dripstone_block'], ['hanging', 4, 'pointed_dripstone'], ['pools', 2, 'water'], ['ores', 2, 'copper_ore']],
			},
			mobs: { melee: ['zombie', 'spider'], ranged: ['skeleton', 'skeleton'], swarm: ['silverfish', 'cave_spider'], brute: ['wither_skeleton', 'iron_golem'], special: ['creeper'] },
		},
		{
			id: 'enxofre', name: 'Caldeira de Enxofre', form: 'poco', dimension: 'overworld', biomes: ['sulfur_caves'],
			pitch: 'O poço respira. Quando ele puxa o ar, corra.',
			mechanic: { id: 'geyser', name: 'Gêiseres', danger: 'Jatos quentes saem do chão em sequência e lançam quem estiver em cima.', trick: 'Suba no jato certo para alcançar o alto, ou espere a horda se alinhar.', from: 'Minecraft 26.2, Monster Hunter' },
			theme: {
				floor: [['sulfur', 4], ['tuff', 2], ['cinnabar', 1]], wall: [['tuff', 3], ['sulfur', 3], ['cinnabar', 2]], ceil: [['tuff', 3], ['sulfur', 2]], base: 'sulfur_bricks', bridge: [['sulfur_bricks', 3], ['cinnabar_bricks', 2]], stairs: 'sulfur_brick_stairs', pillar: 'chiseled_sulfur', accent: 'cinnabar_bricks',
				light: ['shroomlight', 'embed'], fog: '#5f7a22', ambient: 5, liquid: 'water', liquidLevel: -30, tint: { water: '#34bf89' }, decor: [['stalagmites', 4, 'sulfur'], ['plants', 2, ['sulfur_spike']], ['pools', 3, 'water'], ['ores', 1, 'potent_sulfur']],
			},
			mobs: { melee: ['sulfur_cube', 'zombie'], ranged: ['skeleton'], swarm: ['cave_spider', 'silverfish'], brute: ['iron_golem', 'sulfur_cube'], special: ['creeper', 'witch'] },
		},
		{
			id: 'silencio', name: 'Cidade do Silêncio', form: 'simetrica', dimension: 'warden', biomes: ['deep_dark'],
			pitch: 'Uma cidade inteira prendendo a respiração. Faça o mesmo.',
			mechanic: { id: 'noise', name: 'Ruído', danger: 'Correr e golpear fazem barulho. No limite, algo enorme acorda e vem.', trick: 'Andar agachado quase não soa. Toque o sino longe de você para mandar o Warden embora.', from: 'Minecraft, Um Lugar Silencioso' },
			theme: {
				floor: [['deepslate_tiles', 4], ['polished_deepslate', 2], ['gray_wool', 1], ['sculk', 1]], wall: [['deepslate_bricks', 4], ['cobbled_deepslate', 2], ['sculk', 1]], ceil: [['deepslate', 4], ['sculk', 1]], base: 'polished_deepslate', stairs: 'deepslate_tile_stairs', pillar: 'polished_basalt', accent: 'gray_wool',
				light: ['soul_lantern', 'post'], fog: '#04090c', ambient: 1, fogDistance: 26, decor: [['pillars', 3], ['sculkPatches', 4], ['candles', 3], ['rugs', 2, 'gray_carpet'], ['chains', 1]],
			},
			mobs: { melee: ['zombie', 'husk'], ranged: ['skeleton'], swarm: ['silverfish', 'endermite'], brute: ['wither_skeleton', 'enderman'], special: ['creeper'] },
		},
		{
			id: 'brasa', name: 'Pontes em Brasa', form: 'pontes', dimension: 'the_nether', biomes: ['nether_wastes'],
			pitch: 'Uma fortaleza sem paredes, com vista para a lava.',
			mechanic: { id: 'fireballs', name: 'Bombardeio', danger: 'Ghasts atiram de longe em quem atravessa as pontes.', trick: 'Rebata a bola de fogo com um golpe. Ela derruba quem estiver na outra ponta.', from: 'Minecraft, Zelda (Ganon)' },
			theme: {
				floor: [['nether_bricks', 5], ['cracked_nether_bricks', 2]], wall: [['netherrack', 4], ['nether_bricks', 2]], bridge: [['nether_bricks', 4], ['red_nether_bricks', 1]], stairs: 'nether_brick_stairs', pillar: 'nether_bricks', accent: 'red_nether_bricks',
				light: ['glowstone', 'post'], fog: '#330808', ambient: 6, sky: '#2a0606', fogDistance: 70, liquid: 'lava', liquidLevel: -8, islandDepth: 0.9, decor: [['pillars', 4], ['brazier', 3], ['plants', 1, ['nether_wart']], ['skulls', 1]],
			},
			mobs: { melee: ['zombified_piglin', 'magma_cube'], ranged: ['blaze', 'skeleton'], swarm: ['magma_cube'], brute: ['wither_skeleton'], special: ['ghast', 'blaze'] },
		},
		{
			id: 'bastiao', name: 'Bastião Carmesim', form: 'fortaleza', params: {}, dimension: 'the_nether', biomes: ['crimson_forest'],
			pitch: 'Todo o ouro do Nether, e um dono para cada pepita.',
			mechanic: { id: 'greed', name: 'Ganância', danger: 'Cada pilha de ouro que você pega aumenta a fúria dos piglins.', trick: 'A fúria também aumenta o prêmio final. Decida até onde aguenta.', from: 'Path of Exile 2, Hades' },
			theme: {
				floor: [['polished_blackstone_bricks', 4], ['blackstone', 2], ['crimson_nylium', 1]], wall: [['blackstone', 3], ['polished_blackstone_bricks', 3], ['gilded_blackstone', 0.6]], ceil: [['blackstone', 3], ['basalt', 1]], base: 'chiseled_polished_blackstone', stairs: 'polished_blackstone_brick_stairs', pillar: 'crimson_stem', accent: 'gold_block',
				light: ['shroomlight', 'embed'], fog: '#3a0a0c', ambient: 4, decor: [['goldPiles', 3], ['chains', 3], ['plants', 3, ['crimson_fungus', 'crimson_roots']], ['trees', 1, ['crimson_stem', 'nether_wart_block']], ['cages', 1]],
			},
			mobs: { melee: ['zombified_piglin', 'piglin'], ranged: ['piglin'], swarm: ['magma_cube'], brute: ['piglin_brute', 'hoglin'], special: ['piglin_brute'] },
		},
		{
			id: 'avesso', name: 'Floresta do Avesso', form: 'espelho', dimension: 'the_nether', biomes: ['warped_forest'],
			pitch: 'Dois lugares no mesmo endereço. O caminho só existe somando os dois.',
			mechanic: { id: 'twin', name: 'Mundo duplo', danger: 'O caminho interrompido em um lado continua no outro, mais hostil.', trick: 'Atravessar o portal deixa a horda para trás e cura um pouco.', from: 'Zelda: A Link to the Past, Dishonored 2' },
			theme: {
				floor: [['warped_nylium', 5], ['warped_wart_block', 1]], wall: [['warped_hyphae', 3], ['warped_wart_block', 2], ['blackstone', 2]], ceil: [['warped_wart_block', 3], ['blackstone', 1]], base: 'stripped_warped_hyphae', stairs: 'warped_stairs', pillar: 'warped_stem', accent: 'stripped_warped_hyphae',
				light: ['shroomlight', 'embed'], fog: '#0d2a2c', ambient: 4, decor: [['trees', 3, ['warped_stem', 'warped_wart_block']], ['plants', 4, ['warped_fungus', 'warped_roots', 'nether_sprouts']], ['hanging', 2, 'twisting_vines'], ['crystals', 1, 'crying_obsidian']],
			},
			mobs: { melee: ['zombified_piglin', 'husk'], ranged: ['skeleton'], swarm: ['endermite', 'endermite'], brute: ['enderman'], special: ['enderman', 'witch'] },
		},
		{
			id: 'almas', name: 'Ossuário das Almas', form: 'ossada', params: {}, dimension: 'the_nether', biomes: ['soul_sand_valley'],
			pitch: 'Os gritos vêm do chão. Alguns ainda pedem ajuda.',
			mechanic: { id: 'souls', name: 'Almas soltas', danger: 'As almas dos mobs mortos voltam para os corpos se ninguém as recolher.', trick: 'Recolha as almas passando por elas: cada dez carregam um golpe que atravessa a sala.', from: 'Dark Souls, Path of Exile 2' },
			theme: {
				floor: [['soul_soil', 4], ['soul_sand', 2], ['basalt', 1]], wall: [['bone_block', 3], ['basalt', 3], ['soul_soil', 1]], ceil: [['basalt', 3], ['blackstone', 1]], stairs: 'blackstone_stairs', pillar: 'bone_block', accent: 'polished_basalt',
				light: ['soul_lantern', 'hang'], fog: '#123036', ambient: 4, decor: [['ribs', 4], ['bones', 3], ['skulls', 2], ['soulFire', 3]],
			},
			mobs: { melee: ['zombified_piglin', 'husk'], ranged: ['skeleton', 'skeleton'], swarm: ['vex'], brute: ['wither_skeleton', 'wither_skeleton'], special: ['ghast', 'enderman'] },
		},
		{
			id: 'basalto', name: 'Forja de Basalto', form: 'vulcao', dimension: 'the_nether', biomes: ['basalt_deltas'],
			pitch: 'A forja foi acesa por baixo. Só há uma saída, e é para cima.',
			mechanic: { id: 'risingLava', name: 'A lava sobe', danger: 'De tempos em tempos a lava invade as bordas da sala e encolhe o espaço.', trick: 'Empurre os mobs para a lava. Nos blocos altos você está a salvo.', from: 'Zelda: Ocarina of Time, Fall Guys' },
			theme: {
				floor: [['smooth_basalt', 3], ['basalt', 3], ['magma_block', 0.7]], wall: [['basalt', 4], ['blackstone', 3]], ceil: [['blackstone', 3], ['basalt', 2]], base: 'polished_basalt', bridge: [['polished_blackstone_bricks', 3], ['polished_basalt', 1]], stairs: 'blackstone_stairs', pillar: 'polished_basalt', accent: 'magma_block',
				light: ['glowstone', 'embed'], fog: '#2a120a', ambient: 4, liquid: 'lava', liquidLevel: -6, decor: [['forge', 4], ['chains', 3], ['pools', 3, 'lava'], ['pillars', 1]],
			},
			mobs: { melee: ['magma_cube', 'zombified_piglin'], ranged: ['blaze'], swarm: ['magma_cube', 'silverfish'], brute: ['wither_skeleton', 'zoglin'], special: ['blaze', 'creeper'] },
		},
		{
			id: 'obeliscos', name: 'Prisão dos Obeliscos', form: 'obeliscos', dimension: 'the_end', biomes: ['the_end'],
			pitch: 'Os pilares não seguram cristais. Seguram o que está no meio.',
			mechanic: { id: 'crystals', name: 'Cristais', danger: 'Um cristal no alto cura a horda inteira enquanto existir.', trick: 'Uma flecha basta. A explosão também acerta quem está embaixo.', from: 'Minecraft' },
			theme: {
				floor: [['obsidian', 3], ['end_stone_bricks', 3], ['crying_obsidian', 0.5]], wall: [['obsidian', 5], ['end_stone', 1]], bridge: [['end_stone_bricks', 4], ['purpur_block', 1]], stairs: 'end_stone_brick_stairs', pillar: 'obsidian', accent: 'purpur_block',
				light: ['end_rod', 'post'], fog: '#120b1a', ambient: 7, sky: '#0b0712', fogDistance: 90, islandDepth: 2.6, decor: [['crystals', 3, 'amethyst_block'], ['cages', 3], ['brokenPillars', 2]],
			},
			mobs: { melee: ['enderman', 'zombie'], ranged: ['shulker', 'skeleton'], swarm: ['endermite', 'phantom'], brute: ['enderman'], special: ['shulker', 'breeze'] },
		},
		{
			id: 'partida', name: 'Cidade Partida', form: 'torres', dimension: 'the_end', biomes: ['end_highlands', 'end_midlands'],
			pitch: 'As torres crescem para cima porque embaixo não sobrou nada.',
			mechanic: { id: 'levitation', name: 'Levitação', danger: 'Os projéteis dos shulkers fazem você flutuar sem controle.', trick: 'Flutuando, você golpeia o que voa e cai em cima do resto com dano dobrado.', from: 'Minecraft' },
			theme: {
				floor: [['purpur_block', 4], ['end_stone_bricks', 2]], wall: [['purpur_block', 4], ['end_stone_bricks', 2]], ceil: 'purpur_block', base: 'purpur_pillar', bridge: [['end_stone_bricks', 3], ['purpur_block', 2]], stairs: 'purpur_stairs', pillar: 'purpur_pillar', accent: 'magenta_stained_glass',
				light: ['end_rod', 'floor'], fog: '#1a1022', ambient: 6, decor: [['pillars', 2], ['banners', 3, 'magenta_wool'], ['chorus', 3], ['crystals', 1, 'purple_stained_glass']],
			},
			mobs: { melee: ['zombie', 'enderman'], ranged: ['shulker'], swarm: ['endermite', 'vex'], brute: ['enderman'], special: ['shulker', 'phantom'] },
		},
		{
			id: 'vazio', name: 'Ilhas do Vazio', form: 'arquipelago', params: { spread: 9 }, dimension: 'the_end', biomes: ['end_barrens', 'small_end_islands'],
			pitch: 'Pedaços de um lugar que esqueceu a própria forma.',
			mechanic: { id: 'gravity', name: 'Gravidade incerta', danger: 'A gravidade enfraquece de repente e um salto comum vira voo.', trick: 'Na fase leve, golpes lançam os mobs para fora da ilha.', from: 'Super Mario Galaxy, Destiny 2' },
			theme: {
				floor: [['end_stone', 5], ['end_stone_bricks', 1]], wall: [['end_stone', 5]], bridge: [['end_stone_bricks', 4], ['end_stone', 1]], stairs: 'end_stone_brick_stairs', pillar: 'purpur_pillar', accent: 'purpur_block',
				light: ['end_rod', 'post'], fog: '#0d0814', ambient: 7, sky: '#07040d', fogDistance: 100, islandDepth: 1.3, decor: [['chorus', 4], ['boulders', 3, 'end_stone'], ['crystals', 2, 'amethyst_block']],
			},
			mobs: { melee: ['enderman', 'husk'], ranged: ['shulker', 'skeleton'], swarm: ['endermite', 'phantom', 'phantom'], brute: ['enderman'], special: ['breeze', 'shulker'] },
		},
		{
			id: 'relojoaria', name: 'Relojoaria Partida', form: 'relogio', dimension: 'any', biomes: [],
			pitch: 'Aparece em qualquer bioma, sempre atrasada. Ninguém sabe quem dá corda.',
			mechanic: { id: 'clock', name: 'Os ponteiros', danger: 'Dois ponteiros de lâmina giram pela sala sem parar.', trick: 'Acerte a alavanca do tempo: ponteiros e mobs param por quatro segundos, você não.', from: 'Zelda: Majora’s Mask, Titanfall 2' },
			theme: {
				floor: [['tuff_bricks', 4], ['polished_tuff', 2], ['waxed_cut_copper', 1]], wall: [['tuff_bricks', 4], ['waxed_cut_copper', 2], ['chiseled_tuff_bricks', 1]], ceil: [['tuff_bricks', 3], ['waxed_exposed_cut_copper', 1]], base: 'waxed_copper_block', stairs: 'tuff_brick_stairs', pillar: 'waxed_chiseled_copper', accent: 'waxed_copper_block',
				light: ['waxed_copper_bulb', 'embed'], fog: '#1a1712', ambient: 5, decor: [['gears', 5], ['pipes', 2], ['chains', 2], ['pillars', 1]],
			},
			mobs: { melee: ['zombie', 'husk'], ranged: ['skeleton', 'bogged'], swarm: ['copper_golem', 'silverfish'], brute: ['iron_golem'], special: ['breeze', 'creeper'] },
		},
	);

	/** Dimensões seguem a temporada: a masmorra só aparece quando a dimensão dela já abriu. */
	const WEEK = { overworld: 1, any: 1, the_nether: 2, warden: 3, the_end: 5 };
	D.Types.forEach((type, index) => {
		type.index = index;
		type.week = WEEK[type.dimension];
		type.seedName = type.id;
	});
	D.typeById = (id) => D.Types.find((type) => type.id === id);
})();
