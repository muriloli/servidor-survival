/**
 * Leva os portais e as criaturas gigantes para o cliente do mod, com as poses de referência que o teste em Java confere.
 * O terreno em volta dos portais fica de fora: no jogo ele é o do próprio mundo.
 * Uso: node ferramentas/exportar-modelos.cjs
 */
const fs = require('node:fs');
const path = require('node:path');
const zlib = require('node:zlib');

const root = path.join(__dirname, '..', '..');
const D = require('../testes/carregar.cjs');
D.PortalKit.ground = () => () => 0;
D.PortalKit.trees = () => {};
D.bakeLight = () => {};
require('../js/giants.js');
require('../js/portals.js');

const STANDIN = { skeleton_skull: 'bone_block', water: 'air', lava: 'air' };
const GIANTS = ['epica', 'arvore', 'montanha', 'lendaria', 'dragao', 'mitica', 'abissal'];
const STATES = [
	{ awake: 0, time: 0 }, { awake: 0.4, time: 1.7 }, { awake: 0.8, time: 5.3 }, { awake: 1, time: 9.1 },
	{ awake: 1, time: 3.3, hunt: true, fly: true, fire: 0.6, beat: 0.5, strike: { x: 3, y: 2, z: -4, angle: 0.7, raise: 0.4 } },
];

class Writer {
	bytes = [];
	varint(n) {
		for (n >>>= 0; n > 127; n >>>= 7) this.bytes.push(n & 127 | 128);
		this.bytes.push(n);
	}
	int(n) {
		this.varint(n < 0 ? -n * 2 - 1 : n * 2);
	}
	text(s) {
		const b = Buffer.from(s, 'utf8');
		this.varint(b.length);
		this.bytes.push(...b);
	}
	float(v) {
		const b = Buffer.alloc(4);
		b.writeFloatBE(v);
		this.bytes.push(...b);
	}
}

function trimmed(part) {
	const ids = new Array(part.block.length), low = [Infinity, Infinity, Infinity], high = [-Infinity, -Infinity, -Infinity];
	for (let i = 0; i < ids.length; i++) {
		const id = D.Blocks.id(part.block[i]), name = STANDIN[id] ?? id;
		ids[i] = name;
		if (name === 'air') continue;
		const at = [i % part.nx, Math.floor(i / part.layer), Math.floor(i % part.layer / part.nx)];
		at.forEach((v, k) => { low[k] = Math.min(low[k], v); high[k] = Math.max(high[k], v); });
	}
	const size = high.map((v, k) => (v < low[k] ? 0 : v - low[k] + 1)), cells = [];
	for (let y = 0; y < size[1]; y++) for (let z = 0; z < size[2]; z++) for (let x = 0; x < size[0]; x++) cells.push(ids[part.at(x + low[0], y + low[1], z + low[2])]);
	return { origin: size[0] ? part.o.map((v, k) => v + low[k]) : [0, 0, 0], size, cells };
}

function write(name, p) {
	const palette = new Map(), out = new Writer(), body = new Writer();
	const index = (id) => palette.get(id) ?? (palette.set(id, palette.size), palette.size - 1);
	index('air');
	let solid = 0;
	for (const part of p.parts) {
		const { origin, size, cells } = trimmed(part);
		body.int(part.joint.parent ? p.parts.indexOf(part.joint.parent) : -1);
		body.varint(part.emissive ? 1 : 0);
		const { show, pose } = part.joint;
		body.float(show === null ? -1 : show === 'strike' ? 2 : show === 'open' ? 3 : show);
		body.varint(pose.length);
		for (const [channel, amount, ...factors] of pose) {
			body.varint(channel);
			body.float(amount);
			body.varint(factors.length);
			for (const [name, ...values] of factors) {
				body.text(name);
				body.varint(values.length);
				values.forEach((v) => body.float(v));
			}
		}
		part.joint.pivot.forEach((v) => body.float(v));
		origin.forEach((v) => body.int(v));
		size.forEach((v) => body.varint(v));
		for (let i = 0; i < cells.length;) {
			let n = i;
			while (n < cells.length && cells[n] === cells[i]) n++;
			body.varint(n - i);
			body.varint(index(cells[i]));
			if (cells[i] !== 'air') solid += n - i;
			i = n;
		}
	}
	out.varint(palette.size);
	for (const id of palette.keys()) out.text(id);
	out.varint(p.parts.length);
	const rifts = new Writer();
	rifts.varint(p.rifts.length);
	for (const rift of p.rifts) {
		rifts.int(rift.parent ? p.parts.indexOf(rift.parent) : -1);
		[...rift.at, ...rift.size].forEach((v) => rifts.float(v));
		rifts.text(rift.shape);
	}
	const file = path.join(root, 'src/client/resources/assets/servidorsurvival/voxel', `${name}.bin`);
	fs.mkdirSync(path.dirname(file), { recursive: true });
	const packed = zlib.gzipSync(Buffer.concat([out, body, rifts].map((w) => Buffer.from(w.bytes))), { level: 9 });
	fs.writeFileSync(file, packed);
	console.log(name, p.parts.length, 'peças', solid, 'blocos', packed.length, 'bytes');
}

function poses(name, p) {
	return STATES.map((state, n) => {
		const full = { ...state, look: (x, z, limit) => D.clamp(0.3, -limit, limit), pitch: (x, y, z, limit) => D.clamp(-0.2, -limit, limit) };
		const { joints } = D.posePieces(p.parts, [], full, D.PortalKit.move(0, 0, 0));
		const rows = p.parts.map((part) => (joints.has(part) ? [...joints.get(part)].map((v) => v.toFixed(3).replace('-0.000', '0.000')).join(',') : '-'));
		return `${name} ${n} ${rows.join(' ')}`;
	});
}

const reference = [];
for (const [name, p] of [...D.Portals.map(({ id }) => [`portal_${id}`, D.buildPortal(id)]), ...GIANTS.map((id) => [`giant_${id}`, D.buildGiant(id)])]) {
	const parts = p.world ? [Object.assign(p.world, { joint: { pivot: [0, 0, 0], pose: [], parent: null, show: null } }), ...p.parts] : p.parts;
	const model = { parts, rifts: p.rifts };
	write(name, model);
	reference.push(...poses(name, model));
}
const target = path.join(root, 'src/test/resources/poses-referencia.txt');
fs.writeFileSync(target, reference.join('\n') + '\n');
