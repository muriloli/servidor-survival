(function () {
	const D = globalThis.Dungeon;
	const $ = (id) => document.getElementById(id);
	const STEP = 1 / 20;

	class App {
		constructor() {
			this.renderer = new D.Renderer($('tela'));
			this.scene = new D.Scene(this.renderer);
			this.options = { type: 'cripta', rarity: 'rara', level: 30, players: 1, week: 1, seed: this.newSeed(), god: false, ...this.readAddress() };
			this.planView = new D.PlanView(this);
			this.playView = new D.PlayView(this);
			addEventListener('resize', () => this.draw());
			addEventListener('hashchange', () => {
				const next = this.readAddress();
				if (['type', 'rarity', 'seed', 'level'].some((k) => next[k] !== undefined && next[k] !== this.options[k])) this.generate(next);
			});
		}

		newSeed() {
			return Math.floor(Math.random() * 1e6).toString(36).toUpperCase().padStart(4, '0');
		}

		/** A semente fica no endereço: copiar o link leva à mesma masmorra. */
		readAddress() {
			const query = new URLSearchParams(location.hash.slice(1));
			const found = {};
			if (D.Types.some((t) => t.id === query.get('tipo'))) found.type = query.get('tipo');
			if (D.Rarities.some((r) => r.id === query.get('raridade'))) found.rarity = query.get('raridade');
			if (found.rarity && !found.type) found.type = this.anyOf(found.rarity);
			if (query.get('semente')) found.seed = query.get('semente');
			if (query.get('nivel')) found.level = D.clamp(+query.get('nivel') || 1, 1, D.maxLevel);
			else if (found.rarity) found.level = null;
			return found;
		}

		/** Um tipo qualquer que exista naquela raridade. */
		anyOf(rarity) {
			const list = D.Types.filter((t) => D.raritiesOf(t).some((r) => r.id === rarity));
			return list[Math.floor(Math.random() * list.length)].id;
		}

		levelFor(rarity) {
			const { levels } = D.Rarities.find((r) => r.id === rarity);
			return Math.round((levels[0] + levels[1]) / 2);
		}

		async generate(changes = {}) {
			Object.assign(this.options, changes);
			const { options } = this;
			const allowed = D.raritiesOf(D.typeById(options.type));
			if (!allowed.some((r) => r.id === options.rarity)) options.rarity = allowed.at(-1).id, options.level = null;
			options.level ??= this.levelFor(options.rarity);
			const turn = this.turn = (this.turn ?? 0) + 1;
			$('gerando').hidden = false;
			await new Promise((done) => setTimeout(done, 30));
			if (turn !== this.turn) return;
			const dungeon = D.generate(options);
			if (dungeon.failed) return this.generate({ seed: this.newSeed() });
			await this.stage(dungeon);
			if (turn !== this.turn) return;
			this.dungeon = dungeon;
			$('gerando').hidden = true;
			history.replaceState(null, '', `#tipo=${options.type}&raridade=${options.rarity}&nivel=${options.level}&semente=${encodeURIComponent(options.seed)}`);
			this.planView.show(dungeon);
			this.draw();
		}

		/** Leva o mundo para a placa de vídeo, com a criatura do portal se houver uma. */
		async stage(dungeon) {
			const { giant } = dungeon.world;
			if (giant) this.giants ??= {}, dungeon.giant = this.giants[giant.portal] ??= D.buildGiant(giant.portal);
			// Enquanto troca, o que está na placa de vídeo não é da masmorra na tela.
			this.staging = (this.staging ?? 0) + 1;
			await this.renderer.setWorld(dungeon.world, dungeon.giant?.parts);
			this.staging--;
		}

		/** Nível, jogadores e semana mudam só os números, não a planta. */
		setNumber(name, value) {
			this.options[name] = this.dungeon[name] = value;
			history.replaceState(null, '', location.hash.replace(/nivel=\d+/, `nivel=${this.options.level}`));
		}

		draw() {
			if (this.game || this.waiting || !this.dungeon) return;
			this.waiting = true;
			requestAnimationFrame(() => {
				this.waiting = false;
				if (this.game || this.staging) return;
				const { renderer, scene, dungeon } = this;
				const { giant } = dungeon.world;
				const { parts, rifts } = D.landscape(renderer, dungeon, { ...giant, awake: 1, fly: giant?.portal === 'dragao' }, 0, 0, { x: giant?.x ?? 0, y: 0, z: 1e4 });
				renderer.draw({ mode: 'orbit', parts, rifts, cut: this.planView.cut, fill: (solid, glow) => scene.fillPlan(solid, glow, dungeon.world, dungeon.plan) });
				this.planView.placeMarks();
			});
		}

		// Partida

		async play(watch, carry = {}) {
			if (this.starting) return;
			this.starting = true;
			D.Sound.start();
			this.playView.close();
			if (this.worn) await this.generateQuiet(this.dungeon.seed);
			this.run = (this.run ?? 0) + 1;
			const game = new D.Game(this.dungeon, { run: this.run, ...carry });
			game.god = this.options.god;
			this.game = game;
			this.worn = true;
			for (const el of ['lista', 'planta']) $(el).hidden = true;
			$('jogo').hidden = false;
			this.playView.start(game, watch);
			D.remember(game);
			this.spare = 0;
			this.last = performance.now();
			this.starting = false;
			if (!this.looping) this.looping = true, requestAnimationFrame(() => this.frame());
		}

		async generateQuiet(seed, level = this.options.level) {
			this.dungeon = D.generate({ ...this.options, seed, level });
			await this.stage(this.dungeon);
		}

		/** Andar extra: mesma masmorra, outra planta, cinco níveis acima, e o prêmio em jogo. */
		async descend() {
			const old = this.game;
			const watch = !!this.playView.bot;
			this.playView.game = null;
			this.game = null;
			$('gerando').hidden = false;
			await new Promise((done) => setTimeout(done, 30));
			const floor = old.floor + 1;
			await this.generateQuiet(`${this.options.seed}/andar${floor}`, Math.min(D.maxLevel, old.dungeon.level + 5));
			$('gerando').hidden = true;
			this.worn = false;
			await this.play(watch, { floor, coins: old.coins, loot: old.loot, pity: old.pity, bonus: old.bonus, blessings: old.blessings, gear: old.dungeon.level, hp: old.player.hp });
		}

		async leave() {
			this.playView.stop();
			this.game = null;
			this.worn = false;
			for (const el of ['lista', 'planta']) $(el).hidden = false;
			$('jogo').hidden = true;
			await this.generate();
		}

		frame() {
			if (!this.game) {
				this.looping = false;
				return;
			}
			requestAnimationFrame(() => this.frame());
			const now = performance.now();
			const dt = Math.min(0.1, (now - this.last) / 1000);
			this.last = now;
			this.advance(dt);
		}

		advance(dt) {
			const { game, playView, renderer, scene } = this;
			if (!playView.window && !game.choice && !game.over) {
				this.spare += dt;
				while (this.spare >= STEP) {
					this.spare -= STEP;
					D.remember(game);
					game.step(playView.input());
					playView.events();
					if (game.choice || game.over) break;
				}
			}
			playView.hud(dt);
			if (!this.game || this.staging) return;
			const t = D.clamp(this.spare / STEP, 0, 1);
			const [x, y, z, yaw] = D.placeOf(game.player, t);
			// A câmera segue o mouse na hora; só a posição espera o passo da simulação.
			const smooth = playView.bot ? yaw : playView.yaw;
			this.lift = (this.lift ?? y) + (y - (this.lift ?? y)) * Math.min(1, dt * 18);
			if (Math.abs(this.lift - y) > 1.2) this.lift = y;
			const view = { x, y: this.lift, z, yaw: smooth, pitch: playView.pitch, sneaking: game.player.sneaking };
			renderer.draw({
				mode: 'first', player: view, dt, ...D.landscape(renderer, this.dungeon, game.giant, t, (game.tick + t) / 20, view), dim: game.has('penumbra'), zones: scene.zones(game),
				fill: (solid, glow) => scene.fill(solid, glow, game, t),
				hand: (out) => scene.hand(out, game, t, playView.swing),
			});
		}
	}

	globalThis.app = new App();
	globalThis.app.generate();
})();
