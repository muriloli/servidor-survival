/**
 * Gera masmorras.html: todas as masmorras e o desafio final de cada uma, em um arquivo só.
 *
 * node ferramentas/catalogo/gerar.cjs fotos   liga um servidor; abrir o endereço no navegador tira as fotos
 * node ferramentas/catalogo/gerar.cjs         monta a página com as fotos guardadas em local/catalogo
 */
const fs = require('node:fs');
const http = require('node:http');
const path = require('node:path');

const base = path.join(__dirname, '..', '..');
const photos = path.join(base, 'local', 'catalogo');
const D = require(path.join(base, 'testes', 'carregar.cjs'));
require(path.join(base, 'js', 'plan-view.js'));

if (process.argv[2] === 'fotos') {
	fs.mkdirSync(photos, { recursive: true });
	const TYPES = { '.html': 'text/html; charset=utf-8', '.js': 'text/javascript; charset=utf-8', '.css': 'text/css; charset=utf-8' };
	http.createServer((req, res) => {
		const name = decodeURIComponent(new URL(req.url, 'http://local').pathname.slice(1));
		if (req.method === 'POST') {
			if (!/^[a-z]+-(planta|final)$/.test(name)) return void res.writeHead(400).end();
			const parts = [];
			req.on('data', (part) => parts.push(part)).on('end', () => {
				fs.writeFileSync(path.join(photos, `${name}.webp`), Buffer.concat(parts));
				res.end();
			});
			return;
		}
		if (name === '') {
			const page = fs.readFileSync(path.join(base, 'index.html'), 'utf8');
			return void res.writeHead(200, { 'content-type': TYPES['.html'] }).end(page.replace('</body>', '<script src="ferramentas/catalogo/fotografar.js"></script>\n</body>'));
		}
		const file = path.join(base, name);
		if (!file.startsWith(base + path.sep) || !fs.existsSync(file)) return void res.writeHead(404).end();
		res.writeHead(200, { 'content-type': TYPES[path.extname(file)] ?? 'application/octet-stream', 'cache-control': 'no-store' }).end(fs.readFileSync(file));
	}).listen(18462, '127.0.0.1', () => console.log('http://127.0.0.1:18462/'));
} else build();

function build() {
	const FINALS = JSON.parse(fs.readFileSync(path.join(__dirname, 'finais.json'), 'utf8'));
	const ATTACKS = {
		charge: 'investida', leap: 'salto', shock: 'onda no chão', rain: 'chuva de pedras em brasa', blink: 'ataque pelas suas costas', pull: 'puxão para perto dele', clones: 'cópias dele mesmo', summon: 'reforço de mobs', puddles: 'poças que deixam lento', wall: 'paredes com uma brecha', beam: 'raio que gira',
		frost: 'sopro de gelo', cleave: 'machadada em linha', whirl: 'giro que persegue', firestream: 'jato de fogo', flyby: 'voo que queima uma faixa', wingblast: 'golpe de asas que empurra',
	};
	const { escape, list, capital } = D.text;
	const image = (name) => `data:image/webp;base64,${fs.readFileSync(path.join(photos, `${name}.webp`)).toString('base64')}`;
	const names = (ids) => list([...new Set(ids)].map((id) => D.Mobs[id].name.toLowerCase()));

	const bossFacts = (type) => {
		const { phases } = D.Rarities.find((r) => r.id === type.rarity);
		const { attacks } = type.boss;
		const rows = Array.from({ length: phases }, (_, k) => (k ? attacks.slice(k + 2, k + 3) : attacks.slice(0, 3)).map((a) => ATTACKS[a]));
		return `<dt>Golpes</dt><dd>${rows.map((row, k) => `<b>Fase ${k + 1}:</b> ${row.length ? (k ? 'mais ' : '') + list(row) : 'os mesmos, mais rápidos'}`).join('<br>')}</dd>
			<dt>Troca de fase</dt><dd>${phases === 4 ? 'Com 75%, 50% e 25% da vida' : 'Com dois terços e um terço da vida'}. Ele solta uma onda no chão e deixa um coração.</dd>
			<dt>Ao cair</dt><dd>A luta recomeça, e o chefe volta com 8% a menos de vida por tentativa, até 40%.</dd>`;
	};
	const hordeFacts = (type) => `<dt>Ondas</dt><dd>Três na comum e na incomum, quatro na rara.</dd>
			<dt>Última onda</dt><dd>${capital(names([...type.mobs.melee, ...type.mobs.ranged]))}, com um deles de elite no comando.</dd>
			<dt>Podem vir antes</dt><dd>${capital(names([...type.mobs.swarm, ...type.mobs.brute, ...type.mobs.special]))}.</dd>
			<dt>Ao cair</dt><dd>A sala recomeça da primeira onda.</dd>`;

	const entry = (id) => {
		const type = D.typeById(id);
		const [challenge, tip] = FINALS[id];
		const { boss } = type;
		const temporary = boss && !D.Mobs[boss.mob].own;
		const where = type.portal ? `Atrás do portal ${D.PortalNames[type.portal]}` : type.biomes.length ? capital(list(type.biomes.map((b) => D.BiomeNames[b]))) : 'Qualquer lugar';
		return `<article id="${id}">
			<button class="foto" aria-label="Ampliar a foto da arena: ${escape(type.name)}"><img src="${image(`${id}-final`)}" alt="Arena final" width="800" height="500" loading="lazy"></button>
			<h3>${escape(type.name)}</h3>
			<p class="fim">${boss ? `Vencer ${escape(boss.name)}${temporary ? ' <i>chefe provisório</i>' : ''}` : `Vencer a horda final <i>${escape(type.mechanic.name)}</i>`}</p>
			<p>${escape(challenge)}</p>
			<p class="dica"><b>Como vencer:</b> ${escape(tip)}</p>
			<details><summary>Mais detalhes</summary>
				<button class="foto" aria-label="Ampliar a planta: ${escape(type.name)}"><img src="${image(`${id}-planta`)}" alt="Planta da masmorra" width="800" height="500" loading="lazy"></button>
				<dl><dt>Onde aparece</dt><dd>${escape(where)}, a partir da semana ${type.week}.</dd>
				${boss ? bossFacts(type) : hordeFacts(type)}</dl>
			</details>
		</article>`;
	};

	const door = (r) => (r.seals ? `${r.seals} selos` : 'chave final');
	const rarity = (r) => {
		const minutes = [...new Set(D.Types.filter((t) => t.rarity === r.id).map((t) => t.minutes))].sort((a, b) => a - b);
		return `<tr><th style="color:${r.color}">${r.name}</th><td>${door(r)}</td><td>${r.phases ? `chefe de ${r.phases} fases` : `horda de ${r.waves + 1} ondas, elite na última`}</td><td>${minutes.length ? list(minutes.map(String)).replace(' e ', ' a ') : r.minutes} min</td></tr>`;
	};
	const slug = (name) => name.normalize('NFD').replace(/[^a-zA-Z ]/g, '').toLowerCase().replace(/ /g, '-');
	const giants = D.MenuGroups.filter(([, ids]) => D.typeById(ids[0]).rarity);
	const groups = [['Gigantes', giants], ...D.MenuGroups.filter((group) => !giants.includes(group)).map((group) => [group[0], [group]])];

	const html = fs.readFileSync(path.join(__dirname, 'pagina.html'), 'utf8')
		.replace('{{menu}}', () => groups.map(([name]) => `<a href="#${slug(name)}">${name}</a>`).join(''))
		.replace('{{raridades}}', () => D.Rarities.map(rarity).join('\n'))
		.replace('{{masmorras}}', () => groups.map(([name, parts]) => `<section id="${slug(name)}"${name === 'Gigantes' ? ' class="gigantes"' : ''}><h2>${name}</h2>
			${parts.map(([part, ids]) => `${parts.length > 1 ? `<h4 style="color:${D.Rarities.find((r) => r.name === part).color}">${part}</h4>` : ''}<div class="grade">${ids.map(entry).join('\n')}</div>`).join('\n')}</section>`).join('\n'));
	const missing = D.Types.filter((t) => !FINALS[t.id] || !html.includes(`<article id="${t.id}">`));
	if (missing.length || /undefined|\{\{/.test(html.replace(/base64,[^"]+/g, ''))) throw new Error(`página incompleta: ${missing.map((t) => t.id)}`);
	fs.writeFileSync(path.join(base, 'masmorras.html'), html);
	console.log(`masmorras.html com ${D.Types.length} masmorras, ${(html.length / 1e6).toFixed(1)} MB`);
}
