/** Texturas de bloco, fonte e rostos. Usa as do jogo quando local/jogo.js existe; sem ele, desenha substitutas. */
const Art = (() => {
	const game = globalThis.GameAssets ?? null;
	const COLORS = {
		stone: '#7d7d7d', andesite: '#888889', tuff: '#6c6d66', gravel: '#837f7e', dirt: '#866043', coarse_dirt: '#77553b', grass_block_top: '#939393', grass_block_side: '#7f7a4a',
		snow: '#f9fefe', stone_bricks: '#7a7979', mossy_stone_bricks: '#737969', cracked_stone_bricks: '#767575', chiseled_stone_bricks: '#777677', polished_andesite: '#848785',
		cobblestone: '#7f7f7f', mossy_cobblestone: '#6e765e', polished_deepslate: '#484849', deepslate_bricks: '#464647', deepslate_tiles: '#363637', dark_oak_planks: '#422b14',
		oak_planks: '#a2824e', stripped_dark_oak_log: '#483823', dark_oak_log: '#3c2e1a', dark_oak_log_top: '#402a15', oak_log: '#6d5532', oak_log_top: '#977949', oak_leaves: '#909090',
		spruce_log: '#3a2510', spruce_log_top: '#6c502e', spruce_leaves: '#7e7e7e', short_grass: '#919191', dandelion: '#d8c62e', cornflower: '#5a79c9', oxeye_daisy: '#d9dfc6',
		lantern: '#d9a25a', iron_bars: '#888b88', gold_block: '#f6d03d', red_concrete: '#8e2020', pink_concrete: '#d5658e', white_concrete: '#cfd5d6', brown_concrete: '#603b1f',
		moss_block: '#596d2d', smooth_stone: '#9e9e9e', plain: '#ffffff',
	};
	const CUTOUT = new Set(['short_grass', 'dandelion', 'cornflower', 'oxeye_daisy', 'iron_bars']);
	const layers = [], names = new Map();
	const fonts = [];

	const canvas = (width, height) => Object.assign(document.createElement('canvas'), { width, height });
	const rgb = color => [1, 3, 5].map(i => parseInt(color.slice(i, i + 2), 16));

	function grain(x, y, seed) {
		let h = Math.imul(x + 11, 374761393) ^ Math.imul(y + 7, 668265263) ^ Math.imul(seed + 3, 1274126177);
		h = Math.imul(h ^ (h >>> 13), 1274126177);
		return ((h ^ (h >>> 16)) >>> 0) / 4294967296;
	}

	const loadImage = src => new Promise((done, fail) => {
		const image = new Image();
		image.onload = () => done(image);
		image.onerror = fail;
		image.src = src;
	});

	function drawn(name, seed) {
		const tile = canvas(16, 16), g = tile.getContext('2d'), color = rgb(COLORS[name]);
		for (let y = 0; y < 16; y++) for (let x = 0; x < 16; x++) {
			let light = .88 + grain(x >> 1, y >> 1, seed) * .14 + grain(x, y, seed) * .08;
			if (name === 'plain') light = 1;
			if (/brick|tiles|cobble/.test(name) && (y % 8 === 7 || (x + (y >> 3) * 8) % 16 === 15)) light = .7;
			if (/planks/.test(name) && y % 4 === 3) light = .74;
			if (/leaves/.test(name) && grain(x, y, seed + 9) < .25) continue;
			if (name === 'iron_bars' && x % 4 > 1 && y % 8) continue;
			if (CUTOUT.has(name) && name !== 'iron_bars') {
				const blade = name === 'short_grass' ? y > 5 + grain(x, 0, seed) * 9 && x % 2 : Math.abs(x - 7.5) < 1 && y > 8 || Math.hypot(x - 7.5, y - 6) < 3;
				if (!blade) continue;
			}
			g.fillStyle = `rgb(${color.map(c => Math.min(255, c * light))})`;
			g.fillRect(x, y, 1, 1);
		}
		return tile;
	}

	function add(name, tile) {
		names.set(name, layers.length);
		layers.push(tile.getContext('2d').getImageData(0, 0, 16, 16).data);
	}

	/** Rosto de 8x8, o mesmo no boneco e no placar. */
	function face([skin, hair], seed) {
		const tile = canvas(8, 8), g = tile.getContext('2d');
		const dot = (color, x, y, w = 1, h = 1) => (g.fillStyle = color, g.fillRect(x, y, w, h));
		dot(skin, 0, 0, 8, 8);
		dot(hair, 0, 0, 8, 2);
		for (let x = 0; x < 8; x++) if (grain(x, 1, seed) > .5) dot(hair, x, 2);
		dot(hair, 0, 2, 1, 2);
		dot(hair, 7, 2, 1, 2);
		dot('#ffffff', 1, 4);
		dot('#ffffff', 6, 4);
		dot('#2d2a3a', 2, 4);
		dot('#2d2a3a', 5, 4);
		dot('rgb(0 0 0 / .22)', 3, 5, 2, 1);
		dot('rgb(0 0 0 / .35)', 3, 6, 2, 1);
		return tile;
	}

	function skin(player, seed) {
		const [flesh, hair, shirt, pants] = player.look;
		const noisy = (paint) => {
			const tile = canvas(16, 16), g = tile.getContext('2d');
			paint(g);
			for (let y = 0; y < 16; y++) for (let x = 0; x < 16; x++) {
				g.fillStyle = `rgb(0 0 0 / ${grain(x >> 1, y >> 1, seed + 5) * .16})`;
				g.fillRect(x, y, 1, 1);
			}
			return tile;
		};
		const fill = (g, color, x, y, w, h) => (g.fillStyle = color, g.fillRect(x, y, w, h));
		player.face = face(player.look, seed);
		const front = canvas(16, 16), f = front.getContext('2d');
		f.imageSmoothingEnabled = false;
		f.drawImage(player.face, 0, 0, 16, 16);
		add(`${player.name}/face`, front);
		add(`${player.name}/side`, noisy(g => (fill(g, flesh, 0, 0, 16, 16), fill(g, hair, 0, 0, 16, 7))));
		add(`${player.name}/hair`, noisy(g => fill(g, hair, 0, 0, 16, 16)));
		add(`${player.name}/torso`, noisy(g => (fill(g, shirt, 0, 0, 16, 16), fill(g, flesh, 6, 0, 4, 1), fill(g, '#3a2a1c', 0, 14, 16, 2), fill(g, '#c9a24a', 7, 14, 2, 2))));
		add(`${player.name}/arm`, noisy(g => (fill(g, shirt, 0, 0, 16, 7), fill(g, flesh, 0, 7, 16, 9))));
		add(`${player.name}/leg`, noisy(g => (fill(g, pants, 0, 0, 16, 12), fill(g, '#2e2822', 0, 12, 16, 4))));
	}

	async function load() {
		let seed = 0;
		for (const name of Object.keys(COLORS)) {
			let tile;
			if (game?.blocks[name]) {
				tile = canvas(16, 16);
				tile.getContext('2d').drawImage(await loadImage(game.blocks[name]), 0, 0);
			}
			add(name, tile ?? drawn(name, ++seed));
		}
		[...PLAYERS, YOU].forEach((player, i) => skin(player, i * 17 + 1));

		for (const { image, chars, height, ascent } of game?.fonts ?? []) {
			const sheet = await loadImage(image);
			const copy = canvas(sheet.width, sheet.height), g = copy.getContext('2d', { willReadFrequently: true });
			g.drawImage(sheet, 0, 0);
			const pixels = g.getImageData(0, 0, copy.width, copy.height).data;
			const w = copy.width / 16, h = copy.height / chars.length, glyphs = new Map();
			chars.forEach((row, line) => [...row].forEach((char, column) => {
				let right = 0;
				for (let x = 0; x < w; x++) for (let y = 0; y < h; y++) if (pixels[((line * h + y) * copy.width + column * w + x) * 4 + 3]) right = x + 1;
				if (right && char !== '\0') glyphs.set(char, { x: column * w, y: line * h, w: right, h });
			}));
			fonts.push({ sheet: copy, glyphs, ascent, height });
		}
	}

	const glyph = char => {
		for (const font of fonts) {
			const found = font.glyphs.get(char);
			if (found) return { font, ...found };
		}
		return null;
	};
	const scratch = canvas(1, 1).getContext('2d');
	const widthOf = text => {
		if (!fonts.length) {
			scratch.font = 'bold 8px Consolas, monospace';
			return Math.ceil(scratch.measureText(text).width);
		}
		return [...text].reduce((sum, char) => sum + (char === ' ' ? 4 : (glyph(char)?.w ?? 5) + 1), 0);
	};

	/** Escreve com a fonte do jogo. `y` é o topo das maiúsculas. */
	function write(g, text, x, y, color, scale = 1, shadow = true) {
		if (shadow) write(g, text, x + scale, y + scale, `rgb(${rgb(color).map(c => c * .22)})`, scale, false);
		if (!fonts.length) {
			g.save();
			g.fillStyle = color;
			g.font = `bold ${8 * scale}px Consolas, monospace`;
			g.fillText(text, x, y + 7 * scale);
			g.restore();
			return;
		}
		const width = widthOf(text) + 1, ink = canvas(width, 16), i = ink.getContext('2d');
		let at = 0;
		for (const char of text) {
			const found = glyph(char);
			if (found) i.drawImage(found.font.sheet, found.x, found.y, found.w, found.h, at, 10 - found.font.ascent, found.w, found.h);
			at += char === ' ' ? 4 : (found?.w ?? 5) + 1;
		}
		i.globalCompositeOperation = 'source-in';
		i.fillStyle = color;
		i.fillRect(0, 0, width, 16);
		g.imageSmoothingEnabled = false;
		g.drawImage(ink, x, y - 3 * scale, width * scale, 16 * scale);
	}

	/** Uma linha de texto como imagem, para o chat e os avisos. */
	function line(text, scale = 2, color = '#ffffff') {
		const image = canvas(widthOf(text) * scale + scale, 12 * scale);
		write(image.getContext('2d'), text, 0, 3 * scale, color, scale);
		image.setAttribute('role', 'img');
		image.setAttribute('aria-label', text);
		return image;
	}

	return { load, layers, layer: name => names.get(name), canvas, write, widthOf, line, grain, rgb };
})();
