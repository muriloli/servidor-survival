(function () {
	const D = globalThis.Dungeon;
	const DT = 0.05;

	function speedOf(g, m) {
		let speed = m.speed * g.modifiers.speed;
		if (g.has('veloz')) speed *= 1.2;
		if (g.has('furia') && m.hp < m.maxHp * 0.3) speed *= 1.4;
		if (m.traits.includes('veloz')) speed *= 1.45;
		if (m.status.slow) speed *= 0.55;
		if (m.swimming && !m.base.swims && m.base.ai !== 'swimmer') speed *= 0.65;
		return speed * (g.mechanic.mobSpeed?.(g, m) ?? 1);
	}

	/** Anda na direção pedida; o empurrão que o mob levou continua valendo por um instante. */
	function steer(m, dx, dz, speed, grip = 0.25) {
		const length = Math.hypot(dx, dz) || 1;
		m.vx += (dx / length * speed - m.vx) * grip;
		m.vz += (dz / length * speed - m.vz) * grip;
		if (speed > 0.1) turn(m, dx, dz);
	}

	function turn(m, dx, dz) {
		const wanted = Math.atan2(dx, dz);
		let delta = wanted - m.yaw;
		while (delta > Math.PI) delta -= Math.PI * 2;
		while (delta < -Math.PI) delta += Math.PI * 2;
		m.yaw += delta * 0.3;
	}

	/** Vai até o alvo: reto quando enxerga e está no mesmo nível, pelo mapa de distâncias quando não. */
	function chase(g, m, speed) {
		const target = targetOf(g, m);
		const dx = target.x - m.x, dz = target.z - m.z;
		if (!m.flying && target.isPlayer && (Math.hypot(dx, dz) > 2.2 || Math.abs(target.y - m.y) > 1)) {
			const step = g.flowStep(m);
			if (step) {
				steer(m, step[0] - m.x, step[2] - m.z, speed);
				if (step[1] > m.y + 0.65 && m.grounded) m.vy = 8.4;
				return;
			}
		}
		steer(m, dx, dz, speed);
		if (m.blocked && m.grounded) m.vy = 8.4;
	}

	function targetOf(g, m) {
		const room = m.home;
		if (m.hunts && room.core && !room.core.gone && Math.hypot(g.player.x - m.x, g.player.z - m.z) > 2.6) return { x: room.core.x + 0.5, y: room.core.y, z: room.core.z + 0.5, width: 1, height: 1, core: room.core };
		return g.player;
	}

	const distanceTo = (m, t) => Math.hypot(t.x - m.x, t.z - m.z) - (t.width / 2 - 0.3);

	function strike(g, m, damage = m.damage) {
		const target = targetOf(g, m);
		if (target.core) {
			target.core.hp -= damage;
			target.core.flash = 4;
			return;
		}
		if (!g.hurtPlayer(damage, { source: m })) return;
		if (m.base.onHit) g.afflict(m.base.onHit);
		if (m.traits.includes('gelido')) g.afflict('slow');
		if (m.traits.includes('vampiro')) m.hp = Math.min(m.maxHp, m.hp + m.maxHp * 0.12);
		const dx = g.player.x - m.x, dz = g.player.z - m.z;
		const length = Math.hypot(dx, dz) || 1;
		g.player.vx += dx / length * 5, g.player.vz += dz / length * 5;
	}

	/** Só três atacam de perto ao mesmo tempo; os outros esperam a vez em volta. */
	function melee(g, m) {
		const target = targetOf(g, m);
		const distance = distanceTo(m, target);
		if (m.windup > 0) {
			steer(m, 0, 0, 0, 0.4);
			turn(m, target.x - m.x, target.z - m.z);
			if (--m.windup === 0) {
				if (distance < m.reach + 0.5 && Math.abs(target.y - m.y) < 2.2) strike(g, m);
				m.wait = 18;
				g.emit('sound', { id: 'mobSwing', x: m.x, y: m.y, z: m.z });
			}
			return;
		}
		if (distance < m.reach && Math.abs(target.y - m.y) < 1.9) {
			steer(m, 0, 0, 0, 0.3);
			turn(m, target.x - m.x, target.z - m.z);
			if (m.wait <= 0 && (target.core || g.attackers < 3 || m.elite)) {
				m.windup = m.base.role === 'bruto' ? 13 : 9;
				g.attackers++;
			}
			return;
		}
		chase(g, m, speedOf(g, m) * (distance < 3 && g.attackers >= 3 ? 0.4 : 1));
	}

	const SHOTS = {
		arrow: { speed: 17, gravity: 2 }, snowball: { speed: 14, gravity: 4 }, fire: { speed: 12, burst: 3 }, fireball: { speed: 9, reflect: true, blast: 2.4 }, wind: { speed: 13, push: true },
		homing: { speed: 6, homing: 0.07, life: 120 }, skull: { speed: 11, blast: 1.6 },
	};

	function shootAt(g, m) {
		const p = g.player;
		const kind = m.base.shot;
		if (kind === 'potion') {
			g.hazard({ x: p.x, y: p.y, z: p.z, r: 1.8, warn: 20, life: 50, every: 16, damage: m.damage / g.scale.damage * 0.5, color: 'poison', sound: 'splash' });
			return;
		}
		const rule = SHOTS[kind] ?? SHOTS.arrow;
		const send = () => {
			if (m.dead) return;
			const distance = Math.hypot(p.x - m.x, p.z - m.z);
			const lead = distance / rule.speed * 0.45;
			g.fire(m, kind, p.x + p.vx * lead, p.y + 1 + (rule.gravity ?? 0) * (distance / rule.speed) ** 2 / 2, p.z + p.vz * lead, rule.speed, m.damage, { gravity: rule.gravity ?? 0, reflect: rule.reflect, blast: rule.blast, homing: rule.homing, life: rule.life ?? 90, effect: m.base.onHit });
		};
		for (let k = 0; k < (rule.burst ?? 1); k++) k ? g.after(k * 5, send) : send();
		g.emit('sound', { id: kind === 'arrow' ? 'bow' : 'cast', x: m.x, y: m.y, z: m.z });
	}

	function ranged(g, m, near = 5, far = 11) {
		const p = g.player;
		const dx = p.x - m.x, dz = p.z - m.z;
		const distance = Math.hypot(dx, dz);
		const sees = g.tick % 5 === m.age % 5 ? (m.sees = g.sees(m.x, m.y + m.height * 0.8, m.z, p.x, p.y + 1.4, p.z)) : m.sees;
		if (m.windup > 0) {
			steer(m, 0, 0, 0, 0.4);
			turn(m, dx, dz);
			if (--m.windup === 0) shootAt(g, m), m.wait = g.rng.int(34, 60);
			return;
		}
		if (!sees || distance > far) chase(g, m, speedOf(g, m));
		else if (distance < near - 1.5) steer(m, -dx, -dz, speedOf(g, m) * 0.8), turn(m, dx, dz);
		else steer(m, -dz * m.side, dx * m.side, speedOf(g, m) * 0.45), turn(m, dx, dz);
		if (m.blocked) m.side *= -1;
		if (sees && m.wait <= 0) m.windup = 14;
	}

	function contact(g, m, wait = 18) {
		const target = targetOf(g, m);
		if (m.wait <= 0 && distanceTo(m, target) < m.width / 2 + 0.7 && Math.abs(target.y - m.y) < Math.max(1.6, m.height)) {
			strike(g, m);
			m.wait = wait;
			return true;
		}
		return false;
	}

	/** Voo: persegue um ponto no ar e respeita paredes. */
	function fly(g, m, tx, ty, tz, speed, grip = 0.12) {
		const dx = tx - m.x, dy = ty - m.y, dz = tz - m.z;
		const length = Math.hypot(dx, dy, dz) || 1;
		const pace = Math.min(speed, length * 3);
		m.vx += (dx / length * pace - m.vx) * grip, m.vy += (dy / length * pace - m.vy) * grip, m.vz += (dz / length * pace - m.vz) * grip;
	}

	const AI = {
		melee,
		ranged: (g, m) => ranged(g, m),
		leaper(g, m) {
			const p = targetOf(g, m);
			const dx = p.x - m.x, dz = p.z - m.z;
			const distance = Math.hypot(dx, dz);
			if (contact(g, m)) return;
			if (m.grounded && m.wait <= 0 && distance > 2.2 && distance < 5.5 && g.rng.chance(0.12)) {
				m.vx = dx / distance * 8.5, m.vz = dz / distance * 8.5, m.vy = 6;
				turn(m, dx, dz);
				m.leap = 14;
			}
			if (m.leap > 0) return void m.leap--;
			if (distance > m.width / 2 + 0.6) chase(g, m, speedOf(g, m));
			else steer(m, 0, 0, 0);
		},
		exploder(g, m) {
			const distance = Math.hypot(g.player.x - m.x, g.player.z - m.z);
			if (m.fuse > 0) {
				steer(m, 0, 0, 0, 0.4);
				if (--m.fuse === 0) {
					m.dead = true;
					m.home.killed = (m.home.killed ?? 0) + 1;
					g.emit('death', { x: m.x, y: m.y, z: m.z, scale: 1.4, id: m.id });
				}
				return;
			}
			chase(g, m, speedOf(g, m));
			if (distance < 2.3 && Math.abs(g.player.y - m.y) < 2) {
				m.fuse = 24;
				g.hazard({ x: m.x, y: m.y, z: m.z, follow: m, r: 3, warn: 24, life: 2, damage: m.damage / g.scale.damage, color: 'fire', all: true, mobDamage: 1.5 });
				g.emit('sound', { id: 'fuse', x: m.x, y: m.y, z: m.z });
			}
		},
		hopper(g, m) {
			const p = targetOf(g, m);
			contact(g, m, 16);
			if (m.grounded) {
				m.vx *= 0.5, m.vz *= 0.5;
				if (--m.hop > 0) return;
				m.hop = 10;
				const step = g.flowStep(m) ?? [p.x, p.y, p.z];
				const dx = step[0] - m.x + (p.x - m.x) * 0.2, dz = step[2] - m.z + (p.z - m.z) * 0.2;
				const length = Math.hypot(dx, dz) || 1;
				const speed = speedOf(g, m) * 1.7;
				m.vx = dx / length * speed, m.vz = dz / length * speed, m.vy = 7.6;
				turn(m, dx, dz);
			}
		},
		support(g, m) {
			ranged(g, m, 6, 11);
			if (m.age % 90 === 45) {
				let healed = false;
				for (const other of g.mobs) if (other !== m && !other.dead && other.hp < other.maxHp && Math.hypot(other.x - m.x, other.z - m.z) < 8) other.hp = Math.min(other.maxHp, other.hp + other.maxHp * (other.boss ? 0.01 : 0.14)), healed = true, g.emit('heal', { x: other.x, y: other.y + 1, z: other.z });
				if (healed) g.emit('sound', { id: 'cast', x: m.x, y: m.y, z: m.z });
			}
		},
		caster(g, m) {
			const p = g.player;
			const dx = p.x - m.x, dz = p.z - m.z;
			const distance = Math.hypot(dx, dz);
			if (distance < 5) steer(m, -dx, -dz, speedOf(g, m));
			else if (distance > 11) chase(g, m, speedOf(g, m));
			else steer(m, 0, 0, 0);
			turn(m, dx, dz);
			if (m.wait > 0) return;
			const minions = g.mobs.filter((o) => o.owner === m && !o.dead).length;
			if (minions < 2 && g.rng.chance(0.4)) {
				for (let k = 0; k < 2; k++) g.spawn('vex', m.home, { at: [m.x + k - 0.5, m.y + 1.5, m.z], health: 0.6, extra: { owner: m } });
				m.wait = 130;
			} else {
				const angle = Math.atan2(dx, dz);
				for (let k = 1; k <= 8; k++) g.hazard({ x: m.x + Math.sin(angle) * k * 1.3, y: m.y, z: m.z + Math.cos(angle) * k * 1.3, r: 0.8, warn: 12 + k * 3, life: 3, damage: m.damage / g.scale.damage, color: 'magic', sound: k % 3 ? false : 'bite' });
				m.wait = 65;
			}
			m.casting = 14;
		},
		flyer(g, m) {
			const p = targetOf(g, m);
			if (contact(g, m, 26)) m.retreat = 16;
			const angle = m.phase + m.age * 0.05;
			if (m.retreat > 0) m.retreat--, fly(g, m, p.x + Math.sin(angle) * 5, p.y + 3, p.z + Math.cos(angle) * 5, speedOf(g, m) * 1.4);
			else fly(g, m, p.x + Math.sin(angle) * 0.6, p.y + 0.9, p.z + Math.cos(angle) * 0.6, speedOf(g, m) * 1.5);
			turn(m, p.x - m.x, p.z - m.z);
		},
		floater(g, m) {
			const p = g.player;
			const angle = m.phase + m.age * 0.012;
			fly(g, m, p.x + Math.sin(angle) * 7, p.y + 2.4 + Math.sin(m.age * 0.08) * 0.5, p.z + Math.cos(angle) * 7, speedOf(g, m));
			turn(m, p.x - m.x, p.z - m.z);
			if (m.windup > 0) {
				if (--m.windup === 0) shootAt(g, m), m.wait = 60;
			} else if (m.wait <= 0 && g.sees(m.x, m.y + 1, m.z, p.x, p.y + 1.4, p.z)) m.windup = 18;
		},
		bomber(g, m) {
			const p = g.player;
			fly(g, m, p.x + Math.sin(m.phase + m.age * 0.006) * 9, m.home.y + Math.min(6, m.home.h - 4), p.z + Math.cos(m.phase + m.age * 0.006) * 9, speedOf(g, m));
			turn(m, p.x - m.x, p.z - m.z);
			if (m.windup > 0) {
				if (--m.windup === 0) shootAt(g, m), m.wait = 75;
			} else if (m.wait <= 0) m.windup = 22;
		},
		swimmer(g, m) {
			const p = g.player;
			const angle = m.phase + m.age * 0.015;
			const beam = m.base.shot === 'beam';
			if (m.dash > 0) {
				m.dash--;
				contact(g, m, 20);
				return;
			}
			const keep = beam ? 6 : 3;
			fly(g, m, p.x + Math.sin(angle) * keep, p.y + 0.8 + Math.sin(m.age * 0.06), p.z + Math.cos(angle) * keep, speedOf(g, m) * 1.3);
			turn(m, p.x - m.x, p.z - m.z);
			if (m.base.shot === 'none') return void contact(g, m);
			if (m.windup > 0) {
				m.aim = beam;
				if (--m.windup === 0) {
					m.aim = false;
					if (beam) {
						if (g.sees(m.x, m.y + 0.4, m.z, p.x, p.y + 1, p.z)) g.hurtPlayer(m.damage, { source: m }), g.emit('sound', { id: 'zap', x: m.x, y: m.y, z: m.z });
					} else {
						const dx = p.x - m.x, dy = p.y + 0.6 - m.y, dz = p.z - m.z;
						const length = Math.hypot(dx, dy, dz) || 1;
						m.vx = dx / length * 11, m.vy = dy / length * 11, m.vz = dz / length * 11;
						m.dash = 14;
					}
					m.wait = 50;
				}
			} else if (m.wait <= 0) m.windup = beam ? 34 : 16;
		},
		charger(g, m) {
			const p = g.player;
			const dx = p.x - m.x, dz = p.z - m.z;
			const distance = Math.hypot(dx, dz);
			if (m.stun > 0) return void (m.stun--, m.vulnerable = m.stun ? 1.5 : 1, steer(m, 0, 0, 0));
			if (m.aiming > 0) {
				steer(m, 0, 0, 0, 0.4);
				if (--m.aiming === 0) m.rush = 18;
				return;
			}
			if (m.rush > 0) {
				m.rush--;
				m.vx = Math.sin(m.lane) * 13, m.vz = Math.cos(m.lane) * 13;
				if (contact(g, m, 24)) g.player.vy = 6;
				if (m.blocked && m.grounded) m.rush = 0, m.stun = 34, g.emit('sound', { id: 'thud', x: m.x, y: m.y, z: m.z });
				if (!m.rush) m.wait = 50;
				return;
			}
			if (m.wait <= 0 && distance > 3.5 && distance < 13 && Math.abs(p.y - m.y) < 1.5 && g.sees(m.x, m.y + 0.8, m.z, p.x, p.y + 1, p.z)) {
				m.lane = m.yaw = Math.atan2(dx, dz);
				m.aiming = 18;
				g.hazard({ shape: 'line', x: m.x, y: m.y, z: m.z, angle: m.lane, length: 11, width: m.width + 0.3, warn: 18, life: 1, damage: 0, color: 'danger', sound: false, hitsPlayer: false });
				return;
			}
			melee(g, m);
		},
		jumper(g, m) {
			const p = g.player;
			turn(m, p.x - m.x, p.z - m.z);
			if (m.grounded) {
				m.vx *= 0.6, m.vz *= 0.6;
				if (--m.hop > 0) return;
				m.hop = 22;
				const angle = Math.atan2(p.x - m.x, p.z - m.z) + g.rng.range(-1.4, 1.4) + (Math.hypot(p.x - m.x, p.z - m.z) < 5 ? Math.PI : 0);
				m.vx = Math.sin(angle) * 7.5, m.vz = Math.cos(angle) * 7.5, m.vy = 8.5;
				m.air = 8;
			} else if (m.air > 0 && --m.air === 0) {
				shootAt(g, m);
			}
		},
		blinker(g, m) {
			const p = g.player;
			if (m.blinkWait > 0) m.blinkWait--;
			const distance = Math.hypot(p.x - m.x, p.z - m.z);
			if (!(m.blinkWait > 0) && (m.hurt === 4 || distance > 7) && !m.boss) {
				m.blinkWait = 70;
				D.blink(g, m, p.x - Math.sin(p.yaw) * 2.4, p.z - Math.cos(p.yaw) * 2.4);
				m.wait = 14;
			}
			melee(g, m);
		},
		turret(g, m) {
			const p = g.player;
			m.vx = m.vz = 0;
			m.immune = m.age % 120 > 80;
			if (!m.immune && m.wait <= 0) shootAt(g, m), m.wait = 55;
			turn(m, p.x - m.x, p.z - m.z);
		},
		swooper(g, m) {
			const p = g.player;
			const angle = m.phase + m.age * 0.045;
			if (m.dive > 0) {
				m.dive--;
				fly(g, m, p.x, p.y + 0.9, p.z, speedOf(g, m) * 2.1, 0.16);
				if (contact(g, m, 20)) m.dive = 0;
			} else {
				fly(g, m, p.x + Math.sin(angle) * 6, m.home.y + Math.min(5.5, m.home.h - 2), p.z + Math.cos(angle) * 6, speedOf(g, m) * 1.4);
				if (m.age % 80 === Math.floor(m.phase * 10) % 80) m.dive = 32;
			}
			turn(m, m.vx, m.vz);
		},
		/** Só anda quando ninguém olha. */
		stalker(g, m) {
			const p = g.player;
			const dx = m.x - p.x, dz = m.z - p.z;
			m.watched = D.inFront(p.yaw, dx, dz) > 0.62 && Math.hypot(dx, dz) < 18 && g.sees(p.x, p.y + 1.6, p.z, m.x, m.y + m.height * 0.6, m.z);
			if (m.watched) {
				m.vx = m.vz = 0;
				m.windup = 0;
				return;
			}
			melee(g, m);
		},
	};

	/** Leva o mob para perto do ponto, se houver chão. */
	D.blink = function (g, m, x, z) {
		g.emit('blink', { x: m.x, y: m.y, z: m.z });
		for (const [ox, oz] of [[0, 0], [1, 0], [-1, 0], [0, 1], [0, -1], [2, 0], [0, 2], [-2, 0], [0, -2]]) {
			for (const dy of [0, 1, 2, -1]) {
				const cx = Math.floor(x + ox), cy = Math.floor(m.home.y) + dy, cz = Math.floor(z + oz);
				if (!D.insideRoom(m.home, cx - m.home.x, cz - m.home.z) || !g.canStand(cx, cy, cz)) continue;
				m.x = cx + 0.5, m.y = cy, m.z = cz + 0.5;
				g.emit('blink', { x: m.x, y: m.y, z: m.z });
				return true;
			}
		}
		return false;
	};

	function traits(g, m) {
		if (m.traits.includes('ardente') && m.age % 14 === 0 && Math.hypot(m.vx, m.vz) > 1) g.hazard({ x: m.x, y: m.y, z: m.z, r: 0.8, warn: 6, life: 45, every: 15, damage: 1.5, color: 'fire', sound: false });
		if (m.traits.includes('pastor') && m.age % 40 === 0) for (const o of g.mobs) if (o !== m && !o.dead && !o.led && Math.hypot(o.x - m.x, o.z - m.z) < 8) o.led = true, o.damage *= 1.25, o.speed *= 1.15;
		if (m.traits.includes('magnetico') && m.age % 120 === 0) {
			const p = g.player;
			const dx = m.x - p.x, dz = m.z - p.z;
			const length = Math.hypot(dx, dz) || 1;
			if (length < 10) p.vx += dx / length * 14, p.vz += dz / length * 14, g.emit('arc', { from: [p.x, p.y + 1, p.z], to: [m.x, m.y + 1, m.z] });
		}
	}

	D.mobTick = function (g, m) {
		m.age++;
		m.side ??= m.phase > 3 ? 1 : -1;
		if (m.hurt > 0) m.hurt--;
		if (m.casting > 0) m.casting--;
		if (m.rising > 0) return void m.rising--;
		if (m.resting) {
			if (m.hurt <= 0 && Math.hypot(m.x - g.player.x, m.z - g.player.z) > 9) return;
			m.resting = false;
		}
		if ((g.frozen > g.tick || m.iced > g.tick) && !m.boss) return;
		if (m.wait > 0) m.wait -= g.has('veloz') && g.tick % 4 === 0 ? 2 : 1;
		for (const key of Object.keys(m.status)) if (--m.status[key] <= 0) delete m.status[key];
		m.swimming = !!g.inLiquid(m);
		if (m.expires && g.tick > m.expires) return void (m.dead = true, g.emit('blink', { x: m.x, y: m.y, z: m.z }));
		if (m.boss) D.Bosses.tick(g, m);
		else {
			traits(g, m);
			AI[m.base.ai](g, m);
		}
		if (!m.flying) m.vy = m.swimming && g.dungeon.type.theme.flooded ? Math.max(-3, m.vy - 12 * DT) + (g.player.y > m.y + 1 ? 1.2 : 0) : m.vy - 28 * DT * (g.mechanic.gravity?.(g) ?? 1);
		g.move(m, m.vx * DT, m.vy * DT, m.vz * DT);
		if (m.flying) m.y = Math.max(m.y, m.home.y - 2);
		unstick(g, m);
	};

	/** Rede de segurança: quem caiu ou ficou preso volta para a sala. */
	function unstick(g, m) {
		if (m.y < g.lowest() || m.y < 2) {
			if (m.boss || m.elite) return back(g, m);
			g.killMob(m);
			return;
		}
		if (m.age % 40) return;
		const here = g.roomAt(m.x, m.y, m.z);
		const lost = here !== m.home && !m.minion;
		const p = g.player;
		const far = Math.hypot(p.x - m.x, p.z - m.z) > m.reach + 2 && !['ranged', 'support', 'caster', 'floater', 'bomber', 'turret'].includes(m.base.ai);
		const still = Math.hypot(m.x - (m.lastX ?? 0), m.z - (m.lastZ ?? 0)) < 0.4;
		m.lastX = m.x, m.lastZ = m.z;
		m.stuck = lost || (still && far && !m.watched && !m.boss) ? (m.stuck ?? 0) + 1 : 0;
		if (m.stuck > (lost ? 1 : 4) && m.home.state === 'active') back(g, m);
	}

	function back(g, m) {
		[m.x, m.y, m.z] = D.spawnSpot(g, m.home, 'cerco', m.base);
		m.vx = m.vy = m.vz = 0;
		m.stuck = 0;
		m.rising = 8;
	}

	D.steer = steer;
	D.sendBack = back;
	D.turn = turn;
	D.chase = chase;
	D.meleeAI = melee;
	D.fly = fly;
	D.contact = contact;
	D.shootAt = shootAt;
})();
