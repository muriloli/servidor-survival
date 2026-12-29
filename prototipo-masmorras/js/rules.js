(function () {
	const D = globalThis.Dungeon;

	/** A raridade define tamanho e quantidade de surpresas; o nível define só os números. */
	D.Rarities = [
		{ id: 'comum', name: 'Comum', color: '#c9c9c9', chance: 46, rooms: [8, 9], levels: [1, 15], affixes: 0, waves: 2, elites: 0, bossRadius: 12, secrets: 1, minutes: 8, seals: 0, budget: 1 },
		{ id: 'incomum', name: 'Incomum', color: '#5fc45f', chance: 27, rooms: [10, 12], levels: [10, 25], affixes: 1, waves: 2, elites: 0.12, bossRadius: 12, secrets: 1, minutes: 11, seals: 2, budget: 1.15 },
		{ id: 'rara', name: 'Rara', color: '#4d8fe0', chance: 15, rooms: [13, 15], levels: [20, 40], affixes: 2, waves: 3, elites: 0.2, bossRadius: 13, secrets: 2, minutes: 15, seals: 2, budget: 1.3 },
		{ id: 'epica', name: 'Épica', color: '#a45ee0', chance: 8, rooms: [16, 19], levels: [35, 55], affixes: 3, waves: 3, elites: 0.28, bossRadius: 13, phases: 3, secrets: 2, minutes: 19, seals: 3, budget: 1.5 },
		{ id: 'lendaria', name: 'Lendária', color: '#e8a33a', chance: 3, rooms: [20, 24], levels: [50, 65], affixes: 4, waves: 4, elites: 0.36, bossRadius: 14, phases: 3, secrets: 3, minutes: 24, seals: 3, budget: 1.7 },
		{ id: 'mitica', name: 'Mítica', color: '#e0503f', chance: 1, rooms: [25, 30], levels: [60, 70], affixes: 5, waves: 4, elites: 0.45, bossRadius: 14, phases: 4, secrets: 3, minutes: 30, seals: 4, budget: 2 },
	];

	D.maxLevel = 70;

	/** Os números seguem a conta do gerador de desafio do jogo: mais jogadores, mais mobs, não mobs mais duros. */
	D.scaling = function (level, players, week = 1) {
		const season = [[0, 0], [15, 10], [30, 20], [45, 30], [60, 40], [80, 55]][D.clamp(week, 1, 6) - 1];
		return {
			health: (1 + 0.045 * (level - 1)) * (1 + season[0] / 100),
			damage: (1 + 0.025 * (level - 1)) * (1 + season[1] / 100),
			count: 1 + 0.45 * (players - 1),
			atOnce: 5 + 2 * players,
			boss: 1 + 0.75 * (players - 1),
			gear: 1 + 0.045 * (level - 1),
			armor: 1 + 0.025 * (level - 1),
		};
	};

	/** Regras extras da masmorra. Cada uma muda o jeito de lutar, não só o número. */
	D.Affixes = [
		{ id: 'tiranica', name: 'Tirânica', text: 'O chefe e os minichefes têm mais vida e batem mais forte.', from: 'WoW', boss: true },
		{ id: 'fortificada', name: 'Fortificada', text: 'Os mobs comuns têm mais vida.', from: 'WoW' },
		{ id: 'uniao', name: 'União', text: 'Quando um mob morre, os vizinhos ficam mais fortes. Espalhe o dano.', from: 'WoW' },
		{ id: 'estouro', name: 'Estouro', text: 'Mobs mortos deixam uma explosão atrasada no chão.', from: 'WoW' },
		{ id: 'sangue', name: 'Poças de sangue', text: 'Mobs mortos deixam uma poça que cura os outros. Puxe a luta para longe.', from: 'WoW' },
		{ id: 'furia', name: 'Fúria', text: 'Com pouca vida, os mobs ficam mais rápidos.', from: 'WoW' },
		{ id: 'rancor', name: 'Rancor', text: 'De vez em quando, um vex sai do corpo de quem morreu.', from: 'WoW' },
		{ id: 'vulcanica', name: 'Vulcânica', text: 'Jatos de fogo saem do chão perto de quem fica parado.', from: 'WoW' },
		{ id: 'tempestade', name: 'Tempestade', text: 'Raios caem durante as lutas. Eles também acertam os mobs.', from: 'Path of Exile 2' },
		{ id: 'veloz', name: 'Veloz', text: 'Os mobs andam e atacam mais rápido.', from: 'Path of Exile 2' },
		{ id: 'escudos', name: 'Escudos', text: 'Os mobs chegam com uma camada extra de proteção que some com três golpes.', from: 'Path of Exile 2' },
		{ id: 'penumbra', name: 'Penumbra', text: 'A visão encurta e as luzes enfraquecem.', from: 'Diablo IV' },
		{ id: 'fome', name: 'Fome', text: 'As poções curam metade, mas os mobs soltam mais corações.', from: 'Path of Exile 2' },
		{ id: 'sombra', name: 'Sombra à espreita', text: 'Uma sombra que não morre segue o grupo. Ela é lenta, mas não para.', from: 'Path of Exile 2' },
		{ id: 'tesouro', name: 'Fartura', text: 'Os mobs são mais numerosos e os baús, mais generosos.', from: 'Diablo IV' },
		{ id: 'elites', name: 'Realeza', text: 'Mais elites aparecem, e cada uma deixa recompensa.', from: 'Path of Exile 2' },
	];

	/** Bênçãos: valem só até sair da masmorra. Aparecem três, escolhe-se uma. */
	D.Blessings = [
		{ id: 'lamina', name: 'Fio cortante', icon: 'iron_sword', text: '+25% de dano corpo a corpo', apply: (p) => { p.melee *= 1.25; } },
		{ id: 'arco', name: 'Corda firme', icon: 'bow', text: '+35% de dano com flechas', apply: (p) => { p.ranged *= 1.35; } },
		{ id: 'vida', name: 'Fôlego', icon: 'golden_apple', text: '+6 de vida máxima e cura completa', apply: (p) => { p.maxHp += 6; p.hp = p.maxHp; } },
		{ id: 'passos', name: 'Passos leves', icon: 'feather', text: '+15% de velocidade', apply: (p) => { p.speed *= 1.15; } },
		{ id: 'sanguessuga', name: 'Sede', icon: 'ghast_tear', text: 'Recupera vida a cada mob derrotado', apply: (p) => { p.leech += 1; } },
		{ id: 'esquiva', name: 'Esquiva longa', icon: 'rabbit_foot', text: 'A esquiva recarrega na metade do tempo', apply: (p) => { p.dodgeCooldown *= 0.5; } },
		{ id: 'espinhos', name: 'Espinhos', icon: 'cactus', text: 'Quem acerta você leva parte do dano', apply: (p) => { p.thorns += 0.6; } },
		{ id: 'critico', name: 'Olho treinado', icon: 'spyglass', text: '20% de chance de dano dobrado', apply: (p) => { p.crit += 0.2; } },
		{ id: 'escudo', name: 'Casca grossa', icon: 'shield', text: 'Recebe 18% menos dano', apply: (p) => { p.armor *= 0.82; } },
		{ id: 'pocao', name: 'Frasco extra', icon: 'potion', text: 'Mais duas poções', apply: (p) => { p.potions += 2; } },
		{ id: 'corrente', name: 'Corrente', icon: 'lightning_rod', text: 'Cada golpe salta para outro mob próximo', apply: (p) => { p.chain += 1; } },
		{ id: 'gelo', name: 'Toque frio', icon: 'blue_ice', text: 'Seus golpes deixam os mobs lentos', apply: (p) => { p.chill = true; } },
		{ id: 'segunda', name: 'Segunda chance', icon: 'totem_of_undying', text: 'Levanta uma vez depois de cair', apply: (p) => { p.revives += 1; } },
		{ id: 'moeda', name: 'Bolso fundo', icon: 'gold_nugget', text: '+50% de moedas até o fim', apply: (p) => { p.coinBonus += 0.5; } },
	];

	/** Pactos: um custo escolhido pelo jogador em troca de mais recompensa no baú final. */
	D.Pacts = [
		{ id: 'vidro', name: 'Pacto de vidro', text: 'Você recebe 30% mais dano', reward: 30, apply: (g) => { g.player.armor *= 1.3; } },
		{ id: 'pressa', name: 'Pacto da pressa', text: 'Os mobs ficam 20% mais rápidos', reward: 25, apply: (g) => { g.modifiers.speed *= 1.2; } },
		{ id: 'multidao', name: 'Pacto da multidão', text: 'As hordas têm 30% mais mobs', reward: 30, apply: (g) => { g.modifiers.count *= 1.3; } },
		{ id: 'sede', name: 'Pacto da sede', text: 'Você perde uma poção agora', reward: 15, apply: (g) => { g.player.potions = Math.max(0, g.player.potions - 1); } },
		{ id: 'tirano', name: 'Pacto do tirano', text: 'O chefe ganha 35% de vida', reward: 35, boss: true, apply: (g) => { g.modifiers.bossHealth *= 1.35; } },
		{ id: 'elite', name: 'Pacto da coroa', text: 'O dobro de elites', reward: 30, apply: (g) => { g.modifiers.elites *= 2; } },
	];

	D.EliteTraits = [
		{ id: 'gelido', name: 'Gélido', color: '#8fd3ff', text: 'deixa lento quem acerta' },
		{ id: 'ardente', name: 'Ardente', color: '#ff8a3c', text: 'deixa fogo por onde passa' },
		{ id: 'vampiro', name: 'Vampiro', color: '#d8455a', text: 'cura-se ao acertar' },
		{ id: 'blindado', name: 'Blindado', color: '#b8c4cc', text: 'resiste a flechas' },
		{ id: 'veloz', name: 'Veloz', color: '#f5e06b', text: 'corre muito' },
		{ id: 'cascata', name: 'Explosivo', color: '#ff6a4d', text: 'explode ao morrer' },
		{ id: 'pastor', name: 'Comandante', color: '#c78cff', text: 'fortalece os que estão perto' },
		{ id: 'magnetico', name: 'Magnético', color: '#7be0c3', text: 'puxa você de tempos em tempos' },
	];

	/** Jeitos de uma horda chegar. O diretor escolhe conforme a sala e o que já aconteceu. */
	D.Formations = [
		{ id: 'cerco', name: 'Cerco', text: 'chega por todos os lados', weight: 4 },
		{ id: 'emboscada', name: 'Emboscada', text: 'três em cada quatro surgem pelas costas', weight: 3 },
		{ id: 'falange', name: 'Falange', text: 'brutos na frente e atiradores atrás', weight: 3 },
		{ id: 'enxame', name: 'Enxame', text: 'muitos mobs fracos de uma vez', weight: 2 },
		{ id: 'gotejo', name: 'Gotejo', text: 'poucos por vez, sem parar', weight: 2 },
		{ id: 'comitiva', name: 'Comitiva', text: 'um elite cercado de guarda-costas', weight: 2 },
	];

	/**
	 * Tipos de sala. `heat` é a intensidade: o gerador alterna picos e descansos.
	 * `reward` é o que o jogador vê na porta antes de entrar.
	 */
	D.RoomKinds = {
		entrada: { name: 'Entrada', heat: 0 },
		campo: { name: 'Área aberta', heat: 0, goal: 'Explore e ache a chave do portão', from: 'Zelda: Tears of the Kingdom, Genshin' },
		horda: { name: 'Horda', heat: 2, weight: 10, goal: 'Derrote as ondas', from: 'Genshin, Hades' },
		elite: { name: 'Elite', heat: 3, weight: 3, goal: 'Derrote o elite e a comitiva', from: 'Path of Exile 2, Diablo IV' },
		minichefe: { name: 'Minichefe', heat: 4, goal: 'Derrote o minichefe', from: 'Zelda, Hades' },
		sobreviver: { name: 'Sobrevivência', heat: 3, weight: 3, goal: 'Aguente até o tempo acabar', from: 'Hades, Path of Exile 2' },
		totens: { name: 'Geradores', heat: 3, weight: 4, goal: 'Quebre os geradores de mobs', from: 'câmaras de desafio do Minecraft' },
		defesa: { name: 'Defesa', heat: 3, weight: 3, goal: 'Proteja o núcleo', from: 'Genshin' },
		fenda: { name: 'Fenda', heat: 3, weight: 2, goal: 'Mate o máximo enquanto a fenda cresce', from: 'Path of Exile 2' },
		ritual: { name: 'Ritual', heat: 3, weight: 2, goal: 'Derrote os mortos dentro do círculo', from: 'Path of Exile 2' },
		almas: { name: 'Colheita', heat: 2, weight: 2, goal: 'Leve as almas até o cálice', from: 'Path of Exile 2' },
		armadilhas: { name: 'Corredor da morte', heat: 2, weight: 3, goal: 'Atravesse as armadilhas até a alavanca', from: 'Path of Exile 2, Zelda' },
		sequencia: { name: 'Enigma dos sinos', heat: 0, weight: 2, goal: 'Repita a ordem dos sinos', from: 'Zelda, Genshin' },
		tochas: { name: 'Enigma das chamas', heat: 0, weight: 2, goal: 'Acenda tudo antes que apague', from: 'Genshin, Zelda' },
		blocos: { name: 'Enigma dos blocos', heat: 0, weight: 2, goal: 'Empurre os blocos até as placas', from: 'Zelda' },
		tesouro: { name: 'Tesouro', heat: 0, goal: 'Abra o baú' },
		segredo: { name: 'Sala secreta', heat: 0 },
		fonte: { name: 'Fonte', heat: -2, goal: 'Descanse e recupere a vida', from: 'Hades' },
		mercador: { name: 'Mercador', heat: -2, goal: 'Gaste as moedas da masmorra', from: 'Hades, Path of Exile 2' },
		altar: { name: 'Altar', heat: -1, goal: 'Aceite um pacto, se quiser', from: 'Path of Exile 2' },
		selo: { name: 'Selo', heat: 2, goal: 'Ative o selo da porta final', from: 'Zelda: Tears of the Kingdom' },
		final: { name: 'Horda final', heat: 5, last: true, goal: 'Derrote as ondas e o elite que vem na última' },
		chefe: { name: 'Chefe', heat: 5, last: true, goal: 'Derrote o chefe' },
	};

	/** Cor e forma juntas: dá para distinguir sem depender só da cor. */
	D.Keys = [
		{ id: 'cobre', name: 'Chave de cobre', color: '#d9825b', block: 'copper_block' },
		{ id: 'ferro', name: 'Chave de ferro', color: '#d6d6d6', block: 'iron_block' },
		{ id: 'ouro', name: 'Chave de ouro', color: '#f2cf4a', block: 'gold_block' },
		{ id: 'esmeralda', name: 'Chave de esmeralda', color: '#3fcf74', block: 'emerald_block' },
	];

	D.LootTiers = [
		{ id: 'comum', name: 'Comum', color: '#c9c9c9', weight: 50 },
		{ id: 'incomum', name: 'Incomum', color: '#5fc45f', weight: 28 },
		{ id: 'raro', name: 'Raro', color: '#4d8fe0', weight: 14 },
		{ id: 'epico', name: 'Épico', color: '#a45ee0', weight: 6 },
		{ id: 'lendario', name: 'Lendário', color: '#e8a33a', weight: 1.8 },
		{ id: 'mitico', name: 'Mítico', color: '#e0503f', weight: 0.2 },
	];

	/** Quanto antes terminar, melhor o baú. O tempo nunca expulsa ninguém. */
	D.Medals = [
		{ name: 'Ouro', share: 0.6, chests: 3, color: '#f2cf4a' },
		{ name: 'Prata', share: 0.8, chests: 2, color: '#d6d6d6' },
		{ name: 'Bronze', share: 1, chests: 1, color: '#d9825b' },
	];
})();
