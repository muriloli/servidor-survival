(function () {
	const D = globalThis.Dungeon;
	const $ = (id) => document.getElementById(id);

	const GROUPS = [
		['Épica', ['arrancada', 'mata', 'serra']],
		['Lendária', ['vale', 'cidade']],
		['Mítica', ['corpo', 'fundo']],
		['Campos e florestas', ['cripta', 'carvalho', 'sebes', 'colmeia', 'mansao', 'palido', 'cerejeiras', 'alfa', 'micelio']],
		['Neve e montanhas', ['cacada', 'gelo', 'mosteiro', 'navio', 'saqueadores']],
		['Selva, deserto e savana', ['chuva', 'dojo', 'piramide', 'mina', 'agulhas', 'coliseu', 'tita']],
		['Água e pântano', ['palafitas', 'mangue', 'monumento', 'nautilo', 'comportas', 'farol']],
		['Subterrâneo', ['enterrado', 'garganta', 'enxofre', 'silencio']],
		['Nether', ['brasa', 'bastiao', 'avesso', 'almas', 'basalto']],
		['End', ['obeliscos', 'partida', 'vazio']],
		['Qualquer lugar', ['relojoaria']],
	];
	const BIOMES = {
		plains: 'planície', sunflower_plains: 'planície de girassóis', forest: 'floresta', flower_forest: 'floresta florida', birch_forest: 'bidoal', old_growth_birch_forest: 'bidoal antigo', meadow: 'prado', dark_forest: 'floresta escura', pale_garden: 'jardim pálido', cherry_grove: 'bosque de cerejeiras', taiga: 'taiga', old_growth_pine_taiga: 'taiga de pinheiros antigos', old_growth_spruce_taiga: 'taiga de abetos antigos',
		snowy_taiga: 'taiga nevada', grove: 'bosque nevado', snowy_plains: 'planície nevada', ice_spikes: 'picos de gelo', jagged_peaks: 'picos escarpados', frozen_peaks: 'picos congelados', snowy_slopes: 'encostas nevadas', stony_peaks: 'picos rochosos', frozen_ocean: 'oceano congelado', deep_frozen_ocean: 'oceano congelado profundo', frozen_river: 'rio congelado', snowy_beach: 'praia nevada', jungle: 'selva', sparse_jungle: 'selva esparsa', bamboo_jungle: 'selva de bambu',
		desert: 'deserto', badlands: 'terras áridas', wooded_badlands: 'terras áridas arborizadas', eroded_badlands: 'terras áridas erodidas', savanna: 'savana', savanna_plateau: 'planalto da savana', windswept_savanna: 'savana ventosa', swamp: 'pântano', mangrove_swamp: 'manguezal', windswept_hills: 'colinas ventosas', windswept_gravelly_hills: 'colinas de cascalho', windswept_forest: 'floresta ventosa', mushroom_fields: 'campos de cogumelos',
		ocean: 'oceano', deep_ocean: 'oceano profundo', cold_ocean: 'oceano frio', deep_cold_ocean: 'oceano frio profundo', warm_ocean: 'oceano quente', lukewarm_ocean: 'oceano morno', deep_lukewarm_ocean: 'oceano morno profundo', river: 'rio', beach: 'praia', stony_shore: 'costa rochosa', lush_caves: 'cavernas exuberantes', dripstone_caves: 'cavernas de espeleotemas', sulfur_caves: 'cavernas de enxofre', deep_dark: 'escuridão profunda',
		nether_wastes: 'vastidão do Nether', crimson_forest: 'floresta carmesim', warped_forest: 'floresta distorcida', soul_sand_valley: 'vale das almas', basalt_deltas: 'deltas de basalto', the_end: 'ilha do End', end_highlands: 'terras altas do End', end_midlands: 'terras médias do End', end_barrens: 'terras estéreis do End', small_end_islands: 'pequenas ilhas do End',
	};
	const KIND_ICONS = { campo: 'map', entrada: 'compass_00', chefe: 'skeleton_skull', final: 'nether_star', minichefe: 'iron_sword', elite: 'iron_sword', horda: 'iron_sword', sobreviver: 'clock_00', totens: 'trial_spawner', defesa: 'beacon', fenda: 'ender_pearl', ritual: 'bone', almas: 'ghast_tear', armadilhas: 'magma_block', sequencia: 'gold_block', tochas: 'fire_charge', blocos: 'chiseled_stone_bricks', tesouro: 'chest', segredo: 'chest', fonte: 'water_cauldron', mercador: 'emerald', altar: 'enchanting_table', selo: 'respawn_anchor' };
	const REWARDS = { blessing: 'bênção', coins: 'moedas', loot: 'baú', potion: 'poção', key: 'chave', bossKey: 'chave final', seal: 'selo' };
	const FORMS = { vastidao: 'terra aberta com construções', catacumba: 'catacumba em grade', tronco: 'tronco oco que sobe em espiral', labirinto: 'labirinto', colmeia: 'favos encaixados', mansao: 'casa de cômodos', jardim: 'jardim aberto', terracos: 'terraços', caverna: 'caverna irregular', serpente: 'trilha sinuosa', floco: 'floco de seis pontas', torre: 'torre de andares', navio: 'conveses de um navio', piramide: 'pirâmide em camadas', mina: 'galerias de mina', ravina: 'desfiladeiro', coliseu: 'arena com anel externo', ossada: 'esqueleto gigante', arquipelago: 'ilhas ligadas por pontes', raizes: 'raízes que se dividem', fortaleza: 'muralha com pátio', colonia: 'colônia de cúpulas', cubo: 'cubo de salas', espiral: 'espiral', canais: 'canais paralelos', poco: 'poço vertical', simetrica: 'cidade simétrica', pontes: 'plataformas e pontes', espelho: 'dois lados espelhados', vulcao: 'anéis de um vulcão', obeliscos: 'obeliscos em círculo', torres: 'torres separadas', relogio: 'engrenagens de um relógio' };
	D.BiomeNames = BIOMES;
	D.MenuGroups = GROUPS;
	D.KindIcons = KIND_ICONS;

	const escape = (text) => String(text).replace(/[&<>"]/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' })[c]);
	const list = (names) => (names.length < 2 ? names.join('') : `${names.slice(0, -1).join(', ')} e ${names.at(-1)}`);
	const capital = (text) => text[0].toUpperCase() + text.slice(1);
	D.text = { escape, list, capital };

	/** Tela de escolha: lista de tipos, planta em 3D, ficha e ajustes. */
	D.PlanView = class {
		constructor(app) {
			this.app = app;
			this.showRooms = true;
			this.buildList();
			this.bindCamera();
			$('ficha').onclick = () => this.togglePanel('ficha');
			$('ajustes').onclick = () => this.togglePanel('ajustes');
			$('salas').onclick = () => {
				this.showRooms = !this.showRooms;
				$('salas').setAttribute('aria-pressed', this.showRooms);
				app.draw();
			};
			$('portal').onclick = () => { location.href = `portais.html#${D.typeById(app.options.type).portal ?? app.options.rarity}`; };
			$('outra').onclick = () => app.generate({ seed: app.newSeed() });
			$('jogar').onclick = () => app.play(false);
			$('assistir').onclick = () => app.play(true);
			$('corte').querySelector('input').oninput = () => app.draw();
		}

		buildList() {
			$('lista').innerHTML = GROUPS.map(([name, ids]) => `<h2>${name}</h2>${ids.map((id) => `<button data-id="${id}">${D.typeById(id).name}</button>`).join('')}`).join('');
			$('lista').onclick = (e) => e.target.dataset.id && this.app.generate({ type: e.target.dataset.id });
		}

		bindCamera() {
			const canvas = $('tela');
			const { camera } = this.app.renderer;
			let held = null;
			canvas.addEventListener('pointerdown', (e) => {
				if (this.app.game) return;
				held = { x: e.clientX, y: e.clientY, pan: e.button !== 0 || e.shiftKey };
				canvas.setPointerCapture(e.pointerId);
			});
			canvas.addEventListener('pointermove', (e) => {
				if (!held || this.app.game) return;
				const dx = e.clientX - held.x, dy = e.clientY - held.y;
				held.x = e.clientX, held.y = e.clientY;
				if (held.pan) {
					const k = camera.distance * 0.0012;
					const { s, f } = this.app.renderer.basis;
					const flat = Math.hypot(f[0], f[2]) || 1;
					camera.target[0] += -s[0] * dx * k + f[0] / flat * dy * k;
					camera.target[2] += -s[2] * dx * k + f[2] / flat * dy * k;
				} else {
					camera.yaw -= dx * 0.006;
					camera.pitch = D.clamp(camera.pitch - dy * 0.006, -1.55, -0.12);
				}
				this.app.draw();
			});
			canvas.addEventListener('pointerup', () => { held = null; });
			canvas.addEventListener('contextmenu', (e) => e.preventDefault());
			canvas.addEventListener('wheel', (e) => {
				if (this.app.game) return;
				camera.distance = D.clamp(camera.distance * Math.exp(e.deltaY * 0.001), 12, 420);
				this.app.draw();
			}, { passive: true });
		}

		show(dungeon) {
			const { type, rarity, plan } = dungeon;
			$('nome').innerHTML = `${escape(type.name)} <span style="color:${rarity.color}">${rarity.name}</span>`;
			$('frase').textContent = type.pitch;
			for (const button of $('lista').querySelectorAll('button')) {
				const current = button.dataset.id === type.id;
				button.setAttribute('aria-current', current);
				if (current) button.scrollIntoView({ block: 'nearest' });
			}
			this.frame(plan);
			const tops = [...new Set(plan.rooms.map((r) => r.y + (r.h ?? 6)))].sort((a, b) => a - b);
			const levels = tops.filter((y, i) => i === 0 || y - tops[i - 1] >= 3);
			this.levels = levels;
			const range = $('corte').querySelector('input');
			range.max = levels.length - 1;
			range.value = levels.length - 1;
			$('corte').hidden = levels.length < 2;
			this.marks(plan);
			if (this.panel) this.fillPanel();
		}

		/** Gira a planta para o lado mais comprido ficar deitado e aproxima até encher o espaço livre. */
		frame(plan) {
			const { renderer } = this.app;
			const { camera } = renderer;
			const points = plan.rooms.flatMap((r) => [[-1, -1], [1, -1], [-1, 1], [1, 1]].flatMap(([a, b]) => [[r.x + r.rx * a, r.y, r.z + r.rz * b], [r.x + r.rx * a, r.y + (r.h ?? 5), r.z + r.rz * b]]));
			const center = [0, 1, 2].map((i) => points.reduce((sum, p) => sum + p[i], 0) / points.length);
			let xx = 0, zz = 0, xz = 0;
			for (const [x, , z] of points) xx += (x - center[0]) ** 2, zz += (z - center[2]) ** 2, xz += (x - center[0]) * (z - center[2]);
			const heights = points.map((p) => p[1]);
			const tall = Math.max(...heights) - Math.min(...heights);
			const long = Math.sqrt((xx + zz) / points.length) * 3;
			camera.yaw = Math.PI + 0.5 * Math.atan2(2 * xz, xx - zz) * -1 + 0.22;
			camera.pitch = tall > long * 0.6 ? -0.5 : -0.98;
			camera.target = center;
			camera.distance = plan.wild ? 480 : 90;
			const canvas = $('tela');
			const area = { x0: $('planta').getBoundingClientRect().left + 40, x1: canvas.clientWidth - (this.panel ? 430 : 70), y0: 112, y1: canvas.clientHeight - 84 };
			renderer.resize();
			for (let k = 0; k < 20; k++) {
				renderer.setCamera('orbit');
				const shown = points.map((p) => renderer.project(...p)).filter(Boolean);
				const x = shown.map((p) => p[0]), y = shown.map((p) => p[1]);
				const box = [Math.min(...x), Math.max(...x), Math.min(...y), Math.max(...y)];
				const unit = 2 * Math.tan(0.35) * camera.distance / canvas.clientHeight;
				const dx = ((box[0] + box[1]) / 2 - (area.x0 + area.x1) / 2) * unit, dy = ((box[2] + box[3]) / 2 - (area.y0 + area.y1) / 2) * unit;
				const { s, u } = renderer.basis;
				camera.target = camera.target.map((t, i) => t + s[i] * dx - u[i] * dy);
				camera.distance *= D.clamp(Math.max((box[1] - box[0]) / (area.x1 - area.x0), (box[3] - box[2]) / (area.y1 - area.y0)), 0.4, 2.5);
			}
		}

		marks(plan) {
			$('marcas').innerHTML = plan.rooms.map((room, i) => {
				const kind = D.RoomKinds[room.kind];
				const lines = [room.kind === 'chefe' ? this.app.dungeon.type.boss.name : kind.goal, room.reward && `Prêmio: ${room.holds?.key ? room.holds.key.name.toLowerCase() : REWARDS[room.reward]}`].filter(Boolean);
				return `<button data-room="${i}" aria-label="${kind.name}"><img src="${D.iconURL(KIND_ICONS[room.kind])}" alt=""><span><b>${kind.name}</b>${lines.map(escape).join('<br>')}</span></button>`;
			}).join('');
			$('marcas').onclick = (e) => {
				const button = e.target.closest('button');
				if (!button) return;
				const room = plan.rooms[button.dataset.room];
				const { camera } = this.app.renderer;
				camera.target = [room.x, room.y + 1, room.z];
				camera.distance = Math.max(room.rx, room.rz) * 3.4 + 8;
				this.app.draw();
			};
		}

		get cut() {
			const range = $('corte').querySelector('input');
			return +range.value >= this.levels.length - 1 ? 1e6 : this.levels[range.value] + 0.5;
		}

		placeMarks() {
			const { plan } = this.app.dungeon;
			if ($('marcas').childElementCount !== plan.rooms.length) return;
			const left = $('marcas').getBoundingClientRect().left;
			const box = $('marcas').getBoundingClientRect();
			for (const button of $('marcas').children) {
				const room = plan.rooms[button.dataset.room];
				const p = this.showRooms && room.y < this.cut ? this.app.renderer.project(room.x + 0.5, room.y + 1.5, room.z + 0.5) : null;
				const inside = p && p[0] > left + 10 && p[0] < box.right - 10 && p[1] > 90 && p[1] < box.bottom - 80;
				button.hidden = !inside;
				if (!inside) continue;
				button.style.transform = `translate(${Math.round(p[0] - left - 15)}px, ${Math.round(p[1] - 15)}px)`;
				button.classList.toggle('lado', p[0] > box.right - 280);
			}
		}

		togglePanel(name) {
			this.panel = this.panel === name ? null : name;
			for (const id of ['ficha', 'ajustes']) $(id).setAttribute('aria-pressed', this.panel === id);
			$('painel').hidden = !this.panel;
			$('planta').classList.toggle('aberto', !!this.panel);
			if (this.panel) this.fillPanel();
			this.frame(this.app.dungeon.plan);
			this.app.draw();
		}

		fillPanel() {
			if (this.panel === 'ajustes') return this.fillSettings();
			const { type, rarity, affixes, plan } = this.app.dungeon;
			const mobs = [...new Set(Object.values(type.mobs).flat())].map((id) => D.Mobs[id].name.toLowerCase());
			const { portal } = type;
			const where = portal ? `Só atrás do portal ${D.PortalNames[portal]}` : type.biomes.length ? capital(list(type.biomes.map((b) => BIOMES[b] ?? b))) : 'Qualquer dimensão';
			$('painel').innerHTML = `
				<h2>${escape(type.mechanic.name)}</h2><p>${escape(type.mechanic.danger)} ${escape(type.mechanic.trick)}</p>
				${type.boss ? `<h2>${escape(type.boss.name)}</h2><p>${escape(type.boss.text)}${D.Mobs[type.boss.mob].own ? '' : ' <i>Provisório: por enquanto é um mob do jogo aumentado.</i>'}</p>` : `<h2>Horda final</h2><p>Sem chefe. A última sala tem ${rarity.waves + 1} ondas, e a última vem com um elite no comando.</p>`}
				${affixes.length ? `<h2>Regras sorteadas</h2>${affixes.map((a) => `<p><b>${a.name}.</b> ${escape(a.text)}</p>`).join('')}` : ''}
				<h2>Onde aparece</h2><p>${escape(where)}. A partir da semana ${type.week}.</p>
				<h2>Forma</h2><p>${capital(FORMS[type.form] ?? type.form)}, com ${type.land ? `${type.land.areas} áreas, ${plan.rooms.filter((r) => r.style).length} construções e a arena` : `${plan.rooms.length} salas`}.</p>
				<h2>Mobs</h2><p>${capital(list(mobs))}.</p>
				<h2>Inspiração da mecânica</h2><p>${escape(type.mechanic.from)}</p>`;
		}

		fillSettings() {
			const { options } = this.app;
			const range = (name, label, min, max) => `<label class="campo"><span>${label}</span><span class="faixa"><input type="range" name="${name}" min="${min}" max="${max}" value="${options[name]}"><output>${options[name]}</output></span></label>`;
			$('painel').innerHTML = `
				<div class="campo"><span>Raridade</span><div class="opcoes">${D.raritiesOf(D.typeById(options.type)).map((r) => `<button data-rarity="${r.id}" aria-pressed="${r.id === options.rarity}">${r.name}</button>`).join('')}</div></div>
				${range('level', 'Nível', 1, D.maxLevel)}${range('players', 'Jogadores', 1, 6)}${range('week', 'Semana', 1, 6)}
				<label class="campo"><span>Semente</span><input type="text" name="seed" value="${escape(options.seed)}" spellcheck="false"></label>
				<label class="campo"><span>Invencível</span><input type="checkbox" name="god" ${options.god ? 'checked' : ''}></label>`;
			$('painel').onclick = (e) => {
				const { rarity } = e.target.dataset;
				if (rarity) this.app.generate({ rarity, level: null });
			};
			$('painel').oninput = (e) => {
				if (e.target.type === 'range') e.target.nextElementSibling.value = e.target.value;
			};
			$('painel').onchange = (e) => {
				const { name, type, value, checked } = e.target;
				if (type === 'checkbox') options[name] = checked;
				else if (name === 'seed') this.app.generate({ seed: value.trim() || this.app.newSeed() });
				else this.app.setNumber(name, +value);
			};
		}
	};
})();
