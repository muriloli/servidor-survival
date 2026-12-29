(function () {
	const D = globalThis.Dungeon;
	const B = D.Blocks;

	const LIGHT = `
	uniform vec3 uSky; uniform float uAmbient; uniform vec3 uFog; uniform float uFogDistance; uniform float uDim; uniform vec3 uLamp;
	vec3 lit(float lamp, float sky) {
		float l = pow(lamp, 1.12) * uDim;
		vec3 warm = mix(uLamp, mix(uLamp, vec3(1.0), 0.78), l) * l * 1.25;
		return min(vec3(1.0), warm + uSky * pow(sky, 1.4) + vec3(uAmbient));
	}
	vec3 foggy(vec3 color, float distance) {
		float f = clamp((distance - uFogDistance * 0.35) / (uFogDistance * 0.65), 0.0, 1.0);
		return mix(color, uFog, f * f);
	}`;

	const PROGRAMS = {
		world: [`#version 300 es
		layout(location=0) in vec3 aPos; layout(location=1) in uint aTile; layout(location=2) in vec2 aUv; layout(location=3) in vec2 aLight; layout(location=4) in vec4 aColor;
		uniform mat4 uView; uniform mat4 uModel; uniform vec3 uEye; out vec3 vUv; out vec2 vLight; out vec4 vColor; out vec3 vPos;
		void main() { vec3 p = (uModel * vec4(aPos / 32.0, 1.0)).xyz; vPos = p; vUv = vec3(aUv * 255.0 / 128.0, float(aTile)); vLight = aLight; vColor = aColor; gl_Position = uView * vec4(p - uEye, 1.0); }`,
		`#version 300 es
		precision highp float; precision highp sampler2DArray;
		in vec3 vUv; in vec2 vLight; in vec4 vColor; in vec3 vPos; out vec4 oColor;
		uniform sampler2DArray uTiles; uniform vec3 uEye; uniform float uCut; uniform float uAlpha;
		${LIGHT}
		void main() {
			if (vPos.y > uCut + 0.001) discard;
			vec4 t = texture(uTiles, vUv);
			if (t.a < 0.4) discard;
			vec3 c = t.rgb * vColor.rgb * vColor.a * lit(vLight.x, vLight.y);
			oColor = vec4(foggy(c, distance(vPos, uEye)), uAlpha < 1.0 ? uAlpha : 1.0);
		}`],
		dynamic: [`#version 300 es
		layout(location=0) in vec3 aPos; layout(location=1) in vec3 aUv; layout(location=2) in vec4 aColor; layout(location=3) in vec2 aLight;
		uniform mat4 uView; uniform vec3 uEye; out vec3 vUv; out vec4 vColor; out vec2 vLight; out vec3 vPos;
		void main() { vPos = aPos; vUv = aUv; vColor = aColor; vLight = aLight; gl_Position = uView * vec4(aPos - uEye, 1.0); }`,
		`#version 300 es
		precision highp float; precision highp sampler2DArray;
		in vec3 vUv; in vec4 vColor; in vec2 vLight; in vec3 vPos; out vec4 oColor;
		uniform sampler2DArray uTiles; uniform sampler2D uAtlas; uniform vec2 uAtlasSize; uniform vec3 uEye;
		${LIGHT}
		void main() {
			vec4 t = vUv.z < -0.5 ? texelFetch(uAtlas, ivec2(vUv.xy), 0) : texture(uTiles, vUv);
			if (t.a < 0.1) discard;
			vec3 c = t.rgb * vColor.rgb;
			c *= vLight.x > 1.5 ? vec3(1.0) : lit(vLight.x, vLight.y);
			oColor = vec4(foggy(c, distance(vPos, uEye)), t.a * vColor.a);
		}`],
		sky: [`#version 300 es
		uniform vec3 uForward; uniform vec3 uSide; uniform vec3 uUp; out vec3 vRay;
		void main() { vec2 p = vec2(gl_VertexID == 1 ? 3.0 : -1.0, gl_VertexID == 2 ? 3.0 : -1.0); vRay = uForward + uSide * p.x + uUp * p.y; gl_Position = vec4(p, 1.0, 1.0); }`,
		`#version 300 es
		precision highp float; in vec3 vRay; out vec4 oColor;
		uniform vec3 uTop; uniform vec3 uFog; uniform vec3 uGlow; uniform vec3 uCloud; uniform vec3 uCenter; uniform vec3 uEye; uniform float uStorm; uniform float uAwake; uniform float uTime; uniform float uNight;
		float hash(vec2 p) { return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453); }
		float noise(vec2 p) { vec2 i = floor(p), f = fract(p); f = f * f * (3.0 - 2.0 * f); return mix(mix(hash(i), hash(i + vec2(1, 0)), f.x), mix(hash(i + vec2(0, 1)), hash(i + vec2(1, 1)), f.x), f.y); }
		void main() {
			vec3 ray = normalize(vRay);
			vec3 c = mix(uFog, uTop, pow(clamp(ray.y * 1.6, 0.0, 1.0), 0.6));
			if (uNight > 0.0 && ray.y > 0.02) {
				vec2 cell = floor(vec2(atan(ray.x, ray.z) * 150.0, ray.y * 190.0));
				c += step(0.9972, hash(cell)) * 0.55 * uNight * smoothstep(0.02, 0.35, ray.y);
				vec3 moon = normalize(vec3(0.62, 0.42, -0.72));
				vec3 side = normalize(cross(moon, vec3(0, 1, 0)));
				vec2 m = vec2(dot(ray, side), dot(ray, cross(side, moon))) * 110.0;
				if (dot(ray, moon) > 0.0 && max(abs(m.x), abs(m.y)) < 4.0) c = mix(c, vec3(0.86, 0.88, 0.92) - hash(floor(m)) * 0.14, uNight);
			}
			if (ray.y > 0.015) {
				float reach = (uCenter.y + 78.0 - uEye.y) / ray.y;
				vec2 at = floor((uEye.xz + ray.xz * reach - uCenter.xz) / 6.0) * 6.0;
				float d = length(at);
				float pull = uStorm * uAwake * exp(-d / 150.0);
				float turned = 3.4 * pull * exp(-d / 60.0) - uTime * 0.045 * uStorm * uAwake * exp(-d / 110.0);
				vec2 q = mat2(cos(turned), sin(turned), -sin(turned), cos(turned)) * at;
				float n = noise(q / 34.0 + uTime * 0.01) * 0.62 + noise(q / 13.0) * 0.38;
				float eye = smoothstep(9.0, 26.0, d);
				float cover = step(mix(0.63, 0.2, clamp(pull * 1.6, 0.0, 1.0)), n) * mix(1.0, eye, step(0.01, uStorm * uAwake));
				float far = clamp(1.0 - reach / 620.0, 0.0, 1.0);
				vec3 lit = uCloud * (0.75 + n * 0.5) + uGlow * uAwake * uStorm * exp(-d / 52.0) * (0.35 + n * 0.75);
				c = mix(c, lit, cover * far * 0.92);
				c += uGlow * (1.0 - eye) * uStorm * uAwake * 0.8 * far;
			}
			oColor = vec4(c, 1.0);
		}`],
		rift: [`#version 300 es
		layout(location=0) in vec3 aPos; uniform mat4 uView; uniform mat4 uModel; uniform vec3 uEye; out vec2 vAt; out vec3 vPos;
		void main() { vec3 p = (uModel * vec4(aPos, 1.0)).xyz; vPos = p; vAt = aPos.xy; gl_Position = uView * vec4(p - uEye, 1.0); }`,
		`#version 300 es
		precision highp float; in vec2 vAt; in vec3 vPos; out vec4 oColor;
		uniform vec2 uSize; uniform float uKind; uniform float uOpen; uniform float uTime; uniform vec3 uColor; uniform vec3 uEye; uniform vec3 uFog; uniform float uFogDistance;
		float hash(vec2 p) { return fract(sin(dot(p, vec2(41.3, 289.1))) * 43758.5453); }
		void main() {
			vec2 p = (floor(vAt * 8.0) + 0.5) / 8.0, h = uSize * 0.5;
			float ragged = (hash(vec2(floor(p.y * 2.0), sign(p.x))) - 0.5) * 0.5;
			float edge = uKind < 0.5 ? min(h.x - abs(p.x), h.y - abs(p.y)) : uKind < 1.5 ? (1.0 - length(p / h)) * h.x : h.x * uOpen * (1.0 - pow(abs(p.y / h.y), 2.0)) + ragged * uOpen - abs(p.x);
			if (edge < 0.0) discard;
			vec3 ray = normalize(vPos - uEye);
			vec3 c = uColor * 0.02;
			for (int i = 0; i < 6; i++) {
				float deep = 0.6 + float(i * i) * 0.9;
				vec2 q = p + ray.xy / max(abs(ray.z), 0.3) * deep;
				float r = length(q * vec2(1.0, uSize.x / uSize.y));
				float a = atan(q.y, q.x) / 6.28318 + 0.55 / (r + 0.8) - uTime * 0.012 * float(i + 1);
				vec2 cell = vec2(floor(a * (18.0 + float(i) * 7.0)), floor(r * 1.6 + uTime * (1.5 - float(i) * 0.18)));
				float spark = step(0.87, hash(cell + float(i) * 17.0));
				c += uColor * spark * smoothstep(h.x * 0.12, h.x * 1.1, r) * (0.7 - float(i) * 0.1);
			}
			c *= 0.25 + uOpen * 0.95;
			c += uColor * smoothstep(h.x * 0.55, 0.0, edge) * 0.3 * uOpen;
			c += (uColor * 0.85 + 0.15) * smoothstep(0.45, 0.0, edge) * (0.25 + uOpen * 0.75);
			float f = clamp((distance(vPos, uEye) - uFogDistance * 0.35) / (uFogDistance * 0.65), 0.0, 1.0);
			oColor = vec4(mix(c, uFog, f * f), 1.0);
		}`],
		zone: [`#version 300 es
		layout(location=0) in vec3 aPos; uniform mat4 uView; uniform vec3 uEye; out vec3 vPos;
		void main() { vPos = aPos; gl_Position = uView * vec4(aPos - uEye, 1.0); }`,
		`#version 300 es
		precision highp float; in vec3 vPos; out vec4 oColor;
		uniform vec3 uCenter; uniform vec4 uShape; uniform vec2 uAngle; uniform float uFill; uniform vec4 uColor;
		void main() {
			vec2 p = (floor(vPos.xz * 16.0) + 0.5) / 16.0 - uCenter.xz;
			float along = p.x * uAngle.x + p.y * uAngle.y, side = p.x * uAngle.y - p.y * uAngle.x;
			float d, grow;
			float r = length(p);
			if (uShape.x < 0.5) { d = uShape.y - r; grow = r / uShape.y; }
			else if (uShape.x < 1.5) { d = 0.42 - abs(r - uShape.y); grow = 0.0; }
			else if (uShape.x < 2.5) { d = min(min(along, uShape.y - along), uShape.z * 0.5 - abs(side)); grow = along / uShape.y; }
			else { d = min(uShape.y - r, (acos(clamp(along / max(r, 0.001), -1.0, 1.0)) * -1.0 + uShape.z * 0.5) * r); grow = r / uShape.y; }
			if (d < 0.0) discard;
			float edge = d < 0.13 ? 0.95 : 0.0;
			float inner = grow <= uFill ? 0.42 : 0.16;
			oColor = vec4(uColor.rgb, max(edge, inner) * uColor.a);
		}`],
	};

	const TONES = { danger: '#e8503c', fire: '#ff8a3c', poison: '#7ac43a', magic: '#b088ea', water: '#4a94e8', stone: '#d4bd94', blood: '#c03a44', honey: '#f0a828', spore: '#9ad870', storm: '#f0ea70', soul: '#62dce0', steam: '#dfe8e8', copper: '#e08a60' };

	const IDENTITY = new Float32Array([1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1]);
	const WARM = [1, 0.72, 0.46];

	const mul = (a, b) => {
		const o = new Float32Array(16);
		for (let c = 0; c < 4; c++) for (let r = 0; r < 4; r++) o[c * 4 + r] = a[r] * b[c * 4] + a[4 + r] * b[c * 4 + 1] + a[8 + r] * b[c * 4 + 2] + a[12 + r] * b[c * 4 + 3];
		return o;
	};
	const perspective = (fov, aspect, near, far) => {
		const f = 1 / Math.tan(fov / 2);
		return new Float32Array([f / aspect, 0, 0, 0, 0, f, 0, 0, 0, 0, (far + near) / (near - far), -1, 0, 0, 2 * far * near / (near - far), 0]);
	};
	const looking = (yaw, pitch) => {
		const f = [Math.sin(yaw) * Math.cos(pitch), Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch)];
		const s = [-Math.cos(yaw), 0, Math.sin(yaw)];
		const u = [s[1] * f[2] - s[2] * f[1], s[2] * f[0] - s[0] * f[2], s[0] * f[1] - s[1] * f[0]];
		return { matrix: new Float32Array([s[0], u[0], -f[0], 0, s[1], u[1], -f[1], 0, s[2], u[2], -f[2], 0, 0, 0, 0, 1]), f, s, u };
	};

	/** Lote único para tudo o que se mexe. */
	class Batch {
		constructor() {
			this.data = new Float32Array(12 * 4 * 6000);
			this.n = 0;
		}

		vertex(x, y, z, u, v, layer, r, g, b, a, light) {
			if ((this.n + 4) * 12 > this.data.length) {
				const next = new Float32Array(this.data.length * 2);
				next.set(this.data);
				this.data = next;
			}
			const o = this.n++ * 12, d = this.data;
			d[o] = x, d[o + 1] = y, d[o + 2] = z, d[o + 3] = u, d[o + 4] = v, d[o + 5] = layer, d[o + 6] = r, d[o + 7] = g, d[o + 8] = b, d[o + 9] = a, d[o + 10] = light[0], d[o + 11] = light[1];
		}
	}

	D.Renderer = class {
		constructor(canvas) {
			this.canvas = canvas;
			const gl = this.gl = canvas.getContext('webgl2', { antialias: true, alpha: false, preserveDrawingBuffer: !!D.capture });
			if (!gl) throw new Error('WebGL2 indisponível');
			this.programs = {};
			for (const [name, [vertex, fragment]] of Object.entries(PROGRAMS)) this.programs[name] = this.compile(vertex, fragment);
			this.index = gl.createBuffer();
			const count = 1 << 18;
			const list = new Uint32Array(count * 6);
			for (let i = 0; i < count; i++) list.set([i * 4, i * 4 + 1, i * 4 + 2, i * 4, i * 4 + 2, i * 4 + 3], i * 6);
			gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, this.index);
			gl.bufferData(gl.ELEMENT_ARRAY_BUFFER, list, gl.STATIC_DRAW);
			this.solid = new Batch();
			this.glow = new Batch();
			this.chunks = [];
			this.pieces = [];
			this.particles = [];
			this.camera = { yaw: 0.7, pitch: -0.9, distance: 80, target: [0, 0, 0], eye: [0, 0, 0] };
			this.setupDynamic();
		}

		compile(vertex, fragment) {
			const { gl } = this;
			const program = gl.createProgram();
			for (const [type, source] of [[gl.VERTEX_SHADER, vertex], [gl.FRAGMENT_SHADER, fragment]]) {
				const shader = gl.createShader(type);
				gl.shaderSource(shader, source);
				gl.compileShader(shader);
				if (!gl.getShaderParameter(shader, gl.COMPILE_STATUS)) throw new Error(gl.getShaderInfoLog(shader));
				gl.attachShader(program, shader);
			}
			gl.linkProgram(program);
			if (!gl.getProgramParameter(program, gl.LINK_STATUS)) throw new Error(gl.getProgramInfoLog(program));
			const uniforms = {};
			for (let i = 0; i < gl.getProgramParameter(program, gl.ACTIVE_UNIFORMS); i++) {
				const { name } = gl.getActiveUniform(program, i);
				uniforms[name] = gl.getUniformLocation(program, name);
			}
			return { program, uniforms };
		}

		setupDynamic() {
			const { gl } = this;
			this.dynamicArray = gl.createVertexArray();
			this.dynamicBuffer = gl.createBuffer();
			gl.bindVertexArray(this.dynamicArray);
			gl.bindBuffer(gl.ARRAY_BUFFER, this.dynamicBuffer);
			[[0, 3, 0], [1, 3, 12], [2, 4, 24], [3, 2, 40]].forEach(([slot, size, offset]) => {
				gl.enableVertexAttribArray(slot);
				gl.vertexAttribPointer(slot, size, gl.FLOAT, false, 48, offset);
			});
			gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, this.index);
			this.zoneArray = gl.createVertexArray();
			this.zoneBuffer = gl.createBuffer();
			gl.bindVertexArray(this.zoneArray);
			gl.bindBuffer(gl.ARRAY_BUFFER, this.zoneBuffer);
			gl.enableVertexAttribArray(0);
			gl.vertexAttribPointer(0, 3, gl.FLOAT, false, 12, 0);
			gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, this.index);
			gl.bindVertexArray(null);
		}

		async loadTextures() {
			const { gl } = this;
			const { image, count, columns } = await D.tileSheet();
			if (this.tileCount !== count) {
				this.tileCount = count;
				const canvas = document.createElement('canvas');
				canvas.width = image.width, canvas.height = image.height;
				const g = canvas.getContext('2d', { willReadFrequently: true });
				g.drawImage(image, 0, 0);
				this.tiles ??= gl.createTexture();
				gl.bindTexture(gl.TEXTURE_2D_ARRAY, this.tiles);
				gl.texImage3D(gl.TEXTURE_2D_ARRAY, 0, gl.RGBA8, 16, 16, count, 0, gl.RGBA, gl.UNSIGNED_BYTE, null);
				for (let i = 0; i < count; i++) {
					const pixels = g.getImageData(i % columns * 16, Math.floor(i / columns) * 16, 16, 16).data;
					bleed(pixels);
					gl.texSubImage3D(gl.TEXTURE_2D_ARRAY, 0, 0, 0, i, 16, 16, 1, gl.RGBA, gl.UNSIGNED_BYTE, pixels);
				}
				gl.generateMipmap(gl.TEXTURE_2D_ARRAY);
				gl.texParameteri(gl.TEXTURE_2D_ARRAY, gl.TEXTURE_MAG_FILTER, gl.NEAREST);
				gl.texParameteri(gl.TEXTURE_2D_ARRAY, gl.TEXTURE_MIN_FILTER, gl.NEAREST_MIPMAP_LINEAR);
				gl.texParameteri(gl.TEXTURE_2D_ARRAY, gl.TEXTURE_MAX_LEVEL, 3);
				gl.texParameteri(gl.TEXTURE_2D_ARRAY, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);
				gl.texParameteri(gl.TEXTURE_2D_ARRAY, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
				this.sheet = canvas;
			}
			if (this.atlas) return;
			const assets = globalThis.DungeonGameAssets;
			this.atlas = gl.createTexture();
			gl.bindTexture(gl.TEXTURE_2D, this.atlas);
			if (assets) gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, await D.loadImage(assets.atlas));
			else gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, 1, 1, 0, gl.RGBA, gl.UNSIGNED_BYTE, new Uint8Array([255, 255, 255, 255]));
			gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.NEAREST);
			gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.NEAREST);
		}

		// Mundo

		async setWorld(world, parts = []) {
			const { gl } = this;
			for (const chunk of [...this.chunks, ...this.pieces.flat()]) this.freeChunk(chunk);
			this.world = world;
			this.chunks = [];
			this.particles = [];
			this.roomCells = new Map();
			for (let z = 0; z * 16 < world.nz; z++) for (let x = 0; x * 16 < world.nx; x++) this.chunks.push(this.buildChunk(x, z));
			this.pieces = parts.map((part) => this.meshPart(part));
			for (const kind of Object.values(D.PropKinds ?? {})) D.blockQuads(kind.block);
			for (const id of ['iron_bars', 'cobweb', 'water', 'lava', 'sand', 'iron_block', 'copper_block', 'gold_block', 'emerald_block', 'chiseled_deepslate', 'azalea_leaves', 'cobblestone', 'dripstone_block', 'magma_block', 'polished_blackstone', 'cracked_stone_bricks', 'cactus', 'iron_chain']) D.blockQuads(id);
			await this.loadTextures();
			gl.bindVertexArray(null);
			const { theme } = world;
			this.look = { sky: world.sky === 'closed' ? [0, 0, 0] : D.hex(theme.sky ?? '#7fb8ee').map((c) => 0.35 + c / 255 * 0.6), ambient: 0.16 + (theme.ambient ?? 4) * 0.02, fog: D.hex(theme.fog).map((c) => c / 255), fogDistance: theme.fogDistance ?? (world.sky === 'closed' ? 46 : 80) };
		}

		freeChunk(chunk) {
			const { gl } = this;
			for (const part of [chunk.solid, chunk.clear]) if (part) gl.deleteBuffer(part.buffer), gl.deleteVertexArray(part.array);
		}

		buildChunk(cx, cz) {
			const mesh = D.meshChunk(this.world, cx, cz);
			return { cx, cz, low: mesh.low, high: mesh.high, solid: this.upload(mesh.solid), clear: this.upload(mesh.clear) };
		}

		upload(bytes) {
			if (!bytes.length) return null;
			const { gl } = this;
			const array = gl.createVertexArray(), buffer = gl.createBuffer();
			gl.bindVertexArray(array);
			gl.bindBuffer(gl.ARRAY_BUFFER, buffer);
			gl.bufferData(gl.ARRAY_BUFFER, bytes, gl.STATIC_DRAW);
			for (let i = 0; i < 5; i++) gl.enableVertexAttribArray(i);
			gl.vertexAttribPointer(0, 3, gl.SHORT, false, 16, 0);
			gl.vertexAttribIPointer(1, 1, gl.UNSIGNED_SHORT, 16, 6);
			gl.vertexAttribPointer(2, 2, gl.UNSIGNED_BYTE, true, 16, 8);
			gl.vertexAttribPointer(3, 2, gl.UNSIGNED_BYTE, true, 16, 10);
			gl.vertexAttribPointer(4, 4, gl.UNSIGNED_BYTE, true, 16, 12);
			gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, this.index);
			gl.bindVertexArray(null);
			return { array, buffer, quads: bytes.length / 64 };
		}

		rebuildAt(x, z) {
			const cx = Math.floor(x / 16), cz = Math.floor(z / 16);
			const i = this.chunks.findIndex((c) => c.cx === cx && c.cz === cz);
			if (i < 0) return;
			this.freeChunk(this.chunks[i]);
			this.chunks[i] = this.buildChunk(cx, cz);
		}

		// Lotes

		light(x, y, z) {
			const { world } = this;
			const i = [Math.floor(x), Math.floor(y), Math.floor(z)];
			if (!world.has(...i)) return [0, 1];
			let j = world.at(...i);
			if (B.opaque(world.block[j]) && world.has(i[0], i[1] + 1, i[2])) j += world.layer;
			return [Math.max(world.lamp[j] / 15, 0.12), world.skylight[j] / 15];
		}

		block(out, id, x, y, z, options = {}) {
			const { scale = 1, spin = 0, color = [1, 1, 1, 1], light = this.light(x + 0.5, y + 0.3, z + 0.5), meta = 0, height = 1 } = options;
			const tint = D.tintOf(id, this.world.theme);
			const c = Math.cos(spin), s = Math.sin(spin);
			for (const q of D.blockQuads(id, meta)) {
				const shade = { up: 1, down: 0.55, north: 0.8, south: 0.8 }[q.side] ?? 0.66;
				const tone = q.tint || !globalThis.DungeonGameAssets ? tint : [255, 255, 255];
				const k = B.list[B.get(id)].shape === 'cross' ? 1 : shade;
				for (const [px, py, pz, u, v] of q.points) {
					const lx = (px - 0.5) * scale, lz = (pz - 0.5) * scale;
					out.vertex(x + 0.5 + lx * c + lz * s, y + py * scale * height, z + 0.5 - lx * s + lz * c, u, v, q.tile, tone[0] / 255 * color[0] * k, tone[1] / 255 * color[1] * k, tone[2] / 255 * color[2] * k, color[3], light);
				}
			}
		}

		/** Item sempre virado para a câmera. */
		sprite(out, tile, x, y, z, size, color = [1, 1, 1, 1], light = [2, 1], crop = null) {
			const { s, u } = this.basis;
			const [u0, v0, u1, v1] = crop ?? [0, 0, 1, 1];
			for (const [a, b, tu, tv] of [[-1, 1, u0, v0], [-1, -1, u0, v1], [1, -1, u1, v1], [1, 1, u1, v0]]) {
				out.vertex(x + (s[0] * a + u[0] * b) * size, y + (s[1] * a + u[1] * b) * size, z + (s[2] * a + u[2] * b) * size, tu, tv, tile, ...color, light);
			}
		}

		bar(out, x, y, z, width, share, color) {
			const { eye } = this.camera;
			const near = Math.min(1, Math.hypot(x - eye[0], y - eye[1], z - eye[2]) / 5);
			width *= near;
			const { s, u, f } = this.basis;
			const quad = (from, to, height, tone, lift) => {
				for (const [a, b] of [[from, height], [from, -height], [to, -height], [to, height]]) out.vertex(x + s[0] * a + u[0] * b - f[0] * lift, y + s[1] * a + u[1] * b - f[1] * lift, z + s[2] * a + u[2] * b - f[2] * lift, 0, 0, 0, ...tone, 1, [2, 1]);
			};
			quad(-width, width, 0.055 * near, [0.08, 0.08, 0.08], 0);
			quad(-width + 0.02, -width + 0.02 + (width * 2 - 0.04) * Math.max(0, share), 0.035 * near, color, 0.01);
		}

		cuboid(out, x0, y0, z0, x1, y1, z1, color, angle = 0, ox = 0, oz = 0) {
			const c = Math.cos(angle), s = Math.sin(angle);
			const put = (x, y, z) => out.vertex(ox + x * c + z * s, y, oz - x * s + z * c, 0, 0, 0, ...color, [2, 1]);
			for (const f of [[[x0, y1, z0], [x0, y1, z1], [x1, y1, z1], [x1, y1, z0]], [[x1, y1, z0], [x1, y0, z0], [x0, y0, z0], [x0, y1, z0]], [[x0, y1, z1], [x0, y0, z1], [x1, y0, z1], [x1, y1, z1]], [[x0, y1, z0], [x0, y0, z0], [x0, y0, z1], [x0, y1, z1]], [[x1, y1, z1], [x1, y0, z1], [x1, y0, z0], [x1, y1, z0]]]) for (const p of f) put(...p);
		}

		burst(x, y, z, tile, count, options = {}) {
			for (let k = 0; k < count && this.particles.length < 500; k++) {
				const u = Math.floor(Math.random() * 12) / 16, v = Math.floor(Math.random() * 12) / 16;
				this.particles.push({ x: x + (Math.random() - 0.5) * (options.spread ?? 0.8), y: y + Math.random() * (options.spread ?? 0.8), z: z + (Math.random() - 0.5) * (options.spread ?? 0.8), vx: (Math.random() - 0.5) * 3, vy: 1.5 + Math.random() * 2.5, vz: (Math.random() - 0.5) * 3, life: 0.4 + Math.random() * 0.4, size: options.size ?? 0.07, tile, crop: [u, v, u + 0.25, v + 0.25], color: options.color ?? [1, 1, 1, 1], gravity: options.gravity ?? 9 });
			}
		}

		// Quadro

		resize() {
			const { canvas, gl } = this;
			const ratio = Math.min(globalThis.devicePixelRatio || 1, 2);
			const w = Math.max(1, Math.round(canvas.clientWidth * ratio)), h = Math.max(1, Math.round(canvas.clientHeight * ratio));
			if (canvas.width !== w || canvas.height !== h) canvas.width = w, canvas.height = h;
			gl.viewport(0, 0, w, h);
		}

		setCamera(mode, player) {
			const { camera, canvas } = this;
			let fov = 1.15, far = 220, near = 0.06;
			if (mode === 'first') {
				far = this.look.far ?? far;
				camera.eye = [player.x, player.y + (player.sneaking ? 1.35 : 1.62), player.z];
				this.basis = looking(player.yaw, player.pitch);
			} else {
				fov = 0.7, near = 1, far = Math.max(900, camera.distance * 2.5);
				this.basis = looking(camera.yaw, camera.pitch);
				camera.eye = camera.target.map((t, i) => t - this.basis.f[i] * camera.distance);
			}
			this.mode = mode;
			this.wide = Math.tan(fov / 2);
			this.view = mul(perspective(fov, canvas.width / canvas.height, near, far), this.basis.matrix);
		}

		project(x, y, z) {
			const m = this.view, e = this.camera.eye;
			const p = [x - e[0], y - e[1], z - e[2]];
			const w = m[3] * p[0] + m[7] * p[1] + m[11] * p[2] + m[15];
			if (w <= 0) return null;
			return [((m[0] * p[0] + m[4] * p[1] + m[8] * p[2] + m[12]) / w * 0.5 + 0.5) * this.canvas.clientWidth, (0.5 - (m[1] * p[0] + m[5] * p[1] + m[9] * p[2] + m[13]) / w * 0.5) * this.canvas.clientHeight];
		}

		visible(chunk) {
			const m = this.view, e = this.camera.eye;
			const corners = [];
			for (const x of [chunk.cx * 16, chunk.cx * 16 + 16]) for (const y of [chunk.low, chunk.high + 1]) for (const z of [chunk.cz * 16, chunk.cz * 16 + 16]) {
				const p = [x - e[0], y - e[1], z - e[2]];
				corners.push([m[0] * p[0] + m[4] * p[1] + m[8] * p[2] + m[12], m[1] * p[0] + m[5] * p[1] + m[9] * p[2] + m[13], m[3] * p[0] + m[7] * p[1] + m[11] * p[2] + m[15]]);
			}
			return corners.some(([x, , w]) => x > -w) && corners.some(([x, , w]) => x < w) && corners.some(([, y, w]) => y > -w) && corners.some(([, y, w]) => y < w) && corners.some(([, , w]) => w > 0);
		}

		use(name, options) {
			const { gl, look } = this;
			const { program, uniforms: u } = this.programs[name];
			gl.useProgram(program);
			gl.uniformMatrix4fv(u.uView, false, this.view);
			gl.uniform3fv(u.uEye, this.camera.eye);
			if (u.uSky) {
				gl.uniform3fv(u.uSky, look.sky);
				gl.uniform1f(u.uAmbient, look.ambient + (this.mode === 'first' ? 0 : 0.6));
				gl.uniform3fv(u.uFog, look.fog);
				gl.uniform1f(u.uFogDistance, this.mode === 'first' ? look.fogDistance * (options.dim ? 0.55 : 1) : 1e6);
				gl.uniform1f(u.uDim, (options.dim && this.mode === 'first' ? 0.7 : 1) * (look.power ?? 1));
				gl.uniform3fv(u.uLamp, look.lamp ?? WARM);
			}
			if (u.uModel) gl.uniformMatrix4fv(u.uModel, false, IDENTITY);
			if (u.uTiles) gl.uniform1i(u.uTiles, 0);
			if (u.uAtlas) gl.uniform1i(u.uAtlas, 1);
			return u;
		}

		draw(options = {}) {
			const { gl, look, camera } = this;
			this.resize();
			this.setCamera(options.mode ?? 'orbit', options.player);
			const cut = options.cut ?? 1e6;
			const back = this.mode === 'first' ? (this.world.sky === 'closed' ? look.fog : options.dim ? look.fog : D.hex(this.world.theme.sky ?? this.world.theme.fog).map((c) => c / 255)) : [0.078, 0.086, 0.1];
			gl.clearColor(...back, 1);
			gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);
			if (options.sky) this.drawSky(options.sky);
			gl.enable(gl.DEPTH_TEST);
			gl.enable(gl.CULL_FACE);
			gl.disable(gl.BLEND);
			gl.activeTexture(gl.TEXTURE1);
			gl.bindTexture(gl.TEXTURE_2D, this.atlas);
			gl.activeTexture(gl.TEXTURE0);
			gl.bindTexture(gl.TEXTURE_2D_ARRAY, this.tiles);

			const seen = this.chunks.filter((c) => (c.solid || c.clear) && this.visible(c));
			let u = this.use('world', options);
			gl.uniform1f(u.uCut, cut);
			gl.uniform1f(u.uAlpha, 1);
			for (const chunk of seen) if (chunk.solid) this.quads(chunk.solid);
			for (const part of options.parts ?? []) {
				gl.uniformMatrix4fv(u.uModel, false, part.matrix);
				for (const chunk of part.chunks) if (chunk.solid) this.quads(chunk.solid);
			}
			if (options.rifts) this.drawRifts(options.rifts);

			this.solid.n = this.glow.n = 0;
			options.fill?.(this.solid, this.glow);
			this.stepParticles(options.dt ?? 0);
			u = this.use('dynamic', options);
			gl.disable(gl.CULL_FACE);
			this.flush(this.solid);

			if (options.zones?.length) this.drawZones(options.zones);
			gl.enable(gl.BLEND);
			gl.blendFunc(gl.SRC_ALPHA, gl.ONE_MINUS_SRC_ALPHA);
			gl.depthMask(false);
			gl.enable(gl.CULL_FACE);
			u = this.use('world', options);
			gl.uniform1f(u.uCut, cut);
			gl.uniform1f(u.uAlpha, 0.72);
			for (const chunk of seen) if (chunk.clear) this.quads(chunk.clear);
			gl.disable(gl.CULL_FACE);
			this.use('dynamic', options);
			this.flush(this.glow);
			gl.depthMask(true);
			gl.disable(gl.BLEND);

			if (options.hand) {
				gl.clear(gl.DEPTH_BUFFER_BIT);
				this.solid.n = 0;
				options.hand(this.solid);
				this.use('dynamic', { ...options, dim: false });
				this.flush(this.solid);
			}
			return { eye: camera.eye };
		}

		drawSky(sky) {
			const { gl, look, camera, basis, canvas } = this;
			const { program, uniforms: u } = this.programs.sky;
			gl.useProgram(program);
			gl.disable(gl.DEPTH_TEST);
			gl.disable(gl.CULL_FACE);
			gl.disable(gl.BLEND);
			const wide = this.wide * canvas.width / canvas.height;
			gl.uniform3fv(u.uForward, basis.f);
			gl.uniform3fv(u.uSide, basis.s.map((v) => v * wide));
			gl.uniform3fv(u.uUp, basis.u.map((v) => v * this.wide));
			gl.uniform3fv(u.uFog, look.fog);
			gl.uniform3fv(u.uEye, camera.eye);
			for (const [name, value] of Object.entries(sky)) Array.isArray(value) ? gl.uniform3fv(u[name], value) : gl.uniform1f(u[name], value);
			gl.bindVertexArray(null);
			gl.drawArrays(gl.TRIANGLES, 0, 3);
		}

		drawRifts(rifts) {
			const { gl, look } = this;
			const { program, uniforms: u } = this.programs.rift;
			gl.useProgram(program);
			gl.disable(gl.CULL_FACE);
			gl.uniformMatrix4fv(u.uView, false, this.view);
			gl.uniform3fv(u.uEye, this.camera.eye);
			gl.uniform3fv(u.uFog, look.fog);
			gl.uniform1f(u.uFogDistance, look.fogDistance);
			gl.bindVertexArray(this.zoneArray);
			gl.bindBuffer(gl.ARRAY_BUFFER, this.zoneBuffer);
			for (const { matrix, size: [w, h], shape, open, time, color } of rifts) {
				gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-w, h, 0, -w, -h, 0, w, -h, 0, w, h, 0].map((v) => v / 2)), gl.DYNAMIC_DRAW);
				gl.uniformMatrix4fv(u.uModel, false, matrix);
				gl.uniform2f(u.uSize, w, h);
				gl.uniform1f(u.uKind, { rect: 0, round: 1, tear: 2 }[shape]);
				gl.uniform1f(u.uOpen, open);
				gl.uniform1f(u.uTime, time);
				gl.uniform3fv(u.uColor, color);
				gl.drawElements(gl.TRIANGLES, 6, gl.UNSIGNED_INT, 0);
			}
			gl.enable(gl.CULL_FACE);
		}

		/** Malha de uma peça que se mexe inteira, como uma porta ou uma cabeça. */
		meshPart(volume) {
			const chunks = [];
			for (let z = 0; z * 16 < volume.nz; z++) for (let x = 0; x * 16 < volume.nx; x++) {
				const mesh = D.meshChunk(volume, x, z);
				if (mesh.solid.length) chunks.push({ solid: this.upload(mesh.solid) });
			}
			return chunks;
		}

		quads(part) {
			const { gl } = this;
			gl.bindVertexArray(part.array);
			gl.drawElements(gl.TRIANGLES, part.quads * 6, gl.UNSIGNED_INT, 0);
		}

		flush(batch) {
			if (!batch.n) return;
			const { gl } = this;
			gl.bindVertexArray(this.dynamicArray);
			gl.bindBuffer(gl.ARRAY_BUFFER, this.dynamicBuffer);
			gl.bufferData(gl.ARRAY_BUFFER, batch.data.subarray(0, batch.n * 12), gl.DYNAMIC_DRAW);
			gl.drawElements(gl.TRIANGLES, batch.n / 4 * 6, gl.UNSIGNED_INT, 0);
		}

		drawZones(zones) {
			const { gl } = this;
			const u = this.use('zone', {});
			gl.enable(gl.BLEND);
			gl.blendFunc(gl.SRC_ALPHA, gl.ONE_MINUS_SRC_ALPHA);
			gl.depthMask(false);
			gl.bindVertexArray(this.zoneArray);
			gl.bindBuffer(gl.ARRAY_BUFFER, this.zoneBuffer);
			for (const h of zones) {
				const reach = (h.shape === 'line' ? h.length : h.r) + 1;
				const y = h.y + 0.04;
				const quads = h.cells ? h.cells.flatMap(([a, b, c]) => [a, b, c, a, b, c + 1, a + 1, b, c + 1, a + 1, b, c]) : [h.x - reach, y, h.z - reach, h.x - reach, y, h.z + reach, h.x + reach, y, h.z + reach, h.x + reach, y, h.z - reach];
				if (!quads.length) continue;
				gl.bufferData(gl.ARRAY_BUFFER, new Float32Array(quads), gl.DYNAMIC_DRAW);
				gl.uniform3f(u.uCenter, h.x, y, h.z);
				gl.uniform4f(u.uShape, { circle: 0, ring: 1, line: 2, cone: 3 }[h.shape], h.shape === 'line' ? h.length : h.r, h.shape === 'line' ? h.width : h.arc ?? 0, 0);
				gl.uniform2f(u.uAngle, Math.sin(h.angle ?? 0), Math.cos(h.angle ?? 0));
				gl.uniform1f(u.uFill, h.warn > 0 ? 1 - h.warn / (h.total || 1) : 2);
				gl.uniform4f(u.uColor, ...D.hex(TONES[h.color] ?? h.color ?? TONES.danger).map((c) => c / 255), h.warn > 0 ? 0.85 : h.soft ? 0.7 : 1);
				gl.drawElements(gl.TRIANGLES, quads.length / 2, gl.UNSIGNED_INT, 0);
			}
			gl.depthMask(true);
			gl.disable(gl.BLEND);
		}

		stepParticles(dt) {
			this.particles = this.particles.filter((p) => {
				p.life -= dt;
				p.vy -= p.gravity * dt;
				p.x += p.vx * dt, p.y += p.vy * dt, p.z += p.vz * dt;
				const close = Math.hypot(p.x - this.camera.eye[0], p.y - this.camera.eye[1], p.z - this.camera.eye[2]) < 0.8;
				if (p.life > 0 && !close) this.sprite(this.solid, p.tile, p.x, p.y, p.z, p.size, p.color, this.light(p.x, p.y, p.z), p.crop);
				return p.life > 0;
			});
		}
	};

	/** Pinta os pixels transparentes com a cor vizinha, para não aparecer borda clara nas folhas de longe. */
	function bleed(pixels) {
		let r = 0, g = 0, b = 0, n = 0;
		for (let i = 0; i < pixels.length; i += 4) if (pixels[i + 3] > 100) r += pixels[i], g += pixels[i + 1], b += pixels[i + 2], n++;
		if (!n || n === 256) return;
		for (let i = 0; i < pixels.length; i += 4) if (pixels[i + 3] <= 100) pixels[i] = r / n, pixels[i + 1] = g / n, pixels[i + 2] = b / n;
	}

	D.TONES = TONES;
})();
