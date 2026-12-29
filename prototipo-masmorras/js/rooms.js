(function () {
	const D = globalThis.Dungeon;

	Object.assign(D.PropKinds, {
		premio: { name: 'Prêmio da sala', block: 'lodestone', solid: true, use: 'Pegar o prêmio' },
		escudo: { name: 'Fonte do escudo', block: 'crying_obsidian', solid: true, hp: 16 },
		descida: { name: 'Descida', block: 'crying_obsidian', use: 'Seguir' },
	});
	D.Mobs.mimic = { name: 'Mímico', role: 'bruto', hp: 46, damage: 6, speed: 3, cost: 6, ai: 'leaper', scale: 1, reach: 1.7, width: 0.9, height: 0.9 };

	const ESCORT = D.Formations.find((f) => f.id === 'comitiva');
	const alive = (g, room) => g.mobs.filter((m) => m.home === room && !m.dead && !m.minion);

	/** Põe na fila uma onda nova. Os mobs saem aos poucos, até o limite de uma vez só. */
	function sendWave(g, room, budget, formation = D.pickFormation(g, room)) {
		room.wave = (room.wave ?? 0) + 1;
		room.queue.push(...D.composeWave(g, room, budget, formation, room.wave));
		if (g.mechanic.onWave) g.mechanic.onWave(g, room);
	}

	function drain(g, room) {
		if (!room.queue.length || g.tick % 4) return;
		const limit = g.scale.atOnce + (room.size === 'L' || room.size === 'B' ? 3 : room.size === 'S' ? -1 : 0);
		if (alive(g, room).length >= limit) return;
		const next = room.queue.shift();
		const mob = g.spawn(next.id, room, { formation: next.formation, traits: next.traits, extra: next.extra });
		if (room.kind === 'defesa') mob.hunts = g.rng.chance(0.55);
	}

	/** Diretor: quanto mais o jogador apanhou, mais longa a pausa até a próxima onda. */
	const pause = (g) => Math.round(24 + g.stress * 70);

	const wavesDone = (g, room) => !room.queue.length && !alive(g, room).length;

	function fightWaves(g, room, total, budget, last) {
		drain(g, room);
		const left = alive(g, room).length;
		room.hud = { text: `Onda ${Math.max(1, room.wave ?? 1)} de ${total}`, value: ((room.wave ?? 1) - 1 + (1 - (left + room.queue.length) / Math.max(1, room.sent ?? 1))) / total };
		if (room.queue.length || left > (room.wave < total ? 1 : 0)) return false;
		if (room.wave >= total) return left === 0;
		if (room.timer-- > 0) return false;
		sendWave(g, room, budget / total * (0.75 + room.wave * 0.25), room.wave === total - 1 ? last : undefined);
		room.sent = room.queue.length + left;
		room.timer = pause(g);
		return false;
	}

	function firstWave(g, room, total, budget) {
		sendWave(g, room, budget / total * 0.8);
		room.sent = room.queue.length;
		room.timer = pause(g);
	}

	const waveCount = (g, room) => Math.max(2, g.dungeon.rarity.waves + (room.size === 'S' ? -1 : 0));
	const propsOf = (g, room, type) => g.props.filter((p) => p.room === room.id && p.type === type && !p.gone);
	const seconds = (ticks) => Math.max(0, Math.ceil(ticks / 20));

	const plain = {
		start: (g, room) => firstWave(g, room, waveCount(g, room), D.roomBudget(g, room)),
		tick: (g, room) => fightWaves(g, room, waveCount(g, room), D.roomBudget(g, room)),
	};

	const Rooms = {
		horda: plain,
		selo: plain,
		elite: {
			start(g, room) {
				room.queue.push(...D.composeWave(g, room, D.roomBudget(g, room) * 0.75, ESCORT, 3));
				room.wave = 1;
			},
			tick(g, room) {
				drain(g, room);
				const elite = alive(g, room).find((m) => m.elite);
				room.hud = { text: elite ? `${elite.name} ${elite.traits.map((t) => D.EliteTraits.find((e) => e.id === t).name.toLowerCase()).join(' e ')}` : 'Derrote a comitiva', value: elite ? elite.hp / elite.maxHp : 0 };
				return wavesDone(g, room);
			},
		},
		minichefe: {
			start(g, room) {
				const pool = g.dungeon.type.mobs.brute.filter((id) => D.Mobs[id].height * 1.4 < room.h);
				const id = pool.length ? g.rng.pick(pool) : g.dungeon.type.mobs.melee[0];
				const boss = g.spawn(id, room, { at: D.spawnSpot(g, room, 'cerco', D.Mobs[id]), scale: 1.35, health: 7 / Math.max(1, D.Mobs[id].hp / 40) * (g.has('tiranica') ? 1.3 : 1), damage: 1.1 });
				Object.assign(boss, { boss: true, mini: true, attacks: g.rng.shuffle(g.dungeon.type.boss.attacks.filter((a) => a !== 'clones' && a !== 'flyby')).slice(0, 2), phase: 1, phases: 1, wait: 40, name: `${boss.name} veterano` });
				room.boss = boss;
				g.message(boss.name);
			},
			tick(g, room) {
				room.hud = { text: room.boss.name, value: room.boss.hp / room.boss.maxHp };
				return room.boss.dead && !alive(g, room).length;
			},
		},
		sobreviver: {
			start(g, room) {
				room.clock = 20 * (24 + D.Rarities.indexOf(g.dungeon.rarity) * 4);
				room.length = room.clock;
				sendWave(g, room, D.roomBudget(g, room) * 0.35);
			},
			tick(g, room) {
				drain(g, room);
				room.clock--;
				if (room.clock % 110 === 0 && room.clock > 60) sendWave(g, room, D.roomBudget(g, room) * 0.24);
				room.hud = { text: `Aguente: ${seconds(room.clock)} s`, value: room.clock / room.length };
				return room.clock <= 0;
			},
		},
		totens: {
			start(g, room) {
				for (const p of propsOf(g, room, 'totem')) p.maxHp = p.hp = 42, p.next = g.tick + g.rng.int(5, 40);
				room.total = propsOf(g, room, 'totem').length;
				room.wave = 1;
			},
			tick(g, room) {
				const totems = propsOf(g, room, 'totem');
				for (const p of totems) {
					if (g.tick < p.next || alive(g, room).length >= g.scale.atOnce) continue;
					p.next = g.tick + 85;
					const pool = g.dungeon.type.mobs;
					const id = g.rng.pick(g.rng.chance(0.7) ? pool.melee : pool.swarm);
					const spot = D.DIRS.map(([dx, dz]) => [p.x + dx, p.y, p.z + dz]).find((c) => g.canStand(...c));
					g.spawn(id, room, spot ? { at: [spot[0] + 0.5, spot[1], spot[2] + 0.5] } : {});
				}
				room.hud = { text: `Geradores: ${totems.length}`, value: totems.reduce((sum, p) => sum + p.hp / p.maxHp, 0) / room.total };
				return !totems.length && !alive(g, room).length;
			},
		},
		defesa: {
			start(g, room) {
				room.core = propsOf(g, room, 'nucleo')[0];
				room.core.maxHp = room.core.hp = 60 * g.scale.damage;
				firstWave(g, room, 3, D.roomBudget(g, room));
			},
			tick(g, room) {
				const done = fightWaves(g, room, 3, D.roomBudget(g, room));
				room.hud = { text: `Núcleo · onda ${room.wave} de 3`, value: room.core.hp / room.core.maxHp };
				if (room.core.hp > 0) return done;
				room.failed = true;
				g.removeProp(room.core);
				g.message('O núcleo quebrou', 'A sala abre, mas o prêmio se perdeu.');
				return true;
			},
		},
		fenda: {
			start(g, room) {
				room.clock = room.length = 20 * 18;
				room.riftKills = 0;
				room.killed = 0;
				sendWave(g, room, D.roomBudget(g, room) * 0.4, D.Formations.find((f) => f.id === 'enxame'));
			},
			tick(g, room) {
				drain(g, room);
				if (room.killed > room.riftKills) room.clock = Math.min(room.length, room.clock + (room.killed - room.riftKills) * 9), room.riftKills = room.killed;
				room.clock--;
				room.rift = Math.min(1, (room.rift ?? 0) + 0.004);
				if (alive(g, room).length + room.queue.length < 4 && room.clock > 60 && room.wave < 8) sendWave(g, room, D.roomBudget(g, room) * 0.28);
				room.hud = { text: `Fenda: ${room.killed} derrotados`, value: room.clock / room.length };
				if (room.clock > 0 && !(room.wave >= 8 && wavesDone(g, room))) return false;
				g.coins += room.killed * 2;
				return true;
			},
		},
		ritual: {
			start(g, room) {
				room.risen = [];
				room.circle = Math.max(3.5, Math.min(room.rx, room.rz) - 1.5);
				firstWave(g, room, 2, D.roomBudget(g, room));
			},
			tick(g, room) {
				const outside = Math.hypot(g.player.x - room.x - 0.5, g.player.z - room.z - 0.5) > room.circle + 0.5;
				if (outside && g.tick % 20 === 0) g.hurtPlayer(1.5 * g.scale.damage, { ignore: true });
				for (const m of g.mobs) {
					const dx = room.x + 0.5 - m.x, dz = room.z + 0.5 - m.z;
					const away = Math.hypot(dx, dz);
					if (m.home === room && away > room.circle - 0.5) m.vx += dx / away * 1.6, m.vz += dz / away * 1.6;
				}
				drain(g, room);
				room.hud = { text: room.second ? 'Eles voltaram' : 'Fique dentro do círculo', value: room.second ? 0.5 : 1 };
				if (!wavesDone(g, room)) return false;
				if (room.second) return true;
				if (room.timer-- > 0) return false;
				room.second = true;
				const bodies = room.risen.slice(-12);
				room.risen = undefined;
				for (const [id, x, y, z] of bodies) g.spawn(id, room, { at: [x, y, z], health: 0.6, extra: { split: true, ghost: true } });
				return !bodies.length;
			},
		},
		almas: {
			start(g, room) {
				room.need = 8 + D.Rarities.indexOf(g.dungeon.rarity) * 2;
				room.given = 0;
				g.carried = 0;
				sendWave(g, room, D.roomBudget(g, room) * 0.4);
			},
			tick(g, room) {
				drain(g, room);
				if (alive(g, room).length + room.queue.length < 3 && g.tick % 40 === 0) sendWave(g, room, D.roomBudget(g, room) * 0.25);
				room.hud = { text: `Almas: ${room.given} de ${room.need}${g.carried ? ` (+${g.carried})` : ''}`, value: room.given / room.need };
				return room.given >= room.need;
			},
		},
		armadilhas: {
			open: true,
			tick(g, room) {
				room.hud = { text: 'Chegue até a alavanca', value: null };
				return !!room.pulled;
			},
		},
		sequencia: {
			open: true,
			start(g, room) {
				const bells = propsOf(g, room, 'sino');
				const length = Math.min(6, 3 + Math.floor(D.Rarities.indexOf(g.dungeon.rarity) / 2));
				room.song = Array.from({ length }, () => g.rng.int(0, bells.length - 1));
				room.said = 0;
				room.play = 0;
			},
			tick(g, room) {
				const bells = propsOf(g, room, 'sino');
				if (room.play < room.song.length * 14 + 10) {
					if (room.play >= 10 && (room.play - 10) % 14 === 0) ring(g, bells[room.song[(room.play - 10) / 14]]);
					room.play++;
					room.hud = { text: 'Escute os sinos', value: null };
					room.idle = 0;
				} else {
					if (++room.idle > 200) room.play = 0, room.said = 0;
					room.hud = { text: `Repita: ${room.said} de ${room.song.length}`, value: room.said / room.song.length };
				}
				return room.said >= room.song.length;
			},
		},
		tochas: {
			open: true,
			tick(g, room) {
				const all = propsOf(g, room, 'braseiro');
				for (const p of all) if (p.lit > 0) p.lit--;
				const lit = all.filter((p) => p.lit > 0).length;
				room.hud = { text: `Chamas: ${lit} de ${all.length}`, value: lit / all.length };
				return lit === all.length;
			},
		},
		blocos: {
			open: true,
			tick(g, room) {
				const plates = propsOf(g, room, 'placa');
				const blocks = propsOf(g, room, 'bloco');
				const done = plates.filter((p) => blocks.some((b) => b.x === p.x && b.z === p.z)).length;
				room.hud = { text: `Placas: ${done} de ${plates.length}`, value: done / Math.max(1, plates.length) };
				return done === plates.length;
			},
		},
		final: {
			start: (g, room) => firstWave(g, room, g.dungeon.rarity.waves + 1, D.roomBudget(g, room)),
			tick: (g, room) => fightWaves(g, room, g.dungeon.rarity.waves + 1, D.roomBudget(g, room), ESCORT),
		},
		chefe: {
			start: (g, room) => D.Bosses.start(g, room),
			tick(g, room) {
				room.hud = { text: room.boss.name, value: Math.max(0, room.boss.hp / room.boss.maxHp), boss: true, phases: room.boss.phases };
				return room.boss.dead;
			},
		},
	};

	function ring(g, prop) {
		prop.flash = 8;
		g.emit('sound', { id: 'bell', x: prop.x, y: prop.y, z: prop.z, pitch: [0.8, 1, 1.2, 1.5][prop.order ?? 1] });
	}

	D.startRoom = function (g, room) {
		const rule = Rooms[room.kind];
		if (!rule) {
			room.state = 'done';
			if (room.kind === 'fonte') g.checkpoint = [g.player.x, g.player.y, g.player.z];
			return;
		}
		room.state = 'active';
		room.queue = [];
		room.wave = 0;
		room.timer = 20;
		if (!rule.open) g.barRoom(room, true);
		rule.start?.(g, room);
		g.mechanic.onRoom?.(g, room);
		if (room.kind !== 'chefe' && room.kind !== 'minichefe') g.message(D.RoomKinds[room.kind].name, D.RoomKinds[room.kind].goal);
	};

	D.tickRoom = function (g, room) {
		if (Rooms[room.kind].tick(g, room)) g.clearRoom(room);
	};

	/** Depois de cair no meio de uma sala, ela recomeça do zero. */
	D.resetRoom = function (g, room) {
		for (const key of ['queue', 'wave', 'sent', 'clock', 'rift', 'second', 'risen', 'given', 'failed', 'song', 'said', 'pulled', 'killed', 'extra', 'edge']) delete room[key];
		g.carried = 0;
		room.timer = 0;
		for (const prop of g.props) {
			if (prop.room !== room.id || !['totem', 'nucleo', 'lanterna', 'coracao', 'cristal', 'esporo'].includes(prop.type)) continue;
			prop.gone = false;
			prop.hp = prop.maxHp;
			if (prop.solid) g.block(prop.x, prop.y, prop.z, { prop });
		}
		g.props = g.props.filter((p) => !(p.room === room.id && p.type === 'escudo' && (g.removeProp(p), true)));
	};

	/** Coloca um objeto novo no ponto livre mais perto do centro da sala. */
	function addProp(g, room, type, extra = {}) {
		const kind = D.PropKinds[type];
		let best = null;
		for (let dz = -room.rz; dz <= room.rz; dz++) for (let dx = -room.rx; dx <= room.rx; dx++) {
			if (!D.insideRoom(room, dx, dz)) continue;
			for (const dy of [0, 1]) {
				const x = room.x + dx, y = room.y + dy, z = room.z + dz;
				if (!g.canStand(x, y, z) || !g.world.walkable[g.world.at(x, y, z)] || Math.hypot(g.player.x - x - 0.5, g.player.z - z - 0.5) < 1.3) continue;
				if (g.props.some((p) => !p.gone && Math.abs(p.x - x) < 2 && Math.abs(p.z - z) < 2)) continue;
				const score = Math.hypot(dx, dz);
				if (!best || score < best[0]) best = [score, x, y, z];
				break;
			}
		}
		const [, x, y, z] = best ?? [0, room.x, room.y, room.z];
		const prop = { id: g.props.length, type, room: room.id, x, y, z, hp: kind.hp ?? 0, maxHp: kind.hp ?? 0, solid: !!kind.solid, fresh: g.tick, ...extra };
		g.props.push(prop);
		if (prop.solid) g.block(x, y, z, { prop });
		return prop;
	}
	D.addProp = addProp;

	D.giveReward = function (g, room) {
		const center = { x: room.x + 0.5, y: room.y + 0.5, z: room.z + 0.5 };
		if (D.RoomKinds[room.kind].last) {
			const { boss } = g.dungeon.type;
			const medal = g.medal();
			for (let k = 0; k < 1 + (medal?.chests ?? 0); k++) addProp(g, room, 'bau', { loot: 'final' });
			addProp(g, room, 'descida');
			g.message(boss ? `${boss.name} caiu` : 'Masmorra vencida', medal ? `Medalha de ${medal.name.toLowerCase()}` : 'Sem medalha desta vez');
			return;
		}
		if (room.holds) {
			addProp(g, room, 'premio', { reward: room.holds.key ? 'key' : 'bossKey', key: room.holds.key });
			return;
		}
		if (room.failed || !room.reward || room.reward === 'seal') return;
		if (room.reward === 'coins') for (let k = 0; k < 8; k++) g.drop('coin', center, 3);
		else if (room.reward === 'potion') g.drop('potion', center, 1);
		else if (room.reward === 'loot') addProp(g, room, 'bau', { loot: 'sala' });
		else addProp(g, room, 'premio', { reward: 'blessing' });
	};

	D.offerBlessing = function (g) {
		const options = g.rng.shuffle(D.Blessings).slice(0, 3);
		g.choice = {
			title: 'Escolha uma bênção', note: 'Vale até você sair da masmorra', kind: 'blessing',
			options: options.map((b) => ({ name: b.name, text: b.text, icon: b.icon, action() { b.apply(g.player); g.blessings.push(b.id); } })),
		};
	};

	D.choose = function (g, index) {
		const { choice } = g;
		const option = choice.options[index];
		if (option?.price > g.coins) return false;
		g.choice = null;
		if (option) {
			if (option.price) g.coins -= option.price;
			option.action?.();
		}
		return true;
	};

	const WARES = [
		{ name: 'Poção', text: 'Cura quase metade da vida', icon: 'potion', price: 18, action: (g) => { g.player.potions++; } },
		{ name: 'Bênção', text: 'Escolha uma entre três', icon: 'enchanted_book', price: 45, action: (g) => D.offerBlessing(g) },
		{ name: 'Baú lacrado', text: 'Um prêmio ao acaso', icon: 'chest', price: 60, action: (g) => g.addLoot(1, 0.4) },
	];

	/** O texto do botão de usar, ou null quando não há nada a fazer agora. */
	D.useLabel = function (g, prop) {
		const room = g.rooms[prop.room];
		const kind = D.PropKinds[prop.type];
		switch (prop.type) {
			case 'selo': return room.state === 'done' ? kind.use : null;
			case 'calice': return room.state === 'active' && g.carried ? `Entregar ${g.carried} ${g.carried > 1 ? 'almas' : 'alma'}` : null;
			case 'sino': return room.state === 'active' && room.play >= (room.song?.length ?? 0) * 14 + 10 ? kind.use : null;
			case 'braseiro': return room.state === 'active' && !(prop.lit > 0) ? kind.use : null;
			case 'bloco': return room.state === 'active' ? kind.use : null;
			case 'alavanca': return prop.reset ? (room.state === 'active' ? 'Voltar os blocos' : null) : room.state === 'active' ? kind.use : null;
			case 'premio': return prop.reward === 'blessing' ? 'Escolher uma bênção' : prop.reward === 'bossKey' ? 'Pegar a chave final' : `Pegar a ${prop.key.name.toLowerCase()}`;
			case 'banca': return `${WARES[prop.slot].name}: ${WARES[prop.slot].price} moedas`;
			case 'bau': return room.state === 'done' ? kind.use : null;
			default: return g.mechanic.label ? g.mechanic.label(g, prop, room) ?? kind.use : kind.use;
		}
	};

	D.useProp = function (g, prop) {
		const room = g.rooms[prop.room];
		const p = g.player;
		const sound = (id) => g.emit('sound', { id, x: prop.x, y: prop.y, z: prop.z });
		switch (prop.type) {
			case 'portal':
				g.choice = { title: 'Sair da masmorra?', note: 'Você leva só o que já pegou', kind: 'leave', options: [{ name: 'Ficar' }, { name: 'Sair', action: () => g.finish(false) }] };
				return;
			case 'descida':
				g.choice = {
					title: 'A masmorra continua', kind: 'end', note: `Andar ${g.floor} vencido`,
					options: [
						{ name: 'Sair com o prêmio', text: `${g.loot.length} ${g.loot.length === 1 ? 'item' : 'itens'} e ${g.coins} moedas`, action: () => g.finish(true) },
						{ name: 'Descer mais um andar', text: 'Mobs 5 níveis acima e baús melhores. Se cair lá, perde os itens.', action() { g.finish(true); g.over.deeper = true; } },
					],
				};
				return;
			case 'bau':
				prop.used = true;
				if (prop.mimic) {
					g.removeProp(prop);
					const mob = g.spawn('mimic', room, { at: [prop.x + 0.5, prop.y, prop.z + 0.5], instant: true, extra: { mimic: true, minion: true } });
					mob.elite = true;
					g.message('Mímico');
					return;
				}
				sound('chest');
				prop.open = true;
				g.addLoot(prop.loot === 'final' ? 2 : 1, prop.loot === 'final' ? 0.6 : prop.loot === 'segredo' ? 0.4 : 0.1);
				for (let k = 0; k < 4; k++) g.drop('coin', { x: prop.x + 0.5, y: prop.y + 0.5, z: prop.z + 0.5 }, 3);
				return;
			case 'premio':
				prop.used = true;
				g.removeProp(prop);
				if (prop.reward === 'blessing') return D.offerBlessing(g);
				if (prop.reward === 'bossKey') g.bossKey = true;
				else g.keys.add(prop.key.id);
				sound('key');
				g.message(prop.reward === 'bossKey' ? 'Chave final' : prop.key.name);
				return;
			case 'selo': {
				prop.used = true;
				prop.lit = 1;
				g.seals++;
				sound('seal');
				const total = g.links.find((l) => l.lock === 'boss').seals;
				g.message(`Selo ${g.seals} de ${total}`, g.seals >= total ? 'A porta final pode ser aberta.' : '');
				return;
			}
			case 'fonte':
				prop.used = true;
				g.heal(p.maxHp);
				p.potions = Math.max(p.potions, 3);
				p.status = {};
				g.checkpoint = [p.x, p.y, p.z];
				sound('drink');
				g.message('Vida recuperada', 'Se cair, você volta para cá.');
				return;
			case 'banca': {
				const ware = WARES[prop.slot];
				if (g.coins < ware.price) return g.message('Moedas insuficientes');
				g.coins -= ware.price;
				prop.used = true;
				sound('coin');
				ware.action(g);
				return;
			}
			case 'altar': {
				prop.used = true;
				const options = g.rng.shuffle(D.Pacts.filter((pact) => g.dungeon.type.boss || !pact.boss)).slice(0, 2);
				g.choice = {
					title: 'O altar oferece um pacto', note: 'Um custo agora, baús melhores no fim', kind: 'pact',
					options: [...options.map((pact) => ({ name: pact.name, text: `${pact.text}. Prêmio +${pact.reward}%.`, action() { pact.apply(g); g.pacts.push(pact); g.bonus += pact.reward; } })), { name: 'Recusar' }],
				};
				return;
			}
			case 'calice':
				room.given += g.carried;
				g.carried = 0;
				sound('seal');
				return;
			case 'sino':
				ring(g, prop);
				room.idle = 0;
				if (room.song[room.said] === prop.order) {
					room.said++;
				} else {
					room.said = 0;
					room.play = 0;
					for (let k = g.mobs.length; k < 2; k++) g.spawn(g.rng.pick(g.dungeon.type.mobs.swarm), room, { extra: { minion: true } });
				}
				return;
			case 'braseiro':
				prop.lit = 20 * 13;
				sound('fire');
				return;
			case 'bloco': {
				const dx = prop.x + 0.5 - p.x, dz = prop.z + 0.5 - p.z;
				const dir = Math.abs(dx) > Math.abs(dz) ? (dx > 0 ? 0 : 2) : dz > 0 ? 1 : 3;
				const [ix, iz] = D.DIRS[dir];
				if (!g.canStand(prop.x + ix, prop.y, prop.z + iz)) return sound('blocked');
				g.unblock(prop.x, prop.y, prop.z);
				prop.from = [prop.x, prop.z, g.tick];
				prop.x += ix, prop.z += iz;
				g.block(prop.x, prop.y, prop.z, { prop });
				sound('push');
				return;
			}
			case 'alavanca':
				sound('lever');
				prop.flash = 10;
				if (!prop.reset) {
					room.pulled = true;
					prop.used = true;
					return;
				}
				for (const b of propsOf(g, room, 'bloco')) g.unblock(b.x, b.y, b.z), [b.x, b.z] = b.home;
				for (const b of propsOf(g, room, 'bloco')) g.block(b.x, b.y, b.z, { prop: b });
				return;
			case 'passagem': {
				const target = g.props[prop.pair];
				const spot = D.DIRS.map(([dx, dz]) => [target.x + dx, target.y, target.z + dz]).find((c) => g.canStand(...c)) ?? [target.x, target.y, target.z];
				[p.x, p.y, p.z] = [spot[0] + 0.5, spot[1], spot[2] + 0.5];
				p.vx = p.vz = 0;
				sound('portal');
				g.emit('teleport');
				g.mechanic.onPassage?.(g);
				return;
			}
			default:
				sound('lever');
				prop.flash = 10;
				g.mechanic.use?.(g, prop, room);
		}
	};

	D.aliveIn = alive;
	D.propsOf = propsOf;
	D.sendWave = sendWave;
})();
