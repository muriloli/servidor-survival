"""Gera prototipos/equipamentos/index.html. Uso: python -I gera.py <pasta com o Pillow>

Antes, rode o EquipmentSurveyClientGameTest duas vezes, que é ele que exporta os números, as receitas e as fotos:
- com os mods de RPG, o Arsenal e o Armory (build/mods-rpg-completo), na pasta par-EquipmentSurveyClientGameTest-rpg;
- com os mods de RPG, o Twilight e o Mowzie's Mobs, na pasta par-EquipmentSurveyClientGameTest-mundo-rpg.
"""
import base64
import io
import json
import sys
from pathlib import Path

sys.path[:0] = [str(Path(__file__).parent), sys.argv[1]]

from PIL import Image  # noqa: E402

import dados as d  # noqa: E402

SAIDA = d.RAIZ / 'prototipos/equipamentos/index.html'
FOTOS = d.JOGO / 'screenshots'
FUNDO = (255, 0, 255)
CELULA, MARGEM, LADO = 96, 16, 64

BAUS = {
    ('weapons', 0): 'mina abandonada, iglu, naufrágio, corredores das câmaras do desafio',
    ('weapons', 1): 'pirâmide do deserto, templo da selva, posto de saqueadores, mansão, masmorra, fortaleza do portal do End, câmaras do desafio',
    ('weapons', 2): 'fortaleza do Nether, ruína submarina grande, cofres raros das câmaras do desafio, Warden',
    ('weapons', 3): 'tesouro do bastião, prêmio único das câmaras do desafio, Wither',
    ('weapons', 4): 'cidade do End e Dragão do End',
    ('armors', 1): 'pirâmide do deserto, templo da selva, posto de saqueadores, mansão, naufrágio, câmaras do desafio',
    ('armors', 2): 'tesouro do bastião, cidade ancestral, biblioteca da fortaleza do portal do End, cofres raros das câmaras do desafio, Warden',
    ('armors', 3): 'Wither',
    ('weapons', 5): 'Hidra, Ur-Ghast, Yeti Alfa, Rainha da Neve, Wither, cidade do End, Dragão do End',
    ('armors', 5): 'Hidra, Ur-Ghast, Yeti Alfa, Rainha da Neve, Wither, cidade do End, Dragão do End',
}
NOMES_TAG = {
    '#minecraft:wool': ('minecraft:white_wool', 'Lã (qualquer cor)'),
    '#minecraft:planks': ('minecraft:oak_planks', 'Tábuas'),
    '#minecraft:netherite_tool_materials': ('minecraft:netherite_ingot', None),
    '#minecraft:stone_tool_materials': ('minecraft:cobblestone', None),
    '#minecraft:logs_that_burn': ('minecraft:oak_log', 'Tronco'),
}
BONUS = [
    ('minecraft:attack_damage', 'dano'), ('ranged_weapon:damage', 'dano à distância'), ('minecraft:attack_speed', 'velocidade de ataque'),
    ('ranged_weapon:haste', 'rapidez'), ('spell_power:healing', 'cura'), ('spell_power:fire', 'fogo'), ('spell_power:frost', 'gelo'),
    ('spell_power:arcane', 'arcano'), ('spell_power:haste', 'conjuração'), ('spell_power:critical_chance', 'chance de crítico'),
    ('spell_power:critical_damage', 'dano crítico'), ('spell_engine:evasion_chance', 'esquiva'), ('minecraft:knockback_resistance', 'contra empurrão'),
]

icones, usados = {}, {}
lugares = json.loads((d.JOGO / 'icones.json').read_text('utf-8'))
paginas = {}
receita_de = {}

for r in d.receitas.values():
    saida = r.get('result')
    saida = saida.get('id') if isinstance(saida, dict) else saida
    copia = saida in r.get('key', {}).values()
    # O Armory aceita como base a peça comum ou a de netherite: vale a mais barata.
    mais_cara = saida in receita_de and 'netherite' in r.get('base', '')
    if saida and saida.split(':')[0] in d.MODS and not copia and not mais_cara:
        receita_de[saida] = r


def foto(padrao):
    return Image.open(next(FOTOS.glob(f'*_{padrao}.png'))).convert('RGB')


def sem_fundo(imagem):
    imagem = imagem.convert('RGBA')
    imagem.putdata([(0, 0, 0, 0) if p[0] > 235 and p[1] < 25 and p[2] > 235 else p for p in imagem.getdata()])
    return imagem


def embutir(imagem, **opcoes):
    saida = io.BytesIO()
    imagem.save(saida, 'WEBP', **opcoes)
    return 'data:image/webp;base64,' + base64.b64encode(saida.getvalue()).decode()


def icone(item):
    if item not in icones:
        pagina, coluna, linha = lugares[item]
        if pagina not in paginas:
            paginas[pagina] = foto(f'itens-{pagina}')
        x, y = coluna * CELULA + MARGEM, linha * CELULA + MARGEM
        icones[item] = embutir(sem_fundo(paginas[pagina].crop((x, y, x + LADO, y + LADO))), lossless=True)
    return item


def retrato(conjunto):
    lados = []
    for lado in ('frente', 'costas'):
        imagem = foto(f'conjunto-{conjunto.replace(":", ".")}-{lado}')
        meio = imagem.width // 2
        imagem = sem_fundo(imagem.crop((meio - 330, 0, meio + 330, imagem.height)))
        lados.append(embutir(imagem.resize((220, 360), Image.LANCZOS), quality=88))
    return lados


def ingrediente(bruto):
    if isinstance(bruto, list):
        bruto = bruto[0]
    item, rotulo = NOMES_TAG.get(bruto, (bruto, None))
    usados[icone(item)] = rotulo or d.nome(item)
    return item


def receita(item):
    r = receita_de.get(item)
    if not r:
        return None
    if r['type'].endswith('smithing_transform'):
        return {'mesa': 'Mesa de ferraria', 'grade': [ingrediente(r[k]) for k in ('template', 'base', 'addition')], 'colunas': 3}
    if 'pattern' in r:
        linhas = r['pattern']
        return {'mesa': 'Bancada', 'grade': [ingrediente(r['key'][c]) if c != ' ' else None for linha in linhas for c in linha], 'colunas': len(linhas[0])}
    return {'mesa': 'Bancada, em qualquer ordem', 'grade': [ingrediente(i) for i in r['ingredients']], 'colunas': 3}


def custo(item, soma=None):
    """Materiais desde o começo: a peça de netherite inclui a de diamante de que ela parte."""
    soma = {} if soma is None else soma
    passo = receita(item)
    for parte in passo['grade'] if passo else []:
        if parte and parte in receita_de:
            custo(parte, soma)
        elif parte:
            soma[parte] = soma.get(parte, 0) + 1
    return soma


def lista(soma):
    return sorted(soma.items(), key=lambda par: -par[1])


VENDAS = {}
for caminho, troca in d.de_todos(r'data/\w+/villager_trade/.*\.json'):
    espaco, quem, nivel = caminho.split('/')[1], caminho.split('/')[3], caminho.split('/')[4]
    if troca['gives']['id'] in d.itens:
        profissao = d.textos[f'entity.minecraft.villager.{espaco}.{quem}']
        encantado = ', já encantado' if 'given_item_modifiers' in troca else ''
        VENDAS[troca['gives']['id']] = f'{profissao} nível {nivel}, por {int(troca["wants"].get("count", 1))} esmeraldas{encantado}'


def origens(item):
    if item.startswith('armory_rpgs:'):
        return [f'O modelo e os cristais vêm de: {BAUS["armors", 5]}']
    fontes = [f'Achado em: {onde}' for (tipo, n), onde in BAUS.items() if item in d.tags.get(f'rpg_series:loot_tier/tier_{n}_{tipo}', [])]
    if item in d.tags.get('rpg_series:loot_theme/golden_weapon', []):
        fontes.append('Achado em: portal em ruínas')
    if item in VENDAS:
        fontes.append(f'Vila: {VENDAS[item]}')
    return fontes


def bonus(conjunto):
    mods = d.modificadores(d.pecas_de(conjunto))
    textos = []
    for atributo, rotulo in BONUS:
        fixo = sum(v for o, v in mods.get(atributo, []) if o == 'add_value')
        parte = sum(v for o, v in mods.get(atributo, []) if o != 'add_value')
        if fixo:
            textos.append(f'+{fixo * 100:.0f}% {rotulo}' if 'knockback' in atributo else f'+{fixo:g} {rotulo}')
        if parte:
            textos.append(f'+{parte * 100:.0f}% {rotulo}')
    if any('fogo' in t for t in textos) and any('gelo' in t for t in textos):
        textos = [t for t in textos if 'gelo' not in t and 'arcano' not in t]
        textos = [t.replace('fogo', 'fogo, gelo e arcano') for t in textos]
    return textos


def melhor(classe, conjunto, arma):
    f = d.forca(arma, conjunto, classe == 'ladino')
    return f['cura'] if classe == 'curandeiro' else f['dps']


def armas_da(classe, espaco, tipos):
    return [a for a in d.armas(espaco, tipos) if d.SEM_ORIGEM not in a]


EFEITOS = {
    'rampaging_melee': 'Matar aumenta o seu dano por um tempo, acumulando', 'rampaging_ranged': 'Matar aumenta o seu dano por um tempo, acumulando',
    'rampaging_spell': 'Matar aumenta a sua chance de crítico por um tempo, acumulando', 'exploding_melee': 'Chance de explodir o alvo em fogo',
    'radiance_melee': 'Chance de curar você e os aliados perto', 'radiance_ranged': 'Chance de curar você e os aliados perto',
    'radiance_spell': 'Chance de curar você e os aliados perto', 'cooldown_shot_spell': 'Crítico pode zerar as recargas das magias',
    'chain_reaction_spell': 'Crítico solta um projétil em cadeia', 'flame_cloud_spell': 'Chance de incendiar a área do alvo',
    'flame_cloud_melee': 'Chance de incendiar a área do alvo', 'flame_cloud_ranged': 'Chance de incendiar a área do alvo',
    'leeching_spell': 'Matar cura você', 'leeching_melee': 'Matar cura você', 'shockwave_area_spell': 'Magias de recarga longa soltam ondas de choque',
    'frost_cloud_spell': 'Chance de congelar a área do alvo', 'guardian_heal': 'Curar quem tem menos de metade da vida dá um escudo',
    'cooldown_heal': 'Curar quem tem menos de metade da vida pode zerar as recargas', 'slowing_melee': 'Chance de deixar o alvo lento',
    'stunning_melee': 'Chance de atordoar', 'sundering_melee': 'Chance de reduzir a armadura do alvo', 'poison_cloud_melee': 'Chance de criar uma nuvem de veneno',
    'poison_cloud_ranged': 'Chance de criar uma nuvem de veneno', 'swirling_melee': 'O último golpe do combo acerta todos em volta',
    'wither_melee': 'Chance de aplicar Decomposição forte', 'wither_ranged': 'Chance de aplicar Decomposição forte',
    'shockwave_melee': 'O último golpe do combo solta uma onda de choque', 'guarding_strike_melee': 'Matar reduz o dano que você e os aliados levam',
    'bonus_shot_ranged': 'Chance de atirar mais uma flecha', 'spiked_shield': 'Bloquear pode ferir o atacante', 'guarding_shield': 'Bloquear pode reduzir o dano levado',
    'unyielding_shield': 'Bloquear dá dureza e resistência a empurrão',
}


def descricao(magia):
    return EFEITOS[magia.split(':')[1]]


def escudo(item):
    dado = d.itens[item]
    return {
        'id': icone(item), 'nome': d.nome(item), 'vida': dado['values'].get('offhand', {}).get('minecraft:max_health', 20) - 20, 'receita': receita(item),
        'efeitos': efeitos(item), 'novo': item.startswith('arsenal:'), 'custo': lista(custo(item)), 'origens': origens(item), 'durabilidade': dado['components'].get('minecraft:max_damage', 0),
    }


ESCOLAS = {'fire': ('fire_robe', 'scarlet', 'smouldering'), 'frost': ('frost_robe', 'glacier', 'rimeweave'), 'arcane': ('arcane_robe', 'astral', 'tempest')}


CONFIG = d.RAIZ / 'src/main/resources/defaults'
CORPO, LONGE = ('minecraft:attack_damage', 'minecraft:attack_speed'), ('ranged_weapon:damage', 'ranged_weapon:haste')
PRINCIPAIS = {
    'guerreiro': CORPO, 'pesado': CORPO, 'ladino': CORPO, 'arqueiro': LONGE, 'atirador': LONGE, 'mago': ('spell_power:fire', 'spell_power:haste'),
    'curandeiro': ('spell_power:healing', 'spell_power:haste'),
}
# Conjuntos do Twilight, que qualquer classe pode vestir: armadura e dureza somadas.
TWILIGHT = ('fiery', 'yeti', 'knightmetal', 'steeleaf', 'arctic', 'ironwood')
PECAS_COMUNS = ('helmet', 'chestplate', 'leggings', 'boots')


def soma_de(efeitos, atributos):
    return [sum(e['amount'] for e in efeitos if e.get('attribute') == a and e['operation'] == 'add_multiplied_base') for a in atributos]


def progresso():
    """Quanto cada classe ganha fora do equipamento: dano (ou cura) e rapidez."""
    ler = lambda arquivo: json.loads((CONFIG / arquivo).read_text('utf-8'))
    ramos, status = ler('skills.json')['nodes'], ler('statuses.json')['statuses']
    forja = max(n['bonusPercent'] for n in ler('forge.json')['levels']) / 100
    linhas = {}
    for classe in ler('classes.json')['classes']:
        atributos = PRINCIPAIS[classe['id']]
        linhas[classe['id']] = {
            'classe': soma_de(classe['effects'], atributos),
            'arvore': soma_de([e for n in ramos if n['branch'] == classe['id'] for e in n['effects']], atributos),
            'combate': soma_de([e for n in ramos if n['branch'] == 'combate' for e in n['effects']], atributos),
            'status': soma_de([{**s['effect'], 'amount': s['effect']['amount'] * s['maxLevel']} for s in status], atributos),
            'forja': [forja, 0],
        }
    return linhas


def twilight():
    itens = json.loads((d.JOGO.parent / 'par-EquipmentSurveyClientGameTest-mundo-rpg/equipamentos.json').read_text('utf-8'))['items']
    saida = []
    for nome in TWILIGHT:
        pecas = [v for p in PECAS_COMUNS for v in itens[f'twilightforest:{nome}_{p}']['values'].values()]
        armadura, dureza = (sum(p.get(f'minecraft:{a}', 0) for p in pecas) for a in ('armor', 'armor_toughness'))
        saida.append({'id': nome, 'armadura': armadura, 'dureza': dureza, 'resiste': d.aguenta(armadura, dureza)})
    return sorted(saida, key=lambda c: -c['resiste'])


def montar():
    classes = []
    for classe, titulo, espaco, tipos, nomes in d.CLASSES:
        todas = armas_da(classe, espaco, tipos)
        fabricaveis = [a for a in todas if a in receita_de]
        base = [f'{espaco}:{n}' for n in nomes]
        tipos_novos, conjuntos_novos = d.NOVOS[classe]
        novos = [f'armory_rpgs:{n}' for n in conjuntos_novos]
        armaduras, armas = lote(classe, base, todas, base, fabricaveis)
        melhores, unicas = lote(classe, novos, list(d.armas('arsenal', tipos_novos)) if tipos_novos else [], base + novos, fabricaveis)
        escudos = [escudo(i) for i in d.itens if classe == 'pesado' and ('_kite_shield' in i or 'unique_shield' in i) and d.SEM_ORIGEM not in i]
        escudos.sort(key=lambda e: (-e['vida'], -e['durabilidade']))
        classes.append({'id': classe, 'nome': titulo, 'armaduras': armaduras, 'armas': armas, 'escudos': escudos, 'novas': {'armaduras': melhores, 'armas': unicas}, 'teto': teto(classe, fabricaveis, unicas, base + novos, novos)})
    return classes


def teto(classe, todas, unicas, conjuntos, novos):
    if not novos:
        return None
    arma, conjunto = max(((a, c) for a in [*todas, *(u['id'] for u in unicas)] for c in conjuntos), key=lambda par: melhor(classe, par[1], par[0]))
    return {'arma': d.nome(arma), 'conjunto': d.nome(f'{conjunto}_chest'), 'valor': melhor(classe, conjunto, arma), 'resiste': d.resistencia(conjunto)}


def efeitos(arma):
    return [descricao(m) for m in d.magias(arma) if m.startswith('arsenal:')]


def lote(classe, conjuntos, todas, vestiveis, fabricaveis):
    armaduras = []
    for conjunto in conjuntos:
        provas = [max(fabricaveis, key=lambda a: melhor(classe, None, a))]
        if classe == 'mago':
            escolas = [e for e, marcas in ESCOLAS.items() if any(m in conjunto for m in marcas)] or list(ESCOLAS)
            provas = [f'wizards:staff_netherite_{e}' for e in escolas]
        ataque = sum(melhor(classe, conjunto, a) / melhor(classe, None, a) for a in provas) / len(provas)
        mods = d.modificadores(d.pecas_de(conjunto))
        pecas = [f'{conjunto}_{p}' for p in d.PECAS]
        total = {}
        for peca in pecas:
            custo(peca, total)
        resiste = d.resistencia(conjunto)
        armaduras.append({
            'id': conjunto, 'nome': d.nome(f'{conjunto}_chest'), 'fotos': retrato(conjunto), 'armadura': d.valor(mods, 'minecraft:armor'),
            'dureza': d.valor(mods, 'minecraft:armor_toughness'), 'bonus': bonus(conjunto), 'resiste': resiste, 'ataque': ataque, 'indice': resiste * ataque,
            'durabilidade': d.itens[pecas[1]]['components']['minecraft:max_damage'], 'custo': lista(total), 'origens': origens(pecas[1]),
            'pecas': [{'id': icone(p), 'nome': d.nome(p), 'receita': receita(p)} for p in pecas],
        })
    armaduras.sort(key=lambda a: -a['indice'])
    armas = []
    for arma in todas:
        solta = d.forca(arma, None, classe == 'ladino')
        chave = 'cura' if classe == 'curandeiro' else 'dps'
        conjunto = max(vestiveis, key=lambda c: melhor(classe, c, arma))
        cheia = d.forca(arma, conjunto, classe == 'ladino')
        especial = [d.textos.get(f'spell.{m.replace(":", ".")}.name', m) for m in d.ativas(arma)]
        armas.append({
            'id': icone(arma), 'nome': d.nome(arma), 'golpe': solta.get('golpe_cura', 0) if chave == 'cura' else solta['golpe'], 'tempo': solta['tempo'],
            'valor': solta[chave], 'cheio': cheia[chave], 'dano': cheia['dps'] if chave == 'cura' else 0, 'conjunto': d.nome(f'{conjunto}_chest'), 'pico': cheia.get('pico', 0),
            'especial': especial, 'efeitos': efeitos(arma), 'receita': receita(arma), 'custo': lista(custo(arma)), 'origens': origens(arma),
            'durabilidade': d.itens[arma]['components'].get('minecraft:max_damage'),
        })
    armas.sort(key=lambda a: -a['cheio'])
    return armaduras, armas


if __name__ == '__main__':
    classes = montar()
    pronto = {'classes': classes, 'progresso': progresso(), 'twilight': twilight(), 'nomes': usados, 'icones': icones}
    modelo = (Path(__file__).parent / 'modelo.html').read_text('utf-8')
    SAIDA.parent.mkdir(parents=True, exist_ok=True)
    SAIDA.write_text(modelo.replace('/*DADOS*/', json.dumps(pronto, ensure_ascii=False, separators=(',', ':')).replace('</', '<\\/')), 'utf-8')
    print(f'{SAIDA} {SAIDA.stat().st_size // 1024} KB')
    if '--resumo' in sys.argv:
        for c in classes:
            print('#', c['nome'])
            for a in c['armaduras']:
                print(f'  {a["nome"]:36} indice {a["indice"]:.2f} resiste {a["resiste"]:.2f} ataque {a["ataque"]:.2f}', a['bonus'], [(q, usados[i]) for i, q in a['custo']], [o[:60] for o in a['origens']])
            for a in [a for a in c['armas'] if a['receita']][:4]:
                print(f'    {a["nome"]:34} {a["valor"]:.1f} -> {a["cheio"]:.1f}', [(q, usados[i]) for i, q in a['custo']], a['especial'], [o[:70] for o in a['origens']])
