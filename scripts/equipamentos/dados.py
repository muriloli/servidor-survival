"""Junta o que o EquipmentSurveyClientGameTest exportou com as magias, golpes, baús e trocas dos mods, e calcula a força de cada item."""
import glob
import json
import math
import re
import zipfile
from pathlib import Path

RAIZ = Path(__file__).resolve().parents[2]
JOGO = RAIZ / 'build/run/par-EquipmentSurveyClientGameTest-rpg'
PECAS = ('head', 'chest', 'legs', 'feet')
MODS = ('archers', 'paladins', 'rogues', 'wizards', 'servidorsurvival', 'arsenal', 'armory_rpgs')
# Sem os mods de onde vêm (Aether), estes itens existem, mas não aparecem em lugar nenhum.
SEM_ORIGEM = 'aether_'

# classe, título, mod, tipos de arma e conjuntos
CLASSES = [
    ('guerreiro', 'Guerreiro', 'rogues', ('double_axe', 'glaive'), ('warrior_armor', 'berserker_armor', 'netherite_berserker_armor')),
    ('pesado', 'Armas pesadas', 'paladins', ('claymore', 'great_hammer', 'mace'), ('paladin_armor', 'crusader_armor', 'netherite_crusader_armor')),
    ('ladino', 'Ladino', 'rogues', ('dagger', 'sickle'), ('rogue_armor', 'assassin_armor', 'netherite_assassin_armor')),
    ('arqueiro', 'Arqueiro', 'archers', ('longbow', 'shortbow', 'crossbow', 'spear'), ('archer_armor', 'ranger_armor', 'netherite_ranger_armor')),
    ('atirador', 'Atirador', 'servidorsurvival', ('hand_cannon', 'flintlock', 'shotgun', 'gatling'), ('shooter_armor', 'hunter_armor', 'brass_armor', 'exo_armor')),
    ('mago', 'Mago', 'wizards', ('staff', 'wand'), ('wizard_robe', 'fire_robe', 'frost_robe', 'arcane_robe', 'netherite_fire_robe', 'netherite_frost_robe', 'netherite_arcane_robe')),
    ('curandeiro', 'Curandeiro', 'paladins', ('holy_staff', 'wand'), ('priest_robe', 'prior_robe', 'netherite_prior_robe')),
]

# Tipos do Arsenal e conjuntos do Armory, que só vêm de saque.
NOVOS = {
    'guerreiro': (('double_axe', 'glaive', 'longsword'), ('destroyer_armor', 'onslaught_armor')),
    'pesado': (('claymore', 'hammer', 'mace'), ('justicar_armor', 'lightbringer_armor')),
    'ladino': (('dagger', 'sickle'), ('deathmantle_armor', 'slayer_armor')),
    'arqueiro': (('longbow', 'heavy_crossbow', 'spear'), ('strider_armor', 'riftstalker_armor')),
    'atirador': ((), ()),
    'mago': (('staff_damage',), ('astral_robe', 'tempest_robe', 'scarlet_robe', 'smouldering_robe', 'glacier_robe', 'rimeweave_robe')),
    'curandeiro': (('staff_heal',), ('avatar_robe', 'absolution_robe')),
}

BASES = {
    'minecraft:armor': 0, 'minecraft:armor_toughness': 0, 'minecraft:knockback_resistance': 0, 'minecraft:attack_damage': 1, 'minecraft:attack_speed': 4,
    'ranged_weapon:damage': 0, 'ranged_weapon:haste': 100, 'ranged_weapon:pull_time': 1, 'spell_engine:evasion_chance': 100, 'spell_power:haste': 100,
    'spell_power:critical_chance': 105, 'spell_power:critical_damage': 150, 'spell_power:fire': 1, 'spell_power:frost': 1, 'spell_power:arcane': 1,
    'spell_power:healing': 1,
}

# Medidos no jogo com o DamageBenchClientGameTest.
CRITICO_FLECHA = 1.35
BASE_BESTA = 0.7
CARGA_ARCANA = 1.2
ESPERA_MAGIA = 2
DUAS_MAOS = 1.2

# tiro inteiro dividido em, tiros por carga, recarga em ticks
FOGO = {'hand_cannon': (1, 1, 26), 'long_flintlock': (1, 1, 38), 'brass_shotgun': (1, 1, 42), 'iron_gatling': (6, 80, 80)}
GIRO, POR_TIRO, CLIQUE = 15, 2, 5

GOLPE_RECEBIDO = 10

dados = json.loads((JOGO / 'equipamentos.json').read_text('utf-8'))
itens, receitas, tags = dados['items'], dados['recipes'], dados['tags']
jars = [zipfile.ZipFile(p) for p in glob.glob(str(RAIZ / 'build/mods-rpg-completo/*.jar'))]


def do_mod(caminho):
    for jar in jars:
        try:
            return json.loads(jar.read(caminho))
        except KeyError:
            pass
    return {}


def de_todos(padrao):
    for jar in jars:
        for nome in jar.namelist():
            if re.fullmatch(padrao, nome):
                yield nome, json.loads(jar.read(nome))


textos = {}
indice = json.loads(Path.home().joinpath('.gradle/caches/fabric-loom/assets/indexes/26.2-32.json').read_text())
codigo = indice['objects']['minecraft/lang/pt_br.json']['hash']
textos.update(json.loads(Path.home().joinpath('.gradle/caches/fabric-loom/assets/objects', codigo[:2], codigo).read_text('utf-8')))

for _, parte in de_todos(r'assets/.*/lang/pt_br\.json'):
    textos.update(parte)


def nome(item):
    for tipo in ('item', 'block'):
        chave = f'{tipo}.{item.replace(":", ".")}'
        if chave in textos:
            return textos[chave]
    return itens[item]['name'] if item in itens else item


BONUS_DE_CONJUNTO = {}
for _, parte in de_todos(r'data/armory_rpgs/.*equipment_set/.*\.json'):
    BONUS_DE_CONJUNTO[parte['items'][0].rsplit('_', 1)[0]] = [m for b in parte['bonuses'] for m in b.get('attributes', [])]


def modificadores(pecas):
    soma = {}
    for conjunto in {item.rsplit('_', 1)[0] for item, lugar in pecas if lugar in PECAS}:
        for m in BONUS_DE_CONJUNTO.get(conjunto, []):
            soma.setdefault(m['type'], []).append((m['operation'], m['amount']))
    for item, lugar in pecas:
        for m in itens[item]['components'].get('minecraft:attribute_modifiers', []):
            aceitos = {lugar, 'any', 'hand' if lugar == 'mainhand' else 'armor'}
            if m.get('slot', 'any') in aceitos:
                soma.setdefault(m['type'], []).append((m['operation'], m['amount']))
    return soma


def valor(mods, atributo):
    lista = mods.get(atributo, [])
    total = BASES[atributo] + sum(v for o, v in lista if o == 'add_value')
    total *= 1 + sum(v for o, v in lista if o == 'add_multiplied_base')
    return total * math.prod(1 + v for o, v in lista if o == 'add_multiplied_total')


def pecas_de(conjunto):
    return [(f'{conjunto}_{p}', p) for p in PECAS] if conjunto else []


def golpes(item):
    espaco, caminho = item.split(':')
    pai = do_mod(f'data/{espaco}/weapon_attributes/{caminho}.json').get('parent', '').split(':')[-1]
    ataques = do_mod(f'data/bettercombat/weapon_attributes/{pai}.json').get('attributes', {}).get('attacks', [])
    comuns = [a for a in ataques if not a.get('conditions')] or ataques or [{}]
    return sum(a.get('damage_multiplier', 1) for a in comuns) / len(comuns)


def da_lista(lista):
    espaco, caminho = lista.lstrip('#').split(':')
    for v in do_mod(f'data/{espaco}/tags/spell/{caminho}.json').get('values', []):
        magia = v['id'] if isinstance(v, dict) else v
        yield from da_lista(magia) if magia.startswith('#') else [magia]


def magias(item):
    dado = itens[item]['components'].get('spell_engine:spell_container', {})
    return [*dado.get('spell_ids', []), *(da_lista(dado['pool']) if dado.get('pool') else [])]


def ativas(item):
    return [m for m in magias(item) if not m.startswith('arsenal:')]


def conjurar(magia, mods):
    espaco, caminho = magia.split(':')
    dado = do_mod(f'data/{espaco}/spell/{caminho}.json')
    escola = dado['school']
    rapidez = valor(mods, 'spell_power:haste') / 100
    critico = 1 + (valor(mods, 'spell_power:critical_chance') / 100 - 1) * (valor(mods, 'spell_power:critical_damage') / 100 - 1)
    espera = dado['cost'].get('cooldown', {}).get('duration', 0)
    tempo = (dado['active']['cast']['duration'] + espera) / rapidez + (0 if espera else ESPERA_MAGIA / 20)
    saida = {'magia': magia, 'tempo': tempo, 'dps': 0, 'cura': 0, 'golpe': 0}
    for impacto in dado['impacts']:
        acao = impacto['action']
        for tipo, chave in (('DAMAGE', 'dps'), ('HEAL', 'cura')):
            if acao['type'] == tipo:
                bruto = acao[tipo.lower() if tipo == 'HEAL' else 'damage'].get('spell_power_coefficient', 1) * valor(mods, escola) * critico
                bruto *= CARGA_ARCANA if magia == 'wizards:arcane_blast' else 1
                saida[chave] = bruto / tempo
                saida['golpe' if tipo == 'DAMAGE' else 'golpe_cura'] = bruto
    return saida


def forca(item, conjunto=None, duas=False):
    mods = modificadores([(item, 'mainhand'), *pecas_de(conjunto)])
    caminho = item.split(':')[1]
    if item.startswith('servidorsurvival:'):
        partes, tiros, recarga = FOGO[caminho.replace('netherite_', '')]
        golpe = valor(mods, 'ranged_weapon:damage') / partes
        recarga /= valor(mods, 'ranged_weapon:haste') / 100
        ciclo = recarga + POR_TIRO if tiros == 1 else tiros * POR_TIRO + GIRO + CLIQUE + recarga
        return {'golpe': golpe, 'tempo': (ciclo if tiros == 1 else POR_TIRO) / 20, 'dps': golpe * tiros * 20 / ciclo, 'pico': golpe * 20 / POR_TIRO if tiros > 1 else 0}
    if 'ranged_weapon:damage' in modificadores([(item, 'mainhand')]):
        besta = 'crossbow' in caminho
        golpe = valor(mods, 'ranged_weapon:damage') * CRITICO_FLECHA * (BASE_BESTA if besta else 1)
        ciclo = valor(mods, 'ranged_weapon:pull_time') * 20 / (valor(mods, 'ranged_weapon:haste') / 100) + (3 if besta else 2)
        return {'golpe': golpe, 'tempo': ciclo / 20, 'dps': golpe * 20 / ciclo}
    escolas = [m for m in modificadores([(item, 'mainhand')]) if m.startswith('spell_power:')]
    if escolas and ativas(item):
        opcoes = [conjurar(m, mods) for m in ativas(item)]
        return max(opcoes, key=lambda o: (o['cura'], o['dps']))
    velocidade = valor(mods, 'minecraft:attack_speed') * (DUAS_MAOS if duas else 1)
    golpe = valor(mods, 'minecraft:attack_damage') * golpes(item)
    return {'golpe': golpe, 'tempo': 1 / velocidade, 'dps': golpe * velocidade}


def aguenta(armadura, dureza):
    return 1 / (1 - min(20, max(armadura / 5, armadura - GOLPE_RECEBIDO / (2 + dureza / 4))) / 25)


def resistencia(conjunto):
    mods = modificadores(pecas_de(conjunto))
    armadura, dureza = valor(mods, 'minecraft:armor'), valor(mods, 'minecraft:armor_toughness')
    esquiva = valor(mods, 'spell_engine:evasion_chance') / 100 - 1
    return aguenta(armadura, dureza) / (1 - esquiva)


def armas(espaco, tipos):
    for item in itens:
        mod, caminho = item.split(':')
        if mod == espaco and 'mainhand' in itens[item]['values'] and any(re.search(rf'(^|_){t}($|_)', caminho) for t in tipos):
            if espaco == 'paladins' and ('kite' in caminho or caminho.endswith('mace') and 'mace' not in tipos):
                continue
            yield item
