/** Gera as terras gigantes e confere tamanho, portões, buracos sem saída e tempo. Uso: node testes/vastas.cjs [sementes] [tipo] */
const D = require('./carregar.cjs');
const seeds = Number(process.argv[2] ?? 2), only = process.argv[3];
let failures = 0;

for (const type of D.Types.filter((t) => t.land && (!only || t.id === only))) for (let s = 0; s < seeds; s++) {
	const start = performance.now();
	const d = D.generate({ type, rarity: type.rarity, seed: `vasta${s}` });
	const ms = performance.now() - start;
	if (d.failed) {
		failures++;
		console.log('FALHOU', type.id, s, d.reasons.slice(0, 12).join(' | '));
		continue;
	}
	const { world, plan } = d;
	const traps = D.vastTraps(world).length;
	if (traps) failures++, console.log('BURACO SEM SAÍDA', type.id, s, traps);
	console.log(`${type.id.padEnd(10)} ${world.nx}x${world.nz}x${world.ny} · ${plan.rooms.length} lugares · ${world.packs.length} bandos · ${Math.round(world.walkable.reduce((a, b) => a + b, 0) / 1000)} mil blocos para andar · ${(ms / 1000).toFixed(1)} s · tentativa ${d.attempts}${d.reasons.length ? ` · ${d.reasons.slice(0, 4).join(' | ')}` : ''}`);
}
console.log(failures ? `${failures} falhas` : 'Tudo certo');
process.exitCode = failures ? 1 : 0;
