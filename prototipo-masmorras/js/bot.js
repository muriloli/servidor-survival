(function () {
	const D = globalThis.Dungeon;

	/** Jogador automático. Serve para provar que toda masmorra tem fim e para medir a dificuldade. */
	D.Bot = class {
		constructor(game, options = {}) {
			this.g = game;
			this.skill = options.skill ?? 1;
			this.field = { stamp: new Uint32Array(game.world.block.length), cost: new Uint16Array(game.world.block.length), tick: 0, at: -99 };
			this.rng = new D.Random(7);
			this.stuck = 0;
			this.pace = game.world.wild ? 3 : 1;
		}

		/** Mapa de distâncias a partir do jogador, respeitando portas fechadas. */
		scan(limit = Infinity) {
			const { g, field } = this;
			const { world, player } = g;
			const tick = ++field.tick, lava = world.wild && g.inLiquid(player) !== 'lava' ? D.Blocks.get('lava') : -1;
			let x = Math.floor(player.x), y = Math.floor(player.y + 0.1), z = Math.floor(player.z);
			let start = null;
			for (let r = 0; r < 3 && !start; r++) for (let dy = 1; dy > -6 && !start; dy--) for (let a = -r; a <= r && !start; a++) for (let b = -r; b <= r && !start; b++) if (y + dy > 0 && g.canStand(x + a, y + dy, z + b)) start = world.at(x + a, y + dy, z + b);
			if (start === null) return;
			field.from ??= new Int32Array(world.block.length);
			field.stamp[start] = tick, field.cost[start] = 0, field.from[start] = -1;
			const queue = [start];
			for (let head = 0; head < queue.length; head++) {
				const i = queue[head];
				if (field.cost[i] >= limit) break;
				const cx = i % world.nx, cy = Math.floor(i / world.layer), cz = Math.floor((i % world.layer) / world.nx);
				for (const [dx, dz] of D.DIRS) for (const dy of [0, 1, -1, -2]) {
					const j = i + dx + dz * world.nx + dy * world.layer;
					if (field.stamp[j] === tick || world.block[j] === lava || !g.canStand(cx + dx, cy + dy, cz + dz) || !g.clearStep(cx, cy, cz, dx, dy, dz)) continue;
					field.stamp[j] = tick, field.cost[j] = field.cost[i] + 1, field.from[j] = i;
					queue.push(j);
					break;
				}
			}
		}

		costTo(x, y, z, reach = 1) {
			const { field, g } = this;
			let best = null;
			for (let dy = -2; dy <= 1; dy++) for (let dz = -reach; dz <= reach; dz++) for (let dx = -reach; dx <= reach; dx++) {
				if (!g.world.has(x + dx, y + dy, z + dz)) continue;
				const j = g.world.at(x + dx, y + dy, z + dz);
				if (field.stamp[j] === field.tick && (!best || field.cost[j] < best[0])) best = [field.cost[j], j];
			}
			return best;
		}

		walkTo(cell, input) {
			const { g, field } = this;
			const { world, player: p } = g;
			let node = cell, next = cell;
			const trail = [];
			while (node !== -1) trail.push(node), node = field.from[node];
			// O mapa pode ser de alguns passos atrás: segue da casa mais próxima do jogador.
			let here = trail.length - 1, near = Infinity;
			for (let k = trail.length - 1; this.pace > 1 && k >= Math.max(0, trail.length - 16); k--) {
				const gap = Math.hypot(trail[k] % world.nx + 0.5 - p.x, Math.floor((trail[k] % world.layer) / world.nx) + 0.5 - p.z) + Math.abs(Math.floor(trail[k] / world.layer) - p.y);
				if (gap < near - 0.01) near = gap, here = k;
			}
			next = trail[Math.max(0, here - (this.pace > 1 && this.still > 1 ? 1 : 2))] ?? cell;
			const x = next % world.nx + 0.5, y = Math.floor(next / world.layer), z = Math.floor((next % world.layer) / world.nx) + 0.5;
			this.head(x, z, input);
			if (y > p.y + 0.6 && p.grounded || p.swimming && y > p.y - 0.2) input.jump = true;
			return trail.length;
		}

		head(x, z, input) {
			const p = this.g.player;
			// Depois de cair de uma ponte, faz a curva devagar. No piso solto da sala final, parar é que derruba.
			if (!this.g.room.pit && p.y < Math.min(this.g.room.y, p.safe[1]) - 2) this.careful = this.g.tick + 300;
			const slow = this.careful > this.g.tick;
			input.yaw = Math.atan2(x - p.x, z - p.z);
			input.forward = slow ? 0.4 : 1;
			input.sprint = !slow;
		}

		goals() {
			const { g } = this;
			const list = [];
			for (const prop of g.props) {
				if (prop.gone || prop.used) continue;
				const room = g.rooms[prop.room];
				if (prop.type === 'premio' || (prop.type === 'selo' && room.state === 'done') || (prop.type === 'bau' && room.state === 'done') || prop.type === 'descida' || (prop.type === 'fonte' && g.player.hp < g.player.maxHp * 0.7)) list.push({ x: prop.x, y: prop.y, z: prop.z, use: true, late: prop.type === 'descida' ? 500 : 0, name: prop.type });
			}
			for (const link of g.links) {
				if (link.open || !link.gates || link.secret) continue;
				const cell = link.gates[g.lockSide(link)].cells[4];
				const can = link.lock === 'key' ? g.keys.has(link.key.id) : link.lock === 'boss' ? (link.seals ? g.seals >= link.seals : g.bossKey) : false;
				if (can) list.push({ x: cell[0], y: cell[1], z: cell[2], use: true, late: link.lock === 'boss' ? 400 : 0, name: `porta ${link.lock}`, reach: 2 });
			}
			for (const room of g.rooms) if (room.state === 'idle' && !room.secret) list.push({ x: room.x, y: room.y, z: room.z, reach: 1, name: `sala ${room.id} ${room.kind}`, late: D.RoomKinds[room.kind].last ? 300 : 0 });
			for (const prop of g.props) if (prop.type === 'passagem' && g.rooms[g.props[prop.pair].room].visited === false) list.push({ x: prop.x, y: prop.y, z: prop.z, use: true, late: 40, name: 'passagem' });
			if (!list.some((goal) => goal.name !== 'passagem' && this.costTo(goal.x, goal.y, goal.z, goal.reach ?? 1))) for (const prop of g.props) if (prop.type === 'passagem') list.push({ x: prop.x, y: prop.y, z: prop.z, use: true, late: 60 + (this.crossed === prop.id ? 200 : 0), name: 'passagem', prop });
			return list;
		}

		explore(input) {
			const { g } = this;
			if (g.tick % (8 * this.pace) === 0 || this.goal === undefined) {
				this.scan();
				let best = null;
				for (const goal of this.goals()) {
					let found = this.costTo(goal.x, goal.y, goal.z, goal.reach ?? 1);
					if (!found && goal.name.startsWith('sala')) goal.reach = 4, found = this.costTo(goal.x, goal.y, goal.z, 4);
					if (found && (!best || found[0] + goal.late < best.score)) best = { ...goal, score: found[0] + goal.late, cell: found[1] };
				}
				this.goal = best;
			}
			if (!this.goal && g.room.secret && !g.links[g.room.links[0]].open) {
				const cell = g.links[g.room.links[0]].gates[0].cells[4];
				this.head(cell[0] + 0.5, cell[2] + 0.5, input);
				input.attack = true;
			}
			if (!this.goal) return;
			if (this.goal.name.startsWith('sala') && g.rooms[Number(this.goal.name.split(' ')[1])].state !== 'idle') return void (this.goal = undefined);
			this.scanEvery(input);
		}

		scanEvery(input) {
			const { g, goal } = this;
			const p = g.player;
			const distance = Math.hypot(goal.x + 0.5 - p.x, goal.z + 0.5 - p.z);
			if (goal.use && distance < 2.2 && Math.abs(goal.y - p.y) < 2) {
				this.head(goal.x + 0.5, goal.z + 0.5, input);
				input.forward = distance > 1.6 ? 0.4 : 0;
				input.use = g.tick % 4 === 0;
				if (goal.prop && input.use) this.crossed = g.props[goal.prop.pair].id;
				if (input.use) this.goal = undefined;
				return;
			}
			if (g.tick % (4 * this.pace) === 0) this.scan();
			const found = this.costTo(goal.x, goal.y, goal.z, goal.reach ?? 1);
			if (!found) this.goal = undefined;
			else if (found[0] > (goal.use ? 1 : 0)) this.walkTo(found[1], input);
			else this.head(goal.x + 0.5, goal.z + 0.5, input), input.sprint = false;
		}

		approach(x, y, z, input, reach = 1) {
			if (this.g.tick % 5 === 0) this.scan(this.g.world.wild ? 70 : Infinity);
			const found = this.costTo(Math.floor(x), Math.floor(y), Math.floor(z), reach);
			if (found && found[0] > 1) this.walkTo(found[1], input);
			else this.head(x, z, input);
		}

		useAt(prop, input) {
			const p = this.g.player;
			const distance = Math.hypot(prop.x + 0.5 - p.x, prop.z + 0.5 - p.z);
			if (distance > 2) return this.approach(prop.x, prop.y, prop.z, input);
			this.head(prop.x + 0.5, prop.z + 0.5, input);
			input.forward = 0;
			input.use = this.g.tick % 4 === 0;
		}

		fight(input) {
			const { g } = this;
			const { player: p, room } = g;
			if (room.storm && this.shelter(input)) return;
			const breakable = g.props.filter((q) => !q.gone && q.room === room.id && (q.type === 'escudo' || q.type === 'coracao' || q.type === 'lanterna' || (q.type === 'totem' && room.kind === 'totens')));
			const mobs = g.mobs.filter((m) => !m.dead && !m.immune && !(m.rising > 4) && (m.home === room || (room.wild && Math.hypot(m.x - p.x, m.z - p.z) < 8)));
			let target = null, best = Infinity;
			for (const m of mobs) {
				const score = Math.hypot(m.x - p.x, m.z - p.z) + (m.boss ? 3 : 0) + (m.flying ? 2 : 0);
				if (score < best) best = score, target = m;
			}
			const close = breakable.sort((a, b) => Math.hypot(a.x - p.x, a.z - p.z) - Math.hypot(b.x - p.x, b.z - p.z))[0];
			if (close && (best > 4 || g.tick % 60 < 30)) {
				const distance = Math.hypot(close.x + 0.5 - p.x, close.z + 0.5 - p.z);
				if (distance > 2.1) this.approach(close.x, close.y, close.z, input);
				else this.head(close.x + 0.5, close.z + 0.5, input), input.forward = 0;
				input.attack = distance < 2.6;
				return;
			}
			if (room.kind === 'almas' && (g.carried >= 4 || (g.carried && room.given + g.carried >= room.need))) return this.useAt(D.propsOf(g, room, 'calice')[0], input);
			const soul = room.kind === 'almas' && g.pickups.filter((i) => i.kind === 'soul').sort((a, b) => Math.hypot(a.x - p.x, a.z - p.z) - Math.hypot(b.x - p.x, b.z - p.z))[0];
			if (soul && best > 2.5) return this.approach(soul.x, soul.y, soul.z, input);
			if (!target) {
				if (Math.hypot(room.x + 0.5 - p.x, room.z + 0.5 - p.z) > 3) this.approach(room.x, room.y, room.z, input, 2);
				return;
			}
			const dx = target.x - p.x, dz = target.z - p.z;
			const distance = Math.hypot(dx, dz) - target.width / 2;
			const high = target.y - p.y > 2.6;
			if (high || (distance > 5 && target.flying)) {
				input.yaw = Math.atan2(dx, dz);
				input.pitch = Math.atan2(target.y + target.height / 2 - p.y - 1.5, Math.hypot(dx, dz));
				input.shoot = p.draw < 18;
				input.strafe = Math.sin(g.tick * 0.05) > 0 ? 1 : -1;
				return;
			}
			if (distance > 2.1) this.approach(target.x, target.y, target.z, input);
			else this.head(target.x, target.z, input), input.forward = distance < 1.2 ? -0.5 : 0, input.strafe = Math.sin(g.tick * 0.07) > 0 ? 0.6 : -0.6;
			input.attack = distance < 2.9;
			if (room.kind === 'ritual' && g.tick % 80 < 50 && Math.hypot(p.x - room.x, p.z - room.z) > room.circle - 0.8) this.head(room.x + 0.5, room.z + 0.5, input);
		}

		/** Foge da nevasca: atiça uma fogueira ou corre para o fundo da sala. */
		shelter(input) {
			const { g } = this, { room, player: p } = g;
			if (D.depthAt(g, p) > g.front + 2) return false;
			const [fire] = D.propsOf(g, room, 'fogueira').filter((q) => !q.used).sort((a, b) => Math.hypot(a.x - p.x, a.z - p.z) - Math.hypot(b.x - p.x, b.z - p.z));
			if (fire) return this.useAt(fire, input), true;
			if (g.front >= room.storm[1] && D.depthAt(g, p) > g.front) return false;
			let best = null;
			for (let depth = Math.ceil(g.front) + 4; depth < g.trail.length && !best; depth++) best = (g.trail[depth] ?? []).find((i) => g.world.area[i] === room.id + 1);
			if (!best) return false;
			this.approach(best % g.world.nx + 0.5, Math.floor(best / g.world.layer), Math.floor(best % g.world.layer / g.world.nx) + 0.5, input);
			return true;
		}

		/** Sai de cima dos avisos no chão. */
		dodge(input) {
			const { g } = this;
			const p = g.player;
			const zone = g.hazards.find((h) => h.hitsPlayer && h.damage && (h.warn > 0 ? h.warn < 9 : true) && h.shape !== 'ring' && g.touches(h, p));
			const ring = g.hazards.find((h) => h.shape === 'ring' && h.warn <= 0 && Math.abs(Math.hypot(p.x - h.x, p.z - h.z) - h.r) < 1.5);
			if (ring && this.rng.chance(this.skill)) input.jump = true;
			if (!zone || !this.rng.chance(this.skill * 0.5)) return;
			let angle = Math.atan2(p.x - zone.x, p.z - zone.z);
			if (zone.shape === 'line') angle = zone.angle + (Math.sin(Math.atan2(p.x - zone.x, p.z - zone.z) - zone.angle) >= 0 ? 1 : -1) * Math.PI / 2;
			input.yaw = angle, input.forward = 1, input.strafe = 0, input.attack = false, input.dodge = true;
		}

		puzzle(input) {
			const { g } = this;
			const { room } = g;
			if (room.kind === 'armadilhas') return this.useAt(D.propsOf(g, room, 'alavanca')[0], input);
			if (room.kind === 'sequencia') {
				if (room.play < room.song.length * 14 + 10) return;
				return this.useAt(D.propsOf(g, room, 'sino').find((b) => b.order === room.song[room.said]), input);
			}
			if (room.kind === 'tochas') {
				const left = D.propsOf(g, room, 'braseiro').filter((b) => !(b.lit > 0)).sort((a, b) => Math.hypot(a.x - g.player.x, a.z - g.player.z) - Math.hypot(b.x - g.player.x, b.z - g.player.z));
				if (left[0]) this.useAt(left[0], input);
				return;
			}
			const block = D.propsOf(g, room, 'bloco').find((b) => !D.propsOf(g, room, 'placa').some((q) => q.x === b.x && q.z === b.z));
			if (!block) return;
			const [ix, iz] = D.DIRS[block.solution[0]];
			const sx = block.x - ix + 0.5, sz = block.z - iz + 0.5;
			const p = g.player;
			if (Math.hypot(sx - p.x, sz - p.z) > 0.5) {
				if (g.tick % 3 === 0) this.scan();
				const found = this.costTo(block.x - ix, block.y, block.z - iz, 0);
				if (found && found[0] > 0) this.walkTo(found[1], input);
				else this.head(sx, sz, input), input.sprint = false;
				return;
			}
			this.head(block.x + 0.5, block.z + 0.5, input);
			input.forward = 0;
			input.use = g.tick % 5 === 0;
		}

		think() {
			const { g } = this;
			const input = { yaw: g.player.yaw, pitch: 0, forward: 0, strafe: 0 };
			if (g.choice) {
				const { kind, options } = g.choice;
				D.choose(g, kind === 'pact' ? options.length - 1 : 0);
				return input;
			}
			const p = g.player;
			input.potion = p.hp < p.maxHp * 0.4;
			if (g.room.state === 'active') {
				if (D.isFight(g.room)) this.fight(input);
				else {
					const pest = g.mobs.find((m) => !m.dead && Math.hypot(m.x - p.x, m.z - p.z) < 3);
					this.puzzle(input);
					if (pest && g.tick % 20 < 10) this.head(pest.x, pest.z, input), input.attack = true, input.use = false;
				}
			} else if (g.room.wild && g.tick % 600 < 450 && g.mobs.some((m) => !m.dead && !m.immune && !m.resting && Math.hypot(m.x - p.x, m.z - p.z) < 8 && Math.abs(m.y - p.y) < 3)) this.fight(input);
			else this.explore(input);
			if (g.room.pit && !input.sprint && D.looseUnder(g, p) !== null) this.head(g.room.x + 0.5, g.room.z + 0.5, input);
			this.dodge(input);
			if (g.tick % 40 === 0) {
				this.still = Math.hypot(p.x - (this.lx ?? 0), p.z - (this.lz ?? 0)) < (this.pace > 1 ? 1.4 : 0.6) && !input.attack ? (this.still ?? 0) + 1 : 0;
				this.lx = p.x, this.lz = p.z;
			}
			if (this.still > 1 && g.tick % 40 < 14) input.jump = true, input.strafe = this.rng.chance(0.5) ? 1 : -1;
			return input;
		}
	};
})();
