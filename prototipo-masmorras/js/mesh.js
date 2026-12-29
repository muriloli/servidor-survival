(function () {
	const D = globalThis.Dungeon;
	const B = D.Blocks;
	const game = globalThis.DungeonGameAssets ?? null;

	const SIDES = { up: [0, 1, 0], down: [0, -1, 0], north: [0, 0, -1], south: [0, 0, 1], west: [-1, 0, 0], east: [1, 0, 0] };
	const SHADE = { up: 1, down: 0.55, north: 0.8, south: 0.8, west: 0.65, east: 0.65 };
	const TINTED = { grass_block: 'grass', short_grass: 'grass', fern: 'grass', bush: 'grass', sugar_cane: 'grass', vine: 'leaves', water: 'water', water_cauldron: 'water', big_dripleaf: null };
	const BASE_TINT = { grass: '#79c05a', leaves: '#59ae30', water: '#3f76e4' };

	const hex = (color) => [1, 3, 5].map((i) => parseInt(color.slice(i, i + 2), 16));
	D.hex = hex;

	/** Cada quadro: { tile, cull, tint, points: 4x[x,y,z,u,v] } dentro de um bloco de lado 1. */
	const box = (tile, x0, y0, z0, x1, y1, z1, sides = Object.keys(SIDES)) => sides.map((side) => {
		const corners = {
			up: [[x0, y1, z0], [x0, y1, z1], [x1, y1, z1], [x1, y1, z0]], down: [[x0, y0, z1], [x0, y0, z0], [x1, y0, z0], [x1, y0, z1]],
			north: [[x1, y1, z0], [x1, y0, z0], [x0, y0, z0], [x0, y1, z0]], south: [[x0, y1, z1], [x0, y0, z1], [x1, y0, z1], [x1, y1, z1]],
			west: [[x0, y1, z0], [x0, y0, z0], [x0, y0, z1], [x0, y1, z1]], east: [[x1, y1, z1], [x1, y0, z1], [x1, y0, z0], [x1, y1, z0]],
		}[side];
		const flush = { up: y1 === 1, down: y0 === 0, north: z0 === 0, south: z1 === 1, west: x0 === 0, east: x1 === 1 }[side];
		const uv = ([x, y, z]) => (side === 'up' || side === 'down' ? [x, z] : side === 'north' ? [1 - x, 1 - y] : side === 'south' ? [x, 1 - y] : side === 'west' ? [z, 1 - y] : [1 - z, 1 - y]);
		return { tile: Array.isArray(tile) ? tile[side === 'up' || side === 'down' ? 0 : 1] : tile, cull: flush ? side : '', tint: 0, side, points: corners.map((p) => [...p, ...uv(p)]) };
	});
	const cross = (tile) => [[[0.1, 0.1], [0.9, 0.9]], [[0.1, 0.9], [0.9, 0.1]]].flatMap(([a, b]) => [[a, b], [b, a]].map(([p, q]) => ({
		tile, cull: '', tint: 1, side: 'up', points: [[p[0], 1, p[1], 0, 0], [p[0], 0, p[1], 0, 1], [q[0], 0, q[1], 1, 1], [q[0], 1, q[1], 1, 0]],
	})));

	const SHAPES = {
		cube: (t) => box(t, 0, 0, 0, 1, 1, 1),
		slab: (t) => box(t, 0, 0, 0, 1, 0.5, 1),
		stairs: (t) => [...box(t, 0, 0, 0, 1, 0.5, 1), ...box(t, 0.5, 0.5, 0, 1, 1, 1, ['up', 'north', 'south', 'west', 'east'])],
		carpet: (t) => box(t, 0, 0, 0, 1, 0.0625, 1),
		pane: (t) => box(t, 0.4375, 0, 0, 0.5625, 1, 1),
		post: (t) => box(t, 0.35, 0, 0.35, 0.65, 1, 0.65),
		chain: (t) => box(t, 0.44, 0, 0.44, 0.56, 1, 0.56),
		lantern: (t) => box(t, 0.3, 0, 0.3, 0.7, 0.5, 0.7),
		torch: (t) => box(t, 0.44, 0, 0.44, 0.56, 0.62, 0.56),
		candle: (t) => box(t, 0.44, 0, 0.44, 0.56, 0.4, 0.56),
		small: (t) => box(t, 0.2, 0, 0.2, 0.8, 0.75, 0.8),
		cross,
		fluid: (t) => box(t, 0, 0, 0, 1, 0.88, 1),
	};
	const OWN_SHAPE = {
		iron_bars: 'pane', campfire: (t) => [...box(t, 0, 0, 0.06, 1, 0.25, 0.32), ...box(t, 0, 0, 0.68, 1, 0.25, 0.94), ...box(t, 0.2, 0.2, 0, 0.45, 0.42, 1), ...box(t, 0.55, 0.2, 0, 0.8, 0.42, 1)],
		skeleton_skull: (t) => box(t, 0.25, 0, 0.25, 0.75, 0.5, 0.75), bell: (t) => box(t, 0.28, 0.25, 0.28, 0.72, 0.75, 0.72), chest: (t) => box(t, 0.06, 0, 0.06, 0.94, 0.87, 0.94), decorated_pot: (t) => [...box(t, 0.1, 0, 0.1, 0.9, 0.9, 0.9), ...box(t, 0.3, 0.9, 0.3, 0.7, 1.1, 0.7)],
	};

	const cache = new Map();
	const firstOwnTile = 1;
	let ownTiles = null;

	/** Sem os arquivos do jogo, cada bloco vira uma textura de pixels feita da sua cor média. */
	function ownTile(id, side) {
		ownTiles ??= new Map();
		const key = `${id}/${side}`;
		if (!ownTiles.has(key)) ownTiles.set(key, firstOwnTile + ownTiles.size);
		return ownTiles.get(key);
	}

	function rotated(quads, turns, tip) {
		if (!turns && !tip) return quads;
		return quads.map((q) => {
			const map = (x, y, z) => {
				if (tip === 1) [x, y] = [y, 1 - x];
				if (tip === 2) [z, y] = [y, 1 - z];
				for (let k = 0; k < turns; k++) [x, z] = [1 - z, x];
				return [x, y, z];
			};
			const origin = map(0, 0, 0);
			const face = (name) => {
				if (!name) return name;
				const target = map(...SIDES[name]).map((v, i) => Math.round(v - origin[i]));
				return Object.keys(SIDES).find((k) => SIDES[k].every((v, i) => v === target[i]));
			};
			return { ...q, cull: face(q.cull), side: face(q.side), points: q.points.map(([x, y, z, u, v]) => [...map(x, y, z), u, v]) };
		});
	}

	const sideOf = (p) => {
		const a = [p[1][0] - p[0][0], p[1][1] - p[0][1], p[1][2] - p[0][2]], b = [p[2][0] - p[0][0], p[2][1] - p[0][1], p[2][2] - p[0][2]];
		const n = [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]];
		return Object.keys(SIDES).reduce((best, k) => (SIDES[k][0] * n[0] + SIDES[k][1] * n[1] + SIDES[k][2] * n[2] > SIDES[best][0] * n[0] + SIDES[best][1] * n[1] + SIDES[best][2] * n[2] ? k : best), 'up');
	};

	/** Quadros de um bloco. `meta` é a direção das escadas e o eixo dos troncos. */
	D.blockQuads = function (id, meta = 0) {
		const key = `${id}@${meta}`;
		if (cache.has(key)) return cache.get(key);
		const index = B.get(id);
		const { shape } = B.list[index];
		const real = game?.blocks[id];
		const log = /_log$|_wood$|_block$|_stem$|_pillar$|basalt$/.test(id) && shape === 'cube';
		let quads;
		if (real) {
			const list = real.q[Math.min(meta, real.q.length - 1)];
			if (list?.length) {
				quads = list.map(([tile, cull, tint, flat]) => {
					const points = [0, 5, 10, 15].map((i) => flat.slice(i, i + 5));
					return { tile, cull, tint, points, side: sideOf(points) };
				});
				if (real.q.length > 1) meta = 0;
			} else {
				quads = (typeof OWN_SHAPE[id] === 'function' ? OWN_SHAPE[id] : SHAPES[OWN_SHAPE[id] ?? shape])(real.t);
			}
		} else {
			const tile = [ownTile(id, 'top'), ownTile(id, 'side')];
			quads = (typeof OWN_SHAPE[id] === 'function' ? OWN_SHAPE[id] : SHAPES[OWN_SHAPE[id] ?? shape] ?? SHAPES.cube)(shape === 'cross' ? tile[1] : tile);
		}
		if (shape === 'stairs') quads = rotated(quads, meta & 3, 0);
		else if (shape === 'pane') quads = rotated(quads, meta & 1, 0);
		else if (log && meta) quads = rotated(quads, 0, meta);
		else if (shape === 'carpet' && id === 'rail' && meta && !real) quads = rotated(quads, 1, 0);
		if (shape === 'cross' || shape === 'pane' || shape === 'chain') quads = quads.filter(Boolean);
		cache.set(key, quads);
		return quads;
	};

	D.tintOf = function (id, theme) {
		const kind = TINTED[id] ?? (/_leaves$/.test(id) && !/cherry|azalea|pale/.test(id) ? 'leaves' : null);
		return kind ? hex(theme.tint?.[kind] ?? BASE_TINT[kind]) : [255, 255, 255];
	};

	D.iconTile = (name) => game?.items[name] ?? game?.blocks[name]?.t ?? 0;

	/** Imagem com todas as texturas em sequência, 16x16 cada. */
	D.tileSheet = async function () {
		if (game) {
			const image = await loadImage(game.sheet);
			return { image, count: game.tiles, columns: 32 };
		}
		const count = firstOwnTile + (ownTiles?.size ?? 0);
		const canvas = document.createElement('canvas');
		canvas.width = 512, canvas.height = Math.ceil(count / 32) * 16;
		const g = canvas.getContext('2d');
		g.fillStyle = '#fff';
		g.fillRect(0, 0, 16, 16);
		for (const [key, tile] of ownTiles ?? []) {
			const [id, side] = key.split('/');
			const color = (D.Palette[id] ?? [150, 150, 150, 150, 150, 150]).slice(side === 'top' ? 0 : 3, side === 'top' ? 3 : 6);
			const seed = D.hash(id);
			const x0 = tile % 32 * 16, y0 = Math.floor(tile / 32) * 16;
			const { shape } = B.list[B.get(id)];
			const bricks = /brick|tile/.test(id), planks = /planks/.test(id);
			for (let y = 0; y < 16; y++) for (let x = 0; x < 16; x++) {
				let light = 0.9 + D.cellNoise(x >> 1, y >> 1, 0, seed) * 0.12 + D.cellNoise(x, y, 1, seed) * 0.08;
				if (bricks && (y % 8 === 7 || (x + (y >> 3) * 8) % 16 === 15)) light = 0.72;
				if (planks && y % 4 === 3) light = 0.76;
				if (shape === 'cross' && !crossPixel(x, y, seed)) continue;
				if (/leaves/.test(id) && D.cellNoise(x, y, 2, seed) < 0.2) light = 0.6;
				if (id === 'iron_bars' && x % 4 > 1 && y % 8 !== 0) continue;
				g.fillStyle = `rgb(${color.map((c) => Math.min(255, Math.round(c * light))).join()})`;
				g.fillRect(x0 + x, y0 + y, 1, 1);
			}
		}
		return { image: canvas, count, columns: 32 };
	};

	const crossPixel = (x, y, seed) => {
		const stem = Math.abs(x - 7.5 + Math.sin(y * 0.6 + seed) * 1.2) < 1.2;
		const leaf = Math.hypot(x - 7.5, (y - 6) * 1.1) < 3 + D.cellNoise(x, y, 0, seed) * 4;
		return stem || leaf;
	};

	function loadImage(url) {
		return new Promise((done, fail) => {
			const image = new Image();
			image.onload = () => done(image);
			image.onerror = fail;
			image.src = url;
		});
	}
	D.loadImage = loadImage;

	const STRIDE = 16;
	D.CHUNK = 16;

	class Builder {
		constructor(limit = 4096) {
			this.buffer = new ArrayBuffer(limit * 4 * STRIDE);
			this.views();
			this.quads = 0;
		}

		views() {
			this.i16 = new Int16Array(this.buffer);
			this.u16 = new Uint16Array(this.buffer);
			this.u8 = new Uint8Array(this.buffer);
		}

		grow() {
			const next = new ArrayBuffer(this.buffer.byteLength * 2);
			new Uint8Array(next).set(this.u8);
			this.buffer = next;
			this.views();
		}

		vertex(x, y, z, u, v, tile, lamp, sky, shade, tint) {
			const o = this.count * STRIDE;
			const h = o >> 1;
			this.i16[h] = Math.round(x * 32), this.i16[h + 1] = Math.round(y * 32), this.i16[h + 2] = Math.round(z * 32);
			this.u16[h + 3] = tile;
			this.u8[o + 8] = Math.round(u * 128), this.u8[o + 9] = Math.round(v * 128);
			this.u8[o + 10] = lamp, this.u8[o + 11] = sky;
			this.u8[o + 12] = tint[0], this.u8[o + 13] = tint[1], this.u8[o + 14] = tint[2], this.u8[o + 15] = shade;
			this.count++;
		}

		get count() {
			return this.n ?? 0;
		}

		set count(value) {
			this.n = value;
			if ((value + 4) * STRIDE > this.buffer.byteLength) this.grow();
		}

		done() {
			return new Uint8Array(this.buffer.slice(0, this.count * STRIDE));
		}
	}

	/** Malha de um pedaço de 16x16 colunas. Só desenha faces voltadas para algum espaço aberto. */
	D.meshChunk = function (world, cx, cz) {
		const { nx, ny, nz, layer, block, meta, lamp, skylight, theme } = world;
		const solid = new Builder(), clear = new Builder(256);
		const tints = new Map();
		const step = { up: layer, down: -layer, north: -nx, south: nx, west: -1, east: 1 };
		const x1 = Math.min(nx, (cx + 1) * 16), z1 = Math.min(nz, (cz + 1) * 16);
		const occludes = (i) => B.opaque(block[i]);
		let low = ny, high = 0;
		for (let y = 1; y < ny - 1; y++) for (let z = Math.max(1, cz * 16); z < Math.min(nz - 1, z1); z++) for (let x = Math.max(1, cx * 16); x < Math.min(nx - 1, x1); x++) {
			const i = x + z * nx + y * layer;
			const b = block[i];
			if (b < 2) continue;
			const info = B.list[b];
			const cube = info.shape === 'cube';
			if (cube && info.opaque) {
				let visible = false;
				for (const side in step) {
					const n = block[i + step[side]];
					if (n && !B.opaque(n)) visible = true;
				}
				if (!visible) continue;
			}
			low = Math.min(low, y), high = Math.max(high, y);
			if (!tints.has(b)) tints.set(b, D.tintOf(info.id, theme));
			const tint = tints.get(b);
			const target = info.id === 'water' || /glass|^ice$|slime_block|honey_block/.test(info.id) ? clear : solid;
			const emissive = info.light >= 10 || world.emissive || world.embers?.has(info.id), leaves = /_leaves$/.test(info.id);
			for (const q of D.blockQuads(info.id, meta[i])) {
				let j = i;
				if (q.cull) {
					j = i + step[q.cull];
					const n = block[j];
					if (!n && world.sky === 'closed') continue;
					if (occludes(j) || (n === b && (info.shape === 'fluid' || target === clear || leaves))) continue;
					if (!n && q.cull === 'down') continue;
				}
				const color = q.tint || !game ? tint : info.shape === 'fluid' || (info.shape === 'cross' && info.id === 'vine') ? tint : [255, 255, 255];
				const shade = SHADE[q.side] ?? 1;
				const full = q.cull && cube;
				for (const [px, py, pz, u, v] of q.points) {
					let ls, ss, ao = 1;
					if (full) {
						// Média das quatro células em volta do canto: luz suave e sombra de contato.
						const sideAxis = SIDES[q.cull];
						const ox = sideAxis[0] ? 0 : px > 0.5 ? 1 : -1, oy = sideAxis[1] ? 0 : py > 0.5 ? layer : -layer, oz = sideAxis[2] ? 0 : pz > 0.5 ? nx : -nx;
						const [a, c] = sideAxis[0] ? [oy, oz] : sideAxis[1] ? [ox, oz] : [ox, oy];
						const s1 = occludes(j + a) || !block[j + a], s2 = occludes(j + c) || !block[j + c], s3 = (s1 && s2) || occludes(j + a + c) || !block[j + a + c];
						let count = 1;
						ls = lamp[j], ss = skylight[j];
						if (!s1) ls += lamp[j + a], ss += skylight[j + a], count++;
						if (!s2) ls += lamp[j + c], ss += skylight[j + c], count++;
						if (!s3) ls += lamp[j + a + c], ss += skylight[j + a + c], count++;
						ls /= count, ss /= count;
						ao = 1 - (s1 + s2 + s3) * 0.14;
					} else {
						ls = lamp[i], ss = skylight[i];
					}
					if (emissive) ls = 15;
					target.vertex(x + px, y + py, z + pz, u, v, q.tile, Math.round(ls * 17), Math.round(ss * 17), Math.round(shade * ao * 255), color);
				}
			}
		}
		return { solid: solid.done(), clear: clear.done(), low, high };
	};
})();
