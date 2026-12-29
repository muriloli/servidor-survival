import {$, bar, coins, date, el, keepUpdated, list, note, number, offerCard, plural, tabs, until} from './comum.js';

const DAY = 86_400_000;
const ROLES = {LEADER: 'Líder', OFFICER: 'Oficial', MEMBER: 'Membro'};
const KINDS = [['STORY', 'História'], ['DAILY', 'Diárias'], ['WEEKLY', 'Semanais'], ['CLAN', 'Do clã']];
let data;
let board = 'players';

const place = (x, z) => el('span', {className: 'coordenada'}, `X ${x}  Z ${z}`);

function facts(pairs) {
	return el('dl', {className: 'fatos'}, pairs.map(([name, value]) => el('div', {}, el('dt', {}, name), el('dd', {}, value))));
}

function me({me, land}) {
	const xp = me.xpToNext > 0 ? `${number(me.xpInLevel)} de ${number(me.xpToNext)} XP` : 'Nível máximo';
	$('eu').replaceChildren(
		el('h1', {}, `Olá, ${me.name}`),
		el('div', {className: 'nivel'},
			el('div', {className: 'lado'}, el('strong', {}, `Nível ${me.level}`), el('span', {className: 'miudo numero'}, xp)),
			bar(me.xpInLevel, me.xpToNext, 'xp')),
		facts([
			['Moedas', coins(me.balance)],
			['Classe', me.className ?? 'Nenhuma'],
			['Posição', `${me.rank}º`],
			['Terreno', land.limit > 0 ? `${land.claimed} de ${land.limit} áreas` : `${land.claimed} áreas`],
		]));
}

function base({bases, clan}) {
	if (bases.length === 0) {
		$('base').replaceChildren(el('h2', {}, 'Sua base'), el('p', {}, 'Você ainda não protegeu nenhum terreno.'),
			el('p', {className: 'miudo'}, 'No jogo, vá até o lugar e digite ', el('kbd', {}, '/oclaims claim'), '. Depois ele aparece aqui e no mapa.'));
		return;
	}

	const [main, ...others] = bases;
	$('base').replaceChildren(...[
		el('h2', {}, main.own ? 'Sua base' : `Base de ${clan.name}`),
		place(main.x, main.z),
		note(`${main.dimension}, ${plural(main.chunks, 'área protegida', 'áreas protegidas')}`),
		others.length > 0 ? list(others.map(other => el('li', {},
			other.map ? el('a', {href: other.map}, `X ${other.x}  Z ${other.z}`) : `X ${other.x}  Z ${other.z}`,
			el('span', {className: 'miudo fim'}, `${other.own ? 'sua' : 'do clã'}, ${other.dimension}, ${plural(other.chunks, 'área', 'áreas')}`)))) : null,
		main.map ? el('a', {className: 'botao', href: main.map}, 'Ver no mapa') : note('O mapa desta área ainda está sendo desenhado.'),
	].filter(Boolean));
}

function notices({me, invites, quests, season, clan}) {
	const items = [];
	const almost = quests.filter(quest => !quest.completed && quest.progress / quest.count >= .7);

	if (season.warOpen) items.push(el('li', {className: 'guerra'}, 'A guerra está aberta! Corações de clã podem ser atacados.'));
	else if (season.nextWar && season.nextWar - Date.now() < DAY) items.push(el('li', {className: 'guerra'}, `A guerra começa em ${until(season.nextWar)}.`));

	if (clan?.heart && clan.heart.health < clan.heartMaxHealth) items.push(el('li', {className: 'guerra'}, 'O coração do seu clã está ferido.'));
	if (me.mailbox > 0) items.push(el('li', {}, `${plural(me.mailbox, 'entrega espera', 'entregas esperam')} por você no mercado do jogo.`));
	if (me.skillPoints > 0) items.push(el('li', {}, `Você tem ${plural(me.skillPoints, 'ponto', 'pontos')} de habilidade para gastar.`));
	if (almost.length > 0) items.push(el('li', {}, `Falta pouco: ${almost[0].name}, ${number(almost[0].progress)} de ${number(almost[0].count)}.`));
	items.push(...invites.map(tag => el('li', {}, `O clã ${tag} convidou você.`)));
	$('avisos').replaceChildren(...items);
}

function period(quest) {
	if (quest.kind !== 'DAILY') return '';
	const [year, month, day] = quest.period.split('-');
	return new Date(year, month - 1, day).toDateString() === new Date().toDateString() ? ' (hoje)' : ` (${day}/${month})`;
}

function quests({quests}) {
	const groups = KINDS.map(([kind, title]) => {
		const own = quests.filter(quest => quest.kind === kind).sort((a, b) => a.completed - b.completed);
		return own.length === 0 ? [] : [el('h3', {}, title), el('div', {className: 'grupo'}, own.map(quest => el('div', {className: quest.completed ? 'quest feita' : 'quest'},
			el('div', {className: 'lado'}, el('strong', {}, quest.name + period(quest)),
				quest.completed ? 'Concluída' : el('span', {className: 'premio'}, `${number(quest.xp)} XP  `, coins(quest.money))),
			quest.completed ? null : el('div', {className: 'lado miudo'}, quest.objective, el('span', {className: 'numero'}, `${number(quest.progress)}/${number(quest.count)}`)),
			quest.completed ? null : bar(quest.progress, quest.count))))];
	}).flat();
	$('lista-quests').replaceChildren(...groups.length > 0 ? groups : [note('Nenhuma quest agora.')]);
}

function season({season}) {
	const items = [el('li', {}, 'Monstros', el('span', {className: 'fim'}, `+${season.mobHealthPercent}% de vida, +${season.mobDamagePercent}% de dano`))];

	if (season.warOpen) items.push(el('li', {}, 'Guerra de clãs', el('strong', {className: 'fim'}, 'Aberta agora')));
	else if (season.nextWar) items.push(el('li', {}, 'Próxima guerra', el('span', {className: 'fim'}, date(season.nextWar, {weekday: 'long', day: 'numeric', month: 'numeric', hour: 'numeric'}))));

	items.push(...season.openings.map(opening => el('li', {}, `${opening.dimension} abre`,
		el('span', {className: 'fim'}, opening.opensAt ? date(opening.opensAt, {weekday: 'short', day: 'numeric', month: 'numeric', hour: 'numeric', minute: 'numeric'}) : `na semana ${opening.week}`))));
	$('temporada').replaceChildren(el('p', {}, el('strong', {}, `Semana ${season.week}`), season.started ? '' : ' (a temporada ainda não começou)'), list(items));
}

function clan({clan}) {
	if (!clan) {
		$('dados-cla').replaceChildren(el('p', {}, 'Você ainda não tem clã.'),
			el('p', {className: 'miudo'}, 'Crie um no menu do servidor ou peça convite a um líder. Colegas dividem o terreno e as quests coletivas.'));
		return;
	}

	const heart = clan.heart;
	$('dados-cla').replaceChildren(
		el('p', {}, el('strong', {}, clan.name), ` [${clan.tag}]`),
		facts([['Cofre', coins(clan.vault)], ['Coração', `Nível ${clan.heartLevel}`]]),
		heart ? el('div', {className: 'nivel'},
			el('div', {className: 'lado miudo'}, `${heart.dimension}, X ${heart.x} Y ${heart.y} Z ${heart.z}`, el('span', {className: 'numero'}, `${heart.health}/${clan.heartMaxHealth}`)),
			bar(heart.health, clan.heartMaxHealth, 'vida')) : note('O coração ainda não foi colocado no mundo.'),
		el('h3', {}, `Membros (${clan.members.length})`),
		list(clan.members.map(member => el('li', {}, el('span', {className: member.online ? 'ponto ligado' : 'ponto', title: member.online ? 'Online' : 'Offline'}),
			member.name, el('span', {className: 'miudo fim'}, ROLES[member.role])))));
}

function online({online}) {
	$('online').replaceChildren(online.length > 0 ? el('ul', {className: 'nomes'}, online.map(name => el('li', {}, name))) : note('Ninguém no servidor. Que tal chamar a galera?'));
}

function news({market, me}) {
	$('novidades').replaceChildren(...market.length > 0 ? market.map(offer => offerCard(offer, me.name, () => location.href = '/loja')) : [note('Nada à venda agora. Que tal ser o primeiro a anunciar?')]);
}

const rankings = {
	players: player => [player.name, player.tag ? ` [${player.tag}]` : '', `Nível ${player.level}`],
	questers: player => [player.name, '', plural(player.completed, 'quest', 'quests')],
	clans: clan => [clan.name, ` [${clan.tag}]`, `${number(clan.xp)} XP, ${plural(clan.members, 'membro', 'membros')}`],
};

function ranking() {
	const own = board === 'clans' ? data.clan?.name : data.me.name;
	const rows = data[board].map(rankings[board]);
	$('lista-ranking').replaceChildren(rows.length > 0 ? list(rows.map(([name, tag, value], index) => el('li', {className: name === own ? 'voce' : ''},
		el('span', {className: 'posicao'}, `${index + 1}º`), name + tag, el('span', {className: 'fim'}, value)))) : note('Ninguém pontuou ainda.'));
}

function money({money}) {
	$('extrato').replaceChildren(money.length > 0 ? list(money.map(entry => el('li', {}, el('span', {}, entry.reason, note(date(entry.at, {day: 'numeric', month: 'numeric', hour: 'numeric', minute: 'numeric'}))),
		el('span', {className: `fim numero ${entry.amount > 0 ? 'ganho' : ''}`}, `${entry.amount > 0 ? '+' : ''}${number(entry.amount)}`)))) : note('Nenhum movimento ainda.'));
}

tabs($('abas-ranking'), chosen => {
	board = chosen;
	ranking();
});

keepUpdated('/painel.json', panel => {
	data = panel;
	[me, base, notices, news, quests, season, clan, online, ranking, money].forEach(render => render(data));
	$('painel').hidden = false;
});
