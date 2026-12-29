(function () {
	const D = globalThis.Dungeon;
	D.Types ??= [];

	D.Types.push(
		{
			id: 'cripta', name: 'Cripta do Rei Esquecido', form: 'catacumba', dimension: 'overworld', biomes: ['plains', 'sunflower_plains'],
			pitch: 'Sob a planície mais tranquila do mapa, um exército ainda obedece ao rei.',
			mechanic: { id: 'rise', name: 'Os que se levantam', danger: 'Enquanto a lanterna das almas da sala estiver acesa, cada morto se ergue de novo uma vez.', trick: 'Quebre a lanterna primeiro e os mortos ficam no chão.', from: 'Diablo' },
			theme: {
				floor: [['stone_bricks', 5], ['cracked_stone_bricks', 2], ['mossy_stone_bricks', 2], ['cobblestone', 1]], wall: [['stone_bricks', 5], ['mossy_stone_bricks', 2], ['cobblestone', 2]],
				ceil: [['cobblestone', 3], ['stone_bricks', 2]], base: 'polished_andesite', path: [['gravel', 1], ['stone_bricks', 3], ['cracked_stone_bricks', 2]], stairs: 'stone_brick_stairs',
				pillar: 'chiseled_stone_bricks', accent: 'polished_deepslate', light: ['lantern', 'hang'], fog: '#0b0d10', ambient: 3,
				decor: [['tombs', 3], ['pillars', 2], ['webs', 1], ['skulls', 1], ['brokenPillars', 1]],
			},
			mobs: { melee: ['zombie', 'zombie_villager'], ranged: ['skeleton'], swarm: ['silverfish'], brute: ['wither_skeleton'], special: ['witch'] },
		},
		{
			id: 'carvalho', name: 'Coração do Carvalho-Mãe', form: 'tronco', dimension: 'overworld', biomes: ['forest'],
			pitch: 'Uma árvore oca tão alta que cada galho abriga uma clareira.',
			mechanic: { id: 'sap', name: 'Seiva elástica', danger: 'Os mobs também saltam na seiva e caem em cima de você.', trick: 'Pule na seiva para golpear do alto: o golpe em queda dá o dobro de dano.', from: 'Zelda: Majora’s Mask' },
			theme: {
				floor: [['moss_block', 4], ['rooted_dirt', 2], ['podzol', 2]], wall: [['oak_wood', 5], ['stripped_oak_wood', 1]], ceil: [['oak_wood', 3], ['oak_leaves', 2]], path: [['oak_planks', 3], ['moss_block', 2]],
				stairs: 'oak_stairs', pillar: 'oak_log', accent: 'stripped_oak_wood', light: ['ochre_froglight', 'embed'], fog: '#1a2412', ambient: 5, tint: { leaves: '#59ae30', grass: '#79c05a' },
				decor: [['plants', 3, ['fern', 'short_grass', 'brown_mushroom', 'azure_bluet']], ['roots', 2], ['mushroomGiant', 1], ['logs', 2]],
			},
			mobs: { melee: ['zombie', 'spider'], ranged: ['skeleton'], swarm: ['bee', 'fox'], brute: ['creaking'], special: ['witch', 'creeper'] },
		},
		{
			id: 'sebes', name: 'Labirinto das Sebes Vivas', form: 'labirinto', params: { sky: 'roofless' }, dimension: 'overworld', biomes: ['flower_forest'],
			pitch: 'O jardineiro morreu há séculos. O jardim continuou se podando sozinho.',
			mechanic: { id: 'livingWalls', name: 'Sebes que andam', danger: 'De tempos em tempos, as sebes das clareiras sobem e mudam o campo de luta.', trick: 'Prenda parte da horda do outro lado e lute contra metade de cada vez.', from: 'Zelda, Harry Potter' },
			theme: {
				floor: [['grass_block', 6], ['dirt_path', 1], ['coarse_dirt', 1]], wall: [['oak_leaves', 4], ['azalea_leaves', 2], ['flowering_azalea_leaves', 2]], path: [['dirt_path', 4], ['grass_block', 2]],
				stairs: 'mossy_stone_brick_stairs', pillar: 'quartz_pillar', accent: 'polished_diorite', light: ['lantern', 'post'], fog: '#b9d9ef', ambient: 9, sky: '#7fb8ee', tint: { leaves: '#59ae30', grass: '#79c05a' },
				decor: [['plants', 5, ['allium', 'poppy', 'orange_tulip', 'pink_tulip', 'cornflower', 'oxeye_daisy', 'azure_bluet']], ['statues', 2], ['fountain', 1], ['hedges', 2]],
			},
			mobs: { melee: ['vindicator', 'zombie_villager'], ranged: ['pillager'], swarm: ['bee'], brute: ['creaking'], special: ['witch', 'evoker'] },
		},
		{
			id: 'colmeia', name: 'Colmeia Dourada', form: 'colmeia', dimension: 'overworld', biomes: ['birch_forest', 'old_growth_birch_forest', 'meadow'],
			pitch: 'Cada favo é uma sala, e todas zumbem.',
			mechanic: { id: 'honey', name: 'Mel e fumaça', danger: 'O chão de mel prende os pés de quem luta em cima dele.', trick: 'Acenda a fogueira da sala: a fumaça deixa as abelhas lentas e mansas.', from: 'Minecraft, Hollow Knight' },
			theme: {
				floor: [['honeycomb_block', 5], ['honey_block', 1], ['stripped_birch_wood', 1]], wall: [['honeycomb_block', 6], ['yellow_terracotta', 2]], ceil: [['honeycomb_block', 5], ['yellow_terracotta', 1]], base: 'stripped_birch_wood',
				stairs: 'birch_stairs', pillar: 'birch_log', accent: 'waxed_copper_block', light: ['ochre_froglight', 'embed'], fog: '#3a2606', ambient: 6,
				decor: [['honey', 4], ['hives', 3], ['plants', 1, ['dandelion', 'oxeye_daisy']]],
			},
			mobs: { melee: ['zombie'], ranged: ['bogged'], swarm: ['bee', 'bee', 'silverfish'], brute: ['iron_golem'], special: ['creeper'] },
		},
		{
			id: 'mansao', name: 'Mansão do Ilusionista', form: 'mansao', dimension: 'overworld', biomes: ['dark_forest'],
			pitch: 'Metade do que você vê aqui existe. A outra metade também machuca.',
			mechanic: { id: 'illusion', name: 'Cópias', danger: 'Os mobs aparecem com duplicatas que atacam de verdade.', trick: 'A cópia não faz sombra e some com um golpe só.', from: 'Zelda: Ocarina of Time' },
			theme: {
				floor: [['dark_oak_planks', 6], ['spruce_planks', 1]], wall: [['dark_oak_planks', 3], ['birch_planks', 4]], ceil: 'dark_oak_planks', base: 'cobblestone', stairs: 'dark_oak_stairs', pillar: 'dark_oak_log', accent: 'red_wool',
				light: ['lantern', 'hang'], fog: '#120c0a', ambient: 4, decor: [['shelves', 4], ['rugs', 3, 'red_carpet'], ['tables', 2], ['statues', 1], ['pots', 1]],
			},
			mobs: { melee: ['vindicator'], ranged: ['pillager', 'illusioner'], swarm: ['vex'], brute: ['ravager'], special: ['evoker', 'witch'] },
		},
		{
			id: 'palido', name: 'Jardim que Range', form: 'jardim', params: { sky: 'roofless' }, dimension: 'overworld', biomes: ['pale_garden'],
			pitch: 'Tudo está parado. Até você virar as costas.',
			mechanic: { id: 'gaze', name: 'Não desvie o olhar', danger: 'Os rangedores só andam quando ninguém olha para eles, e não morrem enquanto o coração da sala bater.', trick: 'Uma pessoa vigia, outra procura e quebra o coração rangente.', from: 'Minecraft, Super Mario (Boo)' },
			theme: {
				floor: [['pale_moss_block', 6], ['podzol', 1]], wall: [['pale_oak_leaves', 3], ['pale_oak_wood', 3]], path: [['pale_moss_block', 3], ['coarse_dirt', 1]], stairs: 'pale_oak_stairs', pillar: 'pale_oak_log', accent: 'resin_block',
				light: ['open_eyeblossom', 'floor'], fog: '#77807d', ambient: 6, sky: '#8c9592', fogDistance: 34, tint: { leaves: '#878d76' },
				decor: [['trees', 4, ['pale_oak_log', 'pale_oak_leaves']], ['plants', 2, ['open_eyeblossom', 'closed_eyeblossom']], ['hanging', 3, 'pale_hanging_moss'], ['carpetPatch', 2, 'pale_moss_carpet']],
			},
			mobs: { melee: ['zombie', 'spider'], ranged: ['skeleton'], swarm: ['spider'], brute: ['creaking', 'creaking'], special: ['creaking', 'witch'] },
		},
		{
			id: 'cerejeiras', name: 'Santuário das Cerejeiras', form: 'terracos', params: { sky: 'roofless' }, dimension: 'overworld', biomes: ['cherry_grove'],
			pitch: 'Uma escadaria sem fim, onde o vento escolhe quem sobe.',
			mechanic: { id: 'wind', name: 'Rajadas', danger: 'O vento sopra de lado e empurra tudo, inclusive para fora do caminho certo.', trick: 'Lute a favor dele: a rajada também carrega os mobs e acelera seus passos.', from: 'Zelda: Tears of the Kingdom' },
			theme: {
				floor: [['cherry_planks', 3], ['smooth_stone', 2], ['stone_bricks', 2]], wall: [['white_terracotta', 4], ['cherry_wood', 2]], path: [['polished_andesite', 3], ['stone_bricks', 2]], base: 'cherry_wood', stairs: 'cherry_stairs', pillar: 'cherry_log', accent: 'red_concrete',
				light: ['lantern', 'post'], fog: '#e9c9d8', ambient: 10, sky: '#a9cdf0', tint: { grass: '#b6db61' },
				decor: [['trees', 3, ['cherry_log', 'cherry_leaves']], ['torii', 3], ['carpetPatch', 4, 'pink_petals'], ['lanternPosts', 1]],
			},
			mobs: { melee: ['vindicator', 'zombie'], ranged: ['pillager', 'stray'], swarm: ['fox', 'bee'], brute: ['breeze'], special: ['breeze'] },
		},
		{
			id: 'alfa', name: 'Covil do Alfa', form: 'caverna', params: { depth: 10 }, dimension: 'overworld', biomes: ['taiga', 'old_growth_pine_taiga', 'old_growth_spruce_taiga'],
			pitch: 'Os uivos começam atrás de você, e a resposta vem da frente.',
			mechanic: { id: 'pack', name: 'Líder da matilha', danger: 'Enquanto o líder de cada horda estiver vivo, os outros correm mais e batem mais forte.', trick: 'O líder tem a coleira vermelha. Sem ele, a matilha se assusta e apanha mais.', from: 'Monster Hunter' },
			theme: {
				floor: [['podzol', 4], ['coarse_dirt', 3], ['stone', 2]], wall: [['stone', 5], ['mossy_cobblestone', 2], ['andesite', 2]], ceil: [['stone', 4], ['andesite', 2]], stairs: 'cobblestone_stairs', pillar: 'spruce_log', accent: 'bone_block',
				light: ['campfire', 'floor'], fog: '#11161a', ambient: 4, tint: { grass: '#86b783', leaves: '#619961' },
				decor: [['bones', 3], ['logs', 2], ['plants', 3, ['fern', 'sweet_berry_bush', 'brown_mushroom']], ['boulders', 2, 'mossy_cobblestone']],
			},
			mobs: { melee: ['zombie', 'spider'], ranged: ['skeleton', 'stray'], swarm: ['wolf', 'wolf', 'fox'], brute: ['polar_bear'], special: ['witch'] },
		},
		{
			id: 'cacada', name: 'Caçada Branca', form: 'serpente', dimension: 'overworld', biomes: ['snowy_taiga', 'grove'],
			pitch: 'A nevasca entrou na caverna com você. Ela está logo atrás.',
			mechanic: { id: 'pursuit', name: 'A nevasca persegue', danger: 'Uma parede de neve avança pelo caminho e congela quem fica para trás.', trick: 'Cada sala limpa segura a nevasca por um tempo. Atraia a horda para dentro dela.', from: 'Ori, Donkey Kong Country' },
			theme: {
				floor: [['snow_block', 5], ['packed_ice', 2], ['stone', 1]], wall: [['snow_block', 3], ['stone', 3], ['packed_ice', 2]], ceil: [['stone', 3], ['packed_ice', 2]], stairs: 'stone_stairs', pillar: 'spruce_log', accent: 'blue_ice',
				light: ['campfire', 'floor'], fog: '#c4d6e4', ambient: 7, fogDistance: 40, tint: { leaves: '#619961' },
				decor: [['iceSpikes', 3], ['logs', 1], ['bones', 1], ['carpetPatch', 3, 'snow']],
			},
			mobs: { melee: ['zombie', 'goat'], ranged: ['stray', 'snow_golem'], swarm: ['wolf', 'fox'], brute: ['polar_bear'], special: ['witch'] },
		},
		{
			id: 'gelo', name: 'Palácio do Floco Eterno', form: 'floco', dimension: 'overworld', biomes: ['snowy_plains', 'ice_spikes'],
			pitch: 'Visto de cima, o palácio é um floco de neve. Visto de dentro, um rinque.',
			mechanic: { id: 'ice', name: 'Chão de gelo', danger: 'Seus pés deslizam e parar leva tempo.', trick: 'Embale antes de golpear: bater em velocidade causa mais dano e lança o mob longe.', from: 'Zelda: Twilight Princess' },
			theme: {
				floor: [['packed_ice', 4], ['blue_ice', 2], ['snow_block', 1]], wall: [['packed_ice', 4], ['snow_block', 3]], ceil: [['blue_ice', 2], ['packed_ice', 3]], base: 'polished_diorite', stairs: 'polished_diorite_stairs', pillar: 'quartz_pillar', accent: 'light_blue_stained_glass',
				light: ['sea_lantern', 'embed'], fog: '#a9d4ee', ambient: 8, decor: [['iceSpikes', 4], ['pillars', 2], ['statues', 2]],
			},
			mobs: { melee: ['zombie', 'goat'], ranged: ['stray', 'snow_golem'], swarm: ['wolf', 'silverfish'], brute: ['polar_bear', 'iron_golem'], special: ['breeze'] },
		},
		{
			id: 'mosteiro', name: 'Mosteiro do Pico', form: 'torre', params: { shape: 'rect' }, dimension: 'overworld', biomes: ['jagged_peaks', 'frozen_peaks', 'snowy_slopes', 'stony_peaks'],
			pitch: 'Os monges subiram para ficar em silêncio. O frio terminou o serviço.',
			mechanic: { id: 'cold', name: 'Frio cortante', danger: 'O frio aumenta aos poucos. No limite, ele tira vida.', trick: 'Fogueiras zeram o frio. Lutar aquece, ficar parado não.', from: 'Zelda: Breath of the Wild, Genshin' },
			theme: {
				floor: [['spruce_planks', 4], ['stone_bricks', 2]], wall: [['calcite', 3], ['stone_bricks', 4]], ceil: 'spruce_planks', base: 'spruce_wood', path: [['stone', 2], ['stone_bricks', 3], ['snow_block', 1]], stairs: 'spruce_stairs', pillar: 'stripped_spruce_log', accent: 'orange_wool',
				light: ['campfire', 'floor'], fog: '#8fa6b8', ambient: 5, decor: [['rugs', 3, 'orange_carpet'], ['shelves', 2], ['bells', 2], ['pots', 2], ['candles', 2]],
			},
			mobs: { melee: ['zombie_villager', 'goat'], ranged: ['stray'], swarm: ['silverfish'], brute: ['iron_golem'], special: ['breeze', 'witch'] },
		},
		{
			id: 'navio', name: 'Navio Preso no Gelo', form: 'navio', dimension: 'overworld', biomes: ['frozen_ocean', 'deep_frozen_ocean', 'frozen_river', 'snowy_beach'],
			pitch: 'O casco rangeu por cem anos. Hoje ele começou a ceder.',
			mechanic: { id: 'tide', name: 'Porão alagando', danger: 'A água sobe e desce dentro do casco. Lutar dentro dela é lento.', trick: 'Na maré baixa aparecem baús. Na alta, dá para nadar até as plataformas.', from: 'Zelda: The Wind Waker' },
			theme: {
				floor: [['spruce_planks', 5], ['oak_planks', 2], ['ice', 1]], wall: [['spruce_wood', 3], ['oak_planks', 3], ['packed_ice', 1]], ceil: 'spruce_planks', base: 'dark_oak_wood', stairs: 'spruce_stairs', pillar: 'spruce_log', accent: 'dark_oak_planks',
				light: ['lantern', 'hang'], fog: '#1b2a36', ambient: 4, liquid: 'water', decor: [['barrels', 4], ['hammocks', 2], ['iceSpikes', 2], ['chains', 2]],
			},
			mobs: { melee: ['drowned', 'zombie'], ranged: ['stray', 'pillager'], swarm: ['silverfish'], brute: ['polar_bear'], special: ['witch', 'creeper'] },
		},
		{
			id: 'chuva', name: 'Templo da Chuva', form: 'piramide', dimension: 'overworld', biomes: ['jungle', 'sparse_jungle'],
			pitch: 'Quem construiu este templo não queria visitas.',
			mechanic: { id: 'darts', name: 'Piso traiçoeiro', danger: 'Placas no chão disparam dardos das paredes.', trick: 'Os dardos não escolhem alvo: atraia a horda para cima das placas.', from: 'Minecraft, Indiana Jones' },
			theme: {
				floor: [['mossy_cobblestone', 4], ['cobblestone', 2], ['moss_block', 1]], wall: [['mossy_cobblestone', 4], ['cobblestone', 2], ['mossy_stone_bricks', 2]], base: 'chiseled_stone_bricks', stairs: 'mossy_cobblestone_stairs', pillar: 'jungle_log', accent: 'gold_block',
				light: ['torch', 'floor'], fog: '#142012', ambient: 4, tint: { leaves: '#30bb0b', grass: '#59c93c' },
				decor: [['hanging', 4, 'vine'], ['pillars', 2], ['plants', 3, ['fern', 'short_grass', 'blue_orchid']], ['statues', 2], ['trees', 1, ['jungle_log', 'jungle_leaves']]],
			},
			mobs: { melee: ['zombie', 'spider'], ranged: ['bogged', 'skeleton'], swarm: ['cave_spider'], brute: ['vindicator'], special: ['creeper', 'witch'] },
		},
		{
			id: 'dojo', name: 'Torre das Mil Lâminas', form: 'torre', params: { taper: true, shape: 'oct' }, dimension: 'overworld', biomes: ['bamboo_jungle'],
			pitch: 'Um mestre por andar, e nenhum aceita empate.',
			mechanic: { id: 'focus', name: 'Foco', danger: 'Levar um golpe zera o seu foco.', trick: 'Cada acerto sem apanhar soma foco e aumenta o dano, até dobrar.', from: 'Devil May Cry, Sekiro' },
			theme: {
				floor: [['bamboo_mosaic', 4], ['bamboo_planks', 3]], wall: [['bamboo_planks', 4], ['stripped_bamboo_block', 2]], ceil: 'bamboo_mosaic', base: 'bamboo_block', path: [['bamboo_planks', 3], ['moss_block', 1]], stairs: 'bamboo_stairs', pillar: 'bamboo_block', accent: 'red_terracotta',
				light: ['lantern', 'hang'], fog: '#22301a', ambient: 6, decor: [['rugs', 3, 'green_carpet'], ['bambooClump', 4], ['dummies', 2], ['banners', 2, 'red_wool']],
			},
			mobs: { melee: ['vindicator', 'zombie_villager'], ranged: ['pillager'], swarm: ['fox', 'silverfish'], brute: ['panda'], special: ['breeze'] },
		},
		{
			id: 'piramide', name: 'Pirâmide Soterrada', form: 'piramide', params: { inverted: true }, dimension: 'overworld', biomes: ['desert'],
			pitch: 'O deserto cobriu a ponta. O resto desce de cabeça para baixo.',
			mechanic: { id: 'sandfill', name: 'Areia que enche', danger: 'Durante as hordas, a areia entra pelo teto e sobe devagar.', trick: 'Areia alta leva você às plataformas. Limpe a sala e ela escorre.', from: 'Zelda: Spirit Tracks, Prince of Persia' },
			theme: {
				floor: [['smooth_sandstone', 4], ['cut_sandstone', 2], ['sand', 2]], wall: [['sandstone', 3], ['cut_sandstone', 4]], base: 'chiseled_sandstone', stairs: 'sandstone_stairs', pillar: 'chiseled_sandstone', accent: 'blue_terracotta',
				light: ['torch', 'floor'], fog: '#2b2010', ambient: 4, decor: [['pillars', 3], ['pots', 3], ['tombs', 2, 'gold_block'], ['statues', 2], ['rubble', 2, 'sand']],
			},
			mobs: { melee: ['husk'], ranged: ['parched'], swarm: ['silverfish', 'cave_spider'], brute: ['camel_husk'], special: ['witch', 'creeper'] },
		},
		{
			id: 'mina', name: 'Mina do Ouro Perdido', form: 'mina', dimension: 'overworld', biomes: ['badlands', 'wooded_badlands'],
			pitch: 'A companhia fechou. Os carrinhos não foram avisados.',
			mechanic: { id: 'carts', name: 'Carrinhos desgovernados', danger: 'Carrinhos cruzam as salas pelos trilhos sem parar para ninguém.', trick: 'O apito avisa. Atraia os mobs para o trilho e deixe o carrinho trabalhar.', from: 'Donkey Kong Country' },
			theme: {
				floor: [['terracotta', 3], ['orange_terracotta', 2], ['coarse_dirt', 2]], wall: [['terracotta', 3], ['orange_terracotta', 2], ['brown_terracotta', 1], ['gold_ore', 0.4]], ceil: [['terracotta', 3], ['red_terracotta', 1]], stairs: 'dark_oak_stairs', pillar: 'dark_oak_log', accent: 'dark_oak_planks',
				light: ['lantern', 'hang'], fog: '#1e110a', ambient: 3, decor: [['beams', 4, ['dark_oak_log', 'dark_oak_fence']], ['barrels', 2], ['webs', 2], ['ores', 3, 'gold_ore'], ['rails', 2]],
			},
			mobs: { melee: ['zombie', 'zombie_villager'], ranged: ['skeleton', 'pillager'], swarm: ['cave_spider', 'silverfish'], brute: ['vindicator'], special: ['creeper', 'creeper'] },
		},
		{
			id: 'agulhas', name: 'Desfiladeiro das Agulhas', form: 'ravina', dimension: 'overworld', biomes: ['eroded_badlands'],
			pitch: 'O chão daqui já foi mais confiável.',
			mechanic: { id: 'crumble', name: 'Pontes que desabam', danger: 'O piso das pontes cai logo depois de pisado e demora a voltar.', trick: 'Atravesse correndo com a horda atrás. Só um de vocês chega.', from: 'Crash Bandicoot, Zelda' },
			theme: {
				floor: [['red_sandstone', 3], ['red_sand', 2], ['orange_terracotta', 2]], wall: [['orange_terracotta', 2], ['yellow_terracotta', 1], ['terracotta', 3], ['white_terracotta', 1]], bridge: [['spruce_planks', 3], ['dark_oak_planks', 1]], stairs: 'red_sandstone_stairs', pillar: 'chiseled_red_sandstone', accent: 'cut_red_sandstone',
				light: ['torch', 'floor'], fog: '#c98a5a', ambient: 7, decor: [['boulders', 3, 'terracotta'], ['plants', 2, ['dead_bush', 'short_dry_grass', 'tall_dry_grass']], ['bones', 1], ['brokenPillars', 2]],
			},
			mobs: { melee: ['husk', 'zombie'], ranged: ['parched', 'skeleton'], swarm: ['silverfish', 'phantom'], brute: ['camel_husk'], special: ['breeze'] },
		},
		{
			id: 'coliseu', name: 'Coliseu da Savana', form: 'coliseu', dimension: 'overworld', biomes: ['savanna', 'savanna_plateau'],
			pitch: 'A plateia é feita de ossos, mas ainda sabe vaiar.',
			mechanic: { id: 'wager', name: 'A plateia', danger: 'Ficar muito tempo sem acertar ninguém irrita a plateia, que joga pedras.', trick: 'Lutar com ousadia anima a plateia: ela joga poções e corações.', from: 'Path of Exile 2, Borderlands' },
			theme: {
				floor: [['sand', 3], ['smooth_sandstone', 2], ['packed_mud', 1]], wall: [['mud_bricks', 4], ['packed_mud', 2]], ceil: [['mud_bricks', 3], ['acacia_planks', 1]], base: 'acacia_wood', stairs: 'mud_brick_stairs', pillar: 'acacia_log', accent: 'red_terracotta',
				light: ['torch', 'floor'], fog: '#5a3d22', ambient: 6, decor: [['pillars', 3], ['banners', 3, 'orange_wool'], ['cages', 3], ['skulls', 2]],
			},
			mobs: { melee: ['husk', 'vindicator'], ranged: ['pillager', 'parched'], swarm: ['wolf', 'silverfish'], brute: ['ravager', 'hoglin'], special: ['evoker', 'breeze'] },
		},
		{
			id: 'tita', name: 'Ossada do Titã', form: 'ossada', dimension: 'overworld', biomes: ['windswept_savanna'],
			pitch: 'Uma montanha com costelas. O coração não parou por completo.',
			mechanic: { id: 'heartbeat', name: 'Batimento', danger: 'A cada batida, uma onda corre pelo chão da sala.', trick: 'Pule no tempo da batida: quem acerta o ritmo devolve a onda contra os mobs.', from: 'Shadow of the Colossus' },
			theme: {
				floor: [['packed_mud', 3], ['bone_block', 2], ['coarse_dirt', 2]], wall: [['bone_block', 4], ['calcite', 2], ['white_terracotta', 1]], ceil: [['bone_block', 3], ['calcite', 1]], stairs: 'diorite_stairs', pillar: 'bone_block', accent: 'red_nether_bricks',
				light: ['shroomlight', 'embed'], fog: '#33211a', ambient: 5, decor: [['ribs', 4], ['bones', 3], ['boulders', 2, 'calcite'], ['plants', 1, ['dead_bush', 'short_dry_grass']]],
			},
			mobs: { melee: ['husk', 'zombie'], ranged: ['parched', 'skeleton'], swarm: ['silverfish', 'silverfish'], brute: ['zoglin'], special: ['witch'] },
		},
		{
			id: 'palafitas', name: 'Palafitas da Bruxa', form: 'arquipelago', params: { spread: 1 }, dimension: 'overworld', biomes: ['swamp'],
			pitch: 'Doze cabanas, doze caldeirões e uma receita que pede visitas.',
			mechanic: { id: 'brew', name: 'Caldeirões', danger: 'A névoa verde se espalha pelo chão enquanto o caldeirão ferve.', trick: 'Use o caldeirão: ele limpa a névoa e dá uma poção forte ao acaso.', from: 'Path of Exile 2, The Witcher 3' },
			theme: {
				floor: [['mud', 3], ['moss_block', 2], ['mangrove_planks', 2]], wall: [['mud', 3], ['packed_mud', 2]], bridge: [['spruce_planks', 3], ['oak_planks', 2]], stairs: 'spruce_stairs', pillar: 'oak_log', accent: 'spruce_planks',
				light: ['lantern', 'post'], fog: '#4a5a3a', ambient: 5, sky: '#5d6b4c', fogDistance: 42, liquid: 'water', liquidLevel: -3, tint: { grass: '#6a7039', leaves: '#6a7039', water: '#617b64' },
				decor: [['huts', 3], ['plants', 3, ['blue_orchid', 'fern', 'red_mushroom', 'brown_mushroom']], ['cauldrons', 2], ['mushroomGiant', 2]],
			},
			mobs: { melee: ['zombie', 'slime'], ranged: ['bogged', 'bogged'], swarm: ['cave_spider'], brute: ['zombie_villager', 'vindicator'], special: ['witch', 'witch'] },
		},
	);
})();
