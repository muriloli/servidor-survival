(function () {
	const D = globalThis.Dungeon;
	const B = D.Blocks;
	const { ball, limb, slab, custom, union, melt, cut, tube, grade, cracked, smooth, pine } = D.PortalKit;
	const { abs, hypot, max, min, round, floor, sin, cos, PI } = Math;
	const { WALL, wallDistance } = D.vastTools;
	const mix = (a, b, t) => a.map((v, i) => D.lerp(v, b[i], t));
	const from = (land, entries) => (x, y, z) => land.pick(entries, x, y, z);

	// Construções que trancam: por dentro são salas, por fora precisam aparecer de longe.

	const shell = (land, room, paint, high, material, test) => {
		const far = room.foot + 1;
		for (let y = room.y + room.h + 2; y < room.y + room.h + 2 + high; y++) for (let dz = -far; dz <= far; dz++) for (let dx = -far; dx <= far; dx++) {
			const rise = y - room.y - room.h - 2;
			if (test(wallDistance(room, dx, dz), rise, dx, dz)) paint.put(room.x + dx, y, room.z + dz, typeof material === 'string' ? material : material(room.x + dx, y, room.z + dz));
		}
	};

	Object.assign(D.VastStyles, {
		ruina: {
			roof(land, room, paint, wall) {
				const broken = (dx, dz) => D.noise((room.x + dx) / 5, 1, (room.z + dz) / 5, land.seed) * 9;
				shell(land, room, paint, 8, wall, (d, rise, dx, dz) => d <= WALL && d > 0.8 && rise < broken(dx, dz) - 1 && (rise < 2 || (dx + dz) % 3));
			},
		},
		torre: {
			shape: 'circle',
			roof(land, room, paint, wall) {
				const { accent } = land.type.theme;
				shell(land, room, paint, 24, (x, y, z) => ((y - room.y) % 9 === 0 ? accent : wall(x, y, z)), (d, rise) => (rise < 9 ? d <= WALL - 1 && d > -2 : d <= WALL + 1.5 - (rise - 9) * 1.05 && d > -1.5 - (rise - 9) * 1.05));
				for (let k = 0; k < 6; k++) {
					const a = k / 6 * PI * 2, r = room.rx + WALL;
					paint.fill(tube([[room.x + sin(a) * r, room.y + room.h + 8, room.z + cos(a) * r], [room.x + sin(a) * (r + 4), room.y + room.h + 13, room.z + cos(a) * (r + 4)], [room.x + sin(a) * (r + 2), room.y + room.h + 20, room.z + cos(a) * (r + 2)]], [1.6, 1.2, 0.4], 4), accent);
				}
			},
		},
		toca: {
			extra: 4,
			mass(land, room, paint) {
				const skin = land.rule.skin[room.zone % land.rule.skin.length], r = room.foot + 1;
				paint.fill(custom([room.x - r, room.y - 4, room.z - r, room.x + r, room.y + room.h + 7, room.z + r], (x, y, z) => (hypot((x - room.x) / r, (z - room.z) / r, max(0, y - room.y + 2) / (room.h + 8)) - 1) * r + D.noise(x / 6, y / 6, z / 6, land.seed) * 3 - 1), (x, y, z, depth) => land.pick(depth > -1.3 ? skin.top : skin.sub, x, y, z));
			},
			roof(land, room, paint) {
				for (let k = 0; k < 5; k++) {
					const a = k * 1.3 + room.x, r = room.rx + 2;
					paint.fill(limb([room.x + sin(a) * r, room.y + room.h - 1, room.z + cos(a) * r], [room.x + sin(a) * (r + 3), room.y + room.h + 8 + (k % 3) * 3, room.z + cos(a) * (r + 3)], 1.5, 0.4), land.type.theme.pillar);
				}
			},
		},
		tronco: {
			shape: 'circle', extra: 3,
			mass(land, room, paint) {
				land.rule.tree(land, paint, room.x, room.y, room.z, land.rng.fork(`tronco${room.id}`), room.zone, { r: room.rx + WALL + 1.5, tall: 34, roots: 8 });
			},
		},
		templo: {
			shape: 'rect', extra: 2,
			mass(land, room, paint) {
				const { theme } = land.type;
				for (let y = -4; y < 2; y++) for (let z = -room.foot; z <= room.foot; z++) for (let x = -room.foot; x <= room.foot; x++) if (max(abs(x), abs(z)) <= room.foot - max(0, y)) if (y < 0 || max(abs(x), abs(z)) > room.rx) paint.put(room.x + x, room.y + y, room.z + z, land.pick(theme.floor, room.x + x, y, room.z + z));
			},
			roof(land, room, paint, wall) {
				const { accent, pillar } = land.type.theme, r = room.rx + WALL;
				shell(land, room, paint, 14, (x, y, z) => ((y - room.y) % 3 === 2 ? accent : wall(x, y, z)), (d, rise) => d <= WALL - floor(rise / 3) * 2.4 && d > -3 - floor(rise / 3) * 2.4);
				for (let k = -r; k <= r; k += 4) for (const [x, z] of [[k, r + 1], [k, -r - 1], [r + 1, k], [-r - 1, k]]) for (let y = 0; y < room.h + 1; y++) paint.put(room.x + x, room.y + y, room.z + z, pillar);
			},
		},
		capela: {
			shape: 'rect',
			roof(land, room, paint, wall) {
				const { accent, pillar } = land.type.theme, r = room.rx + WALL;
				const burnt = (dx, dz) => D.noise((room.x + dx) / 6, 4, (room.z + dz) / 6, land.seed) > 0.62;
				const along = room.dir % 2 === 0;
				shell(land, room, paint, 16, (x, y, z) => ((y - room.y) % 5 === 0 ? pillar : land.pick(land.type.theme.roof, x, y, z)), (d, rise, dx, dz) => {
					const side = abs(along ? dz : dx), end = abs(along ? dx : dz), line = r + 1 - rise * 1.1;
					return end <= r && (abs(side - line) < 1.1 || (end > r - 2 && side < line)) && !burnt(dx, dz);
				});
				const [dx, dz] = D.DIRS[room.dir];
				const [tx, tz] = [room.x - dx * (r - 2), room.z - dz * (r - 2)];
				for (let y = room.h; y < room.h + 26; y++) for (let z = -3; z <= 3; z++) for (let x = -3; x <= 3; x++) {
					const ring = max(abs(x), abs(z)), wide = y < room.h + 17 ? 3 : 3 - (y - room.h - 17) * 0.4;
					if (ring <= wide && (ring > wide - 1 || y > room.h + 16)) paint.put(tx + x, room.y + y, tz + z, y > room.h + 16 ? accent : ring && (abs(x) < 1 || abs(z) < 1) && y > room.h + 11 && y < room.h + 15 ? 'air' : wall(tx + x, room.y + y, tz + z));
				}
			},
		},
		cabana: {
			shape: 'rect',
			wall: () => [['spruce_planks', 1]],
			roof(land, room, paint, wall) {
				const r = room.rx + WALL, along = room.dir % 2 === 0, slope = 1.25;
				const split = (dx, dz) => (along ? [abs(dz), abs(dx)] : [abs(dx), abs(dz)]);
				const over = (lift) => (d, rise, dx, dz) => {
					const [side, end] = split(dx, dz);
					return end <= r + 1 && abs(side * slope + rise - (r + 1) * slope - lift) < 0.9;
				};
				shell(land, room, paint, 20, wall, (d, rise, dx, dz) => {
					const [side, end] = split(dx, dz);
					return end <= r - 1 && end > r - 3 && side * slope + rise < (r + 1) * slope;
				});
				shell(land, room, paint, 20, 'spruce_planks', over(0));
				shell(land, room, paint, 20, 'snow_block', over(1.7));
				const top = room.y + room.h + 2 + (r + 1) * slope, at = (side, y, end) => (along ? [room.x + end, y, room.z + side] : [room.x + side, y, room.z + end]);
				for (const end of [-r - 1, r + 1]) for (const side of [-1, 1]) paint.fill(limb(at(side * 3, top - 4, end), at(-side * 3, top + 4, end), 0.8, 0.5), 'stripped_spruce_wood');
			},
		},
		iglu: {
			shape: 'circle', extra: 1,
			wall: () => [['snow_block', 5], ['packed_ice', 2]],
			roof(land, room, paint) {
				const r = room.rx + WALL + 1.5, low = room.y + room.h * 0.35, tall = room.h * 0.65 + 9;
				paint.fill(custom([room.x - r, room.y - 2, room.z - r, room.x + r + 1, low + tall, room.z + r + 1], (x, y, z) => (hypot(x - room.x - 0.5, z - room.z - 0.5) < room.rx + 1.5 && y < room.y + room.h + 2 ? 1 : (hypot((x - room.x - 0.5) / r, (z - room.z - 0.5) / r, max(0, y - low) / tall) - 1) * r)), (x, y, z) => {
					const course = floor(y / 3), turnAt = Math.atan2(z - room.z, x - room.x) * r + (course % 2) * 2.5;
					return y % 3 === 0 || floor(turnAt) % 5 === 0 ? 'packed_ice' : 'snow_block';
				});
			},
		},
		domo: {
			shape: 'circle', extra: 1,
			roof(land, room, paint, wall) {
				const { accent } = land.type.theme, r = room.rx + WALL + 1;
				paint.fill(custom([room.x - r, room.y + room.h + 1, room.z - r, room.x + r + 1, room.y + room.h + 12, room.z + r + 1], (x, y, z) => hypot((x - room.x - 0.5) / r, (z - room.z - 0.5) / r, (y - room.y - room.h) / 10) - 1), (x, y, z) => (round(Math.atan2(z - room.z, x - room.x) * 8 / PI * 2) % 4 === 0 ? accent : wall(x, y, z)));
				for (let k = 0; k < 8; k++) paint.fill(limb([room.x + sin(k / 8 * PI * 2) * r, room.y - 2, room.z + cos(k / 8 * PI * 2) * r], [room.x + sin(k / 8 * PI * 2) * r, room.y + room.h + 3, room.z + cos(k / 8 * PI * 2) * r], 1.3, 1), accent);
			},
		},
		orgao: {
			shape: 'circle', extra: 3,
			mass(land, room, paint) {
				const { theme } = land.type, r = room.foot;
				paint.fill(ball(room.x, room.y + room.h * 0.35, room.z, r, room.h + 3, r), from(land, theme.wall));
				for (let k = 0; k < 7; k++) {
					const a = k / 7 * PI * 2 + 0.4, p = (up, out) => [room.x + sin(a) * out, room.y + up, room.z + cos(a) * out];
					paint.fill(tube([p(-3, r + 1), p(6, r + 1.5), p(room.h + 2, r * 0.72), p(room.h + 5, 2)], [1.4, 1.5, 1.2, 0.8], 5), 'bone_block');
				}
				paint.fill(tube([[room.x, room.y + room.h + 2, room.z], [room.x + 4, room.y + room.h + 12, room.z - 3], [room.x - 2, room.y + room.h + 30, room.z + 4]], [3, 2, 2.6], 6), from(land, theme.ceil));
			},
		},
	});

	// Plantas e ruínas

	/** Árvore colossal: tronco largo, raízes que saem do chão e copa em nuvens. */
	function giant(paint, x, y, z, rng, { log, bark = log, leaves, tall = 34, r = 2.6, roots = 5, lean = 3, crown = 7, patch = null }) {
		const wood = (a, b, c) => (D.noise(a / 3, b / 9, c / 3, 5) > 0.6 ? bark : log);
		const top = [x + rng.range(-lean, lean), y + tall, z + rng.range(-lean, lean)];
		paint.fill(limb([x, y - 2, z], [x, y + 9, z], r * 1.15, r), wood);
		paint.fill(limb([x, y + 8, z], top, r, max(1, r * 0.55)), wood);
		for (let k = 0; k < roots; k++) {
			const a = (k + rng.range(0, 0.7)) / roots * PI * 2, long = min(r * rng.range(1.9, 2.7) + 1, r + 5.5), thick = min(r, 4), high = min(r * 1.6 + 1, 9);
			paint.fill(tube([[x + sin(a) * r * 0.75, y + high, z + cos(a) * r * 0.75], [x + sin(a) * (r + long) * 0.5, y + high * 0.36, z + cos(a) * (r + long) * 0.5], [x + sin(a) * long, y - 2, z + cos(a) * long]], [thick * 0.45 + 0.3, thick * 0.34 + 0.2, 0.5], 3), wood);
		}
		const count = rng.int(4, 6);
		for (let k = 0; k < count; k++) {
			const a = (k + rng.range(0, 0.6)) / count * PI * 2, out = k ? crown * rng.range(0.7, 1.15) : 0, up = rng.range(0.66, 0.95);
			const stem = mix([x, y + 8, z], top, up), tip = [stem[0] + sin(a) * out, y + tall * up + rng.range(2, 6), stem[2] + cos(a) * out];
			paint.fill(limb(stem, tip, max(0.9, r * 0.38), 0.6), log);
			if (!leaves) {
				paint.fill(limb(tip, [tip[0] + sin(a + 0.7) * 5, tip[1] + 4, tip[2] + cos(a + 0.7) * 5], 0.7, 0.3), log);
				continue;
			}
			const w = crown * rng.range(0.62, 0.9);
			paint.fill(ball(tip[0], tip[1] + 1, tip[2], w, w * 0.5, w), (a1, b, c, depth) => (depth > -2.4 && D.cellNoise(a1, b, c, 9) < 0.9 && paint.get(a1, b, c) === 'air' ? (patch && D.noise(a1 / 4, b / 4, c / 4, 6) > 0.62 ? patch : leaves) : null));
		}
	}

	function small(paint, x, y, z, rng, log, leaves) {
		const tall = rng.int(4, 8);
		if (leaves) paint.fill(ball(x + 0.5, y + tall, z + 0.5, 2.8, 2.3, 2.8), (a, b, c) => (D.cellNoise(a, b, c, 9) < 0.92 && paint.get(a, b, c) === 'air' ? leaves : null));
		for (let h = 0; h < tall; h++) paint.put(x, y + h, z, log);
		if (!leaves) for (const [dx, dz] of rng.shuffle(D.DIRS).slice(0, 2)) for (let h = 1; h < 4; h++) paint.put(x + dx * h, y + tall - 3 + (h >> 1), z + dz * h, log);
	}

	const spike = (paint, x, y, z, rng, material, tall, r = 1.6) => paint.fill(limb([x, y - 2, z], [x + rng.range(-3, 3), y + tall, z + rng.range(-3, 3)], r, 0.35), material);

	const lamp = (post, light) => (paint, x, y, z) => {
		for (let h = 0; h < 3; h++) paint.put(x, y + h, z, post);
		paint.put(x, y + 3, z, light);
	};

	/** Fogueira baixa: na serra, é o abrigo de quem está na estrada. */
	const brazier = (paint, x, y, z) => {
		paint.put(x, y, z, 'cobblestone');
		paint.put(x, y + 1, z, 'campfire');
	};

	/** Casa queimada: paredes com janelas, telhado com buracos e porta sempre aberta. */
	function house(land, paint, x, y, z, rng, { wall, beam, roof, floors = 1 }) {
		const w = rng.int(3, 4), d = rng.int(3, 5), high = floors * 4 + 1, door = rng.int(0, 3), burnt = rng.range(0.4, 0.62);
		for (let dz = -d; dz <= d; dz++) for (let dx = -w; dx <= w; dx++) {
			const edge = abs(dx) === w || abs(dz) === d, corner = abs(dx) === w && abs(dz) === d;
			const ruin = D.noise((x + dx) / 4, 2, (z + dz) / 4, land.seed + 3);
			for (let h = -4; h <= high; h++) {
				let id = null;
				if (h < 0) id = 'cobblestone';
				else if (corner) id = beam;
				else if (edge && h < high && ruin * high * 1.7 > h - 0.5) id = h % 4 === 2 && (dx + dz) % 2 === 0 ? 'air' : land.pick(wall, x + dx, y + h, z + dz);
				else if (!edge && h && h % 4 === 0 && ruin > 0.45) id = beam;
				if (h >= 0 && h < 3 && edge && !corner && (door % 2 ? dx === 0 && Math.sign(dz) === (door > 1 ? 1 : -1) : dz === 0 && Math.sign(dx) === (door > 1 ? 1 : -1))) id = 'air';
				if (id) paint.put(x + dx, y + h, z + dz, id);
			}
			const line = w + 1 - abs(dx);
			if (ruin > burnt) paint.put(x + dx, y + high + line - 1, z + dz, roof);
			if (abs(dz) === d && ruin > burnt - 0.15) for (let h = high; h < high + line - 1; h++) paint.put(x + dx, y + h, z + dz, land.pick(wall, x + dx, y + h, z + dz));
		}
		if (rng.chance(0.5)) paint.put(x + 1, y, z + 1, 'campfire');
	}

	/** Coluna de rocha facetada, alta o bastante para esconder um jogador. */
	function basalt(paint, x, y, z, rng, id = 'basalt') {
		for (let k = 0; k < rng.int(3, 6); k++) {
			const dx = rng.int(-1, 1), dz = rng.int(-1, 1), tall = rng.int(3, 9);
			for (let h = -2; h < tall; h++) paint.put(x + dx, y + h, z + dz, h === tall - 1 ? 'smooth_basalt' : id);
		}
	}

	const RIB = grade(['packed_mud', 'dripstone_block', 'white_terracotta', 'bone_block', 'bone_block', 'calcite'], 0, 40, { seed: 7, patch: 5, weight: 0.75 });
	const rib = (paint, x, y, z, along, wide, high, r = 1.7) => {
		for (const side of [-1, 1]) {
			const p = (out, up) => (along ? [x, y + up, z + side * out] : [x + side * out, y + up, z]);
			paint.fill(tube([p(wide * 0.8, -3), p(wide * 1.05, high * 0.4), p(wide * 0.7, high * 0.85), p(wide * 0.1, high)], [r, r * 1.05, r * 0.8, r * 0.5], 6), RIB);
		}
	};

	Object.assign(D.VastMarks, {
		troncoCaido(land, m, paint) {
			const a = land.rng.fork('caido').range(0, PI), [s, c] = [sin(a), cos(a)], out = m.foot;
			const lie = [[m.x - s * out, m.y + 4, m.z - c * out], [m.x + s * out, m.y + 4.5, m.z + c * out]];
			paint.fill(cut(limb(...lie, 5.6, 4.6), limb(mix(lie[1], lie[0], 1.3), mix(lie[0], lie[1], 1.3), 4, 3.4)), (x, y, z) => (y > m.y + 7 && D.cellNoise(x, y, z, 2) < 0.6 ? 'moss_block' : D.noise(x / 3, y / 3, z / 3, 8) > 0.6 ? 'mossy_cobblestone' : 'dark_oak_wood'));
			for (let t = -out; t <= out; t++) for (let w = -2; w <= 2; w++) paint.put(round(m.x + s * t + c * w), m.y - 1, round(m.z + c * t - s * w), 'rooted_dirt');
		},
		cogumelos(land, m, paint) {
			const rng = land.rng.fork('roda');
			for (let k = 0; k < 7; k++) {
				const a = k / 7 * PI * 2, x = m.x + sin(a) * (m.foot - 2), z = m.z + cos(a) * (m.foot - 2), tall = rng.int(12, 22), cap = rng.range(4, 6.5);
				paint.fill(limb([x, m.y - 2, z], [x + rng.range(-2, 2), m.y + tall, z + rng.range(-2, 2)], 1.4, 1), 'mushroom_stem');
				paint.fill(cut(ball(x, m.y + tall - 1, z, cap, cap * 0.6, cap), slab(x - 9, m.y, z - 9, x + 9, m.y + tall - 1, z + 9)), k % 2 ? 'red_mushroom_block' : 'brown_mushroom_block');
				paint.put(round(x), m.y + tall - 2, round(z + 2), 'shroomlight');
			}
		},
		gaiolas(land, m, paint) {
			const rng = land.rng.fork('gaiolas');
			giant(paint, m.x, m.y, m.z, rng, { log: 'pale_oak_wood', bark: 'stripped_pale_oak_wood', leaves: null, tall: 28, r: 3.4, crown: 11, roots: 7 });
			for (let k = 0; k < 6; k++) {
				const a = k / 6 * PI * 2 + 0.3, x = round(m.x + sin(a) * 7), z = round(m.z + cos(a) * 7), y = m.y + rng.int(6, 13);
				for (let h = 0; h < 4; h++) for (let dz = -1; dz <= 1; dz++) for (let dx = -1; dx <= 1; dx++) if (h === 0 || h === 3) paint.put(x + dx, y + h, z + dz, 'dark_oak_planks'); else if (dx || dz) paint.put(x + dx, y + h, z + dz, 'iron_bars');
				paint.put(x, y + 1, z, k % 2 ? 'skeleton_skull' : 'soul_lantern');
				for (let h = 4; y + h < m.y + 25; h++) paint.put(x, y + h, z, 'iron_chain');
			}
		},
		dedo(land, m, paint) {
			const a = land.rng.fork('dedo').range(0, PI * 2), p = (out, up) => [m.x + sin(a) * out, m.y + up, m.z + cos(a) * out];
			const skin = cracked(grade(['obsidian', 'blackstone', 'polished_blackstone', 'deepslate_tiles', 'cobbled_deepslate'], 0, 30, { seed: 4, weight: 0.8 }), 'crying_obsidian', { seed: 6, scale: 8, width: 0.02 });
			paint.fill(melt(2, limb(p(-11, 2), p(-6, 15), 4, 3.6), ball(...p(-5, 17), 4.6), limb(p(-5, 17), p(6, 12), 3.6, 3)), skin);
			paint.fill(limb(p(4, 13), p(11, -2), 2.8, 0.4), (x, y, z) => (D.noise(x / 3, y / 3, z / 3, 3) > 0.5 ? 'amethyst_block' : 'purpur_block'));
		},
		monolitos(land, m, paint) {
			const rng = land.rng.fork('monolitos');
			for (let k = 0; k < 6; k++) {
				const a = k / 6 * PI * 2, x = m.x + sin(a) * (m.foot - 3), z = m.z + cos(a) * (m.foot - 3), up = rng.int(-2, 6), tall = rng.int(9, 17);
				paint.fill(custom([x - 3, m.y + up, z - 3, x + 3, m.y + up + tall, z + 3], (px, py, pz) => max(abs(px - x), abs(pz - z)) - 1.9 + abs((py - m.y - up) / tall - 0.5) * 1.6), (px, py, pz) => (D.cellNoise(px, py, pz, 5) < 0.08 ? 'crying_obsidian' : D.noise(px / 3, py / 3, pz / 3, 9) > 0.55 ? 'chiseled_deepslate' : 'polished_deepslate'));
			}
			paint.fill(ball(m.x, m.y + 13, m.z, 3), 'amethyst_block');
			paint.fill(ball(m.x, m.y + 13, m.z, 1.4), 'crying_obsidian');
		},
		olhoMorto(land, m, paint) {
			paint.fill(ball(m.x, m.y + 5, m.z, 10), (x, y, z) => {
				const [a, b, c] = [x - m.x, y - m.y - 7, z - m.z], front = hypot(a, b);
				if (c > 4 && front < 3) return 'black_concrete';
				if (c > 3 && front < 6) return D.noise(x / 2, y / 2, z / 2, 4) > 0.5 ? 'gray_terracotta' : 'brown_terracotta';
				return abs(D.noise(x / 6, y / 6, z / 6, 3) - 0.5) < 0.05 ? 'nether_wart_block' : D.cellNoise(x, y, z, 2) < 0.6 ? 'calcite' : 'bone_block';
			});
			for (let k = 0; k < 5; k++) paint.fill(tube([[m.x + sin(k * 1.3 + 2.5) * 9, m.y + 4, m.z + cos(k * 1.3 + 2.5) * 9], [m.x + sin(k * 1.3 + 2.5) * 12, m.y + 10, m.z + cos(k * 1.3 + 2.5) * 12], [m.x + sin(k * 1.3 + 2.5) * 11, m.y + 17, m.z + cos(k * 1.3 + 2.5) * 11]], [1.8, 1.3, 0.4], 4), 'blackstone');
		},
		chifres(land, m, paint) {
			for (let k = 0; k < 7; k++) {
				const a = k / 7 * PI * 2, p = (out, up) => [m.x + sin(a) * out, m.y + up, m.z + cos(a) * out];
				paint.fill(tube([p(m.foot - 3, -3), p(m.foot - 1, 8), p(m.foot - 4, 17), p(3, 22)], [2.4, 2, 1.4, 0.4], 5), cracked(() => 'blackstone', 'magma_block', { seed: k, scale: 7, width: 0.02 }));
			}
			for (let h = 6; h < 22; h++) paint.put(m.x, m.y + h, m.z, 'iron_chain');
			paint.fill(ball(m.x, m.y + 5, m.z, 2.2, 1.8, 2.2), 'gilded_blackstone');
			paint.fill(ball(m.x, m.y + 5, m.z, 1), 'magma_block');
		},
		muralha(land, m, paint) {
			const a = land.rng.fork('muralha').int(0, 1);
			for (let t = -m.foot; t <= m.foot; t++) for (let w = -1; w <= 1; w++) {
				const top = 5 + D.noise(t / 5, 1, m.x, land.seed) * 13;
				if (abs(t) < 3) for (let h = 7; h < top; h++) paint.put(m.x + (a ? t : w), m.y + h, m.z + (a ? w : t), 'polished_blackstone_bricks');
				else for (let h = -2; h < top; h++) paint.put(m.x + (a ? t : w), m.y + h, m.z + (a ? w : t), h % 5 === 0 ? 'gilded_blackstone' : 'polished_blackstone_bricks');
			}
		},
		catedral(land, m, paint) {
			const wall = from(land, [['stone_bricks', 4], ['cracked_stone_bricks', 3], ['cobbled_deepslate', 2]]), w = 7, d = m.foot - 1;
			for (let dz = -d; dz <= d; dz++) for (let dx = -w; dx <= w; dx++) {
				const ruin = D.noise((m.x + dx) / 6, 3, (m.z + dz) / 6, land.seed), side = abs(dx) === w, end = dz === -d;
				paint.put(m.x + dx, m.y - 1, m.z + dz, (dx + dz) % 2 ? 'polished_deepslate' : 'polished_andesite');
				if (!side && !end) continue;
				const top = 8 + ruin * 17;
				for (let h = -3; h < top; h++) {
					const arch = side ? abs(((dz + 40) % 6) - 3) < 1.6 && h > 3 && h < 12 : hypot(dx, h - 14) < 4;
					if (!arch && !(side && h < 4 && h >= 0 && (dz + 40) % 12 === 3)) paint.put(m.x + dx, m.y + h, m.z + dz, wall(m.x + dx, m.y + h, m.z + dz));
					else if (end) paint.put(m.x + dx, m.y + h, m.z + dz, (abs(dx) + h) % 3 ? 'red_stained_glass' : 'orange_stained_glass');
				}
				if (side && (dz + 40) % 6 === 0) for (let k = 1; k < 5; k++) for (let h = -3; h < 15 - k * 3; h++) paint.put(m.x + dx + Math.sign(dx) * k, m.y + h, m.z + dz, 'deepslate_bricks');
			}
			paint.put(m.x, m.y, m.z - d + 3, 'chiseled_deepslate');
			paint.put(m.x, m.y + 1, m.z - d + 3, 'fire');
		},
		torrePartida(land, m, paint) {
			const wall = from(land, [['deepslate_bricks', 4], ['cracked_deepslate_bricks', 3], ['cobbled_deepslate', 2]]);
			paint.fill(custom([m.x - 7, m.y - 3, m.z - 7, m.x + 7, m.y + 34, m.z + 7], (x, y, z) => {
				const r = hypot(x - m.x, z - m.z), top = 15 + (x - m.x) * 1.8 + D.noise(x, 2, z, 3) * 5;
				const window = y > m.y + 6 && floor((y - m.y) / 7) % 2 && abs(x - m.x) < 1.2;
				return window || (y < m.y + 4 && y > m.y && abs(z - m.z) < 1.6) ? 1 : max(abs(r - 5.4) - 1.2, y - m.y - top);
			}), wall);
			paint.fill(limb([m.x - 5, m.y + 1, m.z - 6], [m.x - 1, m.y + 3, m.z + 8], 2.2), wall);
		},
		estatua(land, m, paint) {
			const stone = from(land, [['polished_andesite', 4], ['stone', 2], ['andesite', 2]]), [x, y, z] = [m.x + 0.5, m.y, m.z + 0.5];
			paint.fill(slab(x - 5, y - 2, z - 5, x + 5, y + 2, z + 5), 'polished_deepslate');
			paint.fill(melt(1.5, limb([x - 2, y + 2, z], [x - 1.6, y + 9, z], 1.8), limb([x + 2, y + 2, z], [x + 1.6, y + 9, z], 1.8), limb([x, y + 9, z], [x, y + 17, z], 3, 3.6), limb([x - 4, y + 17, z], [x + 4, y + 17, z], 1.8), limb([x + 4.5, y + 17, z], [x + 4, y + 11, z + 4], 1.4)), stone);
			paint.fill(limb([x + 4, y + 2, z + 5], [x + 4, y + 23, z + 5], 0.9, 0.6), 'iron_block');
			paint.fill(limb([x - 3, y + 2, z + 7], [x - 1, y + 3, z + 7], 2.3), stone);
		},
		costelas(land, m, paint) {
			for (let k = -2; k <= 2; k++) rib(paint, m.x, m.y, m.z + k * 5, false, 11, 19 - abs(k), 1.8);
			paint.fill(limb([m.x, m.y + 20, m.z - 14], [m.x, m.y + 20, m.z + 14], 1.9), RIB);
		},
		coluna(land, m, paint) {
			for (let k = 0; k < 9; k++) {
				const y = m.y - 2 + k * 5, x = m.x + sin(k * 0.6) * 2, z = m.z + cos(k * 0.6) * 2;
				paint.fill(ball(x, y, z, 5, 2.6, 5), RIB);
				for (const s of [-1, 1]) paint.fill(limb([x + s * 4, y, z], [x + s * 9, y + 3, z - 2], 1.5, 0.4), 'bone_block');
				paint.fill(limb([x, y, z - 4], [x, y - 1, z - 10], 1.6, 0.4), 'bone_block');
			}
		},
		dentes(land, m, paint) {
			for (let k = 0; k < 11; k++) {
				const a = k / 11 * PI * 2, x = m.x + sin(a) * (m.foot - 2), z = m.z + cos(a) * (m.foot - 2);
				paint.fill(limb([x, m.y - 3, z], [m.x + sin(a) * (m.foot - 5), m.y + 9 + (k % 3) * 3, m.z + cos(a) * (m.foot - 5)], 2.1, 0.4), k % 4 ? 'calcite' : 'bone_block');
			}
			paint.fill(ball(m.x, m.y - 1, m.z, 4, 1.6, 4), 'magma_block');
		},
		navio(land, m, paint) {
			const along = land.rng.fork('navio').chance(0.5), wood = from(land, [['spruce_planks', 4], ['dark_oak_planks', 3], ['mossy_cobblestone', 1]]), d = m.foot;
			const at = (a, w) => (along ? [m.x + a, m.z + w] : [m.x + w, m.z + a]);
			for (let a = -d; a <= d; a++) for (let w = -6; w <= 6; w++) for (let h = -2; h < 11; h++) {
				const wide = 5.6 * Math.sqrt(max(0, 1 - (a / (d + 0.5)) ** 4)) * min(1, 0.45 + h * 0.09), hole = D.noise(a / 4, h / 4, w > 0 ? 2 : 9, land.seed) > 0.66;
				const [x, z] = at(a, w), tilt = round(w * 0.25);
				if (abs(w) > wide || hole) continue;
				if (abs(w) > wide - 1.2 || h === 6 || (h < 0)) paint.put(x, m.y + h + tilt, z, wood(x, m.y + h, z));
			}
			for (const [a, tall] of [[-5, 16], [4, 21]]) {
				const [x, z] = at(a, 0);
				paint.fill(limb([x, m.y, z], [x + 3, m.y + tall, z + 3], 0.9, 0.7), 'stripped_spruce_wood');
				paint.fill(limb([x - 4, m.y + tall - 5, z - 4], [x + 8, m.y + tall - 6, z + 6], 0.6), 'stripped_spruce_wood');
			}
		},
		salao(land, m, paint) {
			const along = land.rng.fork('salao').chance(0.5), d = m.foot - 1;
			const at = (side, y, end) => (along ? [m.x + end, m.y + y, m.z + side] : [m.x + side, m.y + y, m.z + end]);
			for (let end = -d; end <= d; end++) for (let side = -8; side <= 8; side++) {
				const top = round(15 - abs(side) * 1.7), hole = D.noise(end / 5, 3, side / 5 + 9, land.seed) > 0.56;
				if (abs(side) < 7) paint.put(...at(side, -1, end), abs(side) < 2 ? 'cobblestone' : 'spruce_planks');
				if (top < 0 || hole) continue;
				for (let h = 0; h < 2; h++) paint.put(...at(side, top - h, end), 'spruce_planks');
				paint.put(...at(side, top + 1, end), 'snow_block');
			}
			for (let end = -d; end <= d; end += 7) for (const side of [-1, 1]) paint.fill(limb(at(side * 9, -2, end), at(-side * 2, 18.5, end), 0.8), 'stripped_spruce_wood');
			for (const end of [-7, 0, 7]) paint.put(...at(0, 0, end), 'campfire');
		},
		mamute(land, m, paint) {
			const a = land.rng.fork('mamute').int(0, 1), p = (end, up, side = 0) => (a ? [m.x + end, m.y + up, m.z + side] : [m.x + side, m.y + up, m.z + end]);
			for (let z = -m.foot; z <= m.foot; z++) for (let x = -m.foot; x <= m.foot; x++) if (hypot(x, z) < m.foot - D.noise(x / 3, 1, z / 3, land.seed) * 3) paint.put(m.x + x, m.y - 1, m.z + z, D.noise(x / 4, 2, z / 4, land.seed) > 0.55 ? 'blue_ice' : 'packed_ice');
			for (let k = -2; k <= 1; k++) rib(paint, ...[p(k * 4, 0)[0], m.y, p(k * 4, 0)[2]], !!a, 7 - abs(k) * 0.5, 13, 1.2);
			paint.fill(tube([p(-11, 4), p(-6, 13), p(4, 14), p(9, 11)], [0.8, 1.7, 1.8, 1.8], 6), RIB);
			paint.fill(cut(melt(2, ball(...p(11, 9), 4.6), limb(p(12, 7), p(14, 3), 2.6, 1.8)), ball(...p(13.4, 9.6, 2.6), 1.5), ball(...p(13.4, 9.6, -2.6), 1.5)), RIB);
			for (const side of [-1, 1]) paint.fill(tube([p(13, 5, side * 2), p(18, 1, side * 5), p(22, 5, side * 5), p(21, 11, side * 2.5)], [1.5, 1.4, 1.1, 0.4], 6), 'bone_block');
		},
		runas(land, m, paint) {
			const stone = from(land, [['stone', 4], ['andesite', 2], ['cobblestone', 1]]);
			for (let k = 0; k < 7; k++) {
				const a = k / 7 * PI * 2 + 0.2, [s, c] = [sin(a), cos(a)], x = m.x + s * (m.foot - 2.5), z = m.z + c * (m.foot - 2.5), tall = 7 + (k * 5) % 4;
				paint.fill(limb([x, m.y - 3, z], [x - s, m.y + tall, z - c], 1.9, 1.4), stone);
				paint.put(round(x - s), m.y + tall + 1, round(z - c), 'snow_block');
				for (let h = 2; h < tall - 1; h += h % 2 ? 1 : 2) paint.put(round(x - s * 2.1), m.y + h, round(z - c * 2.1), 'sea_lantern');
			}
			paint.fill(slab(m.x - 2, m.y - 1, m.z - 2, m.x + 3, m.y + 1, m.z + 3), 'polished_andesite');
			for (const [x, z] of [[-2, -2], [2, 2], [-2, 2], [2, -2]]) paint.put(m.x + x, m.y + 1, m.z + z, 'skeleton_skull');
			paint.put(m.x, m.y + 1, m.z, 'campfire');
		},
		baleia(land, m, paint) {
			const along = land.rng.fork('baleia').chance(0.5), d = m.foot, p = (a, up) => (along ? [m.x + a, m.y + up, m.z] : [m.x, m.y + up, m.z + a]);
			paint.fill(tube([p(-d - 3, 2), p(-d * 0.4, 13), p(d * 0.5, 13), p(d, 8)], [0.8, 1.8, 2.2, 2.4], 7), RIB);
			for (let k = -2; k <= 3; k++) rib(paint, ...[p(k * 3.6, 0)[0], m.y, p(k * 3.6, 0)[2]], along, 7.5 - abs(k - 0.5) * 0.8, 13, 1.2);
			paint.fill(cut(ball(...p(d - 1, 5), along ? 7 : 5, 4.6, along ? 5 : 7), ball(...p(d - 2, 5), along ? 5 : 3.4, 3, along ? 3.4 : 5)), RIB);
		},
		colunas(land, m, paint) {
			const rng = land.rng.fork('colunas'), { theme } = land.type;
			for (let z = -m.foot + 2; z <= m.foot - 2; z++) for (let x = -m.foot + 2; x <= m.foot - 2; x++) paint.put(m.x + x, m.y - 1, m.z + z, (x + z) % 4 ? 'prismarine_bricks' : 'dark_prismarine');
			for (let z = -8; z <= 8; z += 4) for (const x of [-7, 7]) {
				const tall = rng.int(4, 15);
				paint.fill(limb([m.x + x, m.y, m.z + z], [m.x + x, m.y + tall, m.z + z], 1.3), theme.pillar);
				if (tall > 11) paint.fill(slab(m.x + x - 2, m.y + tall, m.z + z - 2, m.x + x + 3, m.y + tall + 2, m.z + z + 3), theme.accent);
			}
			paint.fill(ball(m.x, m.y + 3, m.z, 3, 2.6, 3), 'dark_prismarine');
			paint.put(m.x, m.y + 6, m.z, 'sea_lantern');
		},
	});

	const tint = (list) => (n) => list[Math.floor(n * list.length * 0.999)];

	/** O que nasce em cada terra. */
	const Grow = {
		mata(land, paint) {
			const woods = [{ log: 'dark_oak_wood', leaves: 'dark_oak_leaves' }, { log: 'jungle_wood', bark: 'mossy_cobblestone', leaves: 'jungle_leaves', patch: 'moss_block' }, { log: 'pale_oak_wood', leaves: 'pale_oak_leaves' }];
			land.scatter('gigantes', 14, 5, (x, y, z, rng, k) => giant(paint, x, y, z, rng, { ...woods[k % 3], tall: rng.int(26, 40), r: rng.range(1.9, 3.1), crown: rng.range(6, 8.5) }), { rim: -8 });
			land.scatter('encosta', 12, 3, (x, y, z, rng, k, e) => (e > 5 && e < 20 ? giant(paint, x, y, z, rng, { ...woods[k % 3], tall: rng.int(15, 24), r: 1.6, crown: 6, roots: 3 }) : false), { rim: 22 });
			land.scatter('mudas', 7, 1.5, (x, y, z, rng, k) => (rng.chance(0.55) ? small(paint, x, y, z, rng, ['dark_oak_log', 'jungle_log', 'pale_oak_log'][k % 3], woods[k % 3].leaves) : rng.chance(0.4) ? paint.fill(ball(x, y, z, rng.range(1, 2.2), 1.3, rng.range(1, 2.2)), 'mossy_cobblestone') : false));
			const floor = [tint(['fern', 'short_grass', 'fern', 'brown_mushroom', 'leaf_litter']), tint(['fern', 'short_grass', 'red_mushroom', 'brown_mushroom', 'fern']), tint(['closed_eyeblossom', 'short_grass', 'open_eyeblossom', 'leaf_litter'])];
			land.carpet((x, y, z, k, patch, grain) => (patch > 0.42 && grain < 0.42 ? floor[k % 3](grain / 0.42) : null));
		},
		arrancada(land, paint) {
			land.scatter('mata', 9, 2.4, (x, y, z, rng, k) => (k % 3 === 0 ? (rng.chance(0.4) ? giant(paint, x, y, z, rng, { log: 'dark_oak_wood', leaves: rng.chance(0.6) ? 'dark_oak_leaves' : null, tall: rng.int(14, 23), r: 1.5, crown: 5.5, roots: 4 }) : small(paint, x, y, z, rng, 'dark_oak_log', 'oak_leaves')) : k % 3 === 1 ? spike(paint, x, y, z, rng, (a, b, c) => (D.cellNoise(a, b, c, 4) < 0.1 ? 'crying_obsidian' : 'obsidian'), rng.int(5, 15), rng.range(1.2, 2.4)) : rng.chance(0.5) ? small(paint, x, y, z, rng, 'dark_oak_log', null) : basalt(paint, x, y, z, rng, 'polished_deepslate')), { rim: -4 });
			// Pedaços que ainda sobem, para lembrar que a terra foi arrancada.
			land.scatter('soltas', 26, 0, (x, y, z, rng) => {
				const r = rng.range(3, 7), up = y + rng.int(17, 30);
				paint.fill(custom([x - r, up - r * 1.6, z - r, x + r, up + 1, z + r], (a, b, c) => hypot(a - x, c - z) - r * (1 + min(0, b - up) / (r * 1.6)) + D.noise(a / 2, b / 2, c / 2, 3) * 1.6), (a, b, c) => (b >= up ? 'grass_block' : b > up - 3 ? 'dirt' : 'stone'));
				if (r > 4.5) small(paint, x, up + 1, z, rng, 'dark_oak_log', 'oak_leaves');
				return false;
			}, { rim: 40, chance: 0.55 });
			land.carpet((x, y, z, k, patch, grain) => (k % 3 === 0 && patch > 0.4 && grain < 0.3 ? (grain < 0.03 ? 'allium' : 'short_grass') : k % 3 === 1 && grain < 0.012 ? 'amethyst_cluster' : k % 3 === 2 && patch > 0.55 && grain < 0.1 ? 'dead_bush' : null));
		},
		vale(land, paint) {
			land.scatter('abrigos', 9, 1.8, (x, y, z, rng, k) => (rng.chance(0.7) ? basalt(paint, x, y, z, rng, k % 2 ? 'basalt' : 'blackstone') : small(paint, x, y, z, rng, 'dark_oak_log', null)));
			land.scatter('espinhos', 19, 2.6, (x, y, z, rng) => spike(paint, x, y, z, rng, cracked(() => 'blackstone', 'magma_block', { seed: 3, scale: 6, width: 0.02 }), rng.int(9, 20), rng.range(1.8, 3)));
			land.scatter('cume', 13, 0, (x, y, z, rng, k, e) => (e > 6 ? spike(paint, x, y, z, rng, 'blackstone', rng.int(6, 18), 2.4) : false), { rim: 30 });
			land.carpet((x, y, z, k, patch, grain) => (grain < 0.01 ? 'fire' : patch > 0.62 && grain < 0.08 ? 'dead_bush' : null));
		},
		serra(land, paint) {
			land.scatter('pinheiros', 9, 2.6, (x, y, z, rng, k) => (rng.chance([0.85, 0.35, 0.5][k % 3]) ? pine(paint, x, y, z, rng.chance(0.3) ? rng.int(15, 22) : rng.int(7, 13)) : false), { rim: -4 });
			land.scatter('encosta', 11, 1.5, (x, y, z, rng, k, e) => (e > 5 && e < 22 ? pine(paint, x, y, z, rng.int(8, 14)) : false), { rim: 24, chance: 0.7 });
			land.scatter('pedras', 10, 2, (x, y, z, rng, k) => {
				if (k % 3 === 2 || rng.chance(0.3)) return spike(paint, x, y, z, rng, (a, b, c) => (D.noise(a / 3, b / 5, c / 3, 7) > 0.5 ? 'packed_ice' : 'blue_ice'), rng.int(5, k % 3 === 2 ? 17 : 9), rng.range(1.4, 2.6));
				const r = rng.range(1.6, 3);
				paint.fill(ball(x, y, z, r, r * 0.9, r), (a, b, c) => (b > y + r * 0.35 ? 'snow_block' : land.pick([['stone', 3], ['andesite', 2]], a, b, c)));
			});
			land.carpet((x, y, z, k, patch, grain) => (k % 3 === 0 && patch > 0.55 && grain < 0.08 ? (grain < 0.03 ? 'sweet_berry_bush' : 'fern') : null));
		},
		cidade(land, paint) {
			const kinds = [
				{ wall: [['spruce_planks', 3], ['cobblestone', 3], ['coal_block', 1]], beam: 'stripped_dark_oak_log', roof: 'dark_oak_planks' },
				{ wall: [['bricks', 4], ['cobblestone', 2], ['granite', 1]], beam: 'dark_oak_log', roof: 'deepslate_tiles', floors: 2 },
				{ wall: [['stone_bricks', 4], ['cracked_stone_bricks', 3], ['cobbled_deepslate', 2]], beam: 'deepslate_bricks', roof: 'deepslate_tiles', floors: 3 },
			];
			land.scatter('casas', 12, 5, (x, y, z, rng, k) => house(land, paint, x, y, z, rng, kinds[k % 3]), { rim: -6 });
			land.scatter('restos', 7, 1.2, (x, y, z, rng) => {
				if (rng.chance(0.3)) return small(paint, x, y, z, rng, 'dark_oak_log', null);
				paint.fill(ball(x, y - 0.4, z, rng.range(1, 2.4), rng.range(0.8, 1.8), rng.range(1, 2.4)), from(land, [['cobblestone', 3], ['gravel', 2], ['coal_block', 1], ['cracked_stone_bricks', 2]]));
				if (rng.chance(0.35)) paint.put(x, y + 1, z, 'fire');
			});
			land.scatter('torres', 17, 3, (x, y, z, rng, k, e) => (e > 5 && e < 13 ? void paint.fill(custom([x - 4, y - 8, z - 4, x + 4, y + 12, z + 4], (a, b, c) => max(abs(a - x), abs(c - z)) - 3.4 - (b > y + 9 ? 0.8 : 0)), (a, b, c) => (b > y + 10 && (a + c) % 2 ? null : land.pick([['deepslate_bricks', 3], ['cracked_deepslate_bricks', 1]], a, b, c))) : false), { rim: 16 });
			land.carpet((x, y, z, k, patch, grain) => (grain < 0.008 ? 'fire' : patch > 0.58 && grain < 0.12 ? 'dead_bush' : null));
		},
		corpo(land, paint) {
			land.scatter('tecido', 9, 2, (x, y, z, rng, k) => {
				if (k % 5 === 1) {
					const tall = rng.int(8, 18);
					paint.fill(tube([[x, y - 2, z], [x + rng.range(-2, 2), y + tall * 0.5, z], [x + rng.range(-4, 4), y + tall, z + rng.range(-4, 4)]], [1.6, 1, 0.8], 4), 'crimson_hyphae');
					for (let n = 0; n < 4; n++) paint.fill(ball(x + rng.range(-4, 4), y + tall + rng.range(-3, 3), z + rng.range(-4, 4), rng.range(1.8, 3.2)), (a, b, c) => (paint.get(a, b, c) === 'air' ? (D.cellNoise(a, b, c, 4) < 0.05 ? 'shroomlight' : D.noise(a / 3, b / 3, c / 3, 5) > 0.5 ? 'pink_terracotta' : 'red_terracotta') : null));
				} else if (k % 5 === 3) {
					paint.fill(tube([[x, y - 2, z], [x + rng.range(-3, 3), y + 14, z + rng.range(-3, 3)], [x + rng.range(-5, 5), y + 40, z + rng.range(-5, 5)]], [2.4, 1.1, 2.2], 6), RIB);
				} else if (rng.chance(0.5)) {
					paint.fill(tube([[x, y - 2, z], [x + rng.range(-2, 2), y + rng.int(5, 9), z + rng.range(-2, 2)], [x + rng.range(-5, 5), y + rng.int(6, 13), z + rng.range(-5, 5)]], [1.5, 1, 0.4], 4), k % 5 === 4 ? RIB : 'nether_wart_block');
				} else {
					paint.fill(ball(x, y, z, rng.range(1.4, 2.8), rng.range(1, 2), rng.range(1.4, 2.8)), 'red_nether_bricks');
				}
			}, { rim: -3 });
			land.scatter('arcos', 30, 0, (x, y, z, rng, k, e) => (e < -16 && k % 5 !== 3 ? void rib(paint, x, y, z, rng.chance(0.5), rng.range(13, 18), rng.range(22, 30), 2) : false), { rim: -12 });
			land.carpet((x, y, z, k, patch, grain) => (patch > 0.5 && grain < 0.16 ? (grain < 0.02 ? 'crimson_fungus' : 'crimson_roots') : null));
		},
		fundo(land, paint) {
			const CORAL = ['tube', 'brain', 'bubble', 'fire', 'horn'];
			land.scatter('jardim', 8, 1.8, (x, y, z, rng, k) => {
				if (k % 5 === 1) {
					const tall = rng.int(12, 30);
					for (let n = 0; n < 3; n++) {
						const [a, c] = [x + rng.int(-1, 1), z + rng.int(-1, 1)];
						for (let h = 0; h < tall - n * 4; h++) paint.put(a + round(sin(h * 0.35 + n) * 0.8), y + h, c, h % 9 === 8 ? 'verdant_froglight' : 'dried_kelp_block');
					}
				} else if (rng.chance(0.55)) {
					const kind = rng.pick(CORAL), tall = rng.int(3, 9), block = `${kind}_coral_block`;
					paint.fill(limb([x, y - 1, z], [x, y + tall, z], 1.1, 0.7), block);
					for (let n = 0; n < 4; n++) paint.fill(limb([x, y + tall * 0.6, z], [x + sin(n * 1.7) * 4, y + tall + 2, z + cos(n * 1.7) * 4], 0.9, 0.7), block);
				} else if (k % 5 === 2 || k % 5 === 0) {
					const tall = rng.int(3, 12);
					paint.fill(limb([x, y - 2, z], [x + rng.range(-1, 1), y + tall, z + rng.range(-1, 1)], 1.3), (a, b, c) => land.pick([['prismarine_bricks', 3], ['prismarine', 2], ['mossy_cobblestone', 1]], a, b, c));
				} else {
					paint.fill(limb([x, y - 2, z], [x, y + rng.int(4, 11), z], 2.4, 1), (a, b, c) => (D.cellNoise(a, b, c, 3) < 0.1 ? 'magma_block' : 'smooth_basalt'));
				}
			}, { rim: -3 });
			land.scatter('recife', 14, 0, (x, y, z, rng, k, e) => (e > 5 ? spike(paint, x, y, z, rng, 'dark_prismarine', rng.int(5, 12), 2.2) : false), { rim: 24 });
			land.carpet((x, y, z, k, patch, grain) => (patch > 0.48 && grain < 0.3 ? (grain < 0.05 ? `${CORAL[floor(grain * 99.9)]}_coral` : k % 5 === 4 ? null : 'seagrass') : null));
		},
	};

	const river = (deep, width = 0.035, scale = 38) => (land, x, z) => -deep * (1 - smooth(width * 0.55, width * 1.5, abs(D.noise(x / scale, 4, z / scale, land.seed + 9) - 0.5)));
	const wild = (land, paint, x, y, z, rng, k, options) => giant(paint, x, y, z, rng, { ...[{ log: 'dark_oak_wood', leaves: 'dark_oak_leaves' }, { log: 'jungle_wood', bark: 'mossy_cobblestone', leaves: 'jungle_leaves' }, { log: 'pale_oak_wood', leaves: 'pale_oak_leaves' }][k % 3], crown: 11, lean: 1, ...options });

	D.VastRules = {
		arrancada: {
			giant: { portal: 'epica', at: 'meio', up: 4 }, names: ['A Mata Puxada', 'A Terra Rasgada', 'As Pedras Soltas'], blocked: [[0.5, 0.5, 26]],
			mode: 'vazio', sky: 'open', areas: 3, cell: 150, radius: 69, places: 5, above: 26, below: 34, hills: 4, rise: 5, packs: 10, arena: 26,
			relief: (land, x, z, k) => (k % 3 === 1 ? -5 * (1 - smooth(1.2, 3.4, abs(((x + z * 0.7 + D.noise(x / 14, 1, z / 14, 5) * 8) % 27 + 27) % 27 - 13))) : 0),
			skin: [
				{ top: [['grass_block', 6], ['podzol', 2], ['coarse_dirt', 1]], sub: 'dirt', rock: [['stone', 5], ['andesite', 1], ['deepslate', 1]], road: [['dirt_path', 4], ['coarse_dirt', 2]] },
				{ top: [['obsidian', 2], ['blackstone', 3], ['coarse_dirt', 3], ['purple_terracotta', 1]], sub: [['blackstone', 3], ['obsidian', 1]], rock: [['deepslate', 4], ['obsidian', 2], ['crying_obsidian', 1]], road: [['gravel', 3], ['coarse_dirt', 2]] },
				{ top: [['coarse_dirt', 3], ['gravel', 2], ['podzol', 2]], sub: 'dirt', rock: [['deepslate', 3], ['stone', 3], ['tuff', 1]], road: [['polished_deepslate', 2], ['gravel', 3]] },
			],
			marks: [['monolitos', 11], ['dedo', 12], ['torrePartida', 9]], styles: [['ruina', 'toca'], ['torre', 'ruina'], ['ruina', 'torre']], post: lamp('polished_blackstone_wall', 'soul_lantern'), flame: 'soul_campfire', grow: Grow.arrancada,
		},
		mata: {
			giant: { portal: 'arvore', at: 'fundo', up: 9 }, names: ['Os Troncos Velhos', 'O Brejo dos Cogumelos', 'A Mata Pálida'],
			mode: 'vale', sky: 'open', areas: 3, cell: 154, radius: 71, places: 5, above: 36, hills: 5, rise: 3, tall: 20, jump: 11, deep: 2, liquid: 'water', packs: 11, arena: 24, relief: river(6),
			skin: [
				{ top: [['podzol', 4], ['moss_block', 3], ['coarse_dirt', 1]], sub: 'dirt', rock: 'stone', cliff: [['stone', 4], ['mossy_cobblestone', 3], ['tuff', 1]], peak: [['moss_block', 3], ['podzol', 2]], road: [['coarse_dirt', 3], ['rooted_dirt', 2], ['podzol', 1]] },
				{ top: [['moss_block', 5], ['mycelium', 2], ['podzol', 1]], sub: 'dirt', rock: 'stone', cliff: [['mossy_cobblestone', 4], ['stone', 3]], peak: 'moss_block', road: [['rooted_dirt', 3], ['coarse_dirt', 2]] },
				{ top: [['pale_moss_block', 5], ['podzol', 1], ['gravel', 1]], sub: 'dirt', rock: 'stone', cliff: [['tuff', 3], ['stone', 3], ['andesite', 2]], peak: 'pale_moss_block', road: [['gravel', 3], ['coarse_dirt', 1]] },
			],
			marks: [['troncoCaido', 13], ['cogumelos', 11], ['gaiolas', 10]], styles: [['tronco', 'toca'], ['tronco', 'ruina'], ['tronco', 'ruina']], post: lamp('dark_oak_fence', 'lantern'), postStep: 30, tree: wild, grow: Grow.mata,
		},
		serra: {
			giant: { portal: 'montanha', at: 'meio', up: 24 }, names: ['Os Pinheiros Enterrados', 'O Lago Parado', 'As Presas de Gelo'], blocked: [[0.5, 0.5, 34]],
			mode: 'vale', sky: 'open', areas: 3, cell: 154, radius: 71, places: 5, above: 40, hills: 6, rise: 4, tall: 22, jump: 12, deep: 2, liquid: 'packed_ice', packs: 10, arena: 26, relief: (land, x, z, k) => river(6, k % 3 === 1 ? 0.09 : 0.03)(land, x, z),
			skin: [
				{ top: [['snow_block', 8], ['packed_ice', 0.4]], sub: 'snow_block', rock: 'stone', cliff: [['stone', 5], ['andesite', 3], ['snow_block', 2]], peak: 'snow_block', road: [['gravel', 3], ['cobblestone', 2], ['snow_block', 1]] },
				{ top: [['snow_block', 6], ['packed_ice', 2]], sub: 'gravel', rock: 'stone', cliff: [['stone', 3], ['packed_ice', 3], ['snow_block', 2]], peak: 'snow_block', road: [['cobblestone', 3], ['snow_block', 2]] },
				{ top: [['snow_block', 4], ['packed_ice', 2], ['calcite', 1]], sub: 'packed_ice', rock: 'stone', cliff: [['packed_ice', 4], ['blue_ice', 2], ['stone', 3]], peak: 'snow_block', road: [['gravel', 2], ['stone', 3]] },
			],
			marks: [['salao', 15], ['mamute', 15], ['runas', 11]], styles: [['cabana', 'toca'], ['iglu', 'cabana'], ['toca', 'torre']], post: brazier, postStep: 22, grow: Grow.serra,
		},
		vale: {
			giant: { portal: 'lendaria', at: 'meio', up: 24 }, names: ['A Muralha', 'O Primeiro Olho', 'Os Chifres', 'O Cerco', 'O Olho Cego'],
			mode: 'vale', sky: 'open', areas: 5, cell: 142, radius: 65, places: 4, above: 42, hills: 4, rise: 2, tall: 22, deep: 2, liquid: 'lava', packs: 9, arena: 24, relief: river(6, 0.028), blocked: [[0.5, 0.5, 27]],
			skin: [{ top: [['gravel', 3], ['blackstone', 3], ['smooth_basalt', 3], ['gray_concrete_powder', 2]], sub: 'blackstone', rock: 'basalt', cliff: [['blackstone', 4], ['basalt', 3], ['smooth_basalt', 2], ['magma_block', 0.25]], road: [['polished_blackstone_bricks', 3], ['gravel', 2], ['cracked_polished_blackstone_bricks', 1]] }],
			marks: [['muralha', 10], ['olhoMorto', 12], ['chifres', 11], ['muralha', 10], ['olhoMorto', 12]], styles: [['torre', 'ruina'], ['templo', 'torre'], ['toca', 'torre']], post: lamp('polished_blackstone_wall', 'lantern'), grow: Grow.vale,
		},
		cidade: {
			giant: { portal: 'dragao', at: 'meio', up: 62 }, names: ['O Portão de Baixo', 'A Praça da Estátua', 'A Catedral', 'O Quartel', 'O Bairro Alto'],
			mode: 'vale', sky: 'open', areas: 5, cell: 142, radius: 65, places: 4, above: 38, hills: 2, bumps: 0.8, rise: 2, tall: 7, packs: 9, arena: 26,
			skin: [{ top: [['cobblestone', 3], ['gravel', 3], ['coarse_dirt', 3], ['gray_concrete_powder', 2]], sub: 'dirt', rock: 'stone', cliff: [['deepslate_bricks', 5], ['cracked_deepslate_bricks', 3], ['cobbled_deepslate', 2]], peak: 'polished_deepslate', road: [['cobblestone', 3], ['polished_andesite', 2], ['gravel', 1]] }],
			marks: [['torrePartida', 9], ['estatua', 9], ['catedral', 15], ['estatua', 9], ['catedral', 15]], styles: [['capela', 'ruina'], ['torre', 'capela'], ['ruina', 'torre']], post: lamp('cobblestone_wall', 'lantern'), grow: Grow.cidade,
		},
		corpo: {
			giant: { portal: 'mitica', at: 'arena', up: 20 }, names: ['As Costelas', 'Os Pulmões', 'O Estômago', 'A Medula', 'As Veias do Coração'],
			mode: 'corpo', sky: 'closed', areas: 5, cell: 150, radius: 69, places: 5, above: 24, hills: 5, rise: 3, tall: 26, deep: 2, liquid: 'lava', packs: 9, arena: 30, relief: (land, x, z, k) => river(k % 5 === 2 ? 7 : 5, k % 5 === 2 ? 0.075 : 0.022)(land, x, z),
			skin: [
				{ top: [['nether_wart_block', 3], ['red_terracotta', 3], ['netherrack', 2]], sub: 'netherrack', rock: 'netherrack', cliff: [['nether_wart_block', 4], ['red_terracotta', 3], ['netherrack', 2], ['magma_block', 0.3]], road: [['bone_block', 3], ['packed_mud', 2], ['red_nether_bricks', 1]] },
				{ top: [['crimson_nylium', 4], ['pink_terracotta', 2], ['red_terracotta', 2]], sub: 'netherrack', rock: 'netherrack', cliff: [['pink_terracotta', 3], ['red_terracotta', 3], ['nether_wart_block', 2]], road: [['bone_block', 2], ['packed_mud', 3]] },
				{ top: [['yellow_terracotta', 2], ['orange_terracotta', 3], ['red_terracotta', 2]], sub: 'orange_terracotta', rock: 'netherrack', cliff: [['orange_terracotta', 3], ['red_terracotta', 3], ['magma_block', 0.8]], road: [['bone_block', 3], ['dripstone_block', 2]] },
				{ top: [['packed_mud', 3], ['dripstone_block', 3], ['bone_block', 2]], sub: 'dripstone_block', rock: 'dripstone_block', cliff: [['bone_block', 3], ['white_terracotta', 3], ['dripstone_block', 3]], road: [['red_terracotta', 3], ['netherrack', 2]] },
				{ top: [['blackstone', 3], ['nether_wart_block', 3], ['magma_block', 0.5]], sub: 'blackstone', rock: 'blackstone', cliff: [['blackstone', 4], ['nether_wart_block', 3], ['magma_block', 0.7]], road: [['bone_block', 3], ['polished_blackstone', 2]] },
			],
			marks: [['costelas', 14], ['coluna', 10], ['dentes', 10], ['costelas', 14], ['coluna', 10]], styles: [['orgao', 'toca'], ['orgao'], ['orgao', 'domo'], ['domo', 'orgao'], ['orgao', 'torre']], post: lamp('bone_block', 'shroomlight'), flame: 'shroomlight', grow: Grow.corpo,
		},
		fundo: {
			giant: { portal: 'abissal', at: 'meio', up: -4 }, names: ['O Naufrágio', 'A Floresta de Algas', 'A Praça Afundada', 'O Cemitério de Baleias', 'A Beira do Abismo'], blocked: [[0.5, 0.5, 40]],
			mode: 'vale', sky: 'open', areas: 5, cell: 152, radius: 70, places: 5, above: 34, hills: 5, rise: 3, tall: 22, packs: 10, arena: 26, ceiling: 'water',
			skin: [
				{ top: [['sand', 5], ['gravel', 2], ['clay', 1]], sub: 'sandstone', rock: 'stone', cliff: [['prismarine', 3], ['dark_prismarine', 3], ['tuff', 2]], road: [['prismarine_bricks', 3], ['gravel', 2]] },
				{ top: [['moss_block', 3], ['sand', 3], ['gravel', 1]], sub: 'sandstone', rock: 'stone', cliff: [['dark_prismarine', 4], ['prismarine', 2]], road: [['prismarine_bricks', 3], ['sand', 1]] },
				{ top: [['sand', 3], ['prismarine', 2], ['gravel', 2]], sub: 'sandstone', rock: 'stone', cliff: [['prismarine_bricks', 3], ['dark_prismarine', 3], ['prismarine', 2]], road: [['dark_prismarine', 3], ['prismarine_bricks', 3]] },
				{ top: [['gravel', 4], ['clay', 2], ['tuff', 2]], sub: 'tuff', rock: 'deepslate', cliff: [['deepslate', 3], ['dark_prismarine', 3], ['tuff', 2]], road: [['prismarine_bricks', 3], ['gravel', 1]] },
				{ top: [['smooth_basalt', 3], ['blackstone', 3], ['sculk', 1]], sub: 'blackstone', rock: 'deepslate', cliff: [['deepslate', 4], ['blackstone', 3], ['sculk', 1]], road: [['dark_prismarine', 3], ['gravel', 1]] },
			],
			marks: [['navio', 15], ['baleia', 15], ['colunas', 12], ['navio', 15], ['baleia', 15]], styles: [['domo', 'templo'], ['domo', 'toca'], ['templo', 'domo'], ['templo', 'ruina'], ['torre', 'domo']], post: lamp('prismarine_wall', 'sea_lantern'), flame: 'sea_lantern', grow: Grow.fundo,
		},
	};

	D.VastTree = giant;
	D.VastRib = rib;
})();
