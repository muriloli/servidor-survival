import {$, coins, el, keepUpdated, note, number, offerCard, plain, plural, slot, tabs, until} from './comum.js';

const NOTICEABLE = .05;
const unit = offer => offer.wanted ? Infinity : offer.price / offer.count;
const ORDERS = {
	novos: () => 0,
	baratos: (a, b) => unit(a) - unit(b),
	caros: (a, b) => (b.wanted ? -1 : b.price) - (a.wanted ? -1 : a.price),
	vencendo: (a, b) => a.expiresAt - b.expiresAt,
};
const KINDS = {
	market: {
		text: offer => [offer.item, offer.seller, offer.wanted ?? '', ...offer.details],
		card: offer => offerCard(offer, shop.name, () => showOffer(offer)),
		none: 'Nada à venda agora. Que tal ser o primeiro a anunciar?',
		note: 'Clique em um item para ver os detalhes e como comprar no jogo.',
	},
	contracts: {
		text: job => [job.item, job.author],
		card: job => el('button', {className: 'oferta', type: 'button', onclick: () => showJob(job)}, slot(job.itemId, job.item, job.count),
			el('span', {className: 'nome'}, job.item), el('span', {}, 'Paga ', coins(job.reward)), el('span', {className: 'miudo'}, job.author === shop.name ? 'Seu contrato' : job.author)),
		none: 'Nenhum contrato aberto agora.',
		note: 'Quem entrega os itens recebe as moedas, menos a taxa.',
	},
	prices: {
		text: price => [price.item],
		card: price => el('div', {className: 'oferta'}, slot(price.itemId, price.item), el('span', {className: 'nome'}, price.item),
			el('span', {}, coins(price.average), ' cada'), el('span', {className: 'miudo'}, plural(price.sold, 'vendido', 'vendidos'))),
		none: 'Ainda não houve vendas para calcular.',
		note: 'Média por unidade das vendas dos últimos 30 dias. Encantamentos não são levados em conta.',
	},
};
let shop;
let kind = 'market';
let category = '';

function comparison(offer) {
	if (offer.wanted || offer.average <= 0) return null;
	const difference = unit(offer) / offer.average - 1;
	if (Math.abs(difference) < NOTICEABLE) return note('No preço médio das últimas vendas.');
	return el('p', {className: difference < 0 ? 'ganho' : 'caro'}, `${Math.round(Math.abs(difference) * 100)}% ${difference < 0 ? 'abaixo' : 'acima'} do preço médio, que é `, coins(offer.average), ' cada.');
}

function show(item, body, tab) {
	$('detalhe-item').replaceChildren(slot(item.itemId, item.item, item.count), el('div', {}, el('h2', {}, `${number(item.count)}x ${item.item}`), body));
	$('detalhe-passos').replaceChildren(
		el('li', {}, 'Entre no servidor e aperte ', el('kbd', {}, 'R'), ' para abrir o menu.'),
		el('li', {}, `Abra a aba Mercado${tab}.`),
		el('li', {}, `Procure por ${item.item}.`));
	$('detalhe').showModal();
}

function showOffer(offer) {
	const missing = offer.wanted ? 0 : offer.price - shop.balance;
	show(offer, [
		offer.details.length > 0 ? el('p', {className: 'especial'}, offer.details.join(', ')) : null,
		el('p', {}, offer.wanted ? `Troca por ${number(offer.wantedCount)}x ${offer.wanted}` : coins(offer.price), offer.wanted || offer.count === 1 ? '' : el('span', {className: 'miudo'}, ' (', coins(unit(offer)), ' cada)')),
		comparison(offer),
		missing > 0 && offer.seller !== shop.name ? el('p', {className: 'caro'}, 'Faltam ', coins(missing), ' para você comprar.') : null,
		note(`${offer.seller === shop.name ? 'Seu anúncio' : `Vendido por ${offer.seller}`}, vence em ${until(offer.expiresAt)}`),
	], '');
}

function showJob(job) {
	show(job, [el('p', {}, 'Paga ', coins(job.reward)), note(`Pedido por ${job.author}, vence em ${until(job.expiresAt)}`)], ' e depois Contratos');
}

function render() {
	const {text, card, none, note: hint} = KINDS[kind];
	const wanted = plain($('busca').value.trim());
	const market = kind === 'market';
	const found = shop[kind].filter(item => plain(text(item).join(' ')).includes(wanted))
		.filter(item => !market || (!category || item.category === category) && (!$('posso').checked || !item.wanted && item.price <= shop.balance && item.seller !== shop.name));

	if (market) found.sort(ORDERS[$('ordem').value]);
	$('filtros').hidden = !market;
	$('saldo').replaceChildren('Você tem ', coins(shop.balance));
	$('dica').textContent = hint;
	$('vitrine').replaceChildren(...found.map(card));
	$('vazio').textContent = found.length > 0 ? '' : shop[kind].length > 0 ? 'Nada encontrado com esses filtros.' : none;
	$('loja').hidden = false;
}

tabs($('abas-loja'), chosen => {
	kind = chosen;
	render();
});
tabs($('categorias'), chosen => {
	category = chosen === 'TUDO' ? '' : chosen;
	render();
});
['busca', 'ordem', 'posso'].forEach(id => $(id).addEventListener('input', render));
$('detalhe').addEventListener('click', event => event.target === $('detalhe') && $('detalhe').close());

keepUpdated('/loja.json', data => {
	shop = data;
	render();
});
