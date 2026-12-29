(function () {
	const D = globalThis.Dungeon;
	const B = D.Blocks;
	const { Volume, smooth, limb, ball } = D.PortalKit;
	const { abs, hypot, max, min, round, floor, ceil, sin, PI } = Math;
	const WALL = 3, BOSS = 22, PASS = 4.6;

	// Cada área encosta na anterior. A última é a arena do chefe.
	const ROUTES = { 4: [[0, 0], [1, 0], [1, 1], [0, 1]], 6: [[0, 0], [1, 0], [2, 0], [2, 1], [1, 1], [0, 1]] };

	function route(count, rng) {
		const cells = ROUTES[count];
		const wide = max(...cells.map((c) => c[0])), deep = max(...cells.map((c) => c[1]));
		const [a, b, c] = [rng.chance(0.5), rng.chance(0.5), rng.chance(0.5)];
		return cells.map(([x, z]) => {
			const p = [a ? wide - x : x, b ? deep - z : z];
			return c ? p.reverse() : p;
		});
	}

	const segment = (x, z, a, b) => {
		const dx = b[0] - a[0], dz = b[1] - a[1];
		const t = D.clamp(((x - a[0]) * dx + (z - a[1]) * dz) / (dx * dx + dz * dz || 1), 0, 1);
		return hypot(x - a[0] - dx * t, z - a[1] - dz * t);
	};

	/** Distância até a parede de uma sala, negativa por dentro. */
	const wallDistance = (room, dx, dz) => {
		const ax = abs(dx), az = abs(dz);
		if (room.shape === 'circle') return hypot(dx, dz) - room.rx - 0.3;
		const flat = max(ax - room.rx, az - room.rz);
		return room.shape === 'oct' ? max(flat, (ax + az - (room.rx + room.rz) * 0.72) * 0.7071) : flat;
	};

	/** Terreno contínuo com construções dentro. As áreas são salas sem porta; as construções trancam quem entra. */
	class Land {
		constructor(type, rng) {
			this.type = type;
			this.rule = type.land;
			this.rng = rng;
			this.marks = [];
			for (let t = 0; t < 60; t++) {
				this.marks = [];
				this.short = false;
				this.layout(rng.fork(`planta${t}`));
				if (!this.short) break;
			}
			this.world = new D.World(this.plan, type, rng.int(1, 1 << 30));
			this.seed = this.world.seed;
			this.paint = Object.assign(Object.create(Volume.prototype), { o: [0, 0, 0], nx: this.world.nx, ny: this.world.ny, nz: this.world.nz, layer: this.world.layer, block: this.world.block, meta: this.world.meta, lamps: [] });
			for (const mark of this.marks) mark.x = this.zones[mark.zone].x + mark.dx, mark.z = this.zones[mark.zone].z + mark.dz;
		}

		layout(rng) {
			const { rule } = this;
			const plan = this.plan = { rooms: [], links: [], voids: [], sky: rule.sky, margin: 26, above: rule.above, below: rule.below ?? 16, wild: true };
			const cells = route(rule.areas + 1, rng);
			this.zones = cells.map(([x, z], k) => {
				const last = k === rule.areas;
				const r = last ? BOSS : rule.radius;
				const zone = { x: x * rule.cell, y: k * (rule.rise ?? 3), z: z * rule.cell, rx: r, rz: r, h: last ? rule.arena ?? 22 : 20, size: last ? 'B' : 'L', shape: last ? 'circle' : 'rect', ceiling: 'flat', tag: `área ${k + 1}`, zone: k, wild: !last, open: true };
				zone.id = plan.rooms.push(zone) - 1;
				return zone;
			});
			plan.boss = this.zones.at(-1).id;
			this.passes = this.zones.slice(1).map((b, k) => ({ a: this.zones[k], b, dir: D.DIRS.findIndex(([dx, dz]) => dx === Math.sign(b.x - this.zones[k].x) && dz === Math.sign(b.z - this.zones[k].z)) }));
			this.blocked = (rule.blocked ?? []).map(([x, z, r]) => {
				const xs = this.zones.map((q) => q.x), zs = this.zones.map((q) => q.z);
				return { zone: 0, dx: D.lerp(min(...xs), max(...xs), x) - this.zones[0].x, dz: D.lerp(min(...zs), max(...zs), z) - this.zones[0].z, r };
			});
			this.marks.push(...this.blocked);

			const taken = this.blocked.map((b) => ({ x: this.zones[0].x + b.dx, z: this.zones[0].z + b.dz, foot: b.r }));
			for (let k = 0; k < rule.areas; k++) {
				let spots = null;
				for (let t = 0; t < 80 && !spots; t++) spots = this.settle(rng, k, [...taken]);
				if (!spots) {
					this.short = true;
					return;
				}
				for (const spot of spots) {
					taken.push(spot);
					if (spot.kind === 'chegada') plan.entrance = this.addRoom(spot, 0, { r: 6, h: 9, shape: 'circle', open: true, tag: 'chegada' });
					else if (spot.kind === 'marco') this.marks.push({ zone: k, dx: spot.x - this.zones[k].x, dz: spot.z - this.zones[k].z, foot: spot.foot, build: rule.marks[k % rule.marks.length][0], r: spot.foot });
					else this.addRoom(spot, k, spot);
				}
			}
		}

		/** Acomoda tudo o que uma área precisa, do maior para o menor. */
		settle(rng, k, taken) {
			const { rule } = this;
			const wanted = [{ kind: 'marco', foot: rule.marks[k % rule.marks.length][1] }];
			if (!k) wanted.push({ kind: 'chegada', foot: 9, away: this.zones[1] });
			for (let n = 0; n < rule.places; n++) {
				const style = rng.pick(rule.styles[k % rule.styles.length]), size = n < 2 ? 'L' : rng.chance(0.4) ? 'L' : 'M';
				const r = size === 'L' ? rng.int(9, 11) : 7, extra = D.VastStyles[style].extra ?? 0;
				wanted.push({ kind: 'casa', r, h: size === 'L' ? 11 : 8, size, style, extra, foot: r + WALL + extra, shape: D.VastStyles[style].shape ?? rng.pick(['circle', 'oct', 'rect']) });
			}
			const found = [];
			for (const need of wanted.sort((a, b) => !!b.away - !!a.away || b.foot - a.foot)) {
				const spot = this.place(rng, k, { foot: need.foot, away: need.away, taken, tries: 200 });
				if (!spot) return null;
				found.push({ ...need, x: spot.x, z: spot.z });
			}
			return found;
		}

		addRoom(spot, zone, { r, h, size = 'M', shape, style = null, extra = 0, foot = r + 3, open = false, tag = style }) {
			const { rooms } = this.plan;
			const home = this.zones[zone];
			const [dx, dz] = [home.x - spot.x, home.z - spot.z];
			const dir = abs(dx) > abs(dz) ? (dx > 0 ? 0 : 2) : dz > 0 ? 1 : 3;
			const room = { x: spot.x, y: home.y, z: spot.z, rx: r, rz: r, h, size, shape, ceiling: shape === 'circle' && !open ? 'dome' : 'flat', style, extra, foot, open, tag, dir, zone };
			room.id = rooms.push(room) - 1;
			return room.id;
		}

		/** Procura um lugar vago na área, fora dos caminhos que ligam uma área à outra. */
		place(rng, k, { foot, taken, tries = 300, away = null }) {
			const zone = this.zones[k];
			const reach = zone.rx - foot - 4;
			const lines = this.passes.filter((p) => p.a === zone || p.b === zone).map((p) => {
				const [dx, dz] = D.DIRS[p.dir], side = p.a === zone ? 1 : -1;
				return [16, 0].map((back) => [zone.x + dx * side * (zone.rx - back), zone.z + dz * side * (zone.rx - back)]);
			});
			let best = null;
			for (let t = 0; t < tries; t++) {
				const x = zone.x + rng.int(-reach, reach), z = zone.z + rng.int(-reach, reach);
				if (((x - zone.x) ** 4 + (z - zone.z) ** 4) ** 0.25 > zone.rx - foot - 4) continue;
				if (lines.some(([a, b]) => segment(x, z, a, b) < foot + 4) || hypot(x - zone.x, z - zone.z) < foot + 15) continue;
				if (taken.some((q) => hypot(q.x - x, q.z - z) < q.foot + foot + 6)) continue;
				const score = away ? hypot(away.x - x, away.z - z) : 0;
				if (!best || score > best.score) best = { x, z, foot, score };
				if (!away) break;
			}
			if (best) taken.push(best);
			return best;
		}

		column(x, z) {
			return x + z * this.world.nx;
		}

		/** Até onde vai cada área: negativo por dentro, positivo na rocha ou no vazio. */
		borders() {
			const { world: { nx, nz }, zones, passes, blocked, seed } = this;
			this.edge = new Float32Array(nx * nz);
			this.owner = new Uint8Array(nx * nz);
			for (const pass of passes) {
				const [dx] = D.DIRS[pass.dir];
				const far = dx ? abs(pass.b.x - pass.a.x) : abs(pass.b.z - pass.a.z);
				const last = pass.b.id === this.plan.boss;
				pass.end = far - pass.b.rx;
				pass.at = last ? pass.end - 6 : round((pass.a.rx + pass.end) / 2);
				pass.far = far;
			}
			const keep = [...this.plan.rooms.filter((q) => q.foot), ...this.marks.filter((m) => m.build)];
			for (let z = 0; z < nz; z++) for (let x = 0; x < nx; x++) {
				let e = Infinity, near = Infinity, owner = 0;
				const rough = (D.noise(x / 15, 1, z / 15, seed) - 0.5) * 13;
				for (const [k, zone] of zones.entries()) {
					const dx = abs(x - zone.x), dz = abs(z - zone.z);
					const d = zone.wild ? (dx ** 4 + dz ** 4) ** 0.25 - zone.rx + 3 + rough : hypot(dx, dz) - zone.rx - 0.3;
					e = min(e, d);
					if (zone.wild && d < near) near = d, owner = k;
				}
				for (const p of keep) e = min(e, hypot(x - p.x, z - p.z) - p.foot - 5);
				for (const b of blocked) e = max(e, b.r + rough * 0.4 - hypot(x - b.x, z - b.z));
				for (const pass of passes) e = min(e, segment(x, z, [pass.a.x, pass.a.z], [pass.b.x, pass.b.z]) - PASS);
				const c = this.column(x, z);
				this.edge[c] = e;
				this.owner[c] = owner;
			}
		}

		/** Altura do chão: morros suaves, terraços planos sob as construções e estradas sem degrau alto. */
		heights() {
			const { world: { nx, nz }, zones, rule, plan, seed } = this;
			const shore = (zone) => (rule.liquid === 'lava' ? zone.y - (rule.deep ?? 2) : 0);
			const ground = new Float32Array(nx * nz), relief = new Float32Array(nx * nz);
			for (let z = 0; z < nz; z++) for (let x = 0; x < nx; x++) {
				let sum = 0, weight = 0;
				for (const zone of zones) {
					const w = 1 / max(1, hypot(x - zone.x, z - zone.z)) ** 6;
					sum += zone.y * w, weight += w;
				}
				const c = this.column(x, z);
				const hills = (D.noise(x / 27, 0, z / 27, seed + 1) - 0.5) * 2 * (rule.hills ?? 4) + (D.noise(x / 9, 0, z / 9, seed + 2) - 0.5) * (rule.bumps ?? 1.4);
				const inside = smooth(1, -7, this.edge[c]);
				ground[c] = max(sum / weight + hills * inside, rule.liquid ? zones[this.owner[c]].y - (rule.deep ?? 2) : 0);
				relief[c] = sum / weight + (hills + (rule.relief?.(this, x, z, this.owner[c]) ?? 0)) * inside;
			}

			const pads = this.pads = [];
			const pad = (x, z, r, y) => (pads.push({ x, z, r, y }), y);
			for (const room of plan.rooms) if (!room.wild) room.y = pad(room.x, room.z, room.id === plan.boss ? room.rx + 2 : room.foot + 1, room.id === plan.boss ? room.y : round(ground[this.column(room.x, room.z)]));
			for (const zone of zones) if (zone.wild) zone.hub = pad(zone.x, zone.z, 4, round(ground[this.column(zone.x, zone.z)]));
			for (const mark of this.marks) if (mark.build) mark.y = pad(mark.x, mark.z, mark.foot, round(ground[this.column(mark.x, mark.z)]));

			const away = this.roadDistance = new Float32Array(nx * nz).fill(99);
			this.roads = [];
			const road = (from, to, wiggle = 1) => {
				const long = hypot(to[0] - from[0], to[1] - from[1]);
				const [ux, uz] = [(to[0] - from[0]) / long, (to[1] - from[1]) / long], phase = this.rng.range(0, 50);
				const line = [];
				for (let s = 0; s <= long; s += 0.8) {
					const bend = (D.noise(s / 13, phase, 0, seed + 4) - 0.5) * min(20, long * 0.45) * sin(s / long * PI) * wiggle;
					let x = from[0] + ux * s - uz * bend, z = from[1] + uz * s + ux * bend;
					for (const p of pads) {
						const d = hypot(x - p.x, z - p.z), keep = p.r + 2.5;
						if (p.r > 5 && d < keep && hypot(from[0] - p.x, from[1] - p.z) > keep && hypot(to[0] - p.x, to[1] - p.z) > keep) x = p.x + (x - p.x) / (d || 1) * keep, z = p.z + (z - p.z) / (d || 1) * keep;
					}
					line.push([x, z]);
				}
				this.roads.push(line);
				for (const [x, z] of line) for (let dz = -7; dz <= 7; dz++) for (let dx = -7; dx <= 7; dx++) {
					const cx = floor(x) + dx, cz = floor(z) + dz;
					if (cx < 0 || cz < 0 || cx >= nx || cz >= nz) continue;
					const c = this.column(cx, cz), d = hypot(cx + 0.5 - x, cz + 0.5 - z);
					away[c] = min(away[c], d);
				}
			};
			const strips = [];
			for (const pass of this.passes) {
				const { a, b, dir, at } = pass, [dx, dz] = D.DIRS[dir];
				const last = b.id === plan.boss;
				pass.y = last ? b.y : max(round((a.hub + b.hub) / 2), shore(a), shore(b));
				pass.x = a.x + dx * at, pass.z = a.z + dz * at;
				strips.push(pass);
				road([a.x + 0.5, a.z + 0.5], [pass.x + 0.5 - dx * 8, pass.z + 0.5 - dz * 8], last ? 0.3 : 0.7);
				if (!last) road([pass.x + 0.5 + dx * 8, pass.z + 0.5 + dz * 8], [b.x + 0.5, b.z + 0.5], 0.7);
			}
			for (const room of plan.rooms) {
				if (room.wild || room.id === plan.boss) continue;
				const zone = zones[room.zone], [dx, dz] = D.DIRS[room.dir];
				room.door = room.open ? 0 : this.doorway(room);
				const reach = room.open ? 2 : room.door + WALL + room.extra + 2;
				road([room.x + dx * reach + 0.5, room.z + dz * reach + 0.5], [zone.x + 0.5, zone.z + 0.5]);
			}

			const strip = (x, z) => strips.find((pass) => {
				const [dx, dz] = D.DIRS[pass.dir];
				return abs((x - pass.x) * dx + (z - pass.z) * dz) <= 9 && abs((x - pass.x) * dz + (z - pass.z) * dx) < 7;
			});
			const fixed = new Uint8Array(nx * nz), level = ground.slice(), wide = [];
			for (let z = 1; z < nz - 1; z++) for (let x = 1; x < nx - 1; x++) {
				const c = this.column(x, z), pass = strip(x, z), p = pass ?? pads.find((q) => hypot(x - q.x, z - q.z) <= q.r + 1);
				if (p) fixed[c] = 1, level[c] = p.y;
				else if (away[c] < 7) wide.push(c);
			}
			// A estrada encosta em tudo o que é plano e se alisa entre um ponto e outro, mesmo onde duas se cruzam.
			for (let t = 0; t < 90; t++) for (const c of wide) level[c] = (level[c - 1] + level[c + 1] + level[c - nx] + level[c + nx]) * 0.2475 + ground[c] * 0.01;

			const height = this.height = new Int16Array(nx * nz);
			for (let z = 0; z < nz; z++) for (let x = 0; x < nx; x++) {
				const c = this.column(x, z);
				let h = away[c] < 7 ? D.lerp(level[c], relief[c], smooth(2, 7, away[c])) : relief[c];
				if (!fixed[c] && away[c] > 2.6) for (const p of pads) {
					const d = hypot(x - p.x, z - p.z);
					if (d < p.r + 7) h = D.lerp(p.y, h, smooth(p.r + 1, p.r + 7, d));
				}
				height[c] = round(fixed[c] ? level[c] : away[c] < 4 ? max(h, shore(zones[this.owner[c]])) : h);
			}
			for (let moved = 1, t = 0; moved && t < 40; t++) for (let z = (moved = 0, 1); z < nz - 1; z++) for (let x = 1; x < nx - 1; x++) {
				const c = this.column(x, z);
				if (away[c] > 2.6) continue;
				for (const n of [c - 1, c + 1, c - nx, c + nx]) if (away[n] <= 2.6 && !fixed[n] && height[c] - height[n] > 1) height[n] = height[c] - 1, moved++;
			}
		}

		/** Passos do centro da sala até a parede, na direção da porta. */
		doorway(room) {
			const [dx, dz] = D.DIRS[room.dir];
			let step = 1;
			while (D.insideRoom(room, dx * step, dz * step) || [-1, 1].some((s) => D.insideRoom(room, dx * step + dz * s, dz * step + dx * s))) step++;
			return step;
		}

		/** Bloqueia trechos para a mata e as ruínas não caírem em cima de estrada nem de construção. */
		reserve() {
			const { world: { nx, nz } } = this;
			this.busy = new Uint8Array(nx * nz);
			for (let c = 0; c < this.busy.length; c++) if (this.roadDistance[c] < 2.8) this.busy[c] = 1;
			for (const p of this.pads) this.hold(p.x, p.z, p.r + 1);
			for (const pass of this.passes) this.hold(pass.x, pass.z, 11);
		}

		hold(x, z, r) {
			const { nx, nz } = this.world;
			for (let dz = -ceil(r); dz <= r; dz++) for (let dx = -ceil(r); dx <= r; dx++) {
				const cx = round(x) + dx, cz = round(z) + dz;
				if (cx >= 0 && cz >= 0 && cx < nx && cz < nz && hypot(dx, dz) <= r) this.busy[this.column(cx, cz)] = 1;
			}
		}

		free(x, z, r) {
			const { nx, nz } = this.world;
			for (let dz = -ceil(r); dz <= r; dz++) for (let dx = -ceil(r); dx <= r; dx++) {
				const cx = round(x) + dx, cz = round(z) + dz;
				if (cx < 2 || cz < 2 || cx > nx - 3 || cz > nz - 3 || (hypot(dx, dz) <= r && this.busy[this.column(cx, cz)])) return false;
			}
			return true;
		}

		heightAt(x, z) {
			return this.height[this.column(round(x), round(z))];
		}

		/** Espalha coisas numa malha irregular. `rim` diz até que distância da borda elas podem chegar. */
		scatter(label, spacing, r, visit, { rim = -2, far = 0, chance = 1 } = {}) {
			const { nx, nz } = this.world;
			const rng = this.rng.fork(label);
			for (let gz = 3; gz < nz - 3; gz += spacing) for (let gx = 3; gx < nx - 3; gx += spacing) {
				const x = floor(gx + rng.range(0, spacing)), z = floor(gz + rng.range(0, spacing)), roll = rng.next();
				if (x > nx - 4 || z > nz - 4 || roll > chance) continue;
				const c = this.column(x, z), e = this.edge[c];
				if (e > rim || e < far - 999 || !this.free(x, z, r)) continue;
				if (visit(x, this.height[c], z, rng, this.owner[c], e) !== false) this.hold(x, z, r);
			}
		}

		/** Vegetação rasteira: uma chance por coluna. */
		carpet(visit) {
			const { world, height, edge, owner, roadDistance } = this;
			const { nx, nz } = world;
			for (let z = 2; z < nz - 2; z++) for (let x = 2; x < nx - 2; x++) {
				const c = this.column(x, z), y = height[c];
				if (edge[c] > 0 || roadDistance[c] < 1.8 || !B.solid(world.get(x, y - 1, z)) || world.get(x, y, z) !== B.AIR) continue;
				const id = visit(x, y, z, owner[c], D.noise(x / 6, 2, z / 6, this.seed + 8), D.cellNoise(x, 7, z, this.seed));
				if (id) world.set(x, y, z, id);
			}
		}

		pick(entries, x, y, z) {
			return this.world.pickMaterial(entries, x, y, z);
		}

		// Blocos

		terrain() {
			const { world, rule, height, edge, owner, zones, roadDistance } = this;
			const { nx, nz, ny, layer, block } = world;
			const mode = rule.mode;
			block.fill(mode === 'corpo' ? B.VOID : B.AIR);
			const skin = rule.skin;
			const level = (k) => zones[k].y - (rule.deep ?? 2);
			if (mode === 'vale') for (let c = 0; c < height.length; c++) {
				const e = edge[c];
				if (e <= 0) continue;
				const x = c % nx, z = floor(c / nx);
				height[c] = min(ny - 4, height[c] + (rule.jump ?? 7) + round(smooth(0, 13, e) * (rule.tall ?? 26) * (0.75 + D.noise(x / 11, 3, z / 11, this.seed + 5) * 0.5)));
			}
			for (let z = 1; z < nz - 1; z++) for (let x = 1; x < nx - 1; x++) {
				const c = this.column(x, z), e = edge[c], k = owner[c], top = height[c];
				const zone = skin[k % skin.length];
				if (mode === 'vazio') {
					if (e > 0) continue;
					const deep = 3 + round(smooth(0, -26, e) * 20 * (0.5 + D.noise(x / 8, 5, z / 8, this.seed + 6)) + D.noise(x / 3, 6, z / 3, this.seed) * 3);
					for (let y = max(1, top - deep); y < top; y++) block[c + y * layer] = B.get(this.pick(top - 1 - y > 2 ? zone.rock : top - 1 - y ? zone.sub : roadDistance[c] < 1.8 ? zone.road : zone.top, x, y, z));
					continue;
				}
				if (mode === 'corpo') {
					if (e > 0) continue;
					const roof = min(ny - 3, zones[k].y + 9 + round(smooth(0, -20, e) * (rule.tall ?? 26) + D.noise(x / 9, 8, z / 9, this.seed + 7) * 6));
					for (let y = top; y < roof; y++) block[c + y * layer] = B.AIR;
				}
				let low = top;
				for (const n of [c - 1, c + 1, c - nx, c + nx]) low = min(low, mode === 'corpo' && edge[n] > 0 ? top : height[n]);
				for (let y = max(1, low - 3); y < top; y++) {
					const depth = top - 1 - y;
					const material = e > 0.5 ? (depth ? zone.cliff : zone.peak ?? zone.cliff) : depth > 2 ? zone.rock : depth ? zone.sub : roadDistance[c] < 1.8 ? zone.road : zone.top;
					block[c + y * layer] = B.get(this.pick(material, x, y, z));
				}
				if (rule.liquid && e <= 0) for (let y = top; y < level(k); y++) block[c + y * layer] = B.get(rule.liquid);
			}
			if (rule.ceiling) for (let c = 0; c < layer; c++) block[c + (ny - 3) * layer] = B.get(rule.ceiling);
		}

		/** Cada coluna pertence à área mais próxima; as construções tomam só o próprio interior. */
		claim() {
			const { world, owner, zones, plan } = this;
			const { area, layer, ny } = world;
			for (let y = 0; y < ny; y++) for (let c = 0; c < layer; c++) area[c + y * layer] = zones[owner[c]].id + 1;
			for (const room of plan.rooms) {
				if (room.wild) continue;
				const grow = room.open ? 0 : WALL + 1;
				world.eachColumn(room, grow, (dx, dz) => {
					const inner = D.insideRoom(room, dx, dz);
					for (let y = -4; y <= room.h + 3; y++) if (world.has(room.x + dx, room.y + y, room.z + dz)) area[world.at(room.x + dx, room.y + y, room.z + dz)] = inner && y >= 0 ? room.id + 1 : 0;
				});
			}
		}

		// Construções

		raise(room) {
			const { world, paint, type: { theme } } = this;
			const style = D.VastStyles[room.style], far = room.foot + 2, top = room.y + room.h;
			const wall = (x, y, z) => this.pick(style.wall?.(theme) ?? theme.wall, x, y, z);
			style.mass?.(this, room, paint);
			for (let dz = -far; dz <= far; dz++) for (let dx = -far; dx <= far; dx++) {
				const d = wallDistance(room, dx, dz), x = room.x + dx, z = room.z + dz;
				if (d > WALL) continue;
				const inner = D.insideRoom(room, dx, dz);
				const roof = inner ? room.y + D.ceilingHeight(room, dx, dz) : room.y;
				for (let y = room.y - 5; y < top + 2; y++) {
					if (inner && y >= room.y && y < roof) world.set(x, y, z, B.AIR);
					else if (inner && y === room.y - 1) world.set(x, y, z, this.pick(theme.floor, x, y, z));
					else world.set(x, y, z, !inner && y < room.y + 2 && theme.base ? this.pick(theme.base, x, y, z) : wall(x, y, z));
				}
			}
			style.roof?.(this, room, paint, wall, wallDistance);
			this.openDoor(room);
		}

		openDoor(room) {
			const { world, type: { theme } } = this;
			const [dx, dz] = D.DIRS[room.dir], [sx, sz] = [abs(dz), abs(dx)];
			const last = room.door + WALL + room.extra + 1;
			const cells = [];
			for (let s = room.door; s <= last; s++) {
				const x = room.x + dx * s, z = room.z + dz * s;
				for (let w = -2; w <= 2; w++) for (let h = -1; h <= 4; h++) {
					const frame = abs(w) === 2 || h === 4;
					if (frame && (s !== room.door + WALL || h < 0)) continue;
					world.set(x + sx * w, room.y + h, z + sz * w, h < 0 ? this.pick(theme.path ?? theme.floor, x + w, 0, z) : frame ? theme.accent : B.AIR);
				}
				cells.push([x, room.y, z, (room.dir + 2) % 4]);
			}
			room.path = cells.reverse();
		}

		/** Portão entre duas áreas: sete blocos de vão e nove de altura, para combinar com o portal de fora. */
		gateway(pass) {
			const { world, type: { theme }, rule } = this;
			const [dx, dz] = D.DIRS[pass.dir], [sx, sz] = [abs(dz), abs(dx)];
			const spot = (a, w) => [pass.x + dx * a + sx * w, pass.z + dz * a + sz * w];
			for (let a = -3; a <= 3; a++) for (let w = -10; w <= 10; w++) {
				const crown = 15 - round(abs(w) * 0.35) + (abs(a) < 2 ? 2 : 0) + (abs(w) === 5 ? 4 : 0);
				const [x, z] = spot(a, w);
				for (let h = rule.mode === 'vazio' ? -9 + abs(w >> 1) : -4; h < crown; h++) {
					const hole = abs(w) <= 3 && h >= 0 && h < 9;
					const trim = abs(w) <= 4 && h >= 0 && h < 10 && abs(a) === 3;
					world.set(x, pass.y + h, z, hole ? B.AIR : h === -1 && abs(w) <= 4 ? this.pick(theme.path ?? theme.floor, x, 0, z) : trim || h === crown - 1 ? theme.accent : this.pick(theme.wall, x, pass.y + h, z));
				}
			}
			for (const side of [-1, 1]) for (const w of [-6, 6]) {
				const [x, z] = spot(side * 4, w);
				for (let h = -3; h < 4; h++) world.set(x, pass.y + h, z, theme.pillar);
				world.set(x, pass.y + 4, z, rule.flame ?? 'campfire');
			}
			const cells = [];
			for (let a = -8; a <= 8 && (pass.b.wild || pass.at + a < pass.far - BOSS); a++) {
				const [x, z] = spot(a, 0);
				cells.push([x, pass.y, z, pass.dir]);
			}
			const wide = (a) => {
				const list = [];
				for (let h = 0; h < 9; h++) for (let w = -3; w <= 3; w++) list.push([spot(a, w)[0], pass.y + h, spot(a, w)[1]]);
				[list[3], list[4]] = [list[4], list[3]];
				return list;
			};
			return { cells, gates: [{ cells: wide(-1), dir: pass.dir }, { cells: wide(1), dir: pass.dir }] };
		}

		posts() {
			const { rule, paint } = this;
			for (const line of this.roads) for (let i = 14, side = 1; i < line.length - 10; i += rule.postStep ?? 24, side *= -1) {
				const [x, z] = line[i], [ax, az] = line[i + 1];
				const px = floor(x - (az - z) / 0.8 * 3.4 * side), pz = floor(z + (ax - x) / 0.8 * 3.4 * side);
				if (!this.free(px, pz, 0) || this.edge[this.column(px, pz)] > -2) continue;
				rule.post(paint, px, this.heightAt(px, pz), pz, this);
				this.hold(px, pz, 1);
			}
		}

		/** Raiz e galho não fecham estrada: a trilha passa por baixo. */
		clearRoads() {
			const { world, height, roadDistance, edge } = this;
			const houses = this.plan.rooms.filter((room) => room.style);
			for (let c = 0; c < height.length; c++) {
				if (roadDistance[c] >= 1.7 || edge[c] > 0) continue;
				const x = c % world.nx, z = floor(c / world.nx);
				if (houses.some((room) => hypot(room.x - x, room.z - z) < room.foot)) continue;
				for (let y = height[c]; y < height[c] + 4; y++) world.block[c + y * world.layer] = B.AIR;
			}
		}

		/** No corpo, tudo em volta do ar vira carne ou osso. */
		seal() {
			const { world, rule, owner } = this;
			const { block, layer, nx, ny } = world;
			const steps = [1, -1, nx, -nx, layer, -layer];
			const shell = [];
			for (let i = layer; i < block.length - layer; i++) if (block[i] === B.AIR) for (const step of steps) if (!block[i + step]) shell.push(i + step);
			for (const i of shell) {
				if (block[i]) continue;
				const c = i % layer, y = floor(i / layer), skin = rule.skin[owner[c] % rule.skin.length];
				block[i] = B.get(this.pick(skin.cliff, c % nx, y, floor(c / nx)));
			}
			world.ny = ny;
		}

		/** Onde fica a criatura do portal: no meio do mapa ou em volta da arena do chefe. */
		giant() {
			const { zones, rule: { giant }, passes } = this;
			const mid = (key) => (min(...zones.map((q) => q[key])) + max(...zones.map((q) => q[key]))) / 2;
			const { at, up, portal } = giant, boss = zones.at(-1), [dx, dz] = D.DIRS[passes.at(-1).dir];
			if (at === 'meio') return { portal, x: mid('x'), y: zones[0].y + up, z: mid('z'), yaw: 0 };
			const back = at === 'fundo' ? BOSS + 13 : 0;
			return { portal, x: boss.x + 0.5 + dx * back, y: boss.y + up, z: boss.z + 0.5 + dz * back, yaw: Math.atan2(-dx, -dz) };
		}

		/** Portas: uma por construção, e um portão trancado entre cada área e a seguinte. */
		connect() {
			const { plan, zones } = this;
			for (const zone of zones) if (zone.wild) zone.y = zone.hub;
			const link = (a, b, extra) => {
				const made = { a, b, required: true, index: plan.links.length, lock: null, ...extra };
				if (made.gates) made.gates[0].room = a, made.gates[1].room = b;
				plan.links.push(made);
				for (const id of [a, b]) (plan.rooms[id].links ??= []).push(made.index);
				return made;
			};
			for (const pass of this.passes) link(pass.a.id, pass.b.id, { ...pass.way, path: pass.way.cells, pass: true });
			for (const room of plan.rooms) {
				if (room.wild || room.id === plan.boss) continue;
				if (room.open) {
					link(zones[room.zone].id, room.id);
					continue;
				}
				const inner = room.path.at(-2), outer = room.path.at(-3);
				link(zones[room.zone].id, room.id, { path: room.path, gates: [outer, inner].map((cell) => ({ cells: this.world.gateCells(cell), dir: cell[3] })) });
			}
		}
	}

	const DUELS = ['totens', 'defesa', 'sobreviver', 'minichefe', 'ritual', 'fenda', 'almas', 'horda'];

	/** A chave do próximo portão está em uma construção da área. Os selos do chefe ficam em áreas diferentes. */
	D.vastMission = function (land, rarity, rng) {
		const { plan, zones } = land;
		const { rooms, links } = plan;
		const areas = zones.filter((z) => z.wild);
		const duels = rng.shuffle(DUELS);
		const seals = [];
		const spare = ['tesouro', 'altar', 'mercador', 'elite', 'sequencia', 'horda', 'tochas', 'armadilhas', 'elite', 'blocos', 'horda', 'mercador', 'sobreviver', 'elite', 'tesouro', 'totens', 'horda', 'ritual'];
		for (const room of rooms) room.depth = room.wild ? room.zone * 2 + 1 : room.id === plan.boss ? areas.length * 2 + 1 : room.zone * 2 + 2, room.reward = null;
		rooms[plan.entrance].kind = 'entrada', rooms[plan.entrance].depth = 0;
		rooms[plan.boss].kind = 'chefe';
		areas.forEach((zone, k) => {
			zone.kind = 'campo';
			const gate = links.find((l) => l.pass && l.a === zone.id);
			const [gx, , gz] = gate.path[0];
			const free = rooms.filter((r) => r.zone === k && r.style).sort((a, b) => hypot(b.x - gx, b.z - gz) - hypot(a.x - gx, a.z - gz));
			const take = (test = () => true) => free.splice(max(0, free.findIndex(test)), 1)[0];
			if (k < areas.length - 1) {
				const holder = take((r) => r.size === 'L');
				const key = D.Keys[k % D.Keys.length];
				Object.assign(gate, { lock: 'key', key });
				Object.assign(holder, { kind: duels[k % duels.length], holds: { key }, reward: 'key' });
			} else {
				gate.lock = 'boss';
			}
			if (k >= areas.length - rarity.seals) {
				const spot = take((r) => r.size === 'L');
				Object.assign(spot, { kind: 'selo', reward: 'seal' });
				seals.push(spot.id);
			}
			if (free.length) take((r) => r.size === 'M').kind = 'fonte';
			for (const room of free) room.kind = spare.splice(spare.findIndex((kind) => room.size === 'L' || kind !== 'elite'), 1)[0] ?? 'horda';
		});
		links.find((l) => l.lock === 'boss').seals = seals.length;
		const cycle = rng.shuffle(['blessing', 'coins', 'potion', 'blessing', 'loot']);
		rooms.filter((r) => r.style && !r.reward && D.RoomKinds[r.kind].heat >= 0 && r.kind !== 'tesouro').forEach((room, k) => {
			room.reward = room.kind === 'elite' ? (k % 2 ? 'loot' : 'blessing') : k === 0 ? 'blessing' : cycle[k % cycle.length];
		});
		plan.mission = { seals, locks: links.filter((l) => l.lock === 'key'), shortcuts: [] };
		return plan.mission;
	};

	/** Baús longe das estradas e bandos que dormem até alguém chegar perto. */
	function hide(land, rng) {
		const { world, zones, plan, roadDistance } = land;
		const seen = D.walk(world);
		const { nx, nz } = world;
		world.packs = [];
		const gates = land.passes.flatMap((p) => [[p.a, 1], [p.b, -1]].map(([zone, side]) => [zone.x + D.DIRS[p.dir][0] * side * zone.rx, zone.z + D.DIRS[p.dir][1] * side * zone.rx]));
		zones.filter((z) => z.wild).forEach((zone, k) => {
			const spots = [];
			for (let t = 0; t < 900; t++) {
				const x = zone.x + rng.int(-zone.rx, zone.rx), z = zone.z + rng.int(-zone.rx, zone.rx);
				if (x < 2 || z < 2 || x > nx - 3 || z > nz - 3) continue;
				const c = land.column(x, z), y = land.height[c];
				if (land.owner[c] !== k || land.edge[c] > -3 || !seen[world.at(x, y, z)] || plan.rooms.some((r) => !r.wild && hypot(r.x - x, r.z - z) < (r.foot ?? r.rx) + 5)) continue;
				spots.push([x, y, z, roadDistance[c], min(...gates.map((g) => hypot(g[0] - x, g[1] - z)))]);
			}
			const chosen = [];
			const apart = ([x, , z], d) => chosen.every((q) => hypot(q[0] - x, q[2] - z) > d);
			for (let n = 0; n < 2; n++) {
				const spot = spots.filter((s) => s[3] > 6 && apart(s, 22) && D.DIRS.every(([dx, dz]) => seen[world.at(s[0] + dx, s[1], s[2] + dz)])).sort((a, b) => D.cellNoise(a[0], n, a[2], land.seed) - D.cellNoise(b[0], n, b[2], land.seed))[0];
				if (!spot) break;
				chosen.push(spot);
				world.props.push({ id: world.props.length, type: 'bau', room: zone.id, x: spot[0], y: spot[1], z: spot[2], hp: 0, maxHp: 0, solid: true, loot: 'segredo' });
			}
			for (const spot of spots) {
				if (world.packs.filter((p) => p.room === zone.id).length >= (land.rule.packs ?? 6)) break;
				if (spot[4] > 30 && apart(spot, 17)) chosen.push(spot), world.packs.push({ room: zone.id, x: spot[0], y: spot[1], z: spot[2] });
			}
		});
	}

	/** Casas onde alguém pode cair e de onde não volta. Lava e vazio ficam de fora: ali a pessoa morre e recomeça. */
	D.vastTraps = function (world) {
		const { block, layer, nx } = world, lava = B.get('lava'), water = B.get('water');
		const reached = D.walk(world), queue = [], fallen = [], back = new Map();
		for (let i = 0; i < reached.length; i++) if (reached[i]) queue.push(i);
		const free = (i) => block[i] !== 0 && !B.solid(block[i]);
		const known = reached.slice();
		for (let head = 0; head < queue.length; head++) {
			const i = queue[head], wet = block[i] === water, firm = wet || B.solid(block[i - layer]);
			if (i < 2 * layer || block[i] === lava) continue;
			const next = [];
			if (free(i - layer)) next.push(i - layer);
			if (wet && free(i + 2 * layer)) next.push(i + layer);
			if (firm) for (const [dx, dz] of D.DIRS) {
				const j = i + dx + dz * nx;
				if (!free(j + layer)) continue;
				if (free(j)) next.push(j);
				if (free(i + 2 * layer) && free(j + 2 * layer)) next.push(j + layer);
			}
			for (const j of next) {
				if (!known[j]) known[j] = 1, queue.push(j), fallen.push(j);
				if (!reached[i]) back.has(j) ? back.get(j).push(i) : back.set(j, [i]);
			}
		}
		const safe = reached.slice(), out = [...back.keys()].filter((i) => reached[i]);
		for (let head = 0; head < out.length; head++) for (const i of back.get(out[head]) ?? []) if (!safe[i]) safe[i] = 1, out.push(i);
		return fallen.filter((i) => !safe[i] && i >= 2 * layer && block[i] !== lava && B.solid(block[i - layer]));
	};

	/** Sobe o fundo de cada buraco sem saída até dar para sair dele. */
	function fillTraps(world) {
		const { block, layer, nx } = world;
		for (let pass = 0; pass < 10; pass++) {
			const traps = D.vastTraps(world);
			if (!traps.length) return null;
			for (const i of traps) block[i] = block[i - layer];
		}
		const [i] = D.vastTraps(world);
		return i === undefined ? null : `buraco sem saída em ${i % nx},${floor(i / layer)},${floor(i % layer / nx)}`;
	}

	/** Com o portão fechado, a área seguinte tem de ficar fora de alcance, senão a chave não serve para nada. */
	function leak(world) {
		const { rooms, links } = world.plan;
		for (const link of links) {
			if (!link.pass) continue;
			const cells = link.gates[0].cells.map((cell) => world.at(...cell));
			const saved = cells.map((i) => world.block[i]);
			for (const i of cells) world.block[i] = B.get('stone');
			const seen = D.walk(world, false), next = rooms[link.b], { y } = next;
			cells.forEach((i, k) => { world.block[i] = saved[k]; });
			for (let h = y - 4; h < y + 5; h++) if (seen[world.at(next.x, h, next.z)]) return `portão ${link.a}>${link.b} contornado`;
		}
		return null;
	}

	D.buildVast = function (type, rarity, rng) {
		const land = new Land(type, rng);
		if (land.short) return { reason: 'as construções não couberam na área' };
		const { world, plan, rule, paint } = land;
		land.borders();
		land.heights();
		land.reserve();
		land.terrain();
		for (const mark of land.marks) mark.build && D.VastMarks[mark.build](land, mark, paint);
		for (const room of plan.rooms) if (room.style) land.raise(room);
		for (const pass of land.passes) pass.way = land.gateway(pass);
		land.posts();
		rule.grow(land, paint);
		land.clearRoads();
		if (rule.mode === 'corpo') land.seal();
		land.claim();
		land.connect();
		const mission = D.vastMission(land, rarity, rng.fork('missao'));
		const solution = D.solveMission(plan);
		if (!solution.ok) return { reason: `missão sem solução: salas ${solution.missing}` };
		world.props = [];
		world.traps = [];
		D.dressWorld(world, rng.fork('enfeite'));
		hide(land, rng.fork('achados'));
		const problem = fillTraps(world) ?? D.checkWorld(world) ?? leak(world);
		if (problem) return { reason: problem };
		world.lamps = paint.lamps;
		world.wild = true;
		world.giant = land.giant();
		world.ground = { edge: land.edge, road: land.roadDistance, owner: land.owner };
		return { plan, world, mission, solution };
	};

	D.VastMarks = {};
	D.VastStyles = {};
	D.vastTools = { WALL, BOSS, wallDistance, limb, ball };
})();
