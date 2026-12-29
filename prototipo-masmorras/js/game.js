(function () {
	const D = globalThis.Dungeon;
	const B = D.Blocks;
	const DT = 0.05;
	const TICKS = 20;
	const GRAVITY = 28;
	const JUMP = 8.6;

	const inFront = (yaw, dx, dz) => (dx * Math.sin(yaw) + dz * Math.cos(yaw)) / (Math.hypot(dx, dz) || 1);
	const LOOT = [
		['Pão dourado', 'Flechas espectrais', 'Moedas soltas'],
		['Fragmento de forja', 'Livro de encantamento', 'Poção forte'],
		['Lingote reforçado', 'Livro raro', 'Amuleto simples'],
		['Núcleo de forja', 'Chave de masmorra rara', 'Amuleto entalhado'],
		['Runa de arma', 'Chave de masmorra épica', 'Capa da masmorra'],
		['Relíquia do chefe', 'Aura de arma'],
	];

	/** A partida inteira, sem desenho nem som. Um passo equivale a um tick do servidor. */
	class Game {
		constructor(dungeon, options = {}) {
			this.dungeon = dungeon;
			this.world = dungeon.world;
			this.plan = dungeon.plan;
			this.rng = new D.Random(`${dungeon.seed}/partida/${options.run ?? 0}`);
			this.tick = 0;
			this.time = 0;
			this.limit = (dungeon.type.minutes ?? dungeon.rarity.minutes) * 60;
			this.deaths = 0;
			this.kills = 0;
			this.coins = options.coins ?? 0;
			this.loot = options.loot?.slice() ?? [];
			this.floor = options.floor ?? 1;
			this.pity = options.pity ?? 0;
			this.keys = new Set();
			this.bossKey = false;
			this.seals = 0;
			this.bonus = options.bonus ?? 0;
			this.pacts = [];
			this.blessings = options.blessings?.slice() ?? [];
			this.stress = 0;
			this.affixes = new Set(dungeon.affixes.map((a) => a.id));
			this.modifiers = { speed: 1, count: 1, bossHealth: 1, elites: 1 };
			this.scale = D.scaling(dungeon.level, dungeon.players, dungeon.week);
			this.gear = D.scaling(options.gear ?? dungeon.level, 1, 1);
			this.mobs = [];
			this.shots = [];
			this.hazards = [];
			this.pickups = [];
			this.events = [];
			this.delayed = [];
			this.solids = new Map();
			this.flow = { stamp: new Uint32Array(this.world.block.length), cost: new Uint16Array(this.world.block.length), tick: 0, at: -99 };
			this.props = this.world.props.map((p) => ({ ...p }));
			for (const p of this.props) if (p.solid) this.block(p.x, p.y, p.z, { prop: p });
			this.rooms = this.plan.rooms.map((room) => ({ ...room, state: 'idle', timer: 0, visited: false, liquid: null }));
			this.links = this.plan.links.map((link) => ({ ...link, open: !link.lock, barred: false }));
			this.gates = new Map();
			for (const link of this.links) this.refreshLink(link);
			this.spawnPlayer(options);
			this.mechanic = D.Mechanics[dungeon.type.mechanic.id] ?? {};
			this.mechanic.setup?.(this);
			this.explored = new Set([this.plan.entrance]);
			this.message(dungeon.type.name, dungeon.type.pitch);
		}

		has(affix) {
			return this.affixes.has(affix);
		}

		emit(type, data = {}) {
			if (this.events.length < 400) this.events.push({ type, ...data });
		}

		message(title, text = '') {
			this.emit('message', { title, text });
		}

		after(ticks, action) {
			this.delayed.push({ at: this.tick + ticks, action });
		}

		// Blocos

		block(x, y, z, value) {
			this.solids.set(this.world.at(x, y, z), value);
		}

		unblock(x, y, z) {
			this.solids.delete(this.world.at(x, y, z));
		}

		/** Altura sólida da célula naquele ponto, de 0 a 1. */
		heightAt(x, cy, z) {
			const cx = Math.floor(x), cz = Math.floor(z);
			if (!this.world.has(cx, cy, cz)) return 0;
			const i = this.world.at(cx, cy, cz);
			if (this.solids.size && this.solids.has(i)) return 1;
			const block = B.list[this.world.block[i]];
			if (this.world.block[i] === 0) return this.world.sky === 'closed' ? 1 : 0;
			if (!block.solid) return 0;
			if (block.shape === 'slab') return 0.5;
			if (block.shape === 'stairs') {
				const [ix, iz] = D.DIRS[this.world.meta[i] & 3];
				return ((x - cx - 0.5) * ix + (z - cz - 0.5) * iz) > 0 ? 1 : 0.5;
			}
			return 1;
		}

		canStand(x, y, z) {
			const { world, solids } = this;
			if (!world.has(x, y + 1, z) || y < 1) return false;
			const i = world.at(x, y, z);
			const below = world.block[i - world.layer];
			return (B.solid(below) || solids.has(i - world.layer)) && !B.solid(world.block[i]) && world.block[i] !== 0 && !B.solid(world.block[i + world.layer]) && !solids.has(i) && !solids.has(i + world.layer);
		}

		/** Há espaço para a cabeça ao subir ou descer para a coluna vizinha? */
		clearStep(x, y, z, dx, dy, dz) {
			if (!dy) return true;
			const column = dy > 0 ? [x, z, y + 2, y + 1 + dy] : [x + dx, z + dz, y + dy + 2, y + 1];
			for (let h = column[2]; h <= column[3]; h++) {
				const i = this.world.at(column[0], h, column[1]);
				if (B.solid(this.world.block[i]) || !this.world.block[i] || this.solids.has(i)) return false;
			}
			return true;
		}

		/** Move um corpo por eixos, subindo degraus de até 0,6 bloco. */
		move(e, dx, dy, dz) {
			const r = Math.min(0.42, e.width / 2);
			const tall = Math.max(1, Math.ceil(Math.min(e.height, 2.4) - 0.1));
			const step = e.grounded || e.swimming ? 0.62 : 0.05;
			const probe = (x, y, z) => {
				let top = -Infinity;
				for (const [ox, oz] of [[0, 0], [r, r], [r, -r], [-r, r], [-r, -r]]) {
					const base = Math.floor(y + 0.001);
					for (let k = 0; k < tall + 1; k++) {
						const cy = base + k;
						if (cy >= y + Math.min(e.height, 2.4)) break;
						const h = this.heightAt(x + ox, cy, z + oz);
						if (h > 0 && cy + h > y + 0.001) top = Math.max(top, cy + h);
					}
				}
				return top;
			};
			e.blocked = false;
			for (const axis of ['x', 'z']) {
				const amount = axis === 'x' ? dx : dz;
				if (!amount) continue;
				const nx = e.x + (axis === 'x' ? amount : 0), nz = e.z + (axis === 'z' ? amount : 0);
				const top = probe(nx, e.y, nz);
				if (top === -Infinity) {
					e[axis] += amount;
				} else if (top - e.y <= step && probe(nx, top, nz) === -Infinity) {
					e[axis] += amount;
					e.y = top;
				} else {
					e.blocked = true;
				}
			}
			const wanted = e.y + dy;
			e.grounded = false;
			if (dy <= 0) {
				let floor = -Infinity;
				for (const [ox, oz] of [[0, 0], [r, r], [r, -r], [-r, r], [-r, -r]]) {
					for (let cy = Math.floor(e.y + 0.001); cy >= Math.floor(wanted) - 1; cy--) {
						const h = this.heightAt(e.x + ox, cy, e.z + oz);
						if (h > 0 && cy + h <= e.y + 0.001) {
							floor = Math.max(floor, cy + h);
							break;
						}
					}
				}
				if (wanted <= floor) {
					e.y = floor;
					e.grounded = true;
					e.vy = 0;
				} else {
					e.y = wanted;
				}
			} else if (probe(e.x, wanted, e.z) === -Infinity) {
				e.y = wanted;
			} else {
				e.vy = 0;
			}
		}

		sees(ax, ay, az, bx, by, bz) {
			const distance = Math.hypot(bx - ax, by - ay, bz - az);
			const steps = Math.ceil(distance * 1.6);
			for (let k = 1; k < steps; k++) {
				const t = k / steps;
				const x = Math.floor(ax + (bx - ax) * t), y = Math.floor(ay + (by - ay) * t), z = Math.floor(az + (bz - az) * t);
				if (!this.world.has(x, y, z)) continue;
				const i = this.world.at(x, y, z);
				if (B.opaque(this.world.block[i]) || this.world.block[i] === 0 && this.world.sky === 'closed' || (this.solids.has(i) && this.solids.get(i).gate)) return false;
			}
			return true;
		}

		/** Há telhado, copa ou rocha logo acima? */
		covered(e) {
			const { world } = this, x = Math.floor(e.x), z = Math.floor(e.z);
			for (let y = Math.floor(e.y + 2); y < Math.min(world.ny - 4, e.y + 34); y++) if (B.solid(world.get(x, y, z))) return true;
			return false;
		}

		/** Distância de cada célula até o jogador, para os mobs acharem o caminho. */
		updateFlow() {
			const { flow, world, player } = this;
			if (this.tick - flow.at < 6) return;
			flow.at = this.tick;
			const tick = ++flow.tick;
			let x = Math.floor(player.x), y = Math.floor(player.y + 0.1), z = Math.floor(player.z);
			for (let k = 0; k < 5 && !this.canStand(x, y, z); k++) y--;
			const queue = [world.at(x, y, z)];
			flow.stamp[queue[0]] = tick;
			flow.cost[queue[0]] = 0;
			for (let head = 0; head < queue.length && head < 2600; head++) {
				const i = queue[head];
				const cx = i % world.nx, cy = Math.floor(i / world.layer), cz = Math.floor((i % world.layer) / world.nx);
				for (const [dx, dz] of D.DIRS) {
					for (const dy of [0, -1, 1, 2, 3]) {
						const j = i + dx + dz * world.nx + dy * world.layer;
						if (flow.stamp[j] === tick || !this.canStand(cx + dx, cy + dy, cz + dz) || !this.clearStep(cx, cy, cz, dx, dy, dz)) continue;
						flow.stamp[j] = tick;
						flow.cost[j] = flow.cost[i] + 1;
						queue.push(j);
						break;
					}
				}
			}
		}

		flowStep(e) {
			const { flow, world } = this;
			const x = Math.floor(e.x), z = Math.floor(e.z);
			let y = Math.floor(e.y + 0.1);
			let best = null;
			const here = world.at(x, y, z);
			let cost = flow.stamp[here] === flow.tick ? flow.cost[here] : 9999;
			for (const [dx, dz] of D.DIRS) for (const dy of [0, 1, -1, -2, -3]) {
				if (y + dy < 1) continue;
				const j = world.at(x + dx, y + dy, z + dz);
				if (flow.stamp[j] !== flow.tick || flow.cost[j] >= cost) continue;
				cost = flow.cost[j];
				best = [x + dx + 0.5, y + dy, z + dz + 0.5];
			}
			return best;
		}

		// Portas

		refreshLink(link) {
			if (!link.gates) return;
			for (const [side, gate] of link.gates.entries()) {
				const locked = !link.open && side === this.lockSide(link);
				const barred = link.barred && !(link.secret && !link.open) && this.rooms[gate.room]?.state === 'active';
				const closed = locked || barred;
				gate.closed = closed;
				for (const [x, y, z] of gate.cells) {
					if (closed) this.block(x, y, z, { gate: link, barred });
					else if (this.solids.get(this.world.at(x, y, z))?.gate === link) this.unblock(x, y, z);
				}
			}
			this.emit('gates');
		}

		lockSide(link) {
			if (link.secret) return 0;
			const a = this.plan.rooms[link.a].depth, b = this.plan.rooms[link.b].depth;
			if (link.lock === 'shortcut') return link.openFrom === link.a ? 0 : 1;
			return a <= b ? 0 : 1;
		}

		barRoom(room, barred) {
			for (const li of room.links) {
				const link = this.links[li];
				link.barred = barred;
				this.refreshLink(link);
			}
			if (barred) this.emit('sound', { id: 'gate', x: room.x, y: room.y, z: room.z });
		}

		openLink(link) {
			link.open = true;
			this.refreshLink(link);
			this.emit('sound', { id: 'unlock', x: this.player.x, y: this.player.y, z: this.player.z });
		}

		// Jogador

		spawnPlayer(options) {
			const entry = this.plan.rooms[this.plan.entrance];
			const portal = this.props.find((p) => p.type === 'portal');
			let spot = [entry.x, entry.y, entry.z];
			for (const [dx, dz] of [[1, 0], [-1, 0], [0, 1], [0, -1], [1, 1], [2, 0]]) if (this.canStand(portal.x + dx, portal.y, portal.z + dz)) { spot = [portal.x + dx, portal.y, portal.z + dz]; break; }
			this.player = {
				x: spot[0] + 0.5, y: spot[1], z: spot[2] + 0.5, vx: 0, vy: 0, vz: 0, yaw: Math.atan2(entry.x - spot[0], entry.z - spot[2]), pitch: 0, width: 0.6, height: 1.8, isPlayer: true,
				hp: 20, maxHp: 20, melee: 1, ranged: 1, speed: 1, leech: 0, dodgeCooldown: 1, thorns: 0, crit: 0.05, armor: 1, potions: 3, chain: 0, chill: false, revives: 0, coinBonus: 0,
				attackWait: 0, draw: 0, dodge: 0, dodgeWait: 0, hurt: 0, potionWait: 0, air: 100, focus: 0, combo: 0, status: {}, grounded: true, safe: [spot[0] + 0.5, spot[1], spot[2] + 0.5],
			};
			for (const id of this.blessings) D.Blessings.find((b) => b.id === id).apply(this.player);
			if (options.hp) this.player.hp = Math.min(this.player.maxHp, options.hp);
			this.checkpoint = this.player.safe.slice();
			this.room = this.rooms[this.plan.entrance];
		}

		roomAt(x, y, z) {
			const area = this.world.areaAt(Math.floor(x), Math.floor(y + 0.2), Math.floor(z));
			return area > 0 && area < D.VOID_AREA ? this.rooms[area - 1] : null;
		}

		step(input = {}) {
			if (this.over || this.choice) return;
			this.tick++;
			this.time += DT;
			for (let k = this.delayed.length - 1; k >= 0; k--) {
				if (this.delayed[k].at <= this.tick) this.delayed.splice(k, 1)[0].action();
			}
			this.stress = Math.max(0, this.stress - 0.006);
			this.stepPlayer(input);
			this.stepRoom();
			this.updateFlow();
			if (this.world.wild) D.stepWild(this);
			this.mechanic.tick?.(this, this.room);
			this.stepAffixes();
			this.attackers = this.mobs.filter((m) => m.windup > 0).length;
			for (const mob of this.mobs.slice()) if (!mob.dead) D.mobTick(this, mob);
			this.separate();
			this.stepShots();
			this.stepHazards();
			this.stepPickups();
			this.mobs = this.mobs.filter((m) => !m.dead);
		}

		inLiquid(e) {
			const block = B.id(this.world.get(Math.floor(e.x), Math.floor(e.y + 0.3), Math.floor(e.z)));
			if (block === 'water' || block === 'lava') return block;
			if (this.dungeon.type.theme.flooded) return 'water';
			const room = e.isPlayer ? this.room : e.home;
			if (room?.liquid && e.y + 0.4 < room.liquid.y) return room.liquid.kind;
			return null;
		}

		stepPlayer(input) {
			const p = this.player;
			if (input.yaw !== undefined) p.yaw = input.yaw;
			if (input.pitch !== undefined) p.pitch = input.pitch;
			for (const key of ['attackWait', 'dodge', 'dodgeWait', 'hurt', 'potionWait']) if (p[key] > 0) p[key]--;
			for (const key of Object.keys(p.status)) if (--p.status[key] <= 0) delete p.status[key];
			if ((p.status.poison || p.status.wither) && this.tick % 25 === 0 && p.hp > 1) this.hurtPlayer(0.6 * this.scale.damage, { quiet: true, ignore: true });

			const liquid = this.inLiquid(p);
			p.swimming = !!liquid;
			let speed = 4.6 * p.speed * (input.sneak ? 0.35 : input.sprint ? 1.3 : 1);
			if (p.status.slow) speed *= 0.6;
			if (p.draw > 0) speed *= 0.5;
			if (liquid && liquid !== 'sand') speed *= this.dungeon.type.theme.flooded ? 0.85 : 0.62;
			if (liquid === 'sand') speed *= 0.6;
			if (liquid === 'lava' && this.tick % 10 === 0) this.hurtPlayer(3 * this.scale.damage, { ignore: true });
			speed *= this.mechanic.playerSpeed?.(this, p) ?? 1;
			p.sneaking = !!input.sneak;
			const length = Math.hypot(input.forward ?? 0, input.strafe ?? 0) || 1;
			const f = (input.forward ?? 0) / Math.max(1, length), s = (input.strafe ?? 0) / Math.max(1, length);
			let wx = (Math.sin(p.yaw) * f - Math.cos(p.yaw) * s) * speed, wz = (Math.cos(p.yaw) * f + Math.sin(p.yaw) * s) * speed;
			p.moving = Math.hypot(wx, wz);

			if (input.dodge && p.dodgeWait <= 0) {
				p.dodge = 6;
				p.dodgeWait = Math.round(22 * p.dodgeCooldown);
				const a = p.moving > 0.1 ? Math.atan2(wx, wz) : p.yaw + Math.PI;
				p.dash = [Math.sin(a) * 13, Math.cos(a) * 13];
				this.emit('sound', { id: 'dodge', x: p.x, y: p.y, z: p.z });
			}
			if (p.dodge > 0) wx = p.dash[0], wz = p.dash[1];
			const grip = p.dodge > 0 ? 1 : p.grounded ? this.mechanic.grip?.(this, p) ?? 0.55 : 0.16;
			p.vx += (wx - p.vx) * grip;
			p.vz += (wz - p.vz) * grip;

			const gravity = this.mechanic.gravity?.(this) ?? 1;
			if (p.status.levitate) p.vy += (2.2 - p.vy) * 0.2;
			else if (liquid && liquid !== 'sand') p.vy = input.jump ? 4.2 : p.vy + (-1.6 - p.vy) * 0.25;
			else {
				if (input.jump && p.grounded) {
					p.vy = JUMP * (gravity < 1 ? 1.1 : 1);
					p.grounded = false;
				}
				p.vy -= GRAVITY * gravity * DT;
			}
			const falling = p.vy;
			this.move(p, p.vx * DT, p.vy * DT, p.vz * DT);
			p.falling = !p.grounded && falling < -1;
			if (p.grounded && falling < -15) this.hurtPlayer((-falling - 14) * 0.8 * this.scale.damage, { ignore: true });
			if (p.grounded && !liquid && this.tick % 5 === 0 && !this.mechanic.shaky?.(this) && this.world.areaAt(Math.floor(p.x), Math.floor(p.y + 0.4), Math.floor(p.z)) !== D.VOID_AREA && this.canStand(Math.floor(p.x), Math.floor(p.y + 0.4), Math.floor(p.z))) p.safe = [Math.floor(p.x) + 0.5, p.y, Math.floor(p.z) + 0.5];
			if (p.y < 1.5 || this.world.areaAt(Math.floor(p.x), Math.floor(p.y), Math.floor(p.z)) === 0 && p.y < this.lowest() || this.stranded()) this.fall();

			const room = this.roomAt(p.x, p.y, p.z);
			if (room) this.room = room;
			if (input.attack && p.attackWait <= 0) this.swing();
			if (input.shoot) p.draw = Math.min(20, p.draw + 1);
			else if (p.draw > 0) {
				if (p.draw > 5) this.shoot(p.draw / 20);
				p.draw = 0;
			}
			if (input.potion && p.potionWait <= 0 && p.potions > 0 && p.hp < p.maxHp) {
				p.potions--;
				p.potionWait = 20;
				this.heal(p.maxHp * 0.45 * (this.has('fome') ? 0.5 : 1));
				this.emit('sound', { id: 'drink', x: p.x, y: p.y, z: p.z });
			}
			this.target = this.findUse();
			if (input.use && this.target) this.target.action();
		}

		lowest() {
			this.floorLimit ??= Math.min(...this.rooms.map((r) => r.y)) - 9;
			return this.floorLimit;
		}

		/** No fundo de um abismo não há caminho de volta. */
		stranded() {
			const { player: p, world } = this;
			const at = [Math.floor(p.x), Math.floor(p.y + 0.4), Math.floor(p.z)];
			const lost = p.grounded && world.areaAt(...at) === D.VOID_AREA && !world.walkable[world.at(...at)];
			p.lost = lost ? (p.lost ?? 0) + 1 : 0;
			return p.lost > 12;
		}

		fall() {
			const p = this.player;
			p.lost = 0;
			[p.x, p.y, p.z] = p.safe;
			p.vx = p.vy = p.vz = 0;
			this.hurtPlayer(p.maxHp * (this.room.pit ? 0.07 : 0.12), { ignore: true, exact: true });
			this.emit('sound', { id: 'fall', x: p.x, y: p.y, z: p.z });
		}

		heal(amount) {
			const p = this.player;
			p.hp = Math.min(p.maxHp, p.hp + amount);
			this.emit('heal', { x: p.x, y: p.y + 1, z: p.z });
		}

		hurtPlayer(amount, options = {}) {
			const p = this.player;
			if (this.god || this.over) return false;
			if (!options.ignore && (p.dodge > 0 || p.hurt > 0)) return false;
			let damage = options.exact ? amount : amount * p.armor / this.gear.armor;
			if (options.source && p.thorns) this.hurtMob(options.source, damage * p.thorns, { quiet: true });
			p.hp -= damage;
			if (!options.ignore) p.hurt = 9;
			this.stress = Math.min(1, this.stress + damage / p.maxHp);
			p.focus = 0;
			this.lastHurt = this.tick;
			if (!options.quiet) this.emit('playerHurt', { x: p.x, y: p.y, z: p.z, amount: damage });
			this.mechanic.onPlayerHurt?.(this, damage);
			if (p.hp <= 0) this.die(options);
			return true;
		}

		/** Cair não expulsa: volta ao último descanso e custa tempo. Nos andares extras, custa o prêmio acumulado. */
		die(options = {}) {
			const p = this.player;
			if (p.revives > 0) {
				p.revives--;
				p.hp = p.maxHp * 0.5;
				p.hurt = 40;
				this.emit('sound', { id: 'totem', x: p.x, y: p.y, z: p.z });
				return;
			}
			this.deaths++;
			(this.deathLog ??= []).push(`${this.room.kind}: ${options.source?.name ?? options.cause ?? 'cenário'}`);
			this.time += 15;
			if (this.floor > 1) {
				this.loot.length = 0;
				this.finish(false);
				return;
			}
			[p.x, p.y, p.z] = this.checkpoint;
			p.vx = p.vy = p.vz = 0;
			p.hp = p.maxHp;
			p.potions = Math.max(p.potions, 1);
			p.status = {};
			p.hurt = 40;
			this.shots.length = 0;
			this.hazards = this.hazards.filter((h) => h.keep);
			for (const room of this.rooms) {
				if (room.state !== 'active') continue;
				for (const m of this.mobs) if (m.home === room) m.dead = true;
				this.barRoom(room, false);
				room.state = 'idle';
				room.liquid = null;
				room.boss = null;
				room.tries = (room.tries ?? 0) + 1;
				D.resetRoom(this, room);
				this.barRoom(room, false);
			}
			// Quem perseguia volta para onde nasceu, senão mata de novo na chegada.
			for (const m of this.mobs) if (!m.dead) [m.x, m.y, m.z] = m.born, m.resting = true, m.windup = 0;
			this.room = this.roomAt(p.x, p.y, p.z) ?? this.room;
			this.mechanic.onRespawn?.(this);
			this.message('Você caiu', 'Voltou ao último descanso. +15 segundos no relógio.');
		}

		damageBase() {
			return 7 * this.gear.gear;
		}

		swing() {
			const p = this.player;
			p.attackWait = 10;
			p.combo = (p.combo + 1) % 3;
			this.emit('swing', { combo: p.combo });
			const reach = 3.2 + (p.combo === 0 ? 0.5 : 0);
			const hits = [];
			for (const mob of this.mobs) {
				const dx = mob.x - p.x, dz = mob.z - p.z;
				const distance = Math.hypot(dx, dz) - mob.width / 2;
				if (distance > reach || mob.y > p.y + 3.2 || mob.y + mob.height < p.y - 0.8) continue;
				if (distance > 0.4 && inFront(p.yaw, dx, dz) < 0.35) continue;
				hits.push([distance, mob]);
			}
			hits.sort((a, b) => a[0] - b[0]);
			for (const shot of this.shots) {
				if (shot.owner === 'player' || !shot.reflect) continue;
				const dx = shot.x - p.x, dz = shot.z - p.z;
				if (Math.hypot(dx, dz) > 3.6 || inFront(p.yaw, dx, dz) < 0.2) continue;
				const speed = Math.hypot(shot.vx, shot.vy, shot.vz) * 1.6;
				shot.owner = 'player';
				shot.vx = Math.sin(p.yaw) * Math.cos(p.pitch) * speed, shot.vy = Math.sin(p.pitch) * speed + 1, shot.vz = Math.cos(p.yaw) * Math.cos(p.pitch) * speed;
				shot.damage *= 5 * this.gear.gear / this.scale.damage;
				this.emit('sound', { id: 'reflect', x: p.x, y: p.y, z: p.z });
				return;
			}
			const critical = p.falling && !p.swimming;
			hits.slice(0, 4).forEach(([, mob], k) => {
				let damage = this.damageBase() * p.melee * (k ? 0.55 : 1) * (critical ? 1.5 : 1) * (p.combo === 0 ? 1.25 : 1);
				damage *= this.mechanic.meleeBonus?.(this, mob) ?? 1;
				this.hurtMob(mob, damage, { melee: true, push: 5 + (p.combo === 0 ? 3 : 0), critical });
			});
			if (hits.length && p.chain) {
				const first = hits[0][1];
				this.mobs.filter((m) => m !== first && !m.dead && Math.hypot(m.x - first.x, m.z - first.z) < 5).slice(0, p.chain + 1).forEach((m) => {
					this.emit('arc', { from: [first.x, first.y + 1, first.z], to: [m.x, m.y + 1, m.z] });
					this.hurtMob(m, this.damageBase() * 0.4, { quiet: true });
				});
			}
			this.hitProps(p.x + Math.sin(p.yaw) * 1.6, p.y + 1, p.z + Math.cos(p.yaw) * 1.6, 1.7, 7);
			this.hitWalls();
			this.mechanic.onSwing?.(this, hits.length);
		}

		hitWalls() {
			const p = this.player;
			for (const link of this.links) {
				if (!link.secret || link.open) continue;
				const cell = link.gates[0].cells[4];
				if (Math.hypot(cell[0] + 0.5 - p.x, cell[2] + 0.5 - p.z) < 3 && Math.abs(cell[1] - p.y) < 3) {
					this.openLink(link);
					this.emit('burst', { x: cell[0], y: cell[1] + 1, z: cell[2], block: 'cobblestone', count: 30 });
					this.message('Sala secreta');
				}
			}
		}

		hitProps(x, y, z, reach, damage) {
			for (const prop of this.props) {
				if (prop.gone || !(prop.maxHp > 0) || prop.type === 'nucleo') continue;
				if (Math.hypot(prop.x + 0.5 - x, (prop.y + 0.5 - y) * 0.7, prop.z + 0.5 - z) > reach) continue;
				this.hurtProp(prop, damage);
			}
		}

		hurtProp(prop, damage) {
			const room = this.rooms[prop.room];
			if (prop.type === 'totem' && room.state !== 'active') return;
			prop.hp -= damage;
			prop.flash = 4;
			this.emit('burst', { x: prop.x, y: prop.y, z: prop.z, block: D.PropKinds[prop.type].block, count: 6 });
			if (prop.hp > 0) return;
			this.removeProp(prop);
			this.emit('sound', { id: 'break', x: prop.x, y: prop.y, z: prop.z });
			this.mechanic.onPropBroken?.(this, prop, room);
			D.Bosses.onPropBroken?.(this, prop, room);
		}

		removeProp(prop) {
			prop.gone = true;
			if (prop.solid) this.unblock(prop.x, prop.y, prop.z);
		}

		shoot(power) {
			const p = this.player;
			const speed = 14 + power * 24;
			const flat = Math.cos(p.pitch);
			this.shots.push({
				kind: 'arrow', owner: 'player', x: p.x + Math.sin(p.yaw) * 0.4, y: p.y + 1.5, z: p.z + Math.cos(p.yaw) * 0.4, vx: Math.sin(p.yaw) * flat * speed, vy: Math.sin(p.pitch) * speed, vz: Math.cos(p.yaw) * flat * speed,
				damage: this.damageBase() * (0.35 + power * 0.95) * p.ranged, gravity: 12, life: 60, size: 0.25,
			});
			this.emit('sound', { id: 'bow', x: p.x, y: p.y, z: p.z });
		}

		// Uso

		findUse() {
			const p = this.player;
			let best = null;
			const consider = (x, y, z, text, action, bias = 0) => {
				const dx = x - p.x, dz = z - p.z;
				const distance = Math.hypot(dx, dz);
				if (distance > 2.7 || Math.abs(y - p.y) > 2.2) return;
				const score = distance - inFront(p.yaw, dx, dz) + bias;
				if (!best || score < best.score) best = { score, x, y, z, text, action };
			};
			for (const prop of this.props) {
				if (prop.gone || prop.used) continue;
				const kind = D.PropKinds[prop.type];
				if (!kind.use) continue;
				const label = D.useLabel(this, prop);
				if (label) consider(prop.x + 0.5, prop.y, prop.z + 0.5, label, () => D.useProp(this, prop));
			}
			for (const link of this.links) {
				if (link.open || link.barred || !link.gates || link.secret) continue;
				const cell = link.gates[this.lockSide(link)].cells[4];
				const text = this.lockText(link);
				consider(cell[0] + 0.5, cell[1], cell[2] + 0.5, text.label, () => text.can && this.openLink(link), 0.3);
			}
			return best;
		}

		lockText(link) {
			if (link.lock === 'key') return { can: this.keys.has(link.key.id), label: this.keys.has(link.key.id) ? `Abrir com a ${link.key.name.toLowerCase()}` : `Precisa da ${link.key.name.toLowerCase()}` };
			if (link.lock === 'boss') {
				if (link.seals) return { can: this.seals >= link.seals, label: this.seals >= link.seals ? 'Abrir a porta final' : `Porta final: ${this.seals} de ${link.seals} selos` };
				return { can: this.bossKey, label: this.bossKey ? 'Abrir a porta final' : 'Precisa da chave final' };
			}
			const p = this.player;
			const near = this.plan.rooms[link.openFrom];
			const other = this.plan.rooms[link.openFrom === link.a ? link.b : link.a];
			const inner = (this.room.id === link.openFrom) || Math.hypot(near.x - p.x, near.z - p.z) - near.rx < Math.hypot(other.x - p.x, other.z - p.z) - other.rx;
			return { can: inner, label: inner ? 'Abrir o atalho' : 'Só abre pelo outro lado' };
		}

		/** Regras extras que agem sobre a sala, não sobre um mob. */
		stepAffixes() {
			const { room, player: p, tick } = this;
			const fighting = room.state === 'active' && D.isFight(room);
			if (fighting && this.has('vulcanica') && tick % 70 === 0) this.hazard({ x: p.x, y: room.y, z: p.z, r: 1.4, warn: 22, life: 3, damage: 4, color: 'fire' });
			if (fighting && this.has('tempestade') && tick % 90 === 0) {
				const [x, z] = D.randomSpot(this, room, 0.8);
				const aim = this.rng.chance(0.4);
				this.hazard({ x: aim ? p.x : x, y: room.y, z: aim ? p.z : z, r: 2, warn: 30, life: 2, damage: 5, color: 'storm', all: true, bolt: true, sound: 'thunder' });
			}
			if (this.has('sombra') && tick > 400) this.stepShadow();
			this.stepTraps();
		}

		stepShadow() {
			const p = this.player;
			const s = this.shadow ??= { x: this.checkpoint[0], y: this.checkpoint[1], z: this.checkpoint[2] };
			const dx = p.x - s.x, dy = p.y - s.y, dz = p.z - s.z;
			const distance = Math.hypot(dx, dy, dz);
			const pace = (this.room.state === 'active' ? 1.1 : 1.9) * DT;
			if (distance > 0.4) s.x += dx / distance * pace, s.y += dy / distance * pace, s.z += dz / distance * pace;
			if (distance < 1.1 && this.tick % 15 === 0) this.hurtPlayer(2.5 * this.scale.damage, { ignore: true });
		}

		/** Espinhos e chamas sobem em ondas, sempre no mesmo ritmo, para dar para aprender. */
		stepTraps() {
			const p = this.player;
			for (const trap of this.world.traps) {
				if (this.rooms[trap.room] !== this.room) continue;
				const beat = (this.tick + trap.phase) % trap.period;
				trap.state = beat < 12 ? 'warn' : beat < 28 ? 'on' : 'off';
				if (trap.state !== 'on' || p.y > this.room.y + 0.9) continue;
				if (trap.cells.some(([x, , z]) => p.x > x && p.x < x + 1 && p.z > z && p.z < z + 1)) this.hurtPlayer(4 * this.scale.damage);
			}
		}

		// Mobs

		spawn(id, room, options = {}) {
			const base = D.Mobs[id];
			const spot = options.at ?? D.spawnSpot(this, room, options.formation, base);
			const scale = options.scale ?? 1;
			let hp = base.hp * this.scale.health * (options.health ?? 1);
			if (!options.boss && this.has('fortificada')) hp *= 1.35;
			if (options.traits?.length) hp *= 2.6;
			const mob = {
				id, base, name: base.name, home: room, x: spot[0], y: spot[1], z: spot[2], vx: 0, vy: 0, vz: 0, yaw: 0, hp, maxHp: hp, damage: base.damage * this.scale.damage * (options.damage ?? 1), speed: base.speed * (options.speed ?? 1),
				width: base.width * scale, height: base.height * scale, scale: base.scale * scale, reach: base.reach + (scale - 1) * 0.8, wait: this.rng.int(10, 30), windup: 0, hurt: 0, status: {}, traits: options.traits ?? [], phase: this.rng.range(0, 6),
				born: spot.slice(), rising: options.instant ? 0 : 14, age: 0, shield: this.has('escudos') && !options.boss ? 3 : 0, ...options.extra,
			};
			if (mob.traits.length) mob.elite = true, mob.scale *= 1.18, mob.width *= 1.1, mob.height *= 1.1;
			if (['flyer', 'floater', 'swooper', 'bomber'].includes(base.ai)) mob.flying = true, mob.y += options.at ? 0 : 1.5;
			if (base.ai === 'swimmer') mob.flying = true;
			this.mobs.push(mob);
			if (!options.instant) this.emit('spawn', { x: mob.x, y: mob.y, z: mob.z });
			this.mechanic.onSpawn?.(this, mob, room);
			return mob;
		}

		hurtMob(mob, amount, options = {}) {
			if (mob.dead || mob.rising > 4) return;
			if (mob.immune) {
				this.emit('blocked', { x: mob.x, y: mob.y + mob.height * 0.7, z: mob.z });
				return;
			}
			if (mob.shield > 0 && !options.quiet) {
				mob.shield--;
				this.emit('blocked', { x: mob.x, y: mob.y + mob.height * 0.7, z: mob.z });
				return;
			}
			const p = this.player;
			let damage = amount * (mob.vulnerable ?? 1) * (this.mechanic.damageTo?.(this, mob, options) ?? 1);
			if (options.ranged && mob.traits.includes('blindado')) damage *= 0.4;
			if (mob.base.plated && !(mob.stun > 0) && !options.quiet && inFront(mob.yaw, (options.fromX ?? p.x) - mob.x, (options.fromZ ?? p.z) - mob.z) > 0) {
				damage *= 0.25;
				this.emit('blocked', { x: mob.x, y: mob.y + mob.height * 0.7, z: mob.z });
			}
			let critical = options.critical;
			if (options.melee && this.rng.chance(p.crit)) damage *= 2, critical = true;
			mob.hp -= damage;
			mob.hurt = 5;
			if (options.push && !mob.boss) {
				const dx = mob.x - (options.fromX ?? p.x), dz = mob.z - (options.fromZ ?? p.z);
				const length = Math.hypot(dx, dz) || 1;
				const force = options.push / Math.sqrt(Math.max(0.6, mob.width)) * (mob.base.role === 'bruto' ? 0.35 : 1);
				mob.vx += dx / length * force, mob.vz += dz / length * force;
				if (!mob.flying) mob.vy = Math.max(mob.vy, 3 * Math.min(1, force / 5));
				if (mob.windup > 0 && mob.base.role !== 'bruto') mob.windup = 0, mob.wait = 12;
			}
			if (options.melee && p.chill) mob.status.slow = 40;
			this.emit('mobHurt', { x: mob.x, y: mob.y + mob.height * 0.8, z: mob.z, amount: Math.round(damage / this.gear.gear * 10) / 10, critical, quiet: options.quiet });
			this.mechanic.onHit?.(this, mob, options);
			if (mob.hp <= 0) this.killMob(mob, options);
		}

		killMob(mob, options = {}) {
			if (mob.dead) return;
			if (this.mechanic.onDeath?.(this, mob, options)) return;
			mob.dead = true;
			this.emit('death', { x: mob.x, y: mob.y, z: mob.z, scale: mob.scale, id: mob.id });
			if (mob.illusion || mob.silent) return;
			this.kills++;
			const p = this.player;
			if (p.leech) this.heal(p.leech);
			const { rng } = this;
			if (rng.chance(0.55) || mob.elite) this.drop('coin', mob, Math.ceil(mob.base.cost * (mob.elite ? 4 : 1) * (this.has('tesouro') ? 1.5 : 1)));
			const need = 1 - p.hp / p.maxHp;
			if (rng.chance(0.05 + need * 0.18 * (this.has('fome') ? 2 : 1)) || (mob.elite && rng.chance(0.5))) this.drop('heart', mob, 3);
			if (mob.elite && this.has('elites')) this.drop('loot', mob, 1);
			if (mob.base.onDeath === 'gas') this.hazard({ x: mob.x, y: mob.y, z: mob.z, r: 2, warn: 12, life: 60, damage: 0.8, every: 20, color: 'poison' });
			if (mob.base.splits && !mob.split && !mob.boss) for (let k = 0; k < 2; k++) this.spawn(mob.id, mob.home, { at: [mob.x + rng.range(-0.6, 0.6), mob.y, mob.z + rng.range(-0.6, 0.6)], scale: 0.55, health: 0.3, damage: 0.6, instant: true, extra: { split: true } });
			if (mob.traits.includes('cascata')) this.hazard({ x: mob.x, y: mob.y, z: mob.z, r: 3.2, warn: 24, life: 2, damage: 7, color: 'fire', all: true });
			if (mob.boss || mob.illusion) return;
			const spot = { x: mob.x, y: mob.y, z: mob.z };
			if (this.has('estouro')) this.hazard({ ...spot, r: 2, warn: 24, life: 2, damage: 4, color: 'fire' });
			if (this.has('sangue')) this.hazard({ ...spot, r: 2.2, warn: 2, life: 130, healMobs: 2, every: 20, color: 'blood', damage: 0 });
			if (this.has('uniao')) for (const m of this.mobs) if (!m.dead && !m.boss && Math.hypot(m.x - mob.x, m.z - mob.z) < 7) m.damage *= 1.08, m.maxHp *= 1.05, m.hp += m.maxHp * 0.05;
			if (this.has('rancor') && rng.chance(0.18)) this.spawn('vex', mob.home, { at: [mob.x, mob.y + 1, mob.z], health: 0.6, extra: { silent: true, minion: true } });
			if (mob.home.risen !== undefined) mob.home.risen.push([mob.id, mob.x, mob.y, mob.z]);
			mob.home.killed = (mob.home.killed ?? 0) + 1;
			if (mob.home.kind === 'almas' && mob.home.state === 'active') this.drop('soul', mob, 1);
			this.mechanic.onKill?.(this, mob);
		}

		/** Empurra os corpos que ficaram uns dentro dos outros. */
		separate() {
			const { mobs } = this;
			for (let i = 0; i < mobs.length; i++) for (let j = i + 1; j < mobs.length; j++) {
				const a = mobs[i], b = mobs[j];
				const dx = b.x - a.x, dz = b.z - a.z;
				const wanted = (a.width + b.width) * 0.48;
				const distance = Math.hypot(dx, dz);
				if (distance >= wanted || Math.abs(a.y - b.y) > 1.5) continue;
				const push = (wanted - distance) * 1.6;
				const nx = distance ? dx / distance : 1, nz = distance ? dz / distance : 0;
				if (!a.boss) a.vx -= nx * push, a.vz -= nz * push;
				if (!b.boss) b.vx += nx * push, b.vz += nz * push;
			}
		}

		// Tiros, zonas e itens no chão

		fire(owner, kind, tx, ty, tz, speed, damage, extra = {}) {
			const x = owner.x, y = owner.y + owner.height * 0.75, z = owner.z;
			const dx = tx - x, dy = ty - y, dz = tz - z;
			const length = Math.hypot(dx, dy, dz) || 1;
			this.shots.push({ kind, owner, x, y, z, vx: dx / length * speed, vy: dy / length * speed, vz: dz / length * speed, damage, gravity: 0, life: 90, size: 0.3, ...extra });
		}

		stepShots() {
			const p = this.player;
			const keep = [];
			for (const s of this.shots) {
				if (--s.life <= 0) continue;
				if (s.homing) {
					const dx = p.x - s.x, dy = p.y + 1 - s.y, dz = p.z - s.z;
					const length = Math.hypot(dx, dy, dz) || 1;
					const speed = Math.hypot(s.vx, s.vy, s.vz);
					s.vx += (dx / length * speed - s.vx) * s.homing, s.vy += (dy / length * speed - s.vy) * s.homing, s.vz += (dz / length * speed - s.vz) * s.homing;
				}
				s.vy -= s.gravity * DT;
				let alive = true;
				const steps = Math.ceil(Math.hypot(s.vx, s.vy, s.vz) * DT / 0.4) || 1;
				for (let k = 0; k < steps && alive; k++) {
					s.x += s.vx * DT / steps, s.y += s.vy * DT / steps, s.z += s.vz * DT / steps;
					if (this.heightAt(s.x, Math.floor(s.y), s.z) > s.y - Math.floor(s.y)) {
						if (s.owner === 'player') this.hitProps(s.x, s.y, s.z, 1, 8);
						alive = false;
						break;
					}
					if (s.owner === 'player') {
						for (const prop of this.props) if (!prop.gone && prop.type === 'cristal' && Math.hypot(prop.x + 0.5 - s.x, prop.y + 0.5 - s.y, prop.z + 0.5 - s.z) < 1) this.hurtProp(prop, 9), alive = false;
						for (const m of this.mobs) {
							if (m.dead || s.y < m.y - 0.2 || s.y > m.y + m.height + 0.2 || Math.hypot(m.x - s.x, m.z - s.z) > m.width / 2 + s.size) continue;
							this.hurtMob(m, s.damage, { ranged: true, push: 3, fromX: s.x - s.vx, fromZ: s.z - s.vz });
							alive = false;
							break;
						}
					} else if (s.y > p.y - 0.2 && s.y < p.y + p.height && Math.hypot(p.x - s.x, p.z - s.z) < 0.35 + s.size) {
						if (p.dodge > 0) continue;
						if (this.hurtPlayer(s.damage, { source: s.owner.hp ? s.owner : null }) && s.effect) this.afflict(s.effect);
						alive = false;
					}
				}
				if (alive) keep.push(s);
				else if (s.blast) this.hazard({ x: s.x, y: s.y - 0.5, z: s.z, r: s.blast, warn: 0, life: 2, damage: s.damage, color: 'fire', all: s.owner === 'player', hitsPlayer: s.owner !== 'player' });
				else this.emit('impact', { x: s.x, y: s.y, z: s.z, kind: s.kind });
			}
			this.shots = keep;
		}

		afflict(effect) {
			const time = { slow: 40, poison: 80, wither: 80, weak: 60, levitate: 45 }[effect] ?? 40;
			this.player.status[effect] = time;
		}

		/**
		 * Zona no chão, sempre com aviso antes. Formas: circle, ring, line, cone.
		 * `all` acerta mobs também; `every` repete o dano enquanto durar.
		 */
		hazard(h) {
			const zone = { shape: 'circle', warn: 20, life: 2, damage: 4, color: 'fire', hitsPlayer: true, age: 0, hit: new Set(), ...h, total: h.warn ?? 20 };
			let y = Math.floor(zone.y + 0.01);
			while (zone.y - y < 9 && y > 1 && !this.heightAt(zone.x, y - 1, zone.z)) y--;
			if (zone.y - y < 9 && y < Math.floor(zone.y + 0.01) && y > 1) zone.y = y;
			this.hazards.push(zone);
			return zone;
		}

		touches(h, e) {
			const dx = e.x - h.x, dz = e.z - h.z;
			if (Math.abs(e.y - h.y) > (h.tall ?? 2.6)) return false;
			const distance = Math.hypot(dx, dz);
			const pad = e.width / 2 * 0.6;
			if (h.open && this.covered(e)) return false;
			if (h.shape === 'ring') return Math.abs(distance - h.r) < 0.55 + pad && e.y < h.y + 0.75;
			if (h.shape === 'line') {
				const along = dx * Math.sin(h.angle) + dz * Math.cos(h.angle), side = dx * Math.cos(h.angle) - dz * Math.sin(h.angle);
				return along > -0.5 && along < h.length && Math.abs(side) < h.width / 2 + pad;
			}
			if (h.shape === 'cone') return distance < h.r + pad && inFront(h.angle, dx, dz) > Math.cos(h.arc / 2);
			return distance < h.r + pad;
		}

		stepHazards() {
			for (const h of this.hazards) {
				if (h.follow) h.x = h.follow.x, h.z = h.follow.z;
				if (h.warn > 0) {
					if (--h.warn === 0) {
						h.onStart?.(h);
						if (h.sound !== false) this.emit('sound', { id: h.sound ?? 'blast', x: h.x, y: h.y, z: h.z });
					}
					continue;
				}
				h.age++;
				if (h.shape === 'ring') h.r += h.speed * DT;
				if (h.turn) h.angle += h.turn * DT;
				h.onTick?.(h);
				if (h.every && h.age % h.every === 1) h.hit.clear();
				if (h.hitsPlayer && !h.hit.has(this.player) && this.touches(h, this.player)) {
					h.hit.add(this.player);
					if (h.damage && this.hurtPlayer(h.damage * this.scale.damage, { ignore: !!h.every, cause: h.cause ?? h.color }) && h.effect) this.afflict(h.effect);
					if (h.launch) this.player.vy = h.launch, this.player.grounded = false;
					if (h.push) this.player.vx += Math.sin(h.angle ?? 0) * h.push, this.player.vz += Math.cos(h.angle ?? 0) * h.push;
				}
				if (h.all || h.healMobs) for (const m of this.mobs) {
					if (m.dead || h.hit.has(m) || m === h.owner || !this.touches(h, m)) continue;
					h.hit.add(m);
					if (h.healMobs) m.hp = Math.min(m.maxHp, m.hp + m.maxHp * (m.boss ? 0.0015 : 0.02) * h.healMobs);
					else this.hurtMob(m, h.damage * (h.mobDamage ?? 2.5) * this.gear.gear, { quiet: true });
					if (h.launch && !m.boss) m.vy = h.launch * 0.8;
					if (h.push && !m.boss) m.vx += Math.sin(h.angle ?? 0) * h.push, m.vz += Math.cos(h.angle ?? 0) * h.push;
				}
			}
			this.hazards = this.hazards.filter((h) => h.age < h.life && !(h.shape === 'ring' && h.r > h.max));
		}

		drop(kind, at, value) {
			this.pickups.push({ kind, x: at.x + this.rng.range(-0.4, 0.4), y: at.y + 0.6, z: at.z + this.rng.range(-0.4, 0.4), vy: 3, value, age: 0 });
		}

		stepPickups() {
			const p = this.player;
			this.pickups = this.pickups.filter((item) => {
				item.age++;
				item.vy -= GRAVITY * DT * 0.6;
				const floor = Math.floor(item.y);
				const h = this.heightAt(item.x, floor, item.z);
				item.y += item.vy * DT;
				const ground = floor + h;
				if (h > 0 && item.y < ground) item.y = ground, item.vy = 0;
				else if (item.y < floor && this.heightAt(item.x, floor - 1, item.z) >= 1) item.y = floor, item.vy = 0;
				const dx = p.x - item.x, dz = p.z - item.z, dy = p.y + 0.6 - item.y;
				const distance = Math.hypot(dx, dy, dz);
				if (item.kind === 'soul' && this.carried >= 5) return item.age < 500;
				if (item.age > 10 && distance < 3.4) item.x += dx / distance * 0.35, item.y += dy / distance * 0.35, item.z += dz / distance * 0.35;
				if (item.age > 10 && distance < 0.9) {
					this.collect(item);
					return false;
				}
				return item.age < 900 && item.y > 0;
			});
		}

		collect(item) {
			if (item.kind === 'coin') this.coins += Math.round(item.value * (1 + this.player.coinBonus));
			if (item.kind === 'heart') this.heal(item.value * this.player.maxHp / 20);
			if (item.kind === 'loot') this.addLoot(1, 0.15);
			if (item.kind === 'soul') this.carried = (this.carried ?? 0) + 1;
			if (item.kind === 'spirit') this.mechanic.onSpirit?.(this);
			if (item.kind === 'potion') this.player.potions++;
			this.emit('sound', { id: item.kind === 'coin' ? 'coin' : 'pickup', x: item.x, y: item.y, z: item.z });
		}

		/** Sorteio com piedade: cada baú sem nada épico aumenta a chance do próximo. */
		addLoot(count, luck = 0) {
			const found = [];
			for (let k = 0; k < count; k++) {
				const rank = D.Rarities.indexOf(this.dungeon.rarity);
				const boost = 1 + rank * 0.45 + luck + this.bonus / 100 + this.pity * 0.25;
				const tier = this.rng.weighted(D.LootTiers.map((t, i) => [t, t.weight * (i < 2 ? 1 : boost ** (i * 0.55))]));
				const index = D.LootTiers.indexOf(tier);
				this.pity = index >= 3 ? 0 : this.pity + 1;
				const { boss } = this.dungeon.type;
				let name = this.rng.pick(LOOT[index].filter((n) => boss || n !== 'Relíquia do chefe'));
				if (name === 'Relíquia do chefe') name = `Relíquia: ${boss.name}`;
				if (name === 'Capa da masmorra') name = `Capa: ${this.dungeon.type.name}`;
				const item = { name, tier: tier.id };
				found.push(item);
				this.loot.push(item);
			}
			this.emit('loot', { items: found });
			return found;
		}

		medal() {
			return D.Medals.find((m) => this.time <= this.limit * m.share) ?? null;
		}

		finish(won) {
			this.over = { won, time: this.time, medal: won ? this.medal() : null, kills: this.kills, deaths: this.deaths, coins: this.coins, loot: this.loot, floor: this.floor };
			this.emit('over');
		}

		// Salas

		stepRoom() {
			const { room, player } = this;
			if (!room.visited) {
				room.visited = true;
				this.explored.add(room.id);
			}
			for (const li of room.links) {
				const link = this.links[li];
				if (link.path && (!room.wild || Math.hypot(link.path[0][0] - player.x, link.path[0][2] - player.z) < 34)) link.seen = true;
			}
			if (room.state === 'idle') {
				const inside = Math.max(Math.abs(player.x - room.x - 0.5) / (room.rx + 0.5), Math.abs(player.z - room.z - 0.5) / (room.rz + 0.5));
				const far = room.links.every((li) => !this.links[li].gates || this.links[li].gates.every((gate) => gate.room !== room.id || Math.hypot(gate.cells[4][0] + 0.5 - player.x, gate.cells[4][2] + 0.5 - player.z) > 2.9));
				if (room.wild || (inside < 1 && far && Math.abs(player.y - room.y) < 4)) D.startRoom(this, room);
			}
			for (const active of this.rooms) if (active.state === 'active') D.tickRoom(this, active);
		}

		clearRoom(room) {
			room.state = 'done';
			this.barRoom(room, false);
			for (const m of this.mobs) if (m.home === room && !m.dead) this.killMob(Object.assign(m, { silent: true }));
			this.mechanic.onClear?.(this, room);
			this.emit('sound', { id: 'clear', x: room.x, y: room.y, z: room.z });
			D.giveReward(this, room);
		}
	}

	D.Game = Game;
	D.TICKS = TICKS;
	D.inFront = inFront;
})();
