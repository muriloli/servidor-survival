const REFRESH = 30_000;

export const $ = id => document.getElementById(id);
export const number = value => value.toLocaleString('pt-BR');
export const date = (at, options) => new Date(at).toLocaleString('pt-BR', options);
export const plural = (count, one, many) => `${number(count)} ${count === 1 ? one : many}`;
export const plain = text => text.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase();
export const coins = value => el('span', {className: 'moeda'}, `$ ${value.toLocaleString('pt-BR', {maximumFractionDigits: 1})}`);
export const note = text => el('p', {className: 'miudo'}, text);
export const list = items => el('ul', {className: 'linhas'}, items);

export function el(tag, options, ...children) {
	const element = Object.assign(document.createElement(tag), options);
	element.append(...children.flat().filter(child => child !== null && child !== undefined));
	return element;
}

export function bar(value, max, kind = '') {
	const fill = el('span');
	fill.style.width = `${max > 0 ? Math.min(100, value / max * 100) : 100}%`;
	return el('div', {className: `barra ${kind}`, ariaHidden: 'true'}, fill);
}

export function until(at) {
	const minutes = Math.max(1, Math.round((at - Date.now()) / 60_000));
	const hours = Math.floor(minutes / 60);
	return minutes < 60 ? `${minutes}\u00a0min` : hours < 48 ? `${hours}\u00a0h` : `${Math.floor(hours / 24)}\u00a0dias`;
}

/** Espaço de inventário com o ícone do item e a quantidade. Sem ícone, mostra a primeira letra. */
export function slot(id, name, count = 1) {
	const icon = el('img', {src: `/icone/${id.replace(':', '/')}.png`, alt: '', loading: 'lazy'});
	icon.addEventListener('error', () => icon.replaceWith(el('span', {className: 'letra'}, name[0])));
	return el('span', {className: 'espaco'}, icon, count > 1 ? el('span', {className: 'quantos'}, String(count)) : null);
}

export function offerCard(offer, player, open) {
	return el('button', {className: 'oferta', type: 'button', onclick: open},
		slot(offer.itemId, offer.item, offer.count),
		el('span', {className: 'nome'},
			el('span', {className: offer.details.length > 0 ? 'especial' : ''}, offer.item),
			offer.details.length > 0 ? el('span', {className: 'miudo'}, offer.details.join(', ')) : null),
		offer.wanted ? el('span', {}, `Troca por ${number(offer.wantedCount)}x ${offer.wanted}`) : coins(offer.price),
		el('span', {className: 'miudo'}, offer.seller === player ? 'Seu anúncio' : offer.seller));
}

export function tabs(group, choose) {
	group.addEventListener('click', event => {
		if (!event.target.dataset.aba) return;
		group.querySelectorAll('button').forEach(button => button.setAttribute('aria-pressed', button === event.target));
		choose(event.target.dataset.aba);
	});
}

export function keepUpdated(address, render) {
	async function refresh() {
		try {
			const response = await fetch(address);

			if (response.status === 401) {
				location.href = '/entrar';
				return;
			}

			if (!response.ok) throw new Error(response.status);
			render(await response.json());
			$('estado').textContent = `Atualizado às ${date(Date.now(), {timeStyle: 'short'})}`;
		} catch (error) {
			console.error(error);
			$('estado').textContent = 'O servidor não respondeu. Nova tentativa em instantes.';
		}
	}

	document.addEventListener('visibilitychange', () => document.hidden || refresh());
	setInterval(() => document.hidden || refresh(), REFRESH);
	refresh();
}
