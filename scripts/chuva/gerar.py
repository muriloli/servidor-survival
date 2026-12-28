"""Desenha as gotas, os flocos e a poeira usados com o Particle Rain. Precisa de numpy e Pillow."""
from pathlib import Path

import numpy as np
from PIL import Image

DESTINO = Path(__file__).resolve().parents[2] / "src/client/resources/assets/servidorsurvival/textures/particle"
LADO = 64


def gravar(nome, alfa):
    pixels = np.full((LADO, LADO, 4), 255, np.uint8)
    pixels[..., 3] = np.clip(alfa * 255, 0, 255)
    Image.fromarray(pixels, "RGBA").save(DESTINO / f"{nome}.png", optimize=True)


def gotas(sorteio, quantas, menor, maior, forca):
    """Riscos de um pixel de largura, mais fortes na ponta de baixo."""
    alfa = np.zeros((LADO, LADO))
    for coluna in sorteio.choice(np.arange(2, LADO - 2, 5), quantas, replace=False):
        tamanho = sorteio.integers(menor, maior + 1)
        topo = sorteio.integers(0, LADO - tamanho + 1)
        alfa[topo:topo + tamanho, coluna] = np.linspace(0.3, 1, tamanho) * forca * sorteio.uniform(0.7, 1)
    return alfa


def flocos(sorteio, quantos):
    alfa = np.zeros((LADO, LADO))
    for y, x in sorteio.integers(6, LADO - 6, (quantos, 2)):
        lado = sorteio.choice([1, 2, 3], p=[0.45, 0.4, 0.15])
        alfa[y:y + lado, x:x + lado] = sorteio.uniform(0.6, 0.95)
    return alfa


def poeira(sorteio):
    y, x = np.mgrid[0:LADO, 0:LADO] / (LADO - 1) * 2 - 1
    ondas = sum(np.sin(x * sorteio.uniform(2, 5) + y * sorteio.uniform(2, 5) + sorteio.uniform(0, 6)) for _ in range(4)) / 4
    borda = np.clip(1 - np.hypot(x, y * 1.5), 0, 1)
    return borda ** 1.5 * (0.8 + 0.2 * ondas)


def main():
    DESTINO.mkdir(parents=True, exist_ok=True)
    sorteio = np.random.default_rng(7)
    for i in range(4):
        gravar(f"rain_light_{i}", gotas(sorteio, 3, 10, 18, 0.55))
    for i in range(6):
        gravar(f"rain_heavy_{i}", gotas(sorteio, 6, 18, 40, 0.6))
    for i in range(4):
        gravar(f"snow_heavy_{i}", flocos(sorteio, 18))
    for i in range(3):
        gravar(f"dust_haze_{i}", poeira(sorteio))


if __name__ == "__main__":
    main()
