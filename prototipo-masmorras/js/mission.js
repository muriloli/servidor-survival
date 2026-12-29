(function () {
	const D = globalThis.Dungeon;

	/** Grafo de salas usado para trancar portas sem nunca criar um beco impossível. */
	class Graph {
		constructor(plan) {
			this.count = plan.rooms.length;
			this.links = plan.links;
		}

		/** Salas alcançáveis e a distância até elas, passando só pelas ligações permitidas. */
		reach(start, allowed) {
			const distance = new Array(this.count).fill(-1);
			const parent = new Array(this.count).fill(-1);
			distance[start] = 0;
			const queue = [start];
			while (queue.length) {
				const node = queue.shift();
				for (const link of this.links) {
					const other = link.a === node ? link.b : link.b === node ? link.a : -1;
					if (other < 0 || distance[other] >= 0 || !allowed(link, node)) continue;
					distance[other] = distance[node] + 1;
					parent[other] = link.index;
					queue.push(other);
				}
			}
			return { distance, parent };
		}
	}

	const CHALLENGES = ['horda', 'sobreviver', 'totens', 'defesa', 'fenda', 'ritual', 'almas', 'armadilhas'];
	const PUZZLES = ['sequencia', 'tochas', 'blocos'];

	D.buildMission = function (plan, type, rarity, rng) {
		const graph = new Graph(plan);
		const { rooms, links, entrance, boss } = plan;
		const rarityIndex = D.Rarities.indexOf(rarity);
		for (const link of links) link.lock = link.secret ? 'secret' : null;
		const open = (link) => link.lock !== 'secret' && link.lock !== 'shortcut';
		const depth = graph.reach(entrance, open).distance;

		const bossLinks = links.filter((l) => l.a === boss || l.b === boss);
		for (const link of bossLinks) link.lock = 'boss';

		// Atalhos: portas que só abrem pelo lado mais fundo e encurtam a volta.
		const shortcuts = links.filter((l) => !l.lock && !l.portal && Math.abs(depth[l.a] - depth[l.b]) >= 2).sort((p, q) => Math.abs(depth[q.a] - depth[q.b]) - Math.abs(depth[p.a] - depth[p.b]));
		let shortcutCount = 0;
		for (const link of shortcuts) {
			if (shortcutCount >= 1 + Math.floor(rarityIndex / 2)) break;
			link.lock = 'shortcut';
			const reach = graph.reach(entrance, open).distance;
			if (reach.some((d, i) => d < 0 && !rooms[i].secret)) {
				link.lock = null;
				continue;
			}
			link.openFrom = depth[link.a] > depth[link.b] ? link.a : link.b;
			shortcutCount++;
		}

		// Portas com chave: só onde não há outro caminho em volta.
		const base = graph.reach(entrance, open);
		const candidates = [];
		for (const link of links) {
			if (link.lock || link.portal) continue;
			const without = graph.reach(entrance, (l) => open(l) && l !== link && l.lock !== 'boss').distance;
			const far = rooms.map((_, i) => i).filter((i) => without[i] < 0 && base.distance[i] >= 0 && i !== boss && !rooms[i].secret);
			const near = without.filter((d) => d >= 0).length;
			if (far.length && near >= 3) candidates.push({ link, far, depth: Math.min(base.distance[link.a], base.distance[link.b]) });
		}
		const wanted = [1, 1, 2, 2, 3, 4][rarityIndex];
		const locks = [];
		for (const [candidate] of rng.shuffle(candidates).map((c) => [c, c.far.length + rng.range(-1.4, 1.4)]).sort((p, q) => q[1] - p[1])) {
			if (locks.length >= wanted) break;
			const nested = locks.some((l) => Math.abs(l.far.length - candidate.far.length) < 2 && l.far.some((i) => candidate.far.includes(i)));
			if (!nested) locks.push(candidate);
		}
		locks.sort((p, q) => p.depth - q.depth);

		const holders = new Map();
		const isLeaf = (i) => links.filter((l) => (l.a === i || l.b === i) && !l.secret).length === 1;
		const placed = [];
		for (const lock of locks) lock.link.lock = 'key';
		for (const lock of locks) {
			const opened = new Set(placed.map((p) => p.link));
			const reach = graph.reach(entrance, (l) => open(l) && l.lock !== 'boss' && (l.lock !== 'key' || opened.has(l))).distance;
			const options = rooms.map((_, i) => i).filter((i) => reach[i] > 0 && !holders.has(i));
			if (!options.length) {
				lock.link.lock = null;
				continue;
			}
			const score = (i) => reach[i] + (isLeaf(i) ? 2.5 : 0) + rng.range(0, 1.5);
			const scored = options.map((i) => [score(i), i]).sort((p, q) => q[0] - p[0]);
			const key = D.Keys[placed.length % D.Keys.length];
			lock.link.key = key;
			holders.set(scored[0][1], { key });
			placed.push(lock);
		}

		// Porta final: uma chave na dificuldade menor, vários selos nas outras.
		const inPlay = rooms.map((_, i) => i).filter((i) => i !== entrance && i !== boss && !rooms[i].secret);
		const seals = [];
		const sealCount = Math.min(rarity.seals, inPlay.length - holders.size - 1);
		const chosen = [];
		for (let s = 0; s < Math.max(1, sealCount); s++) {
			let best = null;
			for (const i of inPlay) {
				if (holders.has(i) || chosen.includes(i)) continue;
				const spread = chosen.length ? Math.min(...chosen.map((c) => graph.reach(c, open).distance[i])) : 0;
				const value = base.distance[i] + spread * 1.6 + (isLeaf(i) ? 2 : 0) + rng.range(0, 1.5);
				if (!best || value > best[0]) best = [value, i];
			}
			if (!best) break;
			chosen.push(best[1]);
			if (sealCount > 0) seals.push(best[1]);
			else holders.set(best[1], { bossKey: true });
		}
		for (const link of bossLinks) link.seals = seals.length;

		// Tipos de sala, do começo para o fim, alternando esforço e descanso.
		rooms.forEach((room, i) => {
			room.kind = null;
			room.depth = base.distance[i] < 0 ? 0 : base.distance[i];
			room.reward = null;
		});
		rooms[entrance].kind = 'entrada';
		rooms[boss].kind = 'final';
		rooms[boss].depth = Math.max(...rooms.map((r) => r.depth)) + 1;
		rooms.forEach((room) => {
			if (room.secret) room.kind = 'segredo';
		});
		for (const i of seals) {
			rooms[i].kind = 'selo';
			rooms[i].reward = 'seal';
		}

		const neighbours = (i) => links.filter((l) => l.a === i || l.b === i).map((l) => (l.a === i ? l.b : l.a));
		const free = () => inPlay.filter((i) => !rooms[i].kind);
		const bossDoor = bossLinks[0].a === boss ? bossLinks[0].b : bossLinks[0].a;
		const plain = (i) => !rooms[i].kind && !holders.has(i);
		if (plain(bossDoor)) rooms[bossDoor].kind = 'fonte';
		const n = inPlay.length;
		const middle = () => free().filter(plain).sort((a, b) => Math.abs(rooms[a].depth - rooms[boss].depth * 0.5) - Math.abs(rooms[b].depth - rooms[boss].depth * 0.5));
		if (n >= 11) {
			const spot = free().filter((i) => rooms[i].size !== 'S').sort((a, b) => Math.abs(rooms[a].depth - rooms[boss].depth * 0.6) - Math.abs(rooms[b].depth - rooms[boss].depth * 0.6))[0];
			if (spot !== undefined) rooms[spot].kind = 'elite';
		}
		for (const lock of placed) {
			const leaf = lock.far.filter((i) => plain(i) && isLeaf(i))[0];
			if (leaf !== undefined && rng.chance(0.8)) rooms[leaf].kind = 'tesouro';
		}
		if (n >= 9 && middle().length > 3) rooms[middle()[0]].kind = 'mercador';
		if (n >= 8 && free().length > 3) {
			const early = free().filter(plain).sort((a, b) => rooms[a].depth - rooms[b].depth)[Math.min(1, free().filter(plain).length - 1)];
			if (early !== undefined) rooms[early].kind = 'altar';
		}
		if (n >= 16 && middle().length) rooms[middle()[Math.floor(middle().length / 2)]].kind = 'fonte';
		if (![...rooms].some((r) => r.kind === 'tesouro')) {
			const leaf = free().filter((i) => plain(i) && isLeaf(i))[0];
			if (leaf !== undefined && free().length > 3) rooms[leaf].kind = 'tesouro';
		}

		let puzzles = Math.max(1, Math.round(n / 7));
		const order = free().sort((a, b) => rooms[a].depth - rooms[b].depth);
		const used = {};
		for (const i of order) {
			const near = neighbours(i).map((j) => rooms[j].kind).filter(Boolean);
			const heat = Math.max(0, ...near.map((k) => D.RoomKinds[k].heat));
			const options = [];
			for (const kind of [...CHALLENGES, 'elite', ...PUZZLES]) {
				const rule = D.RoomKinds[kind];
				const puzzle = PUZZLES.includes(kind);
				if (puzzle && (puzzles <= 0 || rooms[i].depth < 2)) continue;
				if (kind === 'elite' && (rarityIndex === 0 || rooms[i].depth < 2)) continue;
				if (rooms[i].depth <= 1 && kind !== 'horda') continue;
				if (near.includes(kind) && kind !== 'horda') continue;
				let weight = rule.weight / (1 + (used[kind] ?? 0) * 1.4);
				if (heat >= 3 && rule.heat >= 3) weight *= 0.25;
				if (heat >= 3 && puzzle) weight *= 3;
				if (type.rooms?.[kind]) weight *= type.rooms[kind];
				options.push([kind, weight]);
			}
			const kind = rng.weighted(options);
			rooms[i].kind = kind;
			used[kind] = (used[kind] ?? 0) + 1;
			if (PUZZLES.includes(kind)) puzzles--;
		}

		for (const [i, held] of holders) {
			rooms[i].holds = held;
			rooms[i].reward = held.bossKey ? 'bossKey' : 'key';
			if (['tesouro', 'fonte', 'mercador', 'altar'].includes(rooms[i].kind)) rooms[i].kind = 'horda';
		}

		const rewarded = inPlay.filter((i) => !rooms[i].reward && D.RoomKinds[rooms[i].kind].heat >= 0 && rooms[i].kind !== 'tesouro').sort((a, b) => rooms[a].depth - rooms[b].depth);
		const cycle = rng.shuffle(['blessing', 'coins', 'potion', 'blessing', 'loot']);
		rewarded.forEach((i, k) => {
			rooms[i].reward = rooms[i].kind === 'elite' ? (k % 2 ? 'loot' : 'blessing') : k === 0 ? 'blessing' : cycle[k % cycle.length];
		});

		plan.mission = { seals, bossDoor, locks: placed.map((p) => p.link), shortcuts: links.filter((l) => l.lock === 'shortcut') };
		return plan.mission;
	};

	/** Joga a missão no papel: entra, pega o que alcança, abre o que pode e repete até a última sala. */
	D.solveMission = function (plan) {
		const { rooms, links, entrance, boss } = plan;
		const visited = new Set([entrance]);
		const keys = new Set();
		let bossKey = false;
		let seals = 0;
		const trail = [entrance];
		const collect = (i) => {
			const held = rooms[i].holds;
			if (held?.key) keys.add(held.key.id);
			if (held?.bossKey) bossKey = true;
			if (rooms[i].kind === 'selo') seals++;
		};
		let moved = true;
		while (moved) {
			moved = false;
			for (const link of links) {
				if (visited.has(link.a) === visited.has(link.b)) continue;
				const from = visited.has(link.a) ? link.a : link.b;
				const to = from === link.a ? link.b : link.a;
				if (link.lock === 'secret') continue;
				if (link.lock === 'key' && !keys.has(link.key.id)) continue;
				if (link.lock === 'shortcut' && link.openFrom !== from) continue;
				if (link.lock === 'boss' && !(link.seals ? seals >= link.seals : bossKey)) continue;
				visited.add(to);
				trail.push(to);
				collect(to);
				moved = true;
			}
		}
		const missing = rooms.map((_, i) => i).filter((i) => !visited.has(i) && !rooms[i].secret);
		return { ok: visited.has(boss) && !missing.length, trail, missing };
	};
})();
