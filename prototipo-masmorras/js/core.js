(function () {
	const D = globalThis.Dungeon ??= {};

	/** Texto para semente de 32 bits. Inteiros puros, para dar o mesmo resultado em Java. */
	D.hash = function (text) {
		let h = 0x811c9dc5;
		for (let i = 0; i < text.length; i++) {
			h ^= text.charCodeAt(i);
			h = Math.imul(h, 0x01000193);
		}
		return h >>> 0;
	};

	D.Random = class {
		constructor(seed) {
			this.state = (typeof seed === 'string' ? D.hash(seed) : seed) >>> 0;
		}

		next() {
			this.state = (this.state + 0x6d2b79f5) >>> 0;
			let t = this.state;
			t = Math.imul(t ^ (t >>> 15), t | 1);
			t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
			return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
		}

		int(min, max) {
			return min + Math.floor(this.next() * (max - min + 1));
		}

		range(min, max) {
			return min + this.next() * (max - min);
		}

		chance(probability) {
			return this.next() < probability;
		}

		pick(list) {
			return list[Math.floor(this.next() * list.length)];
		}

		weighted(entries) {
			let total = 0;
			for (const entry of entries) total += entry[1];
			let roll = this.next() * total;
			for (const entry of entries) {
				roll -= entry[1];
				if (roll < 0) return entry[0];
			}
			return entries[entries.length - 1][0];
		}

		shuffle(list) {
			const copy = list.slice();
			for (let i = copy.length - 1; i > 0; i--) {
				const j = Math.floor(this.next() * (i + 1));
				[copy[i], copy[j]] = [copy[j], copy[i]];
			}
			return copy;
		}

		fork(label) {
			return new D.Random((D.hash(label) ^ Math.imul(this.state, 0x9e3779b1)) >>> 0);
		}
	};

	function lattice(x, y, z, seed) {
		let h = Math.imul(x, 374761393) ^ Math.imul(y, 668265263) ^ Math.imul(z, 2147483647) ^ seed;
		h = Math.imul(h ^ (h >>> 13), 1274126177);
		return ((h ^ (h >>> 16)) >>> 0) / 4294967296;
	}

	D.cellNoise = lattice;

	/** Ruído de valor suave, entre 0 e 1. */
	D.noise = function (x, y, z, seed) {
		const x0 = Math.floor(x), y0 = Math.floor(y), z0 = Math.floor(z);
		const fx = x - x0, fy = y - y0, fz = z - z0;
		const sx = fx * fx * (3 - 2 * fx), sy = fy * fy * (3 - 2 * fy), sz = fz * fz * (3 - 2 * fz);
		const mix = (a, b, t) => a + (b - a) * t;
		const plane = (k) => mix(
			mix(lattice(x0, y0, z0 + k, seed), lattice(x0 + 1, y0, z0 + k, seed), sx),
			mix(lattice(x0, y0 + 1, z0 + k, seed), lattice(x0 + 1, y0 + 1, z0 + k, seed), sx), sy);
		return mix(plane(0), plane(1), sz);
	};

	D.clamp = (value, min, max) => Math.max(min, Math.min(max, value));
	D.lerp = (a, b, t) => a + (b - a) * t;

	/** Direções: 0 leste, 1 sul, 2 oeste, 3 norte. */
	D.DIRS = [[1, 0], [0, 1], [-1, 0], [0, -1]];

	class Heap {
		constructor() {
			this.keys = [];
			this.values = [];
		}

		get size() {
			return this.keys.length;
		}

		push(key, value) {
			const { keys, values } = this;
			let i = keys.length;
			keys.push(key);
			values.push(value);
			while (i > 0) {
				const parent = (i - 1) >> 1;
				if (keys[parent] <= key) break;
				keys[i] = keys[parent];
				values[i] = values[parent];
				i = parent;
			}
			keys[i] = key;
			values[i] = value;
		}

		pop() {
			const { keys, values } = this;
			const top = values[0];
			const key = keys.pop();
			const value = values.pop();
			const size = keys.length;
			if (size > 0) {
				let i = 0;
				for (;;) {
					let child = 2 * i + 1;
					if (child >= size) break;
					if (child + 1 < size && keys[child + 1] < keys[child]) child++;
					if (keys[child] >= key) break;
					keys[i] = keys[child];
					values[i] = values[child];
					i = child;
				}
				keys[i] = key;
				values[i] = value;
			}
			return top;
		}
	}

	D.Heap = Heap;
})();
