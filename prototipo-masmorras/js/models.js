(function () {
	const D = globalThis.Dungeon;
	const game = globalThis.DungeonGameAssets ?? null;

	// Modelos simples, usados quando os do jogo não estão em local/.
	const COLORS = {
		zombie: ['#4d8a45', '#2b8c8c', '#3b3b87'], husk: ['#a08a5c', '#7a5f3c', '#5c4a30'], drowned: ['#4f9a8c', '#3d6e6a', '#5c6a4a'], zombie_villager: ['#5d8a4c', '#6b4a34', '#4a3626'], zombified_piglin: ['#d98a84', '#8a7a4a', '#6b8a4a'],
		skeleton: ['#cfcfcf', '#b8b8b8', '#a8a8a8'], stray: ['#b9c9cc', '#6d8488', '#8a9a9c'], bogged: ['#9aa87c', '#6f7d56', '#8a9470'], parched: ['#d9c79a', '#b09a6a', '#a08c60'], wither_skeleton: ['#2b2b2b', '#242424', '#1f1f1f'], witch: ['#b98a74', '#4a2f5c', '#3a2548'],
		vindicator: ['#9aa0a0', '#4a5456', '#2f3638'], pillager: ['#9aa0a0', '#5a3f34', '#3a4a5a'], evoker: ['#9aa0a0', '#34383a', '#c9a24a'], illusioner: ['#9aa0a0', '#3a5a9a', '#2f4a80'], enderman: ['#161616', '#111111', '#0d0d0d'], creaking: ['#8a857d', '#6d675f', '#5c564f'], warden: ['#0f3a40', '#12525a', '#0d2f36'],
		iron_golem: ['#cfc7ba', '#c4bbac', '#b8ae9f'], copper_golem: ['#c97a56', '#b86c4a', '#a86040'], piglin: ['#e0a07a', '#7a5a34', '#5a3f28'], piglin_brute: ['#e0a07a', '#2f2a26', '#d9b04a'], snow_golem: ['#e08a2a', '#f2f5f5', '#f2f5f5'], blaze: ['#f2c43a', '#c98a1f', '#8a5a14'], wither: ['#2a2a2a', '#1f1f1f', '#262626'], vex: ['#9ab4cc', '#8aa6c0', '#7a96b0'], breeze: ['#6f7fd6', '#a9b8f0', '#8a9ae0'],
		_player: ['#c49a7a', '#2aa3a3', '#3a3a8c'], _trader: ['#b98a74', '#2f4a8a', '#8a3a4a'],
	};
	const BEAST = { wolf: '#c9c4c0', fox: '#d97a2f', polar_bear: '#efefea', goat: '#d9cfc0', panda: '#e8e8e8', hoglin: '#c07a5a', zoglin: '#c98a84', ravager: '#5a5450', camel_husk: '#a08c60', mooshroom: '#a01f1f', spider: '#3a302a', cave_spider: '#1f3f4a' };

	const cuboid = (x, y, z, w, h, d, color) => {
		const [x1, y1, z1] = [x + w, y + h, z + d];
		const faces = [[[x, y, z], [x1, y, z], [x1, y, z1], [x, y, z1]], [[x, y1, z1], [x1, y1, z1], [x1, y1, z], [x, y1, z]], [[x, y, z], [x, y1, z], [x1, y1, z], [x1, y, z]], [[x1, y, z1], [x1, y1, z1], [x, y1, z1], [x, y, z1]], [[x, y, z1], [x, y1, z1], [x, y1, z], [x, y, z]], [[x1, y, z], [x1, y1, z], [x1, y1, z1], [x1, y, z1]]];
		return faces.map((f, k) => Object.assign(f.flatMap((p) => [...p, 0, 0]), { color: color.map((c) => c * [1.08, 0.7, 0.94, 0.9, 0.82, 0.82][k]) }));
	};
	const part = (x, y, z, quads, children = {}) => ({ pose: [x, y, z, 0, 0, 0, 1, 1, 1], quads, children });

	function simple(id) {
		const base = D.Mobs[id] ?? { height: 1.95 };
		if (COLORS[id]) {
			const [head, body, legs] = COLORS[id].map(D.hex);
			return part(0, 0, 0, [], {
				head: part(0, 0, 0, cuboid(-4, -8, -4, 8, 8, 8, head)), body: part(0, 0, 0, cuboid(-4, 0, -2, 8, 12, 4, body)), right_arm: part(-5, 2, 0, cuboid(-3, -2, -2, 4, 12, 4, head)), left_arm: part(5, 2, 0, cuboid(-1, -2, -2, 4, 12, 4, head)),
				right_leg: part(-2, 12, 0, cuboid(-2, 0, -2, 4, 12, 4, legs)), left_leg: part(2, 12, 0, cuboid(-2, 0, -2, 4, 12, 4, legs)),
			});
		}
		if (BEAST[id]) {
			const color = D.hex(BEAST[id]);
			const leg = (x, z) => part(x, 16, z, cuboid(-1.5, 0, -1.5, 3, 8, 3, color.map((c) => c * 0.8)));
			return part(0, 0, 0, [], { body: part(0, 12, 2, cuboid(-4, -4, -7, 8, 8, 14, color)), head: part(0, 11, -6, cuboid(-3.5, -5, -5, 7, 7, 6, color)), right_front_leg: leg(-3, -4), left_front_leg: leg(3, -4), right_hind_leg: leg(-3, 7), left_hind_leg: leg(3, 7) });
		}
		if (id === '_chest') {
			const wood = D.hex('#a3702c');
			return part(0, 0, 0, [], { bottom: part(0, 0, 0, cuboid(1, 0, 1, 14, 10, 14, wood)), lid: part(0, 9, 1, cuboid(1, 0, 0, 14, 5, 14, wood.map((c) => c * 1.1))), lock: part(0, 9, 1, cuboid(7, -2, 14, 2, 4, 1, [200, 200, 200])) });
		}
		const tones = { slime: '#6cc05a', magma_cube: '#5a1f0f', sulfur_cube: '#d9d44a', bee: '#e8b83a', phantom: '#4a5a8a', ghast: '#efefef', guardian: '#5a8a7a', elder_guardian: '#c4bca4', shulker: '#94678f', silverfish: '#8a9294', endermite: '#5c3a6b', pufferfish: '#e8b02a', zombie_nautilus: '#6a8a7a', _bell: '#e8c23a', _minecart: '#8a8a8a', _arrow: '#8a6a44' };
		const size = Math.max(4, base.height * 16), wide = Math.max(4, (base.width ?? 0.6) * 16);
		return part(0, 0, 0, [], { body: part(0, 24 - size, 0, cuboid(-wide / 2, 0, -wide / 2, wide, size, wide, D.hex(tones[id] ?? '#9a9a9a'))) });
	}

	const identity = [1, 0, 0, 0, 1, 0, 0, 0, 1, 0, 0, 0];

	function compose(m, pose, rx, ry, rz) {
		const [x, y, z, , , , sx, sy, sz] = pose;
		const cx = Math.cos(rx), nx = Math.sin(rx), cy = Math.cos(ry), ny = Math.sin(ry), cz = Math.cos(rz), nz = Math.sin(rz);
		const r = [cz * cy, cz * ny * nx - nz * cx, cz * ny * cx + nz * nx, nz * cy, nz * ny * nx + cz * cx, nz * ny * cx - cz * nx, -ny, cy * nx, cy * cx];
		const out = new Array(12);
		for (let i = 0; i < 3; i++) {
			for (let j = 0; j < 3; j++) out[i * 3 + j] = (m[i * 3] * r[j] + m[i * 3 + 1] * r[3 + j] + m[i * 3 + 2] * r[6 + j]) * [sx, sy, sz][j];
			out[9 + i] = m[i * 3] * x + m[i * 3 + 1] * y + m[i * 3 + 2] * z + m[9 + i];
		}
		return out;
	}

	const cache = new Map();
	const tileOf = (block) => D.blockQuads(block).find((q) => q.side === 'north' || q.side === 'south')?.tile ?? D.blockQuads(block)[0].tile;

	function bounds(node, m, box) {
		const here = compose(m, node.pose, node.pose[3], node.pose[4], node.pose[5]);
		for (const quad of node.quads) for (let k = 0; k < 20; k += 5) {
			const y = here[3] * quad[k] + here[4] * quad[k + 1] + here[5] * quad[k + 2] + here[10];
			box[0] = Math.min(box[0], y), box[1] = Math.max(box[1], y);
		}
		for (const child of Object.values(node.children)) bounds(child, here, box);
		return box;
	}

	function modelOf(id) {
		if (cache.has(id)) return cache.get(id);
		const entry = game?.mobs[id];
		const root = D.BossRigs?.[id]?.root ?? (entry ? game.models[entry.model] : simple(id));
		const box = bounds(root, identity, [Infinity, -Infinity]);
		const height = (box[1] - box[0]) / 16;
		const wanted = D.Mobs[id]?.height ?? height;
		const ratio = wanted / height;
		const model = { root, at: entry?.at ?? null, floor: box[1], scale: ratio > 1.35 || ratio < 0.74 ? ratio : 1, outer: game?.mobs[`${id}+`] ? modelOf(`${id}+`) : null };
		cache.set(id, model);
		return model;
	}

	/** Movimento por nome da parte, para servir em qualquer modelo. */
	function animate(name, m, state, angles) {
		const { swing, pace, time, head, attack, aim } = state;
		const left = name.startsWith('left');
		if (/leg/.test(name) && !/front_legs|middle_legs|back_legs/.test(name)) {
			const diagonal = /front|middle_hind/.test(name) !== left;
			angles[0] += Math.cos(swing + (diagonal ? Math.PI : 0)) * pace * 0.9;
			if (state.spider) angles[1] += Math.sin(swing + (diagonal ? 2 : 0)) * pace * 0.4;
		} else if (/_arm$|^arms$/.test(name)) {
			angles[0] += Math.cos(swing + (left ? 0 : Math.PI)) * pace * 0.7;
			if (state.arms === 'forward') angles[0] += -1.35;
			if (aim) angles[0] = -1.5, angles[1] += left ? 0.5 : -0.1;
			if (attack > 0 && !(left && state.arms !== 'forward')) angles[0] -= Math.sin(attack * Math.PI) * 1.9;
		} else if (name === 'head' && !state.fish) {
			angles[0] += head[1], angles[1] += head[0];
			if (attack > 0 && state.beast) angles[0] += Math.sin(attack * Math.PI) * 0.6;
		} else if (/wing/.test(name)) {
			angles[2] += Math.sin(time * (state.fast ? 2.6 : 0.35)) * (left ? -1 : 1) * (state.fast ? 0.7 : 0.45);
		} else if (/tail/.test(name)) {
			angles[1] += Math.sin(time * 0.2) * 0.25;
		} else if (/^rods$|part\d+$/.test(name)) {
			angles[1] += time * 0.12;
		} else if (name === 'lid' || name === 'lock') {
			angles[0] -= state.open * 1.4;
		}
	}

	const FORWARD = new Set(['zombie', 'husk', 'drowned', 'zombie_villager']);
	const FAST = new Set(['bee', 'vex']);

	/** Escreve um modelo no lote de desenho. `push` recebe posição, uv, cor e luz de cada canto. */
	D.drawModel = function (out, id, x, y, z, yaw, scale, state, light, color) {
		const model = modelOf(id);
		const full = { swing: 0, pace: 0, time: 0, head: [0, 0], attack: 0, aim: false, open: 0, arms: FORWARD.has(id) ? 'forward' : '', spider: /spider/.test(id), fast: FAST.has(id), beast: !!BEAST[id], fish: /guardian/.test(id), ...state };
		const s = scale * model.scale / 16;
		const c = Math.cos(yaw), n = Math.sin(yaw);
		// Espaço do modelo: y para baixo e frente em -z. Aqui a frente passa a ser a do jogo.
		const tall = s * (state.squash ?? 1);
		const m = id === '_chest' ? [c * s, 0, n * s, 0, s, 0, -n * s, 0, c * s, x, y, z] : [c * s, 0, -n * s, 0, -tall, 0, -n * s, 0, -c * s, x, y + model.floor * tall, z];
		let target = out;
		const walk = (node, name, matrix, at) => {
			const angles = [node.pose[3], node.pose[4], node.pose[5]];
			let { pose } = node;
			const shift = full.joints?.[name];
			if (shift) pose = pose.map((v, k) => (k < 3 ? v + shift[k] : v)), angles.forEach((v, k) => { angles[k] = v + shift[k + 3]; });
			else if (!full.joints) animate(name, model, full, angles);
			const here = compose(matrix, pose, ...angles);
			for (const quad of node.quads) {
				const tone = quad.color ?? [255, 255, 255];
				const tile = quad.block && tileOf(quad.block), lit = quad.glow ? [2, 1] : light;
				const p = [];
				for (let k = 0; k < 20; k += 5) p.push([
					here[0] * quad[k] + here[1] * quad[k + 1] + here[2] * quad[k + 2] + here[9], here[3] * quad[k] + here[4] * quad[k + 1] + here[5] * quad[k + 2] + here[10], here[6] * quad[k] + here[7] * quad[k + 1] + here[8] * quad[k + 2] + here[11],
					quad.block ? quad[k + 3] : at ? at[0] + quad[k + 3] * at[2] : 0, quad.block ? quad[k + 4] : at ? at[1] + quad[k + 4] * at[3] : 0,
				]);
				const ax = p[1][0] - p[0][0], ay = p[1][1] - p[0][1], az = p[1][2] - p[0][2], bx = p[2][0] - p[0][0], by = p[2][1] - p[0][1], bz = p[2][2] - p[0][2];
				const nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx;
				const shade = 0.78 + 0.22 * (ny / (Math.hypot(nx, ny, nz) || 1));
				for (const v of p) target.vertex(v[0], v[1], v[2], v[3], v[4], tile ?? (at ? -1 : 0), tone[0] / 255 * color[0] * shade, tone[1] / 255 * color[1] * shade, tone[2] / 255 * color[2] * shade, color[3], lit);
			}
			for (const [key, child] of Object.entries(node.children)) walk(child, key, here, at);
		};
		walk(model.root, 'raiz', m, model.at);
		if (!model.outer) return;
		if (/slime|sulfur/.test(id)) target = state.clear ?? out;
		walk(model.outer.root, 'raiz', m, model.outer.at);
	};

	D.modelHeight = (id) => modelOf(id);
})();
