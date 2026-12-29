(function () {
	const D = globalThis.Dungeon;

	/**
	 * Papéis: enxame, corpo, distancia, bruto, especial, apoio.
	 * `ai` escolhe o comportamento no protótipo. No mod, cada mob mantém a inteligência do jogo.
	 */
	const m = (name, role, hp, damage, speed, cost, ai, extra = {}) => ({ name, role, hp, damage, speed, cost, ai, scale: 1, reach: 1.6, width: 0.6, height: 1.95, ...extra });

	D.Mobs = {
		zombie: m('Zumbi', 'corpo', 20, 3, 2.3, 2, 'melee'),
		husk: m('Zumbi-múmia', 'corpo', 22, 3.5, 2.3, 2, 'melee', { onHit: 'slow' }),
		drowned: m('Afogado', 'corpo', 20, 3, 2.3, 2, 'melee', { swims: true }),
		zombie_villager: m('Aldeão zumbi', 'corpo', 20, 3, 2.3, 2, 'melee'),
		zombified_piglin: m('Piglin zumbificado', 'corpo', 20, 5, 2.6, 3, 'melee'),
		skeleton: m('Esqueleto', 'distancia', 16, 3, 2.4, 3, 'ranged', { shot: 'arrow' }),
		stray: m('Esqueleto errante', 'distancia', 16, 3, 2.4, 3, 'ranged', { shot: 'arrow', onHit: 'slow' }),
		bogged: m('Esqueleto do brejo', 'distancia', 14, 3, 2.4, 3, 'ranged', { shot: 'arrow', onHit: 'poison' }),
		parched: m('Esqueleto ressequido', 'distancia', 16, 3, 2.3, 3, 'ranged', { shot: 'arrow', onHit: 'weak' }),
		wither_skeleton: m('Esqueleto Wither', 'bruto', 28, 6, 2.6, 5, 'melee', { onHit: 'wither', height: 2.4, width: 0.7 }),
		spider: m('Aranha', 'corpo', 16, 2.5, 3, 2, 'leaper', { height: 0.9, width: 1.3 }),
		cave_spider: m('Aranha das cavernas', 'enxame', 12, 2, 3.1, 2, 'leaper', { onHit: 'poison', height: 0.6, width: 0.8 }),
		creeper: m('Creeper', 'especial', 20, 12, 2.4, 4, 'exploder', { height: 1.7 }),
		silverfish: m('Traça', 'enxame', 8, 1.5, 3, 1, 'melee', { height: 0.4, width: 0.5 }),
		endermite: m('Endermite', 'enxame', 8, 1.5, 3, 1, 'melee', { height: 0.4, width: 0.5 }),
		slime: m('Slime', 'corpo', 16, 3, 2.4, 2, 'hopper', { height: 1, width: 1, splits: true }),
		magma_cube: m('Cubo de magma', 'corpo', 18, 4, 2.6, 3, 'hopper', { height: 1, width: 1, splits: true }),
		sulfur_cube: m('Cubo de enxofre', 'corpo', 18, 3, 2.5, 3, 'hopper', { height: 1, width: 1, onDeath: 'gas' }),
		witch: m('Bruxa', 'apoio', 26, 3, 2, 5, 'support', { shot: 'potion' }),
		vindicator: m('Vingador', 'bruto', 24, 7, 2.8, 5, 'melee'),
		pillager: m('Saqueador', 'distancia', 22, 4, 2.4, 3, 'ranged', { shot: 'arrow' }),
		evoker: m('Invocador', 'apoio', 24, 5, 2, 7, 'caster', { shot: 'fangs' }),
		illusioner: m('Ilusionista', 'especial', 28, 4, 2.4, 7, 'ranged', { shot: 'arrow' }),
		vex: m('Vex', 'enxame', 10, 3.5, 3.4, 2, 'flyer', { height: 0.8, width: 0.4 }),
		ravager: m('Devastador', 'bruto', 70, 9, 2.5, 12, 'charger', { height: 2.2, width: 1.95, reach: 2.6 }),
		blaze: m('Blaze', 'distancia', 20, 4, 2.4, 4, 'floater', { shot: 'fire', height: 1.8 }),
		breeze: m('Breeze', 'especial', 30, 3, 3, 6, 'jumper', { shot: 'wind', height: 1.77 }),
		ghast: m('Ghast', 'especial', 16, 8, 1.6, 6, 'bomber', { shot: 'fireball', height: 4, width: 4 }),
		guardian: m('Guardião', 'distancia', 26, 5, 2, 4, 'swimmer', { shot: 'beam', height: 0.85, width: 0.85 }),
		elder_guardian: m('Guardião ancião', 'bruto', 70, 8, 1.6, 12, 'swimmer', { shot: 'beam', height: 2, width: 2 }),
		enderman: m('Enderman', 'bruto', 36, 7, 3, 6, 'blinker', { height: 2.9 }),
		shulker: m('Shulker', 'distancia', 28, 3, 0, 5, 'turret', { shot: 'homing', onHit: 'levitate', height: 1, width: 1 }),
		phantom: m('Phantom', 'enxame', 14, 3.5, 4.2, 3, 'swooper', { height: 0.5, width: 0.9 }),
		piglin: m('Piglin', 'distancia', 16, 4, 2.6, 3, 'ranged', { shot: 'arrow' }),
		piglin_brute: m('Piglin bruto', 'bruto', 45, 9, 2.8, 8, 'melee'),
		hoglin: m('Hoglin', 'bruto', 40, 6, 2.8, 7, 'charger', { height: 1.4, width: 1.4, reach: 2.2 }),
		zoglin: m('Zoglin', 'bruto', 42, 7, 2.9, 8, 'charger', { height: 1.4, width: 1.4, reach: 2.2 }),
		bee: m('Abelha', 'enxame', 9, 2, 3.4, 1, 'flyer', { onHit: 'poison', height: 0.6, width: 0.7 }),
		wolf: m('Lobo', 'enxame', 14, 3, 3.4, 2, 'leaper', { height: 0.85 }),
		fox: m('Raposa', 'enxame', 10, 2, 3.6, 1, 'leaper', { height: 0.7 }),
		polar_bear: m('Urso-polar', 'bruto', 40, 7, 2.6, 7, 'melee', { height: 1.4, width: 1.4, reach: 2.2 }),
		goat: m('Cabra', 'corpo', 16, 4, 2.8, 3, 'charger', { height: 1.3, width: 0.9 }),
		panda: m('Panda', 'bruto', 36, 6, 2.2, 6, 'melee', { height: 1.25, width: 1.3, reach: 2.1 }),
		creaking: m('Rangedor', 'especial', 30, 6, 3.4, 5, 'stalker', { height: 2.7, width: 0.9 }),
		warden: m('Warden', 'bruto', 180, 14, 2.6, 30, 'melee', { height: 2.9, width: 0.9, reach: 2.4 }),
		iron_golem: m('Golem de ferro', 'bruto', 70, 9, 2, 12, 'melee', { height: 2.7, width: 1.4, reach: 2.4 }),
		copper_golem: m('Golem de cobre', 'enxame', 12, 2, 2.6, 2, 'melee', { height: 0.98, width: 0.5 }),
		camel_husk: m('Camelo-múmia', 'bruto', 40, 6, 2.6, 7, 'charger', { height: 2.3, width: 1.7, reach: 2.4 }),
		zombie_nautilus: m('Náutilo zumbi', 'bruto', 30, 5, 3, 5, 'swimmer', { shot: 'dash', height: 0.95, width: 0.9 }),
		pufferfish: m('Baiacu', 'enxame', 8, 2, 1.8, 1, 'swimmer', { shot: 'none', onHit: 'poison', height: 0.7, width: 0.7 }),
		mooshroom: m('Coguvaca', 'bruto', 34, 5, 2.2, 5, 'charger', { height: 1.4, width: 0.9, reach: 2 }),
		snow_golem: m('Golem de neve', 'distancia', 12, 2, 2, 2, 'ranged', { shot: 'snowball', onHit: 'slow', height: 1.9 }),
		wither: m('Wither', 'bruto', 200, 8, 2.4, 40, 'floater', { shot: 'skull', height: 3.5, width: 0.9 }),

		// Chefes com modelo e golpes próprios. Só aparecem na sala do chefe.
		wroughtnaut: m('Ferrous Wroughtnaut', 'bruto', 200, 9, 2.2, 40, 'melee', { height: 3.2, width: 1.7, reach: 3.4, plated: true, own: true }),
		frostmaw: m('Frostmaw', 'bruto', 200, 9, 2.6, 40, 'melee', { height: 3, width: 2.3, reach: 3, onHit: 'slow', own: true }),
		fire_dragon: m('Dragão de Fogo', 'bruto', 200, 9, 2.4, 40, 'melee', { height: 1.6, width: 1.4, reach: 2.4, arrives: true, own: true }),
	};
})();
