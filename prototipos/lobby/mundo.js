/** O topo da montanha: relevo, muralha dos placares, pátio, portão e árvore. O norte é -z, para onde fica a muralha. */
const World = (() => {
	const NX = 160, NY = 128, NZ = 144, LAYER = NX * NZ;
	const FLOOR = 48;
	const CENTER = 80;
	const SPAWN = { x: CENTER + .5, y: FLOOR, z: 97.5 };
	const BOOK = { x: CENTER + .5, y: FLOOR + 1, z: 88.5 };
	const GATE = { x: 116, z0: 62, z1: 66, height: 7 };
	const BOARD = { width: 21, height: 20, y: FLOOR + 6, z: 40, centers: [CENTER - 24, CENTER, CENTER + 24] };

	const types = [null], ids = new Map([['air', 0]]);
	const LIGHT = { lantern: 15 };
	const TINT = { grass_block: '#79c05a', short_grass: '#79c05a', oak_leaves: '#59ae30', spruce_leaves: '#619961' };
	const FACES = {
		grass_block: ['grass_block_top', 'grass_block_side', 'dirt'], oak_log: ['oak_log_top', 'oak_log', 'oak_log_top'], spruce_log: ['spruce_log_top', 'spruce_log', 'spruce_log_top'],
		dark_oak_log: ['dark_oak_log_top', 'dark_oak_log', 'dark_oak_log_top'],
	};

	/** `andesite/slab` é uma laje de andesito, `oak_planks/stairs2` é uma escada com o lado alto para o sul. */
	function type(key) {
		if (ids.has(key)) return ids.get(key);
		const [id, form = 'cube'] = key.split('/');
		const shape = form.replace(/\d$/, '');
		const cross = ['short_grass', 'dandelion', 'cornflower', 'oxeye_daisy'].includes(id);
		const kind = cross ? 'cross' : id === 'lantern' ? 'lantern' : shape;
		const textures = (FACES[id] ?? [id, id, id]).map(Art.layer);
		ids.set(key, types.length);
		types.push({
			id, shape: kind, turn: Number(form.at(-1)) || 0, textures, leaves: /leaves/.test(id), opaque: kind === 'cube' && !/leaves/.test(id),
			solid: kind !== 'cross' && kind !== 'lantern', light: LIGHT[id] ?? 0, tint: TINT[id] ? Art.rgb(TINT[id]) : [255, 255, 255], topOnly: id === 'grass_block',
		});
		return types.length - 1;
	}

	const blocks = new Uint8Array(LAYER * NY);
	const lamp = new Uint8Array(LAYER * NY), sky = new Uint8Array(LAYER * NY);
	const inside = (x, y, z) => x >= 0 && y >= 0 && z >= 0 && x < NX && y < NY && z < NZ;
	const at = (x, y, z) => x + z * NX + y * LAYER;
	const get = (x, y, z) => inside(x, y, z) ? types[blocks[at(x, y, z)]] : null;
	const set = (x, y, z, key) => inside(x, y, z) && (blocks[at(x, y, z)] = type(key));
	const box = (x0, y0, z0, x1, y1, z1, key) => {
		for (let y = y0; y <= y1; y++) for (let z = z0; z <= z1; z++) for (let x = x0; x <= x1; x++) set(x, y, z, typeof key === 'function' ? key(x, y, z) : key);
	};

	const chance = (x, y, z) => Art.grain(x * 31 + y, z * 17 - y * 7, 99);
	const smooth = t => t * t * (3 - 2 * t);
	function noise(x, z, seed) {
		const x0 = Math.floor(x), z0 = Math.floor(z), u = smooth(x - x0), v = smooth(z - z0);
		const a = Art.grain(x0, z0, seed), b = Art.grain(x0 + 1, z0, seed), c = Art.grain(x0, z0 + 1, seed), d = Art.grain(x0 + 1, z0 + 1, seed);
		return a + (b - a) * u + (c - a) * v + (a - b - c + d) * u * v;
	}
	const hills = (x, z, seed) => noise(x / 22, z / 22, seed) * .6 + noise(x / 9, z / 9, seed + 1) * .28 + noise(x / 4, z / 4, seed + 2) * .12;

	const masonry = (x, y, z) => {
		const age = noise((x + z) / 5, y / 4, 40), roll = chance(x, y, z);
		return age > .68 && roll > .35 ? 'mossy_stone_bricks' : roll > .9 ? 'cracked_stone_bricks' : 'stone_bricks';
	};
	const paving = (x, y, z) => {
		const roll = chance(x, y, z);
		return roll > .8 ? 'andesite' : roll > .62 ? 'cobblestone' : roll > .54 ? 'mossy_cobblestone' : roll > .5 ? 'gravel' : masonry(x, y, z);
	};
	const rock = (x, y, z) => {
		const band = noise((x + z) / 14, y / 5, 60);
		return band > .66 ? 'andesite' : band < .3 ? 'tuff' : 'stone';
	};

	const heights = new Int16Array(LAYER);
	function terrain() {
		for (let z = 0; z < NZ; z++) for (let x = 0; x < NX; x++) {
			const dx = Math.max(0, Math.abs(x - CENTER) - 32), dz = Math.max(0, Math.abs(z - 81) - 30);
			const rim = Math.hypot(dx, dz) - 11 - noise(x / 8, z / 8, 5) * 4;
			const terrace = FLOOR - 1 - Math.max(0, rim) * (1.7 + noise(x / 6, z / 6, 6) * 2);
			const px = x - CENTER - 4, pz = z - 24;
			const ridges = 1 + Math.sin(Math.atan2(pz, px) * 5 + noise(x / 18, z / 18, 13) * 5) * .13;
			const away = Math.hypot(px, pz < 0 ? pz * 2.6 : pz * 1.15) * ridges;
			const court = Math.abs(x - CENTER) < 41 && z >= 40;
			const peak = court ? 0 : 121 - away * 1.32 + (hills(x, z, 11) - .5) * 40 - (x > CENTER ? Math.max(0, z - 44) * 4 : 0);
			heights[x + z * NX] = Math.round(Math.max(6, Math.min(NY - 3, Math.max(terrace, peak))));
		}
		for (let z = 0; z < NZ; z++) for (let x = 0; x < NX; x++) {
			const h = heights[x + z * NX];
			let slope = 0;
			for (const [a, b] of [[1, 0], [-1, 0], [0, 1], [0, -1]]) {
				if (inside(x + a, 0, z + b)) slope = Math.max(slope, Math.abs(heights[x + a + (z + b) * NX] - h));
			}
			const white = h > 86 + noise(x / 7, z / 7, 21) * 14 && slope < 7, green = !white && slope < 2 && h < 86;
			for (let y = 0; y <= h; y++) {
				set(x, y, z, white && y > h - 4 ? 'snow' : green && y === h ? 'grass_block' : green && y > h - 3 ? 'dirt' : rock(x, y, z));
			}
		}
	}

	function wall() {
		const left = CENTER - 37, right = CENTER + 37, top = FLOOR + 37;
		box(left, FLOOR, 36, right, top, 39, masonry);
		box(left - 1, FLOOR, 41, right + 1, FLOOR, 51, (x, y, z) => z === 51 || Math.abs(x - CENTER) > 36 ? 'polished_andesite' : paving(x, y, z));
		box(left - 1, FLOOR, 52, right + 1, FLOOR, 52, 'polished_andesite/stairs0');

		for (const center of BOARD.centers) {
			const x0 = center - 10, x1 = center + 10, base = BOARD.y;
			box(x0, base, 39, x1, base + BOARD.height - 1, 39, 'polished_deepslate');
			box(x0, base - 1, 40, x1, base - 1, 40, 'stripped_dark_oak_log');
			box(x0, base + BOARD.height, 40, x1, base + BOARD.height, 40, 'stripped_dark_oak_log');
			box(x0, base + BOARD.height + 1, 39, x1, base + BOARD.height + 9, 39, 'deepslate_bricks');
		}

		for (let i = 0; i < 4; i++) {
			const x = CENTER - 36 + i * 24;
			box(x - 1, FLOOR, 40, x + 1, top + 1, 41, (a, y, z) => (y - FLOOR) % 9 === 8 && a === x && z === 41 ? 'chiseled_stone_bricks' : masonry(a, y, z));
			box(x - 1, FLOOR + 1, 42, x + 1, FLOOR + 3, 42, masonry);
			box(x - 1, FLOOR + 4, 42, x + 1, FLOOR + 4, 42, 'stone_bricks/stairs0');
			box(x - 1, top + 2, 38, x + 1, top + 2, 41, 'stone_bricks/slab');
			set(x, FLOOR + 4, 43, 'lantern');
			box(x, FLOOR + 1, 43, x, FLOOR + 3, 43, 'stone_bricks/post');
		}

		for (let x = left; x <= right; x++) {
			const rise = Math.max(0, 5 - Math.floor(Math.abs(x - CENTER) / 3));
			if (rise) box(x, top + 1, 36, x, top + rise, 39, masonry);
			else if (chance(x, 3, 1) > .3) box(x, top + 1, 37, x, top + 1, 39, 'stone_bricks/slab');
		}

		const emblems = [
			['.WWW.WWW.', 'BWWWWWWWB', 'BWLLWLLWB', 'BWWWWWWWB', 'BWLLWLLWB', 'BBWWBWWBB', '..BBBBB..'],
			['G...G...G', 'G...G...G', 'GG.GGG.GG', 'GGGGGGGGG', 'GGRGGGRGG', 'GGGGGGGGG'],
			['.RR.RR.', 'RPRRRRR', 'RRRRRRR', '.RRRRR.', '..RRR..', '...R...'],
		];
		const paint = { W: 'white_concrete', L: 'stone', B: 'brown_concrete', G: 'gold_block', R: 'red_concrete', P: 'pink_concrete' };
		emblems.forEach((rows, i) => rows.forEach((row, line) => [...row].forEach((dot, column) => {
			if (dot !== '.') set(BOARD.centers[i] - (row.length - 1) / 2 + column, BOARD.y + BOARD.height + 8 - line, 40, paint[dot]);
		})));

		[[CENTER, 3], [CENTER - 4, 2], [CENTER + 4, 1]].forEach(([x, high]) => box(x - 1, FLOOR + 1, 45, x + 1, FLOOR + high, 47, (a, y) => y === FLOOR + high ? 'smooth_stone' : 'polished_andesite'));
	}

	function court() {
		const ground = FLOOR - 1;
		for (let z = 53; z < 104; z++) for (let x = CENTER - 40; x <= CENTER + 38; x++) {
			const edge = noise(x / 3, z / 3, 31) * 2.4;
			const front = z < 58 + edge && Math.abs(x - CENTER) < 37;
			const lane = Math.abs(x - CENTER) < 2.8 + edge && z < 97;
			const arrival = Math.hypot(x - CENTER, z - 97) < 5 + edge * .5;
			const branch = Math.abs(z - 64) < 2 + edge && x > CENTER && x <= GATE.x + 5;
			const rest = Math.hypot(x - 49, z - 70) < 7 + edge;
			if (front || lane || arrival || branch) set(x, ground, z, paving(x, ground, z));
			else if (rest) set(x, ground, z, chance(x, 1, z) > .5 ? 'coarse_dirt' : 'gravel');
		}
		box(CENTER - 1, FLOOR, 87, CENTER + 1, FLOOR, 89, 'polished_andesite/slab');
		set(CENTER, FLOOR, 88, 'chiseled_stone_bricks');

		for (const [x, z] of [[75, 60], [85, 60], [75, 72], [85, 72], [73, 93], [87, 93], [97, 61], [97, 67], [108, 61], [108, 67]]) {
			set(x, ground, z, 'stone_bricks');
			box(x, FLOOR, z, x, FLOOR + 2, z, 'stone_bricks/post');
			set(x, FLOOR + 3, z, 'lantern');
		}
	}

	function gate() {
		const { x, z0, z1, height } = GATE;
		box(x - 1, FLOOR - 1, z0 - 3, x + 5, FLOOR - 1, z1 + 3, paving);
		box(x - 1, FLOOR, z0 - 3, x + 1, FLOOR + height + 3, z1 + 3, masonry);
		box(x - 1, FLOOR, z0, x + 1, FLOOR + height - 1, z1, 'air');
		box(x - 2, FLOOR, z0 - 2, x + 2, FLOOR + 1, z0 - 1, masonry);
		box(x - 2, FLOOR, z1 + 1, x + 2, FLOOR + 1, z1 + 2, masonry);
		for (const side of [z0, z1]) box(x - 1, FLOOR + height - 1, side, x + 1, FLOOR + height - 1, side, masonry);
		box(x - 1, FLOOR + height + 4, z0 - 3, x + 1, FLOOR + height + 4, z1 + 3, (a, y, z) => (z - z0) % 2 ? 'stone_bricks/slab' : 'stone_bricks');
		set(x - 2, FLOOR + 2, z0 - 1, 'lantern');
		set(x - 2, FLOOR + 2, z1 + 1, 'lantern');
	}

	function bigOak(x, z) {
		box(x, FLOOR - 1, z, x + 1, FLOOR + 10, z + 1, 'oak_log');
		for (const [a, b, h] of [[-1, 0, 2], [2, 1, 1], [0, 2, 2], [1, -1, 1], [-1, 1, 0], [2, 0, 0]]) box(x + a, FLOOR, z + b, x + a, FLOOR + h, z + b, 'oak_log');
		const crowns = [[0, 13, 0, 7], [-5, 10, 2, 4.6], [5, 11, 3, 4.8], [2, 10, -5, 4.4], [-3, 12, -4, 4.4]];
		for (const [cx, cy, cz, r] of crowns) {
			const steps = Math.ceil(Math.hypot(cx, cz));
			for (let i = 0; i <= steps; i++) set(x + Math.round(cx * i / (steps || 1)), FLOOR + 7 + Math.round((cy - 8) * i / (steps || 1)), z + Math.round(cz * i / (steps || 1)), 'oak_log');
			for (let a = -8; a <= 8; a++) for (let b = -5; b <= 5; b++) for (let c = -8; c <= 8; c++) {
				const d = Math.hypot(a, b * 1.55, c) / r + (chance(x + a + cx, b + cy, z + c + cz) - .5) * .28;
				if (d < 1 && !get(x + cx + a, FLOOR + cy + b, z + cz + c)) set(x + cx + a, FLOOR + cy + b, z + cz + c, 'oak_leaves');
			}
		}
	}

	function spruce(x, y, z, high) {
		for (let i = 1; i <= high; i++) {
			const up = high - i, r = i < 3 ? 0 : up < 1 ? 1 : Math.min(3, (up % 2 ? 1 : 0) + Math.floor(up / 3.2) + .6);
			for (let a = -3; a <= 3; a++) for (let c = -3; c <= 3; c++) {
				if (Math.abs(a) + Math.abs(c) <= r + .5 && !get(x + a, y + i, z + c)) set(x + a, y + i, z + c, 'spruce_leaves');
			}
			set(x, y + i, z, 'spruce_log');
		}
		set(x, y + high + 1, z, 'spruce_leaves');
	}

	function plants() {
		bigOak(48, 69);
		for (const [x, z, turn] of [[54, 69, 3], [54, 70, 3], [54, 71, 3], [47, 76, 0], [48, 76, 0], [49, 76, 0]]) set(x, FLOOR, z, `oak_planks/stairs${turn}`);

		for (let z = 6; z < 132; z++) for (let x = 6; x < NX - 6; x++) {
			const h = heights[x + z * NX];
			if (h < 30 || get(x, h, z)?.id !== 'grass_block' || get(x, h + 1, z)) continue;
			const court = Math.abs(x - CENTER) < 39 && z > 40 && z < 118;
			const roll = chance(x, 5, z), wood = noise(x / 10, z / 10, 77);
			const view = x > 104 && z > 48 && z < 84;
			if (!court && !view && roll > .95 && wood > .4) spruce(x, h, z, 7 + Math.floor(chance(z, 2, x) * 9));
			else if (court && z > 100 && Math.abs(x - CENTER) > 14 && roll > .988) spruce(x, h, z, 8 + Math.floor(chance(z, 2, x) * 7));
			else if (roll < wood * .24 - .02) set(x, h + 1, z, 'short_grass');
			else if (roll > .5 && roll < .5 + Math.max(0, noise(x / 6, z / 6, 88) - .62) * .6) set(x, h + 1, z, ['dandelion', 'cornflower', 'oxeye_daisy'][Math.floor(noise(x / 12, z / 12, 90) * 3)]);
		}
	}

	/** Luz do céu e das lanternas, espalhada bloco a bloco como no jogo. */
	function lighting() {
		const spread = (field, queue) => {
			const steps = [1, -1, NX, -NX, LAYER, -LAYER];
			for (let head = 0; head < queue.length; head++) {
				const i = queue[head], next = field[i] - 1;
				if (next < 1) continue;
				for (const step of steps) {
					const j = i + step;
					if (j < 0 || j >= field.length || field[j] >= next || types[blocks[j]]?.opaque) continue;
					field[j] = next;
					queue.push(j);
				}
			}
		};
		const open = [], lamps = [];
		for (let z = 0; z < NZ; z++) for (let x = 0; x < NX; x++) {
			let light = 15;
			for (let y = NY - 1; y >= 0; y--) {
				const i = at(x, y, z), here = types[blocks[i]];
				if (here?.opaque) break;
				if (here?.leaves) light = Math.max(0, light - 1);
				sky[i] = light;
			}
		}
		for (let i = LAYER; i < sky.length - LAYER; i++) {
			if (sky[i] > 1 && [1, -1, NX, -NX].some(step => sky[i + step] < sky[i] - 1 && !types[blocks[i + step]]?.opaque)) open.push(i);
			const light = types[blocks[i]]?.light;
			if (light) lamp[i] = light, lamps.push(i);
		}
		spread(sky, open);
		spread(lamp, lamps);
	}

	/** Caixas sólidas de um bloco, para andar por cima dele. */
	function solids(x, y, z) {
		const here = get(x, y, z);
		if (!here?.solid) return [];
		if (here.shape === 'slab') return [[0, 0, 0, 1, .5, 1]];
		if (here.shape === 'post') return [[.25, 0, .25, .75, 1.5, .75]];
		if (here.shape === 'stairs') return [[0, 0, 0, 1, .5, 1], [[0, .5, 0, 1, 1, .5], [.5, .5, 0, 1, 1, 1], [0, .5, .5, 1, 1, 1], [0, .5, 0, .5, 1, 1]][here.turn]];
		return [[0, 0, 0, 1, 1, 1]];
	}

	function build() {
		terrain();
		wall();
		court();
		gate();
		plants();
		lighting();
	}

	return { NX, NY, NZ, LAYER, FLOOR, CENTER, SPAWN, BOOK, GATE, BOARD, types, blocks, lamp, sky, at, get, inside, solids, build, hills, noise };
})();
