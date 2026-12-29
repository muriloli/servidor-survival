/** Gera todos os tipos em todas as raridades dele. Uso: node testes/geracao.cjs [sementes por combinação] */
const { fork } = require('node:child_process');
const os = require('node:os');

if (process.send) {
	const D = require('./carregar.cjs');
	const [, , part, parts, seeds] = process.argv.map(Number);
	const rows = [];
	D.Types.forEach((type, t) => {
		if (t % parts !== part) return;
		const row = { id: type.id, made: 0, failed: 0, attempts: 0, worst: 0, slowest: 0, reasons: {} };
		for (const rarity of D.raritiesOf(type)) for (let s = 0; s < seeds; s++) {
			const start = performance.now();
			let result;
			try {
				result = D.generate({ type, rarity, seed: `teste${s}` });
			} catch (error) {
				result = { failed: true, reasons: [error.stack.split('\n').slice(0, 3).join(' ')] };
			}
			row.slowest = Math.max(row.slowest, performance.now() - start);
			result.failed ? row.failed++ : row.made++;
			row.attempts += result.attempts ?? 0;
			row.worst = Math.max(row.worst, result.attempts ?? 99);
			for (const reason of result.reasons) {
				const short = reason.replace(/\d+/g, '#').slice(0, 260);
				row.reasons[short] = (row.reasons[short] ?? 0) + 1;
			}
		}
		rows.push(row);
	});
	process.send(rows);
	process.disconnect();
} else {
	const seeds = Number(process.argv[2] ?? 2);
	const parts = Math.max(2, Math.min(8, os.cpus().length - 2));
	const all = [];
	let left = parts;
	for (let p = 0; p < parts; p++) {
		const child = fork(__filename, [p, parts, seeds]);
		child.on('message', (rows) => all.push(...rows));
		child.on('exit', () => {
			if (--left) return;
			const made = all.reduce((sum, r) => sum + r.made, 0), failed = all.reduce((sum, r) => sum + r.failed, 0);
			for (const r of all.sort((a, b) => b.failed - a.failed || b.attempts - a.attempts)) {
				const top = Object.entries(r.reasons).sort((a, b) => b[1] - a[1]).slice(0, 3).map(([k, v]) => `${v}x ${k}`).join(' | ');
				console.log(`${r.id.padEnd(13)} ok ${String(r.made).padStart(3)}  falhas ${r.failed}  média ${(r.attempts / Math.max(1, r.made)).toFixed(1)} tentativas (pior ${r.worst})  máx ${Math.round(r.slowest)} ms  ${top}`);
			}
			console.log(`\n${made} masmorras geradas, ${failed} falhas`);
			process.exit(failed ? 1 : 0);
		});
	}
}
