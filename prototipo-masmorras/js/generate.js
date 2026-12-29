(function () {
	const D = globalThis.Dungeon;
	const B = D.Blocks;

	/** Dá para ficar de pé aqui? Dois blocos livres sobre um piso firme. */
	D.canStand = (world, x, y, z) => B.solid(world.get(x, y - 1, z)) && !B.solid(world.get(x, y, z)) && world.get(x, y, z) !== 0 && !B.solid(world.get(x, y + 1, z));

	/** Anda pela masmorra inteira com todas as portas abertas, subindo no máximo um bloco por passo. */
	D.walk = function (world, dry = world.plan.wild) {
		const lava = dry ? B.get('lava') : -1;
		const seen = new Uint8Array(world.block.length);
		const entry = world.plan.rooms[world.plan.entrance];
		const queue = [];
		const blocked = new Set(world.props.filter((p) => p.solid).map((p) => world.at(p.x, p.y, p.z)));
		const push = (x, y, z) => {
			const i = world.at(x, y, z);
			if (seen[i] || blocked.has(i) || world.block[i] === lava || !D.canStand(world, x, y, z)) return false;
			seen[i] = 1;
			queue.push([x, y, z]);
			return true;
		};
		search: for (let r = 0; r < entry.rx; r++) for (let z = -r; z <= r; z++) for (let x = -r; x <= r; x++) if (push(entry.x + x, entry.y, entry.z + z)) break search;
		const portals = world.props.filter((p) => p.type === 'passagem');
		for (let head = 0; head < queue.length; head++) {
			const [x, y, z] = queue[head];
			for (const [dx, dz] of D.DIRS) {
				for (const dy of [0, 1, -1]) {
					if (dy === 1 && B.solid(world.get(x, y + 2, z))) continue;
					if (dy === -1 && B.solid(world.get(x + dx, y + 1, z + dz))) continue;
					push(x + dx, y + dy, z + dz);
				}
			}
			for (const p of portals) {
				if (p.pair === undefined || Math.abs(p.x - x) > 1 || Math.abs(p.z - z) > 1 || Math.abs(p.y - y) > 1) continue;
				const target = world.props[p.pair];
				push(target.x, target.y, target.z);
			}
		}
		return seen;
	};

	function check(world) {
		const seen = D.walk(world);
		const { plan } = world;
		for (const room of plan.rooms) {
			if (room.wild) continue;
			let total = 0, reached = 0;
			world.eachColumn(room, 0, (dx, dz) => {
				for (let y = 0; y <= 2; y++) {
					if (!D.canStand(world, room.x + dx, room.y + y, room.z + dz)) continue;
					total++;
					if (seen[world.at(room.x + dx, room.y + y, room.z + dz)]) reached++;
					break;
				}
			});
			if (!total || reached / total < 0.8) return `sala ${room.id} (${room.kind}) alcançada ${reached}/${total}`;
		}
		for (const link of plan.links) {
			if (!link.path) continue;
			for (const [x, y, z] of link.path) if (!seen[world.at(x, y, z)]) return `corredor ${link.index} interrompido em ${x},${y},${z}`;
		}
		for (const prop of world.props) {
			const kind = D.PropKinds[prop.type];
			if (!kind.use && !kind.hp) continue;
			let near = false;
			for (let dy = -6; dy <= 1 && !near; dy++) for (const [dx, dz] of [[0, 0], ...D.DIRS]) near ||= !!seen[world.at(prop.x + dx, prop.y + dy, prop.z + dz)];
			if (!near) return `${kind.name} fora de alcance na sala ${prop.room}`;
		}
		world.walkable = seen;
		return null;
	}

	D.checkWorld = check;

	/** Espalha luz de blocos e do céu, como no jogo: perde um a cada bloco. */
	D.bakeLight = function (world) {
		const { block, layer, nx, ny } = world;
		const lamp = new Uint8Array(block.length), sky = new Uint8Array(block.length);
		const steps = [1, -1, nx, -nx, layer, -layer];
		const spread = (field, seeds) => {
			let level = 15;
			const buckets = Array.from({ length: 16 }, () => []);
			for (const i of seeds) buckets[field[i]].push(i);
			for (; level > 1; level--) {
				for (const i of buckets[level]) {
					if (field[i] !== level) continue;
					for (const step of steps) {
						const j = i + step;
						if (j < 0 || j >= block.length || !block[j] || B.opaque(block[j]) || field[j] >= level - 1) continue;
						field[j] = level - 1;
						buckets[level - 1].push(j);
					}
				}
			}
		};
		const lamps = [];
		for (let i = 0; i < block.length; i++) {
			const light = B.list[block[i]].light;
			if (light) lamp[i] = light, lamps.push(i);
		}
		for (const [i, light] of world.lamps ?? []) if (lamp[i] < light) lamp[i] = light, lamps.push(i);
		spread(lamp, lamps);
		if (world.sky !== 'closed') {
			const seeds = [], floor = new Int16Array(layer);
			for (let c = 0; c < layer; c++) {
				let y = ny - 1;
				for (; y >= 0; y--) {
					const i = c + y * layer;
					if (B.opaque(block[i])) break;
					if (block[i]) sky[i] = 15;
				}
				floor[c] = y + 1;
			}
			// Só espalha a partir de onde alguma coluna vizinha está coberta.
			for (let c = 0; c < layer; c++) {
				const top = Math.max(...[c - 1, c + 1, c - nx, c + nx].map((n) => floor[n] ?? 0));
				for (let y = floor[c]; y < top; y++) if (sky[c + y * layer]) seeds.push(c + y * layer);
			}
			spread(sky, seeds);
		}
		world.lamp = lamp;
		world.skylight = sky;
	};

	D.rollRarity = function (rng) {
		return rng.weighted(D.Rarities.map((r) => [r, r.chance]));
	};

	/** Salas ligadas por corredores, sem espaço aberto entre elas. */
	function buildRooms(type, rarity, rng, count, attempt) {
		const plan = D.buildPlan(type, count, rarity.bossRadius, rng.fork('forma'), 1 + Math.max(0, attempt - 3) * 0.05);
		const { world, failed } = D.carveWorld(plan, type, rng.fork('mundo'));
		if (failed) return { reason: `rota ${plan.rooms[failed.a].tag}>${plan.rooms[failed.b].tag}` };
		if (plan.deadEnds) world.addDeadEnds(plan.deadEnds, rng.fork('becos'));
		for (let k = 0; k < rarity.secrets; k++) world.addSecret(rng.fork(`segredo${k}`));
		const mission = D.buildMission(plan, type, rarity, rng.fork('missao'));
		const solution = D.solveMission(plan);
		if (!solution.ok) return { reason: `missão sem solução: salas ${solution.missing}` };
		world.props = [];
		world.traps = [];
		if (type.mechanic.id === 'crumble') world.digPit(plan.rooms[plan.boss]);
		world.buildShell();
		D.dressWorld(world, rng.fork('enfeite'));
		const problem = check(world);
		return problem ? { reason: problem } : { plan, world, mission, solution };
	}

	/** Uma masmorra inteira a partir de tipo, raridade e semente. A mesma semente dá sempre a mesma masmorra. */
	D.generate = function (options) {
		const type = typeof options.type === 'string' ? D.typeById(options.type) : options.type;
		const rarity = typeof options.rarity === 'string' ? D.Rarities.find((r) => r.id === options.rarity) : options.rarity;
		const seed = String(options.seed);
		const root = new D.Random(`${type.id}/${rarity.id}/${seed}`);
		const count = root.int(...rarity.rooms);
		const level = D.clamp(options.level ?? Math.round((rarity.levels[0] + rarity.levels[1]) / 2), 1, D.maxLevel);
		const reasons = [];
		for (let attempt = 0; attempt < 30; attempt++) {
			const rng = root.fork(`tentativa${attempt}`);
			const made = type.land ? D.buildVast(type, rarity, rng) : buildRooms(type, rarity, rng, count, attempt);
			if (made.reason) {
				reasons.push(made.reason);
				continue;
			}
			const { plan, world, mission, solution } = made;
			world.freeHelpers();
			D.bakeLight(world);
			const affixes = root.fork('afixos').shuffle(D.Affixes.filter((a) => type.boss || !a.boss)).slice(0, rarity.affixes);
			return { type, rarity, level, players: options.players ?? 1, week: options.week ?? 1, seed, plan, world, mission, solution, affixes, attempts: attempt + 1, reasons };
		}
		return { failed: true, type, rarity, seed, reasons };
	};
})();
