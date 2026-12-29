(function () {
	const D = globalThis.Dungeon;
	const { Volume, slab, move, smooth } = D.PortalKit;
	const $ = (id) => document.getElementById(id);
	const { sin, cos, hypot, atan2, min, PI } = Math;

	const STAND = 17, TICKS = 20;
	const HOURS = {
		dia: { top: [0.36, 0.58, 0.94], fog: [0.7, 0.81, 0.95], sky: [0.92, 0.92, 0.92], cloud: [0.9, 0.93, 0.98], ambient: 0.1, power: 0.6, night: 0 },
		noite: { top: [0.02, 0.028, 0.06], fog: [0.075, 0.09, 0.15], sky: [0.4, 0.45, 0.58], cloud: [0.1, 0.115, 0.17], ambient: 0.07, power: 1, night: 1 },
	};

	/** Cada cena repete em `long` segundos e devolve posição e estado, com os mesmos números do portal e da masmorra. */
	const SCENES = [
		{ id: 'dormindo', name: 'Dormindo', text: 'Como ele espera em cima do portão, antes de alguém chegar perto.', long: 1, at: () => ({ awake: 0 }) },
		{ id: 'despertando', name: 'Despertando', text: 'As asas se abrem, a cabeça desce e os olhos acendem.', long: 7.5, at: (t) => ({ awake: D.clamp((t - 1) * 0.3, 0, 1) }) },
		{ id: 'vigiando', name: 'Vigiando', text: 'Acordado, ele acompanha você com a cabeça. Gire a câmera para ver.', long: 1, at: () => ({ awake: 1 }) },
		{ id: 'voando', name: 'Voando', text: 'O voo em círculos sobre a Cidade em Cinzas, visto de perto.', long: 1, at: (t, time) => ({ awake: 1, fly: true, fire: 0, y: 34 + sin(time * 0.6) * 4 }) },
		{
			id: 'rasante', name: 'Rasante', text: 'O ataque da masmorra: o chão avisa, ele passa e a faixa queima.', long: 6.6, distance: 150,
			at(t) {
				const tick = t * TICKS, along = -150 + tick * 3.4;
				return { awake: 1, fly: true, y: 24 + 34 * smooth(16, 0, tick) + 40 * smooth(76, 112, tick), z: along, fire: smooth(-60, -30, along) - smooth(30, 60, along), burn: tick < 120 ? tick : null };
			},
		},
	];
	const ANGLES = [['Frente', 0, 0.1], ['Lado', PI / 2, 0.1], ['Costas', PI, 0.15], ['Cima', 0, 1.5], ['Baixo', 0, -1.35]];

	class DragonApp {
		constructor() {
			this.renderer = new D.Renderer($('tela'));
			this.hour = 'dia';
			this.time = this.clock = 0;
			this.orbit = { yaw: 0.6, pitch: 0.22, distance: 110 };
			$('cenas').innerHTML = SCENES.map((s) => `<button data-id="${s.id}">${s.name}</button>`).join('');
			$('cenas').onclick = (e) => e.target.dataset.id && this.play(e.target.dataset.id);
			$('angulos').innerHTML = ANGLES.map(([name], k) => `<button data-k="${k}">${name}</button>`).join('');
			$('angulos').onclick = (e) => {
				if (!e.target.dataset.k) return;
				const [, yaw, pitch] = ANGLES[e.target.dataset.k];
				this.goal = { yaw: yaw + Math.round((this.orbit.yaw - yaw) / (PI * 2)) * PI * 2, pitch };
				this.toggle('girar', false);
			};
			for (const id of ['pausa', 'lento', 'girar']) $(id).onclick = () => this.toggle(id, !this[id]);
			$('hora').onclick = () => {
				this.hour = this.hour === 'dia' ? 'noite' : 'dia';
				$('hora').textContent = this.hour === 'dia' ? 'Noite' : 'Dia';
			};
			this.bind();
			this.load();
		}

		toggle(id, on) {
			this[id] = on;
			if (id === 'girar' && on) this.goal = null;
			$(id).setAttribute('aria-pressed', on);
			if (id === 'pausa') $(id).textContent = on ? 'Continuar' : 'Pausar';
		}

		async load() {
			await new Promise((done) => setTimeout(done, 30));
			const { parts } = D.buildGiant('dragao');
			const ground = new Volume(-72, -2, -72, 72, 0, 72);
			ground.fill(slab(-72, -2, -72, 72, 0, 72), (x, y, z) => (Math.abs(x + 0.5) < 9 ? (D.noise(x / 4, 1, z / 4, 7) > 0.6 ? 'cracked_stone_bricks' : 'stone_bricks') : 'gravel'));
			D.bakeLight(ground);
			this.parts = parts;
			this.ground = ground;
			const empty = new Volume(0, 0, 0, 1, 1, 1);
			D.bakeLight(empty);
			await this.renderer.setWorld(empty, [...parts, ground]);
			$('gerando').hidden = true;
			this.play(location.hash.slice(1));
			this.last = performance.now();
			requestAnimationFrame(() => this.frame());
		}

		play(id) {
			this.scene = SCENES.find((s) => s.id === id) ?? SCENES[2];
			this.clock = 0;
			this.orbit.distance = this.scene.distance ?? min(this.orbit.distance, 110);
			this.toggle('pausa', false);
			history.replaceState(null, '', `#${this.scene.id}`);
			$('frase').textContent = this.scene.text;
			for (const button of $('cenas').children) button.setAttribute('aria-pressed', button.dataset.id === this.scene.id);
		}

		bind() {
			const canvas = $('tela');
			let held = null;
			canvas.addEventListener('pointerdown', (e) => {
				held = [e.clientX, e.clientY];
				this.goal = null;
				this.toggle('girar', false);
				canvas.setPointerCapture(e.pointerId);
			});
			canvas.addEventListener('pointermove', (e) => {
				if (!held) return;
				this.orbit.yaw -= (e.clientX - held[0]) * 0.006;
				this.orbit.pitch = D.clamp(this.orbit.pitch + (e.clientY - held[1]) * 0.005, -1.5, 1.5);
				held = [e.clientX, e.clientY];
			});
			for (const end of ['pointerup', 'pointercancel']) canvas.addEventListener(end, () => { held = null; });
			canvas.addEventListener('wheel', (e) => {
				this.orbit.distance = D.clamp(this.orbit.distance * Math.exp(e.deltaY * 0.001), 18, 240);
			}, { passive: true });
		}

		frame() {
			requestAnimationFrame(() => this.frame());
			const now = performance.now(), dt = min(0.05, (now - this.last) / 1000);
			this.last = now;
			if (!document.hidden) this.advance(dt);
		}

		advance(dt) {
			const { renderer, orbit, scene, goal } = this, { look } = renderer, hour = HOURS[this.hour];
			const step = this.pausa ? 0 : dt * (this.lento ? 0.25 : 1);
			this.time += step;
			this.clock = (this.clock + step) % scene.long;
			if (this.girar) orbit.yaw += dt * 0.5;
			if (goal) for (const key of ['yaw', 'pitch']) orbit[key] += (goal[key] - orbit[key]) * min(1, dt * 7);

			const now = { y: STAND, z: 0, ...scene.at(this.clock, this.time) };
			const center = [0, now.y + 2, D.clamp(now.z, -70, 70)];
			const eye = [center[0] + sin(orbit.yaw) * cos(orbit.pitch) * orbit.distance, center[1] + sin(orbit.pitch) * orbit.distance, center[2] + cos(orbit.yaw) * cos(orbit.pitch) * orbit.distance];
			Object.assign(look, { fog: hour.fog, top: hour.top, cloud: hour.cloud, sky: hour.sky, ambient: hour.ambient, power: hour.power, fogDistance: 420, far: 640, lamp: [1, 0.62, 0.3] });

			const base = move(0, now.y, now.z), all = renderer.pieces, count = this.parts.length;
			const { shown } = D.posePieces(this.parts, all, {
				...now, time: this.time,
				look: (x, z, limit) => D.clamp(atan2(eye[0] - x, eye[2] - now.z - z), -limit, limit),
				pitch: () => 0,
			}, base);
			// Por baixo do chão a vista fica livre.
			const above = eye[1] > 0.5;
			if (above) shown.push({ chunks: all[count], matrix: move(...this.ground.o) });
			const { burn } = now;
			renderer.draw({
				mode: 'first', dt: step, parts: shown,
				player: { x: eye[0], y: eye[1] - 1.62, z: eye[2], yaw: atan2(center[0] - eye[0], center[2] - eye[2]), pitch: atan2(center[1] - eye[1], hypot(center[0] - eye[0], center[2] - eye[2])) },
				sky: { uTop: look.top, uGlow: [0.9, 0.55, 0.2], uCloud: look.cloud, uCenter: center, uStorm: 0, uAwake: 0, uTime: this.time, uNight: hour.night },
				zones: above && burn != null ? [{ shape: 'line', x: 0, y: 0, z: -34, angle: 0, length: 68, width: 7, warn: 50 - burn, total: 50, color: 'fire' }] : [],
				// Uma pessoa no chão dá a escala.
				fill: (solid) => above && D.drawModel(solid, '_player', 13, 0, 26, PI, 1, { time: this.time, head: [0, -0.35] }, [0, 1], [1, 1, 1, 1]),
			});
		}
	}

	globalThis.app = new DragonApp();
})();
