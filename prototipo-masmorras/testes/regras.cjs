/** Confere os dados: blocos e mobs reais, biomas cobertos, mecânicas prontas e semente que se repete. */
const D = require('./carregar.cjs');
require('../js/palette.js');
require('../js/plan-view.js');

const problems = [];
const expect = (ok, text) => ok || problems.push(text);

const flat = (value) => (Array.isArray(value) ? value.flatMap(flat) : typeof value === 'string' ? [value] : []);
const real = (id) => id === 'void' || id === 'air' || D.Palette[id];

for (const { id } of D.Blocks.list) expect(real(id), `bloco que não existe na 26.2: ${id}`);
for (const [name, kind] of Object.entries(D.PropKinds)) expect(real(kind.block), `objeto ${name} com bloco ${kind.block}`);
const covered = new Set();
for (const type of D.Types) {
	for (const key of ['floor', 'wall', 'ceil', 'base', 'path', 'bridge', 'stairs', 'pillar', 'accent']) for (const id of flat(type.theme[key])) expect(real(id), `${type.id}: ${key} usa ${id}`);
	for (const mob of [...flat(Object.values(type.mobs)), ...(type.boss ? [type.boss.mob] : [])]) expect(D.Mobs[mob], `${type.id}: mob ${mob}`);
	expect(!!type.boss === !!type.rarity, `${type.id}: só as masmorras da épica para cima têm chefe`);
	for (const attack of type.boss?.attacks ?? []) expect(D.BossAttacks[attack], `${type.id}: ataque ${attack}`);
	expect(D.Mechanics[type.mechanic.id], `${type.id}: mecânica ${type.mechanic.id}`);
	if (type.land) for (const id of flat(type.land.skin.map(Object.values))) expect(real(id), `${type.id}: chão usa ${id}`);
	for (const biome of type.biomes) covered.add(biome), expect(D.BiomeNames[biome], `${type.id}: bioma ${biome}`);
}
for (const biome of Object.keys(D.BiomeNames)) expect(covered.has(biome), `bioma sem masmorra: ${biome}`);
const menu = D.MenuGroups.flatMap(([, ids]) => ids);
for (const { id } of D.Types) expect(menu.filter((k) => k === id).length === 1, `${id}: fora do menu ou repetida nele`);
expect(new Set(D.Types.map((t) => t.mechanic.id)).size === D.Types.length, 'mecânica repetida');

const print = (d) => require('node:crypto').createHash('md5').update(new Uint8Array(d.world.block.buffer)).update(JSON.stringify([d.world.props, d.affixes])).digest('hex');
const same = new Set();
for (const type of D.Types) {
	const options = { type: type.id, rarity: type.rarity ?? 'incomum', seed: 'igual' };
	const [a, b, c] = [D.generate(options), D.generate(options), D.generate({ ...options, seed: 'outra' })].map(print);
	expect(a === b, `${type.id}: a mesma semente deu masmorras diferentes`);
	expect(a !== c, `${type.id}: sementes diferentes deram a mesma masmorra`);
	same.add(a);
}

const bosses = D.Types.filter((type) => type.boss);
const waiting = bosses.filter((type) => !D.Mobs[type.boss.mob].own);
console.log(`${D.Types.length} tipos · ${new Set(D.Types.map((t) => t.form)).size} formas · ${covered.size} biomas · ${Object.keys(D.Mechanics).length} mecânicas`);
console.log(`${D.Types.length - bosses.length} sem chefe · ${bosses.length - waiting.length} com chefe próprio · ${waiting.length} com chefe provisório`);
console.log(problems.length ? problems.join('\n') : 'Tudo certo');
process.exitCode = problems.length ? 1 : 0;
