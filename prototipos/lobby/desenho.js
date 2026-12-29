/** Malhas e desenho em WebGL: sol com sombra, luz das lanternas, nuvens e placares. */
const View = (() => {
	const STRIDE = 28;
	const SIDES = [[0, 1, 0], [0, -1, 0], [0, 0, -1], [0, 0, 1], [-1, 0, 0], [1, 0, 0]];
	const [UP, DOWN, NORTH, SOUTH, WEST, EAST] = [0, 1, 2, 3, 4, 5];
	const WHITE = [255, 255, 255];

	class Mesh {
		constructor() {
			this.data = new ArrayBuffer(1 << 20);
			this.f = new Float32Array(this.data);
			this.b = new Uint8Array(this.data);
			this.vertices = 0;
		}

		vertex(x, y, z, u, v, layer, side, lamp, sky, ao, tint) {
			if ((this.vertices + 1) * STRIDE > this.data.byteLength) {
				const larger = new ArrayBuffer(this.data.byteLength * 2);
				new Uint8Array(larger).set(this.b);
				this.data = larger;
				this.f = new Float32Array(larger);
				this.b = new Uint8Array(larger);
			}
			const o = this.vertices++ * STRIDE, f = o >> 2;
			this.f[f] = x, this.f[f + 1] = y, this.f[f + 2] = z, this.f[f + 3] = u, this.f[f + 4] = v;
			this.b[o + 20] = layer, this.b[o + 21] = side, this.b[o + 22] = lamp, this.b[o + 23] = sky;
			this.b[o + 24] = ao, this.b[o + 25] = tint[0], this.b[o + 26] = tint[1], this.b[o + 27] = tint[2];
		}

		bytes() {
			return this.b.subarray(0, this.vertices * STRIDE);
		}
	}

	const corners = (side, x0, y0, z0, x1, y1, z1) => [
		[[x0, y1, z0], [x0, y1, z1], [x1, y1, z1], [x1, y1, z0]], [[x0, y0, z1], [x0, y0, z0], [x1, y0, z0], [x1, y0, z1]],
		[[x1, y1, z0], [x1, y0, z0], [x0, y0, z0], [x0, y1, z0]], [[x0, y1, z1], [x0, y0, z1], [x1, y0, z1], [x1, y1, z1]],
		[[x0, y1, z0], [x0, y0, z0], [x0, y0, z1], [x0, y1, z1]], [[x1, y1, z1], [x1, y0, z1], [x1, y0, z0], [x1, y1, z0]],
	][side];
	const uvOf = (side, x, y, z) => side < 2 ? [x, z] : side === NORTH ? [1 - x, 1 - y] : side === SOUTH ? [x, 1 - y] : side === WEST ? [z, 1 - y] : [1 - z, 1 - y];

	const FORMS = {
		cube: () => [[0, 0, 0, 1, 1, 1]],
		slab: () => [[0, 0, 0, 1, .5, 1]],
		post: () => [[.25, 0, .25, .75, 1, .75]],
		stairs: turn => [[0, 0, 0, 1, .5, 1], [[0, .5, 0, 1, 1, .5], [.5, .5, 0, 1, 1, 1], [0, .5, .5, 1, 1, 1], [0, .5, 0, .5, 1, 1]][turn]],
	};

	/** Recorte da textura em pixels, na ordem dos cantos de cada lado. */
	const crop = (u0, v0, u1, v1) => [[u0, v0], [u0, v1], [u1, v1], [u1, v0]].map(([u, v]) => [u / 16, v / 16]);

	function lantern(mesh, x, y, z, texture) {
		const glow = { pivot: [x, y, z], light: [255, 255] }, all = Array(6).fill(texture);
		const wrap = (cap, side) => [cap, cap, side, side, side, side];
		addBox(mesh, [.3125, 0, .3125, .6875, .4375, .6875], all, { ...glow, uv: wrap(crop(0, 9, 6, 15), crop(0, 2, 6, 9)) });
		addBox(mesh, [.375, .4375, .375, .625, .5625, .625], all, { ...glow, uv: wrap(crop(1, 10, 5, 14), crop(1, 0, 5, 2)) });
	}

	function terrainMesh() {
		const { NX, NY, NZ, LAYER, types, blocks, lamp, sky } = World;
		const mesh = new Mesh(), step = [LAYER, -LAYER, -NX, NX, -1, 1];
		const dark = i => types[blocks[i]]?.opaque;

		for (let y = 1; y < NY - 1; y++) for (let z = 1; z < NZ - 1; z++) for (let x = 1; x < NX - 1; x++) {
			const i = x + z * NX + y * LAYER, here = types[blocks[i]];
			if (!here) continue;

			if (here.shape === 'cross') {
				const jx = (Art.grain(x, z, 1) - .5) * .3, jz = (Art.grain(x, z, 2) - .5) * .3;
				for (const [a, b] of [[[.1, .1], [.9, .9]], [[.1, .9], [.9, .1]]]) {
					for (const [cx, cy, cz, u, v] of [[...[a[0], 1, a[1]], 0, 0], [a[0], 0, a[1], 0, 1], [b[0], 0, b[1], 1, 1], [b[0], 1, b[1], 1, 0]]) {
						mesh.vertex(x + cx + jx, y + cy, z + cz + jz, u, v, here.textures[1], UP, lamp[i] * 17, sky[i] * 17, cy ? 255 : 200, here.tint);
					}
				}
				continue;
			}

			if (here.shape === 'lantern') {
				lantern(mesh, x, y, z, here.textures[1]);
				continue;
			}

			for (const form of FORMS[here.shape](here.turn)) for (let side = 0; side < 6; side++) {
				const n = SIDES[side];
				const flush = n[0] > 0 ? form[3] === 1 : n[0] < 0 ? form[0] === 0 : n[1] > 0 ? form[4] === 1 : n[1] < 0 ? form[1] === 0 : n[2] > 0 ? form[5] === 1 : form[2] === 0;
				const j = flush ? i + step[side] : i;
				if (flush && (dark(j) || (blocks[j] === blocks[i] && here.leaves))) continue;
				const texture = here.textures[side === UP ? 0 : side === DOWN ? 2 : 1];
				const tint = here.topOnly && side !== UP ? WHITE : here.tint;
				const full = flush && here.shape === 'cube';

				for (const [px, py, pz] of corners(side, ...form)) {
					let light = lamp[j], day = sky[j], ao = 255;
					if (full) {
						const ox = n[0] ? 0 : px ? 1 : -1, oy = n[1] ? 0 : py ? LAYER : -LAYER, oz = n[2] ? 0 : pz ? NX : -NX;
						const [a, b] = n[0] ? [oy, oz] : n[1] ? [ox, oz] : [ox, oy];
						const s1 = dark(j + a), s2 = dark(j + b), s3 = (s1 && s2) || dark(j + a + b);
						let count = 1;
						if (!s1) light += lamp[j + a], day += sky[j + a], count++;
						if (!s2) light += lamp[j + b], day += sky[j + b], count++;
						if (!s3) light += lamp[j + a + b], day += sky[j + a + b], count++;
						light /= count, day /= count;
						ao = 255 - ((s1 ? 1 : 0) + (s2 ? 1 : 0) + (s3 ? 1 : 0)) * 42;
					}
					if (here.light) light = 15;
					mesh.vertex(x + px, y + py, z + pz, ...uvOf(side, px, py, pz), texture, side, light * 17, day * 17, ao, tint);
				}
			}
		}
		return mesh;
	}

	/** Caixa solta, girada em torno de `pivot`. `textures` segue a ordem dos lados. */
	function addBox(mesh, form, textures, { turn = 0, tilt = 0, pivot = [0, 0, 0], tint = WHITE, light = [0, 255], uv = null } = {}) {
		const cos = Math.cos(turn), sin = Math.sin(turn), ct = Math.cos(tilt), st = Math.sin(tilt);
		const spin = (x, y, z) => {
			[x, y] = [x * ct - y * st, x * st + y * ct];
			return [x * cos + z * sin, y, z * cos - x * sin];
		};
		for (let side = 0; side < 6; side++) {
			const normal = spin(...SIDES[side]);
			const facing = SIDES.reduce((best, n, k) => n[0] * normal[0] + n[1] * normal[1] + n[2] * normal[2] > SIDES[best][0] * normal[0] + SIDES[best][1] * normal[1] + SIDES[best][2] * normal[2] ? k : best, 0);
			corners(side, ...form).forEach((p, k) => {
				const at = spin(p[0], p[1], p[2]);
				const [u, v] = (uv?.[side] ?? [[0, 0], [0, 1], [1, 1], [1, 0]])[k];
				mesh.vertex(at[0] + pivot[0], at[1] + pivot[1], at[2] + pivot[2], u, v, textures[side], facing, light[0], light[1], 255, tint);
			});
		}
	}

	/** Boneco no tamanho do jogador, olhando para `turn`: 0 é o sul. */
	function addPlayer(mesh, player, x, y, z, turn, pose = {}) {
		const s = 1.8 / 32, part = name => Art.layer(`${player.name}/${name}`);
		const put = (x0, y0, z0, x1, y1, z1, textures, extra = {}) => addBox(mesh, [x0 * s, y0 * s, z0 * s, x1 * s, y1 * s, z1 * s], textures, { turn, pivot: [x, y, z], light: [60, 255], ...extra });
		const all = name => Array(6).fill(part(name));
		put(-4, 24, -4, 4, 32, 4, [part('hair'), part('hair'), part('hair'), part('face'), part('side'), part('side')], { turn: turn + (pose.head ?? 0) });
		put(-4, 12, -2, 4, 24, 2, all('torso'));
		put(-8, 12, -2, -4, 24, 2, all('arm'));
		put(4, 12, -2, 8, 24, 2, all('arm'));
		put(-3.95, 0, -2, 0, 12, 2, all('leg'));
		put(0, 0, -2, 3.95, 12, 2, all('leg'));
	}

	function bookMesh() {
		const mesh = new Mesh(), cover = Art.layer('brown_concrete'), page = Art.layer('white_concrete'), { x, y, z } = World.BOOK;
		for (const side of [-1, 1]) {
			const flat = (x0, y0, x1, y1, w, layer) => addBox(mesh, side < 0 ? [-x1, y0, -w, -x0, y1, w] : [x0, y0, -w, x1, y1, w], Array(6).fill(layer), { tilt: side * .2, pivot: [x, y + .03, z] });
			flat(0, 0, .5, .05, .36, cover);
			flat(0, .05, .46, .13, .32, page);
		}
		return mesh;
	}

	function barsMesh() {
		const mesh = new Mesh(), { x, z0, z1, height } = World.GATE, iron = Array(6).fill(Art.layer('iron_bars'));
		for (let z = z0; z <= z1; z++) for (let y = 0; y < height; y++) addBox(mesh, [.47, y, z, .53, y + 1, z + 1], iron, { pivot: [x, World.FLOOR, 0] });
		return mesh;
	}

	/** Mar de nuvens em blocos, que esconde o fim da dimensão, e montanhas distantes saindo dele. */
	function cloudMesh() {
		const mesh = new Mesh(), white = Art.layer('plain'), size = 12, half = 48;
		const cloudy = (a, b) => Math.hypot(a, b) < half && World.noise(a / 5 + 50, b / 5 + 50, 300) * .7 + World.noise(a / 2 + 50, b / 2 + 50, 301) * .3 > .36;
		for (let a = -half; a <= half; a++) for (let b = -half; b <= half; b++) {
			const high = World.noise(a / 7 + 90, b / 7 + 90, 302) > .56 ? 34 : 30;
			if (!cloudy(a, b)) continue;
			for (const side of [UP, NORTH, SOUTH, WEST, EAST]) {
				for (const p of corners(side, 0, 22, 0, size, high, size)) mesh.vertex(p[0] + a * size + World.CENTER, p[1], p[2] + b * size + 70, 0, 0, white, side, 0, 255, p[1] > 22 ? 255 : 190, high > 30 ? [212, 219, 229] : [184, 198, 219]);
			}
		}
		for (const p of corners(UP, -900, 0, -900, 1100, 23, 1100)) mesh.vertex(...p, 0, 0, white, UP, 0, 255, 200, [150, 176, 209]);
		return mesh;
	}

	function rangeMesh() {
		const mesh = new Mesh(), stone = Art.layer('stone'), snow = Art.layer('snow'), tuff = Art.layer('tuff');
		for (const [cx, cz, top, spread, seed] of [[-150, -110, 120, 1.05, 1], [330, -60, 104, 1, 2], [300, 190, 84, .9, 3], [-140, 200, 92, .95, 4], [120, 330, 96, .95, 5]]) {
			const radius = Math.ceil((top - 20) / spread), cells = 2;
			const height = (x, z) => Math.floor((top - Math.hypot(x, z) * spread + (World.hills(x + 500 * seed, z + 500, 400) - .5) * 44) / cells) * cells;
			for (let x = -radius; x < radius; x += cells) for (let z = -radius; z < radius; z += cells) {
				const h = height(x, z);
				if (h < 20) continue;
				const cap = h > top * .72 ? snow : (x + z) % 7 ? stone : tuff;
				const quad = (side, low) => {
					for (const p of corners(side, x, low, z, x + cells, h, z + cells)) mesh.vertex(p[0] + cx, p[1], p[2] + cz, ...uvOf(side, p[0], p[1], p[2]), side === UP || h - low < 3 ? cap : stone, side, 0, 255, 255, WHITE);
				};
				quad(UP, h - cells);
				[[NORTH, 0, -1], [SOUTH, 0, 1], [WEST, -1, 0], [EAST, 1, 0]].forEach(([side, a, b]) => {
					const low = height(x + a * cells, z + b * cells);
					if (low < h) quad(side, Math.max(18, low));
				});
			}
		}
		return mesh;
	}

	/* ---- WebGL ---- */

	const canvas = document.getElementById('tela');
	const gl = canvas.getContext('webgl2', { antialias: true, powerPreference: 'high-performance' });
	const SHADOW = 4096;

	const HEAD = '#version 300 es\nprecision highp float; precision highp sampler2DArray; precision highp sampler2DShadow;\n';
	const WORLD_VS = `${HEAD}
		layout(location=0) in vec3 aPos; layout(location=1) in vec2 aUv; layout(location=2) in vec4 aInfo; layout(location=3) in vec4 aTone;
		uniform mat4 uView, uSunView; uniform vec3 uMove;
		out vec3 vUv; out vec3 vPos; out vec3 vNormal; out vec2 vLight; out vec4 vTone; out vec4 vShade;
		const vec3 N[6] = vec3[6](vec3(0,1,0), vec3(0,-1,0), vec3(0,0,-1), vec3(0,0,1), vec3(-1,0,0), vec3(1,0,0));
		void main() {
			vPos = aPos + uMove; vUv = vec3(aUv, aInfo.x); vNormal = N[int(aInfo.y)]; vLight = aInfo.zw / 255.0; vTone = aTone / 255.0;
			vShade = uSunView * vec4(vPos + vNormal * 0.09, 1.0);
			gl_Position = uView * vec4(vPos, 1.0);
		}`;
	const WORLD_FS = `${HEAD}
		in vec3 vUv; in vec3 vPos; in vec3 vNormal; in vec2 vLight; in vec4 vTone; in vec4 vShade; out vec4 color;
		uniform sampler2DArray uTiles; uniform sampler2DShadow uShadow; uniform vec3 uEye, uSun, uSunColor, uSkyColor, uGround, uHaze; uniform float uFar;
		float shadow() {
			vec3 p = vShade.xyz * 0.5 + 0.5;
			if (any(lessThan(p, vec3(0.0))) || any(greaterThan(p, vec3(1.0)))) return 1.0;
			float sum = 0.0;
			for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++) sum += texture(uShadow, vec3(p.xy + vec2(x, y) / ${SHADOW}.0, p.z - 0.0006));
			return sum / 9.0;
		}
		void main() {
			vec4 t = texture(uTiles, vUv);
			if (t.a < 0.45) discard;
			vec3 base = pow(t.rgb * vTone.yzw, vec3(2.2));
			float sun = max(dot(vNormal, uSun), 0.0);
			float side = abs(vNormal.x) > 0.5 ? 0.82 : 1.0;
			vec3 ambient = mix(uGround, uSkyColor, vNormal.y * 0.5 + 0.5) * pow(max(vLight.y, 0.0), 1.6) * side;
			vec3 lamp = vec3(1.0, 0.62, 0.3) * pow(max(vLight.x, 0.0), 2.4) * 1.5;
			vec3 light = (ambient + lamp) * vTone.x + uSunColor * sun * (sun > 0.0 ? shadow() : 0.0);
			vec3 c = base * light;
			float fog = smoothstep(uFar * 0.25, uFar, distance(vPos, uEye));
			c = mix(c, uHaze, fog * 0.92);
			c = c * (1.0 + c * 0.12) / (1.0 + c * 0.32);
			color = vec4(pow(c, vec3(1.0 / 2.2)), 1.0);
		}`;
	const DEPTH_VS = `${HEAD}
		layout(location=0) in vec3 aPos; layout(location=1) in vec2 aUv; layout(location=2) in vec4 aInfo; uniform mat4 uSunView; uniform vec3 uMove; out vec3 vUv;
		void main() { vUv = vec3(aUv, aInfo.x); gl_Position = uSunView * vec4(aPos + uMove, 1.0); }`;
	const DEPTH_FS = `${HEAD} in vec3 vUv; uniform sampler2DArray uTiles; void main() { if (texture(uTiles, vUv).a < 0.45) discard; }`;
	const SKY_VS = `${HEAD} out vec2 vAt; void main() { vAt = vec2(gl_VertexID % 2, gl_VertexID / 2) * 4.0 - 1.0; gl_Position = vec4(vAt, 1.0, 1.0); }`;
	const SKY_FS = `${HEAD}
		in vec2 vAt; out vec4 color; uniform vec3 uRight, uUp, uFront, uTop, uHaze, uSun; uniform vec2 uLens; uniform float uNight;
		float grain(vec3 p) { return fract(sin(dot(p, vec3(12.98, 78.23, 37.72))) * 43758.5); }
		void main() {
			vec3 d = normalize(uFront + uRight * vAt.x * uLens.x + uUp * vAt.y * uLens.y);
			vec3 c = mix(uHaze, uTop, pow(clamp(d.y * 1.5 + 0.06, 0.0, 1.0), 0.7));
			vec3 a = normalize(cross(vec3(0.0, 1.0, 0.0), uSun)), b = cross(uSun, a);
			vec2 disc = abs(vec2(dot(d, a), dot(d, b)));
			if (dot(d, uSun) > 0.0 && max(disc.x, disc.y) < 0.055) c = mix(vec3(1.5, 1.35, 1.0), vec3(0.8, 0.85, 0.95), uNight);
			if (uNight > 0.5 && d.y > 0.0) c += step(0.9975, grain(floor(d * 150.0))) * 0.6 * d.y;
			c = c * (1.0 + c * 0.12) / (1.0 + c * 0.32);
			color = vec4(pow(c, vec3(1.0 / 2.2)), 1.0);
		}`;
	const SIGN_VS = `${HEAD}
		layout(location=0) in vec2 aAt; uniform mat4 uView; uniform vec3 uOrigin, uAcross, uDown; out vec2 vUv;
		void main() { vUv = aAt; gl_Position = uView * vec4(uOrigin + uAcross * aAt.x + uDown * aAt.y, 1.0); }`;
	const SIGN_FS = `${HEAD} in vec2 vUv; out vec4 color; uniform sampler2D uImage; uniform float uGlow; void main() { vec4 t = texture(uImage, vUv); if (t.a < 0.02) discard; color = vec4(t.rgb * uGlow, t.a); }`;

	function program(vs, fs) {
		const p = gl.createProgram();
		for (const [kind, source] of [[gl.VERTEX_SHADER, vs], [gl.FRAGMENT_SHADER, fs]]) {
			const shader = gl.createShader(kind);
			gl.shaderSource(shader, source);
			gl.compileShader(shader);
			if (!gl.getShaderParameter(shader, gl.COMPILE_STATUS)) throw new Error(gl.getShaderInfoLog(shader));
			gl.attachShader(p, shader);
		}
		gl.linkProgram(p);
		const at = {};
		for (let i = 0; i < gl.getProgramParameter(p, gl.ACTIVE_UNIFORMS); i++) {
			const { name } = gl.getActiveUniform(p, i);
			at[name] = gl.getUniformLocation(p, name);
		}
		return { p, at };
	}

	const multiply = (a, b) => {
		const out = new Float32Array(16);
		for (let c = 0; c < 4; c++) for (let r = 0; r < 4; r++) for (let k = 0; k < 4; k++) out[c * 4 + r] += a[k * 4 + r] * b[c * 4 + k];
		return out;
	};
	const unit = v => v.map(c => c / Math.hypot(...v));
	const cross = (a, b) => [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]];
	const dot = (a, b) => a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
	const lookAlong = (eye, front, up) => {
		const right = unit(cross(front, up)), above = cross(right, front);
		return { right, above, matrix: new Float32Array([right[0], above[0], -front[0], 0, right[1], above[1], -front[1], 0, right[2], above[2], -front[2], 0, -dot(right, eye), -dot(above, eye), dot(front, eye), 1]) };
	};

	const TIMES = {
		day: { sun: unit([.5, .72, .62]), sunColor: [2.05, 1.85, 1.5], sky: [.5, .62, .82], ground: [.3, .29, .27], top: [.1, .25, .66], haze: [.62, .76, .93], glow: 1, night: 0 },
		night: { sun: unit([-.42, .7, .5]), sunColor: [.12, .16, .26], sky: [.05, .07, .13], ground: [.025, .03, .05], top: [.004, .008, .025], haze: [.022, .035, .075], glow: .92, night: 1 },
	};

	let programs, tiles, shadowMap, shadowFrame, indices, corner, time = TIMES.day, sunView;
	const solids = [], signs = [];

	function upload(mesh) {
		const vao = gl.createVertexArray();
		gl.bindVertexArray(vao);
		gl.bindBuffer(gl.ARRAY_BUFFER, gl.createBuffer());
		gl.bufferData(gl.ARRAY_BUFFER, mesh.bytes(), gl.STATIC_DRAW);
		[[3, gl.FLOAT, 0], [2, gl.FLOAT, 12], [4, gl.UNSIGNED_BYTE, 20], [4, gl.UNSIGNED_BYTE, 24]].forEach(([size, type, offset], i) => {
			gl.enableVertexAttribArray(i);
			gl.vertexAttribPointer(i, size, type, false, STRIDE, offset);
		});
		gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, indices);
		gl.bindVertexArray(null);
		return { vao, count: mesh.vertices / 4 * 6, move: [0, 0, 0], visible: true, casts: true };
	}

	function add(mesh, options = {}) {
		const solid = Object.assign(upload(mesh), options);
		solids.push(solid);
		return solid;
	}

	/** Imagem presa no mundo. `across` e `down` são os lados, em blocos. */
	function addSign(image, origin, across, down, options = {}) {
		const texture = gl.createTexture();
		gl.bindTexture(gl.TEXTURE_2D, texture);
		gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, true);
		gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, image);
		gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, false);
		gl.generateMipmap(gl.TEXTURE_2D);
		gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR_MIPMAP_LINEAR);
		gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);
		gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
		sharpen(gl.TEXTURE_2D);
		const sign = { texture, origin, across, down, visible: true, ...options };
		signs.push(sign);
		return sign;
	}

	function sharpen(target) {
		const extension = gl.getExtension('EXT_texture_filter_anisotropic');
		if (extension) gl.texParameterf(target, extension.TEXTURE_MAX_ANISOTROPY_EXT, Math.min(8, gl.getParameter(extension.MAX_TEXTURE_MAX_ANISOTROPY_EXT)));
	}

	function start() {
		programs = { world: program(WORLD_VS, WORLD_FS), depth: program(DEPTH_VS, DEPTH_FS), sky: program(SKY_VS, SKY_FS), sign: program(SIGN_VS, SIGN_FS) };

		tiles = gl.createTexture();
		gl.bindTexture(gl.TEXTURE_2D_ARRAY, tiles);
		gl.texStorage3D(gl.TEXTURE_2D_ARRAY, 5, gl.RGBA8, 16, 16, Art.layers.length);
		Art.layers.forEach((pixels, layer) => {
			// Sem isto, a borda transparente das folhas escurece de longe.
			const mean = [0, 0, 0, 0];
			for (let i = 0; i < pixels.length; i += 4) if (pixels[i + 3] > 127) for (let k = 0; k < 4; k++) mean[k] += k < 3 ? pixels[i + k] : 1;
			for (let i = 0; i < pixels.length; i += 4) if (pixels[i + 3] < 128) for (let k = 0; k < 3; k++) pixels[i + k] = mean[k] / Math.max(1, mean[3]);
			gl.texSubImage3D(gl.TEXTURE_2D_ARRAY, 0, 0, 0, layer, 16, 16, 1, gl.RGBA, gl.UNSIGNED_BYTE, new Uint8Array(pixels.buffer));
		});
		gl.generateMipmap(gl.TEXTURE_2D_ARRAY);
		gl.texParameteri(gl.TEXTURE_2D_ARRAY, gl.TEXTURE_MIN_FILTER, gl.NEAREST_MIPMAP_LINEAR);
		gl.texParameteri(gl.TEXTURE_2D_ARRAY, gl.TEXTURE_MAG_FILTER, gl.NEAREST);

		shadowMap = gl.createTexture();
		gl.bindTexture(gl.TEXTURE_2D, shadowMap);
		gl.texStorage2D(gl.TEXTURE_2D, 1, gl.DEPTH_COMPONENT24, SHADOW, SHADOW);
		for (const [key, value] of [[gl.TEXTURE_MIN_FILTER, gl.LINEAR], [gl.TEXTURE_MAG_FILTER, gl.LINEAR], [gl.TEXTURE_COMPARE_MODE, gl.COMPARE_REF_TO_TEXTURE], [gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE], [gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE]]) gl.texParameteri(gl.TEXTURE_2D, key, value);
		shadowFrame = gl.createFramebuffer();
		gl.bindFramebuffer(gl.FRAMEBUFFER, shadowFrame);
		gl.framebufferTexture2D(gl.FRAMEBUFFER, gl.DEPTH_ATTACHMENT, gl.TEXTURE_2D, shadowMap, 0);
		gl.bindFramebuffer(gl.FRAMEBUFFER, null);

		const land = terrainMesh(), clouds = cloudMesh(), range = rangeMesh();
		const quads = Math.max(land.vertices, clouds.vertices, range.vertices) / 4;
		const order = new Uint32Array(quads * 6);
		for (let i = 0; i < quads; i++) order.set([i * 4, i * 4 + 1, i * 4 + 2, i * 4, i * 4 + 2, i * 4 + 3], i * 6);
		indices = gl.createBuffer();
		gl.bindVertexArray(null);
		gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, indices);
		gl.bufferData(gl.ELEMENT_ARRAY_BUFFER, order, gl.STATIC_DRAW);

		corner = gl.createVertexArray();
		gl.bindVertexArray(corner);
		gl.bindBuffer(gl.ARRAY_BUFFER, gl.createBuffer());
		gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([0, 0, 0, 1, 1, 0, 1, 1]), gl.STATIC_DRAW);
		gl.enableVertexAttribArray(0);
		gl.vertexAttribPointer(0, 2, gl.FLOAT, false, 0, 0);
		gl.bindVertexArray(null);

		add(land);
		add(clouds, { casts: false });
		add(range, { casts: false });
	}

	function drawSolids(at, shadow) {
		for (const solid of solids) {
			if (!solid.visible || (shadow && !solid.casts)) continue;
			gl.uniform3fv(at.uMove, solid.move);
			gl.bindVertexArray(solid.vao);
			gl.drawElements(gl.TRIANGLES, solid.count, gl.UNSIGNED_INT, 0);
		}
	}

	/** O mundo quase não muda, então a sombra só é refeita quando algo se mexe. */
	function castShadows() {
		const reach = 105, center = [World.CENTER, 60, 68], front = time.sun.map(c => -c);
		const eye = center.map((c, i) => c + time.sun[i] * 150);
		const view = lookAlong(eye, front, [0, 1, 0]).matrix;
		sunView = multiply(new Float32Array([1 / reach, 0, 0, 0, 0, 1 / reach, 0, 0, 0, 0, -2 / 300, 0, 0, 0, -1, 1]), view);
		gl.bindFramebuffer(gl.FRAMEBUFFER, shadowFrame);
		gl.viewport(0, 0, SHADOW, SHADOW);
		gl.enable(gl.DEPTH_TEST);
		gl.clear(gl.DEPTH_BUFFER_BIT);
		gl.useProgram(programs.depth.p);
		gl.activeTexture(gl.TEXTURE0);
		gl.bindTexture(gl.TEXTURE_2D_ARRAY, tiles);
		gl.uniform1i(programs.depth.at.uTiles, 0);
		gl.uniformMatrix4fv(programs.depth.at.uSunView, false, sunView);
		drawSolids(programs.depth.at, true);
		gl.bindFramebuffer(gl.FRAMEBUFFER, null);
	}

	function draw(eye, yaw, pitch, fov = 70) {
		const ratio = Math.min(devicePixelRatio, 2), w = Math.round(canvas.clientWidth * ratio), h = Math.round(canvas.clientHeight * ratio);
		if (canvas.width !== w || canvas.height !== h) canvas.width = w, canvas.height = h;
		const front = [Math.sin(yaw) * Math.cos(pitch), Math.sin(pitch), -Math.cos(yaw) * Math.cos(pitch)];
		const { right, above, matrix } = lookAlong(eye, front, [0, 1, 0]);
		const f = 1 / Math.tan(fov * Math.PI / 360), near = .08, far = 1400, aspect = w / h;
		const view = multiply(new Float32Array([f / aspect, 0, 0, 0, 0, f, 0, 0, 0, 0, (far + near) / (near - far), -1, 0, 0, 2 * far * near / (near - far), 0]), matrix);

		gl.viewport(0, 0, w, h);
		gl.clear(gl.DEPTH_BUFFER_BIT | gl.COLOR_BUFFER_BIT);
		gl.disable(gl.DEPTH_TEST);
		gl.useProgram(programs.sky.p);
		const s = programs.sky.at;
		gl.uniform3fv(s.uRight, right), gl.uniform3fv(s.uUp, above), gl.uniform3fv(s.uFront, front);
		gl.uniform3fv(s.uTop, time.top), gl.uniform3fv(s.uHaze, time.haze), gl.uniform3fv(s.uSun, time.sun);
		gl.uniform2f(s.uLens, aspect / f, 1 / f), gl.uniform1f(s.uNight, time.night);
		gl.bindVertexArray(null);
		gl.drawArrays(gl.TRIANGLES, 0, 3);

		gl.enable(gl.DEPTH_TEST);
		gl.useProgram(programs.world.p);
		const a = programs.world.at;
		gl.activeTexture(gl.TEXTURE0), gl.bindTexture(gl.TEXTURE_2D_ARRAY, tiles), gl.uniform1i(a.uTiles, 0);
		gl.activeTexture(gl.TEXTURE1), gl.bindTexture(gl.TEXTURE_2D, shadowMap), gl.uniform1i(a.uShadow, 1);
		gl.uniformMatrix4fv(a.uView, false, view), gl.uniformMatrix4fv(a.uSunView, false, sunView);
		gl.uniform3fv(a.uEye, eye), gl.uniform3fv(a.uSun, time.sun), gl.uniform3fv(a.uSunColor, time.sunColor), gl.uniform3fv(a.uSkyColor, time.sky);
		gl.uniform3fv(a.uGround, time.ground), gl.uniform3fv(a.uHaze, time.haze), gl.uniform1f(a.uFar, 640);
		drawSolids(a, false);

		gl.useProgram(programs.sign.p);
		gl.enable(gl.BLEND);
		gl.blendFunc(gl.ONE, gl.ONE_MINUS_SRC_ALPHA);
		gl.depthMask(false);
		gl.activeTexture(gl.TEXTURE0);
		gl.uniform1i(programs.sign.at.uImage, 0);
		gl.uniformMatrix4fv(programs.sign.at.uView, false, view);
		gl.uniform1f(programs.sign.at.uGlow, time.glow);
		gl.bindVertexArray(corner);
		for (const sign of signs) {
			if (!sign.visible) continue;
			let { origin, across, down } = sign;
			if (sign.tag) {
				const [width, height] = sign.tag;
				across = right.map(c => c * width), down = above.map(c => -c * height);
				origin = origin.map((c, i) => c - across[i] / 2 - down[i]);
			}
			gl.bindTexture(gl.TEXTURE_2D, sign.texture);
			gl.uniform3fv(programs.sign.at.uOrigin, origin), gl.uniform3fv(programs.sign.at.uAcross, across), gl.uniform3fv(programs.sign.at.uDown, down);
			gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
		}
		gl.depthMask(true);
		gl.disable(gl.BLEND);
	}

	return {
		Mesh, start, add, addSign, addPlayer, bookMesh, barsMesh, castShadows, draw, canvas,
		get night() {
			return time === TIMES.night;
		},
		set night(on) {
			time = on ? TIMES.night : TIMES.day;
			castShadows();
		},
	};
})();
