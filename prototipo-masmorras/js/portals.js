(function () {
	const D = globalThis.Dungeon;
	const { Volume, ball, limb, slab, custom, union, melt, cut, mirror, tube, grade, cracked, smooth, ground, trees, pine } = D.PortalKit;
	const { ease, wave, look } = D.PortalKit.factor;
	const { abs, hypot, sin, cos, max, min, PI } = Math;

	const BONE = ['packed_mud', 'dripstone_block', 'white_terracotta', 'smooth_sandstone', 'bone_block', 'bone_block', 'calcite'];
	const OLD_STONE = ['cobbled_deepslate', 'mossy_cobblestone', 'cobblestone', 'mossy_stone_bricks', 'stone_bricks', 'cracked_stone_bricks', 'andesite'];
	const SLATE = ['blackstone', 'deepslate_tiles', 'deepslate_bricks', 'cobbled_deepslate', 'deepslate', 'polished_deepslate', 'tuff'];
	const STEEL = ['polished_andesite', 'smooth_stone', 'iron_block'];
	const ASH = ['blackstone', 'smooth_basalt', 'blackstone', 'polished_blackstone_bricks', 'smooth_basalt', 'basalt'];

	const bowl = (cx, cz, r, deep, rough = 0.25) => (x, z) => {
		const angle = Math.atan2(z - cz, x - cx);
		const edge = r * (1 - rough / 2 + rough * D.noise(cos(angle) * 2 + 7, sin(angle) * 2 + 7, 0, 31));
		return -deep * (1 - smooth(edge * 0.72, edge, hypot(x - cx, z - cz)));
	};

	/** O portal só aparece aos poucos: cada trecho do caminho acende quando o jogador passa. */
	const lights = (p, spots, id, from, to) => {
		const groups = 5;
		for (let g = 0; g < groups; g++) {
			const list = spots.filter((_, i) => Math.floor(i / spots.length * groups) === g);
			if (!list.length) continue;
			const v = p.part(around(list), { show: D.lerp(from, to, g / groups), emissive: true });
			for (const [x, y, z] of list) v.put(x, y, z, id);
		}
	};
	const around = (list) => [0, 1, 2].map((i) => min(...list.map((c) => c[i]))).concat([0, 1, 2].map((i) => max(...list.map((c) => c[i]))));

	function cova(p) {
		const { rng } = p;
		const mound = (x, z) => 9 * Math.sqrt(max(0, 1 - ((x / 17) ** 2 + ((z + 13) / 13) ** 2)));
		const v = p.land([72, 40], { blight: 34, dead: ['coarse_dirt', 'podzol', 'rooted_dirt', 'gravel', 'coarse_dirt'], relief: (x, z) => (z < -2 ? mound(x, z) : 0) });
		const stone = grade(OLD_STONE, -4, 20, { seed: 3, patch: 4, weight: 0.75 });
		const wear = (x, y, z) => (D.noise(x / 3, y / 3, z / 3, 8) - 0.35) * 1.5;
		const face = custom([-10, -2, -5, 10, 24, 1], (x, y, z) => max(abs(z + 2) - 2, y - 21 + abs(x) * 0.6, abs(x) - 8.5) + wear(x, y, z) * 0.6);
		const posts = mirror(union(slab(7, -2, -4.5, 10.4, 18, 1.2), limb([8.7, 18, -1.6], [8.7, 23.5, -1.6], 1.7, 0.3)));
		const arch = (wide, tall, z0, z1) => custom([-wide, 0, z0, wide, tall, z1], (x, y, z) => max(abs(x) - wide, y - tall + (x * x) / wide * 0.95, -y, z0 - z, z - z1));
		v.fill(union(face, posts), stone);
		v.fill(slab(-5, -1, -12, 5, 11, -3), stone);
		v.fill(cut(arch(4.6, 11.4, -1, 1), arch(3.4, 9.6, -2, 2)), 'chiseled_stone_bricks');
		v.clear(arch(3.1, 9.4, -9, 2));
		for (let z = -9; z < 40; z++) for (let x = -2; x < 2; x++) if (rng.chance(z < 2 ? 1 : 0.55)) v.put(x, -1, z, rng.pick(OLD_STONE.slice(1)));
		// Duas janelas acima da porta: quando acendem, a fachada vira um rosto e a porta é a boca.
		const window = mirror(custom([1, 10, -4, 7, 17, 2], (x, y, z) => max(abs(x - 3.7) - 1.7, abs(y - 13.4 - (x - 3.7) * 0.5) - 1, -2.6 - z)));

		// O carvalho morto cresceu por cima do túmulo e as raízes seguram a fachada.
		const bark = (x, y, z) => (D.noise(x / 2, y / 5, z / 2, 4) < 0.3 ? 'dark_oak_wood' : 'pale_oak_wood');
		for (const [points, radii] of [
			[[[1, 11, -10], [0, 14, -8], [2, 20, -7], [1, 25, -5]], [3.2, 2.3, 1.6, 1]],
			[[[0, 16, -8], [-6, 20, -6], [-11, 21, -2], [-13, 26, 2]], [1.6, 1.3, 1.1, 0.8]], [[[1, 18, -7], [7, 23, -5], [12, 23, 0], [16, 27, 1]], [1.5, 1.2, 1, 0.8]],
			[[[2, 22, -6], [5, 25, -8], [5, 28, -11]], [1.2, 1, 0.8]], [[[1, 23, -5], [-4, 25, -1], [-4, 28, 3]], [1.1, 0.95, 0.75]], [[[-6, 20, -6], [-9, 25, -10], [-14, 28, -10]], [1, 0.9, 0.75]],
			[[[0, 13, -8], [-6, 16, -3], [-7.4, 11, 1.8], [-6.6, 5, 2.2], [-9, 0, 4]], [1.9, 1.4, 1.1, 0.95, 0.8]], [[[1, 13, -8], [7, 15.5, -2], [7.6, 9, 1.8], [8.6, 3, 2.6], [11, -0.5, 6]], [1.8, 1.4, 1.1, 0.9, 0.8]], [[[1, 13, -8], [0, 17, -3], [0.3, 13, 1.2], [-0.3, 10.2, 1.7]], [1.4, 1.1, 0.9, 0.75]],
		]) v.fill(tube(points.map(([x, y, z]) => [x, y > 10 ? y + 3 : y, z]), radii), bark);
		v.clear(union(arch(3.1, 9.4, -9, 2), window));
		const stare = p.part([-6, 11, -3, 6, 17, -2], { emissive: true, show: 0.35 });
		stare.fill(mirror(slab(2, 11, -3, 6, 17, -2)), (x, y) => (v.get(x, y, -2) === 'air' ? 'pearlescent_froglight' : null));
		for (const [x, z, y, long] of [[-13, 2, 27, 7], [15, 1, 28, 9], [-10, -2, 23, 5], [11, 0, 24, 4]]) {
			for (let h = 1; h < long; h++) v.put(x, y - h, z, 'iron_chain');
			v.put(x, y - long, z, long > 6 ? 'skeleton_skull' : 'soul_lantern', 1);
		}

		for (let row = 0; row < 7; row++) for (const side of [-1, 1]) for (let col = 0; col < 3; col++) {
			const x = side * (6 + col * 5) + rng.int(-1, 0), z = 7 + row * 5 + rng.int(-1, 1);
			if (rng.chance(0.18)) continue;
			const y = p.height(x, z), tall = rng.int(1, 3);
			if (rng.chance(0.2)) {
				for (let d = 1; d < 4; d++) for (const w of [0, 1]) for (let h = 1; h < 4; h++) v.put(x + w, y - h, z + d, 'air');
				for (let h = 0; h < 2; h++) v.put(x + 2, y + h - (h ? 1 : 0), z + 1 + h, 'coarse_dirt');
			}
			for (let h = 0; h < tall; h++) for (const w of [0, 1]) if (h < tall - 1 || rng.chance(0.75)) v.put(x + w, y + h, z, rng.pick(OLD_STONE));
			if (tall < 3 && rng.chance(0.4)) v.put(x, y + tall, z, 'stone_brick_slab');
		}

		const spots = [];
		for (let z = 34; z > 3; z -= 4) for (const x of [-4, 3]) {
			v.put(x, p.height(x, z), z, 'cobblestone_wall');
			spots.push([x, p.height(x, z) + 1, z]);
		}
		lights(p, spots, 'lantern', 0.05, 0.6);

		for (const side of [-1, 1]) {
			const door = p.part(side < 0 ? [-4, 0, -2, 0, 10, -1] : [0, 0, -2, 4, 10, -1], { pivot: [side * 3.2, 0, -1], pose: [[1, side * 1.45, ease(0.45, 1)]] });
			door.fill(arch(3.1, 9.4, -2, 0), (x, y) => (abs(x + 0.5) > 2 || y % 4 === 0 ? 'polished_deepslate' : x === (side < 0 ? -1 : 0) && y === 4 ? 'iron_block' : 'chiseled_deepslate'));
		}
		p.rift({ at: [0, 4.7, -6.5], size: [6.4, 9.6], shape: 'rect' });
		v.lamp(0, 4, -5, 15);
	}

	function mandibula(p) {
		const { rng } = p;
		const v = p.land([84, 38], { blight: 40, dead: ['moss_block', 'coarse_dirt', 'mud', 'rooted_dirt', 'packed_mud'], relief: bowl(0, -14, 21, 2) });
		const bone = grade(BONE, -2, 26, { seed: 6, patch: 5, weight: 0.65 });
		const mossy = (x, y, z, depth) => (depth > -1.2 && D.noise(x / 5, y / 7, z / 5, 14) > 0.73 ? 'moss_block' : bone(x, y, z));

		const top = p.part([-28, -4, -40, 28, 41, 12], { pivot: [0, 5, -25], pose: [[0, -0.36, ease(0.25, 1)]] });
		const skull = cut(
			melt(5, ball(0, 14, -17, 12, 10, 11.5), limb([0, 12.5, -10], [0, 9.6, 5], 8, 4.9), mirror(limb([8, 10, -5], [10, 8.6, -16], 2.6, 3.2)), mirror(limb([2.4, 17.6, -2], [10, 18, -9], 1.9, 2.2))),
			slab(-30, -9, -40, 30, 6.4, 30), limb([0, 5, -19], [0, 5.4, 6], 6.4, 3.2), mirror(ball(6.2, 14.2, -4.2, 3.3, 3.1, 5)), mirror(ball(1.9, 12, 8, 1.2, 2.2, 3.4)), ball(-9, 20, -18, 3.4, 4, 4),
		);
		top.fill(skull, mossy);
		top.fill(mirror(ball(6, 14, -6.5, 3.6, 3.6, 2.4)), (x, y, z) => (top.get(x, y, z) === 'air' ? 'black_concrete' : null));
		top.fill(tube([[9, 19, -20], [16, 24, -25], [22, 27, -20], [24, 33, -9], [21, 37, 0]], [3.4, 2.9, 2.1, 1.2, 0.4]), bone);
		top.fill(tube([[-9, 19, -20], [-16, 24, -25], [-21, 26, -21]], [3.4, 2.9, 2.5]), bone);
		for (const side of [-1, 1]) {
			for (let k = 0; k < 7; k++) top.fill(limb([side * (5.4 + k * 0.45), 7.4, 2 - k * 2.6], [side * (5.3 + k * 0.45), 4.2 - (k % 2), 2.2 - k * 2.6], 1.05, 0.35), 'calcite');
			top.fill(tube([[side * 3.9, 8.4, 5.6], [side * 4.3, 4, 7.2], [side * 3.6, -0.5, 6.6]], [1.7, 1.2, 0.35]), 'calcite');
			top.fill(limb([side * 1.4, 7.6, 8], [side * 1.4, 4.2, 8.8], 0.95, 0.35), 'calcite');
		}
		const eyes = p.part([-9, 11, -8, 9, 17, -3], { parent: top, emissive: true, show: 0.12 });
		eyes.fill(mirror(ball(6.4, 14, -3, 1.7, 1.7, 1.1)), 'verdant_froglight');

		// O queixo ficou enterrado e quebrado na frente: é por essa falha que se entra.
		const jaw = cut(mirror(tube([[9.4, 5, -23], [9, 1.6, -13], [7, 1.2, -1], [5, 1.4, 6], [1, 1.6, 9]], [2.4, 2.4, 2.2, 2.1, 1.9])), slab(-2.6, 0, 0, 3.2, 9, 14));
		v.fill(jaw, mossy);
		for (const side of [-1, 1]) for (let k = 0; k < 7; k++) {
			const z = 4.5 - k * 2.7;
			v.fill(limb([side * (5.7 + k * 0.42), 2.6, z], [side * (5.6 + k * 0.42), 5.4 + (k === 0 ? 2.4 : (k % 2) * 0.9), z + 0.3], k === 0 ? 1.5 : 1.05, 0.35), 'calcite');
		}
		for (let z = -22; z < 22; z++) for (let x = -7; x < 7; x++) {
			const wide = z < 3 ? 5.2 : 2.6 - (z - 3) * 0.02;
			if (abs(x + 0.5) > wide) continue;
			for (let y = p.height(x, z); y < 0; y++) v.put(x, y, z, 'packed_mud');
			v.put(x, -1, z, z < 5 ? (D.noise(x / 3, 0, z / 3, 2) > 0.5 ? 'red_terracotta' : 'pink_terracotta') : rng.pick(['packed_mud', 'moss_block', 'mud']));
		}
		// Costelas saindo do chão atrás: o corpo inteiro está ali embaixo.
		for (let k = 0; k < 3; k++) for (const side of [-1, 1]) v.fill(tube([[side * 4, -4, -44 - k * 9], [side * (15 - k), 4, -43 - k * 9], [side * (13 - k), 15 - k * 2, -41 - k * 9], [side * 4, 19 - k * 3, -39 - k * 9]], [1.6, 1.6, 1.2, 0.5]), bone);
		for (let k = 0; k < 26; k++) {
			const a = rng.range(0, PI * 2), d = rng.range(16, 40), x = Math.round(sin(a) * d), z = Math.round(cos(a) * d);
			if (abs(x) > 4) v.put(x, p.height(x, z), z, rng.pick(['skeleton_skull', 'bone_block', 'fern', 'dead_bush', 'fern']));
		}
		p.rift({ at: [0, 5.5, -13], size: [11, 12], shape: 'round' });
		v.lamp(0, 3, -9, 15);
	}

	function carrascos(p) {
		const v = p.land([96, 52], { blight: 44, dead: ['gravel', 'tuff', 'coarse_dirt', 'cobbled_deepslate', 'gravel'], path: 4 });
		const cloth = cracked(grade(SLATE, -6, 40, { seed: 9, patch: 5, weight: 0.5 }), 'blackstone', { seed: 12, scale: 7, width: 0.012 });
		const brick = grade(['blackstone', 'polished_blackstone_bricks', 'deepslate_tiles', 'deepslate_bricks', 'cobbled_deepslate'], -4, 26, { seed: 2, patch: 4, weight: 0.7 });

		const arch = (wide, tall, z0, z1) => custom([-wide, -1, z0, wide, tall, z1], (x, y, z) => max(abs(x) - wide, y - tall + (x * x) / wide * 1.05, z0 - z, z - z1));
		const wall = custom([-13, -2, -9, 13, 33, -3], (x, y, z) => max(abs(z + 6) - 2.6, abs(x) - 12, y - 31 + abs(x) * 1.25 + D.noise(x / 2, 0, 0, 3) * 3));
		v.fill(cut(wall, arch(4.2, 16, -12, 0)), brick);
		v.fill(cut(arch(6.2, 19, -4, -2.4), arch(4.4, 16.4, -5, 0)), 'chiseled_deepslate');
		v.fill(mirror(limb([11, 16, -6], [12.4, 27, -6], 2, 0.3)), brick);
		v.fill(slab(-6, -1, -9, 6, 0, 12), brick);
		v.fill(slab(-5, 0, -12, 5, 18, -8.4), brick);

		for (const side of [-1, 1]) {
			const cx = side * 17;
			const robe = custom([cx - 11, -1, -11, cx + 11, 31, 11], (x, y, z) => {
				const a = Math.atan2(z, x - cx), t = D.clamp(y / 31, 0, 1);
				const r = D.lerp(9, 4.3, t ** 0.7) + sin(a * 8 + D.noise(x / 6, y / 11, z / 6, 21) * 4) * 1.25 * (1.05 - t);
				return max(hypot(x - cx, z * 1.1) - r, y - 31);
			});
			v.fill(melt(3, robe, limb([cx - 5.4, 30.5, -1], [cx + 5.4, 30.5, -1], 2.9), ball(cx, 27, 0, 5.4, 6, 4.4)), cloth);
			v.fill(slab(cx - 11, -1, -11, cx + 11, 1, 11), brick);
			const hx = cx - side * 6;
			for (const arm of [-1, 1]) {
				v.fill(tube([[cx + arm * 6.6, 30, 0], [cx + arm * 7.6, 24.5, 4.5], [hx + arm * 1.4, 23, 9.6]], [2.8, 2.7, 2.2]), cloth);
				// Manga larga, caída a partir do pulso.
				v.fill(tube([[cx + arm * 7.4, 24, 4.6], [cx + arm * 7, 18, 5.2], [cx + arm * 6.4, 13, 5]], [2, 1.5, 0.6]), cloth);
				v.fill(ball(hx + arm * 0.8, 23 + arm * 0.7, 11, 1.6, 1.5, 1.7), 'polished_deepslate');
			}

			const hood = p.part([cx - 8, 26, -10, cx + 8, 50, 9], { pivot: [cx, 32, 0], pose: [[0, 0.2, ease(0.2, 0.8)], [1, 1, look(cx, 0, 0.75), ease(0.1, 0.5)]] });
			hood.fill(cut(melt(3, ball(cx, 37, -0.4, 4.7, 6.2, 5.4), limb([cx, 41, -1.6], [cx, 46.5, -5], 2.9, 0.5), limb([cx - 2.8, 32.4, 0.6], [cx + 2.8, 32.4, 0.6], 2.4)), ball(cx, 36.4, 5, 2.9, 4.6, 4.8)), cloth);
			hood.fill(ball(cx, 36.4, 1, 3.3, 4.8, 2.2), (x, y, z) => (hood.get(x, y, z) === 'air' ? 'black_concrete' : null));
			const eyes = p.part([cx - 3, 36, 2, cx + 3, 39, 5], { parent: hood, emissive: true, show: 0.12 });
			for (const x of [cx - 2, cx + 1]) eyes.put(x, 37, 3, 'sea_lantern');

			// Espada de execução: fechada, cruza a porta com a outra; aberta, fica a prumo.
			const z = side < 0 ? 10 : 12;
			const sword = p.part([hx - 5, -4, z - 2, hx + 5, 34, z + 2], { pivot: [hx, 23, z + 0.5], pose: [[2, -side * 0.6], [2, side * 0.6, ease(0.35, 0.95)]] });
			sword.fill(custom([hx - 2, -4, z, hx + 2, 21, z + 1], (x, y) => max(abs(x - hx) - 2, -3 - y + abs(x - hx) * 0.9)), (x, y) => (x + 0.5 - hx > 1 || x + 0.5 - hx < -1 ? 'iron_block' : STEEL[D.cellNoise(x, y >> 1, 0, 5) < 0.5 ? 0 : 1]));
			sword.fill(slab(hx - 5, 20.5, z - 1, hx + 5, 22, z + 2), 'polished_blackstone_bricks');
			sword.fill(slab(hx - 1, 22, z, hx + 1, 29, z + 1), 'dark_oak_wood');
			sword.fill(ball(hx, 30, z + 0.5, 1.5, 1.5, 1.2), 'lapis_block');
		}

		const spots = [];
		for (let z = 44; z > 16; z -= 6) for (const x of [-8, 7]) {
			const y = p.height(x, z);
			for (let h = 0; h < 5; h++) v.put(x, y + h, z, h ? 'polished_blackstone' : 'polished_blackstone_bricks');
			spots.push([x, y + 5, z]);
		}
		lights(p, spots, 'soul_lantern', 0.02, 0.4);
		p.rift({ at: [0, 8, -6.5], size: [8.6, 16.6], shape: 'rect' });
		v.lamp(0, 6, -4, 15);
	}

	function garra(p) {
		const { rng } = p;
		const pit = bowl(0, -30, 17, 11), dent = bowl(0, 2, 22, 2);
		const v = p.land([112, 58], { blight: 52, dead: ['obsidian', 'blackstone', 'coarse_dirt', 'gravel', 'coarse_dirt'], relief: (x, z) => min(pit(x, z), z > 0 && abs(x) < 6 ? 0 : dent(x, z)), path: 4 });
		D.Giants.garra(p, v);

		// O chão em volta do rasgo se solta e sobe.
		for (let k = 0; k < 9; k++) {
			const a = 0.75 + k / 9 * PI * 1.62, d = rng.range(20, 30), x = Math.round(sin(a) * d), z = Math.round(cos(a) * d - 4), y = rng.int(3, 13), r = rng.range(1.6, 3.2);
			const rock = p.part([x - 5, y - 6, z - 5, x + 5, y + 4, z + 5], { pose: [[4, -y - 3], [4, y + 3, ease(0.2 + k * 0.05, 0.65 + k * 0.03)], [4, 0.5, wave(0.7, k * 2)]] });
			rock.fill(custom([x - 4, y - 5, z - 4, x + 4, y + 2, z + 4], (a1, b, c) => max(b - y - 1, hypot(a1 - x, c - z) - r * (1 - (y - b) * 0.2) + D.noise(a1, b, c, 8) * 0.8)), (a1, b) => (b >= y ? 'coarse_dirt' : b > y - 3 ? 'dirt' : 'stone'));
		}
		p.rift({ at: [0, 11, -4], size: [13, 26], shape: 'tear' });
		v.lamp(0, 5, 0, 15);
		v.lamp(0, 16, 0, 15);
	}

	function olho(p) {
		const v = p.land([124, 72], { blight: 60, dead: ['magma_block', 'blackstone', 'smooth_basalt', 'blackstone', 'gravel', 'coarse_dirt', 'gravel', 'coarse_dirt'], path: 5, relief: (x, z) => (z > 10 && abs(x) < 9 ? 0 : bowl(0, 0, 26, 4)(x, z)) });
		const rock = D.Giants.olho(p, v);
		// Base e escadaria até a pupila.
		v.fill(custom([-20, -6, -20, 20, 10, 20], (x, y, z) => max(hypot(x, z) - 19 + max(0, y) * 0.9, y - 9)), rock);
		for (let z = 7; z < 34; z++) for (let x = -5; x < 5; x++) {
			const top = min(9, Math.floor((34 - z) / 2));
			for (let y = -3; y < top; y++) v.put(x, y, z, x === -5 || x === 4 ? 'gilded_blackstone' : 'polished_blackstone_bricks');
			if (z % 2 && top < 9 && top > 0) v.put(x, top, z, 'polished_blackstone_brick_slab');
			if ((x === -5 || x === 4) && z % 6 === 3) for (let h = 0; h < 3; h++) v.put(x, top + h, z, 'polished_blackstone');
		}
		v.clear(ball(0, 21, 0, 17.2));

		v.lamp(0, 14, 18, 15);
		v.lamp(0, 21, 17, 15);
	}

	function soberano(p) {
		const { rng } = p;
		const pit = bowl(0, -10, 36, 13, 0.3);
		const palm = (x, z) => smooth(12, 6, hypot(abs(x) - 35, z - 20));
		const bridge = (x, z) => (z > -14 && abs(x + (D.noise(z / 6, 1, 0, 61) - 0.5) * 2) < 6.5 + (D.noise(z / 3, 5, x > 0 ? 1 : 2, 62) - 0.5) * 3 ? 1 : 0);
		const v = p.land([140, 78], { blight: 74, dead: ['magma_block', 'blackstone', 'netherrack', 'blackstone', 'coarse_dirt', 'gravel', 'blackstone', 'coarse_dirt'], path: 6, relief: (x, z) => pit(x, z) * (1 - max(palm(x, z), bridge(x, z))), floor: 'netherrack', lava: -9 });
		const hide = cracked(grade(ASH, -10, 80, { seed: 71, patch: 6, weight: 0.75 }), 'magma_block', { seed: 73, scale: 12, width: 0.021 });
		const bone = grade(['red_nether_bricks', 'packed_mud', 'dripstone_block', 'white_terracotta', 'bone_block', 'bone_block'], 0, 44, { seed: 77, patch: 5, weight: 0.5 });

		const torso = cut(
			melt(9, limb([0, -14, -20], [0, 22, -20], 14, 13), ball(0, 36, -15, 24, 15, 12), mirror(ball(26, 45, -13, 10, 8.5, 9)), limb([0, 46, -12], [0, 58, -3], 7.5, 6.5), mirror(ball(10, 39, -5, 9, 7, 5))),
			ball(0, 15, -8, 11.5, 25, 13),
		);
		v.fill(torso, hide);
		v.fill(tube([[0, 2, -21], [0, 22, -22], [0, 38, -20]], [2.6, 2.4, 2]), bone);
		for (let k = 0; k < 7; k++) v.fill(limb([0, 50 - k * 5, -23 - sin(k / 6 * PI) * 5], [0, 57 - k * 5, -31 - sin(k / 6 * PI) * 7], 2.4, 0.4), 'bone_block');

		for (const side of [-1, 1]) {
			v.fill(melt(5, limb([side * 28, 45, -13], [side * 47, 33, -5], 7.6, 6), ball(side * 48, 32, -4, 6.6), limb([side * 48, 31, -4], [side * 38, 6, 16], 6, 4.4), ball(side * 36, 4.5, 20, 7.4, 4, 6.5)), hide);
			v.fill(limb([side * 50, 34, -8], [side * 60, 42, -15], 2.6, 0.4), 'bone_block');
			v.fill(tube([[side * 28, 51, -14], [side * 36, 60, -18], [side * 38, 69, -14]], [3.4, 2, 0.4]), 'bone_block');
			for (let f = 0; f < 5; f++) {
				const spread = (f - 2) * 0.42 + side * 0.1, [s, c] = [sin(spread), cos(spread)], long = f === 0 || f === 4 ? 0.8 : 1;
				const base = [side * 36 + s * 5, 5, 20 + c * 4], knee = [side * 36 + s * 11 * long, 7.5, 20 + c * 11 * long], tip = [side * 36 + s * 17 * long, 0, 20 + c * 17 * long];
				v.fill(melt(2, limb(base, knee, 2.5, 2.1), limb(knee, tip, 2.1, 1.4)), hide);
				v.fill(limb([0, 1, 2].map((i) => D.lerp(knee[i], tip[i], 0.55)), [0, 1, 2].map((i) => D.lerp(knee[i], tip[i], 1.35)), 1.8, 0.3), 'bone_block');
			}
			// As costelas fecham o peito como grades e abrem para os lados.
			const cage = p.part(side < 0 ? [-22, -2, -16, 1, 42, 14] : [-1, -2, -16, 22, 42, 14], { pivot: [side * 13.5, 0, -6], pose: [[1, side * 1.15, ease(0.45, 1)]] });
			for (let k = 0; k < 7; k++) {
				const y = 5 + k * 4.8, puff = sin((k + 1.5) / 8 * PI);
				cage.fill(tube([[side * 11, y + 3, -11], [side * (13 + puff * 2), y + 1.5, -3], [side * (10 + puff), y - 1, 5 + puff * 2], [side * 1.2, y - 3, 8 + puff * 2.4]], [1.9, 1.7, 1.4, 0.8]), bone);
			}
		}

		const head = p.part([-44, 50, -26, 44, 116, 30], { pivot: [0, 58, -3], pose: [[0, -0.12], [0, 0.44, ease(0.15, 0.8)], [1, 1, look(0, -3, 0.55), ease(0.15, 0.8)]] });
		const face = cut(
			melt(5, ball(0, 71, 0, 11.5, 11, 12), limb([0, 68, 6], [0, 64, 13], 8, 5.4), mirror(limb([3, 75, 11], [12, 78, 6], 2.6, 3)), mirror(limb([9, 68, 9], [10.5, 64, 0], 2.8, 3.2))),
			slab(-40, 40, -40, 40, 61.5, 40), mirror(ball(6, 71, 12.4, 3.6, 2.7, 5)), mirror(ball(1.6, 66, 19, 1.1, 2.4, 3)), limb([0, 60, 0], [0, 60, 15], 6, 4),
		);
		head.fill(face, (x, y, z, depth) => (z > 3 && depth > -3 ? bone(x, y - 40, z) : hide(x, y, z, depth)));
		head.fill(mirror(ball(6, 71, 8.4, 4, 3.2, 1.6)), (x, y, z) => (head.get(x, y, z) === 'air' ? 'black_concrete' : null));
		const horn = grade(['black_concrete', 'blackstone', 'packed_mud', 'dripstone_block', 'bone_block'], 72, 112, { seed: 83, patch: 5, weight: 0.3 });
		head.fill(mirror(tube([[9, 76, -2], [23, 80, -8], [36, 88, -5], [39, 100, 6], [32, 112, 14]], [4.6, 4.2, 3.4, 2.1, 0.4], 10)), horn);
		head.fill(mirror(tube([[8, 80, -3], [13, 89, -8], [14, 98, -7], [10, 105, -2]], [3, 2.4, 1.5, 0.4])), horn);
		for (let k = -2; k <= 2; k++) head.fill(limb([k * 2.6, 81 - abs(k) * 0.6, 6], [k * 3.4, 88 - abs(k) * 1.6, 9], 1.2, 0.35), 'bone_block');
		for (const side of [-1, 1]) for (let k = 0; k < 5; k++) head.fill(limb([side * (1.6 + k * 1.35), 62.4, 17 - k * k * 0.75], [side * (1.6 + k * 1.35), 57.5 + (k === 2 ? -2 : k * 0.3), 17.4 - k * k * 0.75], 1.05, 0.3), 'calcite');
		const eyes = p.part([-10, 68, 8, 10, 75, 13], { parent: head, emissive: true, show: 0.12 });
		eyes.fill(mirror(ball(6, 71, 10.6, 2, 1.1, 1)), 'redstone_block');
		const jaw = p.part([-16, 44, -8, 16, 66, 24], { parent: head, pivot: [0, 61, -2], pose: [[0, 0.1], [0, 0.42, ease(0.55, 0.95)], [0, 0.02, wave(0.9, 0)]] });
		jaw.fill(cut(mirror(tube([[10, 60, -2], [9.6, 57, 5], [6, 55.5, 12], [0.5, 55, 15.5]], [2.8, 2.5, 2.4, 2.4])), slab(-20, 60.6, 2, 20, 70, 40)), (x, y, z) => bone(x, y - 40, z));
		for (const side of [-1, 1]) for (let k = 0; k < 4; k++) jaw.fill(limb([side * (1.4 + k * 1.7), 56.6, 15.4 - k * k * 0.9], [side * (1.4 + k * 1.7), 60.6 + (k === 1 ? 2 : 0), 15.6 - k * k * 0.9], 1, 0.3), 'calcite');

		for (let k = 0; k < 40; k++) {
			const a = rng.range(0, PI * 2), d = rng.range(44, 78), x = Math.round(sin(a) * d), z = Math.round(cos(a) * d);
			if (z > 0 && (abs(x) < 9 || abs(Math.atan2(x, z) - p.kind.view[0]) < 0.4)) continue;
			const y = p.height(x, z), tall = rng.range(3, 9);
			v.fill(limb([x, y - 1, z], [x + rng.range(-2, 2), y + tall, z + rng.range(-2, 2)], rng.range(1, 2.2), 0.3), hide);
		}
		const spots = [];
		for (let z = 74; z > 26; z -= 8) for (const x of [-9, 8]) {
			const y = p.height(x, z);
			for (let h = 0; h < 3; h++) v.put(x, y + h, z, 'polished_blackstone');
			spots.push([x, y + 3, z]);
		}
		lights(p, spots, 'shroomlight', 0.02, 0.4);
		p.rift({ at: [0, 14, -10], size: [17, 30], shape: 'tear' });
		v.lamp(0, 4, -4, 15);
		v.lamp(0, 16, -4, 15);
		v.lamp(0, 28, -4, 15);
	}

	function arvore(p) {
		const v = p.land([106, 68], { blight: 50, dead: ['podzol', 'coarse_dirt', 'rooted_dirt', 'podzol', 'coarse_dirt', 'gravel'], path: 4 });
		D.Giants.arvore(p, v);
		// Quem ela já pegou continua pendurado.
		for (const [x, z, top, drop] of [[-17, -6, 44, 17], [19, -3, 42, 13], [-25, -20, 42, 9], [27, -14, 40, 21]]) {
			for (let h = 0; h < drop; h++) v.put(x, top - h, z, 'iron_chain');
			for (let y = 0; y < 5; y++) for (let a = -1; a <= 1; a++) for (let b = -1; b <= 1; b++) if (y === 0 || y === 4) v.put(x + a, top - drop - y, z + b, 'dark_oak_planks'); else if (a || b) v.put(x + a, top - drop - y, z + b, 'iron_bars');
			v.put(x, top - drop - 3, z, 'skeleton_skull');
		}
		const spots = [];
		for (let z = 58; z > 18; z -= 7) for (const x of [-7, 6]) {
			const y = p.height(x, z);
			for (let h = 0; h < 3; h++) v.put(x, y + h, z, 'dark_oak_fence');
			spots.push([x, y + 3, z]);
		}
		lights(p, spots, 'soul_lantern', 0.02, 0.4);
		p.rift({ at: [0, 11, -7], size: [13, 24], shape: 'round' });
		v.lamp(0, 6, 0, 15);
		v.lamp(0, 16, 0, 15);
	}

	function montanha(p) {
		const { rng } = p;
		const v = p.land([112, 70], { blight: 66, dead: ['snow_block', 'snow_block', 'packed_ice', 'snow_block', 'snow_block', 'packed_ice', 'snow_block'], frost: true, path: 4 });
		D.Giants.montanha(p, v);
		// Quem chegou antes e não achou fogo a tempo.
		for (const [x, z] of [[-13, 47], [-19, 36], [-16, 60], [-30, 50], [31, 40]]) {
			const y = p.height(x, z), tall = rng.int(4, 6);
			v.fill(custom([x - 3, y - 1, z - 3, x + 3, y + tall + 1, z + 3], (a, b, c) => hypot(a - x - 0.5, c - z - 0.5) - 2.3 + D.noise(a, b, c, 177) - max(0, y + 1 - b) * 0.4), (a, b, c, depth) => (depth < -1.1 ? null : 'ice'));
			for (let h = 0; h < 2; h++) v.put(x, y + h, z, 'bone_block');
			v.put(x, y + 2, z, 'skeleton_skull');
		}
		for (let k = 0; k < 26; k++) {
			const a = rng.range(0, PI * 2), d = rng.range(42, 60), x = Math.round(sin(a) * d), z = Math.round(cos(a) * d);
			if (z > 0 && (abs(x) < 12 || abs(Math.atan2(x, z) - p.kind.view[0]) < 0.3)) continue;
			if (v.solid(x, p.height(x, z) + 1, z)) continue;
			if (k % 3) pine(v, x, p.height(x, z), z, rng.int(7, 13));
			else v.fill(limb([x, p.height(x, z) - 1, z], [x + rng.range(-2, 2), p.height(x, z) + rng.range(5, 11), z + rng.range(-2, 2)], rng.range(1.4, 2.4), 0.3), 'packed_ice');
		}
		const spots = [];
		for (let z = 70; z > 46; z -= 7) for (const x of [-8, 7]) {
			const y = p.height(x, z);
			for (let h = 0; h < 2; h++) v.put(x, y + h, z, 'cobblestone_wall');
			spots.push([x, y + 2, z]);
		}
		lights(p, spots, 'campfire', 0.02, 0.3);
		p.rift({ at: [0, 9.5, -7], size: [14, 19], shape: 'round' });
		v.lamp(0, 5, -3, 15);
		v.lamp(0, 14, -3, 15);
	}

	function dragao(p) {
		const { rng } = p;
		const v = p.land([128, 98], { blight: 62, dead: ['gravel', 'coarse_dirt', 'gray_concrete_powder', 'cobblestone', 'coarse_dirt', 'gravel'], path: 5 });
		const wall = grade(['blackstone', 'cobbled_deepslate', 'deepslate_bricks', 'cracked_stone_bricks', 'stone_bricks', 'cracked_deepslate_bricks'], -6, 40, { seed: 141, patch: 5, weight: 0.8 });
		const ruin = (x, z, top) => top + (D.noise(x / 5, 1, z / 5, 143) - 0.5) * 9;
		// Portão do castelo que ele queimou: duas torres, o arco e o que sobrou da muralha.
		for (const side of [-1, 1]) {
			v.fill(custom([side * 17 - 10, -5, -20, side * 17 + 10, 36, 4], (x, y, z) => max(hypot(x - side * 17, z + 8) - 8.5 - (y > 24 && y < 29 ? 1.2 : 0), y - (y > 26 && (Math.floor(x) + Math.floor(z)) % 4 < 2 ? 31 : 29))), wall);
			for (const y of [9, 18]) v.clear(slab(side * 17 - 0.8, y, -2, side * 17 + 0.8, y + 4, 3));
		}
		v.fill(custom([-60, -5, -12, 60, 24, -4], (x, y, z) => max(abs(z + 8) - 3, abs(x) - 58, y - ruin(x, z, 17 - abs(x) * 0.13))), wall);
		v.fill(slab(-10, -4, -14, 10, 29, -2), wall);
		v.clear(custom([-7, 0, -16, 7, 22, 2], (x, y) => max(abs(x) - 6.5, y - 21 + x * x * 0.13, -y)));
		for (let k = -3; k <= 3; k++) for (let y = 17; y < 21; y++) v.put(k * 2, y, -4, 'iron_bars');
		D.Giants.dragao(p, v, [0, 46, -8]);
		// Correntes presas nas torres: não seguram mais nada.
		for (const side of [-1, 1]) for (const [from, to] of [[[side * 12, 40, -2], [side * 23, 28, 0]], [[side * 10, 34, -18], [side * 34, 2, -26]]]) {
			const long = hypot(...from.map((q, i) => q - to[i]));
			for (let t = 0; t < long; t++) {
				const [x, y, z] = from.map((q, i) => Math.floor(D.lerp(q, to[i], t / long) - (i === 1 ? sin(t / long * PI) * 4 : 0)));
				v.put(x, y, z, 'iron_block');
				if (t % 3) v.put(x, y + 1, z, 'iron_block');
			}
		}
		for (let k = 0; k < 34; k++) {
			const a = rng.range(0, PI * 2), d = rng.range(30, 66), x = Math.round(sin(a) * d), z = Math.round(cos(a) * d);
			if (z > 0 && (abs(x) < 9 || abs(Math.atan2(x, z) - p.kind.view[0]) < 0.4)) continue;
			const y = p.height(x, z);
			if (rng.chance(0.5)) v.fill(slab(x - 3, y - 2, z, x + 3, y + rng.int(2, 7), z + 1), wall);
			else v.fill(ball(x, y, z, 2, 1.4, 2), wall);
			if (rng.chance(0.4)) v.put(x, y + 2, z + 2, 'campfire');
		}
		const spots = [];
		for (let z = 66; z > 10; z -= 8) for (const x of [-9, 8]) {
			const y = p.height(x, z);
			for (let h = 0; h < 4; h++) v.put(x, y + h, z, 'cobblestone_wall');
			spots.push([x, y + 4, z]);
		}
		lights(p, spots, 'lantern', 0.02, 0.4);
		p.rift({ at: [0, 10.5, -8], size: [12.4, 21], shape: 'rect' });
		v.lamp(0, 5, -4, 15);
		v.lamp(0, 15, -4, 15);
	}

	function abissal(p) {
		const pool = (x, z) => bowl(0, -4, 40, 12, 0.2)(x, z);
		const pier = (x, z) => (z > -8 && abs(x + (D.noise(z / 6, 2, 0, 151) - 0.5) * 2) < 5 ? 1 : 0);
		const v = p.land([138, 124], { blight: 72, dead: ['gravel', 'sand', 'prismarine', 'sand', 'gravel', 'clay'], path: 6, relief: (x, z) => pool(x, z) * (1 - pier(x, z)) });
		for (let z = -48; z < 44; z++) for (let x = -46; x <= 46; x++) for (let y = p.height(x, z); y < -2; y++) v.put(x, y, z, 'water');
		for (let z = -8; z < 42; z++) for (let x = -5; x <= 4; x++) if (v.solid(x, -1, z)) v.put(x, -1, z, D.noise(x / 3, 1, z / 3, 153) > 0.45 ? 'prismarine_bricks' : 'dark_prismarine');

		// O corpo atrás da boca, com um olho de cada lado.
		const hide = cracked(grade(['black_concrete', 'blue_terracotta', 'cyan_terracotta', 'dark_prismarine', 'warped_wart_block', 'cyan_terracotta'], -6, 80, { seed: 157, patch: 6, weight: 0.75 }), 'prismarine', { seed: 159, scale: 9, width: 0.025 });
		const ring = custom([-23, -9, -20, 23, 38, 6], (x, y, z) => hypot(hypot(x, y - 14) - 15.5, (z + 6) * 0.8) - 5.6 + sin(Math.atan2(y - 14, x) * 9) * 0.7);
		v.fill(cut(melt(8, ring, ball(0, 32, -30, 25, 36, 19), limb([0, 60, -34], [0, 82, -44], 13, 3), mirror(limb([16, 8, -22], [30, -8, -34], 9, 7))), ball(0, 14, -4, 11.5, 13.6, 16), mirror(ball(17, 36, -13, 4.6, 5.6, 5))), hide);
		v.fill(slab(-6, -4, -14, 6, 0, 2), 'dark_prismarine');
		for (let k = 0; k < 26; k++) {
			const a = k / 26 * PI * 2, long = k % 2 ? 6.5 : 4.2, [s, c] = [sin(a), cos(a)];
			if (c < -0.72) continue;
			v.fill(limb([s * 13.2, 14 + c * 14.4, -3 - (k % 2) * 3], [s * (13 - long), 14 + c * (14 - long), 0 - (k % 2) * 3], 1.35, 0.3), k % 3 ? 'calcite' : 'bone_block');
		}
		const eyes = p.part([-24, 28, -20, 24, 44, -8], { emissive: true, show: 'open' });
		eyes.fill(mirror(ball(17.4, 36, -13.6, 3.4, 4.4, 3.6)), (x, y, z) => (abs(abs(x + 0.5) - 17.6) < 0.9 && z > -13 ? 'black_concrete' : D.cellNoise(x, y, z, 4) < 0.4 ? 'verdant_froglight' : 'ochre_froglight'));
		D.Giants.abissal(p);

		const spots = [];
		for (let z = 90; z > 6; z -= 9) for (const x of [-8, 7]) {
			const y = max(-2, p.height(x, z));
			for (let h = -6; h < 4; h++) if (h >= 0 || !v.solid(x, y + h, z)) v.put(x, y + h, z, 'prismarine_wall');
			spots.push([x, y + 4, z]);
		}
		lights(p, spots, 'sea_lantern', 0.02, 0.4);
		p.rift({ at: [0, 14, -9], size: [22, 27], shape: 'round' });
		v.lamp(0, 5, -3, 15);
		v.lamp(0, 14, -3, 15);
		v.lamp(0, 23, -3, 15);
	}

	/** Um portal por raridade, e dois da épica em diante, cada um com a própria terra atrás. `wake` e `open` são as distâncias em que ele acorda e termina de abrir. */
	D.Portals = [
		{ id: 'comum', name: 'A Cova', build: cova, text: 'As portas do túmulo abrem por dentro.', moves: 'As lanternas do cemitério acendem uma a uma e as portas se abrem.', storm: 0, wake: 38, open: 9, start: 46, view: [0.17, 0.1, 31, 12], sounds: [[0.05, 'bell', 0.7], [0.45, 'gate', 0.8]] },
		{ id: 'incomum', name: 'A Mandíbula', build: mandibula, text: 'O crânio esperava alguém chegar perto.', moves: 'Os olhos acendem e a boca se abre. A entrada é pela garganta.', storm: 0.15, wake: 44, open: 13, start: 56, view: [0.62, 0.05, 40, 13], sounds: [[0.12, 'fire', 0.6], [0.25, 'roar', 0.8]] },
		{ id: 'rara', name: 'Os Carrascos', build: carrascos, text: 'Duas espadas cruzadas. As duas são para você.', moves: 'Os capuzes seguem quem se aproxima. As espadas se descruzam para deixar passar.', storm: 0.35, wake: 54, open: 20, start: 66, view: [0.34, 0.03, 50, 21], sounds: [[0.12, 'bell', 0.45], [0.35, 'blocked', 0.4], [0.9, 'thud', 0.6]] },
		{ id: 'epica', name: 'A Garra', build: garra, text: 'Algo tentou sair. A mão conseguiu.', moves: 'Os dedos do meio se erguem e ficam sobre a cabeça de quem entra. O chão em volta se solta.', storm: 0.6, wake: 64, open: 24, start: 80, view: [0.85, 0.02, 66, 26], sounds: [[0.2, 'push', 0.5], [0.3, 'roar', 0.55], [0.7, 'thud', 0.6]] },
		{ id: 'arvore', rarity: 'epica', name: 'A Faminta', build: arvore, text: 'Nenhuma folha, há séculos. Ela aprendeu a comer outra coisa.', moves: 'Os galhos descem dos dois lados do caminho e o tronco se abre como uma boca.', storm: 0.5, wake: 58, open: 22, start: 74, view: [0.24, 0.02, 74, 28], sounds: [[0.15, 'leaves', 0.5], [0.3, 'push', 0.4], [0.55, 'roar', 0.5]] },
		{ id: 'montanha', rarity: 'epica', name: 'A Montanha', build: montanha, text: 'Aquele morro não estava no mapa. E morro não respira.', moves: 'A cabeça sai da neve, as mãos largam a boca e param dos dois lados do caminho. A entrada é a garganta.', storm: 0.6, wake: 70, open: 26, start: 86, view: [0.36, 0.02, 84, 29], sounds: [[0.1, 'wind', 0.5], [0.3, 'push', 0.35], [0.6, 'roar', 0.45]] },
		{ id: 'lendaria', name: 'O Olho', build: olho, text: 'Ele já estava olhando antes de você chegar.', moves: 'A pálpebra se abre e a íris segue o jogador. A entrada é a pupila.', storm: 0.8, wake: 78, open: 30, start: 92, view: [0.34, 0.0, 74, 31], sounds: [[0.2, 'push', 0.35], [0.3, 'warp', 0.4], [0.75, 'thunder', 0.6]] },
		{ id: 'dragao', rarity: 'lendaria', name: 'O Vigia de Ossos', build: dragao, text: 'As correntes eram para ele. Olhe de novo: estão soltas.', moves: 'As asas se abrem por cima do portão, a cabeça desce até o jogador e a garganta acende.', storm: 0.7, wake: 80, open: 30, start: 92, view: [0.45, 0.0, 88, 36], sounds: [[0.15, 'gate', 0.4], [0.3, 'roar', 0.45], [0.65, 'fire', 0.5]] },
		{ id: 'mitica', name: 'O Soberano', build: soberano, text: 'Isto é só a parte dele que coube aqui.', moves: 'A cabeça se curva até o jogador, a boca se abre e as costelas se afastam. A entrada é o peito.', storm: 1, wake: 92, open: 36, start: 112, view: [0.42, 0, 100, 47], sounds: [[0.12, 'fire', 0.5], [0.25, 'roar', 0.4], [0.5, 'thunder', 0.6], [0.6, 'gate', 0.35]] },
		{ id: 'abissal', rarity: 'mitica', name: 'O Afogador', build: abissal, text: 'O mar recuou deste lugar. Não foi a maré.', moves: 'Os oito braços se erguem da água em volta de quem passa, e os olhos se abrem atrás da boca.', storm: 0.9, wake: 90, open: 34, start: 108, view: [0.22, 0, 108, 42], sounds: [[0.12, 'wave', 0.4], [0.3, 'roar', 0.35], [0.6, 'thunder', 0.5]] },
	];

	for (const kind of D.Portals) kind.rarity ??= kind.id;

	D.buildPortal = function (id, seed = 'portal') {
		const kind = D.Portals.find((k) => k.id === id);
		const p = {
			...D.giantParts(), kind, rng: new D.Random(`${id}/${seed}`),
			land([half, tall], options) {
				this.world = new Volume(-half, -16, -half, half, tall, half);
				this.height = ground(this.world, options);
				trees(this.world, this.height, options.blight, this.rng.fork('mata'), kind.view[0]);
				this.blight = options.blight;
				return this.world;
			},
		};
		kind.build(p);
		D.bakeLight(p.world);
		// As peças móveis recebem o clarão do lugar onde estão quando o portal está fechado.
		for (const part of p.parts) {
			const [ox, oy, oz] = part.o;
			for (let y = 0; y < part.ny; y++) for (let z = 0; z < part.nz; z++) for (let x = 0; x < part.nx; x++) {
				const i = p.world.index(x + ox, y + oy, z + oz), light = i < 0 ? 0 : p.world.lamp[i];
				if (light > 1) part.lamp(x + ox, y + oy, z + oz, light);
			}
			D.bakeLight(part);
		}
		return p;
	};
})();
