/**
 * Leva para o mod os dados do protótipo e as plantas de referência que o teste em Java confere.
 * Uso: node ferramentas/exportar-mod.cjs [sementes por combinação]
 */
const { fork } = require('node:child_process');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');

const root = path.join(__dirname, '..', '..');

function catalog(D) {
	const pick = (object, keys) => Object.fromEntries(keys.filter((key) => object[key] !== undefined).map((key) => [key, object[key]]));
	return {
		rarities: D.Rarities.map((r) => ({ phases: 0, ...r })),
		affixes: D.Affixes.map((a) => ({ ...pick(a, ['id', 'name', 'text']), boss: !!a.boss })),
		blessings: D.Blessings.map((b) => ({ ...pick(b, ['id', 'name', 'icon', 'text']), ...(b.id === 'esquiva' && { text: '15% de chance de escapar de um golpe' }) })),
		pacts: D.Pacts.map((p) => ({ ...pick(p, ['id', 'name', 'text', 'reward']), boss: !!p.boss })),
		traits: D.EliteTraits,
		mobs: Object.fromEntries(Object.entries(D.Mobs).map(([id, mob]) => [id, pick(mob, ['role', 'hp', 'damage', 'speed', 'cost', 'onHit', 'own'])])),
		types: D.Types.map((type) => {
			const { light: [light, lightMode], ...theme } = type.theme;
			return {
				...pick(type, ['id', 'name', 'form', 'dimension', 'biomes', 'pitch', 'mobs', 'rooms', 'boss', 'rarity', 'portal', 'week', 'minutes', 'params']),
				...(type.id === 'vale' && { boss: { ...type.boss, text: 'A armadura segura tudo pela frente. Quando o machado prender no chão, bata pelas costas.' } }),
				mechanic: pick(type.mechanic, ['id', 'name', 'danger', 'trick']),
				areas: type.land?.names,
				theme: { ...theme, light, lightMode },
			};
		}),
	};
}

/** Partículas e som de fundo do lugar onde a masmorra fica, quando o jogo já tem um próprio. */
const MOOD = {
	brasa: ['ash', 'nether_wastes'], bastiao: ['crimson_spore', 'crimson_forest'], avesso: ['warped_spore', 'warped_forest'], almas: ['ash', 'soul_sand_valley'], basalto: ['white_ash', 'basalt_deltas'],
	vale: ['ash'], cidade: ['white_ash'], corpo: ['ash', 'crimson_forest'],
};

/** Cada masmorra vira um bioma: névoa, céu, grama e água valem assim em qualquer mod gráfico. */
function biome(type) {
	const { fog, sky, ambient = 4, tint = {}, fogDistance = sky ? 80 : 46, flooded } = type.theme;
	const [particle, place = 'cave'] = MOOD[type.id] ?? [];
	const base = [1, 3, 5].map((i) => parseInt(fog.slice(i, i + 2), 16)), top = Math.max(...base, 1);
	const light = '#' + base.map((c) => Math.round((9 + ambient * 5.5) * (0.8 + 0.2 * c / top)).toString(16).padStart(2, '0')).join('');
	const noise = place === 'cave' ? { mood: { block_search_extent: 8, offset: 2, sound: 'minecraft:ambient.cave', tick_delay: 6000 } }
		: { loop: `minecraft:ambient.${place}.loop`, additions: { sound: `minecraft:ambient.${place}.additions`, tick_chance: 0.0111 } };
	return {
		attributes: {
			'minecraft:audio/ambient_sounds': noise,
			'minecraft:visual/ambient_light_color': light,
			...(particle && { 'minecraft:visual/ambient_particles': [{ particle: { type: `minecraft:${particle}` }, probability: 0.012 }] }),
			'minecraft:visual/fog_color': fog,
			'minecraft:visual/fog_end_distance': Math.round(fogDistance * 1.35),
			'minecraft:visual/fog_start_distance': Math.round(fogDistance * 0.15),
			'minecraft:visual/sky_color': sky ?? fog,
			'minecraft:visual/water_fog_color': tint.water ?? fog,
			...(flooded && { 'minecraft:visual/water_fog_end_distance': fogDistance * 1.6 }),
		},
		carvers: [],
		downfall: 0.5,
		effects: { dry_foliage_color: tint.leaves ?? '#59ae30', foliage_color: tint.leaves ?? '#59ae30', grass_color: tint.grass ?? '#79c05a', water_color: tint.water ?? '#3f76e4' },
		features: [],
		has_precipitation: false,
		spawn_costs: {},
		spawners: {},
		temperature: 0.5,
	};
}

function writeBiomes(D) {
	const folder = path.join(root, 'src/main/resources/data/servidorsurvival/worldgen/biome/masmorra');
	fs.mkdirSync(folder, { recursive: true });
	for (const type of D.Types) fs.writeFileSync(path.join(folder, `${type.id}.json`), `${JSON.stringify(biome(type), null, '\t')}\n`);
}

function digest(D, made) {
	const { plan, world } = made;
	const names = D.Blocks.list.map((block) => D.hash(block.id));
	let h = 0x811c9dc5;
	for (let i = 0; i < world.block.length; i++) {
		h = Math.imul(h ^ names[world.block[i]], 0x01000193);
		h = Math.imul(h ^ world.meta[i], 0x01000193);
	}
	const rooms = plan.rooms.map((r) => [r.x, r.y, r.z, r.rx, r.rz, r.h, r.shape, r.kind, r.depth, r.reward ?? '-', r.holds?.key?.id ?? '-'].join());
	const links = plan.links.map((l) => [l.a, l.b, l.lock ?? '-', l.key?.id ?? '-', l.path?.length ?? 0].join());
	const props = world.props.map((p) => [p.type, p.x, p.y, p.z].join());
	return [world.nx, world.ny, world.nz, h >>> 0, D.hash(rooms.join(';')), D.hash(links.join(';')), D.hash(props.join(';')), made.affixes.join('+') || '-'].join(' ');
}

if (process.send) {
	const D = require('../testes/carregar.cjs');
	const [, , part, parts, seeds] = process.argv.map(Number);
	const rows = [];
	D.Types.forEach((type, t) => {
		if (t % parts !== part) return;
		for (const rarity of D.raritiesOf(type)) for (let s = 0; s < seeds; s++) {
			const made = D.generate({ type, rarity, seed: `referencia${s}` });
			made.affixes = made.affixes.map((a) => a.id);
			rows.push([t, `${type.id} ${rarity.id} referencia${s} ${digest(D, made)}`]);
		}
	});
	process.send(rows);
	process.disconnect();
} else {
	const D = require('../testes/carregar.cjs');
	fs.writeFileSync(path.join(root, 'src/main/resources/masmorras.json'), `${JSON.stringify(catalog(D), null, '\t')}\n`);
	writeBiomes(D);
	const seeds = Number(process.argv[2] ?? 2);
	const parts = Math.max(2, Math.min(12, os.cpus().length - 3));
	const all = [];
	let left = parts;
	for (let p = 0; p < parts; p++) {
		const child = fork(__filename, [p, parts, seeds]);
		child.on('message', (rows) => all.push(...rows));
		child.on('exit', () => {
			if (--left) return;
			all.sort((a, b) => a[0] - b[0] || (a[1] < b[1] ? -1 : 1));
			fs.writeFileSync(path.join(root, 'src/test/resources/masmorras-referencia.txt'), `${all.map((row) => row[1]).join('\n')}\n`);
			console.log(`${all.length} plantas de referência`);
		});
	}
}
