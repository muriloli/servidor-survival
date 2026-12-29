"""Formas das 42 nuvens aprovadas e das 9 de chuva. Unidade: 1 = largura de uma nuvem média, com y para cima.

As sementes e a ordem dos sorteios definem cada nuvem: mudar qualquer uma muda o desenho.
"""
from dataclasses import dataclass

import numpy as np

FAMILIAS = [('monte', 11), ('tufo', 8), ('fina', 7), ('grupo', 6), ('rasgada', 7), ('onda', 6)]
DESCARTADAS = {4, 6, 7, 12, 13, 17, 27, 29, 31, 34}


@dataclass
class Forma:
	nome: str
	familia: str
	gomos: np.ndarray
	ruido: tuple
	base: float
	erosao: float
	frequencia: float


@dataclass
class Placa:
	"""Pedaço do teto de chuva, que passa um pouco da célula para as vizinhas se sobreporem. O relevo e a luz são feitos em clouds.vsh."""
	nome: str
	familia: str = 'teto'
	lado: float = .64
	espessura: float = .10


def acrescenta_filhos(gomos, filhos, sorteio):
	for x, y, z, rx, ry, rz in list(gomos):
		for _ in range(filhos):
			giro = sorteio.uniform(0, 2 * np.pi)
			inclinacao = sorteio.uniform(0.05, 1.25)
			distancia = sorteio.uniform(0.60, 0.95)
			tamanho = sorteio.uniform(0.30, 0.52)
			gomos.append((
				x + rx * distancia * np.sin(inclinacao) * np.cos(giro),
				y + ry * distancia * np.cos(inclinacao),
				z + rz * distancia * np.sin(inclinacao) * np.sin(giro),
				rx * tamanho,
				max(ry * tamanho, rx * tamanho * 0.62),
				rx * tamanho,
			))


def forma(nome, familia, lista, semente, base, erosao=1.0, frequencia=1.0, profundidade=0.8, filhos=6, espalhamento=0.0):
	sorteio = np.random.default_rng(semente)
	gomos = []
	for x, y, rx, ry in lista:
		z = sorteio.uniform(-0.4, 0.4) * rx
		if espalhamento:
			z += sorteio.uniform(-1, 1) * espalhamento * max(0.35, 1 - (y - base) / 0.30)
		gomos.append((x, y, z, rx, ry, rx * profundidade))

	acrescenta_filhos(gomos, filhos, sorteio)
	return Forma(nome, familia, np.array(gomos), tuple(sorteio.random(3) * 7), base, erosao, frequencia)


def desenhadas():
	return [
		forma('N4', 'monte', [
			(.40, .25, .15, .11), (.56, .36, .15, .13), (.69, .42, .11, .11), (.84, .32, .15, .13), (1.05, .24, .14, .10),
			(1.20, .19, .10, .06), (.27, .18, .10, .06), (.66, .22, .26, .13), (.95, .19, .22, .10)], 5, .10),
		forma('N5', 'monte', [
			(.40, .21, .14, .10), (.55, .31, .13, .12), (.65, .39, .10, .10), (.74, .27, .15, .12), (.92, .18, .12, .07),
			(.28, .16, .10, .05), (.60, .19, .25, .10)], 15, .09),
		forma('N6', 'monte', [
			(.35, .26, .12, .09), (.47, .33, .13, .12), (.60, .28, .12, .10), (.71, .22, .09, .06), (.50, .22, .20, .09)], 35, .12, 1.05, 1.15),
		forma('N8', 'grupo', [
			(.25, .21, .09, .07), (.35, .27, .10, .09), (.45, .22, .08, .06), (.34, .18, .14, .06), (.81, .23, .09, .08),
			(.90, .27, .09, .08), (1.01, .20, .08, .05), (.90, .18, .15, .055)], 57, .11, 1.05, 1.3),
		forma('N9', 'fina', [
			(.70, .19, .17, .07), (.86, .21, .12, .07), (.55, .165, .15, .05), (1.02, .155, .15, .045), (.40, .135, .13, .03),
			(1.17, .13, .12, .03)], 62, .09, 1.0, 1.35, .9),
		forma('N11', 'tufo', [
			(.28, .19, .08, .06), (.36, .24, .09, .08), (.45, .19, .08, .055), (.36, .165, .13, .05)], 85, .10, 1.05, 1.6),
		forma('N12', 'fina', [
			(.30, .150, .10, .045), (.42, .18, .09, .055), (.53, .145, .09, .035), (.41, .135, .17, .032)], 98, .085, 1.0, 1.7, .9),
	]


def monte(u, r):
	largura = u(1.0, 1.45)
	altura = u(.24, .36)
	topos = [(u(.28, .72), u(.15, .27), u(.70, 1)) for _ in range(r.integers(1, 4))]
	lista = []
	for x in np.linspace(.14, .86, 8) + r.uniform(-.03, .03, 8):
		relevo = max(max(k * np.exp(-((x - c) / s) ** 2) for c, s, k in topos), .22) * altura
		y = .09 + .05
		while True:
			k = u(.075, .125) * (1.15 if y < .09 + .1 else .9)
			lista.append((x * largura + u(-.03, .03), y, k * 1.15, k * .8))
			y += k * .95
			if y > .09 + relevo:
				break
	return lista, dict(base=.09, frequencia=1.05, filhos=4, espalhamento=.17)


def tufo(u, r):
	largura = u(.55, .8)
	lista = []
	for _ in range(r.integers(4, 7)):
		x = u(.28, .72)
		lista.append((x * largura, .10 + .06 + u(0, .14) * (1 - abs(x - .5) * 2.5), u(.08, .125), u(.06, .10)))
	lista.append((.5 * largura, .10 + .06, .17, .055))
	return lista, dict(base=.10, frequencia=1.5, filhos=5, espalhamento=.10)


def fina(u, r):
	largura = u(1.1, 1.6)
	centro = u(.35, .65)
	lista = []
	for x in np.linspace(.12, .88, 9):
		relevo = np.exp(-((x - centro) / .24) ** 2)
		lista.append((x * largura + u(-.03, .03), .09 + .035 + .055 * relevo * u(.6, 1.2), u(.10, .15), .025 + .045 * relevo * u(.7, 1.3)))
	return lista, dict(base=.09, erosao=.95, frequencia=1.4, filhos=4, espalhamento=.17)


def grupo(u, r):
	lista = []
	for i in range(r.integers(3, 6)):
		x = .15 + .70 * (i + u(.1, .6)) / 5
		y = u(0, .16)
		s = u(.6, 1.15)
		for _ in range(3):
			lista.append((x * 1.35 + u(-.07, .07) * s, .10 + .05 + y + u(-.01, .05) * s, u(.055, .09) * s, u(.035, .06) * s))
	return lista, dict(base=.02, frequencia=1.7, filhos=4, espalhamento=.22)


def rasgada(u, r):
	largura = u(.9, 1.3)
	inclinacao = u(-.35, .35)
	lista = [(x * largura + u(-.03, .03), .24 + inclinacao * (x - .5) * .6 + u(-.03, .03), u(.07, .13), u(.035, .075))
			for x in np.linspace(.15, .85, 8)]
	return lista, dict(base=.03, erosao=1.45, frequencia=1.35, filhos=5, espalhamento=.17)


def onda(u, r):
	largura = u(1.0, 1.4)
	espelhada = r.random() < .5
	lista = []
	for t in np.linspace(0, 1, 9):
		x = .14 + .72 * (1 - t if espelhada else t)
		relevo = (1 - t) ** 1.4 * u(.85, 1.05) * min(1, .35 + t / .16 * .65)
		for y in np.arange(0, .26 * relevo + .01, .085):
			lista.append((x * largura + u(-.03, .03), .09 + .045 + y, .09 + .05 * relevo, .04 + .045 * relevo))
			if y == 0:
				lista.append((x * largura, .09 + .04, .10, .035))
	return lista, dict(base=.09, frequencia=1.25, filhos=4, espalhamento=.17)


def sorteadas():
	geradores = dict(monte=monte, tufo=tufo, fina=fina, grupo=grupo, rasgada=rasgada, onda=onda)
	numero = 0
	nome = 0
	for familia, quantidade in FAMILIAS:
		for _ in range(quantidade):
			numero += 1
			semente = 1000 + numero * 17
			# A C25 foi a única recusada na última escolha e mantém o número para os outros nomes não mudarem.
			nome += numero not in DESCARTADAS or numero == 34
			if numero in DESCARTADAS:
				continue
			r = np.random.default_rng(semente)
			lista, opcoes = geradores[familia](r.uniform, r)
			yield forma(f'C{nome}', familia, lista, semente + 500, profundidade=1.0, **opcoes)


def de_chuva():
	yield Placa('T1')
	for i in range(8):
		r = np.random.default_rng(5000 + i * 17)
		lista, opcoes = fina(r.uniform, r)
		yield forma(f'B{i + 1}', 'baixa', lista, 5500 + i * 17, profundidade=1.0, **opcoes)


def todas():
	return desenhadas() + list(sorteadas()) + list(de_chuva())
