(function () {
	const D = globalThis.Dungeon;
	const { sin, cos, min, max, floor, PI } = Math;
	const game = globalThis.DungeonGameAssets ?? null;

	const part = (x, y, z, quads = [], children = {}, turn = [0, 0, 0]) => ({ pose: [x, y, z, ...turn, 1, 1, 1], quads: quads.flat(), children });

	/** Caixa revestida com a textura de um bloco, um pixel por unidade. */
	function clad(x, y, z, w, h, d, block, { tone = 1, glow = false } = {}) {
		const quads = [];
		const face = (origin, a, b, wide, tall, shade) => {
			for (let i = 0; i < wide; i += 16) for (let j = 0; j < tall; j += 16) {
				const p = min(16, wide - i), q = min(16, tall - j);
				const u = floor((16 - p) / 2) / 16, v = floor((16 - q) / 2) / 16;
				const at = (s, t) => origin.map((o, k) => o + a[k] * (i + s * p) + b[k] * (j + t * q));
				const quad = [[0, 0], [0, 1], [1, 1], [1, 0]].flatMap(([s, t]) => [...at(s, t), u + s * p / 16, v + t * q / 16]);
				quads.push(Object.assign(quad, { block, glow, color: [255, 255, 255].map((c) => c * tone * (glow ? 1 : shade)) }));
			}
		};
		face([x, y, z], [1, 0, 0], [0, 1, 0], w, h, 0.92);
		face([x + w, y, z + d], [-1, 0, 0], [0, 1, 0], w, h, 0.86);
		face([x, y, z + d], [0, 0, -1], [0, 1, 0], d, h, 0.8);
		face([x + w, y, z], [0, 0, 1], [0, 1, 0], d, h, 0.8);
		face([x, y, z + d], [1, 0, 0], [0, 0, -1], w, d, 1.05);
		face([x, y + h, z], [1, 0, 0], [0, 0, 1], w, d, 0.6);
		return quads;
	}

	const IRON = 'iron_block', STEEL = 'polished_andesite', DARK = 'polished_deepslate';
	const FUR = 'white_wool', SNOW = 'snow_block', PAW = 'blue_ice', HORN = 'stripped_pale_oak_wood';

	const both = (build) => ({ ...build('right', -1), ...build('left', 1) });
	/** Caixa espelhada: `x` conta a partir do meio do corpo para fora. */
	const out = (side, x, y, z, w, h, d, ...rest) => clad(side > 0 ? x : -x - w, y, z, w, h, d, ...rest);

	/** Feito por nós a partir da imagem de referência. Não usa nada do Mowzie's Mobs. */
	function wroughtnaut() {
		const axe = part(0, 12, 0, [
			clad(-1.5, -1.5, -32, 3, 3, 50, DARK, { tone: 0.75 }), clad(-2.5, -4, -27, 5, 8, 9, STEEL),
			clad(-1, -14, -29, 2, 11, 13, IRON, { tone: 0.72 }), clad(-1, 3, -29, 2, 11, 13, IRON, { tone: 0.72 }),
			clad(-0.8, -19, -33, 1.6, 6, 21, IRON, { tone: 0.86 }), clad(-0.8, 13, -33, 1.6, 6, 21, IRON, { tone: 0.86 }),
		]);
		const horn = (name, s) => ({
			[`${name}_horn`]: part(s * 5, -6, 0, [out(s, 0, -2, -2, 7, 4, 4, IRON, { tone: 0.8 })], { [`${name}_horn_tip`]: part(s * 5.5, 0, 0, [out(s, -1.5, -14, -1.5, 3, 14, 3, IRON, { tone: 0.9 })], {}, [0, 0, s * 0.18]) }, [0, 0, s * -0.35]),
		});
		const arm = (name, s) => ({
			[`${name}_arm`]: part(s * 12, -9, 0, [out(s, -3, -7, -7, 13, 11, 14, IRON, { tone: 0.74 }), out(s, -4, -8, -5, 4, 7, 10, STEEL), out(s, -1, 4, -3, 6, 9, 6, DARK)], {
				[`${name}_forearm`]: part(s * 2, 12, 0, [out(s, -4, -1, -4, 8, 11, 8, IRON, { tone: 0.66 }), out(s, -3, 9, -3.5, 6, 6, 7, STEEL, { tone: 0.75 })], s < 0 ? { axe } : {}),
			}),
		});
		const leg = (name, s) => ({
			[`${name}_leg`]: part(s * 5.5, 4, 0, [out(s, -3, 0, -3, 6, 10, 6, DARK), out(s, -3.5, 1, -4.5, 8, 7, 9, IRON, { tone: 0.68 })], {
				[`${name}_shin`]: part(0, 9, 0, [out(s, -3.5, -2, -5, 7, 5, 4, STEEL), out(s, -3, 0, -3, 6, 9, 6, IRON, { tone: 0.62 }), out(s, -4, 8, -7, 8, 3, 11, STEEL, { tone: 0.8 })]),
			}),
		});
		return part(0, 0, 0, [], {
			...both(leg),
			body: part(0, 4, 0, [clad(-6, -8, -4, 12, 9, 8, DARK), clad(-4, -1, -5, 8, 14, 1, DARK, { tone: 0.7 }), clad(-4, -1, 4, 8, 12, 1, DARK, { tone: 0.7 })], {
				chest: part(0, -7, 0, [clad(-12, -14, -8, 24, 13, 15, IRON, { tone: 0.78 }), clad(-6, -11, -9, 12, 7, 1, STEEL, { tone: 0.7 }), clad(-7, -1, -5, 14, 3, 10, STEEL, { tone: 0.7 })], {
					head: part(0, -13, -5, [
						clad(-5, -10, -5, 10, 11, 10, STEEL, { tone: 0.85 }), clad(-5.5, -11, -5.5, 11, 4, 11, IRON, { tone: 0.62 }), clad(-3.5, -7, -5.3, 7, 8, 1, 'black_concrete', { tone: 0.4 }),
						clad(-3.2, -6, -5.6, 2.4, 1.6, 0.5, 'redstone_block', { tone: 1.6, glow: true }), clad(0.8, -6, -5.6, 2.4, 1.6, 0.5, 'redstone_block', { tone: 1.6, glow: true }),
					], both(horn)),
					...both(arm),
				}, [0.22, 0, 0]),
			}),
		});
	}

	/** Também nosso, só inspirado na imagem de referência. */
	function frostmaw() {
		const teeth = (y, h, z, count, wide) => Array.from({ length: count }, (_, k) => clad(-wide / 2 + k * wide / count + 0.4, y, z, 1.4, h, 1.4, 'bone_block')).flat();
		const arm = (name, s) => ({
			[`${name}_arm`]: part(s * 14, -12, -6, [out(s, -3, -6, -7, 13, 19, 14, SNOW, { tone: 1.3 }), out(s, -2, 11, -6, 11, 4, 12, FUR, { tone: 1.04 })], {
				[`${name}_forearm`]: part(s * 3, 13, 0, [out(s, -6, -1, -6, 12, 12, 12, FUR, { tone: 1.17 }), out(s, -6.5, 8, -6.5, 13, 5, 13, SNOW, { tone: 1.12 })], {
					[`${name}_hand`]: part(0, 12, 0, [out(s, -6, 0, -7, 12, 6, 13, PAW), out(s, -6, 1, -12, 3, 5, 6, PAW, { tone: 0.92 }), out(s, -2, 1, -13, 3, 5, 7, PAW, { tone: 0.92 }), out(s, 2, 1, -12, 3, 5, 6, PAW, { tone: 0.92 }), out(s, -9, 0, -5, 4, 5, 5, PAW, { tone: 1.03 })]),
				}),
			}),
		});
		const leg = (name, s) => ({ [`${name}_leg`]: part(s * 8, 9, 10, [out(s, -4, -3, -5, 9, 15, 10, FUR, { tone: 1.01 }), out(s, -4.5, 11, -9, 10, 4, 14, PAW, { tone: 0.92 })]) });
		const antler = (name, s) => ({
			[`${name}_antler`]: part(s * 7, -9, -2, [out(s, -3, -6, -4, 8, 8, 8, HORN, { tone: 0.68 }), out(s, 3, -10, -3, 9, 7, 7, HORN, { tone: 0.61 }), out(s, 9, -17, -2, 5, 10, 5, HORN, { tone: 0.72 }), out(s, 3, -16, -2, 4, 8, 4, HORN, { tone: 0.72 }), out(s, 11, -9, -8, 4, 4, 7, HORN, { tone: 0.58 })]),
		});
		const eye = (s) => [out(s, 4, -8, -15.4, 5, 4, 0.5, 'packed_ice', { glow: true }), out(s, 5.5, -7, -15.8, 2, 2, 0.5, 'ochre_froglight', { tone: 1.2, glow: true })].flat();
		const rune = [[-3, -9, 6, 1], [-3, -4, 6, 1], [-4, -8, 1, 4], [3, -8, 1, 4], [-1, -7, 2, 2]].map(([x, z, w, d]) => clad(x, -1.2, z, w, 0.5, d, 'packed_ice', { tone: 1.1, glow: true })).flat();
		return part(0, 0, 0, [], {
			...both(leg),
			body: part(0, 4, 2, [clad(-14, -23, -10, 28, 24, 22, FUR, { tone: 1.3 }), clad(-12, -27, -6, 24, 5, 17, SNOW, { tone: 1.3 }), clad(-15, -4, -11, 30, 8, 24, FUR, { tone: 1.01 }), clad(-10, -8, 10, 20, 12, 5, SNOW, { tone: 1.1 })], {
				head: part(0, -12, -10, [clad(-11, -11, -15, 22, 10, 16, SNOW, { tone: 1.3 }), clad(-12, -3, -9, 24, 3, 11, FUR, { tone: 1.04 }), clad(-10, -1.4, -14, 20, 0.6, 14, 'red_wool', { tone: 0.35 }), teeth(-1, 3, -14.6, 9, 20), eye(1), eye(-1)], {
					...both(antler),
					jaw: part(0, 1, 0, [clad(-10, 0, -14, 20, 5, 15, FUR, { tone: 1.14 }), clad(-9, -0.6, -13, 18, 0.7, 13, 'red_wool', { tone: 0.45 }), teeth(-2.4, 2.6, -13.8, 7, 18), rune], {}, [0.3, 0, 0]),
				}),
				...both(arm),
			}),
		});
	}

	/** Usado só quando o dragão do Ice and Fire não está em local/. */
	function plainDragon() {
		const red = 'red_wool', dark = 'red_concrete';
		const wing = (name, s) => ({ [`${name}_wing`]: part(s * 4, -4, -2, [out(s, 0, 0, -2, 34, 2, 3, dark), out(s, 0, 0.6, 1, 32, 0.6, 20, red, { tone: 0.6 })], {}, [0, 0, s * -0.35]) });
		const leg = (name, s, z) => ({ [`${name}_leg${z}`]: part(s * 5, 10, z, [out(s, -2, 0, -2, 4, 14, 5, dark)]) });
		return part(0, 0, 0, [], {
			...both((n, s) => leg(n, s, -8)), ...both((n, s) => leg(n, s, 8)), ...both(wing),
			body: part(0, 6, 0, [clad(-5, -6, -12, 10, 12, 26, red)], {
				neck: part(0, -2, -11, [clad(-3, -4, -16, 6, 7, 18, red)], { head: part(0, 0, -15, [clad(-4, -5, -10, 8, 8, 11, red), clad(-3, -2, -16, 6, 4, 7, dark), clad(-3.5, -3, -10.4, 2, 1.5, 0.5, 'ochre_froglight', { glow: true }), clad(1.5, -3, -10.4, 2, 1.5, 0.5, 'ochre_froglight', { glow: true })], {}, [0.5, 0, 0]) }, [-0.6, 0, 0]),
				tail: part(0, -2, 13, [clad(-3, -3, 0, 6, 6, 18, red), clad(-2, -2, 17, 4, 4, 18, dark)], {}, [-0.15, 0, 0]),
			}),
		});
	}

	const ease = (a, b, t) => { const k = D.clamp((t - a) / (b - a), 0, 1); return k * k * (3 - 2 * k); };
	const turned = (x = 0, y = 0, z = 0) => [0, 0, 0, x, y, z];
	const stride = (s, reach) => [cos(s.swing) * s.pace * reach, -cos(s.swing) * s.pace * reach];

	function poseWroughtnaut(s) {
		const [a, b] = stride(s, 0.7), breath = sin(s.time * 0.08) * 0.03;
		const pose = {
			right_leg: turned(a), left_leg: turned(b), right_shin: turned(max(0, -a) * 0.9), left_shin: turned(max(0, -b) * 0.9), chest: turned(breath), head: turned(-0.2, s.head[0]),
			right_arm: turned(-0.35 + b * 0.3, 0, 0.12), right_forearm: turned(-0.95), axe: turned(0.75, 0.5), left_arm: turned(-0.2 + a * 0.4, 0, -0.14), left_forearm: turned(-0.7),
		};
		const hold = (raise, bend) => Object.assign(pose, { right_arm: turned(raise, 0, -0.25), right_forearm: turned(bend), axe: turned(0.1), left_arm: turned(raise, 0, 0.45), left_forearm: turned(bend) });
		if (s.stun) {
			hold(-0.95, -0.1);
			pose.chest = turned(0.55 + sin(s.time * 0.5) * 0.04), pose.axe = turned(0.65), pose.head = turned(0.2);
		} else if (s.act === 'cleave') {
			const down = ease(19, 23, s.elapsed);
			hold(-2.7 * ease(0, 14, s.elapsed) + down * 1.75, -0.3 + down * 0.2);
			pose.chest = turned(-0.35 + down * 0.9), pose.axe = turned(-0.4 + down * 1.05);
		} else if (s.act === 'whirl') {
			hold(-1.35, -0.1);
			pose.axe = turned(1.5, PI / 2), pose.chest = turned(0.1, -0.5 * (1 - ease(12, 20, s.elapsed)));
		} else if (s.act === 'charge') pose.chest = turned(0.45), pose.left_arm = turned(-1.3, 0.6), pose.left_forearm = turned(-0.4);
		else if (s.act || s.phasing) hold(-2.4 + ease(16, 24, s.elapsed) * 1.4, -0.4);
		else if (s.attack) pose.right_arm = turned(-0.4 - sin(s.attack * PI) * 1.9, 0, 0.1), pose.chest = turned(sin(s.attack * PI) * 0.15, 0.3 * s.attack);
		return pose;
	}

	function poseFrostmaw(s) {
		const [a, b] = stride(s, 0.55), breath = sin(s.time * 0.07);
		const pose = {
			right_leg: turned(a), left_leg: turned(b), body: turned(0.06 + breath * 0.015), head: turned(-0.05 + breath * 0.02, s.head[0] * 0.7), jaw: turned(-0.15 + breath * 0.04),
			right_arm: turned(b * 0.9 - 0.1, 0, 0.12), left_arm: turned(a * 0.9 - 0.1, 0, -0.12), right_forearm: turned(-0.15), left_forearm: turned(-0.15), right_hand: turned(0.2), left_hand: turned(0.2),
		};
		const arms = (raise, open, bend) => Object.assign(pose, { right_arm: turned(raise, 0, open), left_arm: turned(raise, 0, -open), right_forearm: turned(bend), left_forearm: turned(bend) });
		if (s.stun) arms(-0.5, 0.35, -0.6), pose.body = turned(0.3), pose.head = turned(0.35, sin(s.time * 0.25) * 0.25), pose.jaw = turned(0.2);
		else if (s.phasing) arms(-0.7, 0.9, -0.5), pose.head = turned(-0.6), pose.jaw = turned(0.6 + sin(s.time) * 0.05), pose.body = turned(-0.25);
		else if (s.act === 'frost') {
			const open = ease(4, 22, s.elapsed);
			pose.head = turned(-0.35 + ease(20, 28, s.elapsed) * 0.45), pose.jaw = turned(open * 0.6), pose.body = turned(-0.12);
		} else if (s.act === 'leap') arms(-2.4 + ease(16, 26, s.elapsed) * 2, 0.3, -0.3), pose.body = turned(-0.3 + ease(14, 26, s.elapsed) * 0.6);
		else if (s.act) arms(-2.5 + ease(14, 22, s.elapsed) * 2, 0.25, -0.4), pose.jaw = turned(0.35);
		else if (s.attack) pose.right_arm = turned(-sin(s.attack * PI) * 2, -0.3), pose.body = turned(0.1, sin(s.attack * PI) * 0.3), pose.jaw = turned(0.3);
		return pose;
	}

	const frames = game?.poses?.fire_dragon;
	const row = (name, count) => Array.from({ length: count }, (_, k) => `${name}${k + 1}`);
	const WALK = row('walk', 4), FLIGHT = row('flight', 6), BITE = row('bite', 3), ROAR = row('roar', 3), BLAST = row('wing_blast', 7);
	const short = (v) => v - PI * 2 * Math.round(v / (PI * 2));

	/** Mistura poses prontas do mod. Cada peça guarda só a diferença para a pose em pé. */
	function blend(weights) {
		const pose = {};
		for (const [name, weight] of weights) if (weight > 0.001) for (const key in frames[name]) {
			const to = frames[name][key], from = frames.ground[key], sum = pose[key] ??= [0, 0, 0, 0, 0, 0];
			for (let k = 0; k < 6; k++) sum[k] += weight * (k < 3 ? to[k] - from[k] : short(to[k] - from[k]));
		}
		return pose;
	}
	const cycle = (list, at, weight = 1) => {
		const place = ((at % 1) + 1) % 1 * list.length, k = floor(place), t = place - k;
		return [[list[k], (1 - t) * weight], [list[(k + 1) % list.length], t * weight]];
	};
	const along = (list, at) => cycle(list, min(at, 0.999) * (list.length - 1) / list.length);

	function poseDragon(s) {
		if (!frames) {
			const beat = sin(s.time * (s.fly ? 0.35 : 0.06)) * (s.fly ? 0.7 : 0.08), [a, b] = stride(s, 0.6);
			return { right_wing: turned(0, 0, beat), left_wing: turned(0, 0, -beat), 'right_leg-8': turned(a), 'left_leg-8': turned(b), right_leg8: turned(b), left_leg8: turned(a), neck: turned(s.act === 'firestream' ? 0.4 : 0, s.head[0] * 0.5), tail: turned(0, sin(s.time * 0.1) * 0.2) };
		}
		let pose;
		if (s.fly || s.act === 'leap' || s.act === 'flyby') pose = blend(cycle(FLIGHT, s.time / 26));
		else if (s.stun) pose = blend([['dead', 0.45]]);
		else if (s.phasing) pose = blend(along(ROAR, s.elapsed / 30));
		else if (s.act === 'firestream') pose = blend([[s.elapsed < 24 ? 'attack_stream_charge2' : 'attack_stream_breath', 1]]);
		else if (s.act === 'wingblast') pose = blend(along(BLAST, s.elapsed / 44));
		else if (s.act === 'charge') pose = blend([['attack_tackle', 1]]);
		else if (s.attack) pose = blend(along(BITE, 1 - s.attack));
		else pose = blend(cycle(WALK, s.swing / (PI * 2), s.pace));
		for (const name of ['Neck1', 'Neck2', 'Neck3']) (pose[name] ??= turned())[4] += s.head[0] * 0.28;
		return pose;
	}

	D.BossRigs = {
		wroughtnaut: { root: wroughtnaut(), pose: poseWroughtnaut },
		frostmaw: { root: frostmaw(), pose: poseFrostmaw },
		fire_dragon: { root: game?.models.fire_dragon ?? plainDragon(), pose: poseDragon },
	};

	/** Leva cada peça até a pose pedida aos poucos, para uma animação emendar na outra. */
	D.bossJoints = function (holder, id, state) {
		const target = D.BossRigs[id].pose(state);
		const joints = holder.joints ??= {};
		const step = 1 - Math.exp(-0.42 * D.clamp(state.time - (holder.posedAt ?? -99), 0, 40));
		holder.posedAt = state.time;
		for (const key of new Set([...Object.keys(joints), ...Object.keys(target)])) {
			const now = joints[key] ??= [0, 0, 0, 0, 0, 0];
			for (let k = 0; k < 6; k++) now[k] += ((target[key]?.[k] ?? 0) - now[k]) * step;
		}
		return joints;
	};
})();
