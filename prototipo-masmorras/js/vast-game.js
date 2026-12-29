(function () {
	const D = globalThis.Dungeon;
	const { sin, cos, atan2, hypot, floor, PI } = Math;

	const inArena = (g) => g.room.kind === 'chefe' && g.room.state === 'active';
	const outside = (g) => g.room.wild || inArena(g);
	const ease = (a, b, t) => a + (b - a) * D.clamp(t, 0, 1);
	const smooth = D.PortalKit.smooth;

	// O sopro da montanha: passos puxando o ar, blocos que a frente anda por passo e passos presos no gelo.
	const INHALE = 84, GUST = 7, ICED = 50;
	const warm = (g, e) => g.world.lamp[g.world.at(floor(e.x), floor(e.y + 1), floor(e.z))] >= 10;

	/** Bandos dormem espalhados pelo terreno. Acordam com o jogador perto e desistem se ele for longe. */
	D.stepWild = function (g) {
		const { player: p, room } = g;
		if (room.wild && g.areaSeen !== room.id) {
			g.areaSeen = room.id;
			if (!room.named) {
				room.named = true;
				g.checkpoint = p.safe.slice();
				g.message(g.dungeon.type.land.names[room.zone]);
			}
		}
		if (g.tick % 10) return;
		g.packs ??= g.world.packs.map((pack) => ({ ...pack, mobs: null }));
		for (const pack of g.packs) {
			const distance = hypot(pack.x - p.x, pack.z - p.z);
			if (pack.mobs) {
				pack.mobs = pack.mobs.filter((m) => !m.dead);
				if (!pack.mobs.length) pack.gone = true;
				else if (distance > 62 && pack.mobs.every((m) => hypot(m.x - p.x, m.z - p.z) > 40)) {
					for (const m of pack.mobs) m.dead = true;
					pack.mobs = null;
				}
			} else if (distance < 25 && room.wild && Math.abs(pack.y - p.y) < 12 && g.mobs.length < 26) wake(g, pack);
		}
		g.packs = g.packs.filter((pack) => !pack.gone);
	};

	function wake(g, pack) {
		const home = g.rooms[pack.room];
		const list = D.composeWave(g, { ...home, size: 'S', kind: 'horda' }, D.roomBudget(g, { ...home, size: 'S', kind: 'horda' }) * 0.4, D.Formations[0], 1).slice(0, 5);
		pack.mobs = list.map((next, k) => {
			const a = k / list.length * PI * 2;
			for (let r = 2.5; r >= 0; r -= 0.5) for (const dy of [0, 1, -1, 2, -2]) {
				const x = floor(pack.x + sin(a) * r), z = floor(pack.z + cos(a) * r);
				if (g.canStand(x, pack.y + dy, z)) return g.spawn(next.id, home, { at: [x + 0.5, pack.y + dy, z + 0.5], traits: next.traits, extra: next.extra });
			}
			return g.spawn(next.id, home, { at: [pack.x + 0.5, pack.y, pack.z + 0.5], extra: next.extra });
		});
	}

	/** Posição da criatura agora, para o desenho; as regras mexem nela. */
	const giant = (g) => (g.giant ??= { ...g.world.giant, home: g.world.giant, awake: 0 });

	// O Olho na arena: distância do meio, altura sobre o chão e quanto ele se inclina para olhar lá dentro.
	const ORBIT = 62, PERCH = 38, LEAN = 0.4;
	const pupil = ({ x, y, z, yaw, tilt = 0 }) => [x + sin(yaw) * sin(tilt) * 21, y + cos(tilt) * 21, z + cos(yaw) * sin(tilt) * 21];
	D.eyePupil = pupil;

	/** Durante a luta final ele sobe no paredão da arena e, a cada vez que fecha, vai para outro lado. */
	function prowl({ room }, e) {
		if (!e.hunt) {
			for (const key of ['x', 'y', 'z', 'yaw']) e[key] = ease(e[key], e.home[key], 0.03);
			e.tilt = ease(e.tilt ?? 0, 0, 0.03);
			return;
		}
		if (e.clock === 1) e.toward += 1.7;
		e.side = Math.min(e.side + 0.0085, e.toward);
		e.x = ease(e.x, room.x + 0.5 + sin(e.side) * ORBIT, 0.05), e.z = ease(e.z, room.z + 0.5 + cos(e.side) * ORBIT, 0.05);
		e.y = ease(e.y, room.y + PERCH, 0.05), e.tilt = ease(e.tilt ?? 0, LEAN, 0.05);
		e.yaw = atan2(room.x + 0.5 - e.x, room.z + 0.5 - e.z);
	}

	Object.assign(D.Mechanics, {
		slam: {
			setup: (g) => { giant(g).wait = 420; },
			tick(g) {
				const h = giant(g), p = g.player;
				if (h.step === undefined) {
					h.x = ease(h.x, h.home.x, 0.03), h.z = ease(h.z, h.home.z, 0.03), h.y = ease(h.y, h.home.y + sin(g.tick * 0.02) * 2, 0.05);
					h.awake = ease(h.awake, 0.25, 0.05);
					if (outside(g) && --h.wait <= 0) {
						h.step = 0;
						h.target = [p.x, p.y, p.z];
						g.emit('sound', { id: 'push', x: p.x, y: p.y, z: p.z });
					}
					return;
				}
				h.step++;
				const [x, y, z] = h.target;
				if (h.step <= 46) {
					h.x = ease(h.x, x, 0.12), h.z = ease(h.z, z, 0.12), h.y = ease(h.y, y + 26, 0.1);
					h.yaw = ease(h.yaw, atan2(x - h.home.x, z - h.home.z), 0.12);
					h.awake = ease(h.awake, 1, 0.08);
					if (h.step === 8) g.hazard({ x, y, z, r: 6.5, warn: 48, life: 2, damage: 9, all: true, mobDamage: 3, tall: 8, color: 'magic', drape: true, sound: 'thud', cause: 'a mão' });
				} else if (h.step <= 56) h.y = ease(h.y, y - 1, (h.step - 46) / 10), h.awake = ease(h.awake, 0.45, 0.3);
				else if (h.step > 92) h.step = undefined, h.wait = inArena(g) ? 210 : 330;
			},
			meter: (g) => (g.giant.step ? { label: 'A mão desce', value: g.giant.step / 56, danger: true, always: true } : null),
		},
		dark: {
			setup: (g) => { g.gloom = 0; giant(g); },
			tick(g) {
				const p = g.player, { world } = g;
				g.giant.awake = ease(g.giant.awake, inArena(g) ? 1 : 0, 0.03);
				if (!outside(g)) return void (g.gloom = Math.max(0, g.gloom - 0.01));
				const lit = world.lamp[world.at(floor(p.x), floor(p.y + 1), floor(p.z))] >= 4;
				g.gloom = D.clamp(g.gloom + (lit ? -0.02 : 1 / (inArena(g) ? 800 : 520)), 0, 1);
				if (g.gloom < 1) return;
				g.gloom = 0.25;
				g.emit('sound', { id: 'roar', x: p.x, y: p.y, z: p.z });
				const start = g.rng.range(0, PI * 2);
				for (let k = 0; k < 3; k++) for (let r = 9; r > 3; r--) {
					const x = floor(p.x + sin(start + k * 2.1) * r), z = floor(p.z + cos(start + k * 2.1) * r);
					const dy = [0, 1, -1, 2, -2, 3, -3].find((d) => g.canStand(x, floor(p.y) + d, z));
					if (dy === undefined) continue;
					g.spawn('creaking', g.room, { at: [x + 0.5, floor(p.y) + dy, z + 0.5], health: 0.7, extra: { minion: true } });
					break;
				}
			},
			onRespawn: (g) => { g.gloom = 0; },
			meter: (g) => (g.gloom > 0.15 ? { label: 'A mata percebe você', value: g.gloom, danger: true, always: true } : null),
		},
		exhale: {
			setup: (g) => { Object.assign(giant(g), { wait: 360, blow: 0 }); },
			tick(g) {
				const m = giant(g), p = g.player;
				if (p.status.iced) p.vy = Math.min(p.vy, 0);
				if (!m.blow) {
					m.awake = ease(m.awake, 0, 0.04);
					if (outside(g) && --m.wait <= 0) m.blow = 1;
					return;
				}
				const step = m.blow++ - INHALE;
				m.awake = ease(m.awake, step < 0 ? 0.6 : 1, 0.06);
				if (step < 0) {
					const off = atan2(p.x - m.home.x, p.z - m.home.z) - m.yaw;
					m.yaw += atan2(sin(off), cos(off)) * 0.05;
					// O corpo fica atrás da boca: gira em volta do próprio meio, não da garganta.
					m.x = m.home.x + sin(m.yaw) * 20, m.z = m.home.z + cos(m.yaw) * 20;
					if (step % 24 === 0) g.emit('sound', { id: 'wind', x: p.x, y: p.y, z: p.z });
					return;
				}
				if (!step) g.emit('sound', { id: 'roar', x: p.x, y: p.y, z: p.z });
				const last = m.front ?? 0;
				m.front = step * GUST;
				const swept = (e) => {
					const d = hypot(e.x - m.home.x, e.z - m.home.z);
					return d > last && d <= m.front;
				};
				if (outside(g) && !m.met && hypot(p.x - m.home.x, p.z - m.home.z) <= m.front) {
					m.met = true;
					if (!g.covered(p) && !warm(g, p)) {
						p.status.iced = ICED;
						p.vx = p.vz = 0;
						g.hurtPlayer(4 * g.scale.damage, { ignore: true, cause: 'o sopro' });
						g.emit('sound', { id: 'break', x: p.x, y: p.y, z: p.z });
					}
				}
				for (const mob of g.mobs) if (!mob.boss && (mob.home.wild || inArena(g)) && swept(mob) && !g.covered(mob)) mob.iced = g.tick + 100, mob.windup = 0;
				if (m.front > 280) m.blow = 0, m.front = null, m.met = false, m.wait = inArena(g) ? 240 : 360;
			},
			playerSpeed: (g, p) => (p.status.iced ? 0 : 1),
			damageTo: (g, mob) => (mob.iced > g.tick ? 2 : 1),
			onSwing(g) {
				const { status } = g.player;
				if (!status.iced) return;
				status.iced -= 14;
				if (status.iced > 0) return;
				delete status.iced;
				g.emit('sound', { id: 'break', x: g.player.x, y: g.player.y, z: g.player.z });
			},
			onRespawn: (g) => { delete g.player.status.iced; },
			meter(g) {
				const { blow, met } = g.giant, { iced } = g.player.status;
				if (iced) return { label: 'Congelado: golpeie', value: iced / ICED, danger: true, always: true };
				return blow && !met && outside(g) ? { label: warm(g, g.player) || g.covered(g.player) ? 'Abrigado do sopro' : 'Procure fogo ou teto', value: Math.min(1, blow / INHALE), danger: true, always: true } : null;
			},
		},
		watched: {
			setup: (g) => { giant(g).clock = 0; g.gazed = 0; },
			tick(g) {
				const e = giant(g), p = g.player;
				if (inArena(g) !== !!e.hunt) {
					e.hunt = !e.hunt, e.clock = 0;
					e.side = e.toward = atan2(e.home.x - g.room.x, e.home.z - g.room.z);
				}
				const beat = e.clock = (e.clock + 1) % 420;
				prowl(g, e);
				if (beat === 250) g.emit('sound', { id: 'push', x: p.x, y: p.y, z: p.z });
				e.awake = beat < 250 ? ease(e.awake, 0, 0.06) : ease(e.awake, 1, 0.09);
				const open = beat > 295;
				const lens = pupil(e);
				const seen = open && outside(g) && g.sees(...lens, p.x, p.y + 1.4, p.z);
				g.gazed = D.clamp(g.gazed + (seen ? 0.045 : -0.05), 0, 1);
				if (g.gazed < 1 || g.tick % 13) return;
				g.hazard({ x: p.x, y: p.y, z: p.z, r: 2.6, warn: 15, life: 2, damage: 5, all: true, open: true, tall: 5, color: 'fire', drape: true, sound: 'thunder', cause: 'o olhar', onStart: (h) => g.emit('arc', { from: lens, to: [h.x, h.y, h.z] }) });
			},
			meter: (g) => {
				const { clock } = g.giant;
				if (!outside(g) || clock < 250) return null;
				return { label: clock < 295 ? 'O olho está abrindo' : 'O olhar', value: clock < 295 ? (clock - 250) / 45 : g.gazed, danger: true, always: true };
			},
		},
		dragonfire: {
			setup(g) {
				Object.assign(giant(g), { fly: true, awake: 1, wait: 360 });
			},
			tick(g) {
				const d = giant(g), p = g.player;
				// Na arena ele desce para lutar: o que passa no céu e o chefe são o mesmo.
				d.landed = inArena(g) || g.rooms[g.plan.boss].state === 'done';
				if (d.landed) return void (d.pass = null, d.fire = 0);
				if (!d.pass) {
					const a = g.tick * 0.008, reach = 86;
					const x = d.home.x + sin(a) * reach, z = d.home.z + cos(a) * reach;
					d.x = ease(d.x, x, 0.06), d.z = ease(d.z, z, 0.06), d.y = ease(d.y, d.home.y + sin(g.tick * 0.03) * 4, 0.04);
					d.yaw = a + PI / 2, d.fire = 0;
					if (outside(g) && --d.wait <= 0) {
						const angle = g.rng.range(0, PI * 2);
						d.pass = { angle, at: 0, x: p.x, y: p.y, z: p.z };
						g.emit('sound', { id: 'roar', x: p.x, y: p.y, z: p.z });
						g.hazard({ shape: 'line', x: p.x - sin(angle) * 34, y: p.y, z: p.z - cos(angle) * 34, angle, length: 68, width: 7, warn: 50, life: 70, every: 16, damage: 4.5, mobDamage: 1.6, all: true, open: true, tall: 9, color: 'fire', drape: true, sound: 'fire', cause: 'o dragão' });
					}
					return;
				}
				const { pass } = d, t = ++pass.at;
				const along = -150 + t * 3.4;
				const x = pass.x + sin(pass.angle) * along, z = pass.z + cos(pass.angle) * along;
				d.x = ease(d.x, x, t / 18), d.z = ease(d.z, z, t / 18), d.y = ease(d.y, pass.y + 24, 0.12);
				d.yaw = pass.angle;
				d.fire = smooth(-60, -30, along) - smooth(30, 60, along);
				if (t > 92) d.pass = null, d.wait = inArena(g) ? 230 : 380;
			},
			meter: (g) => (g.giant.pass && g.giant.pass.at < 50 ? { label: 'O dragão vem', value: g.giant.pass.at / 50, danger: true, always: true } : null),
		},
		beat: {
			setup: (g) => { giant(g).awake = 1; },
			tick(g) {
				const t = g.tick % 190;
				g.giant.beat = t < 6 ? t / 6 : t < 14 ? 1 - (t - 6) / 10 : t < 20 ? 0.2 + (t - 14) / 8 : Math.max(0, 0.95 - (t - 20) / 18);
				if (t === 0 || t === 14) g.emit('sound', { id: 'thud', x: g.player.x, y: g.player.y, z: g.player.z });
			},
			mobSpeed: (g) => (g.tick % 190 < 60 ? 1.45 : g.tick % 190 < 120 ? 0.55 : 1),
			damageTo: (g) => (g.tick % 190 >= 60 && g.tick % 190 < 120 ? 1.7 : 1),
			meter(g) {
				const t = g.tick % 190;
				return t < 60 ? { label: 'O sangue corre', value: 1 - t / 60, danger: true } : t < 120 ? { label: 'Sem fôlego', value: 1 - (t - 60) / 60 } : { label: 'Próxima batida', value: (t - 120) / 70 };
			},
		},
		tentacles: {
			setup: (g) => { Object.assign(giant(g), { awake: 1, wait: 300 }); },
			tick(g) {
				const k = giant(g), p = g.player, arm = k.arm;
				if (!arm) {
					if (outside(g) && --k.wait <= 0) {
						const angle = g.rng.range(0, PI * 2);
						k.arm = { angle, x: p.x - sin(angle) * 15, y: p.y, z: p.z - cos(angle) * 15, at: 0, hits: 0, raise: 1.2 };
						g.emit('sound', { id: 'wave', x: p.x, y: p.y, z: p.z });
						g.hazard({ shape: 'line', x: k.arm.x, y: p.y, z: k.arm.z, angle, length: 30, width: 5, warn: 36, life: 2, damage: 8, mobDamage: 2.4, all: true, tall: 7, color: 'water', drape: true, sound: 'thud', cause: 'o tentáculo' });
					}
					return;
				}
				arm.at++;
				arm.raise = arm.at < 28 ? ease(arm.raise, 1, 0.1) : arm.at < 37 ? ease(arm.raise, 0, 0.42) : arm.at > 105 ? ease(arm.raise, 1.35, 0.08) : 0;
				if (arm.at > 130) k.arm = null, k.wait = inArena(g) ? 150 : 270;
			},
			onSwing(g) {
				const { arm } = g.giant, p = g.player;
				if (!arm || arm.at < 37 || arm.at > 104) return;
				const dx = p.x - arm.x, dz = p.z - arm.z;
				const along = dx * sin(arm.angle) + dz * cos(arm.angle), side = dx * cos(arm.angle) - dz * sin(arm.angle);
				if (along < -2 || along > 32 || Math.abs(side) > 5) return;
				g.emit('mobHurt', { x: p.x + sin(p.yaw) * 2, y: p.y + 1, z: p.z + cos(p.yaw) * 2, amount: 1 });
				if (++arm.hits < 4) return;
				arm.at = 105;
				g.hazard({ x: arm.x + sin(arm.angle) * 15, y: arm.y, z: arm.z + cos(arm.angle) * 15, r: 11, warn: 1, life: 2, damage: 9, mobDamage: 3, all: true, hitsPlayer: false, tall: 8, color: 'water', drape: true, sound: 'blast' });
			},
			meter: (g) => {
				const { arm } = g.giant;
				return arm && arm.at >= 37 && arm.at < 105 ? { label: 'Tentáculo preso', value: 1 - (arm.hits ?? 0) / 4, always: true } : null;
			},
		},
	});
})();
