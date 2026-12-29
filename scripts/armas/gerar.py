"""Gera os modelos, texturas e sons das armas de fogo a partir dos repositórios dos mods originais.

Uso: python scripts/armas/gerar.py <repo do Scorched Guns 2> <repo do Create: Gunsmithing>
Precisa de Pillow e do ffmpeg: o jogo só dá distância e direção a sons de um canal.
"""
import colorsys
import json
import math
import subprocess
import sys
from pathlib import Path

from PIL import Image

SCORCHED = Path(sys.argv[1]) / 'src/main/resources/assets/scguns'
GUNSMITHING = Path(sys.argv[2]) / 'src/main/resources/assets/cgs'
ASSETS = Path(__file__).resolve().parents[2] / 'src/main/resources/assets/servidorsurvival'
FERRO = [(34, 31, 32), (72, 68, 69), (108, 103, 103), (148, 142, 140), (182, 175, 172)]
MADEIRA = [(33, 20, 15), (62, 36, 24), (90, 53, 34), (116, 71, 45), (142, 92, 61)]
NETHERITE = [(22, 18, 20), (45, 38, 41), (71, 61, 65), (99, 86, 91), (138, 122, 127)]
BRACOS = ('right_arm', 'left_arm')

ARMAS = {
    'hand_cannon': dict(
        geo=SCORCHED / 'geo/item/gun/handcannon.geo.json',
        textura=SCORCHED / 'textures/animated/gun/handcannon.png',
        animacao=SCORCHED / 'animations/item/handcannon.animation.json',
        fora=('flash', 'weighted_stock', 'wooden_stock', 'light_stock'),
        corpo=('gun_body', 'gun_body2'), soltas=('ram', 'ball'), quadros=20,
        display=dict(mao=[0, 4, 1], olho=[-1.5, 7.5, 0], escala=1.15, tela=([30, 135, 0], [0.5, 3.5, 0], 1.5))),
    'long_flintlock': dict(
        geo=GUNSMITHING / 'geo/weapons/flintlock.geo.json',
        textura=GUNSMITHING / 'textures/weapons/flintlock/flintlock.png',
        animacao=GUNSMITHING / 'animations/weapons/flintlock.animation.json',
        fora=('scope', 'long_blunderbuss', 'blunderbuss', 'muzzle', 'grenade', 'melee', 'axe', 'multi_shot'),
        corpo=('model', 'gun_arm'), soltas=('ammo',), quadros=16,
        display=dict(mao=[0, -3.5, -8.5], olho=[0, -1.75, -2.75], escala=1, tela=([30, 135, 0], [0, 0, 0], .8))),
    'brass_shotgun': dict(
        geo=GUNSMITHING / 'geo/weapons/shotgun.geo.json',
        textura=GUNSMITHING / 'textures/weapons/shotgun/shotgun.png',
        animacao=GUNSMITHING / 'animations/weapons/shotgun.animation.json',
        fora=('muzzle_flash', 'long_barrels', 'spread', 'drum', 'pump'),
        corpo=('model',), soltas=('ammo',), quadros=16,
        display=dict(mao=[0, -4, -7.5], olho=[-0.5, -0.5, -1.5], escala=1, tela=([30, 135, 0], [0, 0, 0], 1.05))),
    'iron_gatling': dict(
        geo=SCORCHED / 'geo/item/gun/gattaler.geo.json',
        textura=SCORCHED / 'textures/animated/gun/gattaler.png',
        animacao=SCORCHED / 'animations/item/gattaler.animation.json',
        fora=(), corpo=('gun_body', 'gun_body2'), soltas=(), quadros=20, giro='cylinder_magazine',
        display=dict(mao=[0, 2.5, -3], olho=[0, 1.5, 0], escala=1.1, tela=([30, 135, 0], [0, 0, 0], 1))),
}
QUADROS_GIRO = 8
SONS = {
    'hand_cannon_fire': [SCORCHED / 'sounds/item/cannon/fire.ogg'],
    'hand_cannon_reload': [SCORCHED / 'sounds/item/cannon/reload.ogg'],
    'long_flintlock_fire': sorted((GUNSMITHING / 'sounds/gun/flintlock/fire').glob('*.ogg')),
    'long_flintlock_reload': [GUNSMITHING / 'sounds/gun/flintlock/reload/ramrod.ogg'],
    'long_flintlock_ready': [GUNSMITHING / 'sounds/gun/flintlock/reload/cock.ogg'],
    'brass_shotgun_fire': sorted((GUNSMITHING / 'sounds/gun/shotgun/fire').glob('*.ogg')),
    'brass_shotgun_open': [GUNSMITHING / 'sounds/gun/shotgun/reload/open.ogg'],
    'brass_shotgun_reload': [GUNSMITHING / 'sounds/gun/shotgun/reload/round_in.ogg'],
    'brass_shotgun_ready': [GUNSMITHING / 'sounds/gun/shotgun/reload/close.ogg'],
    'iron_gatling_fire': sorted((GUNSMITHING / 'sounds/gun/gatling/fire').glob('*.ogg')),
    'iron_gatling_open': [GUNSMITHING / 'sounds/gun/gatling/reload/reload_mag_out.ogg'],
    'iron_gatling_ready': [GUNSMITHING / 'sounds/gun/gatling/reload/reload_mag_in.ogg'],
}
BALAS = {'light_bullet': 'compact_advanced_round', 'medium_bullet': 'gibbs_round', 'shotgun_bullet': 'shotgun_shell'}
ICONES = {'tiro_perfurante': 'gibbs_round', 'granada': 'grenade', 'chumbo_grosso': 'buckshot', 'cortina_de_fumaca': 'gas_grenade',
          'bala_de_canhao': 'shotball', 'bombardeio': 'shotball'}


def vezes(a, b):
    return [[sum(a[i][k] * b[k][j] for k in range(3)) for j in range(3)] for i in range(3)]


def aplica(m, p):
    return [sum(m[i][k] * p[k] for k in range(3)) for i in range(3)]


def matriz(x, y, z):
    """Gira em x, depois em y e por fim em z, como o GeckoLib e o modelo do jogo."""
    (cx, sx), (cy, sy), (cz, sz) = [(math.cos(math.radians(a)), math.sin(math.radians(a))) for a in (x, y, z)]
    rx = [[1, 0, 0], [0, cx, -sx], [0, sx, cx]]
    ry = [[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]]
    rz = [[cz, -sz, 0], [sz, cz, 0], [0, 0, 1]]
    return vezes(rz, vezes(ry, rx))


def angulos(m):
    y = math.asin(max(-1, min(1, -m[2][0])))
    if abs(m[2][0]) > .999999:
        return [math.degrees(math.atan2(-m[1][2], m[1][1])), math.degrees(y), 0]
    return [math.degrees(a) for a in (math.atan2(m[2][1], m[2][2]), y, math.atan2(m[1][0], m[0][0]))]


def valor(trilha, instante, padrao):
    if trilha is None:
        return padrao
    if isinstance(trilha, (int, float)):
        return [trilha] * 3
    if isinstance(trilha, list):
        return trilha
    if 'vector' in trilha:
        return trilha['vector']
    chaves = sorted((float(k), v if isinstance(v, list) else v.get('vector') or v.get('post')) for k, v in trilha.items())
    if instante <= chaves[0][0]:
        return chaves[0][1]
    for (t0, a), (t1, b) in zip(chaves, chaves[1:]):
        if instante <= t1:
            f = (instante - t0) / (t1 - t0)
            return [a[i] + (b[i] - a[i]) * f for i in range(3)]
    return chaves[-1][1]


class Arma:
    def __init__(self, dados):
        self.dados = dados
        geo = json.loads(dados['geo'].read_text(encoding='utf-8'))['minecraft:geometry'][0]
        self.largura, self.altura = geo['description']['texture_width'], geo['description']['texture_height']
        self.ossos = {o['name']: o for o in geo['bones']}
        self.animacoes = json.loads(dados['animacao'].read_text(encoding='utf-8'))['animations']
        self.duracao = self.animacoes['reload']['animation_length']

    def cadeia(self, osso):
        while osso:
            yield osso
            osso = self.ossos.get(osso.get('parent'))

    def visivel(self, osso):
        nomes = [o['name'] for o in self.cadeia(osso)]
        return osso['name'] not in BRACOS and not any(n.startswith(p) for n in nomes for p in self.dados['fora'])

    def pose(self, osso, nome_animacao, instante):
        animacao = self.animacoes.get(nome_animacao, {}).get('bones', {}) if nome_animacao else {}
        trilhas = {} if osso['name'] in self.dados['corpo'] or osso['name'].endswith('_anim') else animacao.get(osso['name'], {})
        return (valor(trilhas.get('rotation'), instante, [0, 0, 0]), valor(trilhas.get('position'), instante, [0, 0, 0]),
                valor(trilhas.get('scale'), instante, [1, 1, 1]))

    def elementos(self, nomes, nome_animacao=None, instante=0, giro=0):
        saida = []
        for nome in nomes:
            cadeia = list(self.cadeia(self.ossos[nome]))
            poses = [self.pose(o, nome_animacao, instante) for o in cadeia]
            if any(max(escala) < .05 for _, _, escala in poses):
                continue
            for cubo in self.ossos[nome].get('cubes', []):
                saida.append(self.elemento(cubo, cadeia, poses, giro))
        return saida

    def elemento(self, cubo, cadeia, poses, giro):
        o, s, folga = cubo['origin'], cubo['size'], cubo.get('inflate', 0)
        meio = [s[i] / 2 + folga for i in range(3)]
        centro = [-(o[0] + s[0] / 2), o[1] + s[1] / 2, o[2] + s[2] / 2]
        total = matriz(0, 0, 0)
        passos = [(cubo.get('pivot', [0, 0, 0]), cubo.get('rotation', [0, 0, 0]), [0, 0, 0], [1, 1, 1])]
        for osso, (rotacao, posicao, escala) in zip(cadeia, poses):
            base = osso.get('rotation', [0, 0, 0])
            soma = [base[i] + rotacao[i] for i in range(3)]
            if giro and osso['name'] == self.dados.get('giro'):
                soma[2] += giro
            passos.append((osso.get('pivot', [0, 0, 0]), soma, posicao, escala))
        for pivo, r, desloca, escala in passos:
            p = [-pivo[0], pivo[1], pivo[2]]
            m = matriz(-r[0], -r[1], r[2])
            perto = aplica(m, [(centro[i] - p[i]) * escala[i] for i in range(3)])
            centro = [perto[0] + p[0] - desloca[0], perto[1] + p[1] + desloca[1], perto[2] + p[2] + desloca[2]]
            meio = [meio[i] * escala[i] for i in range(3)]
            total = vezes(m, total)
        centro = [c + 8 for c in centro]
        elemento = {'from': [round(centro[i] - meio[i], 4) for i in range(3)], 'to': [round(centro[i] + meio[i], 4) for i in range(3)]}
        x, y, z = [round(a, 3) + 0 for a in angulos(total)]
        if x or y or z:
            elemento['rotation'] = {'origin': [round(c, 4) for c in centro], 'x': x, 'y': y, 'z': z}
        elemento['faces'] = self.faces(cubo)
        return elemento

    def faces(self, cubo):
        uv, faces = cubo['uv'], {}
        if isinstance(uv, list):
            w, h, d = [math.floor(x) for x in cubo['size']]
            u, v = uv
            faces = {'east': (u, v + d, d, h), 'west': (u + d + w, v + d, d, h), 'up': (u + d + w, v + d, -w, -d),
                     'down': (u + d + 2 * w, v, -w, d), 'south': (u + 2 * d + w, v + d, w, h), 'north': (u + d, v + d, w, h)}
            if cubo.get('mirror'):
                faces = {k: (a + w_, b, -w_, h_) for k, (a, b, w_, h_) in faces.items()}
                faces['east'], faces['west'] = faces['west'], faces['east']
        else:
            for nome, face in uv.items():
                (a, b), (w, h) = face['uv'], face['uv_size']
                faces[nome] = (a + w, b + h, -w, -h) if nome in ('up', 'down') else (a, b, w, h)
        return {nome: {'uv': [round(x, 4) for x in (a * 16 / self.largura, b * 16 / self.altura, (a + w) * 16 / self.largura, (b + h) * 16 / self.altura)],
                       'texture': '#0'} for nome, (a, b, w, h) in faces.items()}


def grava(caminho, dados):
    caminho.parent.mkdir(parents=True, exist_ok=True)
    caminho.write_text(json.dumps(dados, separators=(',', ':')) + '\n', encoding='utf-8')


def luz(cor, rampa):
    t = min(max((.3 * cor[0] + .59 * cor[1] + .11 * cor[2]) / 255 * 1.15 - .08, 0), .999) * (len(rampa) - 1)
    i, f = int(t), t % 1
    return tuple(round(rampa[i][k] * (1 - f) + rampa[i + 1][k] * f) for k in range(3))


def pinta(imagem, escolhe):
    imagem = imagem.copy()
    pixels = imagem.load()
    for y in range(imagem.height):
        for x in range(imagem.width):
            r, g, b, a = pixels[x, y]
            rampa = escolhe(x, y, *colorsys.rgb_to_hsv(r / 255, g / 255, b / 255)) if a else None
            if rampa:
                pixels[x, y] = luz((r, g, b), rampa) + (a,)
    return imagem


def cobre(h, s, v):
    return s > .3 and v > .3 and (h < .14 or h > .96)


def regioes(arma, nomes, imagem):
    kx, ky = imagem.width / arma.largura, imagem.height / arma.altura
    pontos = set()
    for elemento in arma.elementos(nomes):
        for face in elemento['faces'].values():
            u0, v0, u1, v1 = [face['uv'][i] / 16 * (arma.largura * kx if i % 2 == 0 else arma.altura * ky) for i in range(4)]
            pontos |= {(x, y) for x in range(math.floor(min(u0, u1)), math.ceil(max(u0, u1)))
                       for y in range(math.floor(min(v0, v1)), math.ceil(max(v0, v1)))}
    return pontos


def texturas(nome, arma):
    imagem = Image.open(arma.dados['textura']).convert('RGBA')
    if nome == 'iron_gatling':
        canos = regioes(arma, [arma.dados['giro']], imagem)
        comum = pinta(imagem, lambda x, y, h, s, v: (FERRO if (x, y) in canos else MADEIRA) if cobre(h, s, v) else None)
        netherite = pinta(imagem, lambda x, y, h, s, v: (NETHERITE if (x, y) in canos else MADEIRA) if cobre(h, s, v) else NETHERITE)
        return comum, netherite
    return imagem, pinta(imagem, lambda x, y, h, s, v: NETHERITE if s < .22 or h > .09 and v > .52 and s > .3 else None)


def display(d):
    escala, (rotacao, posicao, tamanho) = d['escala'], d['tela']
    fora, dentro = ({'translation': d[vista], 'scale': [escala] * 3} for vista in ('mao', 'olho'))
    return {'thirdperson_righthand': fora, 'thirdperson_lefthand': fora, 'firstperson_righthand': dentro, 'firstperson_lefthand': dentro,
            'ground': {'translation': [0, 3, 0], 'scale': [.6] * 3},
            'gui': {'rotation': rotacao, 'translation': posicao, 'scale': [tamanho] * 3},
            'fixed': {'rotation': [0, 90, 0], 'translation': [posicao[0], posicao[1], 0], 'scale': [tamanho * 1.1] * 3}}


def modelo(prefixo, nome):
    if nome is None:
        return {'type': 'minecraft:empty'}
    return {'type': 'minecraft:model', 'model': f'servidorsurvival:item/firearm/{prefixo}{nome}'}


def faixas(propriedade, entradas, inicial):
    return {'type': 'minecraft:range_dispatch', 'property': f'servidorsurvival:{propriedade}', 'fallback': inicial,
            'entries': [{'threshold': round(t, 4), 'model': m} for t, m in entradas]}


def cabe(elemento):
    """O jogo recusa peças fora desta faixa. Só o cartucho jogado longe na recarga chega lá."""
    return all(-16 <= v <= 32 for v in elemento['from'] + elemento['to'])


def gera(nome, dados):
    arma = Arma(dados)
    visiveis = [n for n, o in arma.ossos.items() if arma.visivel(o) and o.get('cubes')]
    animados = {n for n in arma.animacoes['reload']['bones'] if n not in dados['corpo'] and n not in BRACOS and not n.endswith('_anim')}
    giram = [n for n in visiveis if dados.get('giro') in [o['name'] for o in arma.cadeia(arma.ossos[n])]]
    movem = [n for n in visiveis if n not in giram and animados & {o['name'] for o in arma.cadeia(arma.ossos[n])}]
    fixos = [n for n in visiveis if n not in giram and n not in movem]
    soltas = [n for n in movem if set(dados['soltas']) & {o['name'] for o in arma.cadeia(arma.ossos[n])}]
    presos = [n for n in movem if n not in soltas]
    pasta = ASSETS / 'models/item/firearm'
    gerados, conhecidos = {}, {}

    def quadro(sufixo, elementos):
        if sufixo.startswith('reload'):
            elementos = [e for e in elementos if cabe(e)]
        if not elementos:
            return None
        chave = json.dumps(elementos)
        if chave not in conhecidos:
            conhecidos[chave] = f'{nome}/{sufixo}'
            gerados[f'{nome}/{sufixo}'] = elementos
        return conhecidos[chave]

    corpo = quadro('body', arma.elementos(fixos))
    pronta = quadro('ready', arma.elementos(presos)) if presos else None
    vazia = quadro('empty', arma.elementos(presos, 'empty' if 'empty' in arma.animacoes else None)) if presos else None
    passos = [(2 + i / dados['quadros'], quadro(f'reload_{i}', arma.elementos(movem, 'reload', arma.duracao * (i + .5) / dados['quadros'])))
              for i in range(dados['quadros'])] if movem else []
    voltas = [(i / QUADROS_GIRO, quadro(f'spin_{i}', arma.elementos(giram, None, 0, 360 / QUADROS_GIRO * i))) for i in range(QUADROS_GIRO)] if giram else []

    for elementos in gerados.values():
        for e in elementos:
            assert cabe(e), (nome, e)

    comum, netherite = texturas(nome, arma)
    for variante, imagem in ((nome, comum), (f'netherite_{nome}', netherite)):
        destino = ASSETS / f'textures/item/firearm/{variante}.png'
        destino.parent.mkdir(parents=True, exist_ok=True)
        imagem.save(destino)
        textura = {'0': f'servidorsurvival:item/firearm/{variante}', 'particle': f'servidorsurvival:item/firearm/{variante}'}
        for arquivo, elementos in gerados.items():
            if variante == nome:
                grava(pasta / f'{arquivo}.json', {'textures': textura, 'display': display(dados['display']), 'elements': elementos})
            else:
                grava(pasta / f'netherite_{arquivo}.json', {'parent': f'servidorsurvival:item/firearm/{arquivo}', 'textures': textura})
        prefixo = '' if variante == nome else 'netherite_'
        partes = [modelo(prefixo, corpo)]
        if passos:
            partes.append(faixas('firearm_reload', [(1, modelo(prefixo, vazia))] + [(t, modelo(prefixo, q)) for t, q in passos], modelo(prefixo, pronta)))
        if voltas:
            partes.append(faixas('firearm_spin', [(t, modelo(prefixo, q)) for t, q in voltas], modelo(prefixo, voltas[0][1])))
        grava(ASSETS / f'items/{variante}.json', {'model': {'type': 'minecraft:composite', 'models': partes}})
    print(nome, 'fixos', fixos, 'presos', presos, 'soltas', soltas, 'giram', giram, 'modelos', len(gerados))


def textura_de_item(nome):
    return Image.open(next((SCORCHED / 'textures/item').rglob(f'{nome}.png'))).convert('RGBA')


def balas():
    for nome, origem in BALAS.items():
        textura_de_item(origem).save(ASSETS / f'textures/item/{nome}.png')
        grava(ASSETS / f'models/item/{nome}.json', {'parent': 'minecraft:item/generated', 'textures': {'layer0': f'servidorsurvival:item/{nome}'}})
        grava(ASSETS / f'items/{nome}.json', {'model': {'type': 'minecraft:model', 'model': f'servidorsurvival:item/{nome}'}})


def icones():
    pasta = ASSETS / 'textures/spell'
    pasta.mkdir(parents=True, exist_ok=True)
    for nome, origem in ICONES.items():
        figura = textura_de_item(origem)
        if nome == 'bombardeio':
            pequena, figura = figura.crop(figura.getbbox()).resize((7, 7), Image.Resampling.BOX), Image.new('RGBA', (16, 16))
            for x, y in ((0, 0), (9, 3), (3, 9)):
                figura.alpha_composite(pequena, (x, y))
        figura.save(pasta / f'{nome}.png')


def sons():
    registro = {}
    for nome, arquivos in SONS.items():
        assert arquivos, nome
        lista = []
        for i, arquivo in enumerate(arquivos):
            destino = ASSETS / f'sounds/firearm/{nome}_{i}.ogg'
            destino.parent.mkdir(parents=True, exist_ok=True)
            subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-i', str(arquivo), '-ac', '1', '-map_metadata', '-1', str(destino)], check=True)
            lista.append(f'servidorsurvival:firearm/{nome}_{i}')
        registro[f'firearm.{nome}'] = {'subtitle': f'subtitles.servidorsurvival.{nome.rsplit("_", 1)[1]}', 'sounds': lista}
    (ASSETS / 'sounds.json').write_text(json.dumps(registro, indent='\t') + '\n', encoding='utf-8')


if __name__ == '__main__':
    for nome, dados in ARMAS.items():
        gera(nome, dados)
    balas()
    icones()
    sons()
