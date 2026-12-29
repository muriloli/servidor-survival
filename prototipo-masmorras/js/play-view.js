(function () {
	const D = globalThis.Dungeon;
	const $ = (id) => document.getElementById(id);
	const { escape } = D.text;
	const clock = (seconds) => `${Math.floor(seconds / 60)}:${String(Math.floor(seconds % 60)).padStart(2, '0')}`;
	const KEYS = [['W A S D', 'Andar'], ['Mouse', 'Olhar'], ['Clique', 'Golpear'], ['Segurar o direito', 'Puxar o arco'], ['Espaço', 'Pular'], ['Shift', 'Esquivar'], ['C', 'Agachar'], ['E', 'Usar'], ['F', 'Poção'], ['M', 'Mapa'], ['Esc', 'Pausa']];

	/** Tela da partida: entrada do jogador, avisos, vida, escolhas, mapa e fim. */
	D.PlayView = class {
		constructor(app) {
			this.app = app;
			this.keys = new Set();
			this.once = {};
			this.sensitivity = 0.0024;
			this.bind();
		}

		bind() {
			const canvas = $('tela');
			addEventListener('keydown', (e) => {
				if (!this.game) return;
				if (e.code === 'Tab' || (e.code === 'Space' && !this.window)) e.preventDefault();
				if (this.window) return this.windowKey(e);
				if (e.repeat) return;
				this.keys.add(e.code);
				if (/^Shift/.test(e.code)) this.once.dodge = true;
				if (e.code === 'KeyE') this.once.use = true;
				if (e.code === 'KeyF') this.once.potion = true;
				if (e.code === 'KeyM') this.openMap();
				if (e.code === 'Escape' && !document.pointerLockElement) this.pause();
			});
			addEventListener('keyup', (e) => this.keys.delete(e.code));
			addEventListener('blur', () => this.keys.clear());
			canvas.addEventListener('mousedown', (e) => {
				if (!this.game || this.window || this.bot) return;
				if (!document.pointerLockElement) this.lock();
				this.keys.add(e.button === 2 ? 'direito' : 'esquerdo');
			});
			addEventListener('mouseup', (e) => this.keys.delete(e.button === 2 ? 'direito' : 'esquerdo'));
			addEventListener('mousemove', (e) => {
				if (!this.game || this.window || this.bot || !(document.pointerLockElement || e.buttons)) return;
				this.yaw -= D.clamp(e.movementX, -200, 200) * this.sensitivity;
				this.pitch = D.clamp(this.pitch - D.clamp(e.movementY, -200, 200) * this.sensitivity, -1.5, 1.5);
			});
			document.addEventListener('pointerlockchange', () => {
				if (document.pointerLockElement) this.locked = true;
				else if (this.locked) {
					this.locked = false;
					if (this.game && !this.window && !this.bot) this.pause();
				}
			});
			$('parar').onclick = () => this.app.leave();
		}

		/** Sem travar o mouse ainda dá para jogar: arrastar gira a câmera. */
		lock() {
			try {
				$('tela').requestPointerLock()?.catch?.(() => {});
			} catch { /* o navegador recusou */ }
		}

		unlock() {
			this.locked = false;
			if (document.pointerLockElement) document.exitPointerLock();
		}

		start(game, watch) {
			this.game = game;
			this.bot = watch ? new D.Bot(game, { skill: 1 }) : null;
			this.yaw = game.player.yaw, this.pitch = 0;
			this.swing = 0;
			this.shownRule = false;
			this.queue = [];
			this.messageUntil = 0;
			$('achados').innerHTML = '';
			$('assistindo').hidden = !watch;
			$('mira').hidden = !!watch;
			if (!watch && !this.taught) this.showKeys();
			else if (!watch) this.lock();
		}

		stop() {
			this.close();
			this.unlock();
			this.game = this.bot = null;
			this.keys.clear();
		}

		input() {
			if (this.bot) {
				const input = this.bot.think();
				this.yaw = input.yaw ?? this.game.player.yaw, this.pitch = input.pitch ?? this.game.player.pitch;
				return input;
			}
			const on = (...codes) => codes.some((c) => this.keys.has(c));
			if (on('ArrowLeft')) this.yaw += 0.13;
			if (on('ArrowRight')) this.yaw -= 0.13;
			const input = {
				yaw: this.yaw, pitch: this.pitch, forward: on('KeyW', 'ArrowUp') - on('KeyS', 'ArrowDown'), strafe: on('KeyD') - on('KeyA'),
				jump: on('Space'), sneak: on('KeyC'), sprint: on('KeyW', 'ArrowUp'), attack: on('esquerdo'), shoot: on('direito'), ...this.once,
			};
			this.once = {};
			return input;
		}

		// Eventos da simulação

		events() {
			const { game, app } = this;
			const { renderer, scene } = app;
			const p = game.player;
			for (const e of game.events.splice(0)) {
				const tile = (id) => D.blockQuads(id)[0]?.tile ?? 0;
				switch (e.type) {
					case 'message': this.queue.push(e); break;
					case 'sound': D.Sound.at(e.id, e, p); break;
					case 'swing': this.swing = 1; D.Sound.play('swing'); break;
					case 'mobHurt':
						if (!e.quiet) D.Sound.at('hit', e, p);
						renderer.burst(e.x, e.y, e.z, tile('redstone_block'), e.critical ? 9 : 4, { spread: 0.4, size: 0.05 });
						break;
					case 'blocked': D.Sound.at('blocked', e, p); renderer.burst(e.x, e.y, e.z, tile('iron_block'), 4, { spread: 0.3, size: 0.045 }); break;
					case 'playerHurt': D.Sound.play('hurt'); this.hurt = 1; break;
					case 'heal': D.Sound.at('heal', e, p); break;
					case 'death': D.Sound.at('death', e, p); renderer.burst(e.x, e.y + 0.4 * e.scale, e.z, tile('white_wool'), 14, { spread: 0.8 * e.scale, size: 0.05, gravity: 1 }); break;
					case 'spawn': renderer.burst(e.x, e.y, e.z, tile(game.world.theme.base), 8, { spread: 0.7 }); D.Sound.at('spawn', e, p); break;
					case 'burst': renderer.burst(e.x + 0.5, e.y + 0.4, e.z + 0.5, tile(e.block ?? D.Blocks.id(e.id)), Math.min(30, e.count * 2), { spread: 0.8 }); break;
					case 'impact': renderer.burst(e.x, e.y, e.z, tile(e.kind === 'arrow' ? 'oak_planks' : 'magma_block'), 3, { spread: 0.2, size: 0.05 }); break;
					case 'arc': scene.arcs.push({ from: e.from, to: e.to, color: [0.75, 0.9, 1], until: game.tick + 5 }); break;
					case 'blink': case 'stagger': renderer.burst(e.x, e.y + 1, e.z, tile('purple_wool'), 14, { spread: 1 }); D.Sound.at('warp', e, p); break;
					case 'changed': renderer.rebuildAt(e.x, e.z); break;
					case 'teleport': renderer.burst(p.x, p.y + 1, p.z, tile('purple_wool'), 10, { spread: 1 }); break;
					case 'loot': this.showLoot(e.items); break;
					default:
				}
			}
			if (!this.shownRule && (game.room.wild ? game.tick > 100 : game.room.state === 'active' && D.isFight(game.room))) {
				this.shownRule = true;
				const { mechanic } = game.dungeon.type;
				this.queue.push({ title: mechanic.name, text: mechanic.danger, long: true });
			}
		}

		showLoot(items) {
			for (const item of items) {
				const row = document.createElement('div');
				row.textContent = item.name;
				row.style.color = D.LootTiers.find((t) => t.id === item.tier).color;
				$('achados').append(row);
				setTimeout(() => row.remove(), 5000);
			}
		}

		// Painel da partida

		hud(dt) {
			const { game } = this;
			const p = game.player;
			const now = performance.now();
			if (now > this.messageUntil) {
				const next = this.queue.shift();
				$('aviso').style.opacity = next ? 1 : 0;
				if (next) {
					$('aviso').firstChild.textContent = next.title;
					$('aviso').lastChild.textContent = next.text;
					this.messageUntil = now + (next.long ? 6000 : next.text ? 3400 : 2000);
				}
			}
			this.hurt = Math.max(0, (this.hurt ?? 0) - dt * 2.4);
			$('ferida').style.opacity = this.hurt * 0.7;
			this.swing = Math.max(0, this.swing - dt * 4);

			const rows = Math.round(p.maxHp / 2);
			const hearts = D.hearts();
			const key = `${Math.ceil(p.hp)}/${rows}`;
			if (this.heartKey !== key) {
				this.heartKey = key;
				const full = Math.ceil(p.hp) / 2;
				$('vida').innerHTML = Array.from({ length: rows }, (_, i) => {
					const layer = full >= i + 1 ? hearts.full : full > i ? hearts.half ?? hearts.full : null;
					return `<i style="background-image:${layer ? `url(${layer}),` : ''}url(${hearts.container})"></i>`;
				}).join('');
				$('vida').classList.toggle('fraca', p.hp / p.maxHp < 0.25);
			}
			const bag = [['potion', p.potions], ['gold_nugget', game.coins], ...[...game.keys].map((id) => [D.Keys.find((k) => k.id === id).block]), ...(game.bossKey ? [['ominous_trial_key']] : []), ...(game.seals ? [['respawn_anchor', game.seals]] : []), ...(game.carried ? [['ghast_tear', game.carried]] : [])];
			const bagKey = JSON.stringify(bag);
			if (this.bagKey !== bagKey) {
				this.bagKey = bagKey;
				$('bolsa').innerHTML = bag.map(([icon, count]) => `<span><img src="${D.iconURL(icon)}" alt="">${count ?? ''}</span>`).join('');
			}

			const { hud } = game.room.state === 'active' ? game.room : {};
			$('chefe').hidden = !hud?.boss;
			$('objetivo').hidden = !hud || !!hud.boss;
			if (hud) {
				const box = $(hud.boss ? 'chefe' : 'objetivo');
				box.querySelector('span').textContent = hud.text;
				const bar = box.querySelector('.barra');
				bar.hidden = hud.value === undefined;
				bar.firstChild.style.width = `${D.clamp(hud.value ?? 0, 0, 1) * 100}%`;
				if (hud.boss && bar.children.length !== hud.phases) bar.innerHTML = `<i></i>${Array.from({ length: hud.phases - 1 }, (_, i) => `<b style="left:${(i + 1) / hud.phases * 100}%"></b>`).join('')}`;
			}
			const elite = game.mobs.filter((m) => m.elite && !m.boss && m.traits?.length && D.inFront(p.yaw, m.x - p.x, m.z - p.z) > 0.6 && Math.hypot(m.x - p.x, m.z - p.z) < 16)[0];
			$('elite').hidden = !elite;
			if (elite) $('elite').textContent = elite.traits.map((t) => { const trait = D.EliteTraits.find((e) => e.id === (t.id ?? t)) ?? t; return `${trait.name}: ${trait.text}`; }).join('. ');

			$('usar').hidden = !game.target || !!this.bot;
			if (game.target) $('usar').lastElementChild.textContent = game.target.text;

			const meter = game.mechanic.meter?.(game, game.room);
			const show = meter && (game.room.state === 'active' || meter.always || meter.angle !== undefined || meter.low && meter.value < 1);
			$('medidor').hidden = !show;
			if (show) {
				const [label, bar, extra] = $('medidor').children;
				label.textContent = meter.count === undefined ? meter.label : `${meter.label}: ${meter.count}`;
				bar.hidden = meter.value === undefined;
				bar.firstChild.style.width = `${D.clamp(meter.value ?? 0, 0, 1) * 100}%`;
				$('medidor').classList.toggle('perigo', !!meter.danger && meter.value > 0.6 || !!meter.low && meter.value < 0.35);
				extra.hidden = meter.angle === undefined;
				if (meter.angle !== undefined) {
					extra.textContent = '↑';
					extra.style.transform = `rotate(${p.yaw - meter.angle}rad)`;
				}
			}

			if (game.choice && !this.window) this.openChoice(game.choice);
			if (game.over && !this.window) this.finish();
		}

		// Janelas

		open(html, options = {}) {
			this.window = options;
			this.keys.clear();
			$('janela').className = options.narrow ? 'estreita' : '';
			$('janela').innerHTML = html;
			$('cortina').hidden = false;
			this.unlock();
			($('janela').querySelector('.forte') ?? $('janela').querySelector('button'))?.focus({ preventScroll: true });
		}

		close(relock = false) {
			this.window = null;
			$('cortina').hidden = true;
			if (relock && !this.bot) this.lock();
		}

		windowKey(e) {
			const { window } = this;
			if (window.pick && /^(Digit|Numpad)[1-9]$/.test(e.code)) window.pick(+e.code.at(-1) - 1);
			else if ((e.code === 'Escape' || e.code === window.key) && window.escape) window.escape();
		}

		keyTable() {
			return `<dl>${KEYS.map(([key, text]) => `<dt><kbd>${key}</kbd></dt><dd>${text}</dd>`).join('')}</dl>`;
		}

		showKeys() {
			this.taught = true;
			const { type } = this.game.dungeon;
			this.open(`<h2>${escape(type.name)}</h2>${this.keyTable()}<div class="acoes"><button class="forte">Entrar</button></div>`, { narrow: true });
			$('janela').querySelector('button').onclick = () => this.close(true);
		}

		pause() {
			if (this.window || !this.game) return;
			this.open(`<h2>Pausa</h2><div class="coluna"><button class="forte" data-do="go">Continuar</button><button data-do="map">Mapa</button><button data-do="keys">Controles</button><button data-do="sound" aria-pressed="${D.Sound.on}">Som</button><button data-do="again">Recomeçar</button><button data-do="leave">Voltar para a planta</button></div>`, { narrow: true, escape: () => this.close(true) });
			$('janela').onclick = (e) => {
				const action = e.target.dataset.do;
				if (!action) return;
				if (action === 'go') this.close(true);
				if (action === 'map') this.close(), this.openMap();
				if (action === 'keys') this.close(), this.showKeys();
				if (action === 'sound') D.Sound.on = !D.Sound.on, e.target.setAttribute('aria-pressed', D.Sound.on);
				if (action === 'again') this.app.play(false);
				if (action === 'leave') this.app.leave();
			};
		}

		openChoice(choice) {
			const { game } = this;
			const pick = (index) => {
				if (index >= choice.options.length) return;
				this.close(true);
				D.choose(game, index);
			};
			if (this.bot) {
				this.botChoice ??= performance.now() + 1500;
				if (performance.now() < this.botChoice) return;
				this.botChoice = null;
				D.choose(game, choice.kind === 'blessing' ? 0 : choice.kind === 'end' ? 0 : choice.options.length - 1);
				return;
			}
			D.Sound.play('open');
			this.open(`<h2>${escape(choice.title)}</h2><p>${escape(choice.note ?? '')}</p><div class="escolhas">${choice.options.map((o, i) => `<button data-i="${i}">${o.icon ? `<img class="icone" src="${D.iconURL(o.icon)}" alt="">` : ''}<b>${escape(o.name)}</b>${o.text ? `<span>${escape(o.text)}</span>` : ''}</button>`).join('')}</div>`, { pick });
			$('janela').onclick = (e) => {
				const button = e.target.closest('button');
				if (button) pick(+button.dataset.i);
			};
		}

		finish() {
			const { game, app } = this;
			const { over } = game;
			if (over.deeper) return app.descend();
			D.Sound.play(over.won ? 'win' : 'lose');
			const medal = over.medal ? `<dt>Medalha</dt><dd style="color:${over.medal.color}">${over.medal.name}</dd>` : '';
			const loot = over.loot.length ? `<dt>Itens</dt><dd><ul>${over.loot.map((l) => `<li style="color:${D.LootTiers.find((t) => t.id === l.tier).color}">${escape(l.name)}</li>`).join('')}</ul></dd>` : '';
			this.open(`<h2>${over.won ? 'Masmorra vencida' : over.floor > 1 && game.player.hp <= 0 ? 'Você caiu no andar extra' : 'Você saiu da masmorra'}</h2>
				<dl>${medal}<dt>Tempo</dt><dd>${clock(over.time)} de ${clock(game.limit)}</dd><dt>Mobs</dt><dd>${over.kills}</dd><dt>Quedas</dt><dd>${over.deaths}</dd><dt>Moedas</dt><dd>${over.coins}</dd>${over.floor > 1 ? `<dt>Andar</dt><dd>${over.floor}</dd>` : ''}${loot}</dl>
				<div class="acoes"><button data-do="leave">Voltar para a planta</button><button class="forte" data-do="again">Jogar de novo</button></div>`, { narrow: true });
			$('janela').onclick = (e) => {
				if (e.target.dataset.do === 'leave') app.leave();
				if (e.target.dataset.do === 'again') app.play(!!this.bot);
			};
		}

		/** Terra aberta no mapa: o chão da área e as estradas. */
		drawLand(c, k, world, area) {
			const { edge, road, owner } = world.ground;
			for (let z = area.z - area.rz; z <= area.z + area.rz; z++) for (let x = area.x - area.rx; x <= area.x + area.rx; x++) {
				const i = x + z * world.nx;
				if (edge[i] > 0 || owner[i] !== area.zone) continue;
				c.fillStyle = road[i] < 1.8 ? '#5c636d' : '#2a2e35';
				c.fillRect(x * k, z * k, k + 0.5, k + 0.5);
			}
		}

		/** Mapa só do que já foi visto, no andar em que o jogador está. */
		openMap() {
			const { game } = this;
			const escape = () => this.close(true);
			this.open('<h2>Mapa</h2><canvas id="mapa"></canvas><div class="acoes"><button class="forte">Fechar</button></div>', { escape, key: 'KeyM' });
			$('janela').onclick = null;
			$('janela').querySelector('button').onclick = escape;
			const canvas = $('mapa');
			const p = game.player;
			const seen = game.rooms.filter((r) => game.explored.has(r.id));
			const next = new Set(game.links.filter((l) => l.seen && !(l.secret && !l.open)).flatMap((l) => [l.a, l.b]));
			const rooms = game.rooms.filter((r) => next.has(r.id) || seen.includes(r));
			const { wild } = game.world;
			const near = (y) => wild || Math.abs(y - p.y) < 7;
			const x0 = Math.min(...rooms.map((r) => r.x - r.rx)) - 3, x1 = Math.max(...rooms.map((r) => r.x + r.rx)) + 4;
			const z0 = Math.min(...rooms.map((r) => r.z - r.rz)) - 3, z1 = Math.max(...rooms.map((r) => r.z + r.rz)) + 4;
			const width = canvas.clientWidth, height = Math.min(innerHeight * 0.55, 460);
			const k = Math.max(1, Math.min(width / (x1 - x0), height / (z1 - z0), 8));
			const ratio = Math.min(devicePixelRatio || 1, 2);
			canvas.width = width * ratio, canvas.height = Math.min(height, (z1 - z0) * k) * ratio;
			canvas.style.height = `${canvas.height / ratio}px`;
			const c = canvas.getContext('2d');
			c.scale(ratio, ratio);
			c.imageSmoothingEnabled = false;
			c.translate((width - (x1 - x0) * k) / 2 - x0 * k, -z0 * k);
			for (const link of game.links) {
				if (!link.seen || !link.path || (link.secret && !link.open)) continue;
				for (const [x, y, z] of link.path) {
					c.fillStyle = near(y) ? '#5c636d' : '#2a2e35';
					c.fillRect((x - 1) * k, (z - 1) * k, 3 * k + 0.5, 3 * k + 0.5);
				}
			}
			for (const room of [...rooms].sort((a, b) => !!b.wild - !!a.wild || near(a.y) - near(b.y))) {
				const known = seen.includes(room);
				c.fillStyle = !near(room.y) ? '#2a2e35' : room === game.room ? '#d8d2c0' : known ? '#8b9099' : '#3c424b';
				if (room.wild) {
					if (known) this.drawLand(c, k, game.world, room);
					continue;
				}
				for (let dz = -room.rz; dz <= room.rz; dz++) for (let dx = -room.rx; dx <= room.rx; dx++) if (D.insideRoom(room, dx, dz)) c.fillRect((room.x + dx) * k, (room.z + dz) * k, k + 0.5, k + 0.5);
			}
			for (const room of rooms) {
				if (!near(room.y)) continue;
				const icon = D.RoomKinds[room.kind].last ? D.KindIcons[room.kind] : ['fonte', 'mercador', 'altar', 'entrada', 'selo'].includes(room.kind) && seen.includes(room) ? D.KindIcons[room.kind] : room.state !== 'done' && room.reward && D.REWARD_ICONS[room.reward];
				if (!icon) continue;
				const image = new Image();
				image.onload = () => c.drawImage(image, (room.x + 0.5) * k - 10, (room.z + 0.5) * k - 10, 20, 20);
				image.src = D.iconURL(icon);
			}
			c.save();
			c.translate(p.x * k, p.z * k);
			c.rotate(-p.yaw);
			c.fillStyle = '#e0503f';
			c.beginPath();
			c.moveTo(0, 9), c.lineTo(6, -6), c.lineTo(-6, -6);
			c.fill();
			c.restore();
		}
	};
})();
