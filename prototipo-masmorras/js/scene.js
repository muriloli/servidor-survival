(function () {
	const D = globalThis.Dungeon;
	const B = D.Blocks;
	const FULL = [2, 1];

	const REWARD_ICONS = { blessing: 'enchanted_book', coins: 'gold_nugget', loot: 'chest', potion: 'potion', key: 'trial_key', bossKey: 'ominous_trial_key', seal: 'respawn_anchor' };
	const PICKUP_ICONS = { coin: 'gold_nugget', loot: 'enchanted_book', potion: 'potion', soul: 'ghast_tear', spirit: 'ghast_tear' };
	const SHOT_ICONS = { fire: 'fire_charge', fireball: 'fire_charge', potion: 'splash_potion', wind: 'wind_charge', snowball: 'snowball', orb: 'ender_pearl', homing: 'ender_pearl', magic: 'ender_pearl', skull: 'wither_skeleton_skull' };
	const GLOWING = new Set(['blaze', 'magma_cube', 'vex', 'breeze']);
	const LIT_PROPS = new Set(['lanterna', 'esporo', 'coracao', 'cristal', 'portal', 'descida', 'nucleo', 'fenda', 'escudo', 'passagem']);
	D.REWARD_ICONS = REWARD_ICONS;

	const mix = (a, b, t) => a + (b - a) * t;
	const turn = (a, b, t) => a + (((b - a) % (Math.PI * 2) + Math.PI * 3) % (Math.PI * 2) - Math.PI) * t;

	/** Guarda a posição anterior: a simulação roda a 20 passos por segundo e o desenho não. */
	D.remember = function (g) {
		if (g.giant) g.giant.was = [g.giant.x, g.giant.y, g.giant.z, g.giant.yaw];
		for (const e of [g.player, ...g.mobs, ...g.shots, ...g.pickups]) {
			e.was = [e.x, e.y, e.z, e.yaw ?? 0];
			if (e.hp) e.walked = (e.walked ?? 0) + Math.hypot(e.x - (e.lastX ?? e.x), e.z - (e.lastZ ?? e.z)), e.lastX = e.x, e.lastZ = e.z;
		}
	};
	const place = (e, t) => (e.was ? [mix(e.was[0], e.x, t), mix(e.was[1], e.y, t), mix(e.was[2], e.z, t), turn(e.was[3], e.yaw ?? 0, t)] : [e.x, e.y, e.z, e.yaw ?? 0]);
	D.placeOf = place;

	/** Em morro e degrau, o aviso acompanha o chão bloco por bloco. */
	function drape(g, h) {
		const reach = h.shape === 'line' ? h.length : h.r, cells = [];
		for (let z = Math.floor(h.z - reach); z <= h.z + reach; z++) for (let x = Math.floor(h.x - reach); x <= h.x + reach; x++) {
			if (!g.touches({ ...h, tall: 99, open: false }, { x: x + 0.5, y: h.y, z: z + 0.5, width: 1 })) continue;
			for (let k = 0; k < 17; k++) {
				const y = Math.floor(h.y) + (k % 2 ? -1 : 1) * ((k + 1) >> 1);
				if (!g.canStand(x, y, z)) continue;
				cells.push([x, y + 0.04, z]);
				break;
			}
		}
		return cells;
	}

	const { times, move, turn: spin } = D.PortalKit;

	/** Criatura do portal, céu e pupila: só existem nas terras gigantes. */
	D.landscape = function (renderer, dungeon, giant, t, time, player) {
		if (!dungeon.giant) return {};
		const { theme } = dungeon.type, { look } = renderer;
		const [x, y, z, yaw] = place(giant, t);
		const color = D.hex(dungeon.rarity.color).map((c) => c / 255);
		const state = {
			awake: giant.awake ?? 1, hunt: giant.hunt, time, fly: giant.fly, fire: giant.fire, beat: giant.beat,
			strike: giant.arm && { ...giant.arm, x: giant.arm.x - x, y: giant.arm.y - y, z: giant.arm.z - z },
			look: (a, b, limit) => D.clamp(turn(yaw, Math.atan2(player.x - x - a, player.z - z - b), 1) - yaw, -limit, limit),
			pitch: (a, b, c, limit) => D.clamp(Math.atan2(y + b - player.y, Math.hypot(player.x - x - a, player.z - z - c)) - (giant.tilt ?? 0), -limit, limit),
		};
		const base = times(move(x, y, z), spin(giant.tilt ?? 0, yaw, 0));
		const { shown, joints } = D.posePieces(dungeon.giant.parts, renderer.pieces, state, base);
		const rifts = dungeon.giant.rifts.map((r) => ({ ...r, open: Math.max(0.02, state.awake), time, color, matrix: times(r.parent ? joints.get(r.parent) : base, move(...r.at)) }));
		const { giant: { x: cx, z: cz }, sky } = dungeon.world;
		const tone = look.fog, glow = color.map((c) => c * 0.8);
		return {
			parts: giant.fly ? [] : shown, rifts,
			sky: sky === 'closed' ? null : { uTop: tone.map((c) => c * 0.35), uGlow: glow, uCloud: tone.map((c) => c * 1.5), uCenter: [cx, dungeon.world.ny + 10, cz], uStorm: theme.storm ?? 0, uAwake: 1, uTime: time, uNight: 0 },
		};
	};

	D.Scene = class {
		constructor(renderer) {
			this.r = renderer;
			this.links = [];
			this.arcs = [];
		}

		near(x, z, limit = 48) {
			const [ex, , ez] = this.r.camera.eye;
			return this.r.mode !== 'first' || Math.hypot(x - ex, z - ez) < limit;
		}

		/** Tudo o que se mexe na partida. `t` é a fração entre dois passos da simulação. */
		fill(solid, glow, g, t) {
			this.solid = solid, this.glow = glow, this.g = g, this.t = t;
			this.time = g.tick + t;
			this.gates();
			for (const room of g.rooms) for (const hedge of room.hedges ?? []) if (hedge.up) for (const [x, y, z] of hedge.cells) for (let h = 0; h < 2; h++) this.r.block(solid, 'azalea_leaves', x, y + h, z);
			for (const prop of g.props) if (!prop.gone && this.near(prop.x, prop.z)) this.prop(prop);
			this.traps();
			this.liquids();
			for (const h of g.hazards) this.hazard(h);
			for (const mob of g.mobs) if (!mob.dead && this.near(mob.x, mob.z, 60)) this.mob(mob);
			if (g.giant?.fly && !g.giant.landed) this.dragon(g.giant);
			if (g.giant?.blow) this.blizzard(g.giant);
			if (g.trail) this.whiteout(g);
			if (g.shadow) D.drawModel(glow, 'enderman', g.shadow.x, g.shadow.y, g.shadow.z, Math.atan2(g.player.x - g.shadow.x, g.player.z - g.shadow.z), 0.9, { time: this.time, swing: this.time * 0.2, pace: 0.4 }, [0, 0], [0, 0, 0, 0.75]);
			for (const s of g.shots) this.shot(s);
			for (const p of g.pickups) this.pickup(p);
			this.arcs = this.arcs.filter((a) => a.until > this.time);
			for (const arc of this.arcs) this.zigzag(arc.from, arc.to, arc.color);
		}

		/** Só o que faz parte da planta: portas trancadas e objetos, para a visão de cima. */
		fillPlan(solid, glow, world, plan) {
			this.solid = solid, this.glow = glow, this.t = 0, this.time = 0;
			if (world.giant?.portal === 'dragao') this.dragon({ ...world.giant });
			this.g = { links: plan.links, props: world.props, rooms: plan.rooms, hazards: [], world, player: { x: 0, z: 0 } };
			for (const link of plan.links) {
				if (!link.gates || !link.lock) continue;
				const gate = link.gates[0];
				for (const [x, y, z] of gate.cells) this.r.block(solid, this.gateBlock(link, false), x, y, z, { meta: gate.dir & 1 });
			}
			for (const prop of world.props) this.prop(prop);
		}

		gateBlock(link, barred) {
			if (barred) return 'iron_bars';
			if (link.lock === 'key') return link.key.block;
			if (link.lock === 'boss') return 'chiseled_deepslate';
			if (link.lock === 'secret') return 'cracked_stone_bricks';
			return 'iron_bars';
		}

		gates() {
			const { g, r, solid } = this;
			for (const link of g.links) {
				if (!link.gates) continue;
				for (const [side, gate] of link.gates.entries()) {
					const [x, y, z] = gate.cells[4];
					if (!this.near(x, z)) continue;
					if (gate.closed) {
						const locked = !link.open && side === g.lockSide(link);
						for (const c of gate.cells) r.block(solid, this.gateBlock(link, !locked), ...c, { meta: gate.dir & 1 });
					}
					this.doorSign(link, gate, side);
				}
			}
		}

		/** A recompensa da próxima sala aparece na porta, para escolher o caminho sabendo o que há nele. */
		doorSign(link, gate) {
			const { g, r } = this;
			if (link.secret) return;
			const target = g.rooms[gate.room];
			if (target.state !== 'idle' || g.room === target) return;
			const icon = D.RoomKinds[target.kind].last ? D.KindIcons[target.kind] : REWARD_ICONS[target.reward];
			if (!icon) return;
			const [x, y, z] = gate.cells[4];
			const distance = Math.hypot(x + 0.5 - g.player.x, z + 0.5 - g.player.z);
			if (distance > 15 || distance < 1.2) return;
			const [dx, dz] = D.DIRS[gate.dir];
			r.sprite(this.solid, D.iconTile(icon), x + 0.5 + dx * 0.6, y + 2.45, z + 0.5 + dz * 0.6, 0.3);
		}

		prop(prop) {
			const { r, solid, glow, g, time } = this;
			const kind = D.PropKinds[prop.type];
			const { x, y, z } = prop;
			const light = LIT_PROPS.has(prop.type) ? [1, 1] : r.light(x + 0.5, y + 0.5, z + 0.5);
			const block = (id, px = x, py = y, pz = z, options = {}) => r.block(solid, id, px, py, pz, { light, ...options });
			const shake = prop.flash > 0 ? Math.sin(time * 2) * 0.06 : 0;
			const spin = time * 0.05;
			switch (prop.type) {
				case 'bau': {
					const room = g.rooms[prop.room];
					const yaw = Math.abs(room.x - x) > Math.abs(room.z - z) ? (room.x > x ? Math.PI / 2 : -Math.PI / 2) : room.z >= z ? 0 : Math.PI;
					prop.lid = mix(prop.lid ?? 0, prop.open ? 1 : 0, 0.12);
					if (prop.mimic && !prop.open && Math.sin(time * 0.05 + prop.id) > 0.97) prop.lid = 0.12;
					this.chest(x + 0.5, y, z + 0.5, yaw, prop.lid, light);
					return;
				}
				case 'premio': {
					block('chiseled_stone_bricks', x, y, z, { scale: 0.75 });
					const icon = prop.reward === 'blessing' ? 'enchanted_book' : prop.reward === 'bossKey' ? 'ominous_trial_key' : prop.key.block;
					r.sprite(solid, D.iconTile(icon), x + 0.5, y + 1.25 + Math.sin(time * 0.08) * 0.06, z + 0.5, 0.28);
					return;
				}
				case 'portal': case 'descida': case 'passagem': {
					for (const [px, pz] of [[0, -1], [0, 1]]) for (let h = 0; h < 3; h++) block('crying_obsidian', x + px, y + h, z + pz, { scale: 0.6 });
					block('crying_obsidian', x, y + 2.6, z, { scale: 0.6 });
					const c = prop.type === 'descida' ? [0.9, 0.45, 0.25] : prop.type === 'passagem' ? [0.35, 0.85, 0.75] : [0.55, 0.3, 0.9];
					r.cuboid(glow, x + 0.46, y + 0.05, z - 0.2, x + 0.54, y + 2.6, z + 1.2, [...c, 0.55]);
					return;
				}
				case 'cristal':
					for (let h = 0; h < 4; h++) block('amethyst_block', x, y + h, z, { scale: 1 - h * 0.12, spin: h * 0.4, color: prop.hp < prop.maxHp ? [1, 0.8, 0.9, 1] : [1, 1, 1, 1] });
					block('beacon', x, y + 4.1, z, { scale: 0.7, spin });
					return;
				case 'lanterna':
					block('polished_blackstone', x, y, z, { scale: 0.45, height: 2.2 });
					block('soul_lantern', x, y + 0.98, z);
					return;
				case 'nucleo': block('beacon', x + shake, y, z, { spin: 0 }); return;
				case 'braseiro': case 'fogueira':
					block('campfire');
					if (prop.lit > 0 || prop.type === 'fogueira') this.fire(x, y + 0.35, z, 0.8, false);
					return;
				case 'selo': block('respawn_anchor', x, y, z, { meta: prop.lit ? 1 : 0, light: prop.lit ? [1, 1] : light }); return;
				case 'alavanca': case 'comporta': case 'nivel': case 'relogio':
					block('lever', x, y, z, { meta: prop.used || prop.flash > 0 ? 1 : 0 });
					break;
				case 'sino':
					block('stone_bricks', x, y, z, { scale: 0.5 });
					r.block(solid, 'bell', x + shake, y + 0.35, z, { light, color: prop.flash > 0 ? [1.5, 1.4, 1, 1] : [1, 1, 1, 1], scale: 0.75 + (prop.order ?? 0) * 0.12 });
					return;
				case 'banca':
					block('barrel');
					if (!prop.used) r.sprite(solid, D.iconTile(['potion', 'enchanted_book', 'chest'][prop.slot]), x + 0.5, y + 1.35, z + 0.5, 0.25);
					if (prop.slot === 1) D.drawModel(solid, '_trader', x + 0.5, y, z - 0.9, 0, 1, { time }, light, [1, 1, 1, 1]);
					return;
				case 'pedestal': block('lodestone'); return;
				case 'esporo': block('shroomlight', x, y, z, { scale: 0.8 + Math.sin(time * 0.12 + prop.id) * 0.05 }); return;
				case 'calice': case 'caldeirao': block('cauldron'); if (prop.type === 'caldeirao') r.sprite(solid, D.iconTile('potion'), x + 0.5, y + 1.3, z + 0.5, 0.2); return;
				default: {
					let px = x, pz = z;
					if (prop.from && time - prop.from[2] < 5) {
						const k = (time - prop.from[2]) / 5;
						px = mix(prop.from[0], x, k), pz = mix(prop.from[1], z, k);
					}
					if (kind.floor && prop.type !== 'trilho') r.block(solid, kind.block, px, y - 0.94, pz, { light, scale: 1.02 });
					else block(kind.block, px + shake, y, pz);
				}
			}
			if (prop.maxHp > 10 && prop.hp < prop.maxHp && prop.hp > 0) r.bar(solid, x + 0.5, y + 1.5, z + 0.5, 0.45, prop.hp / prop.maxHp, [0.9, 0.6, 0.25]);
		}

		chest(x, y, z, yaw, open, light) {
			const c = Math.cos(yaw), s = Math.sin(yaw);
			// O modelo do baú tem a origem no canto; aqui ele gira pelo centro.
			D.drawModel(this.solid, '_chest', x - 0.5 * c - 0.5 * s, y, z + 0.5 * s - 0.5 * c, yaw, 1, { open }, light, [1, 1, 1, 1]);
		}

		fire(x, y, z, scale, soul) {
			this.r.block(this.solid, soul ? 'soul_fire' : 'fire', x, y, z, { light: FULL, scale, height: 1 + Math.sin(this.time * 0.9 + x * 3 + z) * 0.15 });
		}

		traps() {
			const { g, r, solid } = this;
			for (const trap of g.world.traps ?? []) {
				if (!this.near(trap.cells[0]?.[0] ?? 0, trap.cells[0]?.[2] ?? 0, 30)) continue;
				const height = trap.state === 'on' ? 0.75 : trap.state === 'warn' ? 0.12 : 0;
				for (const [x, y, z] of trap.cells) {
					if (trap.kind === 'chama') {
						r.block(solid, 'magma_block', x, y - 0.97, z, { scale: 1.01 });
						if (trap.state === 'on') this.fire(x, y, z, 1, false);
						continue;
					}
					r.cuboid(solid, x + 0.08, y, z + 0.08, x + 0.92, y + 0.02, z + 0.92, [0.2, 0.2, 0.22, 1]);
					if (height) for (const [a, b] of [[0.25, 0.25], [0.75, 0.25], [0.25, 0.75], [0.75, 0.75]]) r.cuboid(solid, x + a - 0.05, y, z + b - 0.05, x + a + 0.05, y + height, z + b + 0.05, [0.62, 0.64, 0.68, 1]);
				}
			}
		}

		plane(out, id, x0, y, z0, x1, z1, color, light) {
			const quad = D.blockQuads(id).find((q) => q.side === 'up');
			const tint = D.tintOf(id, this.r.world.theme);
			for (const [px, , pz, u, v] of quad.points) out.vertex(px > 0.5 ? x1 : x0, y, pz > 0.5 ? z1 : z0, u, v, quad.tile, tint[0] / 255 * color[0], tint[1] / 255 * color[1], tint[2] / 255 * color[2], color[3], light);
		}

		liquids() {
			for (const room of this.g.rooms) {
				if (room.liquid && this.near(room.x, room.z, 40)) {
					const { kind, y } = room.liquid;
					const out = kind === 'water' ? this.glow : this.solid;
					if (y > room.y) this.floor(room, () => true, (x, z) => this.plane(out, kind, x, y, z, x + 1, z + 1, [1, 1, 1, kind === 'water' ? 0.62 : 1], this.r.light(x, y + 0.5, z)));
				}
				if (room.edge) {
					const { share, on } = room.edge;
					this.floor(room, (dx, dz) => Math.max(Math.abs(dx) / room.rx, Math.abs(dz) / room.rz) >= share, (x, z) => this.plane(this.glow, 'lava', x, room.y + (on ? 0.35 : 0.04), z, x + 1, z + 1, [1, 1, 1, on ? 1 : 0.45], FULL));
				}
			}
		}

		floor(room, test, draw) {
			for (let dz = -room.rz; dz <= room.rz; dz++) for (let dx = -room.rx; dx <= room.rx; dx++) if (D.insideRoom(room, dx, dz) && test(dx, dz)) draw(room.x + dx, room.z + dz);
		}

		hazard(h) {
			const { r, g, solid, glow, time } = this;
			const live = h.warn <= 0;
			if (h.cart) {
				D.drawModel(solid, '_minecart', h.x, h.y + 0.1, h.z, h.angle + Math.PI / 2, 1.3, {}, r.light(h.x, h.y, h.z), [1, 1, 1, 1]);
				return;
			}
			if (h.hand) {
				r.cuboid(solid, -h.width / 2, h.y + 0.15, 0, h.width / 2, h.y + 0.5, h.length, [0.72, 0.42, 0.28, 1], h.angle, h.x, h.z);
				return;
			}
			if (!live) return;
			const tone = D.hex(D.TONES[h.color] ?? D.TONES.danger).map((c) => c / 255);
			if (h.column) r.cuboid(glow, h.x - h.r * 0.6, h.y, h.z - h.r * 0.6, h.x + h.r * 0.6, h.y + 4.5, h.z + h.r * 0.6, [...tone, 0.4]);
			else if (h.bolt) this.zigzag([h.x, h.y + 14, h.z], [h.x, h.y, h.z], [1, 1, 0.8]);
			else if (h.wall) r.cuboid(solid, -h.width / 2, h.y, 0, h.width / 2, h.y + 1.6, h.length, [...tone, 1], h.angle, h.x, h.z);
			else if (h.shape === 'line' && h.color === 'fire' && h.width > 4) {
				const count = Math.round(h.length * 1.6);
				for (let k = 0; k < count; k++) {
					const ahead = (k + 0.5) / count * h.length, side = ((k * 0.618) % 1 - 0.5) * h.width;
					const cell = [h.x + Math.sin(h.angle) * ahead + Math.cos(h.angle) * side, h.z + Math.cos(h.angle) * ahead - Math.sin(h.angle) * side];
					if (this.near(...cell, 40)) this.fire(cell[0] - 0.5, h.floor?.(...cell) ?? h.y, cell[1] - 0.5, 1.1, false);
				}
			}
			else if (h.shape === 'line' && h.every) r.cuboid(glow, -h.width / 2, h.y + 0.5, 0, h.width / 2, h.y + 1.2, h.length, [...tone, 0.75], h.angle, h.x, h.z);
			else if (h.shape === 'ring') {
				// A onda levanta os blocos do chão por onde passa.
				const reach = Math.ceil(h.r + 1), cx = Math.floor(h.x), cz = Math.floor(h.z);
				for (let dz = -reach; dz <= reach; dz++) for (let dx = -reach; dx <= reach; dx++) {
					const off = Math.abs(Math.hypot(cx + dx + 0.5 - h.x, cz + dz + 0.5 - h.z) - h.r);
					if (off < 0.8 && !B.solid(g.world.get(cx + dx, Math.floor(h.y), cz + dz))) r.block(solid, g.world.theme.base, cx + dx, h.y - 0.35 - off * 0.5, cz + dz);
				}
			} else if (h.color === 'fire' && (h.shape === 'circle' || h.shape === 'cone')) {
				const count = h.shape === 'cone' ? Math.max(14, Math.round(h.r * 2.2)) : Math.min(10, 3 + Math.floor(h.r * h.r));
				for (let k = 0; k < count; k++) {
					const spread = h.shape === 'cone' ? h.angle + (k / count - 0.5) * h.arc : k * 2.4;
					const reach = h.r * Math.sqrt(((k * 0.618 + time * 0.03) % 1) * 0.9 + 0.05);
					this.fire(h.x + Math.sin(spread) * reach - 0.5, h.y, h.z + Math.cos(spread) * reach - 0.5, 0.8, false);
				}
			} else if (h.color === 'water' && h.shape === 'cone') {
				for (let k = 0; k < 26; k++) {
					const t = (k * 0.618 + time * 0.05) % 1, spread = h.angle + ((k * 0.37) % 1 - 0.5) * h.arc;
					r.block(solid, k % 3 ? 'snow_block' : 'packed_ice', h.x + Math.sin(spread) * (2.5 + t * (h.r - 2.5)) - 0.5, h.y + mix(2.6, 0.2, t) + Math.sin(k * 5) * 0.5, h.z + Math.cos(spread) * (2.5 + t * (h.r - 2.5)) - 0.5, { scale: 0.18 + (k % 4) * 0.09, spin: k + time * 0.2 });
				}
			}
		}

		/** Zonas pintadas no chão, na ordem de desenho. */
		zones(g) {
			const list = g.hazards.filter((h) => !h.cart && !h.hand && !h.wall);
			for (const h of list) if (h.drape) h.cells ??= drape(g, h);
			for (const h of g.hazards) if (h.hand) list.push({ ...h, warn: 0 });
			for (const room of g.rooms) {
				if (room.state !== 'active') continue;
				if (room.kind === 'ritual' && room.circle) list.push({ shape: 'ring', x: room.x + 0.5, y: room.y, z: room.z + 0.5, r: room.circle, color: 'blood', soft: true });
				if (room.rift) list.push({ shape: 'circle', x: room.x + 0.5, y: room.y, z: room.z + 0.5, r: 2 + room.rift * Math.min(room.rx, room.rz), color: 'magic', soft: true });
			}
			if (g.beam) list.push({ shape: 'cone', ...g.beam, color: '#fff0b0', soft: true });
			return list;
		}

		/** O dragão que ronda a Cidade em Cinzas é o mesmo que espera na arena. */
		dragon(d) {
			const { time, solid } = this;
			const [x, y, z, yaw] = place(d, this.t);
			const joints = D.bossJoints(d, 'fire_dragon', { time, fly: true, swing: 0, pace: 0, head: [0, 0], elapsed: 0 });
			D.drawModel(solid, 'fire_dragon', x, y, z, yaw, 5, { time, joints }, [0.15, 1], [1, 1, 1, 1]);
			if (d.fire > 0.2) this.flame(x, y, z, yaw, 13, this.g.player.y);
		}

		/** A neve corre para a montanha enquanto ela puxa o ar; depois volta como uma parede. */
		blizzard(m) {
			const { r, solid, glow, time, g: { player: p } } = this;
			const away = Math.atan2(p.x - m.home.x, p.z - m.home.z), far = Math.hypot(p.x - m.home.x, p.z - m.home.z);
			const ax = Math.sin(away), az = Math.cos(away), front = m.front && m.front + this.t * 7;
			const flow = front ? (front > far ? 1.5 : 0) : -0.35;
			if (flow) for (let k = 0; k < 90; k++) {
				const run = (((k * 0.618 + time * flow / 44) % 1 + 1) % 1 - 0.5) * 44, side = ((k * 0.383) % 1 - 0.5) * 40;
				r.sprite(glow, 0, p.x + ax * run + az * side, p.y + ((k * 0.727) % 1) * 11, p.z + az * run - ax * side, 0.05 + (k % 3) * 0.02, [0.92, 0.96, 1, 0.8]);
			}
			if (!front || front > far + 40) return;
			for (let k = -26; k <= 26; k++) {
				const angle = away + k * 1.9 / Math.max(front, 24);
				for (let row = 0; row < 5; row++) {
					const lag = ((k * 7 + row * 3) % 5) * 0.7, x = m.home.x + Math.sin(angle) * (front - lag), z = m.home.z + Math.cos(angle) * (front - lag), y = p.y - 1.5 + row * 2.2 + Math.sin(k * 3 + row) * 0.7;
					r.sprite(glow, 0, x, y, z, 1.7 - row * 0.16, [0.9, 0.95, 1, 0.34 - row * 0.045]);
					if ((k + row) % 3 === 0) r.block(solid, k % 2 ? 'snow_block' : 'packed_ice', x, y, z, { scale: 0.3 + (row % 3) * 0.16, spin: time * 0.3 + k });
				}
			}
		}

		/** A nevasca que persegue: chão branco, neve caindo e um paredão de neve na frente dela. */
		whiteout(g) {
			const { r, solid, glow, time } = this, { world } = g, front = Math.floor(g.front);
			for (let depth = Math.max(1, front - 40); depth <= front; depth++) for (const i of g.trail[depth] ?? []) {
				const x = i % world.nx, y = Math.floor(i / world.layer), z = Math.floor((i % world.layer) / world.nx);
				if (!this.near(x, z, 30)) continue;
				const seed = D.cellNoise(x, y, z, 5), fall = (seed * 7 + time * 0.03) % 1;
				this.plane(glow, 'snow_block', x, y + 0.07, z, x + 1, z + 1, [1, 1, 1, 0.4], r.light(x, y + 0.5, z));
				r.sprite(glow, 0, x + seed + Math.sin(time * 0.05 + seed * 9) * 0.4, y + 4 - fall * 4, z + (seed * 13) % 1, 0.07, [0.94, 0.97, 1, 0.85]);
				if (depth < front - 1) continue;
				for (let row = 0; row < 4; row++) r.sprite(glow, 0, x + 0.5 + Math.sin(time * 0.07 + seed * 20 + row) * 0.3, y + 0.4 + row, z + 0.5, 1.25 - row * 0.14, [0.8, 0.89, 1, 0.26 - row * 0.045]);
				if (seed > 0.6) r.block(solid, 'snow_block', x + 0.5, y + 0.4 + (seed * 31 + time * 0.02) % 1 * 2.5, z + 0.5, { scale: 0.2 + seed * 0.2, spin: time * 0.1 + seed * 9 });
			}
		}

		/** Jato de fogo da boca até o chão. */
		flame(x, y, z, yaw, neck, floor) {
			for (let k = 0; k < 16; k++) {
				const t = (k / 16 + this.time * 0.045) % 1, spread = t * 2.6;
				const ahead = neck + t * 9, side = Math.sin(k * 2.4) * spread;
				this.fire(x + Math.sin(yaw) * ahead + Math.cos(yaw) * side - 0.5, mix(y + 1, floor, t), z + Math.cos(yaw) * ahead - Math.sin(yaw) * side - 0.5, 0.8 + t * 1.6, false);
			}
		}

		mob(m) {
			const { r, solid, glow, g, t, time } = this;
			const [x, y, z, yaw] = place(m, t);
			const pace = m.was ? Math.min(1, Math.hypot(m.x - m.was[0], m.z - m.was[2]) * 7) : 0;
			m.pace = mix(m.pace ?? 0, pace, 0.2);
			const windup = m.windup > 0;
			m.swingAt ??= -99;
			if (m.wasWinding && !windup) m.swingAt = time;
			m.wasWinding = windup;
			const attack = windup ? 0.25 + Math.sin(time * 0.5) * 0.04 : Math.max(0, 1 - (time - m.swingAt) / 7);
			const aimX = g.player.x - x, aimZ = g.player.z - z;
			const rise = m.rising > 0 ? m.rising / 20 : 0;
			const height = m.height ?? 1.9;
			const light = GLOWING.has(m.id) ? [1, 1] : r.light(x, y + height * 0.5, z);
			if (m.base?.own) light[0] = Math.max(light[0], 0.6);
			let color = [1, 1, 1, 1];
			if (m.hurt > 0) color = [1.5, 0.55, 0.55, 1];
			else if (m.fuse > 0 && Math.floor(time / 3) % 2) color = [2, 2, 2, 1];
			else if (windup) color = [1.35, 1.1, 0.9, 1];
			if (m.illusion) color = [color[0] * 0.8, color[1] * 0.85, color[2] * 1.2, 0.55];
			const ranged = m.base?.role === 'distancia' && ['skeleton', 'stray', 'bogged', 'parched', 'pillager', 'piglin', 'illusioner'].includes(m.id);
			const hop = m.base?.ai === 'hopper' ? 1 + D.clamp((m.vy ?? 0) * 0.03, -0.2, 0.25) : 1;
			const state = { swing: (m.walked ?? 0) * 2.4 / Math.max(0.5, m.scale ?? 1), pace: m.pace, time, head: [D.clamp(-(turn(yaw, Math.atan2(aimX, aimZ), 1) - yaw), -0.9, 0.9), 0], attack, aim: ranged && m.windup > 0, squash: hop, clear: glow };
			if (D.BossRigs[m.id]) {
				const doing = m.stun > 0 ? 'stun' : m.phasing > 0 ? 'phasing' : m.act ?? null;
				if (m.doing !== doing) m.doing = doing, m.doingAt = time;
				state.joints = D.bossJoints(m, m.id, { ...state, act: m.act?.name, stun: m.stun > 0, phasing: m.phasing > 0, elapsed: time - m.doingAt });
				if (m.breathing) this.flame(x, y, z, yaw, 10, m.home.y);
			}
			const out = m.illusion ? glow : solid;
			if (m.id === 'mimic') this.chest(x, y + Math.abs(Math.sin(time * 0.4)) * 0.3 * m.pace, z, yaw, 0.35 + Math.abs(Math.sin(time * 0.35)) * 0.4, light);
			else D.drawModel(out, m.id, x, y - rise * height, z, yaw, m.scale ?? 1, state, light, color);
			if (m.shield > 0) r.cuboid(glow, x - m.width * 0.75, y, z - m.width * 0.75, x + m.width * 0.75, y + height + 0.1, z + m.width * 0.75, [0.75, 0.85, 0.95, 0.28]);
			if (m.iced > g.tick) r.cuboid(glow, x - m.width * 0.8, y, z - m.width * 0.8, x + m.width * 0.8, y + height + 0.2, z + m.width * 0.8, [0.62, 0.82, 1, 0.55]);
			if (m.immune) r.cuboid(glow, x - m.width * 0.8, y, z - m.width * 0.8, x + m.width * 0.8, y + height + 0.2, z + m.width * 0.8, [0.65, 0.4, 0.95, 0.35]);
			const trait = m.elite && m.traits?.[0];
			const tone = trait ? D.hex((D.EliteTraits.find((e) => e.id === (trait.id ?? trait)) ?? trait).color).map((c) => c / 255) : [0.85, 0.25, 0.2];
			if (!m.boss && !m.illusion && (m.elite || m.hp < m.maxHp)) r.bar(solid, x, y + height + 0.4, z, m.elite ? 0.7 : 0.42, m.hp / m.maxHp, tone);
			if (m.leader) r.sprite(solid, D.iconTile('nether_star'), x, y + height + 0.75, z, 0.2);
			if (m.base?.shot === 'beam' && m.windup > 0) this.ray([x, y + height * 0.6, z], [g.player.x, g.player.y + 1, g.player.z], [0.5, 0.9, 0.75, 0.3 + 0.5 * (1 - m.windup / 34)], 0.06);
		}

		ray(a, b, color, width) {
			const d = [b[0] - a[0], b[1] - a[1], b[2] - a[2]];
			const f = this.r.basis.f;
			const n = [d[1] * f[2] - d[2] * f[1], d[2] * f[0] - d[0] * f[2], d[0] * f[1] - d[1] * f[0]];
			const l = Math.hypot(...n) / width || 1;
			for (const [p, k] of [[a, 1], [a, -1], [b, -1], [b, 1]]) this.glow.vertex(p[0] + n[0] / l * k, p[1] + n[1] / l * k, p[2] + n[2] / l * k, 0, 0, 0, ...color, FULL);
		}

		zigzag(a, b, color) {
			let from = a;
			for (let k = 1; k <= 6; k++) {
				const t = k / 6;
				const jitter = k < 6 ? 0.35 : 0;
				const to = a.map((v, i) => mix(v, b[i], t) + Math.sin(this.time * 7 + k * 5 + i * 2) * jitter);
				this.ray(from, to, [...color, 0.95], 0.07);
				from = to;
			}
		}

		shot(s) {
			const [x, y, z] = place(s, this.t);
			if (s.kind === 'arrow') {
				const l = Math.hypot(s.vx, s.vy, s.vz) || 1;
				const d = [s.vx / l, s.vy / l, s.vz / l];
				const side = Math.hypot(d[0], d[2]) || 1;
				const n = [d[2] / side, 0, -d[0] / side];
				const u = [-d[1] * d[0] / side, side, -d[1] * d[2] / side];
				const light = this.r.light(x, y, z);
				const tile = D.iconTile('arrow');
				for (const w of [n, u]) for (const [along, across, tu, tv] of [[-0.45, -0.45, 0, 0.5], [0.45, -0.45, 0.5, 0], [0.45, 0.45, 1, 0.5], [-0.45, 0.45, 0.5, 1]]) {
					this.solid.vertex(x + d[0] * along + w[0] * across * 0.4, y + d[1] * along + w[1] * across * 0.4, z + d[2] * along + w[2] * across * 0.4, tu, tv, tile, 1, 1, 1, 1, light);
				}
				return;
			}
			if (s.kind === 'dash') return;
			this.r.sprite(this.solid, D.iconTile(SHOT_ICONS[s.kind] ?? 'ender_pearl'), x, y, z, Math.max(0.22, s.size * (s.kind === 'fireball' ? 1.6 : 0.8)));
		}

		pickup(p) {
			const [x, y, z] = place(p, this.t);
			const bob = Math.sin((p.age + this.t) * 0.12) * 0.06 + 0.25;
			if (p.age > 760 && Math.floor(p.age / 6) % 2) return;
			if (p.kind === 'heart') return this.r.sprite(this.solid, D.heartTile(), x, y + bob, z, 0.2);
			this.r.sprite(this.solid, D.iconTile(PICKUP_ICONS[p.kind]), x, y + bob, z, p.kind === 'coin' ? 0.17 : 0.24, p.kind === 'soul' || p.kind === 'spirit' ? [0.6, 1.3, 1.4, 1] : [1, 1, 1, 1]);
		}

		// Mão do jogador

		/** Transforma um ícone em uma peça de um pixel de espessura, como o jogo faz com itens na mão. */
		itemMesh(name) {
			this.items ??= new Map();
			if (this.items.has(name)) return this.items.get(name);
			const tile = D.iconTile(name);
			const data = this.r.sheet.getContext('2d').getImageData(tile % 32 * 16, Math.floor(tile / 32) * 16, 16, 16).data;
			const on = (x, y) => x >= 0 && y >= 0 && x < 16 && y < 16 && data[(y * 16 + x) * 4 + 3] > 100;
			const faces = [];
			const d = 0.5;
			for (let y = 0; y < 16; y++) for (let x = 0; x < 16; x++) {
				if (!on(x, y)) continue;
				const u = (x + 0.5) / 16, v = (y + 0.5) / 16;
				const X = x - 8, Y = 8 - y;
				const put = (shade, ...p) => faces.push({ shade, u, v, p });
				put(1, [X, Y, d], [X, Y - 1, d], [X + 1, Y - 1, d], [X + 1, Y, d]);
				put(0.8, [X + 1, Y, -d], [X + 1, Y - 1, -d], [X, Y - 1, -d], [X, Y, -d]);
				if (!on(x - 1, y)) put(0.75, [X, Y, -d], [X, Y - 1, -d], [X, Y - 1, d], [X, Y, d]);
				if (!on(x + 1, y)) put(0.75, [X + 1, Y, d], [X + 1, Y - 1, d], [X + 1, Y - 1, -d], [X + 1, Y, -d]);
				if (!on(x, y - 1)) put(0.95, [X, Y, -d], [X, Y, d], [X + 1, Y, d], [X + 1, Y, -d]);
				if (!on(x, y + 1)) put(0.6, [X, Y - 1, d], [X, Y - 1, -d], [X + 1, Y - 1, -d], [X + 1, Y - 1, d]);
			}
			const mesh = { tile, faces };
			this.items.set(name, mesh);
			return mesh;
		}

		hand(out, g, t, swing) {
			const p = g.player;
			const { eye } = this.r.camera;
			const { s, u, f } = this.r.basis;
			const bow = p.draw > 0;
			const name = bow ? (p.draw < 7 ? 'bow_pulling_0' : p.draw < 14 ? 'bow_pulling_1' : 'bow_pulling_2') : 'iron_sword';
			const mesh = this.itemMesh(name);
			const bob = Math.sin((p.walked ?? 0) * 2.2) * 0.012 * Math.min(1, p.moving ?? 0);
			const k = Math.sin(swing * Math.PI);
			const position = bow ? [0.2, -0.2, 0.62] : [0.5 - k * 0.3, -0.33 + bob + k * 0.08, 0.72];
			// Rotações: guinada, inclinação e giro do item no espaço da câmera.
			const [ry, rx, rz] = bow ? [1.35, 0, 0.75] : [0.25 - k * 0.5, 0.35 + k * 0.75, 0.95 + k * 0.45];
			const size = bow ? 0.032 : 0.027;
			const light = this.r.light(p.x, p.y + 1, p.z).map((v) => Math.min(1, v + 0.25));
			const [cy, sy, cx, sx, cz, sz] = [Math.cos(ry), Math.sin(ry), Math.cos(rx), Math.sin(rx), Math.cos(rz), Math.sin(rz)];
			for (const face of mesh.faces) for (const [x, y, z] of face.p) {
				const x1 = x * cz - y * sz, y1 = x * sz + y * cz;
				const x2 = x1 * cy + z * sy, z2 = -x1 * sy + z * cy;
				const y3 = y1 * cx - z2 * sx, z3 = y1 * sx + z2 * cx;
				const a = position[0] + x2 * size, b = position[1] + y3 * size, c = position[2] - z3 * size;
				out.vertex(eye[0] + s[0] * a + u[0] * b + f[0] * c, eye[1] + u[1] * b + f[1] * c, eye[2] + s[2] * a + u[2] * b + f[2] * c, face.u, face.v, mesh.tile, face.shade, face.shade, face.shade, 1, light);
			}
		}
	};
})();
