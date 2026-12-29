(function () {
	const D = globalThis.Dungeon;
	const B = D.Blocks;

	/** Objetos com que se interage. `use` abre pelo botão de usar; `hp` quebra com golpes. */
	D.PropKinds = {
		portal: { name: 'Portal de saída', block: 'crying_obsidian', use: 'Sair da masmorra' },
		bau: { name: 'Baú', block: 'chest', solid: true, use: 'Abrir o baú' },
		pedestal: { name: 'Pedestal da chave', block: 'lodestone', solid: true, use: 'Pegar a chave' },
		totem: { name: 'Gerador', block: 'trial_spawner', solid: true, hp: 60 },
		nucleo: { name: 'Núcleo', block: 'beacon', solid: true },
		calice: { name: 'Cálice', block: 'cauldron', solid: true, use: 'Entregar as almas' },
		alavanca: { name: 'Alavanca', block: 'lever', use: 'Puxar a alavanca' },
		sino: { name: 'Sino', block: 'bell', solid: true, use: 'Tocar o sino' },
		braseiro: { name: 'Braseiro', block: 'campfire', solid: true, use: 'Acender' },
		bloco: { name: 'Bloco de empurrar', block: 'chiseled_stone_bricks', solid: true, use: 'Empurrar' },
		placa: { name: 'Placa', block: 'heavy_weighted_pressure_plate' },
		fonte: { name: 'Fonte', block: 'water_cauldron', solid: true, use: 'Beber da fonte' },
		banca: { name: 'Banca', block: 'barrel', solid: true, use: 'Comprar' },
		altar: { name: 'Altar', block: 'enchanting_table', solid: true, use: 'Ouvir o altar' },
		selo: { name: 'Selo', block: 'respawn_anchor', solid: true, use: 'Ativar o selo' },
		fenda: { name: 'Fenda', block: 'sculk_shrieker' },

		lanterna: { name: 'Lanterna das almas', block: 'soul_lantern', solid: true, hp: 12, post: true },
		seiva: { name: 'Seiva elástica', block: 'slime_block', floor: true },
		fogueira: { name: 'Fogueira', block: 'campfire', solid: true, use: 'Atiçar a fogueira' },
		coracao: { name: 'Coração rangente', block: 'creaking_heart', solid: true, hp: 24 },
		caldeirao: { name: 'Caldeirão', block: 'cauldron', solid: true, use: 'Beber do caldeirão' },
		alarme: { name: 'Sino de alarme', block: 'bell', solid: true, use: 'Tocar o sino' },
		esporo: { name: 'Bolsão de esporos', block: 'shroomlight', solid: true, hp: 6 },
		bolhas: { name: 'Coluna de bolhas', block: 'magma_block', floor: true },
		comporta: { name: 'Alavanca da comporta', block: 'lever', use: 'Abrir a comporta' },
		nivel: { name: 'Alavanca do nível', block: 'lever', use: 'Mudar o nível da água' },
		folha: { name: 'Folha grande', block: 'big_dripleaf', floor: true },
		geiser: { name: 'Gêiser', block: 'potent_sulfur', floor: true },
		ouro: { name: 'Pilha de ouro', block: 'gold_block', solid: true, use: 'Pegar o ouro' },
		cristal: { name: 'Cristal', block: 'amethyst_block', hp: 5, height: 5 },
		relogio: { name: 'Alavanca do tempo', block: 'lever', use: 'Parar o tempo' },
		trilho: { name: 'Trilho', block: 'rail', floor: true },
		passagem: { name: 'Portal espelhado', block: 'crying_obsidian', use: 'Atravessar' },
	};

	/** O que cada mecânica coloca nas salas de luta. */
	const MECHANIC_PROPS = {
		rise: [['lanterna', 1]], sap: [['seiva', 3]], honey: [['fogueira', 1]], gaze: [['coracao', 1]], cold: [['fogueira', 2]], brew: [['caldeirao', 1]], alarm: [['alarme', 1]],
		spores: [['esporo', 3]], breath: [['bolhas', 3]], sluice: [['comporta', 1]], waterLevel: [['nivel', 1]], dripleaf: [['folha', 4]], geyser: [['geiser', 5]], noise: [['alarme', 1]],
		greed: [['ouro', 2]], crystals: [['cristal', 1]], clock: [['relogio', 1]], pursuit: [['fogueira', 1]], tide: [['nivel', 1]],
	};
	const FIGHTS = new Set(['horda', 'elite', 'minichefe', 'sobreviver', 'totens', 'defesa', 'fenda', 'ritual', 'almas', 'selo', 'final', 'chefe']);
	D.isFight = (room) => FIGHTS.has(room.kind);

	function add(world, s, type, spot, extra = {}) {
		const kind = D.PropKinds[type];
		spot ??= s.columns.filter(([dx, dz]) => s.taken[s.index(dx, dz)] !== 1 && s.air(dx, 0, dz)).sort((a, b) => Math.hypot(...a) - Math.hypot(...b))[0];
		const prop = { id: world.props.length, type, room: s.room.id, x: s.room.x + spot[0], y: s.room.y + (kind.height ?? 0), z: s.room.z + spot[1], hp: kind.hp ?? 0, maxHp: kind.hp ?? 0, solid: !!kind.solid, ...extra };
		world.props.push(prop);
		s.take(spot[0], spot[1]);
		if (kind.floor) for (let z = -1; z <= 1; z++) for (let x = -1; x <= 1; x++) s.take(spot[0] + x, spot[1] + z, 2);
		return prop;
	}

	/** O ponto mais longe da porta de chegada, para quem entra ter de atravessar a sala. */
	function farSpot(world, s, margin = 1) {
		const doors = s.room.links.map((li) => world.plan.links[li]).filter((l) => l.path);
		const first = doors.sort((p, q) => other(p) - other(q))[0];
		function other(l) {
			return world.plan.rooms[l.a === s.room.id ? l.b : l.a].depth ?? 0;
		}
		if (!first) return s.find(margin);
		const end = first.a === s.room.id ? first.path[0] : first.path.at(-1);
		const fx = end[0] - s.room.x, fz = end[2] - s.room.z;
		let best = null;
		for (const [dx, dz] of s.columns) {
			if (!s.free(dx, dz, margin)) continue;
			const distance = Math.hypot(dx - fx, dz - fz);
			if (!best || distance > best[0]) best = [distance, dx, dz];
		}
		return best && [best[1], best[2]];
	}

	function around(s, count, radius, margin = 0) {
		const spots = [];
		const apart = (spot, gap) => spots.every((o) => Math.hypot(o[0] - spot[0], o[1] - spot[1]) >= gap);
		const nearest = (spot) => Math.min(...spots.map((o) => Math.hypot(o[0] - spot[0], o[1] - spot[1])));
		const turn = s.rng.range(0, 6);
		for (let k = 0; k < count; k++) {
			const angle = turn + (k / count) * Math.PI * 2;
			let spot = null;
			for (let r = radius; r > 0.2 && !spot; r -= 0.1) {
				const dx = Math.round(Math.cos(angle) * r * s.room.rx), dz = Math.round(Math.sin(angle) * r * s.room.rz);
				if (s.free(dx, dz, margin) && apart([dx, dz], 3)) spot = [dx, dz];
			}
			spot ??= s.columns.filter((c) => s.free(c[0], c[1], margin)).sort((a, b) => nearest(b) - nearest(a))[0];
			if (spot) spots.push(spot);
			if (spot) s.take(spot[0], spot[1]);
		}
		return spots;
	}

	const place = {
		entrada(world, s) {
			const spot = farSpot(world, s, 1) ?? s.find(0);
			add(world, s, 'portal', spot);
		},
		totens(world, s) {
			const count = { S: 2, M: 3, L: 4 }[s.room.size] ?? 3;
			for (const spot of around(s, count, 0.6)) add(world, s, 'totem', spot);
		},
		defesa(world, s) {
			add(world, s, 'nucleo', s.free(0, 0) ? [0, 0] : s.find(1, 'middle') ?? s.find(0), { hp: 100, maxHp: 100 });
		},
		almas(world, s) {
			add(world, s, 'calice', s.free(0, 0) ? [0, 0] : s.find(1, 'middle') ?? s.find(0));
		},
		fenda(world, s) {
			add(world, s, 'fenda', [0, 0]);
		},
		armadilhas(world, s) {
			const spot = farSpot(world, s, 0) ?? s.find(0);
			add(world, s, 'alavanca', spot);
			const along = s.room.rx >= s.room.rz;
			const length = along ? s.room.rx : s.room.rz;
			let k = 0;
			for (let p = -length + 2; p <= length - 2; p += 3, k++) {
				const cells = s.columns.filter(([dx, dz]) => { const q = along ? dx : dz; return q === p || q === p + 1; }).filter(([dx, dz]) => Math.abs(dx - spot[0]) + Math.abs(dz - spot[1]) > 1);
				world.traps.push({ room: s.room.id, kind: k % 3 === 2 ? 'chama' : 'espinhos', cells: cells.map(([dx, dz]) => [s.room.x + dx, s.room.y, s.room.z + dz]), period: 64, phase: (k * 21) % 64 });
			}
		},
		sequencia(world, s) {
			const count = 4;
			around(s, count, 0.55).forEach((spot, k) => add(world, s, 'sino', spot, { order: k }));
		},
		tochas(world, s) {
			const count = { S: 4, M: 5, L: 6 }[s.room.size] ?? 5;
			for (const spot of around(s, count, 0.7)) add(world, s, 'braseiro', spot, { lit: 0 });
		},
		blocos(world, s) {
			const count = s.room.size === 'S' ? 1 : 2;
			for (let k = 0, tries = 0; k < count && tries < 300; tries++) {
				const [dx, dz] = s.rng.pick(s.columns);
				const dir = s.rng.int(0, 3);
				const length = s.rng.int(3, 5);
				const [ix, iz] = D.DIRS[dir];
				let free = true;
				for (let j = -1; j <= length && free; j++) free = s.free(dx + ix * j, dz + iz * j, 0) && s.air(dx + ix * j, 0, dz + iz * j);
				if (!free) continue;
				add(world, s, 'bloco', [dx, dz], { home: [s.room.x + dx, s.room.z + dz], solution: [dir, length] });
				add(world, s, 'placa', [dx + ix * length, dz + iz * length]);
				for (let j = -1; j <= length; j++) s.take(dx + ix * j, dz + iz * j);
				k++;
			}
			if (!world.props.some((p) => p.room === s.room.id && p.type === 'bloco')) {
				s.room.kind = 'tochas';
				place.tochas(world, s);
				return;
			}
			const spot = s.find(0, 'edge') ?? s.find(0);
			if (spot) add(world, s, 'alavanca', spot, { reset: true });
		},
		tesouro(world, s) {
			add(world, s, 'bau', farSpot(world, s, 1) ?? s.find(0), { loot: 'tesouro', mimic: s.rng.chance(0.18) });
		},
		segredo(world, s) {
			add(world, s, 'bau', [0, 0], { loot: 'segredo' });
		},
		fonte(world, s) {
			add(world, s, 'fonte', s.free(0, 0) ? [0, 0] : s.find(1) ?? s.find(0), { uses: 1 });
		},
		mercador(world, s) {
			const spots = [[-3, 0], [0, 0], [3, 0]].map((p) => (s.free(...p) ? p : s.find(1) ?? s.find(0)));
			spots.forEach((spot, k) => add(world, s, 'banca', spot, { slot: k }));
		},
		altar(world, s) {
			add(world, s, 'altar', s.free(0, 0) ? [0, 0] : s.find(1) ?? s.find(0));
		},
		selo(world, s) {
			add(world, s, 'selo', farSpot(world, s, 1) ?? s.find(0));
		},
	};

	/** Pedra larga e alta o bastante para esconder uma pessoa do Olho. */
	function monolith(s, angle, far) {
		const { theme } = s.world, cx = Math.round(Math.sin(angle) * far), cz = Math.round(Math.cos(angle) * far);
		if (!s.free(cx, cz, 2)) return;
		const height = s.rng.int(8, 11);
		for (let dz = -1; dz <= 1; dz++) for (let dx = -1; dx <= 1; dx++) {
			const top = height - (dx && dz ? s.rng.int(1, 3) : 0);
			for (let y = 0; y < top; y++) s.put(cx + dx, y, cz + dz, y === 0 ? theme.accent : s.world.pickMaterial(theme.wall, cx + dx, y, cz + dz));
			s.take(cx + dx, cz + dz);
		}
	}

	D.placeProps = function (world, s) {
		const { room, rng } = s;
		if (D.RoomKinds[room.kind].last) for (let z = -3; z <= 3; z++) for (let x = -3; x <= 3; x++) s.take(x, z, 2);
		place[room.kind]?.(world, s);
		for (const li of room.links) {
			const link = world.plan.links[li];
			if (!link.portal) continue;
			const spot = s.find(1) ?? s.find(0);
			const pair = world.props.find((p) => p.link === li);
			const prop = add(world, s, 'passagem', spot, { link: li });
			if (pair) pair.pair = prop.id, prop.pair = pair.id;
		}
		if (!D.isFight(room)) return;
		const { mechanic } = world.type;
		const extra = D.RoomKinds[room.kind].last ? 2 : room.size === 'S' ? 0 : 0.5;
		for (const [type, count] of MECHANIC_PROPS[mechanic.id] ?? []) {
			for (let k = 0; k < Math.round(count * (1 + extra * (count > 1 ? 0.6 : 0.5))); k++) {
				const spot = s.find(1, D.PropKinds[type].floor ? 'any' : 'edge') ?? s.find(0);
				if (spot) add(world, s, type, spot);
			}
		}
		if (mechanic.id === 'watched' && D.RoomKinds[room.kind].last) for (let k = 0; k < 7; k++) monolith(s, k / 7 * Math.PI * 2 + rng.range(-0.2, 0.2), k % 2 ? 15 : 10);
		if (room.pit) for (const [dx, dz] of s.columns) if (s.loose(dx, dz) && rng.chance(0.4)) s.put(dx, -5, dz, 'pointed_dripstone');
		if (mechanic.id === 'carts') {
			const along = rng.chance(0.5);
			const cells = [];
			const reach = along ? room.rx : room.rz;
			const offset = rng.int(-2, 2);
			for (let p = -reach; p <= reach; p++) {
				const spot = along ? [p, offset] : [offset, p];
				if (!D.insideRoom(room, ...spot)) continue;
				cells.push([room.x + spot[0], room.y, room.z + spot[1]]);
				if (!s.taken[s.index(...spot)]) s.put(spot[0], 0, spot[1], 'rail', along ? 0 : 1);
				s.take(...spot);
			}
			room.track = { cells, along };
		}
		if (mechanic.id === 'livingWalls') {
			room.hedges = [];
			for (let k = 0; k < 2; k++) {
				const along = k === 0;
				const cells = [];
				const at = rng.int(-2, 2);
				const reach = Math.floor((along ? room.rx : room.rz) * 0.75);
				for (let p = -reach; p <= reach; p++) {
					const spot = along ? [p, at] : [at, p];
					if (Math.abs(p) > 1 && D.insideRoom(room, ...spot) && !s.taken[s.index(...spot)]) {
						cells.push([room.x + spot[0], room.y, room.z + spot[1]]);
						s.take(...spot, 2);
					}
				}
				room.hedges.push({ cells, up: false });
			}
		}
	};
})();
