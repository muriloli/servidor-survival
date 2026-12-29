"""Gera os modelos, as texturas e os ícones das armaduras do atirador a partir do repositório do Scorched Guns 2.

Uso: python scripts/armas/armaduras.py <repo do Scorched Guns 2>
Precisa de Pillow. O modelo sai em quadriláteros porque o jogo não aceita uma textura por face nas peças do corpo.
"""
import json
import math
import sys
from pathlib import Path

from PIL import Image

SCORCHED = Path(sys.argv[1]) / 'src/main/resources/assets/scguns'
ASSETS = Path(__file__).resolve().parents[2] / 'src/main/resources/assets/servidorsurvival'
PECAS = ('head', 'chest', 'legs', 'feet')
CORPO = ('body', 'right_arm', 'left_arm', 'right_leg', 'left_leg', 'right_boot', 'left_boot')
OSSOS = {'armorHead': 'head', 'armorBody': 'body', 'armorRightArm': 'right_arm', 'armorLeftArm': 'left_arm', 'armorRightLeg': 'right_leg',
         'armorLeftLeg': 'left_leg', 'armorRightBoot': 'right_boot', 'armorLeftBoot': 'left_boot'}
ORIGEM = {'head': (0, 0, 0), 'body': (0, 0, 0), 'right_arm': (-5, 2, 0), 'left_arm': (5, 2, 0), 'right_leg': (-2, 12, 0), 'left_leg': (2, 12, 0),
          'right_boot': (-2, 12, 0), 'left_boot': (2, 12, 0)}
# Quanto aumentar em largura, altura e profundidade as peças que a segunda camada da skin atravessaria.
BRACOS = {parte: (1.07, 1, 1) for parte in ('right_arm', 'left_arm')}
PERNAS = {parte: (1.06, 1, 1.06) for parte in ('right_leg', 'left_leg')}
# O traje original empilha três versões de cada placa: aqui fica só a pesada, com os acessórios.
TRAJE = ('heavy_', 'night_vision', 'breathing_unit_1', 'target_tracker', 'jetpack', 'rabbit_')
ARMADURAS = {
    'shooter_armor': dict(modelos=[('ridgetop', ('head',)), ('adrien_armor', CORPO)],
                          folga={'head': (1.11, 1, 1.11), 'body': (1.04, 1, 1), **BRACOS, **PERNAS},
                          icones=('ridgetop', 'adrien_chestplate', 'adrien_leggings', 'adrien_boots')),
    'hunter_armor': dict(modelos=[('anthralite_armor', ('head', *CORPO))],
                         folga={'head': (1, 1, 1.07), **PERNAS}, furos=((31, 16, 36, 22), (35, 22, 41, 23)),
                         icones=('anthralite_helmet', 'anthralite_chestplate', 'anthralite_leggings', 'anthralite_boots')),
    'brass_armor': dict(modelos=[('cog_knight_armor', ('head', *CORPO))],
                        folga={'head': (1.05, 1.06, 1.05), **{parte: (1.12, 1, 1) for parte in BRACOS}, **PERNAS},
                        icones=('cog_knight_helmet', 'cog_knight_chestplate', 'cog_knight_leggings', 'cog_knight_boots')),
    'exo_armor': dict(modelos=[('exo_suit', ('head', *CORPO))], folga={}, ossos=TRAJE, fora=('heavy_pouches',), furos=((0, 102, 20, 106),),
                      icones=('exo_suit_helmet', 'exo_suit_chestplate', 'exo_suit_leggings', 'exo_suit_boots')),
}
# Canto, direção da largura e direção da altura de cada face, como no Blockbench.
FACES = {'north': ((1, 1, 0), (-1, 0, 0), (0, -1, 0)), 'south': ((0, 1, 1), (1, 0, 0), (0, -1, 0)),
         'east': ((1, 1, 1), (0, 0, -1), (0, -1, 0)), 'west': ((0, 1, 0), (0, 0, 1), (0, -1, 0)),
         'up': ((1, 1, 1), (-1, 0, 0), (0, 0, -1)), 'down': ((1, 0, 0), (-1, 0, 0), (0, 0, 1))}

# Abaixo desta opacidade, o jogo não desenha o ponto.
CORTE = 26


def gira(ponto, pivo, rotacao):
    x, y, z = (ponto[i] - pivo[i] for i in range(3))
    a, b, c = (math.radians(v) for v in rotacao)
    y, z = y * math.cos(a) - z * math.sin(a), y * math.sin(a) + z * math.cos(a)
    x, z = x * math.cos(b) + z * math.sin(b), -x * math.sin(b) + z * math.cos(b)
    x, y = x * math.cos(c) - y * math.sin(c), x * math.sin(c) + y * math.cos(c)
    return x + pivo[0], y + pivo[1], z + pivo[2]


def espelha(pivo, rotacao):
    """O formato guarda o eixo X ao contrário do que desenha."""
    return (-pivo[0], pivo[1], pivo[2]), (-rotacao[0], -rotacao[1], rotacao[2])


def uv_das_faces(cubo, espelhado):
    uv = cubo['uv']
    if isinstance(uv, dict):
        faces = {}
        for face, dados in uv.items():
            (u, v), (largura, altura) = dados['uv'], dados['uv_size']
            faces[face] = (u + largura, v + altura, -largura, -altura) if face in ('up', 'down') else (u, v, largura, altura)
        return faces
    u, v = uv
    x, y, z = (math.floor(s) for s in cubo['size'])
    faces = {'up': (u + z, v, x, z), 'down': (u + z + x, v, x, z), 'east': (u, v + z, z, y), 'north': (u + z, v + z, x, y),
             'west': (u + z + x, v + z, z, y), 'south': (u + 2 * z + x, v + z, x, y)}
    if espelhado:
        faces['east'], faces['west'] = faces['west'], faces['east']
        faces = {face: (a + largura, b, -largura, altura) for face, (a, b, largura, altura) in faces.items()}
    return faces


def tampa(imagem, area):
    """Fecha buracos da textura original por onde a pele aparece."""
    x0, y0, x1, y1 = area
    cheios = [(x, y) for x in range(x0, x1) for y in range(y0, y1) if imagem.getpixel((x, y))[3]]
    for x in range(x0, x1):
        for y in range(y0, y1):
            if (x, y) not in cheios:
                imagem.putpixel((x, y), imagem.getpixel(min(cheios, key=lambda c: (c[0] - x) ** 2 + (c[1] - y) ** 2)))


def quadrilateros(nome, partes, desvio, largura_total, dados):
    geometria = json.loads((SCORCHED / f'geo/{nome}.geo.json').read_text(encoding='utf-8'))['minecraft:geometry'][0]
    largura, altura = (geometria['description'][k] for k in ('texture_width', 'texture_height'))
    ossos = {osso['name']: osso for osso in geometria['bones']}

    def cadeia(osso):
        while osso:
            yield osso
            osso = ossos.get(osso.get('parent'))

    saida = {}
    for osso in geometria['bones']:
        parte = next((OSSOS[o['name']] for o in cadeia(osso) if o['name'] in OSSOS), None)
        if parte not in partes or osso['name'] in dados.get('fora', ()) or not osso['name'].startswith(dados.get('ossos', '')):
            continue
        escala = dados['folga'].get(parte, (1, 1, 1))
        for cubo in osso.get('cubes', []):
            folga = cubo.get('inflate', osso.get('inflate', 0))
            canto = (-cubo['origin'][0] - cubo['size'][0] - folga, cubo['origin'][1] - folga, cubo['origin'][2] - folga)
            tamanho = [s + 2 * folga for s in cubo['size']]
            giros = [espelha(o.get('pivot', (0, 0, 0)), o['rotation']) for o in (cubo, *cadeia(osso)) if 'rotation' in o]
            for face, (u, v, du, dv) in uv_das_faces(cubo, cubo.get('mirror', osso.get('mirror', False))).items():
                inicio, lado, baixo = FACES[face]
                if not sum(abs(lado[i]) * tamanho[i] for i in range(3)) or not sum(abs(baixo[i]) * tamanho[i] for i in range(3)):
                    continue
                vertices = []
                for s, t in ((0, 0), (0, 1), (1, 1), (1, 0)):
                    ponto = tuple(canto[i] + (inicio[i] + lado[i] * s + baixo[i] * t) * tamanho[i] for i in range(3))
                    for pivo, rotacao in giros:
                        ponto = gira(ponto, pivo, rotacao)
                    posicao = zip((-ponto[0], 24 - ponto[1], ponto[2]), ORIGEM[parte], escala)
                    vertices += [*((a - b) * e / 16 for a, b, e in posicao), (u + s * du + desvio * largura) / largura / largura_total, (v + t * dv) / altura]
                saida.setdefault(parte, []).append([round(n, 5) for n in vertices])
    return saida


def grava(caminho, dados):
    caminho.parent.mkdir(parents=True, exist_ok=True)
    caminho.write_text(json.dumps(dados, separators=(',', ':')) + '\n', encoding='utf-8')


for armadura, dados in ARMADURAS.items():
    texturas = [Image.open(SCORCHED / f'textures/armor/{nome}.png').convert('RGBA') for nome, _ in dados['modelos']]
    lado = max(t.width for t in texturas)
    folha = Image.new('RGBA', (lado * len(texturas), lado))
    partes = {}
    for i, (nome, usadas) in enumerate(dados['modelos']):
        folha.paste(texturas[i].resize((lado, lado), Image.Resampling.NEAREST), (i * lado, 0))
        partes |= quadrilateros(nome, usadas, i, len(texturas), dados)
    for area in dados.get('furos', ()):
        tampa(folha, area)
    destino = ASSETS / f'textures/entity/armor/{armadura}.png'
    destino.parent.mkdir(parents=True, exist_ok=True)
    # O jogo desenha estes pontos inteiros no mundo, mas a tela do inventário deixaria o fundo passar por eles.
    folha.putalpha(folha.getchannel('A').point(lambda opaco: 255 if opaco >= CORTE else 0))
    folha.save(destino)
    grava(ASSETS / f'armor/{armadura}.json', partes)

    for peca, icone in zip(PECAS, dados['icones']):
        item = f'{armadura}_{peca}'
        Image.open(SCORCHED / f'textures/item/{icone}.png').convert('RGBA').save(ASSETS / f'textures/item/{item}.png')
        grava(ASSETS / f'models/item/{item}.json', {'parent': 'minecraft:item/generated', 'textures': {'layer0': f'servidorsurvival:item/{item}'}})
        grava(ASSETS / f'items/{item}.json', {'model': {'type': 'minecraft:model', 'model': f'servidorsurvival:item/{item}'}})
    print(armadura, {parte: len(quads) for parte, quads in partes.items()})
