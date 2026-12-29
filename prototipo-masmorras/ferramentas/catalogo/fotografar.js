/** Tira duas fotos de cada masmorra, a planta e a arena final já com a horda ou o chefe, e manda para gerar.cjs. */
(function () {
	const D = globalThis.Dungeon;
	const { app } = globalThis;
	const pause = (ms) => new Promise((done) => setTimeout(done, ms));
	const small = document.createElement('canvas');
	small.width = 800, small.height = 500;

	/** Precisa ser chamada logo depois de desenhar, antes de o navegador limpar a tela. */
	async function save(name) {
		const { canvas } = app.renderer;
		const wide = Math.min(canvas.width, canvas.height * 1.6), tall = wide / 1.6;
		small.getContext('2d').drawImage(canvas, (canvas.width - wide) / 2, (canvas.height - tall) / 2, wide, tall, 0, 0, 800, 500);
		const blob = await new Promise((done) => small.toBlob(done, 'image/webp', 0.82));
		await fetch(`/${name}`, { method: 'POST', body: blob });
	}

	function plan() {
		const { renderer, scene, dungeon, planView } = app;
		planView.frame(dungeon.plan);
		const { giant } = dungeon.world;
		const { parts, rifts } = D.landscape(renderer, dungeon, { ...giant, awake: 1, fly: giant?.portal === 'dragao' }, 0, 0, { x: giant?.x ?? 0, y: 0, z: 1e4 });
		// A água do fundo do mar esconderia a planta inteira.
		const cut = dungeon.type.id === 'fundo' ? Math.max(...dungeon.plan.rooms.map((r) => r.y)) + 24 : undefined;
		renderer.draw({ mode: 'orbit', parts, rifts, cut, fill: (solid, glow) => scene.fillPlan(solid, glow, dungeon.world, dungeon.plan) });
	}

	/** O lado da arena com a vista mais livre até o meio, um pouco acima do chão. */
	function viewpoint(g, room, back, up) {
		let best = null;
		for (let k = 0; k < 16; k++) {
			const angle = k / 16 * Math.PI * 2 + 0.2;
			let reach = 0;
			for (; reach < back; reach += 0.5) {
				const at = [room.x + 0.5 - Math.sin(angle) * reach, room.y + up + 1.6, room.z + 0.5 - Math.cos(angle) * reach].map(Math.floor);
				if (D.Blocks.solid(g.world.get(...at)) || !D.insideRoom(room, at[0] - room.x, at[2] - room.z)) break;
			}
			const clear = g.sees(room.x + 0.5 - Math.sin(angle) * (reach - 1), room.y + up + 1.6, room.z + 0.5 - Math.cos(angle) * (reach - 1), room.x + 0.5, room.y + 1.5, room.z + 0.5);
			const score = reach + (clear ? 20 : 0);
			if (!best || score > best.score) best = { score, angle, reach: reach - 1 };
		}
		const { angle, reach } = best;
		return { x: room.x + 0.5 - Math.sin(angle) * reach, y: room.y + up, z: room.z + 0.5 - Math.cos(angle) * reach, yaw: angle };
	}

	/** Espera o Olho abrir e fotografa do lado oposto, com o chefe entre os dois. */
	function lookUp(g, room, view) {
		const { boss } = room, p = g.player;
		while (g.giant.clock !== 330) {
			boss.speed = 0, boss.wait = 99;
			D.remember(g);
			g.step({ forward: 0, strafe: 0, yaw: view.yaw, pitch: 0 });
		}
		const toward = Math.atan2(g.giant.x - room.x, g.giant.z - room.z);
		boss.x = room.x + 0.5, boss.z = room.z + 0.5, boss.y = room.y, boss.yaw = toward + Math.PI, boss.was = null;
		Object.assign(view, { x: boss.x - Math.sin(toward) * 13, y: room.y + 0.2, z: boss.z - Math.cos(toward) * 13, yaw: toward, pitch: 0.42 });
		Object.assign(p, { x: view.x, y: view.y, z: view.z, was: null });
		g.hazards.length = 0;
		D.remember(g);
	}

	/** Mostra o piso solto com um trecho já caído na frente de quem olha. */
	function breakFloor(g, room, view) {
		const { world } = g, back = view.yaw + Math.PI;
		view.y += 1.6, view.pitch = -0.36;
		world.eachColumn(room, 0, (dx, dz) => {
			const x = room.x + dx, y = room.y - 1, z = room.z + dz, angle = Math.atan2(dx, dz) - back;
			if (world.areaAt(x, y, z) !== D.VOID_AREA + 1 || Math.cos(angle - 0.5) < 0.72) return;
			world.block[world.at(x, y, z)] = D.Blocks.AIR;
			app.renderer.rebuildAt(x, z);
		});
	}

	function arena() {
		const { renderer, scene, dungeon } = app;
		const { boss } = dungeon.type;
		const g = new D.Game(dungeon, {});
		g.god = true;
		const room = g.rooms[g.plan.boss], p = g.player, big = !!boss;
		const view = { ...viewpoint(g, room, boss?.mob === 'fire_dragon' ? 16 : 12, big ? 3 : 2.2), pitch: big ? 0.02 : -0.16 };
		const stand = () => { p.x = view.x, p.z = view.z, p.y = room.y, p.vx = p.vz = 0, p.was = null; };
		const idle = { forward: 0, strafe: 0, yaw: view.yaw, pitch: view.pitch };
		stand();
		g.room = room;
		D.startRoom(g, room);
		if (!big) {
			room.queue = D.composeWave(g, room, D.roomBudget(g, room) / 3, D.Formations.find((f) => f.id === 'comitiva'), 3);
			room.wave = dungeon.rarity.waves + 1;
		}
		for (let k = 0; k < 75; k++) {
			stand();
			for (const m of g.mobs) m.speed = 0, m.wait = 99, m.shield = 0, m.yaw = Math.atan2(p.x - m.x, p.z - m.z);
			D.remember(g);
			g.step(idle);
		}
		D.remember(g);
		const focus = room.boss ?? { x: room.x + 0.5, z: room.z + 0.5 };
		view.yaw = Math.atan2(focus.x - view.x, focus.z - view.z);
		if (g.giant?.hunt) lookUp(g, room, view);
		// A foto pega a nevasca já no meio da sala.
		if (room.storm) g.front = D.lerp(...room.storm, 0.55);
		if (room.pit) breakFloor(g, room, view);
		if (g.giant && !g.giant.fly) g.giant.awake = 1;
		renderer.look.ambient += 0.1;
		renderer.draw({ mode: 'first', player: view, dt: 0, ...D.landscape(renderer, dungeon, g.giant, 1, g.tick / 20, view), zones: scene.zones(g), fill: (solid, glow) => scene.fill(solid, glow, g, 1) });
		return g.mobs.filter((m) => !m.dead).length;
	}

	globalThis.photograph = async function (only) {
		const report = globalThis.report = {};
		document.head.insertAdjacentHTML('beforeend', '<style>#lista { display: none; } #planta { left: 0 !important; visibility: hidden; }</style>');
		app.draw = () => {};
		for (const type of only ? only.map(D.typeById) : D.Types) {
			const rarity = type.rarity ?? 'rara';
			await app.generate({ type: type.id, rarity, level: null, seed: 'catalogo' });
			await pause(30);
			plan();
			await save(`${type.id}-planta`);
			report[type.id] = arena();
			await save(`${type.id}-final`);
		}
		report.done = true;
	};
})();
