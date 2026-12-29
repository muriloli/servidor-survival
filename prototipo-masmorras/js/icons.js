(function () {
	const D = globalThis.Dungeon;
	const game = globalThis.DungeonGameAssets ?? null;

	// Ícones próprios de 8x8, usados quando os do jogo não estão em local/.
	const COLORS = { k: '#2a2a2a', w: '#f2f2f2', g: '#9aa3a8', b: '#7a5230', y: '#f2cf4a', o: '#c98a1f', r: '#d8343c', p: '#a45ee0', c: '#6fd0e0', e: '#3fcf74', d: '#5a5f66' };
	const ART = {
		sword: ['......wg', '.....wgg', '....wgg.', 'b..wgg..', '.bwgg...', '..bg....', '.b.b....', 'b.......'],
		bow: ['..bbb...', '.....bb.', '..g...b.', '...g..bb', '....g..b', '.....g.b', '......gb', '.......b'],
		arrow: ['......kk', '.....bkk', '....b...', '...b....', '..b.....', 'wb......', 'ww......', '........'],
		coin: ['........', '..yyyy..', '.yowwoy.', '.ywyyoy.', '.ywyyoy.', '.yoooyy.', '..yyyy..', '........'],
		heart: ['.rr..rr.', 'rwrrrrrr', 'rrrrrrrr', 'rrrrrrrr', '.rrrrrr.', '..rrrr..', '...rr...', '........'],
		potion: ['...ww...', '...gg...', '...ww...', '..wrrw..', '.wrrrrw.', '.wrrrrw.', '.wrrrrw.', '..wwww..'],
		book: ['.pppppp.', '.pwwwwp.', '.pyyyyp.', '.pppppp.', '.pyppyp.', '.pppppp.', '.wwwwww.', '.pppppp.'],
		key: ['..oo....', '.oyyo...', '.oyyo...', '..oo....', '..oy....', '..oyy...', '..oy....', '..oyy...'],
		chest: ['........', '.bbbbbb.', '.booooob', '.bbyybb.', '.boyyob.', '.boooob.', '.bbbbbb.', '........'],
		skull: ['.wwwwww.', 'wwwwwwww', 'wwwwwwww', 'wkkwwkkw', 'wkkwwkkw', 'wwwkkwww', '.wwwwww.', '..w.ww..'],
		star: ['...ww...', '...ww...', '..wwww..', 'wwwccwww', 'wwwccwww', '..wwww..', '...ww...', '...ww...'],
		orb: ['..cccc..', '.cwwccc.', 'cwwcccce', 'cwccccee', 'ccccccee', 'cccccee.', '.ceeee..', '........'],
		flame: ['...o....', '...oo...', '..ooyo..', '.oyyyo..', '.oywyyo.', '.oywwyo.', '..oyyo..', '...oo...'],
		shield: ['bbbbbbb.', 'bggwggb.', 'bggwggb.', 'bwwwwwb.', 'bggwggb.', '.bgwgb..', '..bwb...', '...b....'],
		clock: ['..yyyy..', '.ywwwwy.', 'ywwkwwwy', 'ywwkwwwy', 'ywwkkkwy', 'ywwwwwwy', '.ywwwwy.', '..yyyy..'],
		feather: ['......ww', '.....www', '....wwg.', '...wwg..', '..wwg...', '..wg....', '.b......', 'b.......'],
	};
	const ALIAS = {
		iron_sword: 'sword', bow_pulling_0: 'bow', bow_pulling_1: 'bow', bow_pulling_2: 'bow', gold_nugget: 'coin', splash_potion: 'potion', enchanted_book: 'book', trial_key: 'key', ominous_trial_key: 'key', skeleton_skull: 'skull', wither_skeleton_skull: 'skull', nether_star: 'star', totem_of_undying: 'star', ender_pearl: 'orb', wind_charge: 'orb', ghast_tear: 'orb', snowball: 'orb', blue_ice: 'orb', respawn_anchor: 'star',
		fire_charge: 'flame', golden_apple: 'heart', rabbit_foot: 'feather', spyglass: 'clock', cactus: 'shield', lightning_rod: 'sword', copper_block: 'key', iron_block: 'key', gold_block: 'key', emerald_block: 'key', magma_block: 'flame', barrel: 'coin', water_cauldron: 'potion',
		trial_spawner: 'flame', beacon: 'star', bone: 'skull', compass_00: 'clock', clock_00: 'clock', emerald: 'coin', enchanting_table: 'book', chiseled_stone_bricks: 'chest',
	};

	function paint(rows) {
		const canvas = document.createElement('canvas');
		canvas.width = canvas.height = 16;
		const g = canvas.getContext('2d');
		rows.forEach((row, y) => [...row].forEach((c, x) => {
			if (c === '.') return;
			g.fillStyle = COLORS[c];
			g.fillRect(x * 2, y * 2, 2, 2);
		}));
		return canvas;
	}

	const extra = new Map();
	let base = 0;

	/** Ícones desenhados aqui entram no fim da folha de texturas. */
	const loadSheet = D.tileSheet;
	D.tileSheet = async function () {
		const sheet = await loadSheet();
		const names = game ? ['heart', 'shield', 'chest', 'skull'] : Object.keys(ART);
		base = sheet.count;
		const canvas = document.createElement('canvas');
		canvas.width = 512, canvas.height = Math.ceil((base + names.length) / 32) * 16;
		const g = canvas.getContext('2d');
		g.drawImage(sheet.image, 0, 0);
		names.forEach((name, k) => {
			const tile = base + k;
			extra.set(name, tile);
			g.drawImage(paint(ART[name]), tile % 32 * 16, Math.floor(tile / 32) * 16);
		});
		D.sheetCanvas = canvas;
		urls.clear();
		return { image: canvas, count: base + names.length, columns: 32 };
	};

	const find = D.iconTile;
	const DRAWN = { chest: 'chest', shield: 'shield', skeleton_skull: 'skull', wither_skeleton_skull: 'skull' };
	D.iconTile = (name) => (game ? extra.get(DRAWN[name]) ?? find(name) : extra.get(ALIAS[name] ?? name)) || 0;
	D.heartTile = () => extra.get('heart') ?? 0;

	const urls = new Map();
	/** Endereço de imagem de um ícone, para usar na página. */
	D.iconURL = function (name) {
		if (!urls.has(name)) {
			const tile = D.iconTile(name);
			const canvas = document.createElement('canvas');
			canvas.width = canvas.height = 16;
			if (tile) canvas.getContext('2d').drawImage(D.sheetCanvas, tile % 32 * 16, Math.floor(tile / 32) * 16, 16, 16, 0, 0, 16, 16);
			urls.set(name, canvas.toDataURL());
		}
		return urls.get(name);
	};

	const heart = (color) => paint(ART.heart.map((row) => row.replace(/[rw]/g, (c) => (color ? (c === 'w' ? 'w' : 'r') : 'k')))).toDataURL();
	D.hearts = () => game?.gui ?? { full: heart(true), container: heart(false), half: null };
})();
