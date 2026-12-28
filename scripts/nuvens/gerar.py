"""Gera assets/servidorsurvival/clouds/clouds.bin.gz: a malha das nuvens com a luz do sol já calculada.

Uso: python scripts/nuvens/gerar.py [nomes]   (precisa de numpy, scipy e numba)

Arquivo, em little-endian:
  int versão, int nuvens, int vértices, int índices
  por nuvem: int tipo (0 comum, 1 teto de chuva, 2 baixa); float metade da largura, altura, metade da profundidade; por nível: int vértice inicial, índice inicial, índices
  posições: três colunas int16 (x, y, z)
  bytes: dez colunas: normal x, y, z; luz com o sol a 0, 45, 90, 135 e 180 graus; luz do céu; espessura
  índices uint16, contados a partir do vértice inicial
Cada coluna guarda só a diferença para o valor anterior, porque assim o gzip comprime melhor.
"""
import gzip
import struct
import sys
import time
from pathlib import Path

import numba as nb
import numpy as np
from scipy.ndimage import gaussian_filter, label, zoom
from scipy.spatial import cKDTree

from formas import Placa, todas

DESTINO = Path(__file__).parents[2] / 'src/client/resources/assets/servidorsurvival/clouds/clouds.bin.gz'
LADO_RUIDO = 128
PASSO = 0.0155
NIVEIS = (1.0, 0.5, 0.32)
NIVEIS_PLACA = (0.6, 0.36, 0.2)
CORTE = 0.02
MENOR_PEDACO = 60
ABSORCAO = 46.0
ANGULOS = np.radians([0, 45, 90, 135, 180])
TIPOS = {'teto': 1, 'baixa': 2}
# As nuvens baixas têm pouco contraste, porque o teto tapa o sol.
LUZ_BAIXA = 0.14, 0.30


def celulas(frequencia, semente):
	sorteio = np.random.default_rng(semente)
	grade = np.stack(np.meshgrid(*[np.arange(frequencia)] * 3, indexing='ij'), -1).reshape(-1, 3)
	pontos = (grade + sorteio.random((frequencia ** 3, 3))) / frequencia
	consulta = (np.stack(np.meshgrid(*[np.arange(LADO_RUIDO)] * 3, indexing='ij'), -1).reshape(-1, 3) + .5) / LADO_RUIDO
	distancia, _ = cKDTree(pontos, boxsize=1.0).query(consulta, workers=-1)
	return np.clip(1 - distancia * frequencia, 0, 1).reshape(*[LADO_RUIDO] * 3).astype('f4')


def ruidos():
	grande = celulas(4, 1) * .60 + celulas(8, 2) * .28 + celulas(16, 3) * .12
	fino = celulas(8, 4) * .55 + celulas(16, 5) * .30 + celulas(32, 6) * .15
	ondas = np.stack(np.meshgrid(*[np.fft.fftfreq(LADO_RUIDO) * LADO_RUIDO] * 3, indexing='ij'))
	modulo = np.sqrt((ondas ** 2).sum(0))
	modulo[0, 0, 0] = 1
	branco = np.random.default_rng(9).normal(size=[LADO_RUIDO] * 3)
	suave = np.fft.ifftn(np.fft.fftn(branco) * modulo ** -1.9 * (modulo < 40)).real
	celulares = [(x - x.mean()) / x.std() * .5 for x in (grande, fino)]
	return np.stack(celulares + [suave / suave.std() * .33]).astype('f4')


@nb.njit(fastmath=True, inline='always')
def amostra(n, canal, x, y, z):
	x = (x - np.floor(x)) * LADO_RUIDO
	y = (y - np.floor(y)) * LADO_RUIDO
	z = (z - np.floor(z)) * LADO_RUIDO
	i, j, k = int(x), int(y), int(z)
	u, v, w = x - i, y - j, z - k
	i, j, k = i & 127, j & 127, k & 127
	a, b, c = (i + 1) & 127, (j + 1) & 127, (k + 1) & 127
	perto = (n[canal, i, j, k] * (1 - w) + n[canal, i, j, c] * w) * (1 - v) + (n[canal, i, b, k] * (1 - w) + n[canal, i, b, c] * w) * v
	longe = (n[canal, a, j, k] * (1 - w) + n[canal, a, j, c] * w) * (1 - v) + (n[canal, a, b, k] * (1 - w) + n[canal, a, b, c] * w) * v
	return perto * (1 - u) + longe * u


@nb.njit(fastmath=True)
def campo(n, gomos, o, x, y, z):
	"""Positivo dentro da nuvem. o = deslocamento do ruído (3), base, erosão e frequência."""
	ox, oy, oz, base, erosao, f = o
	ondax = amostra(n, 2, x * .45 * f + ox, y * .45 * f + oy, z * .45 * f + oz)
	onday = amostra(n, 2, x * .45 * f + oy + .3, y * .45 * f + oz, z * .45 * f + ox)
	px = x + ondax * .045
	py = y + onday * .030
	soma = 0.0
	for g in range(gomos.shape[0]):
		dx = (px - gomos[g, 0]) / gomos[g, 3]
		dy = (py - gomos[g, 1]) / gomos[g, 4]
		dz = (z - gomos[g, 2]) / gomos[g, 5]
		q = 1 - np.sqrt(dx * dx + dy * dy + dz * dz)
		if q > -.6:
			soma += np.exp(9 * q)
	if soma <= 0:
		return -.5
	s = max(np.log(soma) / 9, -.5)
	altura = y - base
	s += erosao * .30 * amostra(n, 0, x * .95 * f + ox, y * .95 * f + oy, z * .95 * f + oz) - .13
	t = min(1.0, max(0.0, altura / .16))
	d2 = amostra(n, 1, x * 2.6 * f + oy, y * 2.6 * f + ox, z * 2.6 * f + oz)
	d3 = amostra(n, 1, x * 6.3 * f + oz, y * 6.3 * f + oy, z * 6.3 * f + ox)
	fiapos = amostra(n, 2, x * 2.2 * f + oz, y * 2.8 * f + ox, z * 2.2 * f + oy)
	s += erosao * (.150 * d2 + .062 * d3) * (.45 + .55 * t) + .12 * fiapos * (1.05 - t * .55)
	return min(s, (altura / .055 + .6 * onday) * .16)


@nb.njit(parallel=True, fastmath=True)
def grade(n, gomos, o, origem, passo, nx, ny, nz):
	valores = np.empty((nx, ny, nz), np.float32)
	for i in nb.prange(nx):
		for j in range(ny):
			for k in range(nz):
				valores[i, j, k] = campo(n, gomos, o, origem[0] + i * passo, origem[1] + j * passo, origem[2] + k * passo)
	return valores


@nb.njit(parallel=True, fastmath=True)
def ilumina(valores, passo, pontos, normais, direcoes, absorcao):
	"""Luz que chega logo abaixo da superfície. Colunas: uma por direção, luz do céu e espessura."""
	nx, ny, nz = valores.shape

	def densidade(x, y, z):
		i, j, k = int(x), int(y), int(z)
		if i < 0 or j < 0 or k < 0 or i >= nx - 1 or j >= ny - 1 or k >= nz - 1:
			return 0.0
		u, v, w = x - i, y - j, z - k
		s = ((valores[i, j, k] * (1 - w) + valores[i, j, k + 1] * w) * (1 - v) + (valores[i, j + 1, k] * (1 - w) + valores[i, j + 1, k + 1] * w) * v) * (1 - u) \
			+ ((valores[i + 1, j, k] * (1 - w) + valores[i + 1, j, k + 1] * w) * (1 - v) + (valores[i + 1, j + 1, k] * (1 - w) + valores[i + 1, j + 1, k + 1] * w) * v) * u
		return min(1.0, max(0.0, s / .10))

	resultado = np.zeros((len(pontos), len(direcoes) + 2), np.float32)
	for p in nb.prange(len(pontos)):
		for profundidade in (.008, .026):
			x = pontos[p, 0] - normais[p, 0] * profundidade / passo
			y = pontos[p, 1] - normais[p, 1] * profundidade / passo
			z = pontos[p, 2] - normais[p, 2] * profundidade / passo
			for d in range(len(direcoes)):
				tau = 0.0
				trecho = .010
				t = 0.0
				for _ in range(10):
					t += trecho
					tau += densidade(x + direcoes[d, 0] * t / passo, y + direcoes[d, 1] * t / passo, z + direcoes[d, 2] * t / passo) * trecho
					trecho *= 1.42
				tau *= absorcao
				resultado[p, d] += .5 * (.58 * np.exp(-tau) + .30 * np.exp(-tau * .25) + .12 * np.exp(-tau * .06))
			tau = 0.0
			for q in range(3):
				tau += densidade(x, y + .03 * (q + 1) ** 2 / passo, z) * .03 * (2 * q + 1)
			resultado[p, len(direcoes)] += .5 * np.exp(-tau * absorcao * .16)
		for q in range(1, 9):
			resultado[p, len(direcoes) + 1] += densidade(
				pontos[p, 0] - normais[p, 0] * q * .015 / passo,
				pontos[p, 1] - normais[p, 1] * q * .015 / passo,
				pontos[p, 2] - normais[p, 2] * q * .015 / passo) / 8
	return resultado


def grade_da_placa(placa):
	lado = np.abs(np.arange(-placa.lado - .04, placa.lado + .04, PASSO))
	altura = np.abs(np.arange(-placa.espessura - .04, placa.espessura + .04, PASSO))
	return np.minimum(placa.espessura - altura[None, :, None], placa.lado - np.maximum(lado[:, None, None], lado[None, None, :])).astype('f4')


def limpa(valores):
	pedacos, quantidade = label(valores > CORTE)
	tamanhos = np.bincount(pedacos.ravel())
	return np.where((pedacos > 0) & (tamanhos[pedacos] < MENOR_PEDACO), -.05, valores)


def malha(valores):
	"""Superfície por surface nets: um vértice por célula cortada e um quadrado por aresta cortada."""
	dentro = valores > CORTE
	cantos = np.stack(np.meshgrid([0, 1], [0, 1], [0, 1], indexing='ij'), -1).reshape(-1, 3)
	formato = np.array(valores.shape) - 1
	soma = np.zeros((*formato, 3), 'f4')
	cortes = np.zeros(formato, 'f4')

	def canto(origem, c):
		return origem[c[0]:c[0] + formato[0], c[1]:c[1] + formato[1], c[2]:c[2] + formato[2]]

	for a in cantos:
		for eixo in range(3):
			if a[eixo]:
				continue
			b = a.copy()
			b[eixo] = 1
			va, vb = canto(valores, a), canto(valores, b)
			cortada = canto(dentro, a) != canto(dentro, b)
			fracao = np.where(cortada, (CORTE - va) / np.where(cortada, vb - va, 1), 0)
			for c in range(3):
				soma[..., c] += np.where(cortada, a[c] + (fracao if c == eixo else 0), 0)
			cortes += cortada

	ativas = cortes > 0
	numero = np.full(formato, -1)
	numero[ativas] = np.arange(ativas.sum())
	pontos = np.argwhere(ativas) + soma[ativas] / cortes[ativas][:, None]

	quadrados = []
	for eixo in range(3):
		u, v = (eixo + 1) % 3, (eixo + 2) % 3
		antes = np.take(dentro, range(formato[eixo]), eixo)
		depois = np.take(dentro, range(1, formato[eixo] + 1), eixo)
		for sai in (True, False):
			arestas = np.argwhere(antes & ~depois if sai else ~antes & depois)
			arestas = arestas[(arestas[:, u] > 0) & (arestas[:, v] > 0) & (arestas[:, u] < formato[u]) & (arestas[:, v] < formato[v])]
			voltas = [(1, 1), (0, 1), (0, 0), (1, 0)]
			indices = []
			for du, dv in (voltas if sai else voltas[::-1]):
				celula = arestas.copy()
				celula[:, u] -= du
				celula[:, v] -= dv
				indices.append(numero[tuple(celula.T)])
			quadrados.append(np.stack(indices, 1))
	quadrados = np.concatenate(quadrados)
	return pontos.astype('f8'), np.concatenate([quadrados[:, [0, 1, 2]], quadrados[:, [0, 2, 3]]])


def suaviza(valores, triangulos, vezes):
	quantos = np.ones(len(valores))
	np.add.at(quantos, triangulos.ravel(), 1)
	for _ in range(vezes):
		soma = valores.astype('f8')
		for i in range(3):
			np.add.at(soma, triangulos[:, i], valores[triangulos[:, (i + 1) % 3]])
		valores = soma / quantos[:, None]
	return valores


def normais_de(pontos, triangulos, suavizacoes=1):
	a, b, c = (pontos[triangulos[:, i]] for i in range(3))
	faces = np.cross(b - a, c - a)
	normais = np.zeros_like(pontos)
	for i in range(3):
		np.add.at(normais, triangulos[:, i], faces)
	normais /= np.maximum(np.linalg.norm(normais, axis=1, keepdims=True), 1e-9)
	normais = suaviza(normais, triangulos, suavizacoes)
	return normais / np.maximum(np.linalg.norm(normais, axis=1, keepdims=True), 1e-9)


def ordena(triangulos, pontos):
	"""Deixa triângulos vizinhos perto no arquivo, o que ajuda a placa de vídeo e a compactação."""
	centro = pontos[triangulos].mean(1).astype(int) // 6
	triangulos = triangulos[np.lexsort((centro[:, 1], centro[:, 2], centro[:, 0]))]
	usados, primeira = np.unique(triangulos.ravel(), return_index=True)
	ordem = usados[np.argsort(primeira)]
	novo = np.empty(len(pontos), int)
	novo[ordem] = np.arange(len(ordem))
	return novo[triangulos], ordem


def gera(forma, n):
	placa = isinstance(forma, Placa)
	if placa:
		valores = grade_da_placa(forma)
	else:
		g = forma.gomos
		menor = (g[:, :3] - g[:, 3:] * 1.7).min(0)
		maior = (g[:, :3] + g[:, 3:] * 1.7).max(0)
		menor[1] = max(menor[1], forma.base - .06)
		nx, ny, nz = (np.ceil((maior - menor) / PASSO).astype(int) + 1)
		valores = limpa(grade(n, g, forma.ruido + (forma.base, forma.erosao, forma.frequencia), menor, PASSO, nx, ny, nz))
	valores = np.pad(valores, 2, constant_values=-.3)
	direcoes = np.stack([np.cos(ANGULOS), np.sin(ANGULOS), np.zeros(5)], 1)

	niveis = []
	faixa = None
	limites = None
	for nivel in NIVEIS_PLACA if placa else NIVEIS:
		passo = PASSO / nivel
		reduzida = valores if nivel == 1 else zoom(gaussian_filter(valores, .30 / nivel), nivel, order=1, grid_mode=False)
		passo = PASSO * (np.array(valores.shape) - 1) / (np.array(reduzida.shape) - 1)
		pontos, triangulos = malha(reduzida)
		triangulos, ordem = ordena(triangulos, pontos)
		pontos = suaviza(pontos[ordem], triangulos, round(4 * nivel)) * passo
		normais = normais_de(pontos, triangulos)
		if limites is None:
			limites = pontos.min(0), pontos.max(0)
		if placa:
			luz = np.ones((len(pontos), 7))
		else:
			luz = suaviza(ilumina(valores, PASSO, pontos / PASSO, normais, direcoes, ABSORCAO), triangulos, round(5 * nivel))
			luz[:, :5] = .74 * luz[:, :5] + .26 * luz[:, 5:6]
			if faixa is None:
				faixa = np.percentile(luz[:, :6], [3, 97], axis=0)
			luz[:, :6] = np.clip((luz[:, :6] - faixa[0]) / (faixa[1] - faixa[0]), 0, 1)
			if forma.familia == 'baixa':
				luz[:, :6] = LUZ_BAIXA[0] + LUZ_BAIXA[1] * luz[:, :6]
		centro = np.array([(limites[0][0] + limites[1][0]) / 2, limites[0][1], (limites[0][2] + limites[1][2]) / 2])
		metade = np.array([(limites[1][0] - limites[0][0]) / 2, limites[1][1] - limites[0][1], (limites[1][2] - limites[0][2]) / 2])
		posicao = np.clip((pontos - centro) / metade, -1, 1)
		if not 0 < len(posicao) <= 65535:
			raise ValueError(f'{forma.nome} ficou com {len(posicao)} vértices em um dos níveis')

		colunas = np.concatenate([np.round(normais * 127), np.round(np.clip(luz, 0, 1) * 255)], 1).astype(int)
		niveis.append((np.round(posicao * 32767).astype(int), colunas, triangulos.ravel()))
	return metade, niveis


def diferencas(valores, tipo):
	return np.diff(valores, axis=0, prepend=np.zeros_like(valores[:1])).T.astype(tipo).tobytes()


def main():
	escolhidas = [forma for forma in todas() if not sys.argv[1:] or forma.nome in sys.argv[1:]]
	n = ruidos()
	cabecalho, posicoes, colunas, indices = [], [], [], []
	total_vertices = total_indices = 0
	for forma in escolhidas:
		inicio = time.time()
		metade, niveis = gera(forma, n)
		cabecalho.append(struct.pack('<i3f', TIPOS.get(forma.familia, 0), *metade))
		for p, c, i in niveis:
			cabecalho.append(struct.pack('<3i', total_vertices, total_indices, len(i)))
			posicoes.append(p)
			colunas.append(c)
			indices.append(i)
			total_vertices += len(p)
			total_indices += len(i)
		print(f'{forma.nome:4} triângulos {[len(i) // 3 for _, _, i in niveis]} tamanho {np.round(metade * [2, 1, 2], 2)} {time.time() - inicio:.1f}s', flush=True)

	dados = struct.pack('<4i', 2, len(escolhidas), total_vertices, total_indices) + b''.join(cabecalho) \
		+ diferencas(np.concatenate(posicoes), '<u2') + diferencas(np.concatenate(colunas), 'u1') + diferencas(np.concatenate(indices), '<u2')
	DESTINO.parent.mkdir(parents=True, exist_ok=True)
	DESTINO.write_bytes(gzip.compress(dados, 9, mtime=0))
	print(f'{len(escolhidas)} nuvens, {(total_vertices * 20 + total_indices * 2) / 1e6:.1f} MB na memória, {DESTINO.stat().st_size / 1e6:.1f} MB no arquivo')


if __name__ == '__main__':
	main()
