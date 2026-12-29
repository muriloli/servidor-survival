(function () {
	const D = globalThis.Dungeon;
	const B = D.Blocks;
	const DIRS = D.DIRS;
	const VOID_AREA = 30000;
	const CORRIDOR_HEIGHT = 4;

	/** A sala contém a coluna (dx, dz)? `grow` aumenta a borda em blocos. */
	function inside(room, dx, dz, grow = 0) {
		const rx = room.rx + grow, rz = room.rz + grow;
		const ax = Math.abs(dx), az = Math.abs(dz);
		if (ax > rx || az > rz) return false;
		switch (room.shape) {
			case 'circle': return dx * dx + dz * dz <= (rx + 0.3) * (rx + 0.3);
			case 'hex': return ax * 0.5 + az * 0.8660254 <= rx * 0.93 && ax <= rx;
			case 'oct': return ax + az <= (rx + rz) * 0.72;
			case 'organic': {
				const distance = Math.hypot(dx / rx, dz / rz);
				if (distance < 0.72) return true;
				const angle = Math.atan2(dz, dx);
				return distance <= 0.8 + 0.24 * D.noise(Math.cos(angle) * 1.7 + 9, Math.sin(angle) * 1.7 + 9, room.x * 0.13 + room.z * 0.07, 77);
			}
			default: return true;
		}
	}

	function ceilingHeight(room, dx, dz) {
		if (room.ceiling === 'dome') {
			const d = Math.min(1, Math.hypot(dx / (room.rx + 1), dz / (room.rz + 1)));
			return Math.max(4, Math.round(room.h * Math.sqrt(1 - d * d * 0.8)));
		}
		if (room.ceiling === 'pyramid') {
			const edge = Math.max(Math.abs(dx) / (room.rx + 1), Math.abs(dz) / (room.rz + 1));
			return Math.max(5, Math.round(room.h * (1.15 - edge * 0.75)));
		}
		return room.h;
	}

	class World {
		constructor(plan, type, seed) {
			this.plan = plan;
			this.type = type;
			this.theme = type.theme;
			this.seed = seed;
			this.sky = plan.sky;
			const margin = plan.margin ?? 14, below = plan.below ?? 12, above = plan.above ?? 12;
			let x0 = Infinity, y0 = Infinity, z0 = Infinity, x1 = -Infinity, y1 = -Infinity, z1 = -Infinity;
			for (const r of plan.rooms) {
				x0 = Math.min(x0, r.x - r.rx), x1 = Math.max(x1, r.x + r.rx);
				z0 = Math.min(z0, r.z - r.rz), z1 = Math.max(z1, r.z + r.rz);
				y0 = Math.min(y0, r.y), y1 = Math.max(y1, r.y + r.h);
			}
			const ox = margin - x0, oy = below - y0, oz = margin - z0;
			for (const r of plan.rooms) {
				r.x += ox, r.y += oy, r.z += oz;
			}
			for (const v of plan.voids) {
				if (v.kind === 'box') v.x0 += ox, v.x1 += ox, v.z0 += oz, v.z1 += oz;
				else v.x += ox, v.z += oz;
				v.y0 += oy, v.y1 += oy;
			}
			this.nx = x1 - x0 + margin * 2 + 1;
			this.ny = y1 - y0 + below + above;
			this.nz = z1 - z0 + margin * 2 + 1;
			this.layer = this.nx * this.nz;
			const size = this.layer * this.ny;
			this.block = new Uint16Array(size);
			this.meta = new Uint8Array(size);
			this.area = new Int16Array(size);
			this.roomZone = new Int16Array(size);
			this.corridorZone = new Uint8Array(size);
			this.corridors = [];
		}

		at(x, y, z) {
			return x + z * this.nx + y * this.layer;
		}

		has(x, y, z) {
			return x >= 0 && y >= 0 && z >= 0 && x < this.nx && y < this.ny && z < this.nz;
		}

		get(x, y, z) {
			return this.has(x, y, z) ? this.block[this.at(x, y, z)] : 0;
		}

		set(x, y, z, id, meta = 0) {
			if (!this.has(x, y, z)) return;
			const i = this.at(x, y, z);
			this.block[i] = typeof id === 'string' ? B.get(id) : id;
			this.meta[i] = meta;
		}

		areaAt(x, y, z) {
			return this.has(x, y, z) ? this.area[this.at(x, y, z)] : 0;
		}

		eachColumn(room, grow, visit) {
			for (let dz = -room.rz - grow; dz <= room.rz + grow; dz++) {
				for (let dx = -room.rx - grow; dx <= room.rx + grow; dx++) {
					if (inside(room, dx, dz, grow)) visit(dx, dz);
				}
			}
		}

		carveRoom(room, id) {
			room.id = id;
			room.links = [];
			this.eachColumn(room, 0, (dx, dz) => {
				const top = ceilingHeight(room, dx, dz);
				for (let y = 0; y < top; y++) {
					const i = this.at(room.x + dx, room.y + y, room.z + dz);
					this.block[i] = B.AIR;
					this.area[i] = id + 1;
				}
			});
			this.eachColumn(room, 2, (dx, dz) => {
				for (let y = -6; y <= room.h + 1; y++) {
					if (!this.has(room.x + dx, room.y + y, room.z + dz)) continue;
					const i = this.at(room.x + dx, room.y + y, room.z + dz);
					this.roomZone[i] = this.roomZone[i] && this.roomZone[i] !== id + 1 ? 9999 : id + 1;
				}
			});
		}

		carveVoid(v) {
			const xs = v.kind === 'box' ? [v.x0, v.x1] : [v.x - v.r, v.x + v.r];
			const zs = v.kind === 'box' ? [v.z0 - 4, v.z1 + 4] : [v.z - v.r, v.z + v.r];
			const rooms = this.plan.rooms;
			for (let y = v.y0; y <= v.y1; y++) {
				for (let z = Math.round(zs[0]); z <= zs[1]; z++) {
					for (let x = Math.round(xs[0]); x <= xs[1]; x++) {
						if (!this.has(x, y, z) || x < 2 || z < 2 || y < 2 || x > this.nx - 3 || z > this.nz - 3 || y > this.ny - 3) continue;
						if (v.kind === 'box') {
							const wave = v.wavy ? (D.noise(x * 0.09, y * 0.12, z > (v.z0 + v.z1) / 2 ? 1 : 5, this.seed) - 0.5) * 7 : 0;
							if (z < v.z0 + wave || z > v.z1 - wave) continue;
						} else {
							const t = v.kind === 'cone' ? D.lerp(v.r, v.top, (y - v.y0) / (v.y1 - v.y0)) : v.r;
							const rough = (D.noise(x * 0.2, y * 0.15, z * 0.2, this.seed) - 0.5) * 3;
							if (Math.hypot(x - v.x, z - v.z) > t + rough) continue;
						}
						const i = this.at(x, y, z);
						if (this.block[i]) continue;
						if (this.roomZone[i] && rooms.some((r) => y >= r.y - 2 && y <= r.y + r.h + 1 && inside(r, x - r.x, z - r.z, 1))) continue;
						this.block[i] = B.AIR;
						this.area[i] = VOID_AREA;
					}
				}
			}
		}

		/** Saídas possíveis de uma sala: até três por lado, sempre retas até sair da zona dela. */
		ports(room) {
			const found = [];
			DIRS.forEach(([dx, dz], dir) => {
				const wide = dx ? room.rz : room.rx;
				const offsets = wide >= 13 ? [0, -8, 8] : wide >= 10 ? [0, -7, 7] : wide >= 8 ? [0, -5, 5] : [0];
				for (let far = 16; far <= wide - 3; far += 8) offsets.push(far, -far);
				for (const offset of offsets) {
					const px = dx ? 0 : offset, pz = dx ? offset : 0;
					let step = 1;
					while (inside(room, px + dx * step, pz + dz * step)) step++;
					const first = step;
					const clear = (s) => [-2, -1, 0, 1, 2].every((side) => !inside(room, px + dx * s + (dx ? 0 : side), pz + dz * s + (dx ? side : 0)));
					let gate = first;
					while (!clear(gate) && gate < first + 6) gate++;
					const cells = [];
					let end = first;
					for (; end < first + 9; end++) {
						const x = room.x + px + dx * end, z = room.z + pz + dz * end;
						if (!this.has(x, room.y, z) || x < 4 || z < 4 || x > this.nx - 5 || z > this.nz - 5) break;
						cells.push([x, room.y, z, dir]);
						const i = this.at(x, room.y, z);
						if (end > gate + 1 && !this.roomZone[i] && !this.corridorZone[i]) {
							found.push({ dir, cells, gate: gate - first });
							break;
						}
						if (this.corridorZone[i]) break;
						if (this.roomZone[i] && this.roomZone[i] !== room.id + 1 && this.roomZone[i] !== 9999) break;
					}
				}
			});
			return found;
		}

		/** Passagem reta entre salas vizinhas. */
		directPath(a, b) {
			for (const [dir, [dx, dz]] of DIRS.entries()) {
				const aligned = dx ? b.z - a.z : b.x - a.x;
				const offsets = [0, -3, 3, -5, 5, -7, 7, aligned];
				for (const offset of offsets) {
					const wide = dx ? a.rz : a.rx;
					if (Math.abs(offset) > wide - 2) continue;
					const px = dx ? 0 : offset, pz = dx ? offset : 0;
					let step = 1;
					while (inside(a, px + dx * step, pz + dz * step)) step++;
					const cells = [];
					let reached = -1;
					for (let s = step; s < step + 15; s++) {
						const x = a.x + px + dx * s, z = a.z + pz + dz * s;
						if (inside(b, x - b.x, z - b.z)) {
							reached = s;
							break;
						}
						cells.push([x, a.y, z, dir]);
					}
					if (reached < 0 || cells.length < 3) continue;
					const rise = b.y - a.y;
					if (Math.abs(rise) > cells.length - 4) continue;
					const side = (s) => [-2, -1, 1, 2].map((k) => [a.x + px + dx * s + (dx ? 0 : k), a.z + pz + dz * s + (dx ? k : 0)]);
					const last = step + cells.length - 1;
					let gateA = step, gateB = last;
					while (gateA < last && side(gateA).some(([x, z]) => inside(a, x - a.x, z - a.z))) gateA++;
					while (gateB > step && side(gateB).some(([x, z]) => inside(b, x - b.x, z - b.z))) gateB--;
					if (gateA >= gateB) continue;
					if (Math.abs(rise) > gateB - gateA - 1) continue;
					const blocked = cells.some(([x, , z]) => {
						for (let y = Math.min(a.y, b.y); y <= Math.max(a.y, b.y); y++) if (this.corridorZone[this.at(x, y, z)]) return true;
						return this.plan.rooms.some((r) => r !== a && r !== b && Math.min(a.y, b.y) - 2 <= r.y + r.h && Math.max(a.y, b.y) + 5 >= r.y - 2 && inside(r, x - r.x, z - r.z, 3));
					});
					if (blocked) continue;
					let y = a.y;
					for (let i = gateA - step + 1; i < cells.length; i++) {
						if (y !== b.y && i < gateB - step + 1) y += Math.sign(rise);
						cells[i][1] = y;
					}
					if (y !== b.y) continue;
					return { cells, gateA: gateA - step, gateB: gateB - step };
				}
			}
			return null;
		}

		/** Menor caminho entre duas salas, desviando de tudo o que já existe. */
		route(a, b, winding) {
			const starts = this.ports(a), goals = this.ports(b);
			if (!starts.length || !goals.length) return null;
			const { nx, nz, layer } = this;
			const size = this.block.length;
			if (!World.cost || World.cost.length < size) {
				World.cost = new Float32Array(size);
				World.from = new Int32Array(size);
				World.move = new Uint8Array(size);
				World.stamp = new Uint32Array(size);
				World.tick = 0;
			}
			const { cost, from, move, stamp } = World;
			const tick = ++World.tick;
			const heap = new D.Heap();
			const goalAt = new Map();
			for (const port of goals) {
				const [x, y, z] = port.cells.at(-1);
				goalAt.set(this.at(x, y, z), port);
			}
			const targets = [...goalAt.keys()].map((i) => [i % nx, Math.floor(i / layer), Math.floor((i % layer) / nx)]);
			const estimate = (x, y, z) => {
				let best = Infinity;
				for (const t of targets) best = Math.min(best, Math.max(Math.abs(t[0] - x) + Math.abs(t[2] - z), Math.abs(t[1] - y)));
				return best;
			};
			const startAt = new Map();
			for (const port of starts) {
				const [x, y, z, dir] = port.cells.at(-1);
				const i = this.at(x, y, z);
				cost[i] = port.cells.length;
				stamp[i] = tick;
				from[i] = -1;
				move[i] = dir;
				startAt.set(i, port);
				heap.push(cost[i] + estimate(x, y, z) * 1.25, i);
			}
			let expanded = 0;
			while (heap.size && expanded < 120000) {
				const i = heap.pop();
				if (move[i] & 128) continue;
				const x = i % nx, y = Math.floor(i / layer), z = Math.floor((i % layer) / nx);
				const dir = move[i] & 3, slope = move[i] & 4;
				const goal = goalAt.get(i);
				if (goal) {
					const middle = [];
					let node = i;
					while (node !== -1) {
						middle.push([node % nx, Math.floor(node / layer), Math.floor((node % layer) / nx), move[node] & 3]);
						if (from[node] === -1) break;
						node = from[node];
					}
					middle.reverse();
					const start = startAt.get(node);
					const cells = [...start.cells.slice(0, -1), ...middle, ...goal.cells.slice(0, -1).reverse().map(([cx, cy, cz]) => [cx, cy, cz, (goal.dir + 2) % 4])];
					if (this.crossesItself(cells)) return null;
					return { cells, gateA: start.gate, gateB: cells.length - 1 - goal.gate };
				}
				move[i] |= 128;
				expanded++;
				for (let d = 0; d < 4; d++) {
					if (d === (dir + 2) % 4) continue;
					if (d !== dir && slope) continue;
					const x2 = x + DIRS[d][0], z2 = z + DIRS[d][1];
					if (x2 < 4 || z2 < 4 || x2 > nx - 5 || z2 > nz - 5) continue;
					for (let dy = -1; dy <= 1; dy++) {
						if (dy && d !== dir) continue;
						const y2 = y + dy;
						if (y2 < 5 || y2 > this.ny - 9) continue;
						const j = x2 + z2 * nx + y2 * layer;
						if (this.roomZone[j] || this.corridorZone[j]) continue;
						if (stamp[j] === tick && move[j] & 128) continue;
						const arrival = goalAt.get(j);
						if (arrival && (d === arrival.dir || (dy && d !== (arrival.dir + 2) % 4))) continue;
						const noise = winding ? D.noise(x2 * 0.22, y2 * 0.2, z2 * 0.22, this.seed + 5) ** 2 * winding : 0;
						const next = cost[i] + 1 + (d !== dir ? 1.6 : 0) + (dy ? 0.5 : 0) + noise;
						if (stamp[j] === tick && cost[j] <= next) continue;
						if (this.touchesTrail(i, x2, y2, z2)) continue;
						stamp[j] = tick;
						cost[j] = next;
						from[j] = i;
						move[j] = d | (dy ? 4 : 0);
						heap.push(next + estimate(x2, y2, z2) * 1.25, j);
					}
				}
			}
			if (D.debug) console.log('esgotou', expanded, 'inicio', starts.map((p) => p.cells.at(-1).join()), 'fim', goals.map((p) => p.cells.at(-1).join() + '/' + p.dir));
			return null;
		}

		/** O próximo passo encostaria no próprio corredor? Evita curvas em U apertadas. */
		touchesTrail(i, x, y, z) {
			const { from } = World;
			let node = i;
			for (let back = 1; back < 34 && node !== -1; back++, node = from[node]) {
				if (back < 6) continue;
				const nx = node % this.nx, ny = Math.floor(node / this.layer), nz = Math.floor((node % this.layer) / this.nx);
				if (Math.abs(nx - x) <= 2 && Math.abs(nz - z) <= 2 && Math.abs(ny - y) < 7) return true;
			}
			return false;
		}

		crossesItself(cells) {
			for (let i = 0; i < cells.length; i++) {
				for (let j = i + 6; j < cells.length; j++) {
					const p = cells[i], q = cells[j];
					if (Math.max(Math.abs(p[0] - q[0]), Math.abs(p[2] - q[2])) <= 2 && Math.abs(p[1] - q[1]) < 7) return true;
				}
			}
			return false;
		}

		carveCorridor(path, code) {
			const { cells } = path;
			const stairs = [];
			cells.forEach((cell, k) => {
				const [x, y, z, dir] = cell;
				const next = cells[k + 1], previous = cells[k - 1];
				const turning = (next && next[3] !== dir) || (previous && previous[3] !== dir);
				const [dx, dz] = DIRS[dir];
				const slope = (next && next[1] !== y) || (previous && previous[1] !== y);
				const height = CORRIDOR_HEIGHT + (slope ? 1 : 0);
				const spots = [];
				for (let s = -1; s <= 1; s++) {
					if (turning) for (let t = -1; t <= 1; t++) spots.push([s, t]);
					else spots.push([dz ? s : 0, dx ? s : 0]);
				}
				for (const [sx, sz] of spots) {
					for (let h = 0; h < height; h++) {
						const i = this.at(x + sx, y + h, z + sz);
						if (this.area[i] > 0 && this.area[i] < VOID_AREA) continue;
						if (h === 0 && this.area[i] === code && this.block[i] !== B.AIR && this.block[i] !== B.VOID) continue;
						this.block[i] = B.AIR;
						this.area[i] = code;
					}
					const f = this.at(x + sx, y - 1, z + sz);
					if (this.area[f] === VOID_AREA || (this.sky === 'open' && !this.block[f])) {
						this.block[f] = B.get(this.pickMaterial(this.theme.bridge ?? this.theme.floor, x + sx, y, z + sz));
						this.area[f] = VOID_AREA + 1;
					}
				}
				if (next && next[1] > y) stairs.push([next, next[3]]);
				if (next && next[1] < y) stairs.push([cell, (next[3] + 2) % 4]);
			});
			for (const [[x, y, z], facing] of stairs) {
				const across = DIRS[facing][0] ? [0, 1] : [1, 0];
				for (let s = -1; s <= 1; s++) this.set(x + across[0] * s, y - 1, z + across[1] * s, this.theme.stairs, facing);
			}
			for (const [x, y, z] of cells) {
				for (let dz = -3; dz <= 3; dz++) for (let dx = -3; dx <= 3; dx++) for (let dy = -6; dy <= 6; dy++) {
					if (this.has(x + dx, y + dy, z + dz)) this.corridorZone[this.at(x + dx, y + dy, z + dz)] = 1;
				}
			}
		}

		gateCells(cell) {
			const [x, y, z, dir] = cell;
			const across = DIRS[dir][0] ? [0, 1] : [1, 0];
			const cells = [];
			for (let s = -1; s <= 1; s++) for (let h = 0; h < CORRIDOR_HEIGHT; h++) cells.push([x + across[0] * s, y + h, z + across[1] * s]);
			return cells;
		}

		connect(link, index) {
			const a = this.plan.rooms[link.a], b = this.plan.rooms[link.b];
			if (link.portal) {
				a.links.push(index), b.links.push(index);
				link.index = index;
				return true;
			}
			const path = this.directPath(a, b) ?? this.route(a, b, this.plan.winding) ?? (this.plan.winding ? this.route(a, b, 0) : null);
			if (!path) return false;
			this.carveCorridor(path, -(index + 1));
			link.index = index;
			link.path = path.cells;
			link.gates = [
				{ room: link.a, cells: this.gateCells(path.cells[path.gateA]), dir: path.cells[path.gateA][3] },
				{ room: link.b, cells: this.gateCells(path.cells[path.gateB]), dir: path.cells[path.gateB][3] },
			];
			a.links.push(index), b.links.push(index);
			return true;
		}

		/** Um fosso em volta do meio da sala, coberto pelo mesmo piso solto das pontes. */
		digPit(room) {
			room.pit = [4, Math.round(room.rx * 0.62)];
			this.eachColumn(room, 0, (dx, dz) => {
				const far = Math.round(Math.hypot(dx, dz));
				if (far < room.pit[0] || far > room.pit[1]) return;
				const x = room.x + dx, z = room.z + dz;
				for (let y = room.y - 5; y < room.y; y++) if (this.block[this.at(x, y, z)]) return;
				for (let y = room.y - 5; y < room.y - 1; y++) {
					this.block[this.at(x, y, z)] = B.AIR;
					this.area[this.at(x, y, z)] = VOID_AREA;
				}
				// Algumas tábuas já caíram: por elas se vê o fundo.
				const gone = D.cellNoise(x, 1, z, this.seed) < 0.1;
				this.block[this.at(x, room.y - 1, z)] = gone ? B.AIR : B.get(this.pickMaterial(this.theme.bridge, x, room.y - 1, z));
				this.area[this.at(x, room.y - 1, z)] = gone ? VOID_AREA : VOID_AREA + 1;
			});
		}

		/** Sala escondida atrás de uma parede rachada. */
		addSecret(rng) {
			for (const room of rng.shuffle(this.plan.rooms.slice())) {
				if (room.size === 'B' || room.secret) continue;
				for (const port of rng.shuffle(this.ports(room))) {
					const [dx, dz] = DIRS[port.dir];
					const door = port.cells[port.gate];
					const cx = door[0] + dx * 5, cz = door[2] + dz * 5;
					let free = cx > 8 && cz > 8 && cx < this.nx - 9 && cz < this.nz - 9;
					for (let z = -5; z <= 5 && free; z++) for (let x = -5; x <= 5 && free; x++) for (let y = -1; y <= 5 && free; y++) {
						const i = this.at(cx + x, room.y + y, cz + z);
						if (this.corridorZone[i] || (this.block[i] && this.area[i] !== room.id + 1) || (this.roomZone[i] && this.roomZone[i] !== room.id + 1)) free = false;
					}
					if (!free) continue;
					const secret = { x: cx, y: room.y, z: cz, rx: 3, rz: 3, h: 4, size: 'S', shape: 'rect', ceiling: 'flat', tag: 'segredo', secret: true };
					const id = this.plan.rooms.push(secret) - 1;
					this.carveRoom(secret, id);
					const cells = [];
					for (let k = 0; ; k++) {
						const x = port.cells[0][0] + dx * k, z = port.cells[0][2] + dz * k;
						if (inside(secret, x - cx, z - cz) || k > 12) break;
						cells.push([x, room.y, z, port.dir]);
					}
					const link = { a: room.id, b: id, required: false, secret: true };
					const index = this.plan.links.push(link) - 1;
					this.carveCorridor({ cells }, -(index + 1));
					link.index = index;
					link.path = cells;
					const gate = cells[Math.min(port.gate, cells.length - 1)];
					link.gates = [{ room: room.id, cells: this.gateCells(gate), dir: port.dir }];
					room.links.push(index), secret.links.push(index);
					return true;
				}
			}
			return false;
		}

		/** Corredores sem saída, para as formas que querem confundir. */
		addDeadEnds(count, rng) {
			const paths = this.plan.links.filter((l) => l.path && l.path.length > 14);
			for (let k = 0; k < count && paths.length; k++) {
				const link = rng.pick(paths);
				const cell = link.path[rng.int(6, link.path.length - 7)];
				const near = link.path.filter((c) => Math.abs(c[0] - cell[0]) + Math.abs(c[2] - cell[2]) < 4);
				if (near.some((c) => c[1] !== cell[1] || c[3] !== cell[3])) continue;
				const dir = (cell[3] + (rng.chance(0.5) ? 1 : 3)) % 4;
				let [x, y, z] = cell;
				let d = dir;
				const cells = [];
				const free = (cx, cz) => cx > 5 && cz > 5 && cx < this.nx - 6 && cz < this.nz - 6 && !this.roomZone[this.at(cx, y, cz)] && !this.corridorZone[this.at(cx, y, cz)];
				for (let s = 1; s <= 3; s++) cells.push([x + DIRS[d][0] * s, y, z + DIRS[d][1] * s, d]);
				x += DIRS[d][0] * 3, z += DIRS[d][1] * 3;
				const length = rng.int(6, 16);
				for (let s = 0; s < length; s++) {
					if (s > 3 && rng.chance(0.22)) d = (d + (rng.chance(0.5) ? 1 : 3)) % 4;
					if (!free(x + DIRS[d][0], z + DIRS[d][1])) break;
					x += DIRS[d][0], z += DIRS[d][1];
					cells.push([x, y, z, d]);
				}
				if (cells.length < 7 || this.crossesItself(cells)) continue;
				this.carveCorridor({ cells: cells.slice(1) }, -(link.index + 1));
				this.corridors.push(cells);
			}
		}

		/** Mistura materiais em manchas, não bloco a bloco, para não virar granulado. */
		pickMaterial(entries, x, y, z) {
			if (typeof entries === 'string') return entries;
			let total = 0;
			for (const e of entries) total += e[1];
			const patch = D.noise(x * 0.19, y * 0.19, z * 0.19, this.seed);
			const grain = D.cellNoise(x, y, z, this.seed);
			let roll = D.clamp((patch - 0.5) * 1.7 + 0.5, 0, 0.999) * 0.62 + grain * 0.38;
			roll *= total;
			for (const e of entries) {
				roll -= e[1];
				if (roll < 0) return e[0];
			}
			return entries.at(-1)[0];
		}

		/** Fecha tudo o que foi aberto: piso, parede e teto em volta do ar. */
		buildShell() {
			const { nx, nz, layer, block, theme } = this;
			const open = this.sky === 'open';
			const shell = [];
			const kind = new Uint8Array(block.length);
			for (let i = 0; i < block.length; i++) {
				if (block[i] !== B.AIR) continue;
				const x = i % nx, z = Math.floor((i % layer) / nx), y = Math.floor(i / layer);
				if (x < 1 || z < 1 || y < 1 || x > nx - 2 || z > nz - 2 || y > this.ny - 2) continue;
				if (open) {
					if (!block[i - layer]) {
						if (!kind[i - layer]) shell.push(i - layer);
						kind[i - layer] = 1;
					}
					continue;
				}
				for (let dy = -1; dy <= 1; dy++) {
					if (dy === 1 && this.sky === 'roofless') continue;
					for (let dz = -1; dz <= 1; dz++) for (let dx = -1; dx <= 1; dx++) {
						const j = i + dx + dz * nx + dy * layer;
						if (block[j]) continue;
						const value = dy === -1 && !dx && !dz ? 1 : dy === 1 && !dx && !dz ? 3 : 2;
						if (!kind[j]) shell.push(j);
						if (!kind[j] || value < kind[j]) kind[j] = value;
					}
				}
			}
			for (const i of shell) {
				const x = i % nx, z = Math.floor((i % layer) / nx), y = Math.floor(i / layer);
				let material;
				if (kind[i] === 1) {
					const area = this.area[i + layer];
					material = area < 0 && theme.path ? theme.path : theme.floor;
				} else if (kind[i] === 3) {
					material = theme.ceil ?? theme.wall;
				} else {
					material = theme.wall;
					if (theme.base && kind[i - layer] !== 2) material = theme.base;
				}
				block[i] = B.get(this.pickMaterial(material, x, y, z));
			}
			if (open) this.buildIslands(shell);
			this.shellKind = kind;
		}

		/** Corpo de rocha sob cada plataforma a céu aberto. */
		buildIslands() {
			const { theme } = this;
			for (const room of this.plan.rooms) {
				this.eachColumn(room, 1, (dx, dz) => {
					const edge = Math.hypot(dx / (room.rx + 1), dz / (room.rz + 1));
					const rough = D.noise((room.x + dx) * 0.25, 0, (room.z + dz) * 0.25, this.seed + 3);
					const depth = Math.max(1, Math.round((1 - edge * edge) * (room.rx * (theme.islandDepth ?? 0.8)) * (0.6 + rough * 0.8)));
					for (let k = 1; k <= depth; k++) {
						const x = room.x + dx, y = room.y - k, z = room.z + dz;
						if (this.has(x, y, z) && !this.get(x, y, z)) this.set(x, y, z, this.pickMaterial(k === 1 ? theme.floor : theme.wall, x, y, z));
					}
				});
			}
		}

		freeHelpers() {
			this.roomZone = null;
			this.corridorZone = null;
			this.shellKind = null;
		}
	}

	D.World = World;
	D.insideRoom = inside;
	D.ceilingHeight = ceilingHeight;
	D.VOID_AREA = VOID_AREA;

	/** Monta salas e corredores. Devolve null quando alguma ligação obrigatória não coube. */
	D.carveWorld = function (plan, type, rng) {
		const world = new World(plan, type, rng.int(1, 1 << 30));
		plan.rooms.forEach((room, id) => world.carveRoom(room, id));
		const order = plan.links.map((link, i) => [link, i]).sort((p, q) => (q[0].required - p[0].required) || plan.distance(p[0].a, p[0].b) - plan.distance(q[0].a, q[0].b));
		const kept = [];
		for (const [link] of order) {
			if (world.connect(link, kept.length)) kept.push(link);
			else if (link.required) return { failed: link };
		}
		plan.links = kept;
		for (const v of plan.voids) world.carveVoid(v);
		for (const link of kept) if (link.path) world.carveCorridor({ cells: link.path }, -(link.index + 1));
		return { world };
	};
})();
