(function () {
	const D = globalThis.Dungeon;

	// Atrás de cada portal épico, lendário ou mítico há uma terra feita para ele.
	const types = [
		{
			id: 'arrancada', name: 'Terra Arrancada', rarity: 'epica', portal: 'epica', land: D.VastRules.arrancada, minutes: 26,
			pitch: 'A mão puxou um pedaço do mundo para cá. A mata veio junto.',
			mechanic: { id: 'slam', name: 'A mão procura', danger: 'Uma sombra cresce no chão e os dedos descem em cima dela.', trick: 'A mão não escolhe quem esmaga: leve a horda para debaixo da sombra.', from: 'Shadow of the Colossus, Zelda' },
			theme: {
				floor: [['polished_deepslate', 3], ['deepslate_tiles', 3], ['cracked_deepslate_tiles', 2]], wall: [['deepslate_bricks', 4], ['cracked_deepslate_bricks', 2], ['cobbled_deepslate', 2], ['obsidian', 1]], ceil: 'deepslate_tiles', base: 'polished_blackstone', path: [['polished_deepslate', 2], ['gravel', 1]],
				stairs: 'deepslate_brick_stairs', pillar: 'polished_blackstone', accent: 'crying_obsidian', light: ['soul_lantern', 'post'], post: 'polished_blackstone_wall', fog: '#241a38', ambient: 6, sky: '#8f7fc0', fogDistance: 190, far: 300, storm: 0.6, tint: { grass: '#6f8a4a', leaves: '#4f7a3a' },
				decor: [['brokenPillars', 3], ['crystals', 3, 'amethyst_block'], ['tombs', 1], ['skulls', 1], ['roots', 2]],
			},
			mobs: { melee: ['zombie', 'zombie_villager'], ranged: ['skeleton', 'pillager'], swarm: ['endermite', 'vex'], brute: ['enderman', 'vindicator'], special: ['creeper', 'witch'] },
			boss: { name: 'O Dono da Mão', mob: 'enderman', scale: 3, attacks: ['shock', 'rain', 'blink', 'pull', 'charge', 'clones'], text: 'Luta entre os próprios dedos. A mão esmaga o que estiver embaixo, inclusive ele.' },
		},
		{
			id: 'mata', name: 'Mata Sem Fim', rarity: 'epica', portal: 'arvore', land: D.VastRules.mata, minutes: 27,
			pitch: 'Troncos do tamanho de torres. Entre eles, alguma coisa anda quando a luz acaba.',
			mechanic: { id: 'dark', name: 'Longe da luz', danger: 'No escuro, a mata percebe você. Quando o medidor enche, ela manda os rangedores.', trick: 'As lanternas das estradas esvaziam o medidor. Saia da trilha em trechos curtos.', from: 'Zelda: Tears of the Kingdom, Don’t Starve' },
			theme: {
				floor: [['moss_block', 3], ['rooted_dirt', 3], ['podzol', 2]], wall: [['dark_oak_wood', 5], ['stripped_dark_oak_wood', 1], ['mossy_cobblestone', 1]], ceil: 'dark_oak_wood', base: 'mossy_cobblestone', path: [['rooted_dirt', 2], ['coarse_dirt', 2]],
				stairs: 'mossy_cobblestone_stairs', pillar: 'dark_oak_log', accent: 'stripped_dark_oak_wood', light: ['ochre_froglight', 'embed'], fog: '#16211a', ambient: 4, sky: '#5f7f78', fogDistance: 105, far: 190, tint: { grass: '#5a7d3a', leaves: '#3f6b2a', water: '#2f5a4a' },
				decor: [['plants', 4, ['fern', 'brown_mushroom', 'red_mushroom']], ['roots', 3], ['mushroomGiant', 3], ['logs', 2], ['webs', 1]],
			},
			mobs: { melee: ['zombie', 'spider'], ranged: ['bogged', 'skeleton'], swarm: ['cave_spider', 'wolf'], brute: ['creaking', 'ravager'], special: ['witch', 'creeper'] },
			boss: { name: 'O Coração da Mata', mob: 'creaking', scale: 3, attacks: ['shock', 'summon', 'puddles', 'charge', 'wall', 'rain'], text: 'A árvore da entrada tem raízes aqui dentro. Ele é uma delas.' },
		},
		{
			id: 'serra', name: 'Serra Adormecida', rarity: 'epica', portal: 'montanha', land: D.VastRules.serra, minutes: 27,
			pitch: 'Os caçadores construíram a vila em volta do morro mais alto. Foi o único que se mexeu.',
			mechanic: { id: 'exhale', name: 'O sopro da montanha', danger: 'Ela puxa o ar e depois sopra a serra inteira. Quem estiver longe do fogo vira gelo.', trick: 'Espere ao lado de uma fogueira ou debaixo de um teto. A horda também congela, e gelo quebra com o dobro do dano.', from: 'Zelda: Breath of the Wild, Monster Hunter' },
			theme: {
				floor: [['spruce_planks', 6], ['stripped_spruce_wood', 1]], wall: [['stone_bricks', 4], ['cobblestone', 3], ['andesite', 2]], ceil: 'spruce_planks', base: 'cobblestone', path: [['cobblestone', 3], ['gravel', 1]],
				stairs: 'spruce_stairs', pillar: 'spruce_log', accent: 'stripped_spruce_wood', light: ['campfire', 'floor'], fog: '#a9bccb', ambient: 6, sky: '#a8bccd', fogDistance: 150, far: 260, storm: 0.45, tint: { leaves: '#619961' },
				decor: [['iceSpikes', 2], ['barrels', 2], ['logs', 2], ['bones', 2], ['carpetPatch', 2, 'snow']],
			},
			mobs: { melee: ['zombie', 'goat'], ranged: ['stray', 'snow_golem'], swarm: ['wolf', 'fox'], brute: ['polar_bear', 'vindicator'], special: ['breeze', 'witch'] },
			boss: { name: 'Frostmaw', mob: 'frostmaw', scale: 1.6, attacks: ['frost', 'leap', 'shock', 'charge'], text: 'A montanha é a mãe. Este é só o filhote, e o sopro dela não o congela. Bata depois de cada salto.' },
		},
		{
			id: 'vale', name: 'Vale do Olho', rarity: 'lendaria', portal: 'lendaria', land: D.VastRules.vale, minutes: 34,
			pitch: 'Ele fica no alto, no meio de tudo. De qualquer lugar do vale dá para vê-lo. O contrário também.',
			mechanic: { id: 'watched', name: 'O olhar', danger: 'Quando a pálpebra abre, quem estiver à vista do olho é marcado e o raio desce.', trick: 'Fique atrás de pedra, muro ou dentro de uma construção até ele fechar.', from: 'O Senhor dos Anéis, Zelda: Ocarina of Time' },
			theme: {
				floor: [['polished_blackstone_bricks', 4], ['cracked_polished_blackstone_bricks', 2], ['blackstone', 1]], wall: [['polished_blackstone_bricks', 4], ['blackstone', 3], ['cracked_polished_blackstone_bricks', 2]], ceil: 'blackstone', base: 'gilded_blackstone', path: [['polished_blackstone', 2], ['gravel', 1]],
				stairs: 'polished_blackstone_brick_stairs', pillar: 'polished_blackstone', accent: 'gilded_blackstone', light: ['shroomlight', 'embed'], fog: '#2c1a10', ambient: 5, sky: '#b08a5c', fogDistance: 230, far: 340, storm: 0.8,
				decor: [['chains', 3], ['brazier', 3], ['brokenPillars', 2], ['cages', 2], ['skulls', 1]],
			},
			mobs: { melee: ['zombified_piglin', 'husk'], ranged: ['parched', 'blaze'], swarm: ['magma_cube', 'vex'], brute: ['wither_skeleton', 'piglin_brute'], special: ['evoker', 'creeper'] },
			boss: { name: 'Ferrous Wroughtnaut', mob: 'wroughtnaut', scale: 1.5, attacks: ['cleave', 'whirl', 'shock', 'charge'], text: 'A armadura segura quase tudo pela frente. Bata pelas costas ou quando o machado prender no chão.' },
		},
		{
			id: 'cidade', name: 'Cidade em Cinzas', rarity: 'lendaria', portal: 'dragao', land: D.VastRules.cidade, minutes: 34,
			pitch: 'Um reino inteiro queimou em uma noite. O dragão ainda não foi embora.',
			mechanic: { id: 'dragonfire', name: 'Voo rasante', danger: 'O dragão cruza o céu e queima uma faixa inteira da rua.', trick: 'Debaixo de um teto o fogo não chega. Na rua, saia da faixa e deixe a horda dentro dela.', from: 'Skyrim, World of Warcraft' },
			theme: {
				floor: [['stone_bricks', 4], ['cracked_stone_bricks', 3], ['cobblestone', 1]], wall: [['stone_bricks', 4], ['cracked_stone_bricks', 3], ['cobbled_deepslate', 2]], ceil: 'dark_oak_planks', roof: [['deepslate_tiles', 4], ['cracked_deepslate_tiles', 2]], base: 'deepslate_bricks', path: [['cobblestone', 2], ['stone_bricks', 2]],
				stairs: 'stone_brick_stairs', pillar: 'dark_oak_log', accent: 'polished_deepslate', light: ['lantern', 'post'], fog: '#3a2620', ambient: 6, sky: '#c78a5f', fogDistance: 170, far: 270, storm: 0.35,
				decor: [['barrels', 3], ['tables', 2], ['shelves', 2], ['brazier', 2], ['banners', 2, 'red_wool'], ['rubble', 2, 'cobblestone']],
			},
			mobs: { melee: ['zombie_villager', 'husk'], ranged: ['pillager', 'skeleton'], swarm: ['silverfish', 'phantom'], brute: ['vindicator', 'ravager'], special: ['evoker', 'illusioner'] },
			boss: { name: 'Dragão de Fogo', mob: 'fire_dragon', scale: 3.8, attacks: ['firestream', 'flyby', 'wingblast', 'charge', 'leap'], text: 'O mesmo que queimou as ruas até aqui. Depois de cada voo ele pousa cansado: é a hora de bater.' },
		},
		{
			id: 'corpo', name: 'Dentro do Soberano', rarity: 'mitica', portal: 'mitica', land: D.VastRules.corpo, minutes: 44,
			pitch: 'Costelas, pulmões, estômago, medula. No fim do caminho, um coração do tamanho de um castelo.',
			mechanic: { id: 'beat', name: 'A batida', danger: 'A cada batida do coração, tudo o que vive aqui corre mais por alguns segundos.', trick: 'Logo depois eles perdem o fôlego: ficam lentos e sofrem muito mais dano.', from: 'God of War, Hollow Knight' },
			theme: {
				floor: [['red_nether_bricks', 3], ['nether_wart_block', 3], ['red_terracotta', 2]], wall: [['nether_wart_block', 4], ['red_terracotta', 3], ['netherrack', 2]], ceil: [['nether_wart_block', 3], ['red_terracotta', 2]], base: 'red_nether_bricks', path: [['bone_block', 2], ['packed_mud', 1]],
				stairs: 'red_nether_brick_stairs', pillar: 'bone_block', accent: 'bone_block', light: ['shroomlight', 'embed'], fog: '#2a0a0a', ambient: 7, fogDistance: 120, far: 210, liquid: 'lava',
				decor: [['ribs', 3], ['bones', 3], ['skulls', 2], ['pools', 1, 'lava'], ['hanging', 2, 'weeping_vines']],
			},
			mobs: { melee: ['zombified_piglin', 'zombie'], ranged: ['blaze', 'skeleton'], swarm: ['magma_cube', 'silverfish'], brute: ['zoglin', 'wither_skeleton'], special: ['ghast', 'evoker'] },
			boss: { name: 'O Guardião do Coração', mob: 'warden', scale: 2.6, attacks: ['shock', 'charge', 'pull', 'rain', 'beam', 'summon'], text: 'Cada batida acima de vocês o deixa mais rápido. Espere ela passar.' },
		},
		{
			id: 'fundo', name: 'O Fundo', rarity: 'mitica', portal: 'abissal', land: D.VastRules.fundo, minutes: 44,
			pitch: 'O mar inteiro está em cima de você, parado, segurado por alguma coisa. Ela tem oito braços.',
			mechanic: { id: 'tentacles', name: 'Oito braços', danger: 'A água escurece em uma faixa do chão e um tentáculo cai sobre ela.', trick: 'O tentáculo fica um instante preso no chão: golpeie-o e ele esmaga a horda ao se debater.', from: 'Zelda: The Wind Waker, God of War' },
			theme: {
				floor: [['prismarine_bricks', 4], ['dark_prismarine', 2], ['prismarine', 2]], wall: [['dark_prismarine', 3], ['prismarine_bricks', 3], ['prismarine', 2]], ceil: 'dark_prismarine', base: 'dark_prismarine', path: [['prismarine_bricks', 2], ['gravel', 1]],
				stairs: 'prismarine_brick_stairs', pillar: 'quartz_pillar', accent: 'waxed_oxidized_cut_copper', light: ['sea_lantern', 'embed'], fog: '#0a2c38', ambient: 7, sky: '#4fa0b0', fogDistance: 130, far: 220, tint: { water: '#2f7f9f' },
				decor: [['corals', 4], ['sponges', 1], ['pots', 2], ['brokenPillars', 2], ['pipes', 1]],
			},
			mobs: { melee: ['drowned', 'drowned', 'zombie'], ranged: ['guardian', 'bogged'], swarm: ['pufferfish', 'silverfish'], brute: ['zombie_nautilus', 'elder_guardian'], special: ['witch', 'breeze'] },
			boss: { name: 'O Rei Afogado', mob: 'drowned', scale: 3.4, attacks: ['wall', 'shock', 'summon', 'pull', 'puddles', 'charge'], text: 'Afundou a própria cidade para não a entregar. Os braços lutam por ele.' },
		},
	];

	const WEEK = { epica: 1, lendaria: 2, mitica: 4 };
	for (const type of types) D.Types.push({ form: 'vastidao', dimension: 'any', biomes: [], index: D.Types.length, week: WEEK[type.rarity], seedName: type.id, ...type });

	D.PortalNames = { epica: 'A Garra', arvore: 'A Faminta', montanha: 'A Montanha', lendaria: 'O Olho', dragao: 'O Vigia de Ossos', mitica: 'O Soberano', abissal: 'O Afogador' };

	/** As 40 comuns param na rara. Da épica em diante, só as terras feitas para os portais. */
	const BASIC = new Set(['comum', 'incomum', 'rara']);
	D.raritiesOf = (type) => D.Rarities.filter((r) => (type.rarity ? r.id === type.rarity : BASIC.has(r.id)));
})();
