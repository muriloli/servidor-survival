(function () {
	const D = globalThis.Dungeon;
	const { times, move, smooth } = D.PortalKit;
	const $ = (id) => document.getElementById(id);
	const { sin, cos, hypot, atan2, min, max, PI } = Math;

	const tone = (color, k = 1) => D.hex(color).map((c) => c / 255 * k);
	const blend = (a, b, t) => a.map((v, i) => D.lerp(v, b[i], t));
	const HOURS = {
		noite: { top: [0.02, 0.028, 0.06], fog: [0.075, 0.09, 0.15], sky: [0.4, 0.45, 0.58], cloud: [0.1, 0.115, 0.17], ambient: 0.07, night: 1 },
		dia: { top: [0.36, 0.58, 0.94], fog: [0.7, 0.81, 0.95], sky: [0.92, 0.92, 0.92], cloud: [0.9, 0.93, 0.98], ambient: 0.1, night: 0 },
	};

	class PortalApp {
		constructor() {
			this.renderer = new D.Renderer($('tela'));
			this.hour = 'noite';
			this.wanted = 1;
			this.awake = 1;
			this.time = 0;
			this.keys = new Set();
			this.motes = [];
			$('raridades').innerHTML = D.Rarities.map((r) => `<button data-id="${r.id}" style="--cor:${r.color}">${r.name}</button>`).join('');
			$('raridades').onclick = (e) => e.target.dataset.id && this.show(D.Portals.find((k) => k.rarity === e.target.dataset.id).id);
			$('modelos').onclick = (e) => e.target.dataset.id && this.show(e.target.dataset.id);
			$('hora').onclick = () => { this.hour = this.hour === 'noite' ? 'dia' : 'noite'; this.label(); };
			$('estado').onclick = () => { this.wanted = this.wanted ? 0 : 1; this.label(); };
			$('masmorras').onclick = () => { location.href = `index.html#${this.behind()}`; };
			$('andar').onclick = () => this.enter();
			$('ajuda').innerHTML = '<kbd>W</kbd><kbd>A</kbd><kbd>S</kbd><kbd>D</kbd> andar <kbd>Shift</kbd> correr <kbd>Espaço</kbd> pular <kbd>Esc</kbd> voltar';
			addEventListener('hashchange', () => this.fromAddress());
			this.bind();
			this.fromAddress();
			this.last = performance.now();
			requestAnimationFrame(() => this.frame());
		}

		fromAddress() {
			const id = location.hash.slice(1);
			const known = D.Portals.some((k) => k.id === id) ? id : 'mitica';
			if (known !== this.id) this.show(known);
		}

		/** O que há atrás deste portal: a terra feita para ele ou, até a rara, qualquer masmorra. */
		behind() {
			const { kind } = this.portal, type = D.Types.find((t) => t.portal === kind.id);
			return `${type ? `tipo=${type.id}&` : ''}raridade=${kind.rarity}`;
		}

		label() {
			$('hora').textContent = this.hour === 'noite' ? 'Dia' : 'Noite';
			$('estado').textContent = this.wanted ? 'Adormecer' : 'Despertar';
		}

		async show(id) {
			const turnId = this.turn = (this.turn ?? 0) + 1;
			this.id = id;
			history.replaceState(null, '', `#${id}`);
			const kind = D.Portals.find((k) => k.id === id), rarity = D.Rarities.find((r) => r.id === kind.rarity), twins = D.Portals.filter((k) => k.rarity === kind.rarity);
			$('nome').innerHTML = `${kind.name} <span style="color:${rarity.color}">${rarity.name}</span>`;
			$('frase').textContent = kind.text;
			for (const button of $('raridades').children) button.setAttribute('aria-pressed', button.dataset.id === kind.rarity);
			$('modelos').innerHTML = twins.length > 1 ? twins.map((k) => `<button data-id="${k.id}" aria-pressed="${k === kind}">${k.name}</button>`).join('') : '';
			$('gerando').hidden = false;
			await new Promise((done) => setTimeout(done, 30));
			if (turnId !== this.turn) return;
			this.portal = null;
			const portal = D.buildPortal(id);
			await this.renderer.setWorld(portal.world, portal.parts);
			if (turnId !== this.turn) return;
			this.portal = portal;
			this.base = portal.world.o.map((v) => -v);
			this.color = tone(rarity.color);
			this.motes = [];
			const [yaw, pitch, distance, height] = kind.view;
			this.orbit = { yaw, pitch, distance, height };
			$('gerando').hidden = true;
			this.label();
		}

		// Câmera e controles

		bind() {
			const canvas = $('tela');
			let held = null;
			canvas.addEventListener('pointerdown', (e) => {
				if (this.walker) this.capture();
				held = [e.clientX, e.clientY];
				canvas.setPointerCapture(e.pointerId);
			});
			canvas.addEventListener('pointermove', (e) => {
				if (!held || this.locked) return;
				if (this.walker) {
					this.look(e.clientX - held[0], e.clientY - held[1]);
					held = [e.clientX, e.clientY];
					return;
				}
				this.orbit.yaw -= (e.clientX - held[0]) * 0.005;
				this.orbit.pitch = D.clamp(this.orbit.pitch + (e.clientY - held[1]) * 0.004, -0.06, 1.4);
				held = [e.clientX, e.clientY];
			});
			canvas.addEventListener('pointerup', () => { held = null; });
			canvas.addEventListener('wheel', (e) => {
				if (!this.walker) this.orbit.distance = D.clamp(this.orbit.distance * Math.exp(e.deltaY * 0.001), 14, 190);
			}, { passive: true });
			addEventListener('mousemove', (e) => {
				if (this.locked) this.look(e.movementX, e.movementY);
			});
			addEventListener('keydown', (e) => {
				if (!this.walker) return;
				if (e.code === 'Escape') return this.leave();
				if (/^(Key[WASD]|Arrow\w+|Space)$/.test(e.code)) e.preventDefault();
				this.keys.add(e.code);
			});
			addEventListener('keyup', (e) => this.keys.delete(e.code));
			addEventListener('blur', () => this.keys.clear());
			document.addEventListener('pointerlockchange', () => {
				if (this.locked && !document.pointerLockElement && this.walker && $('cortina').hidden) this.leave();
				this.locked = !!document.pointerLockElement;
			});
		}

		enter() {
			if (!this.portal) return;
			D.Sound.start();
			const { start } = this.portal.kind;
			this.walker = { x: 0, y: this.portal.height(0, start) + 0.01, z: start, vy: 0, yaw: PI, pitch: 0.12, walked: 0 };
			this.lift = this.walker.y;
			this.awake = this.wanted = 0;
			this.played = 0;
			$('vista').hidden = true;
			$('passeio').hidden = false;
			$('ajuda').hidden = false;
			this.capture();
			$('andar').blur();
		}

		/** Se o navegador não deixar prender o mouse, arrastar também gira a vista. */
		capture() {
			$('tela').requestPointerLock?.()?.catch?.(() => {});
		}

		look(dx, dy) {
			if (!this.walker) return;
			this.walker.yaw -= dx * 0.0024;
			this.walker.pitch = D.clamp(this.walker.pitch - dy * 0.0024, -1.5, 1.5);
		}

		leave() {
			this.walker = null;
			this.keys.clear();
			this.wanted = 1;
			D.Sound.hum(0);
			$('escuro').style.opacity = 0;
			$('cortina').hidden = true;
			$('vista').hidden = false;
			$('passeio').hidden = true;
			document.exitPointerLock?.();
			this.label();
		}

		/** Encostou no portal: a tela escurece e ele oferece uma masmorra daquela raridade. */
		cross() {
			this.walker.gone = true;
			D.Sound.play('portal', { pitch: 0.5 });
			$('escuro').style.opacity = 1;
			setTimeout(() => {
				if (!this.walker) return;
				document.exitPointerLock?.();
				const seed = Math.floor(Math.random() * 1e6).toString(36).toUpperCase();
				const type = D.Types.find((t) => t.portal === this.portal.kind.id);
				$('cortina').hidden = false;
				$('janela').innerHTML = `<h2>Você atravessou</h2><p>${this.portal.kind.moves}</p><div class="acoes"><button id="voltar">Ver outro portal</button><button id="seguir" class="forte">${type ? `Entrar: ${type.name}` : `Ver uma masmorra ${D.Rarities.find((r) => r.id === this.portal.kind.rarity).name.toLowerCase()}`}</button></div>`;
				$('voltar').onclick = () => this.leave();
				$('seguir').onclick = () => { location.href = `index.html#${this.behind()}&semente=${seed}`; };
				$('seguir').focus();
			}, 900);
		}

		blocked(x, y, z) {
			const { world } = this.portal, r = 0.3;
			for (const a of [x - r, x + r]) for (const c of [z - r, z + r]) for (const b of [y + 0.02, y + 0.9, y + 1.75]) if (world.solid(Math.floor(a), Math.floor(b), Math.floor(c))) return true;
			return false;
		}

		stepWalker(dt) {
			const w = this.walker, { keys } = this;
			if (w.gone) return;
			const ahead = keys.has('KeyW') + keys.has('ArrowUp') - keys.has('KeyS') - keys.has('ArrowDown'), side = keys.has('KeyD') + keys.has('ArrowRight') - keys.has('KeyA') - keys.has('ArrowLeft');
			const speed = keys.has('ShiftLeft') ? 7.6 : 4.4, size = hypot(ahead, side) || 1;
			const dx = (sin(w.yaw) * ahead - cos(w.yaw) * side) / size * speed * dt, dz = (cos(w.yaw) * ahead + sin(w.yaw) * side) / size * speed * dt;
			const firm = this.blocked(w.x, w.y - 0.05, w.z);
			for (const [mx, mz] of [[dx, 0], [0, dz]]) {
				if (!mx && !mz) continue;
				if (!this.blocked(w.x + mx, w.y, w.z + mz)) w.x += mx, w.z += mz;
				else if (firm && !this.blocked(w.x + mx, Math.floor(w.y + 0.02) + 1.01, w.z + mz)) w.x += mx, w.z += mz, w.y = Math.floor(w.y + 0.02) + 1.01;
			}
			const limit = this.portal.world.nx / 2 - 14;
			w.x = D.clamp(w.x, -limit, limit), w.z = D.clamp(w.z, -limit, limit);
			w.vy = firm && w.vy <= 0 ? (keys.has('Space') ? 8.6 : 0) : w.vy - 26 * dt;
			const next = w.y + w.vy * dt;
			if (this.blocked(w.x, next, w.z)) {
				if (w.vy < 0) w.y = Math.floor(next + 0.02) + 1.01;
				w.vy = 0;
			} else {
				w.y = next;
			}
			if (w.y < -8.4) Object.assign(w, { x: 0, z: this.portal.kind.start, y: this.portal.height(0, this.portal.kind.start) + 0.01, vy: 0, yaw: PI });
			w.walked += hypot(dx, dz);
			const { kind, rifts: [rift] } = this.portal;
			const distance = hypot(w.x, w.z);
			this.wanted = max(this.wanted, smooth(kind.wake, kind.open, distance));
			if (this.awake > 0.95 && Math.abs(w.x) < rift.size[0] / 2 && w.z < rift.at[2] + 0.7) this.cross();
			D.Sound.hum(smooth(kind.wake * 1.3, 4, distance), 1 - kind.storm * 0.35);
		}

		// Quadro

		frame() {
			requestAnimationFrame(() => this.frame());
			const now = performance.now();
			const dt = min(0.05, (now - this.last) / 1000);
			this.last = now;
			if (this.portal && !document.hidden) this.advance(dt);
		}

		advance(dt) {
			const { portal, renderer, base } = this;
			this.time += dt;
			if (this.walker) this.stepWalker(dt);
			const before = this.awake;
			const pace = 0.3 * dt;
			this.awake += D.clamp(this.wanted - this.awake, -pace * 1.6, pace);
			const moving = dt ? Math.abs(this.awake - before) / dt : 0;
			if (this.walker) {
				const { sounds } = portal.kind;
				while (this.played < sounds.length && this.awake > sounds[this.played][0]) D.Sound.play(sounds[this.played][1], { pitch: sounds[this.played++][2], gain: 1.2 });
			}
			const view = this.camera(moving);
			this.light();
			const state = this.state(view);
			const parts = this.pose(state);
			const rifts = portal.rifts.map((r) => ({
				...r, open: smooth(0.35, 1, this.awake), time: this.time, color: this.color,
				matrix: times(r.parent ? this.joints.get(r.parent) : move(...base), move(...r.at)),
			}));
			const { kind } = portal, hour = HOURS[this.hour];
			this.stepMotes(dt, rifts[0]);
			renderer.draw({
				mode: 'first', dt, player: { x: view.x + base[0], y: view.y + base[1] - 1.62, z: view.z + base[2], yaw: view.yaw, pitch: view.pitch }, parts, rifts,
				sky: { uTop: renderer.look.top, uGlow: this.color, uCloud: renderer.look.cloud, uCenter: base, uStorm: kind.storm, uAwake: this.awake, uTime: this.time, uNight: hour.night },
				fill: (solid, glow) => this.fill(solid, glow),
			});
		}

		camera(moving) {
			const { walker } = this;
			const shake = moving * this.portal.kind.storm * 0.12;
			const [jx, jy] = [sin(this.time * 47) * shake, sin(this.time * 61 + 1) * shake];
			if (walker) {
				this.lift += (walker.y - this.lift) * 0.35;
				if (Math.abs(this.lift - walker.y) > 1.4) this.lift = walker.y;
				return { x: walker.x + jx, y: this.lift + 1.62 + jy + Math.abs(sin(walker.walked * 1.7)) * 0.05, z: walker.z, yaw: walker.yaw, pitch: walker.pitch };
			}
			const { yaw, pitch, distance, height } = this.orbit;
			const x = sin(yaw) * cos(pitch) * distance, z = cos(yaw) * cos(pitch) * distance;
			const ground = this.portal.height(x, z) + 1.8;
			const y = max(ground, height * 0.1 + sin(pitch) * distance);
			return { x: x + jx, y: y + jy, z, yaw: atan2(-x, -z), pitch: atan2(height - y, hypot(x, z)) };
		}

		/** Perto do portal o céu fecha, a névoa toma a cor da raridade e a luz dos blocos cresce. */
		light() {
			const { look } = this.renderer, hour = HOURS[this.hour], { kind } = this.portal;
			const dread = this.awake * (0.25 + kind.storm * 0.55);
			const flicker = 0.93 + 0.07 * sin(this.time * 7.3) * sin(this.time * 3.1);
			look.fog = blend(hour.fog, this.color.map((c) => c * 0.14), dread * 0.75);
			look.top = blend(hour.top, [0.012, 0.012, 0.02], dread);
			look.cloud = blend(hour.cloud, [0.06, 0.06, 0.075], dread);
			look.sky = hour.sky.map((c) => c * (1 - dread * 0.35));
			look.ambient = hour.ambient;
			look.fogDistance = 215 - dread * 40;
			look.far = 420;
			look.lamp = this.color;
			look.power = (0.12 + 0.88 * this.awake) * flicker;
		}

		state(view) {
			const target = this.walker ? view : { x: sin(this.time * 0.35) * 14, y: 2, z: 40 };
			return {
				awake: this.awake, time: this.time,
				look: (x, z, limit) => D.clamp(atan2(target.x - x, max(4, target.z - z)), -limit, limit),
				pitch: (x, y, z, limit) => D.clamp(atan2(y - target.y, hypot(target.x - x, target.z - z)), -limit, limit),
			};
		}

		pose(state) {
			const { shown, joints } = D.posePieces(this.portal.parts, this.renderer.pieces, state, move(...this.base));
			this.joints = joints;
			return shown;
		}

		/** Cinza puxada para dentro: mostra de longe onde fica a entrada. */
		stepMotes(dt, rift) {
			const open = smooth(0.4, 1, this.awake), [w, h] = rift.size;
			const center = [rift.matrix[12], rift.matrix[13], rift.matrix[14]];
			const wanted = open * (14 + w * 7);
			while (this.motes.length < wanted) {
				const a = Math.random() * PI * 2, d = w * (0.9 + Math.random() * 1.3);
				this.motes.push({ at: [center[0] + sin(a) * d, center[1] - h / 2 + Math.random() * h * 1.1, center[2] + 3 + Math.abs(cos(a)) * d], life: 0, long: 1.6 + Math.random() * 2, size: 0.05 + Math.random() * 0.07 });
			}
			this.motes = this.motes.filter((m) => {
				m.life += dt;
				const pull = dt * (0.3 + m.life * 1.5);
				m.at = m.at.map((v, i) => v + (center[i] + (i === 2 ? -1 : 0) - v) * pull);
				return m.life < m.long && open > 0.02;
			});
		}

		fill(solid, glow) {
			const { renderer, base, walker, portal } = this;
			for (const m of this.motes) renderer.sprite(glow, 0, ...m.at, m.size, [...this.color.map((c) => c * 0.75 + 0.25), min(1, m.life * 3) * min(1, (m.long - m.life) * 2)]);
			if (walker) return;
			// Um jogador parado na trilha dá a escala.
			const z = portal.kind.start * 0.42, y = portal.height(0, z);
			D.drawModel(solid, '_player', base[0], base[1] + y, base[2] + z, PI, 1, { time: this.time, head: [0, -0.35] }, renderer.light(base[0], base[1] + y + 1, base[2] + z), [1, 1, 1, 1]);
		}
	}

	globalThis.app = new PortalApp();
})();
