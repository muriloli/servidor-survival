/** Um jogador automático termina cada tipo de masmorra. Uso: node testes/partidas.cjs [raridade] [deus|normal] [sementes] [primeira] */
const { fork } = require('node:child_process');
const os = require('node:os');

const clock = (s) => `${Math.floor(s / 60)}:${String(Math.floor(s % 60)).padStart(2, '0')}`;

if (process.send) {
	const D = require('./carregar.cjs');
	const [, , part, parts, rarity, mode, seeds, first] = process.argv;
	const only = process.env.TIPOS?.split(',');
	D.Types.filter((type) => D.raritiesOf(type).some((r) => r.id === rarity) && (!only || only.includes(type.id))).forEach((type, t) => {
		if (t % Number(parts) !== Number(part)) return;
		for (let s = Number(first); s < Number(first) + Number(seeds); s++) {
			const row = { id: type.id, seed: s };
			const started = performance.now();
			try {
				const dungeon = D.generate({ type, rarity, seed: `partida${s}` });
				const g = new D.Game(dungeon);
				const bot = new D.Bot(g, { skill: mode === 'deus' ? 0 : 0.55 });
				if (mode === 'deus') g.god = true, g.player.melee = 3, g.player.ranged = 3;
				let last = 0, mark = '';
				while (!g.over && g.tick < 20 * 60 * (mode === 'deus' ? 40 : (type.minutes ?? D.Rarities.find((r) => r.id === rarity).minutes) + 6)) {
					g.step(bot.think());
					g.events.length = 0;
					const now = `${g.rooms.filter((r) => r.state === 'done').length}/${g.kills}/${g.keys.size}/${g.seals}/${g.links.filter((l) => l.open).length}/${g.room.id}/${g.room.boss?.hp}`;
					if (now !== mark) mark = now, last = g.tick;
					if (g.tick - last > 20 * (type.land ? 300 : 150)) break;
				}
				const r = g.room;
				const where = {};
				for (const d of g.deathLog ?? []) where[d] = (where[d] ?? 0) + 1;
				Object.assign(row, { where, won: !!g.over?.won, time: g.time, limit: g.limit, deaths: g.deaths, kills: g.kills, ms: performance.now() - started, ticks: g.tick, done: g.rooms.filter((x) => x.state === 'done').length, total: g.rooms.filter((x) => !x.secret).length });
				if (!row.won) row.why = `quedas ${JSON.stringify(where)} sala ${r.id} ${r.kind} ${r.state} ${JSON.stringify(r.hud ?? '')} mobs ${g.mobs.map((m) => `${m.id}@${[m.x, m.y, m.z].map((v) => v.toFixed(1))}${m.immune ? '!' : ''}`).slice(0, 4)} jogador ${[g.player.x, g.player.y, g.player.z].map((v) => v.toFixed(1))} base ${r.x},${r.y},${r.z} meta ${bot.goal?.name} fila ${r.queue?.length}`;
			} catch (error) {
				row.why = error.stack.split('\n').slice(0, 4).join(' ').replace(/C:\\.*?\\js\\/g, '');
			}
			process.send(row);
		}
	});
	process.disconnect();
} else {
	const [, , rarity = 'comum', mode = 'deus', seeds = '1', first = '0'] = process.argv;
	const parts = Math.max(2, Math.min(Number(process.env.PARTES ?? 10), os.cpus().length - 2));
	const rows = [];
	let left = parts;
	for (let p = 0; p < parts; p++) {
		const child = fork(__filename, [p, parts, rarity, mode, seeds, first]);
		child.on('message', (row) => rows.push(row));
		child.on('exit', () => {
			if (--left) return;
			rows.sort((a, b) => a.id.localeCompare(b.id));
			const shown = new Set();
			for (const r of rows) if (!r.why || r.won || !shown.has(r.why) && shown.add(r.why)) console.log(r.why && !r.won ? `FALHOU ${r.id} #${r.seed} ${r.done}/${r.total} ${r.why}` : `ok ${r.id.padEnd(12)} ${clock(r.time)} de ${clock(r.limit)}  quedas ${r.deaths}  mobs ${r.kills}  ${Math.round(r.ms)} ms  ${Object.entries(r.where).map(([k, v]) => `${v}x ${k}`).join(', ')}`);
			const won = rows.filter((r) => r.won);
			const average = (key) => won.reduce((sum, r) => sum + r[key], 0) / (won.length || 1);
			console.log(`\n${won.length} de ${rows.length} terminadas · média ${clock(average('time'))} · quedas ${average('deaths').toFixed(1)} · mobs ${Math.round(average('kills'))}`);
			process.exit(won.length === rows.length ? 0 : 1);
		});
	}
}
