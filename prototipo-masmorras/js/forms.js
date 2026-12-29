(function () {
	const D = globalThis.Dungeon;
	const TAU = Math.PI * 2;

	/** Reúne salas e ligações enquanto a forma é montada. Coordenadas livres: o mundo as normaliza depois. */
	class Plan {
		constructor(rng, bossRadius) {
			this.rng = rng;
			this.bossRadius = bossRadius;
			this.rooms = [];
			this.links = [];
			this.voids = [];
			this.entrance = 0;
			this.boss = 0;
		}

		room(x, y, z, size, options = {}) {
			const r = this.rng;
			const [min, max] = { S: [5, 6], M: [7, 8], L: [9, 10], B: [this.bossRadius, this.bossRadius] }[size];
			const rx = options.rx ?? r.int(min, max);
			const rz = options.rz ?? (options.shape && options.shape !== 'rect' ? rx : r.int(min, max));
			this.rooms.push({
				x: Math.round(x), y: Math.round(y), z: Math.round(z), rx, rz, size,
				h: options.h ?? { S: 5, M: 6, L: 8, B: 11 }[size],
				shape: options.shape ?? 'rect',
				ceiling: options.ceiling ?? 'flat',
				tag: options.tag ?? '',
			});
			return this.rooms.length - 1;
		}

		link(a, b, options = {}) {
			if (a === b || a < 0 || b < 0 || this.links.some((l) => (l.a === a && l.b === b) || (l.a === b && l.b === a))) return;
			this.links.push({ a, b, required: true, ...options });
		}

		loop(a, b, options = {}) {
			this.link(a, b, { required: false, ...options });
		}

		distance(a, b) {
			const p = this.rooms[a], q = this.rooms[b];
			return Math.hypot(p.x - q.x, (p.y - q.y) * 1.5, p.z - q.z);
		}

		/** Liga todas as salas com o menor caminho possível e acrescenta voltas curtas. */
		connectNearest(loops, maxDistance = 60) {
			const count = this.rooms.length;
			const joined = new Set([0]);
			while (joined.size < count) {
				let best = null;
				for (const a of joined) {
					for (let b = 0; b < count; b++) {
						if (joined.has(b)) continue;
						const distance = this.distance(a, b);
						if (!best || distance < best[2]) best = [a, b, distance];
					}
				}
				this.link(best[0], best[1]);
				joined.add(best[1]);
			}

			const extra = [];
			for (let a = 0; a < count; a++) {
				for (let b = a + 1; b < count; b++) {
					const distance = this.distance(a, b);
					if (distance < maxDistance) extra.push([a, b, distance]);
				}
			}
			extra.sort((p, q) => p[2] - q[2]);
			let added = 0;
			for (const [a, b] of extra) {
				if (added >= loops) break;
				if (this.links.some((l) => (l.a === a && l.b === b) || (l.a === b && l.b === a))) continue;
				this.loop(a, b);
				added++;
			}
		}

		farthestFrom(start) {
			const seen = new Map([[start, 0]]);
			const queue = [start];
			while (queue.length) {
				const node = queue.shift();
				for (const l of this.links) {
					const other = l.a === node ? l.b : l.b === node ? l.a : -1;
					if (other >= 0 && !seen.has(other)) {
						seen.set(other, seen.get(node) + 1);
						queue.push(other);
					}
				}
			}
			let best = start;
			for (const [node, distance] of seen) {
				if (distance > seen.get(best)) best = node;
			}
			return best;
		}
	}

	const polar = (angle, radius) => [Math.cos(angle) * radius, Math.sin(angle) * radius];
	const forms = D.Forms = {};

	/** Malha irregular de câmaras com um segundo andar enterrado. */
	forms.catacumba = {
		name: 'Catacumba', build(plan, n, p) {
			const r = plan.rng, step = 23;
			const upper = Math.max(5, Math.ceil(n * 0.62));
			const lower = Math.max(1, n - upper - 1);
			const layer = (count, y, startX, startZ) => {
				const cells = new Map([['0,0', plan.room(startX, y, startZ, 'M')]]);
				const order = [[0, 0]];
				while (cells.size < count) {
					const [cx, cz] = r.pick(order.slice(-5));
					const [dx, dz] = r.pick(D.DIRS);
					const key = `${cx + dx},${cz + dz}`;
					if (cells.has(key) || Math.abs(cx + dx) > 3 || Math.abs(cz + dz) > 3) {
						if (r.chance(0.2)) order.push(r.pick(order));
						continue;
					}
					const id = plan.room(startX + (cx + dx) * step, y, startZ + (cz + dz) * step, r.chance(0.55) ? 'S' : 'M', { shape: r.chance(0.25) ? 'oct' : 'rect' });
					plan.link(cells.get(`${cx},${cz}`), id);
					cells.set(key, id);
					order.push([cx + dx, cz + dz]);
				}
				for (const [key, id] of cells) {
					const [x, z] = key.split(',').map(Number);
					for (const [dx, dz] of [[1, 0], [0, 1]]) {
						const other = cells.get(`${x + dx},${z + dz}`);
						if (other !== undefined && r.chance(p.loops ?? 0.45)) plan.loop(id, other);
					}
				}
				return [cells, order];
			};

			layer(upper, 0, 0, 0);
			const top = plan.farthestFrom(0);
			const a = plan.rooms[top];
			const first = plan.rooms.length;
			const angle = Math.atan2(a.z, a.x || 1);
			layer(lower, -14, a.x + Math.round(Math.cos(angle) * 24), a.z + Math.round(Math.sin(angle) * 24));
			plan.link(top, first);
			let far = first;
			for (let i = first; i < plan.rooms.length; i++) if (plan.distance(first, i) > plan.distance(first, far)) far = i;
			const f = plan.rooms[far];
			const out = Math.atan2(f.z - a.z, f.x - a.x || 1);
			plan.boss = plan.room(f.x + Math.cos(out) * 34, -20, f.z + Math.sin(out) * 34, 'B', { shape: 'oct', ceiling: 'dome' });
			plan.link(far, plan.boss);
		},
	};

	/** Um tronco central com galhos: sobe-se por dentro e cada galho leva a uma copa. */
	forms.tronco = {
		name: 'Tronco e galhos', build(plan, n) {
			const r = plan.rng;
			const levels = Math.max(3, Math.round((n - 1) / 3.2));
			let left = n - 1 - levels;
			let previous = -1;
			let angle = r.range(0, TAU);
			const previousBranches = [];
			for (let i = 0; i < levels; i++) {
				const y = i * 15;
				const trunk = plan.room(0, y, 0, 'M', { shape: 'circle', rx: 10 - Math.min(2, Math.floor(i / 2)), tag: 'tronco' });
				if (previous >= 0) plan.link(previous, trunk);
				previous = trunk;
				const share = Math.round(left / (levels - i));
				for (let b = 0; b < share; b++) {
					angle += TAU * 0.381966;
					const [x, z] = polar(angle, r.range(31, 36));
					const branch = plan.room(x, y + r.int(1, 5), z, r.chance(0.5) ? 'S' : 'M', { shape: 'organic', tag: 'copa' });
					plan.link(trunk, branch);
					const below = previousBranches.find((id) => plan.distance(id, branch) < 34);
					if (below !== undefined && r.chance(0.6)) plan.loop(below, branch);
					previousBranches.push(branch);
				}
				left -= share;
			}
			plan.boss = plan.room(0, levels * 15 + 3, 0, 'B', { shape: 'organic', ceiling: 'dome', tag: 'copa' });
			plan.link(previous, plan.boss);
		},
	};

	/** Clareiras separadas por corredores que serpenteiam e enganam. */
	forms.labirinto = {
		name: 'Labirinto', winding: 7, deadEnds: 9, build(plan, n, p) {
			const r = plan.rng, step = p.step ?? 30;
			const side = Math.ceil(Math.sqrt(n));
			const cells = [];
			for (let i = 0; i < side * side; i++) cells.push([i % side, Math.floor(i / side)]);
			const drop = new Set(r.shuffle(cells.map((_, i) => i).filter((i) => i > 0 && i < side * side - 1)).slice(0, side * side - n));
			const ids = new Map();
			cells.forEach(([cx, cz], i) => {
				if (drop.has(i)) return;
				const boss = i === side * side - 1;
				const push = boss ? 8 : 0;
				ids.set(`${cx},${cz}`, plan.room(cx * step + r.int(-3, 3) + push, 0, cz * step + r.int(-3, 3) + push, boss ? 'B' : r.chance(0.6) ? 'S' : 'M', { shape: p.shape ?? r.pick(['rect', 'circle', 'oct']), h: 6 }));
				if (boss) plan.boss = plan.rooms.length - 1;
			});
			plan.connectNearest(Math.round(n * 0.35), step * 1.35);
		},
	};

	/** Favos hexagonais encostados uns nos outros. */
	forms.colmeia = {
		name: 'Favos', build(plan, n) {
			const r = plan.rng, size = 21;
			const at = (q, s) => [size * (q + s / 2), size * 0.8660254 * s];
			const ids = new Map();
			const boss = plan.room(0, -3, 0, 'B', { shape: 'hex', ceiling: 'dome' });
			plan.boss = boss;
			const ring = [];
			for (let radius = 2; ring.length < n + 6 && radius < 7; radius++) {
				for (let q = -radius; q <= radius; q++) {
					for (let s = -radius; s <= radius; s++) {
						if (Math.max(Math.abs(q), Math.abs(s), Math.abs(q + s)) === radius) ring.push([q, s]);
					}
				}
			}
			const start = r.pick(ring.filter(([q, s]) => Math.max(Math.abs(q), Math.abs(s), Math.abs(q + s)) === 2));
			const open = [start];
			while (ids.size < n - 1 && open.length) {
				const [q, s] = open.splice(r.int(0, open.length - 1), 1)[0];
				const key = `${q},${s}`;
				if (ids.has(key)) continue;
				const [x, z] = at(q, s);
				ids.set(key, plan.room(x, r.int(0, 1), z, 'S', { shape: 'hex', rx: 7, ceiling: 'dome' }));
				for (const [dq, ds] of [[1, 0], [0, 1], [-1, 1], [-1, 0], [0, -1], [1, -1]]) {
					if (ring.some(([a, b]) => a === q + dq && b === s + ds)) open.push([q + dq, s + ds]);
				}
			}
			const joined = new Set();
			for (const [key, id] of ids) {
				const [q, s] = key.split(',').map(Number);
				for (const [dq, ds] of [[1, 0], [0, 1], [-1, 1], [-1, 0], [0, -1], [1, -1]]) {
					const other = ids.get(`${q + dq},${s + ds}`);
					if (other === undefined || other > id) continue;
					if (!joined.has(id)) {
						plan.link(other, id);
						joined.add(id);
					} else if (r.chance(0.35)) {
						plan.loop(other, id);
					}
				}
			}
			plan.entrance = 1;
			let door = 1;
			const depth = plan.farthestFrom(1);
			for (let i = 1; i < plan.rooms.length; i++) if (plan.distance(boss, i) * 2 + plan.distance(depth, i) < plan.distance(boss, door) * 2 + plan.distance(depth, door)) door = i;
			plan.link(door, boss);
		},
	};

	/** Casarão: salão comprido no meio, quartos dos dois lados e outro andar por cima. */
	forms.mansao = {
		name: 'Casarão', build(plan, n) {
			const r = plan.rng;
			const floors = n > 12 ? 2 : 1;
			const perFloor = Math.ceil((n - 1 - floors) / floors);
			let previousHall = -1;
			let made = 0;
			for (let f = 0; f < floors; f++) {
				const pairs = Math.ceil(perFloor / 2);
				const length = pairs * 19;
				const y = f * 13;
				const hall = plan.room(length / 2, y, f * 6, 'L', { rx: Math.round(length / 2) + 2, rz: 5, h: 8, tag: 'salao' });
				if (previousHall >= 0) {
					plan.link(plan.stairRoom, hall);
				} else {
					plan.entrance = hall;
				}
				previousHall = hall;
				const rows = [[], []];
				for (let i = 0; i < perFloor && made < n - 1 - floors; i++, made++) {
					const side = i % 2;
					const x = 10 + Math.floor(i / 2) * 19 + r.int(-1, 1);
					const id = plan.room(x, y, f * 6 + (side ? 22 : -22), r.chance(0.6) ? 'S' : 'M', { rx: r.int(5, 6), rz: r.int(5, 7) });
					if (rows[side].length === 0 || r.chance(0.75)) plan.link(hall, id);
					else plan.link(rows[side][rows[side].length - 1], id);
					if (rows[side].length && r.chance(0.35)) plan.loop(rows[side][rows[side].length - 1], id);
					rows[side].push(id);
				}
				plan.stairRoom = rows[1].at(-1) ?? hall;
				plan.lastX = length;
			}
			const y = (floors - 1) * 13;
			plan.boss = plan.room(plan.lastX + plan.bossRadius + 14, y, (floors - 1) * 6, 'B', { tag: 'baile' });
			plan.link(previousHall, plan.boss);
		},
	};

	/** Anéis de jardins em volta de um centro fechado. */
	forms.jardim = {
		name: 'Anéis de jardim', winding: 4, deadEnds: 5, build(plan, n) {
			const r = plan.rng;
			const inner = Math.max(4, Math.round((n - 1) * 0.36));
			const outer = n - 1 - inner;
			const rings = [];
			let radius = 36;
			for (const count of [inner, outer]) {
				const phase = r.range(0, TAU);
				radius = Math.max(radius, count * 24 / TAU);
				rings.push([...Array(count).keys()].map((i) => {
					const [x, z] = polar(phase + (i / count) * TAU, radius + r.range(-3, 3));
					return plan.room(x, 0, z, r.chance(0.5) ? 'S' : 'M', { shape: r.pick(['circle', 'organic']), h: 7 });
				}));
				radius += 30;
			}
			for (const ring of rings) {
				const gap = r.int(0, ring.length - 1);
				ring.forEach((id, i) => (i === gap ? plan.loop : plan.link).call(plan, id, ring[(i + 1) % ring.length]));
			}
			for (const id of r.shuffle(rings[1]).slice(0, 2)) {
				const near = rings[0].slice().sort((a, b) => plan.distance(a, id) - plan.distance(b, id))[0];
				plan.link(near, id);
			}
			plan.entrance = r.pick(rings[1]);
			plan.boss = plan.room(0, 0, 0, 'B', { shape: 'circle' });
			const door = rings[0].slice().sort((a, b) => plan.distance(b, plan.entrance) - plan.distance(a, plan.entrance))[0];
			plan.link(door, plan.boss);
		},
	};

	/** Escadaria de terraços em zigue-zague até o topo. */
	forms.terracos = {
		name: 'Terraços', build(plan, n) {
			const r = plan.rng;
			const main = Math.ceil((n - 1) * 0.62);
			let previous = -1;
			const steps = [];
			for (let i = 0; i < main; i++) {
				const side = i % 2 ? 1 : -1;
				const id = plan.room(side * 13 + r.int(-2, 2), i * 6, i * 21, i % 3 === 2 ? 'L' : 'M', { h: 8, rx: r.int(8, 11), tag: 'terraco' });
				if (previous >= 0) plan.link(previous, id);
				previous = id;
				steps.push(id);
			}
			const shrines = [];
			for (let i = 0; i < n - 1 - main; i++) {
				const base = steps[Math.min(steps.length - 1, 1 + Math.floor((i + 0.5) * (steps.length - 1) / Math.max(1, n - 1 - main)))];
				const b = plan.rooms[base];
				const side = Math.sign(b.x) || 1;
				const id = plan.room(b.x + side * 26, b.y + r.int(-2, 3), b.z + r.int(-2, 2), 'S', { shape: 'oct', h: 7, tag: 'santuario' });
				plan.link(base, id);
				const mate = shrines.find((s) => plan.distance(s, id) < 52 && Math.sign(plan.rooms[s].x) === side);
				if (mate !== undefined) plan.loop(mate, id);
				shrines.push(id);
			}
			plan.boss = plan.room(0, main * 6 + 4, main * 21 + 16, 'B', { h: 12, tag: 'topo' });
			plan.link(previous, plan.boss);
		},
	};

	/** Câmaras naturais espalhadas em profundidade, ligadas às vizinhas. */
	forms.caverna = {
		name: 'Caverna', winding: 2, build(plan, n, p) {
			const r = plan.rng;
			const spread = 21 * Math.sqrt(n) * 0.62;
			const depth = p.depth ?? 12;
			let guard = 0;
			while (plan.rooms.length < n - 1 && guard++ < 4000) {
				const [x, z] = polar(r.range(0, TAU), Math.sqrt(r.next()) * (spread + guard * 0.02));
				const y = -Math.round(r.next() * depth);
				if (plan.rooms.every((o) => Math.hypot(o.x - x, o.z - z) > 23 + Math.min(6, Math.abs(o.y - y) * 0.3))) {
					plan.room(x, y, z, r.weighted([['S', 4], ['M', 5], ['L', 2]]), { shape: 'organic', ceiling: 'dome', h: r.int(6, 9) });
				}
			}
			plan.connectNearest(Math.round(n * 0.3), 44);
			let west = 0;
			plan.rooms.forEach((room, i) => {
				if (room.x < plan.rooms[west].x) west = i;
			});
			plan.entrance = west;
			const far = plan.farthestFrom(west);
			const f = plan.rooms[far];
			const angle = Math.atan2(f.z, f.x || 1);
			const [bx, bz] = polar(angle, Math.hypot(f.x, f.z) + 34);
			plan.boss = plan.room(bx, f.y - 5, bz, 'B', { shape: 'organic', ceiling: 'dome', h: 13 });
			plan.link(far, plan.boss);
		},
	};

	/** Um caminho só, longo e sinuoso, com poucos desvios. Feita para perseguição. */
	forms.serpente = {
		name: 'Serpente', build(plan, n) {
			const r = plan.rng;
			const main = Math.ceil((n - 1) * 0.75);
			const swing = r.range(24, 32);
			const phase = r.range(0, TAU);
			let previous = -1;
			const chain = [];
			let x = 0;
			for (let i = 0; i < main; i++) {
				const z = Math.sin(phase + i * 0.85) * swing;
				const id = plan.room(x, Math.round(Math.sin(i * 0.6) * 4), z, i % 2 ? 'S' : 'M', { shape: 'organic', ceiling: 'dome', h: 7 });
				if (previous >= 0) plan.link(previous, id);
				previous = id;
				chain.push(id);
				x += Math.max(15, Math.sqrt(Math.max(0, 27 ** 2 - (Math.sin(phase + (i + 1) * 0.85) * swing - z) ** 2)));
			}
			for (let i = 0; i < n - 1 - main; i++) {
				const base = chain[Math.min(chain.length - 2, 1 + Math.floor(i * (chain.length - 2) / Math.max(1, n - 1 - main)))];
				const b = plan.rooms[base];
				const id = plan.room(b.x, b.y - 3, b.z + (b.z >= 0 ? 25 : -25), 'S', { shape: 'organic', ceiling: 'dome' });
				plan.link(base, id);
			}
			plan.boss = plan.room(x + 14, 0, 0, 'B', { shape: 'organic', ceiling: 'dome' });
			plan.link(previous, plan.boss);
		},
	};

	/** Floco de neve: centro e seis braços ramificados. A última sala fica embaixo do centro. */
	forms.floco = {
		name: 'Floco de neve', build(plan, n) {
			const r = plan.rng;
			const arms = n >= 12 ? 6 : 4;
			const hub = plan.room(0, 0, 0, 'L', { shape: 'hex', rx: 10, ceiling: 'dome', h: 10, tag: 'centro' });
			const ends = Array(arms).fill(hub);
			const radius = Array(arms).fill(0);
			let left = n - 2;
			for (let step = 0; left > 0; step++) {
				const forking = step % 3 === 2 && left > arms;
				for (let a = 0; a < arms && left > 0; a++) {
					const angle = (a / arms) * TAU + Math.PI / 6;
					if (forking) {
						const tip = plan.rooms[ends[a]];
						const side = a % 2 ? 1 : -1;
						const [x, z] = polar(angle + side * Math.PI / 3, 24);
						plan.link(ends[a], plan.room(tip.x + x, tip.y, tip.z + z, 'S', { shape: 'hex', rx: 6 }));
					} else {
						radius[a] += step === 0 ? 27 : 24;
						const [x, z] = polar(angle, radius[a]);
						const id = plan.room(x, r.int(0, 1) * 2, z, step % 2 ? 'M' : 'S', { shape: 'hex', rx: step % 2 ? 7 : 6 });
						plan.link(ends[a], id);
						ends[a] = id;
					}
					left--;
				}
			}
			plan.entrance = r.pick(ends);
			const [x, z] = polar(Math.PI / 6 + Math.PI / arms, 30);
			plan.boss = plan.room(x, -20, z, 'B', { shape: 'hex', ceiling: 'dome' });
			plan.link(hub, plan.boss);
		},
	};

	/** Andares empilhados. Cada volta da escada passa por fora da torre. */
	forms.torre = {
		name: 'Torre', build(plan, n, p) {
			const r = plan.rng;
			const shape = p.shape ?? 'rect';
			const cellar = p.cellar ? Math.min(4, Math.floor(n / 4)) : 0;
			const floors = Math.max(3, Math.ceil((n - 1 - cellar) * (p.slim ? 0.72 : 0.55)));
			let sides = n - 1 - cellar - floors;
			let previous = -1;
			let angle = r.int(0, 3);
			const list = [];
			for (let i = 0; i < floors; i++) {
				const radius = p.taper ? Math.max(6, 11 - Math.floor(i * 5 / floors)) : p.slim ? 7 : 8;
				const id = plan.room(0, i * 12, 0, 'M', { shape, rx: radius, rz: radius, h: 7, tag: 'andar' });
				if (previous >= 0) plan.link(previous, id);
				previous = id;
				list.push(id);
				if (sides > 0 && i > 0 && r.next() < sides / (floors - i)) {
					angle = (angle + r.int(1, 3)) % 4;
					const [dx, dz] = D.DIRS[angle];
					const side = plan.room(dx * 27, i * 12 + 1, dz * 27, 'S', { shape: shape === 'rect' ? 'rect' : 'circle', tag: 'anexo' });
					plan.link(id, side);
					sides--;
				}
			}
			for (let i = 0; i < cellar; i++) {
				const [x, z] = polar(i * 1.9 + angle, 25 + i * 5);
				const id = plan.room(x, -13 - i * 3, z, i === cellar - 1 ? 'M' : 'S', { shape: 'organic', ceiling: 'dome', tag: 'gruta' });
				plan.link(i ? id - 1 : list[0], id);
			}
			if (cellar) plan.entrance = plan.rooms.length - 1;
			plan.boss = plan.room(0, floors * 12 + 2, 0, 'B', { shape, rx: Math.min(plan.bossRadius, 13), rz: Math.min(plan.bossRadius, 13), h: 11, tag: 'topo' });
			plan.link(previous, plan.boss);
		},
	};

	/** Casco com três conveses que encolhem para baixo e a cabine do capitão na popa. */
	forms.navio = {
		name: 'Navio', build(plan, n) {
			const r = plan.rng;
			const decks = [0.42, 0.34, 0.24].map((share) => Math.max(1, Math.round((n - 1) * share)));
			decks[0] += n - 1 - decks.reduce((a, b) => a + b, 0);
			const all = [];
			decks.forEach((count, deck) => {
				const row = [];
				for (let i = 0; i < count; i++) {
					const wide = deck === 1 && count > 4;
					const z = wide ? (i % 2 ? 11 : -11) : 0;
					const along = wide ? Math.floor(i / 2) * 21 + (i % 2) * 5 : i * 21;
					const offset = (decks[0] * 21 - (wide ? Math.ceil(count / 2) : count) * 21) / 2;
					row.push(plan.room(offset + along, -deck * 11, z, r.chance(0.5) ? 'M' : 'S', { rx: r.int(6, 7), rz: wide ? 6 : 8 - deck, h: 6, tag: `conves${deck}` }));
				}
				for (let i = 1; i < row.length; i++) plan.link(row[i - 1], row[i]);
				if (row.length > 3) plan.loop(row[0], row[2]);
				all.push(row);
			});
			plan.link(all[0].at(-1), all[1].at(-1));
			plan.link(all[1][0], all[2][0]);
			if (all[1].length > 2) plan.loop(all[0][0], all[1][1]);
			plan.entrance = all[0][0];
			const last = plan.rooms[all[2].at(-1)];
			plan.boss = plan.room(last.x + plan.bossRadius + 16, -26, 0, 'B', { rz: 11, tag: 'porao' });
			plan.link(all[2].at(-1), plan.boss);
		},
	};

	/** Camadas quadradas que encolhem. Para cima é templo, para baixo é tumba. */
	forms.piramide = {
		name: 'Pirâmide', build(plan, n, p) {
			const r = plan.rng, step = 24;
			const down = p.inverted ? -1 : 1;
			const sizes = n >= 27 ? [4, 3, 2] : n >= 16 ? [4, 2, 2] : n >= 12 ? [3, 2] : [3, 1];
			let left = n - 1;
			let below = null;
			sizes.forEach((size, level) => {
				const spots = [];
				for (let i = 0; i < size * size; i++) spots.push([i % size, Math.floor(i / size)]);
				const quota = level === sizes.length - 1 ? left : Math.min(left - (sizes.length - 1 - level), Math.round(size * size * 0.92));
				const chosen = r.shuffle(spots).slice(0, Math.min(quota, spots.length));
				const ids = chosen.map(([cx, cz]) => plan.room((cx - (size - 1) / 2) * step, down * level * 14, (cz - (size - 1) / 2) * step, r.chance(0.6) ? 'S' : 'M', { tag: `camada${level}` }));
				left -= ids.length;
				const joined = [ids[0]];
				for (const id of ids.slice(1).sort((a, b) => plan.distance(ids[0], a) - plan.distance(ids[0], b))) {
					const near = joined.slice().sort((a, b) => plan.distance(a, id) - plan.distance(b, id));
					plan.link(near[0], id);
					if (near[1] !== undefined && plan.distance(near[1], id) < step * 1.2 && r.chance(0.5)) plan.loop(near[1], id);
					joined.push(id);
				}
				if (below) {
					let best = null;
					for (const a of below) for (const b of ids) {
						const gap = Math.abs(plan.distance(a, b) - 27);
						if (!best || gap < best[2]) best = [a, b, gap];
					}
					plan.link(best[0], best[1]);
				} else {
					plan.entrance = ids.slice().sort((a, b) => plan.rooms[a].z - plan.rooms[b].z)[0];
				}
				below = ids;
			});
			const from = plan.farthestFrom(plan.entrance);
			const last = below.includes(from) ? from : below[0];
			plan.boss = plan.room(0, down * (sizes.length * 14 + 5), 0, 'B', { shape: 'rect', ceiling: 'pyramid', h: 12 });
			plan.link(last, plan.boss);
		},
	};

	/** Galerias retas e compridas que se cruzam em alturas diferentes. */
	forms.mina = {
		name: 'Galerias de mina', build(plan, n) {
			const r = plan.rng;
			const lines = Math.max(2, Math.round(Math.sqrt(n)) - 1);
			const per = Math.ceil((n - 1) / lines);
			const rows = [];
			let made = 0;
			for (let l = 0; l < lines; l++) {
				const row = [];
				for (let i = 0; i < per && made < n - 1; i++, made++) {
					const long = r.chance(0.4);
					row.push(plan.room(i * 34 + (l % 2) * 14, -l * 9, l * 27 + r.int(-3, 3), long ? 'M' : 'S', { rx: long ? 11 : 6, rz: long ? 5 : r.int(5, 7), h: 6 }));
				}
				for (let i = 1; i < row.length; i++) plan.link(row[i - 1], row[i]);
				if (l) {
					const a = r.int(0, Math.min(row.length, rows[l - 1].length) - 1);
					plan.link(rows[l - 1][a], row[a]);
					const b = (a + 2) % Math.min(row.length, rows[l - 1].length);
					if (b !== a) plan.loop(rows[l - 1][b], row[b]);
				}
				rows.push(row);
			}
			const last = plan.rooms[rows.at(-1).at(-1)];
			plan.boss = plan.room(last.x + 10, last.y - 12, last.z + plan.bossRadius + 24, 'B', { shape: 'organic', ceiling: 'dome', h: 13 });
			plan.link(rows.at(-1).at(-1), plan.boss);
		},
	};

	/** Desfiladeiro: vão profundo no meio, salas nas duas paredes e pontes cruzando. */
	forms.ravina = {
		name: 'Desfiladeiro', build(plan, n) {
			const r = plan.rng;
			const rows = Math.ceil((n - 1) / 2);
			const walls = [[], []];
			let y = 0;
			for (let i = 0; i < n - 1; i++) {
				const side = i % 2;
				const row = Math.floor(i / 2);
				if (!side) y = Math.round(Math.sin(row * 0.9 + r.next()) * 7);
				walls[side].push(plan.room(row * 25 + side * 9, y + (side ? r.int(-3, 3) : 0), side ? 25 : -25, r.chance(0.5) ? 'S' : 'M', { shape: 'organic', ceiling: 'dome', rx: r.int(6, 8) }));
			}
			plan.voids.push({ kind: 'box', x0: -14, x1: rows * 25 + 4, z0: -9, z1: 9, y0: -34, y1: 20, wavy: true });
			let side = 0;
			for (let row = 0; row < rows; row++) {
				if (walls[1][row] !== undefined) plan.link(walls[0][row], walls[1][row], { bridge: true });
				if (row + 1 < rows) {
					side = r.int(0, 1);
					if (walls[side][row + 1] === undefined) side = 0;
					plan.link(walls[side][row], walls[side][row + 1]);
					if (r.chance(0.3) && walls[1 - side][row + 1] !== undefined) plan.loop(walls[1 - side][row], walls[1 - side][row + 1]);
				}
			}
			plan.boss = plan.room(rows * 25 + plan.bossRadius + 14, 0, 0, 'B', { shape: 'organic', ceiling: 'dome', h: 14 });
			plan.link(walls[0].at(-1), plan.boss);
		},
	};

	/** Arena no centro e dois anéis de galerias em volta, ligados por portões. */
	forms.coliseu = {
		name: 'Coliseu', build(plan, n) {
			const r = plan.rng;
			plan.boss = plan.room(0, -5, 0, 'B', { shape: 'circle', h: 14, tag: 'arena' });
			const inner = Math.max(4, Math.round((n - 1) * 0.4));
			const outer = n - 1 - inner;
			const ring = (count, radius, y, size, phase) => [...Array(count).keys()].map((i) => {
				const [x, z] = polar(phase + (i / count) * TAU, radius);
				return plan.room(x * 1.18, y, z, size, { shape: 'oct', rx: size === 'S' ? 6 : 7 });
			});
			const r1 = Math.max(37, inner * 23 / TAU);
			const r2 = Math.max(r1 + 27, outer * 23 / TAU);
			const a = ring(inner, r1, 0, 'S', 0);
			const b = ring(outer, r2, 6, 'M', Math.PI / Math.max(3, outer));
			for (const list of [a, b]) list.forEach((id, i) => (i === 0 ? plan.loop : plan.link).call(plan, id, list[(i + 1) % list.length]));
			const gates = r.shuffle(b).slice(0, 2);
			for (const id of gates) plan.link(id, a.slice().sort((p, q) => plan.distance(p, id) - plan.distance(q, id))[0]);
			plan.entrance = b.slice().sort((p, q) => plan.distance(q, gates[0]) - plan.distance(p, gates[0]))[0];
			const door = a.slice().sort((p, q) => plan.distance(q, plan.entrance) - plan.distance(p, plan.entrance))[0];
			plan.link(door, plan.boss);
		},
	};

	/** Esqueleto gigante: coluna de vértebras, costelas dos lados e o crânio no fim. */
	forms.ossada = {
		name: 'Ossada', build(plan, n) {
			const r = plan.rng;
			const spine = Math.max(4, Math.ceil((n - 1) * 0.45));
			const curve = r.range(-0.1, 0.1);
			let angle = 0, x = 0, z = 0, left = n - 1 - spine;
			const chain = [];
			const ribs = [[], []];
			for (let i = 0; i < spine; i++) {
				const bulge = Math.sin((i + 0.5) / spine * Math.PI);
				const id = plan.room(x, Math.round(bulge * 5), z, 'M', { shape: 'oct', rx: 7, h: 7, tag: 'vertebra' });
				if (i) plan.link(chain[i - 1], id);
				chain.push(id);
				for (const side of [1, -1]) {
					if (left <= 0 || (i === 0 && spine > 4)) continue;
					const reach = 24 + bulge * 6;
					const nx = Math.cos(angle + side * Math.PI / 2) * reach, nz = Math.sin(angle + side * Math.PI / 2) * reach;
					const rib = plan.room(x + nx + Math.cos(angle) * 5, Math.round(bulge * 5) - 5, z + nz + Math.sin(angle) * 5, 'S', { shape: 'circle', ceiling: 'dome', tag: 'costela' });
					plan.link(id, rib);
					const list = ribs[side > 0 ? 0 : 1];
					if (list.length && r.chance(0.4)) plan.loop(list.at(-1), rib);
					list.push(rib);
					left--;
				}
				angle += curve;
				x += Math.cos(angle) * 24;
				z += Math.sin(angle) * 24;
			}
			let previous = chain.at(-1);
			while (left-- > 0) {
				const id = plan.room(x, 0, z, 'S', { shape: 'oct', tag: 'pescoco' });
				plan.link(previous, id);
				previous = id;
				angle += curve;
				x += Math.cos(angle) * 22;
				z += Math.sin(angle) * 22;
			}
			plan.boss = plan.room(x + Math.cos(angle) * 12, 0, z + Math.sin(angle) * 12, 'B', { shape: 'oct', ceiling: 'dome', h: 13, tag: 'cranio' });
			plan.link(previous, plan.boss);
		},
	};

	/** Ilhas soltas ligadas por pontes. Cair é o maior perigo. */
	forms.arquipelago = {
		name: 'Arquipélago', sky: 'open', build(plan, n, p) {
			const r = plan.rng;
			const spread = p.spread ?? 3;
			let guard = 0;
			const area = 25 * Math.sqrt(n) * 0.6;
			while (plan.rooms.length < n - 1 && guard++ < 4000) {
				const [x, z] = polar(r.range(0, TAU), Math.sqrt(r.next()) * (area + guard * 0.02));
				if (plan.rooms.every((o) => Math.hypot(o.x - x, o.z - z) > 26)) {
					plan.room(x, r.int(-spread, spread), z, r.weighted([['S', 5], ['M', 4], ['L', 1]]), { shape: 'organic', h: 9 });
				}
			}
			plan.connectNearest(Math.round(n * 0.35), 42);
			let start = 0;
			plan.rooms.forEach((room, i) => {
				if (room.z < plan.rooms[start].z) start = i;
			});
			plan.entrance = start;
			const far = plan.farthestFrom(start);
			const f = plan.rooms[far];
			const [bx, bz] = polar(Math.atan2(f.z, f.x || 1), Math.hypot(f.x, f.z) + 38);
			plan.boss = plan.room(bx, f.y + Math.min(6, spread), bz, 'B', { shape: 'organic', h: 14 });
			plan.link(far, plan.boss);
		},
	};

	/** Raízes que se dividem conforme descem, com encontros entre pontas vizinhas. */
	forms.raizes = {
		name: 'Raízes', winding: 2, build(plan, n) {
			const r = plan.rng;
			const top = plan.room(0, 0, 0, 'M', { shape: 'circle', ceiling: 'dome' });
			const open = [[top, r.range(0, TAU), 0]];
			let guard = 0;
			while (plan.rooms.length < n - 1 && guard++ < 3000) {
				const pick = Math.min(open.length - 1, Math.floor(r.next() ** 1.4 * open.length));
				const [node, angle, depth] = open[pick];
				const o = plan.rooms[node];
				const next = angle + r.range(-0.9, 0.9) + (depth === 0 ? r.range(-Math.PI, Math.PI) : 0);
				const [dx, dz] = polar(next, r.range(23, 28));
				const x = o.x + dx, z = o.z + dz, y = o.y - r.int(5, 9);
				if (!plan.rooms.every((q) => Math.hypot(q.x - x, q.z - z) > 21 || Math.abs(q.y - y) > 16)) continue;
				const id = plan.room(x, y, z, r.chance(0.6) ? 'S' : 'M', { shape: 'organic', ceiling: 'dome' });
				plan.link(node, id);
				open.push([id, next, depth + 1]);
				if (plan.links.filter((l) => l.a === node).length >= (depth === 0 ? 3 : 2)) open.splice(pick, 1);
			}
			for (let a = 1; a < plan.rooms.length; a++) for (let b = a + 1; b < plan.rooms.length; b++) {
				if (plan.distance(a, b) < 34 && r.chance(0.3)) plan.loop(a, b);
			}
			let deep = 0;
			plan.rooms.forEach((room, i) => {
				if (room.y < plan.rooms[deep].y) deep = i;
			});
			const d = plan.rooms[deep];
			const [bx, bz] = polar(Math.atan2(d.z, d.x || 1), Math.hypot(d.x, d.z) + 32);
			plan.boss = plan.room(bx, d.y - 8, bz, 'B', { shape: 'organic', ceiling: 'dome', h: 13 });
			plan.link(deep, plan.boss);
		},
	};

	/** Muralha com torres nos cantos, pátio aberto e a torre de menagem no fundo. */
	forms.fortaleza = {
		name: 'Fortaleza', build(plan, n) {
			const r = plan.rng;
			const wall = Math.max(4, n - 7);
			const perSide = [Math.ceil(wall / 4), Math.ceil((wall - 1) / 4), Math.ceil((wall - 2) / 4), Math.ceil((wall - 3) / 4)];
			const half = Math.max(36, (Math.max(...perSide) + 1) * 12);
			const corners = [[-1, -1], [1, -1], [1, 1], [-1, 1]].map(([sx, sz]) => plan.room(sx * half, 7, sz * half, 'S', { shape: 'circle', rx: 6, h: 8, tag: 'torre' }));
			const loop = [];
			for (let s = 0; s < 4; s++) {
				loop.push(corners[s]);
				const a = plan.rooms[corners[s]], b = plan.rooms[corners[(s + 1) % 4]];
				for (let i = 0; i < perSide[s] && plan.rooms.length < n - 3; i++) {
					const t = (i + 1) / (perSide[s] + 1);
					const alongX = s % 2 === 0;
					loop.push(plan.room(D.lerp(a.x, b.x, t), 0, D.lerp(a.z, b.z, t), 'S', { rx: alongX ? 7 : 5, rz: alongX ? 5 : 7, tag: 'muralha' }));
				}
			}
			const cut = r.int(0, loop.length - 1);
			loop.forEach((id, i) => (i === cut ? plan.loop : plan.link).call(plan, id, loop[(i + 1) % loop.length]));
			const yard = plan.room(-half * 0.32, 0, 0, 'L', { rx: 11, rz: 12, h: 12, tag: 'patio' });
			const near = loop.slice().sort((a, b) => plan.distance(a, yard) - plan.distance(b, yard));
			plan.link(yard, near[0]);
			plan.loop(yard, near.find((id) => plan.rooms[id].z * plan.rooms[near[0]].z < 0) ?? near[1]);
			const keep = plan.room(half * 0.42, 5, -half * 0.3, 'M', { h: 7, tag: 'menagem' });
			plan.link(yard, keep);
			const front = loop.filter((id) => !corners.includes(id)).sort((a, b) => plan.rooms[a].x - plan.rooms[b].x);
			plan.entrance = front.find((id) => id !== near[0]) ?? front[0];
			plan.boss = plan.room(half * 0.36, 19, half * 0.36, 'B', { rx: Math.min(13, plan.bossRadius), rz: Math.min(13, plan.bossRadius), tag: 'trono' });
			plan.link(keep, plan.boss);
		},
	};

	/** Cubo de câmaras: três camadas deslocadas, todas vizinhas entre si. */
	forms.cubo = {
		name: 'Cubo', build(plan, n) {
			const r = plan.rng, step = 25;
			const side = n > 19 ? 3 : 2;
			const layers = Math.max(2, Math.ceil((n - 1) / (side * side)));
			const ids = new Map();
			let made = 0;
			for (let l = 0; l < layers; l++) {
				for (const i of r.shuffle([...Array(side * side).keys()])) {
					if (made >= n - 1) break;
					const cx = i % side, cz = Math.floor(i / side);
					ids.set(`${cx},${l},${cz}`, plan.room(cx * step + (l % 2) * 13, l * 13, cz * step + (l % 2) * 13, r.chance(0.5) ? 'S' : 'M', { rx: r.int(6, 7), rz: r.int(6, 7), h: 7 }));
					made++;
				}
			}
			const joined = new Set([0]);
			const edges = [];
			for (const [key, id] of ids) {
				const [x, l, z] = key.split(',').map(Number);
				for (const [dx, dl, dz] of [[1, 0, 0], [0, 0, 1], [0, 1, 0]]) {
					const other = ids.get(`${x + dx},${l + dl},${z + dz}`);
					if (other !== undefined) edges.push([id, other]);
				}
			}
			const order = r.shuffle(edges);
			for (let pass = 0; pass < order.length && joined.size < ids.size; pass++) {
				for (const [a, b] of order) {
					if (joined.has(a) !== joined.has(b)) {
						plan.link(a, b);
						joined.add(a).add(b);
					}
				}
			}
			for (const id of ids.values()) {
				if (!joined.has(id)) {
					const near = [...joined].sort((a, b) => plan.distance(a, id) - plan.distance(b, id))[0];
					plan.link(near, id);
					joined.add(id);
				}
			}
			for (const [a, b] of order) if (r.chance(0.25)) plan.loop(a, b);
			plan.entrance = [...ids.values()].sort((a, b) => plan.rooms[b].y - plan.rooms[a].y)[0];
			const base = [...ids.values()].filter((id) => plan.rooms[id].y === 0).sort((a, b) => plan.distance(b, plan.entrance) - plan.distance(a, plan.entrance))[0];
			const b = plan.rooms[base];
			plan.boss = plan.room((side - 1) * step / 2, -17, b.z > step / 2 ? (side - 1) * step + 34 : -34, 'B', { h: 12, ceiling: 'dome' });
			plan.link(base, plan.boss);
		},
	};

	/** Concha: câmaras que crescem em espiral de dentro para fora. */
	forms.espiral = {
		name: 'Concha em espiral', build(plan, n) {
			const r = plan.rng;
			const chain = [];
			let angle = r.range(0, TAU);
			let radius = 16;
			const turn = r.chance(0.5) ? 1 : -1;
			for (let i = 0; i < n - 1; i++) {
				const [x, z] = polar(angle, radius);
				const grow = i / (n - 1);
				const id = plan.room(x, Math.round(-i * 0.7), z, grow < 0.4 ? 'S' : 'M', { shape: 'circle', rx: 5 + Math.round(grow * 3), ceiling: 'dome', h: 5 + Math.round(grow * 4) });
				if (i) plan.link(chain[i - 1], id);
				const inner = chain.slice(0, -1).sort((a, b) => plan.distance(a, id) - plan.distance(b, id))[0];
				if (inner !== undefined && i > 6 && plan.distance(inner, id) < 40 && r.chance(0.35)) plan.loop(inner, id);
				chain.push(id);
				const stepAngle = 22.5 / radius;
				angle += turn * Math.min(1.25, stepAngle);
				radius += Math.min(1.25, stepAngle) * 27 / TAU;
			}
			const [x, z] = polar(angle + turn * 0.25, radius + 14);
			plan.boss = plan.room(x, Math.round(-n * 0.7) - 3, z, 'B', { shape: 'circle', ceiling: 'dome', h: 13 });
			plan.link(chain.at(-1), plan.boss);
		},
	};

	/** Três canais paralelos com casas de máquinas entre eles e passarelas. */
	forms.canais = {
		name: 'Canais', build(plan, n) {
			const r = plan.rng;
			const strips = 3;
			const per = Math.ceil((n - 1) / strips);
			const rows = [[], [], []];
			for (let i = 0; i < n - 1; i++) {
				const s = i % strips, c = Math.floor(i / strips);
				rows[s].push(plan.room(c * 25 + r.int(-1, 1), s * -3, s * 32, r.chance(0.5) ? 'S' : 'M', { rx: r.int(6, 8), rz: 6, tag: 'comporta' }));
			}
			for (let s = 0; s < strips - 1; s++) plan.voids.push({ kind: 'box', x0: -10, x1: (per - 1) * 25 + 10, z0: s * 32 + 13, z1: s * 32 + 19, y0: -14, y1: 6 });
			rows.forEach((row, s) => {
				for (let i = 1; i < row.length; i++) (r.chance(0.8) || s === 0 ? plan.link : plan.loop).call(plan, row[i - 1], row[i]);
			});
			for (let s = 0; s < strips - 1; s++) {
				const count = Math.min(rows[s].length, rows[s + 1].length);
				for (let i = 0; i < count; i++) {
					if (i === (s === 0 ? count - 1 : 0)) plan.link(rows[s][i], rows[s + 1][i], { bridge: true });
					else if (r.chance(0.35)) plan.loop(rows[s][i], rows[s + 1][i], { bridge: true });
				}
			}
			plan.entrance = rows[0][0];
			const end = plan.rooms[rows[2].at(-1)];
			plan.boss = plan.room(end.x + plan.bossRadius + 18, end.y - 4, end.z, 'B', { tag: 'represa' });
			plan.link(rows[2].at(-1), plan.boss);
		},
	};

	/** Colônias: três cúpulas grandes, cada uma cercada de câmaras pequenas. */
	forms.colonia = {
		name: 'Colônias', build(plan, n) {
			const r = plan.rng;
			const hubs = [];
			const spin = r.range(0, TAU);
			const count = n < 12 ? 2 : 3;
			const satellites = n - 1 - count;
			const orbitRadius = 27;
			const reach = 8 + orbitRadius + Math.min(6, Math.ceil(satellites / count)) * 2.4;
			for (let i = 0; i < count; i++) {
				const [x, z] = polar(spin + (i / count) * TAU, count === 2 ? reach + 8 : reach + 18);
				hubs.push(plan.room(x, -i * 5, z, 'L', { shape: 'circle', rx: 10, ceiling: 'dome', h: 11, tag: 'cupula' }));
				if (i) plan.link(hubs[i - 1], hubs[i]);
			}
			if (count === 3) plan.loop(hubs[0], hubs[2]);
			const orbit = hubs.map(() => []);
			for (let i = 0; i < satellites; i++) {
				const h = i % count;
				const hub = plan.rooms[hubs[h]];
				const share = Math.min(6, Math.ceil(satellites / count));
				const turn = Math.floor(i / count);
				const slot = turn % 6;
				const base = Math.atan2(hub.z, hub.x);
				const angle = base + (share === 1 ? 0 : (slot / (share - 1) - 0.5) * Math.min(3.5, share * 0.85));
				const [x, z] = polar(angle, orbitRadius + (slot % 2) * 3 + (turn > 5 ? 22 : 0));
				const id = plan.room(hub.x + x, hub.y + r.int(-2, 3), hub.z + z, 'S', { shape: 'circle', ceiling: 'dome', tag: 'esporo' });
				plan.link(turn > 5 ? orbit[h][slot] : hubs[h], id);
				if (orbit[h].length && r.chance(0.4)) plan.loop(orbit[h].at(-1), id);
				orbit[h].push(id);
			}
			plan.entrance = orbit[0][0] ?? hubs[0];
			const last = orbit[count - 1].at(-1) ?? hubs.at(-1);
			const l = plan.rooms[last];
			const [bx, bz] = polar(Math.atan2(l.z, l.x), Math.hypot(l.x, l.z) + 34);
			plan.boss = plan.room(bx, l.y - 6, bz, 'B', { shape: 'circle', ceiling: 'dome', h: 14 });
			plan.link(last, plan.boss);
		},
	};

	/** Poço: salas em hélice em volta de um vão que desce até a última sala. */
	forms.poco = {
		name: 'Poço em hélice', build(plan, n) {
			const r = plan.rng;
			const chain = [];
			let angle = r.range(0, TAU);
			const turn = r.chance(0.5) ? 1 : -1;
			const radius = 31;
			for (let i = 0; i < n - 1; i++) {
				const [x, z] = polar(angle, radius + (i % 2) * 3);
				const id = plan.room(x, -i * 5, z, r.chance(0.55) ? 'S' : 'M', { shape: r.pick(['circle', 'oct']), rx: r.int(5, 7) });
				if (i) plan.link(chain[i - 1], id);
				if (i > 4 && r.chance(0.3)) plan.loop(chain[i - 4], id, { bridge: true });
				chain.push(id);
				angle += turn * r.range(0.82, 0.95);
			}
			const bottom = -(n - 1) * 5 - 9;
			plan.voids.push({ kind: 'cylinder', x: 0, z: 0, r: 13, y0: bottom + 22, y1: 9 });
			plan.boss = plan.room(0, bottom, 0, 'B', { shape: 'circle', ceiling: 'dome', h: 14 });
			plan.link(chain.at(-1), plan.boss);
		},
	};

	/** Cidade simétrica: uma avenida central e bairros espelhados dos dois lados. */
	forms.simetrica = {
		name: 'Cidade simétrica', build(plan, n) {
			const r = plan.rng;
			const axis = Math.max(3, Math.round((n - 1) / 4));
			const chain = [];
			for (let i = 0; i < axis; i++) {
				const id = plan.room(i * 30, -i * 2, 0, i % 2 ? 'L' : 'M', { rx: i % 2 ? 10 : 8, rz: i % 2 ? 9 : 7, h: 10, tag: 'avenida' });
				if (i) plan.link(chain[i - 1], id);
				chain.push(id);
			}
			let pairs = Math.floor((n - 1 - axis) / 2);
			const sides = [[], []];
			for (let i = 0; pairs > 0; i++) {
				const column = i % axis;
				const ring = Math.floor(i / axis);
				if (ring > 3) break;
				const base = plan.rooms[chain[column]];
				const size = r.chance(0.5) ? 'S' : 'M';
				const rx = r.int(5, 8), rz = r.int(5, 7);
				const raise = r.int(0, 2) * 2;
				[1, -1].forEach((side, s) => {
					const id = plan.room(base.x, base.y + raise, side * (27 + ring * 23), size, { rx, rz, tag: 'bairro' });
					const parent = ring ? sides[s][i - axis] : chain[column];
					plan.link(parent, id);
					if (column && sides[s][i - 1] !== undefined && r.chance(0.35)) plan.loop(sides[s][i - 1], id);
					sides[s].push(id);
				});
				pairs--;
			}
			if (plan.rooms.length < n - 1) {
				const base = plan.rooms[chain[0]];
				const gate = plan.room(base.x - 27, 2, 0, 'S', { tag: 'portico' });
				plan.link(gate, chain[0]);
				plan.entrance = gate;
			}
			const last = plan.rooms[chain.at(-1)];
			plan.boss = plan.room(last.x + plan.bossRadius + 24, last.y - 4, 0, 'B', { h: 14, tag: 'portal' });
			plan.link(chain.at(-1), plan.boss);
		},
	};

	/** Malha de pontes suspensas entre plataformas, sobre um mar de lava. */
	forms.pontes = {
		name: 'Pontes suspensas', sky: 'open', build(plan, n) {
			const r = plan.rng, step = 28;
			const cols = Math.ceil(Math.sqrt(n * 1.5));
			const ids = new Map();
			const cells = [];
			for (let i = 0; i < n - 1; i++) cells.push([i % cols, Math.floor(i / cols)]);
			const heights = [...Array(cols + 1)].map(() => r.int(0, 3) * 2);
			for (const [c, w] of cells) ids.set(`${c},${w}`, plan.room(c * step, heights[c] + w * 2, w * step, r.chance(0.6) ? 'S' : 'M', { shape: r.chance(0.3) ? 'oct' : 'rect', h: 8, tag: 'plataforma' }));
			for (const [c, w] of cells) {
				const id = ids.get(`${c},${w}`);
				const right = ids.get(`${c + 1},${w}`), down = ids.get(`${c},${w + 1}`);
				if (right !== undefined) plan.link(id, right);
				if (down !== undefined) (c === (w % 2 ? 0 : cols - 1) || (ids.get(`${cols - 1},${w + 1}`) === undefined && c === 0) ? plan.link : r.chance(0.3) ? plan.loop : () => {}).call(plan, id, down);
			}
			plan.entrance = 0;
			const last = plan.farthestFrom(0);
			const l = plan.rooms[last];
			plan.boss = plan.room(l.x, l.y + 4, l.z + plan.bossRadius + 24, 'B', { h: 14, tag: 'fortaleza' });
			plan.link(last, plan.boss);
		},
	};

	/** Duas versões do mesmo lugar, uma sob a outra, trocadas por portais. */
	forms.espelho = {
		name: 'Mundo espelhado', winding: 1, build(plan, n) {
			const r = plan.rng;
			const half = Math.floor((n - 1) / 2);
			const depth = 34;
			const base = new Plan(r, plan.bossRadius);
			let guard = 0;
			const area = 23 * Math.sqrt(half) * 0.62;
			while (base.rooms.length < half && guard++ < 4000) {
				const [x, z] = polar(r.range(0, TAU), Math.sqrt(r.next()) * (area + guard * 0.02));
				if (base.rooms.every((o) => Math.hypot(o.x - x, o.z - z) > 25)) base.room(x, r.int(0, 2) * 2, z, r.chance(0.5) ? 'S' : 'M', { shape: r.pick(['oct', 'circle']) });
			}
			base.connectNearest(0, 40);
			for (const world of [0, 1]) {
				for (const room of base.rooms) plan.rooms.push({ ...room, y: room.y - world * depth, tag: world ? 'avesso' : 'direito' });
			}
			const cut = r.shuffle(base.links.map((_, i) => i));
			base.links.forEach((l, i) => {
				const missing = cut.indexOf(i) < Math.floor(base.links.length * 0.4) ? cut.indexOf(i) % 2 : -1;
				if (missing !== 0) plan.link(l.a, l.b);
				if (missing !== 1) plan.link(l.a + half, l.b + half);
			});
			const parent = [...Array(half * 2).keys()];
			const find = (i) => (parent[i] === i ? i : (parent[i] = find(parent[i])));
			for (const l of plan.links) parent[find(l.a)] = find(l.b);
			for (const i of r.shuffle([...Array(half).keys()])) {
				if (find(i) !== find(i + half)) {
					plan.link(i, i + half, { portal: true });
					parent[find(i)] = find(i + half);
				}
			}
			plan.entrance = 0;
			let far = half;
			for (let i = half; i < half * 2; i++) if (plan.distance(half, i) > plan.distance(half, far)) far = i;
			const f = plan.rooms[far];
			const [bx, bz] = polar(Math.atan2(f.z, f.x || 1), Math.hypot(f.x, f.z) + 34);
			plan.boss = plan.room(bx, f.y - 5, bz, 'B', { shape: 'oct', ceiling: 'dome', tag: 'avesso' });
			plan.link(far, plan.boss);
		},
	};

	/** Vulcão: anéis de forjas em volta da chaminé, cada um menor que o de baixo. */
	forms.vulcao = {
		name: 'Vulcão', build(plan, n) {
			const r = plan.rng;
			const counts = [];
			let left = n - 1;
			const levels = n >= 20 ? 4 : n >= 11 ? 3 : 2;
			for (let l = 0; l < levels; l++) {
				const share = l === levels - 1 ? left : Math.max(2, Math.round(left * [0.42, 0.45, 0.5][Math.min(2, l)]));
				counts.push(share);
				left -= share;
			}
			let previous = null;
			const wide = Math.max(44, counts[0] * 25 / TAU);
			counts.forEach((count, level) => {
				const radius = Math.max(wide - level * 8, count * 23 / TAU, 28);
				const phase = r.range(0, TAU);
				const arc = Math.min(TAU, count * 24 / radius);
				const ring = [...Array(count).keys()].map((i) => {
					const [x, z] = polar(phase + (i / count) * arc, radius);
					return plan.room(x, level * 14, z, r.chance(0.5) ? 'S' : 'M', { shape: 'oct', rx: r.int(5, 7) });
				});
				for (let i = 1; i < ring.length; i++) plan.link(ring[i - 1], ring[i]);
				if (ring.length > 3 && arc > 5.5) plan.loop(ring[0], ring.at(-1));
				if (previous) {
					const from = previous.at(-1);
					plan.link(from, ring.slice().sort((a, b) => Math.abs(plan.distance(a, from) - 30) - Math.abs(plan.distance(b, from) - 30))[0]);
				} else {
					plan.entrance = ring[0];
				}
				previous = ring;
			});
			plan.voids.push({ kind: 'cone', x: 0, z: 0, r: 15, top: 10, y0: -8, y1: levels * 14 - 4 });
			plan.boss = plan.room(0, levels * 14 + 4, 0, 'B', { shape: 'circle', h: 13, tag: 'cratera' });
			plan.link(previous.at(-1), plan.boss);
		},
	};

	/** Círculo de pilares de alturas diferentes em volta da ilha central. */
	forms.obeliscos = {
		name: 'Obeliscos', sky: 'open', build(plan, n) {
			const r = plan.rng;
			plan.boss = plan.room(0, 0, 0, 'B', { shape: 'circle', h: 18, tag: 'ilha' });
			const rings = n > 18 ? [Math.round((n - 1) * 0.42), 0] : [n - 1];
			if (rings.length > 1) rings[1] = n - 1 - rings[0];
			let previous = null;
			let radius = 42;
			for (const count of rings) {
				radius = Math.max(radius, count * 25 / TAU);
				const phase = r.range(0, TAU);
				let y = r.int(2, 8);
				const ring = [...Array(count).keys()].map((i) => {
					y = D.clamp(y + r.int(-6, 6), 0, 16);
					const [x, z] = polar(phase + (i / count) * TAU, radius);
					return plan.room(x, y, z, 'S', { shape: 'circle', rx: r.int(5, 7), h: 9, tag: 'obelisco' });
				});
				ring.forEach((id, i) => (i === count - 1 ? plan.loop : plan.link).call(plan, id, ring[(i + 1) % count]));
				if (previous) {
					for (const id of r.shuffle(ring).slice(0, 2)) plan.link(previous.slice().sort((a, b) => plan.distance(a, id) - plan.distance(b, id))[0], id);
				} else {
					plan.inner = ring;
				}
				previous = ring;
				radius += 30;
			}
			plan.entrance = r.pick(previous);
			const door = plan.inner.slice().sort((a, b) => plan.distance(b, plan.entrance) - plan.distance(a, plan.entrance) + plan.rooms[a].y - plan.rooms[b].y)[0];
			plan.link(door, plan.boss);
		},
	};

	/** Torres finas e altas, ligadas por passarelas nos andares de cima. */
	forms.torres = {
		name: 'Torres ligadas', build(plan, n) {
			const r = plan.rng;
			const count = n >= 18 ? 4 : 3;
			const spin = r.range(0, TAU);
			const towers = [];
			let left = n - 1;
			for (let t = 0; t < count; t++) {
				const floors = Math.ceil(left / (count - t));
				left -= floors;
				const [x, z] = polar(spin + (t / count) * TAU, count === 4 ? 30 : 25);
				const base = t * 7;
				const tower = [];
				for (let f = 0; f < floors; f++) {
					const id = plan.room(x + (f % 2) * 3, base + f * 12, z, f === floors - 1 ? 'M' : 'S', { rx: f === floors - 1 ? 7 : 5, rz: f === floors - 1 ? 7 : 5, h: 6, tag: 'torre' });
					if (f) plan.link(tower[f - 1], id);
					tower.push(id);
				}
				towers.push(tower);
			}
			for (let t = 1; t < count; t++) {
				let best = null;
				for (const a of towers[t - 1]) for (const b of towers[t]) {
					const gap = Math.abs(plan.rooms[a].y - plan.rooms[b].y) - plan.rooms[a].y * 0.12;
					if (!best || gap < best[2]) best = [a, b, gap];
				}
				plan.link(best[0], best[1], { bridge: true });
				const other = towers[t].find((b) => b !== best[1] && towers[t - 1].some((a) => a !== best[0] && Math.abs(plan.rooms[a].y - plan.rooms[b].y) < 8));
				if (other !== undefined) plan.loop(towers[t - 1].find((a) => a !== best[0] && Math.abs(plan.rooms[a].y - plan.rooms[other].y) < 8), other, { bridge: true });
			}
			plan.entrance = towers[0][0];
			const top = plan.rooms[towers.at(-1).at(-1)];
			plan.boss = plan.room(0, top.y + 14, 0, 'B', { h: 12, tag: 'nau' });
			plan.link(towers.at(-1).at(-1), plan.boss);
		},
	};

	/** Mostrador: doze horas em círculo e dois ponteiros que abrem caminho ao centro. */
	forms.relogio = {
		name: 'Relógio', build(plan, n) {
			const r = plan.rng;
			const hours = Math.min(12, n - 1);
			const radius = Math.max(40, hours * 23 / TAU);
			const ring = [...Array(hours).keys()].map((i) => {
				const [x, z] = polar((i / hours) * TAU - Math.PI / 2, radius);
				return plan.room(x, 0, z, 'S', { shape: 'circle', rx: i % 3 ? 5 : 7, tag: 'hora' });
			});
			const cut = r.int(0, hours - 1);
			ring.forEach((id, i) => (i === cut ? plan.loop : plan.link).call(plan, id, ring[(i + 1) % hours]));
			for (let i = 0; i < n - 1 - hours; i++) {
				const outer = i >= hours;
				const [x, z] = polar(((i * 5 + 1) % hours / hours) * TAU - Math.PI / 2, radius + (outer ? 50 : 27));
				const id = plan.room(x, -7 + (i % 2) * 14, z, 'S', { shape: 'oct', tag: 'engrenagem' });
				plan.link(outer ? id - hours : ring[(i * 5 + 1) % hours], id);
			}
			plan.boss = plan.room(0, 0, 0, 'B', { shape: 'circle', h: 13, tag: 'mostrador' });
			plan.entrance = ring[(cut + 1) % hours];
			plan.link(ring[(cut + 1 + Math.floor(hours * 0.6)) % hours], plan.boss);
		},
	};

	/** Afasta salas que ficaram encostadas, sem desmanchar o desenho da forma. */
	function relax(plan, gap) {
		const rooms = plan.rooms;
		for (let pass = 0; pass < 40; pass++) {
			let moved = false;
			for (let i = 0; i < rooms.length; i++) {
				for (let j = i + 1; j < rooms.length; j++) {
					const a = rooms[i], b = rooms[j];
					if (a.y - 7 > b.y + b.h || b.y - 7 > a.y + a.h) continue;
					let dx = b.x - a.x, dz = b.z - a.z;
					let push;
					if (a.shape === 'rect' || b.shape === 'rect') {
						const ox = a.rx + b.rx + gap - Math.abs(dx), oz = a.rz + b.rz + gap - Math.abs(dz);
						if (ox <= 0 || oz <= 0) continue;
						if (ox < oz) dz = 0;
						else dx = 0;
						push = Math.min(ox, oz);
					} else {
						push = a.rx + b.rx + gap - Math.hypot(dx, dz);
						if (push <= 0) continue;
					}
					const length = Math.hypot(dx, dz) || 1;
					const share = a.size === 'B' ? 0 : b.size === 'B' ? 1 : 0.5;
					a.x -= Math.round(dx / length * push * share);
					a.z -= Math.round(dz / length * push * share);
					b.x += Math.ceil(Math.abs(dx) / length * push * (1 - share)) * Math.sign(dx);
					b.z += Math.ceil(Math.abs(dz) / length * push * (1 - share)) * Math.sign(dz);
					moved = true;
				}
			}
			if (!moved) return;
		}
	}

	/** Garante que tudo que é obrigatório forma um conjunto só. */
	function repair(plan) {
		const parent = plan.rooms.map((_, i) => i);
		const find = (i) => (parent[i] === i ? i : (parent[i] = find(parent[i])));
		for (const l of plan.links) if (l.required) parent[find(l.a)] = find(l.b);
		for (const l of plan.links) {
			if (!l.required && find(l.a) !== find(l.b)) {
				l.required = true;
				parent[find(l.a)] = find(l.b);
			}
		}
		for (;;) {
			let best = null;
			for (let a = 0; a < plan.rooms.length; a++) for (let b = a + 1; b < plan.rooms.length; b++) {
				if (find(a) === find(b) || a === plan.boss || b === plan.boss) continue;
				const distance = plan.distance(a, b);
				if (!best || distance < best[2]) best = [a, b, distance];
			}
			if (!best) return;
			plan.link(best[0], best[1]);
			parent[find(best[0])] = find(best[1]);
		}
	}

	D.buildPlan = function (type, roomCount, bossRadius, rng, stretch = 1) {
		const form = forms[type.form];
		const plan = new Plan(rng, bossRadius);
		form.build(plan, roomCount, type.params ?? {});
		for (const room of plan.rooms) room.x = Math.round(room.x * stretch), room.z = Math.round(room.z * stretch);
		relax(plan, type.form === 'colmeia' ? 4 : 7);
		repair(plan);
		plan.sky = type.params?.sky ?? form.sky ?? 'closed';
		plan.winding = type.params?.winding ?? form.winding ?? 0;
		plan.deadEnds = form.deadEnds ?? 0;
		return plan;
	};
})();
