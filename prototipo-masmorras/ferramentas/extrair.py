"""Lê texturas e modelos do Minecraft instalado nesta máquina e grava em local/jogo.js.

Uso: python ferramentas/extrair.py
Nada do que sai daqui vai para o repositório: a pasta local/ fica no .gitignore.
Também atualiza js/palette.js, que guarda só a cor média de cada bloco e é o que aparece sem o jogo.
"""
import base64
import glob
import io
import json
import os
import re
import subprocess
import sys
import tempfile
import zipfile

from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
BASE = os.path.dirname(HERE)
HOME = os.path.expanduser('~').replace('\\', '/')
CACHE = HOME + '/.gradle/caches/'
JAR = CACHE + 'fabric-loom/26.2/minecraft-client.jar'
JAVA = 'C:/Program Files/Eclipse Adoptium/jdk-25.0.5.10002-hotspot/bin/java.exe'

MOBS = {
    'zombie': ('zombie#main', 'zombie/zombie'), 'husk': ('husk#main', 'zombie/husk'), 'drowned': ('drowned#main', 'zombie/drowned'), 'zombie_villager': ('zombie_villager#main', 'zombie_villager/zombie_villager'),
    'zombified_piglin': ('zombified_piglin#main', 'piglin/zombified_piglin'), 'skeleton': ('skeleton#main', 'skeleton/skeleton'), 'stray': ('stray#main', 'skeleton/stray'), 'bogged': ('bogged#main', 'skeleton/bogged'),
    'parched': ('parched#main', 'skeleton/parched'), 'wither_skeleton': ('wither_skeleton#main', 'skeleton/wither_skeleton'), 'spider': ('spider#main', 'spider/spider'), 'cave_spider': ('cave_spider#main', 'spider/cave_spider'),
    'creeper': ('creeper#main', 'creeper/creeper'), 'silverfish': ('silverfish#main', 'silverfish/silverfish'), 'endermite': ('endermite#main', 'endermite/endermite'), 'slime': ('slime#main', 'slime/slime'),
    'magma_cube': ('magma_cube#main', 'slime/magmacube'), 'sulfur_cube': ('sulfur_cube#main', 'sulfur_cube/sulfur_cube_inner'), 'witch': ('witch#main', 'witch/witch'), 'vindicator': ('vindicator#main', 'illager/vindicator'),
    'pillager': ('pillager#main', 'illager/pillager'), 'evoker': ('evoker#main', 'illager/evoker'), 'illusioner': ('illusioner#main', 'illager/illusioner'), 'vex': ('vex#main', 'illager/vex'), 'ravager': ('ravager#main', 'illager/ravager'),
    'blaze': ('blaze#main', 'blaze/blaze'), 'breeze': ('breeze#main', 'breeze/breeze'), 'ghast': ('ghast#main', 'ghast/ghast'), 'guardian': ('guardian#main', 'guardian/guardian'), 'elder_guardian': ('elder_guardian#main', 'guardian/guardian_elder'),
    'enderman': ('enderman#main', 'enderman/enderman'), 'shulker': ('shulker#main', 'shulker/shulker'), 'phantom': ('phantom#main', 'phantom/phantom'), 'piglin': ('piglin#main', 'piglin/piglin'), 'piglin_brute': ('piglin_brute#main', 'piglin/piglin_brute'),
    'hoglin': ('hoglin#main', 'hoglin/hoglin'), 'zoglin': ('zoglin#main', 'hoglin/zoglin'), 'bee': ('bee#main', 'bee/bee'), 'wolf': ('wolf#main', 'wolf/wolf'), 'fox': ('fox#main', 'fox/fox'), 'polar_bear': ('polar_bear#main', 'bear/polarbear'),
    'goat': ('goat#main', 'goat/goat'), 'panda': ('panda#main', 'panda/panda'), 'creaking': ('creaking#main', 'creaking/creaking'), 'warden': ('warden#main', 'warden/warden'), 'iron_golem': ('iron_golem#main', 'iron_golem/iron_golem'),
    'copper_golem': ('copper_golem#main', 'copper_golem/copper_golem'), 'camel_husk': ('camel#main', 'camel/camel_husk'), 'zombie_nautilus': ('nautilus#main', 'nautilus/zombie_nautilus'), 'pufferfish': ('pufferfish_big#main', 'fish/pufferfish'),
    'mooshroom': ('mooshroom#main', 'cow/mooshroom_red'), 'snow_golem': ('snow_golem#main', 'snow_golem/snow_golem'), 'wither': ('wither#main', 'wither/wither'),
    '_player': ('player#main', 'player/wide/steve'), '_chest': ('chest#main', 'chest/normal'), '_bell': ('bell#main', 'bell/bell_body'), '_minecart': ('minecart#main', 'minecart/minecart'), '_trader': ('wandering_trader#main', 'wandering_trader/wandering_trader'), '_arrow': ('arrow#main', 'projectiles/arrow'),
}
OUTER = {'slime': ('slime#outer', 'slime/slime'), 'sulfur_cube': ('sulfur_cube#outer', 'sulfur_cube/sulfur_cube_outer'), 'drowned': ('drowned#outer', 'zombie/drowned_outer_layer'), 'stray': ('stray#outer', 'skeleton/stray_overlay'), 'bogged': ('bogged#outer', 'skeleton/bogged_overlay')}
MOBS.update({k + '+': v for k, v in OUTER.items()})
STATES = {
    'lantern': ['hanging=false', 'hanging=true'], 'soul_lantern': ['hanging=false', 'hanging=true'], 'copper_lantern': ['hanging=false', 'hanging=true'], 'campfire': ['facing=north,lit=true'], 'candle': ['candles=1,lit=true'],
    'cauldron': [''], 'respawn_anchor': ['charges=0', 'charges=4'], 'trial_spawner': ['ominous=false,trial_spawner_state=active'], 'rail': ['shape=east_west', 'shape=north_south'], 'lever': ['face=floor,facing=north,powered=false', 'face=floor,facing=north,powered=true'],
    'waxed_copper_bulb': ['lit=true,powered=false'], 'blast_furnace': ['facing=south,lit=true'], 'creaking_heart': ['axis=y,creaking_heart_state=awake,natural=false'], 'end_rod': ['facing=up'], 'lightning_rod': ['facing=up,powered=false'], 'barrel': ['facing=up,open=false'],
    'bee_nest': ['facing=south,honey_level=5'], 'carved_pumpkin': ['facing=south'], 'jack_o_lantern': ['facing=south'], 'amethyst_cluster': ['facing=up'],
}
FLAT = {'vine': 'vine', 'pale_hanging_moss': 'pale_hanging_moss', 'fire': 'fire_0', 'soul_fire': 'soul_fire_0', 'water': 'water_still', 'lava': 'lava_still', 'chest': 'oak_planks', 'bell': 'gold_block', 'decorated_pot': '', 'skeleton_skull': 'bone_block_side', 'wither_skeleton_skull': 'coal_block', 'iron_bars': 'iron_bars', 'amethyst_cluster': 'amethyst_cluster'}
ITEMS = ['iron_sword', 'bow', 'bow_pulling_0', 'bow_pulling_1', 'bow_pulling_2', 'arrow', 'golden_apple', 'feather', 'ghast_tear', 'rabbit_foot', 'spyglass', 'potion', 'splash_potion', 'totem_of_undying', 'gold_nugget', 'enchanted_book', 'copper_ingot', 'iron_ingot', 'gold_ingot', 'emerald', 'trial_key', 'ominous_trial_key', 'nether_star', 'snowball', 'fire_charge', 'wind_charge', 'ender_pearl', 'soul_lantern', 'compass_00', 'clock_00', 'book', 'map', 'barrier', 'bone', 'redstone', 'amethyst_shard', 'skeleton_skull', 'wind_charge']
FACES = {'up': [0, 1, 0], 'down': [0, -1, 0], 'north': [0, 0, -1], 'south': [0, 0, 1], 'west': [-1, 0, 0], 'east': [1, 0, 0]}

jar = zipfile.ZipFile(JAR)
names = set(jar.namelist())
tiles, tile_index = [], {}


def load(path):
    return json.loads(jar.read(path)) if path in names else None


def tile(name):
    name = name.replace('minecraft:', '')
    if name in tile_index:
        return tile_index[name]
    path = f'assets/minecraft/textures/{name}.png'
    if path not in names:
        return 0
    image = Image.open(io.BytesIO(jar.read(path))).convert('RGBA')
    image = image.crop((0, 0, image.width, image.width))
    if image.width != 16:
        image = image.resize((16, 16), Image.NEAREST)
    if name.endswith('_leaves'):
        # Folhas cheias, como no modo rápido do jogo: por trás delas não há nada para ver.
        pixels = [p for p in image.getdata() if p[3] > 100]
        dark = tuple(round(sum(p[i] for p in pixels) / len(pixels) * 0.5) for i in range(3)) + (255,)
        image = Image.composite(image, Image.new('RGBA', (16, 16), dark), image.getchannel('A'))
    tile_index[name] = len(tiles)
    tiles.append(image)
    return tile_index[name]


def model_chain(name):
    textures, elements = {}, None
    while name:
        data = load(f'assets/minecraft/models/{name.replace("minecraft:", "")}.json')
        if not data:
            break
        for key, value in data.get('textures', {}).items():
            textures.setdefault(key, value['sprite'] if isinstance(value, dict) else value)
        elements = elements or data.get('elements')
        name = data.get('parent')
    return textures, elements or []


def resolve(textures, ref):
    for _ in range(8):
        if not ref or not ref.startswith('#'):
            return ref
        ref = textures.get(ref[1:])
    return ref


def rotate(p, axis, degrees, origin, rescale=False):
    from math import cos, radians, sin
    a = radians(degrees)
    x, y, z = (p[i] - origin[i] for i in range(3))
    c, s = cos(a), sin(a)
    if axis == 'x':
        y, z = y * c - z * s, y * s + z * c
    elif axis == 'y':
        x, z = x * c + z * s, -x * s + z * c
    else:
        x, y = x * c - y * s, x * s + y * c
    if rescale and c:
        k = 1 / c
        x, y, z = x * (1 if axis == 'x' else k), y * (1 if axis == 'y' else k), z * (1 if axis == 'z' else k)
    return [x + origin[0], y + origin[1], z + origin[2]]


def corners(face, a, b):
    x0, y0, z0 = a
    x1, y1, z1 = b
    return {
        'up': [[x0, y1, z0], [x0, y1, z1], [x1, y1, z1], [x1, y1, z0]], 'down': [[x0, y0, z1], [x0, y0, z0], [x1, y0, z0], [x1, y0, z1]],
        'north': [[x1, y1, z0], [x1, y0, z0], [x0, y0, z0], [x0, y1, z0]], 'south': [[x0, y1, z1], [x0, y0, z1], [x1, y0, z1], [x1, y1, z1]],
        'west': [[x0, y1, z0], [x0, y0, z0], [x0, y0, z1], [x0, y1, z1]], 'east': [[x1, y1, z1], [x1, y0, z1], [x1, y0, z0], [x1, y1, z0]],
    }[face]


def default_uv(face, a, b):
    x0, y0, z0 = a
    x1, y1, z1 = b
    return {'up': [x0, z0, x1, z1], 'down': [x0, 16 - z1, x1, 16 - z0], 'north': [16 - x1, 16 - y1, 16 - x0, 16 - y0], 'south': [x0, 16 - y1, x1, 16 - y0], 'west': [z0, 16 - y1, z1, 16 - y0], 'east': [16 - z1, 16 - y1, 16 - z0, 16 - y0]}[face]


def quads_of(variant):
    textures, elements = model_chain(variant['model'])
    result = []
    for e in elements:
        a, b = e['from'], e['to']
        for face, info in e['faces'].items():
            ref = resolve(textures, info.get('texture'))
            if not ref:
                continue
            u0, v0, u1, v1 = info.get('uv') or default_uv(face, a, b)
            uv = [[u0, v0], [u0, v1], [u1, v1], [u1, v0]]
            turn = info.get('rotation', 0) // 90
            uv = uv[turn:] + uv[:turn]
            points = corners(face, a, b)
            rotation = e.get('rotation')
            if rotation and 'axis' in rotation:
                points = [rotate(p, rotation['axis'], rotation['angle'], rotation['origin'], rotation.get('rescale')) for p in points]
            for axis in ('x', 'y'):
                if variant.get(axis):
                    points = [rotate(p, axis, -variant[axis], [8, 8, 8]) for p in points]
            cull = info.get('cullface') if not rotation else None
            if cull and (variant.get('x') or variant.get('y')):
                n = FACES[cull]
                for axis in ('x', 'y'):
                    if variant.get(axis):
                        n = rotate(n, axis, -variant[axis], [0, 0, 0])
                n = [round(v) for v in n]
                cull = next(k for k, v in FACES.items() if v == n)
            flat = [round(v / 16, 4) for p, t in zip(points, uv) for v in (*p, *t)]
            result.append([tile(ref), cull or '', 1 if 'tintindex' in info else 0, flat])
    return result


def variant_for(block, wanted):
    state = load(f'assets/minecraft/blockstates/{block}.json')
    if not state:
        return None
    if 'variants' in state:
        table = state['variants']
        choices = [k for k in table if all(part in k.split(',') for part in wanted.split(',') if part)] if wanted else []
        if not choices:
            for hint in ('axis=y', 'facing=east,half=bottom,shape=straight', 'type=bottom', 'facing=south', 'snowy=false', 'half=lower', 'lit=true', 'facing=up'):
                choices = [k for k in table if all(part in k.split(',') for part in hint.split(','))]
                if choices:
                    break
        value = table[choices[0] if choices else next(iter(table))]
        return value[0] if isinstance(value, list) else value
    for part in state.get('multipart', []):
        if wanted and 'when' in part and part['when'] != dict(p.split('=') for p in wanted.split(',')):
            continue
        value = part['apply']
        return value[0] if isinstance(value, list) else value


def find_blocks():
    found = set()
    for path in glob.glob(BASE + '/js/*.js'):
        text = open(path, encoding='utf8').read()
        found |= set(re.findall(r"'([a-z][a-z0-9_]+)'", text))
    for kind in ('tube', 'brain', 'bubble', 'fire', 'horn'):
        found |= {f'{kind}_coral_block', f'{kind}_coral', f'{kind}_coral_fan'}
    return sorted(b for b in found if b != 'air' and f'assets/minecraft/blockstates/{b}.json' in names)


def main():
    tile_index['missing'] = 0
    tiles.append(Image.new('RGBA', (16, 16), (255, 255, 255, 255)))
    blocks, palette = {}, {}
    for block in find_blocks():
        entry = {'q': []}
        for wanted in STATES.get(block, ['']):
            variant = variant_for(block, wanted)
            entry['q'].append(quads_of(variant) if variant else [])
        if block in FLAT:
            entry['t'] = tile('block/' + FLAT[block]) if FLAT[block] else tile('entity/decorated_pot/decorated_pot_side')
        else:
            textures = model_chain(variant_for(block, STATES.get(block, [''])[0])['model'])[0]
            entry['t'] = tile(resolve(textures, textures.get('particle') or next(iter(textures.values()), None)) or 'missing')
        if block in FLAT and block not in ('amethyst_cluster',):
            entry['q'] = []
        blocks[block] = entry

        def average(index):
            pixels = [p for p in tiles[index].getdata() if p[3] > 60]
            return [round(sum(p[i] for p in pixels) / len(pixels)) for i in range(3)] if pixels else [128, 128, 128]
        quads = entry['q'][0] if entry['q'] else []
        up = next((q[0] for q in quads if q[1] == 'up'), entry['t'])
        side = next((q[0] for q in quads if q[1] in ('south', 'east', 'north', 'west')), entry['t'])
        palette[block] = average(up) + average(side)

    items = {name: tile('item/' + name) for name in ITEMS if f'assets/minecraft/textures/item/{name}.png' in names}
    sheet = Image.new('RGBA', (16 * 32, 16 * ((len(tiles) + 31) // 32)))
    for i, image in enumerate(tiles):
        sheet.paste(image, (i % 32 * 16, i // 32 * 16))

    with tempfile.TemporaryDirectory() as folder:
        jars = {}
        for path in glob.glob(CACHE + 'modules-2/files-2.1/**/*.jar', recursive=True):
            path = path.replace('\\', '/')
            group, artifact, version = path.split('/files-2.1/')[1].split('/')[:3]
            if re.search(r'sources|natives|javadoc', path) or group.startswith(('net.fabricmc', 'org.gradle', 'dev.', 'org.jetbrains', 'org.junit')):
                continue
            order = [int(p) if p.isdigit() else 0 for p in re.split(r'[.-]', version)]
            if artifact not in jars or order > jars[artifact][0]:
                jars[artifact] = (order, path)
        with open(folder + '/args.txt', 'w') as file:
            file.write('-cp "' + ';'.join([JAR] + [j[1] for j in jars.values()]) + '"\n')
        out = folder.replace('\\', '/') + '/modelos.json'
        run = subprocess.run([JAVA, '@' + folder + '/args.txt', HERE + '/ModelosDoJogo.java', out, *{m[0] for m in MOBS.values()}], capture_output=True, text=True, cwd=folder)
        if not os.path.exists(out):
            sys.exit(run.stdout[-1500:] + run.stderr[-3000:])
        models = json.load(open(out))

    atlas = Image.new('RGBA', (2048, 1024))
    x = y = row = 0
    mobs = {}
    images = []
    for mob, (layer, texture) in MOBS.items():
        path = f'assets/minecraft/textures/entity/{texture}.png'
        if path not in names or layer not in models:
            print('sem modelo ou textura:', mob, layer in models, path in names)
            continue
        images.append((mob, layer, Image.open(io.BytesIO(jar.read(path))).convert('RGBA')))
    for mob, layer, image in sorted(images, key=lambda t: -t[2].height):
        if x + image.width > atlas.width:
            x, y, row = 0, y + row, 0
        atlas.paste(image, (x, y))
        mobs[mob] = {'model': layer, 'at': [x, y, image.width, image.height]}
        x += image.width
        row = max(row, image.height)
    atlas = atlas.crop((0, 0, atlas.width, y + row))

    def png(image):
        buffer = io.BytesIO()
        image.save(buffer, 'PNG', optimize=True)
        return 'data:image/png;base64,' + base64.b64encode(buffer.getvalue()).decode()

    os.makedirs(BASE + '/local', exist_ok=True)
    gui = {name.split('/')[-1]: 'data:image/png;base64,' + base64.b64encode(jar.read(f'assets/minecraft/textures/gui/sprites/{name}.png')).decode() for name in ('hud/heart/container', 'hud/heart/full', 'hud/heart/half')}
    data = {'gui': gui, 'blocks': blocks, 'tiles': len(tiles), 'sheet': png(sheet), 'items': items, 'models': models, 'mobs': mobs, 'atlas': png(atlas), 'atlasSize': atlas.size}
    with open(BASE + '/local/jogo.js', 'w', encoding='utf8') as file:
        file.write('globalThis.DungeonGameAssets = ' + json.dumps(data, separators=(',', ':')) + ';\n')
    with open(BASE + '/js/palette.js', 'w', encoding='utf8', newline='\n') as file:
        file.write('/** Cor média de cada bloco (topo e lado). Gerado por ferramentas/extrair.py. */\n(globalThis.Dungeon ??= {}).Palette = ' + json.dumps(palette, separators=(',', ':')).replace('],', '],\n') + ';\n')
    print(len(blocks), 'blocos,', len(tiles), 'texturas,', len(mobs), 'modelos,', os.path.getsize(BASE + '/local/jogo.js') // 1024, 'KB; altura usada do atlas', y + row)


main()
