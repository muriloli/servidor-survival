(function () {
	const D = globalThis.Dungeon;

	const active = (room) => room.state === 'active' && D.isFight(room);
	const props = (g, room, type) => D.propsOf(g, room, type);
	const near = (e, prop, reach) => Math.hypot(e.x - prop.x - 0.5, e.z - prop.z - 0.5) < reach && Math.abs(e.y - prop.y) < 1.6;
	const every = (g, room, ticks, offset = 0) => active(room) && (room.beat ??= 0, true) && (g.tick + offset) % ticks === 0;
	const buff = (g, name, ticks) => { g.buff = { name, until: g.tick + ticks }; };
	const hasBuff = (g, name) => g.buff?.name === name && g.buff.until > g.tick;

	/** Muralha que varre a sala de um lado ao outro. */
	function sweep(g, room, options = {}) {
		const angle = options.angle ?? g.rng.int(0, 3) * Math.PI / 2;
		const reach = Math.max(room.rx, room.rz) + 1;
		const side = [Math.cos(angle), -Math.sin(angle)];
		const width = reach * 2;
		return g.hazard({
			shape: 'line', x: room.x + 0.5 - Math.sin(angle) * reach - side[0] * width / 2, y: room.y, z: room.z + 0.5 - Math.cos(angle) * reach - side[1] * width / 2, angle: angle + Math.PI / 2, length: width, width: 1.6,
			warn: 24, life: Math.ceil(width / 9 * 20), damage: 3, color: 'water', all: true, tall: 1.6, sound: 'wave', ...options,
			onTick(h) {
				h.x += Math.sin(angle) * 0.45, h.z += Math.cos(angle) * 0.45;
			},
		});
	}
	D.sweep = sweep;

	const randomSpot = (g, room, share = 0.85) => {
		for (let k = 0; k < 20; k++) {
			const dx = g.rng.range(-room.rx, room.rx) * share, dz = g.rng.range(-room.rz, room.rz) * share;
			if (D.insideRoom(room, Math.round(dx), Math.round(dz))) return [room.x + 0.5 + dx, room.z + 0.5 + dz];
		}
		return [room.x + 0.5, room.z + 0.5];
	};
	D.randomSpot = randomSpot;

	const push = (e, angle, force) => {
		if (e.boss) return;
		e.vx += Math.sin(angle) * force, e.vz += Math.cos(angle) * force;
	};

	const M = D.Mechanics = {
		rise: {
			onDeath(g, mob) {
				if (mob.risenOnce || mob.boss || mob.illusion || !props(g, mob.home, 'lanterna').length) return false;
				mob.risenOnce = true;
				mob.hp = mob.maxHp * 0.45;
				mob.rising = 30;
				mob.windup = 0;
				g.emit('sound', { id: 'rise', x: mob.x, y: mob.y, z: mob.z });
				return true;
			},
			meter: (g, room) => ({ label: 'Lanternas acesas', count: props(g, room, 'lanterna').length }),
		},
		sap: {
			tick(g, room) {
				for (const prop of props(g, room, 'seiva')) for (const e of [g.player, ...g.mobs]) {
					if (!e.grounded || !near(e, prop, 1.5) || e.boss) continue;
					e.vy = e.isPlayer ? 13 : 10;
					e.grounded = false;
					g.emit('sound', { id: 'slime', x: prop.x, y: prop.y, z: prop.z });
				}
			},
			meleeBonus: (g) => (g.player.falling ? 1.4 : 1),
		},
		livingWalls: {
			tick(g, room) {
				if (!room.hedges || !every(g, room, 150)) return;
				room.hedges.forEach((hedge) => {
					hedge.up = !hedge.up && (g.tick / 150 + room.hedges.indexOf(hedge)) % 2 < 1;
					setHedge(g, hedge);
				});
				g.emit('sound', { id: 'leaves', x: room.x, y: room.y, z: room.z });
			},
			onClear(g, room) {
				for (const hedge of room.hedges ?? []) hedge.up = false, setHedge(g, hedge);
			},
		},
		honey: {
			onRoom(g, room) {
				if (!active(room)) return;
				for (let k = 0; k < (room.size === 'S' ? 2 : 4); k++) {
					const [x, z] = randomSpot(g, room, 0.7);
					g.hazard({ x, y: room.y, z, r: 1.9, warn: 1, life: 1e9, every: 10, effect: null, damage: 0, color: 'honey', sound: false, room: room.id, sticky: true });
				}
			},
			playerSpeed: (g, p) => (g.hazards.some((h) => h.sticky && g.touches(h, p)) ? 0.5 : 1),
			mobSpeed: (g, m) => (g.smoke > g.tick && m.flying ? 0.35 : !m.flying && g.hazards.some((h) => h.sticky && g.touches(h, m)) ? 0.55 : 1),
			damageTo: (g, m) => (g.smoke > g.tick && m.id === 'bee' ? 1.5 : 1),
			use(g, prop) {
				g.smoke = g.tick + 220;
				prop.used = true;
				g.after(500, () => { prop.used = false; });
				g.message('Fumaça', 'As abelhas ficaram lentas.');
			},
			onClear: (g, room) => { g.hazards = g.hazards.filter((h) => h.room !== room.id); },
			meter: (g) => (g.smoke > g.tick ? { label: 'Fumaça', value: (g.smoke - g.tick) / 220 } : null),
		},
		illusion: {
			onSpawn(g, mob, room) {
				if (mob.boss || mob.illusion || mob.minion || !g.rng.chance(0.28)) return;
				const copy = g.spawn(mob.id, room, { at: [mob.x + g.rng.range(-1, 1), mob.y, mob.z + g.rng.range(-1, 1)], damage: 0.35, extra: { illusion: true, shield: 0 } });
				copy.hp = copy.maxHp = 1;
			},
		},
		gaze: {
			tick(g, room) {
				const heart = props(g, room, 'coracao').length > 0;
				for (const m of g.mobs) if (m.id === 'creaking' && m.home === room) m.immune = heart;
			},
			meter: (g, room) => ({ label: 'Corações rangentes', count: props(g, room, 'coracao').length }),
		},
		wind: {
			tick(g) {
				const phase = g.tick % 220;
				if (phase === 0) g.wind = { angle: g.rng.range(0, Math.PI * 2), power: 0 };
				if (!g.wind) return;
				g.wind.power = phase > 40 && phase < 130 ? 1 : 0;
				g.wind.warn = phase <= 40;
				if (phase === 40) g.emit('sound', { id: 'wind', x: g.player.x, y: g.player.y, z: g.player.z });
				if (g.wind.power) for (const e of [g.player, ...g.mobs]) push(e, g.wind.angle, e.grounded ? 0.95 : 0.7);
			},
			meter: (g) => (g.wind ? { label: g.wind.power ? 'Rajada' : g.wind.warn ? 'O vento vai virar' : 'Vento calmo', angle: g.wind.angle } : null),
		},
		pack: {
			onSpawn(g, mob, room) {
				if (mob.boss || mob.minion || g.mobs.some((m) => m !== mob && m.home === room && m.leader && !m.dead)) return;
				mob.leader = true;
				mob.maxHp *= 1.5, mob.hp = mob.maxHp;
			},
			mobSpeed: (g, m) => (!m.leader && led(g, m) ? 1.2 : 1),
			onKill(g, mob) {
				if (!mob.leader) return;
				for (const m of g.mobs) if (m.home === mob.home && !m.dead && !m.boss) m.vulnerable = 1.5, m.status.slow = 70;
				g.emit('sound', { id: 'whine', x: mob.x, y: mob.y, z: mob.z });
			},
		},
		pursuit: {
			setup(g) {
				g.path = D.distances(g, g.player);
				g.front = -45;
				g.trail = [];
				g.path.forEach((depth, i) => { if (depth) (g.trail[depth] ??= []).push(i); });
			},
			tick(g, room) {
				const here = depthOf(g, g.player);
				if (active(room)) chill(g, room);
				if (active(room) && D.RoomKinds[room.kind].last) {
					const [door, end] = room.storm ??= stormPath(g, room);
					g.front = D.clamp(g.front + (g.hold > g.tick ? 0 : 0.035), door, end);
				} else if (!active(room) && !(g.hold > g.tick)) g.front = Math.min(g.front + 0.09, Math.max(here + 6, g.front));
				if (g.front > here && g.tick % 25 === 0) g.afflict('slow'), g.hurtPlayer(1.2 * g.scale.damage, { ignore: true });
			},
			onClear: (g) => { g.hold = g.tick + 20 * 14; },
			onRespawn(g) {
				g.front = Math.min(g.front, depthOf(g, g.player) - 40);
				g.hold = g.tick + 20 * 10;
			},
			use(g, prop) {
				g.front -= 30;
				g.hold = Math.max(g.hold ?? 0, g.tick + 20 * 5);
				prop.used = true;
				g.message('Fogueira acesa', 'A nevasca recuou.');
			},
			meter: (g) => ({ label: 'Nevasca', value: D.clamp(1 - (depthOf(g, g.player) - g.front) / 60, 0, 1), danger: true }),
		},
		ice: {
			grip: () => 0.09,
			playerSpeed: () => 1.2,
			meleeBonus: (g) => (Math.hypot(g.player.vx, g.player.vz) > 5 ? 1.6 : 1),
			onHit(g, mob, options) {
				if (options.melee && !mob.boss) mob.vx *= 1.7, mob.vz *= 1.7;
			},
		},
		cold: {
			tick(g, room) {
				const p = g.player;
				g.cold ??= 0;
				const warm = g.props.some((prop) => prop.type === 'fogueira' && !prop.gone && near(p, prop, 3.4)) || ['fonte', 'entrada'].includes(room.kind);
				g.cold = D.clamp(g.cold + (warm ? -4 : p.moving > 1 ? 0.07 : 0.2), 0, 100);
				if (g.cold >= 100 && g.tick % 20 === 0) g.hurtPlayer(1.2 * g.scale.damage, { ignore: true });
			},
			onSwing: (g, hits) => { g.cold = Math.max(0, g.cold - hits * 4); },
			label: (g, prop) => (prop.type === 'fogueira' ? 'Aquecer-se' : null),
			use: (g) => { g.cold = 0; },
			meter: (g) => ({ label: 'Frio', value: (g.cold ?? 0) / 100, danger: true }),
		},
		tide: {
			tick(g, room) {
				if (!active(room)) return;
				const level = Math.sin((g.tick - (room.tideStart ??= g.tick)) / 20 * Math.PI * 2 / 22 - Math.PI / 2);
				room.liquid = { kind: 'water', y: room.y + 0.2 + level * 1.7 + (g.tideShift ?? 0) };
			},
			use(g, prop) {
				g.tideShift = g.tideShift ? 0 : -1.6;
				g.message(g.tideShift ? 'Bomba ligada' : 'Bomba desligada');
			},
			label: (g, prop) => (prop.type === 'nivel' ? 'Mexer na bomba' : null),
			onClear: (g, room) => { room.liquid = null; },
		},
		darts: {
			tick(g, room) {
				if (!every(g, room, 48)) return;
				const across = g.rng.chance(0.5);
				const p = g.player;
				const reach = across ? room.rx : room.rz;
				g.hazard({ shape: 'line', x: across ? room.x - reach : p.x, y: room.y, z: across ? p.z : room.z - reach, angle: across ? Math.PI / 2 : 0, length: reach * 2 + 1, width: 0.9, warn: 22, life: 3, damage: 3, color: 'danger', all: true, sound: 'dart' });
			},
		},
		focus: {
			onHit(g, mob, options) {
				if (options.melee || options.ranged) g.player.focus = Math.min(10, g.player.focus + 1);
			},
			damageTo: (g, mob, options) => (options.quiet ? 1 : 1 + g.player.focus * 0.1),
			meter: (g) => ({ label: 'Foco', value: g.player.focus / 10 }),
		},
		sandfill: {
			tick(g, room) {
				if (active(room)) {
					const time = g.tick - (room.sandStart ??= g.tick);
					room.liquid = { kind: 'sand', y: room.y - 0.1 + Math.min(1.1, time / 20 * 0.03) };
				} else if (room.liquid) {
					room.liquid.y -= 0.04;
					if (room.liquid.y < room.y - 0.2) room.liquid = null;
				}
			},
		},
		carts: {
			tick(g, room) {
				if (!room.track?.cells.length || !every(g, room, 130)) return;
				const { cells } = room.track;
				const flip = g.rng.chance(0.5);
				const line = flip ? cells.slice().reverse() : cells;
				const [ax, ay, az] = line[0], [bx, , bz] = line.at(-1);
				const length = Math.hypot(bx - ax, bz - az) || 1;
				const angle = Math.atan2(bx - ax, bz - az);
				g.emit('sound', { id: 'whistle', x: ax, y: ay, z: az });
				g.hazard({
					x: ax + 0.5, y: ay, z: az + 0.5, angle, r: 1, warn: 32, life: Math.ceil(length / 0.75) + 2, damage: 6, push: 9, color: 'danger', all: true, mobDamage: 3, cart: true, sound: 'cart',
					onTick(h) { h.x += Math.sin(angle) * 0.75, h.z += Math.cos(angle) * 0.75; },
				});
			},
		},
		crumble: {
			setup(g) { g.falling = new Map(); },
			shaky: (g) => looseUnder(g, g.player) !== null,
			tick(g) {
				const { world, player: p, falling } = g;
				const i = p.grounded ? looseUnder(g, p) : null;
				// Na sala do fosso o piso em volta vai junto, com quem vier atrás.
				const wide = g.room.pit ? 1 : 0;
				if (i !== null) for (let dz = -wide; dz <= wide; dz++) for (let dx = -wide; dx <= wide; dx++) {
					const j = i + dx + dz * world.nx;
					if (world.area[j] === D.VOID_AREA + 1 && !falling.has(j)) falling.set(j, { at: g.tick + (dx || dz ? 24 : 14), x: Math.floor(p.x) + dx, y: Math.floor(p.y - 0.5), z: Math.floor(p.z) + dz });
				}
				for (const m of g.mobs) {
					if (m.dead || m.flying || !m.grounded || world.areaAt(Math.floor(m.x), Math.floor(m.y + 0.4), Math.floor(m.z)) !== D.VOID_AREA) continue;
					if (m.elite) g.hurtMob(m, m.maxHp * 0.35, { quiet: true }), m.dead || D.sendBack(g, m);
					else g.killMob(m);
				}
				for (const [i, tile] of falling) {
					if (!tile.block && g.tick >= tile.at) {
						tile.block = world.block[i], tile.meta = world.meta[i];
						world.block[i] = D.Blocks.AIR;
						g.emit('burst', { x: tile.x, y: tile.y, z: tile.z, id: tile.block, count: 5 });
						g.emit('changed', { x: tile.x, y: tile.y, z: tile.z });
					} else if (tile.block && g.tick >= tile.at + 90) {
						world.block[i] = tile.block, world.meta[i] = tile.meta;
						falling.delete(i);
						g.emit('changed', { x: tile.x, y: tile.y, z: tile.z });
					}
				}
			},
		},
		wager: {
			onRoom: (g) => { g.hype = Math.max(g.hype ?? 40, 40); },
			tick(g, room) {
				if (!active(room)) return;
				g.hype = D.clamp((g.hype ?? 40) - 0.12, 0, 100);
				if (g.hype > 70 && g.tick % 110 === 0) g.drop(g.rng.chance(0.2) ? 'potion' : 'heart', { x: g.player.x + g.rng.range(-3, 3), y: g.player.y + 2, z: g.player.z + g.rng.range(-3, 3) }, 3), g.emit('sound', { id: 'cheer', x: g.player.x, y: g.player.y, z: g.player.z });
				if (g.hype < 18 && g.tick % 45 === 0) g.hazard({ x: g.player.x, y: room.y, z: g.player.z, r: 1.2, warn: 22, life: 2, damage: 2.5, color: 'stone', falls: 'cobblestone' });
			},
			onSwing: (g, hits) => { g.hype = Math.min(100, (g.hype ?? 40) + hits * 4); },
			onPlayerHurt: (g) => { g.hype = Math.max(0, (g.hype ?? 40) - 7); },
			meter: (g) => ({ label: 'Plateia', value: (g.hype ?? 40) / 100 }),
		},
		heartbeat: {
			tick(g, room) {
				if (!every(g, room, 95)) return;
				g.emit('sound', { id: 'heart', x: room.x, y: room.y, z: room.z });
				g.hazard({
					shape: 'ring', x: room.x + 0.5, y: room.y, z: room.z + 0.5, r: 1, speed: 8, max: Math.max(room.rx, room.rz), warn: 14, life: 200, damage: 2.5, color: 'blood', sound: 'thud',
					onTick(h) {
						const p = g.player;
						if (h.returned || p.grounded || Math.abs(Math.hypot(p.x - h.x, p.z - h.z) - h.r) > 0.8) return;
						h.returned = true;
						g.hazard({ shape: 'circle', x: p.x, y: room.y, z: p.z, r: 5, warn: 1, life: 2, damage: 3, color: 'magic', hitsPlayer: false, all: true });
					},
				});
			},
		},
		brew: {
			tick(g, room) {
				if (!every(g, room, 100)) return;
				const [x, z] = randomSpot(g, room);
				g.hazard({ x, y: room.y, z, r: 2.4, warn: 20, life: 420, every: 25, damage: 0.8, effect: 'poison', color: 'poison', room: room.id, mist: true, sound: false });
			},
			use(g, prop) {
				g.hazards = g.hazards.filter((h) => !h.mist);
				prop.used = true;
				const effect = g.rng.pick(['força', 'cura', 'pressa']);
				if (effect === 'cura') g.heal(g.player.maxHp * 0.5);
				else buff(g, effect, 400);
				g.message(`Poção de ${effect}`, 'A névoa sumiu.');
			},
			meleeBonus: (g) => (hasBuff(g, 'força') ? 1.4 : 1),
			playerSpeed: (g) => (hasBuff(g, 'pressa') ? 1.3 : 1),
			onClear: (g) => { g.hazards = g.hazards.filter((h) => !h.mist); },
		},
		waterLevel: {
			setup(g) {
				g.level = 1;
				setLevels(g);
			},
			label: (g) => `Mudar a água (${['baixa', 'média', 'alta'][g.level]})`,
			use(g) {
				g.level = (g.level + 1) % 3;
				setLevels(g);
				g.message(`Água ${['baixa', 'média', 'alta'][g.level]}`);
			},
			mobSpeed: (g, m) => (m.swimming && m.id === 'drowned' ? 1.35 : 1),
			meter: (g) => ({ label: 'Nível da água', value: g.level / 2 }),
		},
		alarm: {
			onWave(g, room) {
				if (room.wave === 1 && room.queue[0]) room.queue[0].extra = { sentinel: true };
			},
			tick(g, room) {
				if (!active(room) || room.rung) return;
				const bell = props(g, room, 'alarme')[0];
				const guard = g.mobs.find((m) => m.sentinel && !m.dead && m.home === room);
				if (!bell || !guard || guard.rising > 0) return;
				D.steer(guard, bell.x + 0.5 - guard.x, bell.z + 0.5 - guard.z, guard.speed * 1.1, 0.5);
				if (near(guard, bell, 1.8)) guard.ringing = (guard.ringing ?? 0) + 1;
				if (guard.ringing < 24 || guard.ringing === undefined) return;
				room.rung = true;
				D.sendWave(g, room, D.roomBudget(g, room) * 0.35);
				room.wave--;
				g.emit('sound', { id: 'bell', x: bell.x, y: bell.y, z: bell.z });
				g.message('O alarme tocou', 'Chegou reforço.');
			},
			use(g, prop, room) {
				if (room.rung || !active(room)) return;
				room.rung = true;
				for (const m of g.mobs) if (m.home === room && !m.boss) m.status.slow = 160, m.vulnerable = 1.3;
				g.message('Alarme falso', 'A guarda se confundiu.');
			},
			onClear: (g, room) => { room.rung = false; },
			label: (g, prop, room) => (room.rung || !active(room) ? null : 'Tocar o sino primeiro'),
		},
		spores: {
			onPropBroken(g, prop, room) {
				if (prop.type !== 'esporo') return;
				const spot = { x: prop.x + 0.5, y: prop.y, z: prop.z + 0.5 };
				const mobs = g.mobs.some((m) => !m.dead && Math.hypot(m.x - spot.x, m.z - spot.z) < 5);
				g.hazard({ ...spot, r: 3.2, warn: 1, life: 90, every: 12, damage: 0, healMobs: mobs ? 2 : 0, color: 'spore', sound: 'puff' });
				if (!mobs) g.heal(g.player.maxHp * 0.35);
			},
			tick(g, room) {
				if (!every(g, room, 170)) return;
				const pod = props(g, room, 'esporo')[0];
				if (pod && g.mobs.some((m) => m.home === room && near(m, pod, 4))) g.hurtProp(pod, 99);
			},
		},
		breath: {
			tick(g, room) {
				const p = g.player;
				const bubble = g.props.some((prop) => prop.type === 'bolhas' && near(p, prop, 1.5) || prop.type === 'bolhas' && Math.hypot(p.x - prop.x - 0.5, p.z - prop.z - 0.5) < 1.1 && p.y > prop.y && p.y < prop.y + 6);
				if (bubble) p.air = Math.min(100, p.air + 6), p.vy = Math.max(p.vy, 3.4);
				else p.air = D.clamp(p.air + (active(room) ? -0.2 : 0.6), 0, 100);
				if (p.air <= 0 && g.tick % 20 === 0) g.hurtPlayer(1.6 * g.scale.damage, { ignore: true });
			},
			onRespawn: (g) => { g.player.air = 100; },
			meter: (g) => ({ label: 'Fôlego', value: g.player.air / 100, low: true }),
		},
		current: {
			tick(g) {
				if (g.tick % 240 === 0 || !g.stream) g.stream = -(g.stream ?? -1);
				const { boss, rooms } = { boss: g.plan.rooms[g.plan.boss], rooms: g.plan.rooms };
				g.eye ??= [rooms.reduce((s, r) => s + r.x, 0) / rooms.length, rooms.reduce((s, r) => s + r.z, 0) / rooms.length];
				for (const e of [g.player, ...g.mobs]) {
					const angle = Math.atan2(e.x - g.eye[0], e.z - g.eye[1]) + Math.PI / 2 * g.stream;
					if (e.isPlayer) g.flowAngle = angle;
					push(e, angle, 0.5);
				}
			},
			meleeBonus: (g) => (D.inFront(g.flowAngle ?? 0, g.player.vx, g.player.vz) > 0.5 && Math.hypot(g.player.vx, g.player.vz) > 3 ? 1.35 : 1),
			meter: (g) => ({ label: 'Correnteza', angle: g.flowAngle ?? 0 }),
		},
		sluice: {
			tick(g, room) {
				if (every(g, room, 280)) sweep(g, room, { push: 8 });
			},
			use(g, prop, room) {
				if (!active(room)) return;
				prop.used = true;
				g.after(160, () => { prop.used = false; });
				const away = Math.atan2(room.x - prop.x, room.z - prop.z);
				sweep(g, room, { angle: Math.round(away / (Math.PI / 2)) * Math.PI / 2, push: 11, hitsPlayer: false, warn: 6, damage: 4 });
			},
		},
		lighthouse: {
			tick(g, room) {
				if (active(room)) g.beam = { x: room.x + 0.5, y: room.y, z: room.z + 0.5, angle: (g.beam?.angle ?? 0) + 0.035, arc: 0.75, r: Math.max(room.rx, room.rz) + 1 };
				else g.beam = null;
			},
			damageTo: (g, m) => (!g.beam || lit(g, m) ? 1.8 : 0.65),
		},
		dripleaf: {
			tick(g, room) {
				for (const prop of props(g, room, 'folha')) {
					const on = [g.player, ...g.mobs].some((e) => e.grounded && near(e, prop, 1.4));
					prop.bend = on ? (prop.bend ?? 0) + 1 : Math.max(0, (prop.bend ?? 0) - 2);
					if (prop.bend < 16) continue;
					prop.bend = -30;
					g.hazard({ x: prop.x + 0.5, y: prop.y, z: prop.z + 0.5, r: 1.6, warn: 6, life: 3, damage: 3, color: 'danger', all: true, sound: 'leaves' });
				}
			},
			onKill: (g) => { if (g.rng.chance(0.08)) g.drop('heart', g.player, 2); },
		},
		stalactite: {
			tick(g, room) {
				if (every(g, room, 42)) rock(g, room, g.player.x + g.rng.range(-3, 3), g.player.z + g.rng.range(-3, 3));
			},
			onSwing(g, hits) {
				if (!hits || g.player.combo !== 0 || !active(g.room)) return;
				rock(g, g.room, g.player.x + Math.sin(g.player.yaw) * 2.4, g.player.z + Math.cos(g.player.yaw) * 2.4, false);
			},
		},
		geyser: {
			tick(g, room) {
				if (!every(g, room, 26)) return;
				const vents = props(g, room, 'geiser');
				if (!vents.length) return;
				const vent = vents[Math.floor(g.tick / 26) % vents.length];
				g.hazard({ x: vent.x + 0.5, y: vent.y, z: vent.z + 0.5, r: 1.4, warn: 24, life: 14, damage: 2, launch: 12, color: 'steam', all: true, column: true, sound: 'steam' });
			},
		},
		noise: {
			tick(g, room) {
				const p = g.player;
				g.noise ??= 0;
				if (p.moving > 5) g.noise += 0.28;
				g.noise = D.clamp(g.noise - (p.sneaking ? 0.5 : 0.17), 0, 100);
				if (g.noise < 100 || !active(room) || g.mobs.some((m) => m.hunter)) return;
				const mob = g.spawn('warden', room, { health: 3, damage: 0.8, extra: { minion: true, hunter: true, silent: true, expires: g.tick + 260 } });
				mob.immune = true;
				g.noise = 0;
				g.message('Algo acordou');
				g.emit('sound', { id: 'roar', x: mob.x, y: mob.y, z: mob.z });
			},
			onSwing: (g) => { g.noise = Math.min(100, (g.noise ?? 0) + 1.6); },
			use(g, prop) {
				g.noise = 0;
				prop.used = true;
				g.after(300, () => { prop.used = false; });
				for (const m of g.mobs) if (m.hunter) m.expires = g.tick + 20;
			},
			label: (g) => 'Tocar o sino para despistar',
			meter: (g) => ({ label: 'Ruído', value: (g.noise ?? 0) / 100, danger: true }),
		},
		fireballs: {
			tick(g, room) {
				if (g.tick % 130 || (room.state === 'done' && Math.hypot(g.player.x - room.x, g.player.z - room.z) < room.rx) || room.kind === 'entrada') return;
				const angle = g.rng.range(0, Math.PI * 2);
				const from = { x: g.player.x + Math.sin(angle) * 17, y: g.player.y + 8, z: g.player.z + Math.cos(angle) * 17, height: 1 };
				g.fire(from, 'fireball', g.player.x, g.player.y + 0.8, g.player.z, 9, 4.5 * g.scale.damage, { reflect: true, blast: 2.6 });
				g.emit('sound', { id: 'ghast', x: from.x, y: from.y, z: from.z });
			},
		},
		greed: {
			use(g, prop) {
				prop.used = true;
				g.removeProp(prop);
				g.fury = (g.fury ?? 0) + 1;
				g.bonus += 8;
				for (let k = 0; k < 6; k++) g.drop('coin', { x: prop.x + 0.5, y: prop.y, z: prop.z + 0.5 }, 3);
				g.message('Ouro roubado', `Fúria ${g.fury}. Prêmio final +8%.`);
			},
			mobSpeed: (g) => 1 + Math.min(0.5, (g.fury ?? 0) * 0.05),
			meter: (g) => ({ label: 'Fúria', value: Math.min(1, (g.fury ?? 0) / 10), danger: true }),
		},
		twin: {
			onSpawn(g, mob, room) {
				if (room.depth > g.plan.rooms[g.plan.boss].depth / 2) mob.damage *= 1.15;
			},
			onPassage: (g) => g.heal(g.player.maxHp * 0.15),
		},
		souls: {
			onKill(g, mob) {
				if (mob.ghost || mob.split) return;
				g.pickups.push({ kind: 'spirit', x: mob.x, y: mob.y + 0.8, z: mob.z, vy: 0, value: 1, age: 0 });
				const body = [mob.x, mob.y, mob.z];
				const item = g.pickups.at(-1);
				g.after(170, () => {
					if (!g.pickups.includes(item)) return;
					g.pickups.splice(g.pickups.indexOf(item), 1);
					if (mob.home.state === 'active' && mob.home.kind !== 'ritual') g.spawn(mob.id, mob.home, { at: body, health: 0.5, extra: { ghost: true } });
				});
			},
			onSpirit: (g) => { g.spirits = Math.min(10, (g.spirits ?? 0) + 1); },
			onSwing(g) {
				if (!(g.spirits >= 10)) return;
				g.spirits = 0;
				const p = g.player;
				g.hazard({ shape: 'line', x: p.x, y: p.y, z: p.z, angle: p.yaw, length: 15, width: 3, warn: 1, life: 5, damage: 11, color: 'soul', hitsPlayer: false, all: true });
			},
			meter: (g) => ({ label: 'Almas', value: (g.spirits ?? 0) / 10 }),
		},
		risingLava: {
			tick(g, room) {
				if (!active(room)) return;
				const phase = (g.tick - (room.lavaStart ??= g.tick)) % 260;
				room.edge = phase > 120 ? { kind: 'lava', share: 0.7, on: phase > 165 } : null;
				if (!room.edge?.on) return;
				for (const e of [g.player, ...g.mobs]) {
					if (e.home && e.home !== room) continue;
					const share = Math.max(Math.abs(e.x - room.x - 0.5) / room.rx, Math.abs(e.z - room.z - 0.5) / room.rz);
					if (!room.edge || share < room.edge.share || e.y > room.y + 0.8 || e.flying) continue;
					if (e.isPlayer) g.tick % 10 === 0 && g.hurtPlayer(2 * g.scale.damage, { ignore: true });
					else if (g.tick % 10 === 0 && !e.boss) g.hurtMob(e, 6 * g.gear.gear, { quiet: true });
				}
			},
			onClear: (g, room) => { room.edge = null; },
		},
		crystals: {
			tick(g, room) {
				if (!every(g, room, 20) || !props(g, room, 'cristal').length) return;
				for (const m of g.mobs) if (m.home === room && !m.dead) m.hp = Math.min(m.maxHp, m.hp + m.maxHp * (m.boss ? 0.006 : 0.05));
			},
			onPropBroken(g, prop, room) {
				if (prop.type !== 'cristal') return;
				g.hazard({ x: prop.x + 0.5, y: room.y, z: prop.z + 0.5, r: 4, warn: 1, life: 2, damage: 6, color: 'magic', all: true, hitsPlayer: false, tall: 4 });
			},
			meter: (g, room) => ({ label: 'Cristais', count: props(g, room, 'cristal').length }),
		},
		levitation: {
			meleeBonus: (g) => (g.player.status.levitate || g.player.falling ? 1.5 : 1),
		},
		gravity: {
			tick(g) {
				const phase = g.tick % 260;
				g.light = phase > 150;
				if (phase === 150) g.emit('sound', { id: 'warp', x: g.player.x, y: g.player.y, z: g.player.z });
			},
			gravity: (g) => (g.light ? 0.32 : 1),
			onHit(g, mob, options) {
				if (g.light && options.melee && !mob.boss) mob.vy = 7, mob.vx *= 2.2, mob.vz *= 2.2;
			},
			meter: (g) => ({ label: g.light ? 'Gravidade fraca' : 'Gravidade normal', value: g.light ? 1 - (g.tick % 260 - 150) / 110 : 0 }),
		},
		clock: {
			onRoom(g, room) {
				if (!active(room)) return;
				const reach = Math.min(room.rx, room.rz) - 0.5;
				for (const [length, turn, start] of [[reach, 0.55, 0], [reach * 0.65, -0.3, 2]]) g.hazard({ shape: 'line', x: room.x + 0.5, y: room.y, z: room.z + 0.5, angle: start, length, width: 0.7, warn: 40, life: 1e9, every: 20, damage: 3, turn, color: 'copper', all: true, mobDamage: 1.5, tall: 1.2, room: room.id, hand: true, sound: false });
			},
			tick(g) {
				const frozen = g.frozen > g.tick;
				for (const h of g.hazards) if (h.hand) h.keep = false, h.turn = frozen ? 0 : (h.pace ??= h.turn);
			},
			use(g, prop) {
				g.frozen = g.tick + 80;
				prop.used = true;
				g.after(300, () => { prop.used = false; });
				g.emit('sound', { id: 'warp', x: prop.x, y: prop.y, z: prop.z });
			},
			onClear: (g, room) => { g.hazards = g.hazards.filter((h) => h.room !== room.id); },
			meter: (g) => (g.frozen > g.tick ? { label: 'Tempo parado', value: (g.frozen - g.tick) / 80 } : null),
		},
	};

	const led = (g, m) => g.mobs.some((o) => o.leader && !o.dead && o.home === m.home);
	const lit = (g, m) => Math.hypot(m.x - g.beam.x, m.z - g.beam.z) < 2 || D.inFront(g.beam.angle, m.x - g.beam.x, m.z - g.beam.z) > Math.cos(g.beam.arc / 2);
	D.isLit = lit;

	function rock(g, room, x, z, hitsPlayer = true) {
		if (!D.insideRoom(room, Math.round(x - room.x - 0.5), Math.round(z - room.z - 0.5))) return;
		g.hazard({ x, y: room.y, z, r: 1.2, warn: 24, life: 2, damage: 4, color: 'stone', all: true, hitsPlayer, falls: 'dripstone_block', sound: 'thud' });
	}

	function setHedge(g, hedge) {
		for (const [x, y, z] of hedge.cells) for (let h = 0; h < 2; h++) {
			const i = g.world.at(x, y + h, z);
			if (!hedge.up) {
				if (g.solids.get(i)?.hedge) g.solids.delete(i);
				continue;
			}
			const busy = [g.player, ...g.mobs].some((e) => Math.hypot(e.x - x - 0.5, e.z - z - 0.5) < 1.1);
			if (!busy && !g.solids.has(i)) g.block(x, y + h, z, { hedge: true });
		}
		g.emit('hedges');
	}

	function setLevels(g) {
		const offset = [-1.2, 0.35, 1.7][g.level];
		for (const room of g.rooms) if (D.isFight(room)) room.liquid = offset > 0 ? { kind: 'water', y: room.y + offset } : null;
	}

	/** Distância a pé desde a entrada, com todas as portas abertas. */
	D.distances = function (g, from) {
		const { world } = g;
		const cost = new Uint16Array(world.block.length);
		const start = world.at(Math.floor(from.x), Math.floor(from.y), Math.floor(from.z));
		cost[start] = 1;
		const queue = [start];
		for (let head = 0; head < queue.length; head++) {
			const i = queue[head];
			for (const [dx, dz] of D.DIRS) for (const dy of [0, 1, -1]) {
				const j = i + dx + dz * world.nx + dy * world.layer;
				if (cost[j] || !world.walkable[j]) continue;
				cost[j] = cost[i] + 1;
				queue.push(j);
			}
		}
		return cost;
	};

	const NORTHERN = new Set(['stray', 'snow_golem', 'polar_bear']);

	/** A nevasca também castiga a horda, menos quem nasceu na neve. */
	function chill(g, room) {
		if (g.tick % 25) return;
		for (const m of g.mobs) {
			if (m.dead || m.home !== room || NORTHERN.has(m.id) || depthAt(g, m) >= g.front) continue;
			m.status.slow = 30;
			g.hurtMob(m, m.maxHp * 0.06, { quiet: true });
		}
	}

	/** Na sala final ela entra pela porta e para pouco antes do fundo. */
	function stormPath(g, room) {
		const depths = [];
		for (let dz = -room.rz; dz <= room.rz; dz++) for (let dx = -room.rx; dx <= room.rx; dx++) {
			const depth = D.insideRoom(room, dx, dz) && g.path[g.world.at(room.x + dx, room.y, room.z + dz)];
			if (depth) depths.push(depth);
		}
		return [Math.min(...depths) + 1, Math.max(...depths) - 7];
	}

	/** O piso solto debaixo dos pés, ou nada. */
	function looseUnder(g, e) {
		const i = g.world.at(Math.floor(e.x), Math.floor(e.y - 0.5), Math.floor(e.z));
		return g.world.area[i] === D.VOID_AREA + 1 ? i : null;
	}

	function depthOf(g, e) {
		return g.lastDepth = depthAt(g, e) ?? g.lastDepth ?? 0;
	}

	function depthAt(g, e) {
		const x = Math.floor(e.x), z = Math.floor(e.z);
		for (let y = Math.floor(e.y + 0.1); y > Math.floor(e.y) - 4 && y > 0; y--) {
			const cost = g.path[g.world.at(x, y, z)];
			if (cost) return cost;
		}
	}
	D.depthAt = depthAt;
	D.looseUnder = looseUnder;

	D.Mechanics = M;
})();
