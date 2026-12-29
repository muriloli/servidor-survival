/** Confere os portais: blocos que existem, altura crescente, caminho a pé até a entrada e construção sempre igual. */
const D = require('./carregar.cjs');
for (const file of ['palette', 'portal-kit', 'giants', 'portals']) require(`../js/${file}.js`);
const B = D.Blocks;
let failures = 0;
const tops = {};
const check = (ok, text) => ok || (failures++, console.log('FALHOU', text));

const stand = (world, x, y, z) => world.solid(x, y - 1, z) && !world.solid(x, y, z) && !world.solid(x, y + 1, z) && world.get(x, y, z) !== 'lava';

function reaches(p) {
	const { world, kind, rifts: [rift] } = p;
	const queue = [[0, p.height(0, kind.start), kind.start]];
	const seen = new Set([queue[0].join()]);
	for (let head = 0; head < queue.length; head++) {
		const [x, y, z] = queue[head];
		if (z <= rift.at[2] && Math.abs(x) < rift.size[0] / 2) return head;
		for (const [dx, dz] of D.DIRS) for (const dy of [1, 0, -1, -2]) {
			const next = [x + dx, y + dy, z + dz];
			if (seen.has(next.join()) || !stand(world, ...next) || (dy > 0 && world.solid(x, y + 2, z))) continue;
			seen.add(next.join());
			queue.push(next);
			break;
		}
	}
	return 0;
}

for (const { id, rarity } of D.Portals) {
	const p = D.buildPortal(id), again = D.buildPortal(id);
	const volumes = [p.world, ...p.parts];
	const print = (q) => [q.world, ...q.parts].map((v) => D.hash(v.block.join())).join();
	check(print(p) === print(again), `${id}: duas construções diferentes`);
	const unknown = new Set(volumes.flatMap((v) => [...new Set(v.block)].map(B.id)).filter((name) => !['air', 'void'].includes(name) && !D.Palette[name]));
	check(!unknown.size, `${id}: blocos desconhecidos ${[...unknown]}`);
	let top = 0, count = 0;
	for (const v of volumes) for (let i = 0; i < v.block.length; i++) {
		if (v.block[i] < 2 || /leaves|oak_log/.test(B.id(v.block[i]))) continue;
		const y = Math.floor(i / v.layer) + v.o[1] + 1;
		if (y > 1) top = Math.max(top, y), count++;
	}
	(tops[rarity] ??= []).push(top);
	check(reaches(p), `${id}: não dá para chegar andando`);
	check(p.parts.every((v) => v.block.some((b) => b > 1)), `${id}: peça móvel vazia`);
	const pose = (awake) => p.parts.map((v) => D.PortalKit.posed(v.joint.pose, { awake, time: 0, look: () => 0, pitch: () => 0 }).map((n) => n.toFixed(3)).join()).join();
	check(pose(0) !== pose(1), `${id}: não reage ao jogador`);
	console.log(`${id.padEnd(9)} ${String(top).padStart(3)} de altura · ${count} blocos · ${p.parts.length} peças móveis`);
}
const heights = D.Rarities.map((r) => tops[r.id]);
heights.slice(1).forEach((list, k) => check(Math.min(...list) > Math.max(...heights[k]), `${D.Rarities[k + 1].id}: não é mais alto que o da raridade anterior`));
console.log(failures ? `${failures} falhas` : 'Tudo certo');
process.exitCode = failures ? 1 : 0;
