(function () {
	const D = globalThis.Dungeon;

	const SIZE_BUDGET = { S: 11, M: 17, L: 25, B: 30 };
	const ROLE_LIST = { corpo: 'melee', distancia: 'ranged', enxame: 'swarm', bruto: 'brute', especial: 'special' };

	/** Quantos pontos de mobs a sala inteira vale. */
	D.roomBudget = function (g, room) {
		const { rarity, players, level, week } = g.dungeon;
		const depth = room.depth / Math.max(1, g.plan.rooms[g.plan.boss].depth);
		const plenty = g.has('tesouro') ? 1.3 : 1;
		return SIZE_BUDGET[room.size] * rarity.budget * (0.8 + depth * 0.5) * D.scaling(level, players, week).count * g.modifiers.count * plenty;
	};

	const MIX = {
		cerco: { corpo: 5, distancia: 2, enxame: 2, especial: 1 },
		emboscada: { corpo: 4, enxame: 4, especial: 1 },
		falange: { bruto: 3, distancia: 5, corpo: 2 },
		enxame: { enxame: 9, corpo: 1 },
		gotejo: { corpo: 4, distancia: 2, enxame: 2, especial: 1 },
		comitiva: { corpo: 4, distancia: 3 },
	};

	/** Monta uma onda: gasta os pontos conforme a formação, com limite para os papéis perigosos. */
	D.composeWave = function (g, room, budget, formation, index) {
		const { rng } = g;
		const pool = g.dungeon.type.mobs;
		const mix = Object.entries(MIX[formation.id]);
		const list = [];
		const counts = {};
		let left = budget;
		const limit = { especial: 1 + Math.floor(index / 2), bruto: room.size === 'S' ? 1 : 2, distancia: 3 + g.dungeon.players };
		for (let tries = 0; tries < 60 && left > 0; tries++) {
			const role = rng.weighted(mix);
			if ((counts[role] ?? 0) >= (limit[role] ?? 99)) continue;
			const id = rng.pick(pool[ROLE_LIST[role]]);
			const mob = D.Mobs[id];
			if (mob.cost > left * 1.6 && tries < 40) continue;
			if (mob.height > room.h - 1 || (mob.width > 2.5 && room.size === 'S')) continue;
			counts[role] = (counts[role] ?? 0) + 1;
			left -= mob.cost;
			list.push({ id, formation: formation.id });
		}
		if (!list.length) list.push({ id: pool.melee[0], formation: formation.id });
		const chance = g.dungeon.rarity.elites * g.modifiers.elites * (g.has('elites') ? 1.8 : 1);
		if (formation.id === 'comitiva' || rng.chance(chance)) {
			const best = list.reduce((a, b) => (D.Mobs[b.id].cost > D.Mobs[a.id].cost ? b : a));
			best.traits = rng.shuffle(D.EliteTraits).slice(0, g.dungeon.rarity.phases > 2 ? 2 : 1).map((t) => t.id);
		}
		return list;
	};

	/** Nunca repete a formação anterior e respeita o que a sala permite. */
	D.pickFormation = function (g, room) {
		const options = D.Formations.filter((f) => f.id !== g.lastFormation && !(f.id === 'comitiva' && !g.dungeon.rarity.affixes) && !(f.id === 'falange' && room.size === 'S'));
		const formation = g.rng.weighted(options.map((f) => [f, f.weight]));
		g.lastFormation = formation.id;
		return formation;
	};

	/** Lugares de surgimento: longe do jogador, no chão, e às costas dele quando é emboscada. */
	D.spawnSpot = function (g, room, formation, mob) {
		const { world, player, rng } = g;
		let best = null;
		const tries = 26;
		for (let k = 0; k < tries; k++) {
			const dx = rng.int(-room.rx + 1, room.rx - 1), dz = rng.int(-room.rz + 1, room.rz - 1);
			if (!D.insideRoom(room, dx, dz)) continue;
			const x = room.x + dx, z = room.z + dz;
			let y = null;
			for (let h = 0; h <= 3; h++) if (g.canStand(x, room.y + h, z) && (!world.walkable || world.walkable[world.at(x, room.y + h, z)])) { y = room.y + h; break; }
			if (y === null) continue;
			const px = x + 0.5 - player.x, pz = z + 0.5 - player.z;
			const distance = Math.hypot(px, pz);
			if (distance < 4) continue;
			let score = -Math.abs(distance - Math.min(8, room.rx)) + rng.range(0, 3);
			const front = (px * Math.sin(player.yaw) + pz * Math.cos(player.yaw)) / distance;
			if (formation === 'emboscada' && rng.chance(0.75)) score -= front * 6;
			if (formation === 'falange') score += (mob.role === 'distancia' ? distance : -distance) * 0.6;
			if (mob.role === 'distancia' && room.perch && rng.chance(0.4)) return [room.perch.x + 0.5, room.perch.y, room.perch.z + 0.5];
			if (!best || score > best[0]) best = [score, x + 0.5, y, z + 0.5];
		}
		if (best) return best.slice(1);
		return [room.x + 0.5, room.y, room.z + 0.5];
	};
})();
