(function () {
	const D = globalThis.Dungeon;
	const { Volume, ball, limb, slab, custom, union, melt, cut, mirror, tube, grade, cracked, smooth, pine, times, move, turn, posed, visible } = D.PortalKit;
	const { ease, wave, look, pitch, awake, loose, blink, mouth, fly, walk, beat, strike } = D.PortalKit.factor;
	const { abs, hypot, sin, cos, max, min, floor, PI } = Math;

	const NIGHT = ['obsidian', 'blackstone', 'polished_blackstone', 'deepslate_tiles', 'polished_blackstone_bricks', 'cobbled_deepslate'];
	const BONE = ['packed_mud', 'dripstone_block', 'white_terracotta', 'smooth_sandstone', 'bone_block', 'bone_block', 'calcite'];
	const around = (list) => [0, 1, 2].map((i) => min(...list.map((c) => c[i]))).concat([0, 1, 2].map((i) => max(...list.map((c) => c[i]))));
	const boxOf = (shape, grow = 2) => shape.box.map((v, i) => (i < 3 ? floor(v) - grow : Math.ceil(v) + grow));

	/** As criaturas dos portais. A mesma que guarda a entrada aparece dentro da masmorra: `v` recebe a parte que não se mexe. */
	const Giants = D.Giants = {};

	Giants.garra = function (p, v) {
		const skin = cracked(grade(NIGHT, -8, 52, { seed: 17, patch: 5, weight: 0.8 }), 'crying_obsidian', { seed: 19, scale: 10, width: 0.02 });
		const nail = grade(['purpur_block', 'amethyst_block', 'amethyst_block', 'calcite'], 0, 12, { seed: 3, weight: 0.3 });

		// Dois ossos no antebraço, com tendões entre eles, e o pulso dobrado lá no alto.
		v.fill(tube([[-4, -10, -32], [-6, 12, -38], [-4, 32, -36], [-3, 44, -24], [-2, 44, -12]], [4.4, 3.6, 3.4, 4, 4.6]), skin);
		v.fill(tube([[5, -10, -30], [7, 12, -36], [5, 32, -35], [4, 45, -24], [3, 45, -12]], [3.8, 3, 3, 3.6, 4.6]), skin);
		for (let k = 0; k < 6; k++) v.fill(limb([-5, 2 + k * 6, -36], [6, 6 + k * 6, -35.4], 0.9), 'obsidian');
		v.fill(tube([[0, 48, -20], [0, 50, -26], [0, 55, -31]], [2.6, 1.6, 0.4]), nail);
		v.fill(melt(6, ball(0, 42, -7, 12.5, 4.8, 8.5), limb([-9.5, 41, 1], [9.5, 41, 1], 3.6), ball(-10, 40, -9, 5, 4.4, 5)), skin);
		for (const x of [-10, -3.6, 3.6, 10]) v.fill(limb([x * 0.7, 45, -8], [x, 44.5, 1], 1.3, 2), skin);

		const finger = (knuckle, joint, middle, tip, radius, lift, bend, side = 0) => {
			const upper = p.part(around([knuckle, joint]).map((c, i) => Math.round(c + (i < 3 ? -5 : 5))), { pivot: knuckle, pose: [[0, -lift, ease(0.3, 1)], [2, side, ease(0.3, 1)]] });
			upper.fill(melt(2, limb(knuckle, joint, radius * 1.15, radius), ball(...joint, radius * 1.5), ball(...knuckle, radius * 1.45)), skin);
			const lower = p.part(around([joint, middle, tip]).map((c, i) => Math.round(c + (i < 3 ? -5 : 5))), { parent: upper, pivot: joint, pose: [[0, -bend, ease(0.45, 1)]] });
			lower.fill(melt(2, limb(joint, middle, radius, radius * 0.86), ball(...middle, radius * 1.25), limb(middle, [0, 1, 2].map((i) => D.lerp(middle[i], tip[i], 0.45)), radius * 0.86, radius * 0.75)), skin);
			lower.fill(limb([0, 1, 2].map((i) => D.lerp(middle[i], tip[i], 0.42)), tip, radius * 0.95, 0.35), nail);
		};
		finger([-10, 41, 3], [-15, 38, 15], [-14, 18, 20], [-10, 0, 15], 2.5, 0.05, 0.12, -0.08);
		finger([-3.6, 42, 4], [-5, 41, 18], [-4.4, 20, 25], [-2.4, 0, 19], 2.7, 0.3, 0.75);
		finger([3.6, 42, 4], [5, 41, 18], [4.4, 20, 25], [2.4, 0, 19], 2.7, 0.24, 0.85);
		finger([10, 41, 3], [15, 37, 14], [14.4, 17, 18], [11, 0, 13], 2.4, 0.05, 0.12, 0.08);
		finger([-12, 39, -10], [-20, 28, -8], [-20, 14, -2], [-15, 0, 1], 2.7, 0.04, 0.05, -0.06);
	};

	Giants.olho = function (p, v) {
		const rock = cracked(grade(['blackstone', 'gilded_blackstone', 'polished_blackstone_bricks', 'blackstone', 'basalt', 'smooth_basalt'], -4, 66, { seed: 23, patch: 4, weight: 0.6 }), 'magma_block', { seed: 29, scale: 11, width: 0.016 });
		const cy = 21, R = 15;

		// Seis chifres seguram o olho pelas correntes.
		for (const [k, angle] of [0.95, 1.85, 2.72, -0.95, -1.85, -2.72].entries()) {
			const [s, c] = [sin(angle), cos(angle)], back = abs(angle) > 2 ? 1.12 : abs(angle) < 1 ? 0.86 : 1;
			v.fill(tube([[s * 25, -6, c * 25], [s * 33, 16, c * 33], [s * 31, 40 * back, c * 31], [s * 20, 57 * back, c * 20], [s * 9, 66 * back, c * 9]], [5, 4.4, 3.5, 2.2, 0.4], 9), rock);
			for (const [from, to] of [[[s * 32, 24, c * 32], [s * R, cy + 2, c * R]], [[s * 30, 40 * back, c * 30], [s * 9, cy + 11, c * 9]]]) {
				const long = hypot(...from.map((q, i) => q - to[i]));
				for (let t = 0; t < long; t += 1) {
					const [x, y, z] = from.map((q, i) => D.lerp(q, to[i], t / long) - (i === 1 ? sin(t / long * PI) * 3 : 0));
					const link = Math.floor(t) % 4;
					for (const w of link === 0 ? [0] : [-1, 1]) v.put(Math.floor(x + (k % 2 ? c * w : 0)), Math.floor(y + (k % 2 ? 0 : w)), Math.floor(z - (k % 2 ? s * w : 0)), 'iron_block');
				}
			}
		}

		const eye = p.part([-17, 3, -17, 17, 39, 17], { pivot: [0, cy, 0], pose: [[0, 1, pitch(0, cy, 0, 0.32), loose()], [1, 1, look(0, 0, 0.5), loose()]] });
		const pupil = custom([-5, 0, 6, 5, 60, 20], (x, y, z) => max(abs(x) - 4.1 * (1 - ((y - cy + 1) / 12.5) ** 2), abs(y - cy + 1) - 12.5, 10.5 - z));
		eye.fill(cut(ball(0, cy, 0, R), ball(0, cy, 0, R - 4), pupil), (x, y, z) => {
			const [a, b, c] = [x + 0.5, y + 0.5 - cy, z + 0.5];
			const spread = hypot(a, b) / 15, turnAt = Math.atan2(b, a);
			if (c < 0) return D.noise(x / 4, y / 4, z / 4, 41) > 0.52 ? 'red_terracotta' : 'white_terracotta';
			if (spread < 0.66) {
				const ray = D.noise(cos(turnAt) * 7 + 9, sin(turnAt) * 7 + 9, spread * 2.5, 43);
				if (spread > 0.6) return 'brown_terracotta';
				return spread > 0.5 ? (ray > 0.5 ? 'orange_terracotta' : 'brown_terracotta') : ray > 0.55 ? 'shroomlight' : ray > 0.4 ? 'orange_concrete' : 'orange_terracotta';
			}
			const vein = abs(D.noise(cos(turnAt) * 5 + 9, sin(turnAt) * 5 + 9, spread * 3, 47) - 0.5);
			return vein < 0.035 + (spread - 0.66) * 0.1 ? 'nether_wart_block' : D.cellNoise(x, y, z, 3) < 0.5 ? 'calcite' : 'bone_block';
		});
		p.rift({ at: [0, cy - 1, 11.6], size: [8.2, 25], shape: 'tear', parent: eye });

		const flesh = cracked(grade(['black_concrete', 'blackstone', 'polished_blackstone', 'nether_bricks', 'blackstone', 'smooth_basalt'], 2, 40, { seed: 37, patch: 4, weight: 0.7 }), 'magma_block', { seed: 53, scale: 8, width: 0.018 });
		for (const up of [1, -1]) {
			const lid = p.part([-22, up > 0 ? cy - 3 : cy - 20, -4, 22, up > 0 ? cy + 20 : cy + 3, 24], { pivot: [0, cy, 0], pose: [[0, up > 0 ? -0.84 : 0.88, ease(0.2, 0.85), blink()]] });
			lid.fill(custom([-17.5, up > 0 ? cy - 1 : cy - 18, -3, 17.5, up > 0 ? cy + 18 : cy + 1, 18], (x, y, z) => {
				const r = hypot(x, y - cy, z);
				return max(r - 17.2, 15.3 - r, -(y - cy) * up, -2 - z);
			}), flesh);
			for (let k = -4; k <= 4; k++) {
				const a = k * 0.27, [s, c] = [sin(a), cos(a)];
				lid.fill(tube([[s * 16.4, cy + up * 0.9, c * 16.4], [s * 19, cy + up * 0.4, c * 19], [s * 21, cy - up * 1.8, c * 21]], [1.2, 0.9, 0.35]), 'polished_blackstone');
			}
		}
		return rock;
	};

	/** Árvore morta com a boca no tronco: as duas metades da casca abrem para os lados. */
	Giants.arvore = function (p, v) {
		const bark = (x, y, z) => {
			const grain = D.noise(x / 2.2, y / 13, z / 2.2, 91);
			return grain > 0.6 ? 'stripped_dark_oak_wood' : grain > 0.44 ? 'spruce_wood' : D.noise(x / 5, y / 5, z / 5, 92) > 0.3 ? 'dark_oak_wood' : 'mud';
		};
		const trunk = melt(8, limb([0, -6, -12], [1, 26, -13], 13.5, 9.5), limb([1, 26, -13], [-3, 41, -16], 9.5, 6));
		v.fill(cut(trunk, ball(0, 11, -3, 8.2, 13, 13), ball(0, 11, 5, 8.8, 13.5, 11), mirror(ball(5, 31, -4.5, 2.7, 2, 3.4))), bark);
		for (let k = 0; k < 11; k++) {
			const a = 0.62 + k / 10 * (PI * 2 - 1.24), [s, c] = [sin(a), cos(a)], long = 27 + (k * 7) % 11;
			v.fill(tube([[s * 9, 9, -12 + c * 9], [s * 15, 6, -12 + c * 15], [s * 21, 3 + (k % 3) * 1.5, -12 + c * 21], [s * long, -4, -12 + c * long]], [3.4, 2.7, 2, 0.7], 6), bark);
		}
		for (const [a, high, out] of [[2.6, 61, 20], [-2.3, 58, 24], [1.4, 54, 28], [-1.25, 56, 27], [0.2, 60, 12]]) {
			const [s, c] = [sin(a), cos(a)], tip = [s * out - 2, high, -16 + c * out];
			v.fill(tube([[-3, 38, -16], [s * out * 0.35 - 2, 46, -16 + c * out * 0.35], [s * out * 0.8 - 2, high - 9, -16 + c * out * 0.8], tip], [4.6, 3.2, 2, 0.4], 7), bark);
			for (let n = 0; n < 3; n++) v.fill(limb([s * out * (0.5 + n * 0.16) - 2, high - 13 + n * 3, -16 + c * out * (0.5 + n * 0.16)], [s * out * (0.75 + n * 0.2) + c * (n - 1) * 9, high - 8 + n * 3, -16 + c * out * (0.75 + n * 0.2) - s * (n - 1) * 9], 1.1, 0.3), bark);
		}
		for (const side of [-1, 1]) {
			const flap = p.part([side < 0 ? -13 : -3, -3, -4, side < 0 ? 3 : 13, 27, 12], { pivot: [side * 9.5, 0, -1], pose: [[1, side * 1.7, ease(0.4, 1)]] });
			flap.fill(custom([side < 0 ? -11 : 0, -2, -1, side < 0 ? 0 : 11, 26, 10], (x, y, z) => {
				const skin = hypot(x / 10.6, (y - 11) / 14.6, (z + 3) / 11.4) - 1, inside = hypot(x / 8.4, (y - 11) / 12.6, (z + 3) / 9.2) - 1;
				return max(skin * 9, -inside * 9, -x * side, -z);
			}), bark);
			for (let k = 0; k < 7; k++) {
				const y = 2.5 + k * 2.9 + (side > 0 ? 1.4 : 0), z = -3 + 10.4 * Math.sqrt(max(0.05, 1 - ((y - 11) / 14.6) ** 2));
				flap.fill(limb([side * 1.6, y, z - 0.4], [-side * 2.6, y - 0.4, z + 0.8], 1.1, 0.25), 'bone_block');
			}
			const arm = p.part([side < 0 ? -48 : 2, -2, -22, side < 0 ? -2 : 48, 56, 34], { pivot: [side * 7, 33, -14], pose: [[0, 0.38], [0, -0.5, ease(0.1, 0.9)], [0, 0.02, wave(0.5, side)], [1, -side * 0.35, ease(0.3, 1)]] });
			arm.fill(tube([[side * 6, 33, -14], [side * 20, 44, -10], [side * 35, 37, -2], [side * 35, 25, 8]], [4, 3.2, 2.5, 1.8], 8), bark);
			for (let f = 0; f < 5; f++) {
				const w = (f - 2) * 3.2, x = side * 34 + w;
				arm.fill(tube([[side * 35, 26, 7], [x, 20 + abs(f - 2), 14], [x + w * 0.5 - side * 2, 10 + abs(f - 2) * 2, 16], [x + w * 0.3 - side * 5, 4 + abs(f - 2) * 3, 12]], [1.5, 1.1, 0.8, 0.3], 5), bark);
			}
		}
		const eyes = p.part([-9, 27, -10, 9, 35, 0], { emissive: true, show: 0.12 });
		eyes.fill(mirror(ball(5, 31, -5, 1.5, 1.2, 1.6)), 'shroomlight');
	};

	/** Dragão de ossos, com o peito em (0, 0, 0) e a cabeça para +z. */
	Giants.dragao = function (p, v, [ox, oy, oz] = [0, 0, 0]) {
		const at = ([x, y, z]) => [x + ox, y + oy, z + oz];
		const line = (points, radii, steps) => tube(points.map(at), radii, steps);
		const stick = (a, b, ra, rb) => limb(at(a), at(b), ra, rb);
		const bone = grade(BONE, oy - 16, oy + 26, { seed: 101, patch: 4, weight: 0.75 });
		v.fill(line([[0, 5, 13], [0, 7, 3], [0, 4, -9], [0, 1, -20], [2, -4, -34], [7, -7, -48], [14, -6, -60]], [2.8, 3, 2.8, 2.4, 1.9, 1.2, 0.4], 7), bone);
		for (let k = 0; k < 9; k++) v.fill(stick([0, 8 - k * 0.5, 11 - k * 4.4], [0, 13 - k * 0.8, 8 - k * 4.4], 1.1, 0.3), bone);
		for (let k = 0; k < 7; k++) for (const side of [-1, 1]) {
			const z = 11 - k * 3.4, puff = 7.6 - abs(k - 2) * 0.8;
			v.fill(line([[0, 6, z], [side * puff, 3, z - 0.5], [side * puff * 0.9, -4, z], [side * 1.4, -8 + abs(k - 2) * 0.6, z + 1]], [1.2, 1.1, 1, 0.7], 5), bone);
		}
		v.fill(union(mirrorAt(ball(5, 1, -14, 4, 3.4, 4.6), ox, oy, oz)), bone);
		for (const side of [-1, 1]) for (const [hip, knee, foot] of [[[5, 1, -14], [12, -5, -8], [10, -15, -12]], [[6, 3, 9], [13, -5, 5], [11, -14, 12]]]) {
			const [a, b, c] = [hip, knee, foot].map(([x, y, z]) => [x * side, y, z]);
			v.fill(melt(1.5, stick(a, b, 2.2, 1.7), stick(b, c, 1.7, 1.2)), bone);
			for (let f = -1; f <= 1; f++) v.fill(line([c, [c[0] + f * 2.4, c[1] + 0.8, c[2] + 3.4], [c[0] + f * 3, c[1] - 2.4, c[2] + 5]], [1, 0.9, 0.3], 4), 'blackstone');
		}
		v.fill(ball(...at([0, 0, 5]), 3.4, 3, 3.6), (x, y, z) => (D.noise(x / 2, y / 2, z / 2, 5) > 0.5 ? 'magma_block' : 'shroomlight'));

		const neck = p.part(boxOf({ box: [ox - 6, oy, oz + 8, ox + 6, oy + 22, oz + 42] }), { pivot: at([0, 6, 12]), pose: [[0, 0.18, fly()], [0, -0.35, walk()], [0, 0.95, ease(0.2, 0.9), walk()], [1, 0.6, look(ox, oz + 12, 0.35), awake()]] });
		neck.fill(line([[0, 6, 11], [0, 12, 19], [0, 15, 28], [0, 13, 38]], [2.7, 2.5, 2.2, 2.2], 8), bone);
		for (let k = 0; k < 6; k++) neck.fill(stick([0, 10 + sin(k / 2) * 2 + k * 0.6, 14 + k * 4], [0, 15 + sin(k / 2) * 2 + k * 0.5, 12 + k * 4], 1, 0.3), bone);
		const head = p.part(boxOf({ box: [ox - 14, oy + 2, oz + 24, ox + 14, oy + 30, oz + 60] }), { parent: neck, pivot: at([0, 13, 37]), pose: [[0, -0.05, fly()], [0, 0.3, walk()], [0, -0.35, ease(0.2, 0.9), walk()], [1, 0.6, look(ox, oz + 40, 0.5), awake()]] });
		const skull = cut(melt(3, ball(...at([0, 14, 42]), 6, 4.8, 6.6), stick([0, 13, 46], [0, 11.6, 57], 4.4, 2.8)), shift(slab(-20, 0, 38, 20, 10.4, 64), ox, oy, oz), mirrorAt(ball(4.8, 15, 46, 2, 1.7, 2.6), ox, oy, oz), mirrorAt(ball(1.5, 14, 58.5, 0.8, 1, 2), ox, oy, oz));
		head.fill(skull, bone);
		for (const side of [-1, 1]) {
			head.fill(line([[side * 4, 17, 38], [side * 9, 21, 33], [side * 12, 26, 27]], [2.2, 1.6, 0.3], 6), 'blackstone');
			head.fill(line([[side * 5.4, 13, 38], [side * 9, 13, 33], [side * 10, 15, 28]], [1.5, 1, 0.3], 5), 'blackstone');
			for (let k = 0; k < 6; k++) head.fill(stick([side * (3.4 - k * 0.32), 10.8, 46 + k * 2.1], [side * (3.6 - k * 0.32), 7.6 + (k % 2), 46.4 + k * 2.1], 0.75, 0.25), 'calcite');
		}
		const eyes = p.part(boxOf({ box: [ox - 6, oy + 12, oz + 42, ox + 6, oy + 18, oz + 49] }), { parent: head, emissive: true, show: 0.12 });
		eyes.fill(union(mirrorAt(ball(4.2, 15, 46, 1.1, 1, 1.5), ox, oy, oz)), 'shroomlight');
		const jaw = p.part(boxOf({ box: [ox - 7, oy + 2, oz + 34, ox + 7, oy + 14, oz + 60] }), { parent: head, pivot: at([0, 10, 40]), pose: [[0, 0.08], [0, 0.5, mouth(0.6, 0.95)]] });
		for (const side of [-1, 1]) {
			jaw.fill(line([[side * 5, 10, 39], [side * 4.4, 8, 47], [side * 1.2, 8, 56]], [1.6, 1.4, 1.3], 6), bone);
			for (let k = 0; k < 5; k++) jaw.fill(stick([side * (3.9 - k * 0.5), 8.8, 47 + k * 2], [side * (3.9 - k * 0.5), 11.4, 47.2 + k * 2], 0.7, 0.25), 'calcite');
		}

		for (const side of [-1, 1]) {
			const wing = p.part(boxOf({ box: [ox + (side < 0 ? -70 : 3), oy - 12, oz - 38, ox + (side < 0 ? -3 : 70), oy + 40, oz + 12] }), { pivot: at([side * 5, 7, 5]), pose: [
				[2, side * 0.05, fly()], [2, side * 0.42, wave(3.2, 0), fly()],
				[1, side * 0.55, walk()], [1, -side * 0.55, ease(0.15, 0.85), walk()], [2, side * 0.7, walk()], [2, -side * 0.38, ease(0.15, 0.85), walk()],
			] });
			const p0 = [side * 5, 7, 5], elbow = [side * 25, 20, -2], tips = [[side * 67, 24, -4], [side * 60, 8, -21], [side * 45, -2, -31], [side * 26, -4, -30], [side * 7, 1, -16]];
			for (let k = 0; k < tips.length - 1; k++) for (let a = 0; a <= 1; a += 0.012) for (let b = 0; b <= 1; b += 0.02) {
				const scallop = 1 - sin(b * PI) * 0.16;
				const [x, y, z] = [0, 1, 2].map((i) => D.lerp(elbow[i], D.lerp(tips[k][i], tips[k + 1][i], b), a * scallop));
				if (D.noise(x / 5, k * 9, z / 5, 111) > 0.3 + (1 - a) * 0.3 && D.noise(x / 5, k * 9, z / 5, 111) < 0.66 + (1 - a) * 0.3) wing.put(...at([x, y - sin(b * PI) * a * 2.5, z]).map(floor), D.noise(x / 3, 2, z / 3, 6) > 0.55 ? 'gray_concrete_powder' : 'black_concrete');
			}
			wing.fill(melt(2, stick(p0, elbow, 2.6, 2), ball(...at(elbow), 2.6)), bone);
			for (const [k, tip] of tips.slice(0, 4).entries()) wing.fill(line([elbow, [D.lerp(elbow[0], tip[0], 0.55), D.lerp(elbow[1], tip[1], 0.55) + 3 - k, D.lerp(elbow[2], tip[2], 0.55)], tip], [1.7, 1.1, 0.35], 9), bone);
			wing.fill(stick(elbow, [side * 27, 28, 3], 1.2, 0.3), 'blackstone');
		}
	};
	const shift = (shape, x, y, z) => ({ box: shape.box.map((v, i) => v + [x, y, z][i % 3]), d: (a, b, c) => shape.d(a - x, b - y, c - z) });
	const mirrorAt = (shape, x, y, z) => shift(mirror(shape), x, y, z);

	const flesh = cracked(grade(['black_concrete', 'blue_terracotta', 'cyan_terracotta', 'dark_prismarine', 'warped_wart_block', 'cyan_terracotta'], -6, 100, { seed: 121, patch: 5, weight: 0.75 }), 'prismarine', { seed: 122, scale: 7, width: 0.03 });

	/** Tentáculo em três gomos que se dobram um sobre o outro. `inner` é o lado das ventosas. */
	function tentacle(p, [x, z], high, thick, k, curl) {
		const a = Math.atan2(x, z), [s, c] = [sin(a), cos(a)], out = hypot(x, z);
		const spot = (d, y) => [s * d, y, c * d];
		const dots = [spot(out, -9), spot(out + high * 0.13, high * 0.22), spot(out + high * 0.17, high * 0.46), spot(out + high * 0.05, high * 0.72), spot(out - high * 0.16, high * 0.93), spot(out - high * 0.3, high * 0.86), spot(out - high * 0.27, high * 0.74)];
		const curve = tube(dots, [thick, thick * 0.92, thick * 0.78, thick * 0.6, thick * 0.4, thick * 0.25, 0.5], 8);
		const cuts = [0, 16, 30, curve.dots.length - 1], radius = (i) => D.lerp(thick, 0.6, (i / (curve.dots.length - 1)) ** 1.15);
		let parent = null;
		for (let n = 0; n < 3; n++) {
			const list = curve.dots.slice(cuts[n], cuts[n + 1] + 1);
			const shape = union(...list.slice(1).map((dot, i) => limb(list[i], dot, radius(cuts[n] + i), radius(cuts[n] + i + 1))));
			const shut = curl * (n ? 0.3 : 0.12), sway = 0.035 * (n + 1), swing = wave(0.55 + (k % 3) * 0.12, k * 1.7 + n * 0.9);
			const part = p.part(boxOf(shape), { parent, pivot: list[0], pose: [
				[0, -c * shut], [0, c * shut, ease(0.1, 0.9)], [0, c * sway, swing],
				[2, s * shut], [2, -s * shut, ease(0.1, 0.9)], [2, -s * sway, swing], [2, 0.02, wave(0.4, k + PI / 2)],
			] });
			part.fill(shape, flesh);
			list.forEach((dot, i) => {
				if (i % 2) return;
				const r = radius(cuts[n] + i), before = list[max(0, i - 1)], after = list[min(list.length - 1, i + 1)];
				const run = (after[0] - before[0]) * s + (after[2] - before[2]) * c, rise = after[1] - before[1], size = hypot(run, rise) || 1;
				for (const w of [-1, 1]) {
					const q = [dot[0] - s * r * rise / size + c * w * r * 0.4, dot[1] + r * run / size, dot[2] - c * r * rise / size - s * w * r * 0.4];
					part.fill(ball(...q, max(0.7, r * 0.3)), 'white_terracotta');
				}
			});
			parent = part;
		}
	}

	Giants.abissal = function (p) {
		for (let k = 0; k < 8; k++) {
			const a = 0.78 + k / 7 * (PI * 2 - 1.56), front = k === 0 || k === 7;
			tentacle(p, [sin(a) * (front ? 27 : 31), cos(a) * (front ? 24 : 30) - 4], front ? 74 : 92 + (k % 3) * 9, front ? 4.6 : 6.4, k, front ? 1 : 0.5);
		}
	};

	/** Braço que cai no chão, só dentro da masmorra: deitado ao longo de +z. */
	Giants.golpe = function (p) {
		const arm = p.part([-6, -8, -10, 6, 10, 34], { show: 'strike', pose: [[0, -1.25, strike(0)], [1, 1, strike(1)], [3, 1, strike(2)], [4, 1, strike(3)], [5, 1, strike(4)]] });
		arm.fill(tube([[0, -7, -8], [0, 0, -3], [0, 1.4, 8], [1.5, 1.2, 20], [-1, 0.9, 32]], [3.8, 3.4, 2.8, 2, 0.5], 8), flesh);
		for (let z = 0; z < 30; z += 3) for (const x of [-1, 1]) arm.fill(ball(x * (1.5 - z * 0.035), -0.9 + z * 0.02, z, 0.9), 'white_terracotta');
	};

	/** Coração suspenso por artérias, para a arena do Soberano. */
	Giants.coracao = function (p, v) {
		const meat = cracked((x, y, z) => ['nether_wart_block', 'red_concrete', 'red_terracotta'][floor(D.noise(x / 4, y / 4, z / 4, 131) * 2.99)], 'shroomlight', { seed: 133, scale: 6, width: 0.025 });
		const heart = p.part([-15, -16, -14, 15, 17, 14], { emissive: true, pivot: [0, 0, 0], pose: [[6, 0.13, beat()]] });
		heart.fill(melt(7, ball(-4.5, 4, 0, 8, 8.5, 8), ball(5, 3, 1, 8, 8.5, 8), limb([0, 0, 0], [2, -13, 2], 8, 1.5)), meat);
		for (const [a, b] of [[[-5, 9, 0], [-10, 34, -6]], [[4, 9, 2], [8, 34, 8]], [[0, 10, -4], [3, 34, -12]], [[-9, 3, 3], [-24, 26, 14]], [[10, 2, -2], [26, 26, -10]]]) v.fill(tube([a, [D.lerp(a[0], b[0], 0.4) * 1.3, D.lerp(a[1], b[1], 0.5), D.lerp(a[2], b[2], 0.4)], b], [2.3, 1.9, 3], 7), (x, y, z) => (D.noise(x / 3, y / 3, z / 3, 9) > 0.55 ? 'nether_wart_block' : 'red_terracotta'));
	};

	const FUR = ['light_blue_terracotta', 'light_gray_wool', 'light_gray_wool', 'white_wool', 'white_wool', 'snow_block', 'snow_block'];
	const PAW = grade(['blue_ice', 'blue_ice', 'packed_ice', 'packed_ice', 'light_blue_concrete_powder'], -4, 26, { seed: 173, patch: 4, weight: 0.7 });
	const ANTLER = grade(['stripped_dark_oak_wood', 'stripped_spruce_wood', 'stripped_spruce_wood', 'packed_mud', 'stripped_pale_oak_wood', 'bone_block'], 34, 64, { seed: 175, patch: 5, weight: 0.2 });

	/** Fera do gelo agachada, do tamanho de um morro. Dorme com as mãos na frente da boca. */
	Giants.montanha = function (p, v) {
		const fur = (x, y, z) => {
			const strand = D.noise(x / 2.4, y / 13, z / 2.4, 171);
			return FUR[D.clamp(floor((strand * 0.9 + D.clamp(y / 40, 0, 1) * 0.3 - 0.06) * FUR.length), 0, FUR.length - 1)];
		};
		const throat = ball(0, 9, -3, 10.5, 12.5, 15);
		const back = melt(12, ball(0, 14, -31, 33, 27, 23), ball(0, 32, -25, 24, 17, 16), mirror(ball(25, 28, -15, 12, 13, 12)));
		const body = cut(union(back, mirror(limb([29, 30, -13], [38, 17, -2], 9, 7.6))), throat);
		v.fill(body, (x, y, z) => (throat.d(x, y, z) < 1.8 ? (D.noise(x / 3, y / 3, z / 3, 174) > 0.5 ? 'red_terracotta' : 'nether_wart_block') : fur(x, y, z)));

		// A neve se acumulou nas costas a ponto de nascer pinheiro.
		const [x0, , z0, x1, , z1] = back.box.map(floor), tops = new Map();
		for (let z = z0; z <= z1; z++) for (let x = x0; x <= x1; x++) for (let y = 54; y > 2; y--) {
			if (body.d(x + 0.5, y + 0.5, z + 0.5) > 0) continue;
			if (body.d(x + 0.5, y - 3, z + 0.5) < -2.4) {
				for (let h = 0; h < 3; h++) v.put(x, y - h, z, 'snow_block');
				tops.set(`${x},${z}`, y + 1);
			}
			break;
		}
		for (const [x, z, tall] of [[-17, -35, 13], [-9, -43, 10], [7, -39, 15], [18, -33, 11], [-24, -27, 9], [26, -24, 8], [1, -46, 9], [-13, -27, 7], [13, -44, 8]]) if (tops.has(`${x},${z}`)) pine(v, x, tops.get(`${x},${z}`), z, tall);

		// Metade de baixo da boca fica no chão e serve de entrada.
		v.fill(cut(melt(5, ball(0, 0, 0, 16, 6, 15), mirror(limb([13, 5, -12], [13.5, 3, 4], 4, 3.4))), slab(-5.5, 0, -20, 5.5, 20, 20)), fur);
		for (const side of [-1, 1]) for (const [x, z, tall] of [[6.6, 12.4, 8], [9.4, 10.6, 6], [11.8, 7.8, 5], [13.4, 4, 5]]) v.fill(limb([side * x, 2, z], [side * (x - 0.6), 3 + tall, z + 0.4], 1.3, 0.3), 'calcite');

		const head = p.part([-46, 6, -26, 46, 68, 26], { pivot: [0, 24, -18], pose: [[0, 0.37], [0, -0.62, ease(0.25, 0.9)], [0, 0.014, wave(0.8, 0)], [1, 1, look(0, -10, 0.4), ease(0.25, 0.9)]] });
		const palate = slab(-40, -10, -4, 40, 19.5, 40);
		const face = cut(melt(6, ball(0, 28, -5, 18, 12, 14), ball(0, 24, 6, 14.5, 8.5, 10), mirror(limb([3, 33, 9], [13, 36.5, 3], 3.6, 3))), palate, mirror(ball(8.4, 29.6, 14, 4.6, 3, 5.4)), mirror(ball(2.6, 27, 17, 1.2, 1.1, 3)));
		head.fill(face, (x, y, z, depth) => (y < 21 && z > -4 ? 'red_terracotta' : y > 35 && depth > -2 ? 'snow_block' : fur(x, y + 6, z)));
		head.fill(mirror(ball(8.4, 29.6, 10, 4.8, 3.2, 1.6)), (x, y, z) => (head.get(x, y, z) === 'air' ? 'black_concrete' : null));
		for (let k = -6; k <= 6; k++) {
			const x = k * 2.05, z = 6 + 9.2 * Math.sqrt(1 - (x / 14.5) ** 2), tusk = abs(k) === 5;
			head.fill(limb([x, 20, z - 0.6], [x * (tusk ? 1.08 : 1), tusk ? 8.5 : 15.4 + (k % 2), z + (tusk ? 1.4 : 0)], tusk ? 1.8 : 1.15, 0.3), tusk ? 'bone_block' : 'calcite');
		}
		for (const side of [-1, 1]) {
			head.fill(tube([[side * 12, 35, -5], [side * 23, 40, -9], [side * 33, 46, -9], [side * 40, 58, -4]], [3.8, 3.6, 3.2, 0.5], 8), ANTLER);
			for (const [from, to, r] of [[[17, 38, -7], [21, 47, 5], 2.2], [[24, 41, -9], [26, 58, -4], 2.6], [[31, 45, -9], [33, 63, -5], 2.6], [[35, 48, -8], [45, 51, -2], 2]]) head.fill(limb([side * from[0], from[1], from[2]], [side * to[0], to[1], to[2]], r, 0.4), ANTLER);
			for (const [x, y, z, drop] of [[20, 37, -8, 7], [27, 39, -9, 10], [35, 45, -8, 6]]) head.fill(limb([side * x, y, z], [side * x, y - drop, z], 1.1, 0.2), 'packed_ice');
		}
		const eyes = p.part([-13, 26, 8, 13, 34, 16], { parent: head, emissive: true, show: 0.3 });
		eyes.fill(mirror(custom([4, 27, 10, 13, 33, 13], (x, y, z) => max(hypot((x - 8.4) / 3.6, (y - 29.6 - (x - 8.4) * 0.22) / 2) - 1, abs(z - 11.4) - 1))), (x) => (abs(abs(x + 0.5) - 7.9) < 1.1 ? 'ochre_froglight' : 'sea_lantern'));

		// Cada mão cobre a boca a partir de um lado; ao abrir, elas ficam em volta de quem entra.
		for (const side of [-1, 1]) {
			const at = ([x, y, z]) => [side * x, y, z], stick = (a, b, ra, rb) => limb(at(a), at(b), ra, rb), low = side < 0 ? 0 : 3.2, z = side < 0 ? 22 : 20;
			const arm = p.part(side < 0 ? [-50, -3, -14, 12, 32, 34] : [-12, -3, -14, 50, 32, 34], { pivot: at([38, 17, -2]), pose: [[1, side * 0.98, ease(0.3, 0.95)]] });
			arm.fill(melt(4, stick([38, 17, -2], [27, 11, 15], 8.4, 7), ball(...at([26, 11, 15]), 8.6, 9, 7)), fur);
			for (let k = 0; k < 7; k++) arm.fill(stick([24 + (k % 3) * 3, 6 + k * 1.6, 20 - (k % 2) * 9], [21 + (k % 3) * 3, 2 + k * 1.5, 22 - (k % 2) * 11], 2.2, 0.4), fur);
			arm.fill(melt(3, ball(...at([17, 10, z - 1]), 8, 8.6, 5.4), stick([15, 16, z - 1], [11, 24, z - 2], 3, 2.2)), PAW);
			for (let f = 0; f < 3; f++) {
				const y = 2.6 + low + f * 5.8, long = f === 1 ? 2 : 0;
				arm.fill(melt(1.5, stick([13, y, z], [2, y + 0.6, z + 2.4], 2.9, 2.5), stick([2, y + 0.6, z + 2.4], [-5 - long, y - 0.6, z + 0.6], 2.5, 1.9)), PAW);
				arm.fill(stick([-5 - long, y - 0.6, z + 0.6], [-10 - long, y - 1.4, z - 1.4], 1.7, 0.3), 'calcite');
			}
			arm.fill(stick([11, 24, z - 2], [8, 28, z - 2.5], 1.7, 0.3), 'calcite');
		}
	};

	const collector = () => ({
		parts: [], rifts: [],
		part(box, { pivot = [0, 0, 0], pose = [], parent = null, show = null, emissive = false } = {}) {
			const volume = new Volume(...box);
			Object.assign(volume, { emissive, joint: { pivot, pose, parent, show } });
			this.parts.push(volume);
			return volume;
		},
		rift(options) {
			this.rifts.push(options);
		},
	});
	D.giantParts = collector;

	// O que aparece dentro de cada terra: a criatura inteira, com o que o portal escondia.
	const INSIDE = {
		epica(p) {
			const v = p.part([-26, -12, -44, 26, 62, 12]);
			Giants.garra(p, v);
			const arm = p.part([-12, -40, -196, 12, 92, -20]);
			arm.fill(tube([[0, 24, -36], [0, 52, -52], [0, 78, -92], [0, 70, -140], [0, 20, -176], [0, -38, -190]], [6.4, 7, 7.6, 8.4, 9, 9.6], 8), cracked(grade(NIGHT, -20, 90, { seed: 17, patch: 5, weight: 0.8 }), 'crying_obsidian', { seed: 19, scale: 10, width: 0.02 }));
		},
		arvore: (p) => Giants.arvore(p, p.part([-46, -10, -56, 46, 64, 26])),
		montanha: (p) => Giants.montanha(p, p.part([-50, -14, -58, 50, 66, 22])),
		lendaria: (p) => Giants.olho(p, p.part([-40, -8, -40, 40, 72, 40])),
		dragao: (p) => Giants.dragao(p, p.part([-18, -20, -64, 20, 18, 20])),
		mitica: (p) => Giants.coracao(p, p.part([-32, -2, -20, 32, 36, 20])),
		abissal(p) {
			Giants.abissal(p);
			Giants.golpe(p);
		},
	};

	D.buildGiant = function (id) {
		const p = collector();
		INSIDE[id](p);
		for (const part of p.parts) D.bakeLight(part);
		return p;
	};

	/** Matriz de cada peça, seguindo as juntas a partir da base. */
	D.posePieces = function (parts, pieces, state, base) {
		const joints = new Map(), shown = [];
		parts.forEach((part, i) => {
			const { pivot, pose, parent, show } = part.joint;
			if (!visible(show, state)) return;
			const [rx, ry, rz, dx, dy, dz, grow] = posed(pose, state);
			const spun = turn(rx, ry, rz);
			if (grow !== 1) for (let k = 0; k < 12; k++) spun[k] *= grow;
			const local = times(times(move(pivot[0] + dx, pivot[1] + dy, pivot[2] + dz), spun), move(...pivot.map((v) => -v)));
			const joint = times(parent ? joints.get(parent) : base, local);
			joints.set(part, joint);
			shown.push({ chunks: pieces[i], matrix: times(joint, move(...part.o)) });
		});
		return { shown, joints };
	};
})();
