(function () {
	const D = globalThis.Dungeon;
	const B = D.Blocks;
	const { hypot, abs, min, max } = Math;

	const EMBERS = new Set(['magma_block', 'crying_obsidian']);

	/** Pedaço de mundo com coordenadas próprias: (0, 0, 0) é o chão em frente ao portal e +z aponta para o jogador. */
	class Volume {
		constructor(x0, y0, z0, x1, y1, z1) {
			this.o = [x0 - 1, y0 - 1, z0 - 1];
			this.nx = x1 - x0 + 3, this.ny = y1 - y0 + 3, this.nz = z1 - z0 + 3;
			this.layer = this.nx * this.nz;
			this.block = new Uint16Array(this.layer * this.ny).fill(B.AIR);
			this.meta = new Uint8Array(this.block.length);
			this.sky = 'open';
			this.theme = { fog: '#000000' };
			this.lamps = [];
			this.embers = EMBERS;
		}

		has(x, y, z) {
			return x >= 0 && y >= 0 && z >= 0 && x < this.nx && y < this.ny && z < this.nz;
		}

		at(x, y, z) {
			return x + z * this.nx + y * this.layer;
		}

		index(x, y, z) {
			const [ox, oy, oz] = this.o;
			return this.has(x - ox, y - oy, z - oz) ? this.at(x - ox, y - oy, z - oz) : -1;
		}

		put(x, y, z, id, meta = 0) {
			const i = this.index(x, y, z);
			if (i < 0) return;
			this.block[i] = B.get(id);
			this.meta[i] = meta;
		}

		get(x, y, z) {
			const i = this.index(x, y, z);
			return i < 0 ? 'air' : B.id(this.block[i]);
		}

		solid(x, y, z) {
			const i = this.index(x, y, z);
			return i >= 0 && B.solid(this.block[i]);
		}

		/** Preenche o que está dentro da forma. O material recebe a posição e devolve o bloco, ou nada para pular. */
		fill(shape, material) {
			const [x0, y0, z0, x1, y1, z1] = shape.box.map((v, i) => (i < 3 ? Math.floor(v) : Math.ceil(v)));
			const [ox, oy, oz] = this.o;
			for (let y = max(y0, oy + 1); y <= min(y1, oy + this.ny - 2); y++) for (let z = max(z0, oz + 1); z <= min(z1, oz + this.nz - 2); z++) for (let x = max(x0, ox + 1); x <= min(x1, ox + this.nx - 2); x++) {
				const depth = shape.d(x + 0.5, y + 0.5, z + 0.5);
				if (depth > 0) continue;
				const id = typeof material === 'string' ? material : material(x, y, z, depth);
				if (id) this.put(x, y, z, id);
			}
		}

		clear(shape) {
			this.fill(shape, 'air');
		}

		/** Luz sem bloco, para o clarão que sai do portal. */
		lamp(x, y, z, level = 15) {
			const i = this.index(x, y, z);
			if (i >= 0 && !B.opaque(this.block[i])) this.lamps.push([i, level]);
		}
	}

	// Formas: cada uma tem uma caixa e a distância até a superfície, negativa por dentro.

	const ball = (x, y, z, rx, ry = rx, rz = rx) => {
		const r = min(rx, ry, rz);
		return { box: [x - rx, y - ry, z - rz, x + rx, y + ry, z + rz], d: (a, b, c) => (hypot((a - x) / rx, (b - y) / ry, (c - z) / rz) - 1) * r };
	};

	const limb = ([ax, ay, az], [bx, by, bz], ra, rb = ra) => {
		const dx = bx - ax, dy = by - ay, dz = bz - az, long = dx * dx + dy * dy + dz * dz || 1;
		const r = max(ra, rb);
		return {
			box: [min(ax, bx) - r, min(ay, by) - r, min(az, bz) - r, max(ax, bx) + r, max(ay, by) + r, max(az, bz) + r],
			d(x, y, z) {
				const t = D.clamp(((x - ax) * dx + (y - ay) * dy + (z - az) * dz) / long, 0, 1);
				return hypot(x - ax - dx * t, y - ay - dy * t, z - az - dz * t) - ra - (rb - ra) * t;
			},
		};
	};

	const slab = (x0, y0, z0, x1, y1, z1) => {
		const cx = (x0 + x1) / 2, cy = (y0 + y1) / 2, cz = (z0 + z1) / 2, hx = (x1 - x0) / 2, hy = (y1 - y0) / 2, hz = (z1 - z0) / 2;
		return { box: [x0, y0, z0, x1, y1, z1], d: (x, y, z) => max(abs(x - cx) - hx, abs(y - cy) - hy, abs(z - cz) - hz) };
	};

	const custom = (box, d) => ({ box, d });
	const around = (shapes, grow = 0) => [0, 1, 2, 3, 4, 5].map((i) => (i < 3 ? min(...shapes.map((s) => s.box[i])) - grow : max(...shapes.map((s) => s.box[i])) + grow));
	const union = (...shapes) => ({ box: around(shapes), d: (x, y, z) => { let best = Infinity; for (const s of shapes) best = min(best, s.d(x, y, z)); return best; } });

	/** União que arredonda a junta, como carne sobre osso. */
	const melt = (k, ...shapes) => ({
		box: around(shapes, k / 4),
		d(x, y, z) {
			let a = shapes[0].d(x, y, z);
			for (let i = 1; i < shapes.length; i++) {
				const b = shapes[i].d(x, y, z), h = max(k - abs(a - b), 0) / k;
				a = min(a, b) - h * h * k / 4;
			}
			return a;
		},
	});
	const cut = (shape, ...holes) => ({ box: shape.box, d: (x, y, z) => { let v = shape.d(x, y, z); for (const h of holes) v = max(v, -h.d(x, y, z)); return v; } });
	const mirror = (shape) => {
		const far = max(abs(shape.box[0]), abs(shape.box[3]));
		return { box: [-far, ...shape.box.slice(1, 3), far, ...shape.box.slice(4)], d: (x, y, z) => shape.d(abs(x), y, z) };
	};

	/** Tubo que passa por vários pontos, com a grossura variando entre os raios dados. */
	const tube = (points, radii, steps = 7) => {
		const at = (list, i) => list[D.clamp(i, 0, list.length - 1)];
		const samples = [];
		for (let i = 0; i < points.length - 1; i++) for (let k = 0; k < steps; k++) samples.push([i, k / steps]);
		samples.push([points.length - 2, 1]);
		const dots = samples.map(([i, t]) => {
			const [a, b, c, d] = [at(points, i - 1), at(points, i), at(points, i + 1), at(points, i + 2)];
			return [0, 1, 2].map((n) => 0.5 * (2 * b[n] + (c[n] - a[n]) * t + (2 * a[n] - 5 * b[n] + 4 * c[n] - d[n]) * t * t + (3 * b[n] - a[n] - 3 * c[n] + d[n]) * t ** 3));
		});
		const size = (k) => {
			const s = k / (dots.length - 1) * (radii.length - 1), i = min(Math.floor(s), radii.length - 2);
			return D.lerp(radii[i], radii[i + 1], s - i);
		};
		return Object.assign(union(...dots.slice(1).map((dot, k) => limb(dots[k], dot, size(k), size(k + 1)))), { dots });
	};

	/** Do tom escuro ao claro conforme a altura, com manchas, para a pedra não parecer lisa. */
	const grade = (tones, low, high, { seed = 1, patch = 6, weight = 0.55 } = {}) => (x, y, z) => {
		const rise = D.clamp((y - low) / (high - low), 0, 1);
		const stain = D.noise(x / patch, y / patch, z / patch, seed);
		const t = rise * (1 - weight) + stain * weight + (D.cellNoise(x, y, z, seed) - 0.5) * 0.22;
		return tones[D.clamp(Math.floor(t * tones.length), 0, tones.length - 1)];
	};

	/** Rachaduras: linhas finas onde o ruído cruza o meio. */
	const cracked = (material, crack, { seed = 5, scale = 9, width = 0.02 } = {}) => (x, y, z, depth) => (abs(D.noise(x / scale, y / scale, z / scale, seed) - 0.5) < width ? crack : material(x, y, z, depth));

	const smooth = (a, b, v) => {
		const t = D.clamp((v - a) / (b - a), 0, 1);
		return t * t * (3 - 2 * t);
	};

	/** Terreno em volta: campo normal longe, terra morta perto. `relief` soma buracos e morros. */
	function ground(v, { blight, dead, relief = () => 0, path = 2.5, floor = 'stone', frost = false, lava = null, seed = 11 }) {
		const [ox, oy, oz] = v.o;
		const heights = new Map();
		const heightAt = (x, z) => {
			const distance = hypot(x, z);
			const hills = (D.noise(x / 26, 0, z / 26, seed) - 0.45) * 9 * smooth(blight * 0.9, blight * 2.2, distance) * smooth(3, 14, abs(x) + (z < 0 ? 20 : 0));
			return Math.round(hills + relief(x + 0.5, z + 0.5));
		};
		for (let z = oz + 1; z < oz + v.nz - 1; z++) for (let x = ox + 1; x < ox + v.nx - 1; x++) {
			const top = heightAt(x, z);
			heights.set(x * 4096 + z, top);
			const patch = D.noise(x / 7, 3, z / 7, seed + 1), grain = D.cellNoise(x, 0, z, seed + 2);
			const reach = hypot(x, z) / blight + (patch - 0.5) * 0.7;
			const trail = z > 0 && abs(x + 0.5 + (D.noise(z / 9, 0, 0, seed + 3) - 0.5) * 5 * smooth(8, 30, z)) < path + (grain - 0.5) * 1.6;
			for (let y = oy + 1; y < top; y++) {
				const deep = top - 1 - y;
				let id = deep > 3 ? floor : deep ? (reach < 0.9 ? 'coarse_dirt' : 'dirt') : 'grass_block';
				if (!deep) {
					if (reach < 0.75) id = dead[Math.floor(D.clamp((patch - 0.5) * 1.5 + 0.42 + grain * 0.16, 0, 0.999) * dead.length)];
					else if (reach < 1.05) id = frost ? 'snow_block' : grain < 0.5 ? 'coarse_dirt' : 'podzol';
					else if (trail) id = grain < 0.6 ? 'dirt_path' : 'coarse_dirt';
				}
				v.put(x, y, z, id);
			}
			if (lava !== null) for (let y = top; y <= lava; y++) v.put(x, y, z, 'lava');
			if (frost && reach >= 1.05 && patch + grain * 0.12 < 1.85 - reach) v.put(x, top, z, 'snow');
			else if (reach > 1.15 && !trail && top > -3 && grain < 0.16) v.put(x, top, z, grain < 0.012 ? 'dandelion' : 'short_grass');
		}
		return (x, z) => heights.get(Math.floor(x) * 4096 + Math.floor(z)) ?? 0;
	}

	/** Árvores vivas longe e secas perto: servem também de régua para o tamanho do portal. */
	function trees(v, heightAt, blight, rng, view, amount = 46) {
		const reach = min(v.nx, v.nz) / 2 - 6;
		for (let k = 0; k < amount; k++) {
			const angle = rng.range(0, Math.PI * 2), distance = rng.range(blight * 0.8, reach);
			const x = Math.round(Math.sin(angle) * distance), z = Math.round(Math.cos(angle) * distance);
			if (z > 0 && (abs(x) < 9 || abs(Math.atan2(x, z) - view) < 0.42)) continue;
			const y = heightAt(x, z), tall = rng.int(5, 8);
			if (y < -2) continue;
			if (distance < blight * 1.15) {
				for (let h = 0; h < tall; h++) v.put(x, y + h, z, 'dark_oak_log');
				const side = rng.pick(D.DIRS);
				for (let h = 1; h < 4; h++) v.put(x + side[0] * h, y + tall - 3 + (h >> 1), z + side[1] * h, 'dark_oak_wood');
				continue;
			}
			v.fill(ball(x + 0.5, y + tall, z + 0.5, 3.1, 2.6, 3.1), (a, b, c) => (D.cellNoise(a, b, c, 9) < 0.93 && v.get(a, b, c) === 'air' ? 'oak_leaves' : null));
			for (let h = 0; h < tall; h++) v.put(x, y + h, z, 'oak_log');
		}
	}

	/** Pinheiro em saias, cada uma com neve em cima. */
	function pine(v, x, y, z, tall) {
		const wide = tall * 0.3;
		for (let h = 2; h <= tall; h++) {
			const step = (tall - h) % 3, r = wide * (1 - (h - 2) / (tall - 1)) + (step === 2 ? 0.9 : step === 1 ? 0.2 : -0.5);
			for (let c = -Math.ceil(r); c <= r; c++) for (let a = -Math.ceil(r); a <= r; a++) {
				if (hypot(a, c) > r + 0.3 || v.get(x + a, y + h, z + c) !== 'air') continue;
				v.put(x + a, y + h, z + c, 'spruce_leaves');
				if (step === 2 && hypot(a, c) > r - 1.4) v.put(x + a, y + h + 1, z + c, 'snow');
			}
		}
		for (let h = 0; h < tall; h++) v.put(x, y + h, z, 'spruce_log');
		v.put(x, y + tall + 1, z, 'snow_block');
	}

	// Matrizes 4x4 por coluna, como o WebGL espera.

	const times = (a, b) => {
		const o = new Float32Array(16);
		for (let c = 0; c < 4; c++) for (let r = 0; r < 4; r++) o[c * 4 + r] = a[r] * b[c * 4] + a[4 + r] * b[c * 4 + 1] + a[8 + r] * b[c * 4 + 2] + a[12 + r] * b[c * 4 + 3];
		return o;
	};
	const move = (x, y, z) => new Float32Array([1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, x, y, z, 1]);
	const turn = (rx = 0, ry = 0, rz = 0) => {
		const [cx, nx, cy, ny, cz, nz] = [Math.cos(rx), Math.sin(rx), Math.cos(ry), Math.sin(ry), Math.cos(rz), Math.sin(rz)];
		return times(times(new Float32Array([cy, 0, -ny, 0, 0, 1, 0, 0, ny, 0, cy, 0, 0, 0, 0, 1]), new Float32Array([1, 0, 0, 0, 0, cx, nx, 0, 0, -nx, cx, 0, 0, 0, 0, 1])), new Float32Array([cz, nz, 0, 0, -nz, cz, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1]));
	};

	/**
	 * Movimento de uma peça escrito como soma de parcelas `[canal, quanto, ...fatores]`, para o mod ler o mesmo movimento.
	 * Canais: 0 a 2 giram em x, y e z, 3 a 5 deslocam e 6 aumenta.
	 */
	const FACTORS = {
		ease: (s, a, b) => smooth(a, b, s.awake),
		wave: (s, speed, shift) => Math.sin(s.time * speed + shift),
		look: (s, x, z, limit) => s.look(x, z, limit),
		pitch: (s, x, y, z, limit) => s.pitch(x, y, z, limit),
		awake: (s) => s.awake,
		loose: (s) => (s.hunt ? 1 : 1 - smooth(0.75, 1, s.awake) * 0.85),
		blink: (s) => (s.awake > 0.9 && s.time % 9 < 0.22 ? 0.35 : 1),
		mouth: (s, a, b) => s.fire ?? smooth(a, b, s.awake),
		fly: (s) => (s.fly ? 1 : 0),
		walk: (s) => (s.fly ? 0 : 1),
		beat: (s) => s.beat ?? 0,
		strike: (s, axis) => s.strike[['raise', 'angle', 'x', 'y', 'z'][axis]],
	};
	const factor = Object.fromEntries(Object.keys(FACTORS).map((name) => [name, (...values) => [name, ...values]]));
	const posed = (terms, state) => {
		const out = [0, 0, 0, 0, 0, 0, 1];
		for (const [channel, amount, ...factors] of terms) out[channel] += factors.reduce((v, [name, ...values]) => v * FACTORS[name](state, ...values), amount);
		return out;
	};
	/** `show` é o quanto a criatura precisa ter acordado; `open` pisca de vez em quando e `strike` só existe durante o golpe. */
	const visible = (show, s) => (show === null ? true : show === 'strike' ? !!s.strike : show === 'open' ? s.awake > 0.1 && !(s.awake > 0.9 && s.time % 7 < 0.18) : s.awake > show);

	D.PortalKit = { factor, posed, visible, Volume, ball, limb, slab, custom, union, melt, cut, mirror, tube, grade, cracked, smooth, ground, trees, pine, times, move, turn };
})();
