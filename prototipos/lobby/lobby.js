(async () => {
	const { FLOOR, CENTER, SPAWN, BOOK, GATE, BOARD } = World;
	const $ = id => document.getElementById(id);
	const MEDALS = ['#f6d264', '#cfd6dc', '#d6915c'];
	const INK = { title: '#f3ead6', name: '#ffffff', soft: '#a9a9ad', value: '#e8d9b0', you: '#8fe3dc' };
	const number = value => value.toLocaleString('pt-BR').replaceAll('\u00a0', '.');

	await Art.load();
	World.build();
	View.start();

	/* ---- Placares ---- */

	const PIXELS = 8, SHARP = 4;

	function board(index, title, note, paint) {
		const w = BOARD.width * PIXELS, h = BOARD.height * PIXELS;
		const image = Art.canvas(w * SHARP, h * SHARP), g = image.getContext('2d');
		g.scale(SHARP, SHARP);
		const center = (text, y, color, scale) => Art.write(g, text, Math.round((w - Art.widthOf(text) * scale) / 2), y, color, scale);
		center(title, 7, INK.title, 2);
		center(note, 27, INK.soft, 1);
		paint(g, w);
		const x = BOARD.centers[index] - 10;
		View.addSign(image, [x, BOARD.y + BOARD.height, BOARD.z + .02], [BOARD.width, 0, 0], [0, -BOARD.height, 0]);
	}

	/** O nível do coração do clã. */
	function heart(g, x, y) {
		['.R.R.', 'RPRRR', 'RRRRR', '.RRR.', '..R..'].forEach((row, line) => [...row].forEach((dot, column) => {
			if (dot === '.') return;
			g.fillStyle = dot === 'P' ? '#e88' : '#c22f2f';
			g.fillRect(x + column, y + 1 + line, 1, 1);
		}));
	}

	const right = (g, text, x, y, color) => Art.write(g, text, x - Art.widthOf(text), y, color);

	function person(g, w, y, place, player, value, own = false) {
		if (own) {
			g.fillStyle = 'rgb(143 227 220 / .16)';
			g.fillRect(5, y - 3, w - 10, 13);
		}
		right(g, `${place}`, 20, y, own ? INK.you : MEDALS[place - 1] ?? INK.soft);
		g.imageSmoothingEnabled = false;
		g.drawImage(player.face, 25, y - 1, 9, 9);
		Art.write(g, player.name, 39, y, own ? INK.you : INK.name);
		right(g, value, w - 9, y, own ? INK.you : INK.value);
	}

	function people(list, value, place) {
		return (g, w) => {
			list.forEach((player, i) => person(g, w, 41 + i * 10, i + 1, player, value(player)));
			person(g, w, 147, place, YOU, value(YOU), true);
		};
	}

	const byLevel = PLAYERS.toSorted((a, b) => b.level - a.level), byQuests = PLAYERS.toSorted((a, b) => b.quests - a.quests);
	board(0, 'Quests', 'concluídas na temporada', people(byQuests, player => `${player.quests}`, YOU.place.quests));
	board(1, 'Níveis', SEASON, people(byLevel, player => `Nível ${player.level}`, YOU.place.level));
	board(2, 'Clãs', 'XP somado dos membros', (g, w) => CLANS.toSorted((a, b) => b.xp - a.xp).forEach((clan, i) => {
		const y = 45 + i * 27;
		right(g, `${i + 1}`, 20, y, MEDALS[i] ?? INK.soft);
		Art.write(g, clan.name, 27, y, INK.name);
		right(g, number(clan.xp), w - 9, y, INK.value);
		Art.write(g, `[${clan.tag}] ${clan.members} membros`, 27, y + 11, INK.soft);
		right(g, `${clan.heart}`, w - 9, y + 11, INK.soft);
		heart(g, w - 24, y + 11);
	}));

	/* ---- Pódio e visitantes ---- */

	const crowd = new View.Mesh();
	[[CENTER, 3], [CENTER - 4, 2], [CENTER + 4, 1]].forEach(([x, high], i) => {
		const player = byLevel[i], top = FLOOR + high + 1;
		View.addPlayer(crowd, player, x + .5, top, 46.5, 0);
		const plate = Art.canvas(48 * SHARP, 16 * SHARP), g = plate.getContext('2d');
		g.scale(SHARP, SHARP);
		g.fillStyle = '#2f2f33';
		g.fillRect(1, 2, 46, 13);
		Art.write(g, player.name, Math.round((48 - Art.widthOf(player.name)) / 2), 5, MEDALS[i]);
		View.addSign(plate, [x - 1, top, 48.02], [3, 0, 0], [0, -1, 0]);
	});

	function visitor(player, x, z, turn, head) {
		View.addPlayer(crowd, player, x, FLOOR, z, turn, { head });
		const width = Art.widthOf(player.name) + 5, tag = Art.canvas(width * SHARP, 12 * SHARP), g = tag.getContext('2d');
		g.scale(SHARP, SHARP);
		g.fillStyle = 'rgb(0 0 0 / .4)';
		g.fillRect(0, 0, width, 12);
		Art.write(g, player.name, 3, 2, '#ffffff', 1, false);
		View.addSign(tag, [x, FLOOR + 2.05, z], null, null, { tag: [width / 40, 12 / 40] });
	}
	visitor(PLAYERS[7], 67.5, 59.5, Math.PI - .3, .25);
	visitor(PLAYERS[4], 69.2, 60.4, Math.PI + .5, -.5);
	visitor(PLAYERS[8], 56.4, 72.5, .9, .3);
	View.add(crowd);

	const book = View.add(View.bookMesh()), bars = View.add(View.barsMesh());
	View.castShadows();

	/* ---- Jogador ---- */

	const me = { x: SPAWN.x, y: SPAWN.y, z: SPAWN.z, vy: 0, yaw: 0, pitch: .16, ground: true, hasBook: false, away: false };
	const orbit = { on: false, yaw: -.62, pitch: -.34, distance: 92 };
	const keys = new Set();
	const HALF = .3, TALL = 1.8, STEP = .6;

	function blocked(x, y, z) {
		for (let by = Math.floor(y) - 1; by <= Math.floor(y + TALL); by++) for (let bz = Math.floor(z - HALF); bz <= Math.floor(z + HALF); bz++) for (let bx = Math.floor(x - HALF); bx <= Math.floor(x + HALF); bx++) {
			for (const [x0, y0, z0, x1, y1, z1] of World.solids(bx, by, bz)) {
				if (x + HALF > bx + x0 && x - HALF < bx + x1 && y + TALL > by + y0 && y < by + y1 - 1e-4 && z + HALF > bz + z0 && z - HALF < bz + z1) return true;
			}
		}
		return !me.hasBook && x > GATE.x - HALF + .4 && x < GATE.x + 1 && z > GATE.z0 - 1 && z < GATE.z1 + 2 && y < FLOOR + GATE.height;
	}

	function move(dx, dz) {
		for (const [a, b] of [[dx, 0], [0, dz]]) {
			if (!blocked(me.x + a, me.y, me.z + b)) me.x += a, me.z += b;
			else if (me.ground && !blocked(me.x + a, me.y + STEP, me.z + b)) me.x += a, me.z += b, me.y += STEP;
		}
	}

	function walk(delta) {
		const forward = (keys.has('KeyW') || keys.has('ArrowUp')) - (keys.has('KeyS') || keys.has('ArrowDown')), side = (keys.has('KeyD') || keys.has('ArrowRight')) - (keys.has('KeyA') || keys.has('ArrowLeft'));
		const length = Math.hypot(forward, side) || 1, speed = (keys.has('ShiftLeft') ? 7.5 : 4.8) * delta / length;
		move((Math.sin(me.yaw) * forward + Math.cos(me.yaw) * side) * speed, (Math.sin(me.yaw) * side - Math.cos(me.yaw) * forward) * speed);
		if (keys.has('Space') && me.ground) me.vy = 8.4;
		me.vy -= 26 * delta;
		let fall = me.vy * delta;
		me.ground = false;
		if (blocked(me.x, me.y + fall, me.z)) {
			me.ground = me.vy < 0;
			while (Math.abs(fall) > .002) {
				fall /= 2;
				if (!blocked(me.x, me.y + fall, me.z)) me.y += fall;
			}
			me.vy = 0;
		} else {
			me.y += fall;
		}
		if (me.y < 24) arrive();
		if (me.x > GATE.x + 1.6 && Math.abs(me.z - 64.5) < 3) leave(true);
	}

	function arrive() {
		Object.assign(me, { x: SPAWN.x, y: SPAWN.y, z: SPAWN.z, vy: 0, yaw: 0, pitch: .16 });
	}

	/* ---- Livro, portão e comandos ---- */

	const nearBook = () => !me.hasBook && !orbit.on && !me.away && Math.hypot(me.x - BOOK.x, me.z - BOOK.z) < 3.6;
	let notice = '';

	function tell(text) {
		if (text === notice) return;
		notice = text;
		$('aviso').replaceChildren(...text ? [Art.line(text)] : []);
	}

	function say(text, color) {
		const line = Art.line(text, 2, color);
		$('conversa').append(line);
		while ($('conversa').children.length > 5) $('conversa').firstChild.remove();
		setTimeout(() => line.remove(), 9000);
	}

	function takeBook() {
		if (!nearBook()) return;
		me.hasBook = true;
		book.visible = false;
		say('Você pegou o livro. O portão para o mundo está aberto.', '#f6d264');
	}


	function leave(byGate = false) {
		if (me.away) return;
		if (!me.hasBook) return say('Pegue o livro antes de sair.', '#ff8f7a');
		me.away = true;
		keys.clear();
		document.exitPointerLock?.();
		$('fora').replaceChildren(Art.line(byGate ? 'Primeira vez: aqui você chegaria ao mundo.' : 'Você voltou para onde estava no mundo.', 3), Art.line('Digite /lobby para voltar.', 2, '#a9a9ad'));
		$('fora').classList.add('visivel');
		openChat();
	}

	function enter() {
		if (!me.away) return say('Você já está no lobby.', '#ff8f7a');
		me.away = false;
		arrive();
		$('fora').classList.remove('visivel');
	}

	function openChat(text = '') {
		keys.clear();
		document.exitPointerLock?.();
		$('comando').hidden = false;
		$('comando').value = text;
		$('comando').focus();
	}

	function closeChat() {
		$('comando').hidden = true;
		View.canvas.focus();
	}

	$('comando').addEventListener('keydown', event => {
		event.stopPropagation();
		if (event.key === 'Escape' && !me.away) closeChat();
		if (event.key !== 'Enter') return;
		const text = $('comando').value.trim();
		$('comando').value = '';
		if (text === '/sair') leave();
		else if (text === '/lobby') enter();
		else if (text.startsWith('/')) say('Comando desconhecido. Aqui funcionam /sair e /lobby.', '#ff8f7a');
		else if (text) say(`<Você> ${text}`);
		if (!me.away) closeChat();
	});

	/* ---- Controles ---- */

	const canvas = View.canvas;
	const turn = (dx, dy) => {
		const target = orbit.on ? orbit : me, speed = orbit.on ? .005 : .0024;
		target.yaw += dx * speed;
		target.pitch = Math.max(orbit.on ? -1.2 : -1.5, Math.min(orbit.on ? -.12 : 1.5, target.pitch - dy * speed));
	};
	addEventListener('keydown', event => {
		if (event.target === $('comando') || me.away || event.ctrlKey || event.metaKey) return;
		if (event.key === 't' || event.key === 'T' || event.key === '/') {
			event.preventDefault();
			return openChat(event.key === '/' ? '/' : '');
		}
		if (event.target instanceof HTMLButtonElement && (event.code === 'Space' || event.code === 'Enter')) return;
		if (event.code === 'KeyE') takeBook();
		if (/^(Arrow|Space)/.test(event.code)) event.preventDefault();
		keys.add(event.code);
	});
	addEventListener('keyup', event => keys.delete(event.code));
	addEventListener('blur', () => keys.clear());
	canvas.addEventListener('pointerdown', event => {
		canvas.focus();
		if (orbit.on) return canvas.setPointerCapture(event.pointerId);
		if (document.pointerLockElement === canvas) return;
		canvas.setPointerCapture(event.pointerId);
		canvas.requestPointerLock?.()?.catch?.(() => {});
	});
	canvas.addEventListener('pointermove', event => {
		if (document.pointerLockElement === canvas || event.buttons) turn(event.movementX, event.movementY);
	});
	canvas.addEventListener('wheel', event => {
		event.preventDefault();
		orbit.distance = Math.max(40, Math.min(150, orbit.distance + event.deltaY * .06));
	}, { passive: false });

	function overview(on) {
		orbit.on = on;
		$('mira').hidden = on;
		$('vista').textContent = on ? 'Andar' : 'Vista geral';
		if (on) document.exitPointerLock?.();
	}
	$('vista').addEventListener('click', () => (overview(!orbit.on), canvas.focus()));
	$('hora').addEventListener('click', () => {
		View.night = !View.night;
		$('hora').textContent = View.night ? 'Dia' : 'Noite';
		canvas.focus();
	});
	$('chegada').addEventListener('click', () => (overview(false), arrive(), canvas.focus()));

	/* ---- Quadros ---- */

	let last = performance.now();

	function advance(delta) {
		if (me.away) return tell('');
		if (!orbit.on) walk(delta);
		if (me.hasBook && bars.move[1] > -GATE.height - .2) {
			bars.move[1] = Math.max(-GATE.height - .2, bars.move[1] - delta * 2.6);
			View.castShadows();
		}
		tell(nearBook() ? 'E: pegar o livro' : '');
	}

	function look() {
		if (!orbit.on) return View.draw([me.x, me.y + 1.62, me.z], me.yaw, me.pitch);
		const flat = Math.cos(orbit.pitch) * orbit.distance;
		View.draw([CENTER - Math.sin(orbit.yaw) * flat, 58 - Math.sin(orbit.pitch) * orbit.distance, 64 + Math.cos(orbit.yaw) * flat], orbit.yaw, orbit.pitch, 60);
	}

	function frame(now) {
		advance(Math.min(.05, (now - last) / 1000));
		last = now;
		if (!me.away) look();
		requestAnimationFrame(frame);
	}
	requestAnimationFrame(frame);

	say('Clique para olhar em volta. WASD anda, Shift corre, T abre o chat.');
	globalThis.Lobby = { me, orbit, advance, overview };
})();
