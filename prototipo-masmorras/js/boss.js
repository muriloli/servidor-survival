(function () {
	const D = globalThis.Dungeon;

	const mean = (g, m) => (0.62 + D.Rarities.indexOf(g.dungeon.rarity) * 0.1) * (1 + (m.phase - 1) * 0.1);
	const pause = (m, ticks) => { m.wait = Math.max(18, Math.round(ticks - m.phase * 6)); };

	/** Vinte ataques. Todos avisam antes e têm uma resposta: esquivar, pular, afastar, quebrar ou se esconder. */
	const Attacks = D.BossAttacks = {
		charge(g, m) {
			const p = g.player;
			m.lane = Math.atan2(p.x - m.x, p.z - m.z);
			m.yaw = m.lane;
			g.hazard({ shape: 'line', x: m.x, y: m.y, z: m.z, angle: m.lane, length: 17, width: Math.min(4, m.width + 0.6), warn: 24, life: 1, damage: 0, color: 'danger', hitsPlayer: false, sound: false });
			m.act = { name: 'charge', wait: 24, time: 24 };
		},
		leap(g, m) {
			const p = g.player;
			m.act = { name: 'leap', time: 26, from: [m.x, m.y, m.z], to: [p.x, m.home.y, p.z], total: 26 };
			g.hazard({ x: p.x, y: m.home.y, z: p.z, r: 3, warn: 26, life: 2, damage: 7 * mean(g, m), color: 'danger', launch: 6, sound: 'thud' });
		},
		shock(g, m) {
			for (let k = 0; k < Math.min(3, m.phase); k++) g.hazard({ shape: 'ring', x: m.x, y: m.home.y, z: m.z, r: 1, speed: 8.5, max: 17, warn: 22 + k * 16, life: 200, damage: 5 * mean(g, m), color: 'stone', sound: 'thud' });
			m.act = { name: 'hold', time: 22 + m.phase * 10 };
		},
		fan(g, m) {
			const rounds = 1 + Math.min(2, m.phase);
			for (let r = 0; r < rounds; r++) g.after(16 + r * 13, () => {
				if (m.dead) return;
				const base = Math.atan2(g.player.x - m.x, g.player.z - m.z);
				const count = 5 + m.phase;
				for (let k = 0; k < count; k++) shot(g, m, base + (k - (count - 1) / 2) * 0.2 + (r % 2) * 0.1, 10);
				g.emit('sound', { id: 'cast', x: m.x, y: m.y, z: m.z });
			});
			m.act = { name: 'hold', time: 18 + rounds * 13 };
		},
		spiral(g, m) {
			const start = g.rng.range(0, 6);
			const arms = 2 + (m.phase > 2 ? 1 : 0);
			for (let k = 0; k < 26; k++) g.after(14 + k * 3, () => {
				if (!m.dead) for (let a = 0; a < arms; a++) shot(g, m, start + k * 0.24 + a * Math.PI * 2 / arms, 7);
			});
			m.act = { name: 'hold', time: 94 };
		},
		rain(g, m) {
			for (let k = 0; k < 7 + m.phase * 2; k++) g.after(k * 6, () => {
				if (m.dead) return;
				const p = g.player;
				const aim = k % 3 === 0;
				g.hazard({ x: p.x + (aim ? 0 : g.rng.range(-5, 5)), y: m.home.y, z: p.z + (aim ? 0 : g.rng.range(-5, 5)), r: 1.7, warn: 24, life: 2, damage: 4 * mean(g, m), color: 'fire', falls: 'magma_block' });
			});
			m.act = { name: 'hold', time: 40 };
		},
		summon(g, m) {
			const pool = g.dungeon.type.mobs;
			const crowd = g.mobs.filter((o) => o.home === m.home && !o.boss && !o.dead).length;
			for (let k = 0; k < Math.max(0, 3 + m.phase - crowd); k++) g.spawn(g.rng.pick(k % 2 ? pool.melee : pool.swarm), m.home, { health: 0.7 });
			m.act = { name: 'hold', time: 22 };
		},
		beam(g, m) {
			const angle = Math.atan2(g.player.x - m.x, g.player.z - m.z) - 0.9;
			for (let k = 0; k < (m.phase > 2 ? 2 : 1); k++) g.hazard({ shape: 'line', follow: m, x: m.x, y: m.home.y, z: m.z, angle: angle + k * Math.PI, length: 17, width: 0.9, warn: 26, life: 80, every: 10, damage: 2.5 * mean(g, m), turn: 0.85, color: 'magic', beam: true, tall: 3, sound: 'zap' });
			m.act = { name: 'hold', time: 104 };
		},
		blink(g, m) {
			const p = g.player;
			D.blink(g, m, p.x - Math.sin(p.yaw) * 2.6, p.z - Math.cos(p.yaw) * 2.6);
			g.hazard({ follow: m, x: m.x, y: m.y, z: m.z, r: 3.2, warn: 15, life: 2, damage: 6 * mean(g, m), color: 'magic' });
			m.act = { name: 'hold', time: 20 };
		},
		pull(g, m) {
			m.act = { name: 'pull', time: 44 };
			g.hazard({ follow: m, x: m.x, y: m.home.y, z: m.z, r: 4, warn: 46, life: 2, damage: 8 * mean(g, m), color: 'danger', sound: 'thud' });
		},
		wall(g, m) {
			const angle = g.rng.int(0, 3) * Math.PI / 2;
			const { home } = m;
			const reach = Math.max(home.rx, home.rz) + 1;
			for (let k = 0; k < Math.min(3, 1 + m.phase); k++) {
				const gap = g.rng.range(-reach * 0.5, reach * 0.5);
				for (const [from, to] of [[-reach, gap - 1.8], [gap + 1.8, reach]]) {
					const sx = Math.cos(angle), sz = -Math.sin(angle);
					g.hazard({
						shape: 'line', x: home.x + 0.5 - Math.sin(angle) * reach + sx * from, y: home.y, z: home.z + 0.5 - Math.cos(angle) * reach + sz * from, angle: angle + Math.PI / 2, length: to - from, width: 1, warn: 26 + k * 34, life: Math.ceil(reach * 2 / 0.32), damage: 5 * mean(g, m), color: 'magic', tall: 4, wall: true, sound: from < gap && from === -reach ? 'wave' : false,
						onTick(h) { h.x += Math.sin(angle) * 0.32, h.z += Math.cos(angle) * 0.32; },
					});
				}
			}
			m.act = { name: 'hold', time: 40 };
		},
		shield(g, m) {
			for (let k = 0; k < Math.min(3, 1 + m.phase); k++) D.addProp(g, m.home, 'escudo', { hp: 14, maxHp: 14, look: g.dungeon.type.theme.accent, orbit: k });
			m.guard = g.tick + 260;
			m.act = { name: 'hold', time: 24 };
			g.message('Escudo', 'Quebre os blocos que alimentam o chefe.');
		},
		puddles(g, m) {
			for (let k = 0; k < 4 + m.phase; k++) {
				const [x, z] = k ? D.randomSpot(g, m.home) : [g.player.x, g.player.z];
				g.hazard({ x, y: m.home.y, z, r: 2.1, warn: 26, life: 130, every: 18, damage: 1.5 * mean(g, m), effect: 'slow', color: 'poison', sound: k ? false : 'splash' });
			}
			m.act = { name: 'hold', time: 20 };
		},
		clones(g, m) {
			for (let k = 0; k < 2 + Math.min(2, m.phase); k++) {
				const [x, z] = D.randomSpot(g, m.home, 0.7);
				const copy = g.spawn(m.id, m.home, { at: [x, m.home.y, z], scale: m.bossScale, damage: 0.35, extra: { illusion: true, shield: 0 } });
				copy.hp = copy.maxHp = 1;
			}
			const [x, z] = D.randomSpot(g, m.home, 0.7);
			D.blink(g, m, x, z);
			m.act = { name: 'hold', time: 26 };
		},
		breath(g, m) {
			const angle = Math.atan2(g.player.x - m.x, g.player.z - m.z);
			m.yaw = angle;
			g.hazard({ shape: 'cone', x: m.x, y: m.home.y, z: m.z, angle, arc: 1.15, r: 9, warn: 25, life: 26, every: 8, damage: 2.6 * mean(g, m), color: 'fire', tall: 3, sound: 'breath' });
			m.act = { name: 'hold', time: 52 };
		},
		cleave(g, m) {
			m.lane = Math.atan2(g.player.x - m.x, g.player.z - m.z);
			g.hazard({ shape: 'line', x: m.x, y: m.home.y, z: m.z, angle: m.lane, length: 9, width: 3.2, warn: 22, life: 2, damage: 8 * mean(g, m), color: 'danger', sound: 'blast' });
			m.act = { name: 'cleave', time: 25 };
		},
		whirl(g, m) {
			g.hazard({ follow: m, x: m.x, y: m.home.y, z: m.z, r: 4.2, warn: 20, life: 60, every: 12, damage: 3 * mean(g, m), color: 'danger', sound: 'mobSwing' });
			m.act = { name: 'whirl', time: 80 };
		},
		frost(g, m) {
			m.lane = Math.atan2(g.player.x - m.x, g.player.z - m.z);
			g.hazard({ shape: 'cone', x: m.x, y: m.home.y, z: m.z, angle: m.lane, arc: 1.2, r: 12, warn: 26, life: 34, every: 9, damage: 2.2 * mean(g, m), effect: 'slow', color: 'water', tall: 4, sound: 'wind' });
			m.act = { name: 'frost', time: 62 };
		},
		firestream(g, m) {
			m.lane = Math.atan2(g.player.x - m.x, g.player.z - m.z);
			g.hazard({ shape: 'cone', x: m.x, y: m.home.y, z: m.z, angle: m.lane, arc: 0.85, r: 18, warn: 26, life: 40, every: 10, damage: 3 * mean(g, m), color: 'fire', tall: 5, sound: 'breath' });
			m.act = { name: 'firestream', time: 68 };
		},
		wingblast(g, m) {
			g.hazard({ x: m.x, y: m.home.y, z: m.z, r: 6, warn: 20, life: 2, damage: 7 * mean(g, m), color: 'danger', launch: 5, sound: 'wind' });
			m.act = { name: 'wingblast', time: 44 };
		},
		flyby(g, m) {
			const p = g.player, { home } = m;
			const angle = Math.atan2(p.x - m.x, p.z - m.z), reach = Math.max(home.rx, home.rz);
			g.emit('sound', { id: 'roar', x: m.x, y: m.y, z: m.z });
			g.hazard({ shape: 'line', x: p.x - Math.sin(angle) * reach, y: home.y, z: p.z - Math.cos(angle) * reach, angle, length: reach * 2, width: 6, warn: 48, life: 56, every: 12, damage: 4 * mean(g, m), color: 'fire', drape: true, tall: 6, sound: 'fire' });
			m.lane = angle;
			m.act = { name: 'flyby', time: 126, from: [m.x, m.y, m.z], over: [p.x, p.z], reach };
		},
	};

	function shot(g, m, angle, speed) {
		const y = Math.min(m.y + m.height * 0.5, g.player.y + 1.2);
		g.shots.push({ kind: 'orb', owner: m, x: m.x, y, z: m.z, vx: Math.sin(angle) * speed, vy: (g.player.y + 0.9 - y) * 0.6, vz: Math.cos(angle) * speed, damage: 3.4 * g.scale.damage * mean(g, m), gravity: 0, life: 70, size: 0.35 });
	}

	const openings = { charge: 44, leap: 26, cleave: 50, whirl: 36, flyby: 50 };

	D.Bosses = {
		start(g, room) {
			const { boss } = g.dungeon.type;
			const rank = D.Rarities.indexOf(g.dungeon.rarity);
			const base = D.Mobs[boss.mob];
			const scale = Math.min(boss.scale, (room.h - 2.5) / base.height, 5.5 / base.width);
			const m = g.spawn(boss.mob, room, { at: [room.x + 0.5, room.y, room.z + 0.5], boss: true, scale, damage: (0.8 + rank * 0.08) / Math.sqrt(base.damage / 4) });
			Object.assign(m, {
				boss: true, bossScale: scale, name: boss.name, attacks: boss.attacks, phase: 1, phases: g.dungeon.rarity.phases, wait: 60, shield: 0, flying: base.ai === 'swimmer' || m.flying, speed: Math.max(2.4, base.speed),
				hp: (380 + rank * 160) * g.scale.health * g.scale.boss * g.modifiers.bossHealth * (g.has('tiranica') ? 1.3 : 1), damage: m.damage * (g.has('tiranica') ? 1.15 : 1),
			});
			m.maxHp = m.hp;
			m.hp *= 1 - Math.min(0.4, (room.tries ?? 0) * 0.08);
			room.boss = m;
			if (base.arrives) {
				const { x, y, z } = g.giant ?? { x: m.x, y: m.y + room.h, z: m.z - room.rz };
				m.rising = 0;
				m.act = { name: 'leap', time: 60, total: 60, from: [x, y, z], to: [m.x, m.y, m.z], soft: true };
				[m.x, m.y, m.z] = m.act.from;
			}
			g.message(boss.name, boss.text);
			g.emit('sound', { id: 'roar', x: m.x, y: m.y, z: m.z });
		},

		tick(g, m) {
			const p = g.player;
			const shields = g.props.filter((prop) => prop.type === 'escudo' && !prop.gone);
			m.immune = m.phasing > 0 || (m.guard > g.tick && shields.length > 0);
			if (m.guard && (m.guard <= g.tick || !shields.length)) {
				const broken = m.guard > g.tick;
				m.guard = 0;
				for (const prop of shields) g.removeProp(prop);
				if (broken) stagger(g, m, 60);
			}
			if (m.stun > 0) {
				D.steer(m, 0, 0, 0, 0.3);
				if (--m.stun === 0) m.vulnerable = 1;
				return;
			}
			if (m.phasing > 0) {
				D.steer(m, 0, 0, 0, 0.3);
				m.phasing--;
				return;
			}
			const share = m.hp / m.maxHp;
			if (m.phase < m.phases && share < 1 - m.phase / m.phases) {
				m.phase++;
				m.phasing = 40;
				m.act = null;
				g.hazard({ shape: 'ring', x: m.x, y: m.home.y, z: m.z, r: 1, speed: 9, max: 17, warn: 20, life: 200, damage: 4, color: 'danger', sound: 'roar' });
				g.drop('heart', m, 5);
				g.message(`Fase ${m.phase}`);
				return;
			}
			if (m.act) return act(g, m);
			const dx = p.x - m.x, dz = p.z - m.z;
			const distance = Math.hypot(dx, dz);
			if (m.wait <= 0) {
				const options = m.attacks.slice(0, m.mini ? 2 : Math.min(m.attacks.length, 1 + m.phase + (m.phases === 1 ? 2 : 1))).filter((a) => a !== m.last && !(a === 'shield' && m.guard));
				m.last = g.rng.pick(options.length ? options : m.attacks);
				Attacks[m.last](g, m);
				pause(m, m.mini ? 70 : 46);
				return;
			}
			if (m.flying) {
				const angle = m.phaseAngle = (m.phaseAngle ?? 0) + 0.02;
				D.fly(g, m, p.x + Math.sin(angle) * 5, m.home.y + (g.dungeon.type.theme.flooded ? 1 : 1.2) + Math.sin(m.age * 0.06) * 0.5, p.z + Math.cos(angle) * 5, m.speed * 1.2);
				D.turn(m, dx, dz);
				return;
			}
			if (distance < m.reach + 0.4 && Math.abs(p.y - m.y) < 2.4) D.meleeAI(g, m);
			else m.windup = 0, D.chase(g, m, m.speed * (distance > 9 ? 1.35 : 1) * (g.mechanic.mobSpeed?.(g, m) ?? 1));
		},
	};

	function stagger(g, m, ticks) {
		m.stun = ticks;
		m.vulnerable = 1.6;
		m.act = null;
		g.emit('stagger', { x: m.x, y: m.y + m.height, z: m.z });
	}

	/** Sobe, cruza a arena cuspindo fogo por cima da faixa marcada e pousa cansado no meio. */
	function flyby(g, m, a) {
		const t = 126 - a.time, { home } = m, high = home.y + Math.min(10, home.h - m.height - 1);
		const path = (from, to, k) => from.map((v, i) => D.lerp(v, to[i], k * k * (3 - 2 * k)));
		const point = (along, y) => [a.over[0] + Math.sin(m.lane) * along, y, a.over[1] + Math.cos(m.lane) * along];
		const start = point(-a.reach - 8, high + 3), end = point(a.reach + 8, high + 3), ground = [home.x + 0.5, home.y, home.z + 0.5];
		const at = t < 42 ? path(a.from, start, t / 42) : t < 92 ? start.map((v, i) => D.lerp(v, end[i], (t - 42) / 50)) : path(end, ground, Math.min(1, (t - 92) / 34));
		const dx = at[0] - m.x, dz = at[2] - m.z;
		m.vx = m.vy = m.vz = 0;
		[m.x, m.y, m.z] = at;
		if (Math.hypot(dx, dz) > 0.05) D.turn(m, dx, dz);
		m.breathing = t > 48 && t < 88;
		if (a.time <= 0) m.y += 0.02, stagger(g, m, openings.flyby);
	}

	function act(g, m) {
		const a = m.act;
		const p = g.player;
		if (a.wait > 0) {
			a.wait--;
			D.steer(m, 0, 0, 0, 0.4);
			return;
		}
		a.time--;
		if (a.name === 'charge') {
			m.vx = Math.sin(m.lane) * 15, m.vz = Math.cos(m.lane) * 15;
			m.yaw = m.lane;
			if (!a.hit && Math.hypot(p.x - m.x, p.z - m.z) < m.width / 2 + 0.9 && Math.abs(p.y - m.y) < 2) a.hit = g.hurtPlayer(7 * g.scale.damage * mean(g, m), { source: m }), p.vy = 6;
			const { home } = m;
			const out = Math.max(Math.abs(m.x - home.x - 0.5) / home.rx, Math.abs(m.z - home.z - 0.5) / home.rz) > 0.9;
			if (m.blocked || out) {
				m.vx = m.vz = 0;
				g.emit('sound', { id: 'thud', x: m.x, y: m.y, z: m.z });
				return stagger(g, m, openings.charge);
			}
		} else if (a.name === 'leap') {
			const t = 1 - a.time / a.total;
			const x = D.lerp(a.from[0], a.to[0], t), z = D.lerp(a.from[2], a.to[2], t);
			m.vx = m.vy = m.vz = 0;
			m.x = x, m.z = z;
			m.y = D.lerp(a.from[1], a.to[1], t) + Math.sin(t * Math.PI) * Math.min(5, m.home.h - m.height - 1);
			if (a.soft) D.turn(m, p.x - m.x, p.z - m.z);
			if (a.time <= 0) {
				m.y = a.to[1] + 0.02;
				if (a.soft) return void (m.act = null, g.emit('sound', { id: 'roar', x: m.x, y: m.y, z: m.z }));
				return stagger(g, m, openings.leap);
			}
		} else if (a.name === 'pull') {
			D.steer(m, 0, 0, 0, 0.4);
			const dx = m.x - p.x, dz = m.z - p.z;
			const length = Math.hypot(dx, dz) || 1;
			if (length > 1.5) p.vx += dx / length * 1.7, p.vz += dz / length * 1.7;
		} else if (a.name === 'cleave') {
			D.steer(m, 0, 0, 0, 0.4);
			m.yaw = m.lane;
			if (a.time <= 0) return stagger(g, m, openings.cleave);
		} else if (a.name === 'whirl') {
			if (a.time < 60) D.steer(m, p.x - m.x, p.z - m.z, 4.4), m.yaw += 0.55;
			else D.steer(m, 0, 0, 0, 0.3);
			if (a.time <= 0) return stagger(g, m, openings.whirl);
		} else if (a.name === 'flyby') return flyby(g, m, a);
		else {
			D.steer(m, 0, 0, 0, 0.3);
			if (a.name === 'frost' || a.name === 'firestream') m.yaw = m.lane;
			else D.turn(m, p.x - m.x, p.z - m.z);
			const dx = p.x - m.x, dz = p.z - m.z, length = Math.hypot(dx, dz) || 1;
			if (a.name === 'wingblast' && a.time < 26 && a.time > 8 && length < 16) p.vx += dx / length * 1.8, p.vz += dz / length * 1.8;
		}
		if (a.time <= 0) m.act = null;
	}
})();
