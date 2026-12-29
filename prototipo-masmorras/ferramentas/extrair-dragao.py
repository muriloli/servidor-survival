"""Põe o dragão do Ice and Fire no protótipo: modelo, textura e poses vão para local/jogo.js.

Uso: python ferramentas/extrair-dragao.py caminho/do/iceandfire.jar
Rodar depois de extrair.py, que recria o arquivo. O mod é LGPL-3, de Alexthe666 e colaboradores.
"""
import base64
import io
import json
import os
import re
import sys
import zipfile
from math import radians

from PIL import Image

FILE = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), 'local', 'jogo.js')
POSES = ['ground', 'flying', 'diving', 'attack_stream_charge2', 'attack_stream_breath', 'attack_tackle', 'dead', *(f'walk{i}' for i in range(1, 5)), *(f'flight{i}' for i in range(1, 7)), *(f'bite{i}' for i in range(1, 4)), *(f'roar{i}' for i in range(1, 4)), *(f'wing_blast{i}' for i in range(1, 8)), *(f'tail{i}' for i in range(1, 4))]

jar = zipfile.ZipFile(sys.argv[1])


def cubes(pose):
    data = zipfile.ZipFile(io.BytesIO(jar.read(f'assets/iceandfire/models/tabula/firedragon/firedragon_{pose}.tbl')))
    return json.loads(data.read('model.json'))


def box(cube, width, height):
    x, y, z = cube['offset']
    w, h, d = cube['dimensions']
    u, v = cube['txOffset']
    a, b, c = x + w, y + h, z + d
    faces = [
        ([(x, y, z), (a, y, z), (a, y, c), (x, y, c)], (u + d, v, w, d), [(0, 1), (1, 1), (1, 0), (0, 0)]),
        ([(x, b, c), (a, b, c), (a, b, z), (x, b, z)], (u + d + w, v, w, d), [(0, 0), (1, 0), (1, 1), (0, 1)]),
        ([(x, y, z), (x, b, z), (a, b, z), (a, y, z)], (u + d, v + d, w, h), [(0, 0), (0, 1), (1, 1), (1, 0)]),
        ([(a, y, c), (a, b, c), (x, b, c), (x, y, c)], (u + 2 * d + w, v + d, w, h), [(0, 0), (0, 1), (1, 1), (1, 0)]),
        ([(x, y, c), (x, b, c), (x, b, z), (x, y, z)], (u, v + d, d, h), [(0, 0), (0, 1), (1, 1), (1, 0)]),
        ([(a, y, z), (a, b, z), (a, b, c), (a, y, c)], (u + d + w, v + d, d, h), [(0, 0), (0, 1), (1, 1), (1, 0)]),
    ]
    if cube['txMirror']:
        west, east = faces[4][1], faces[5][1]
        faces = [(points, {4: east, 5: west}.get(i, area), [(1 - s, t) for s, t in uv]) for i, (points, area, uv) in enumerate(faces)]
    quads = []
    for points, (fu, fv, fw, fh), uv in faces:
        if fw and fh:
            quads.append([round(n, 5) for p, (s, t) in zip(points, uv) for n in (*p, (fu + s * fw) / width, (fv + t * fh) / height)])
    return quads


def placed(cube):
    return [round(n, 4) for n in (*cube['position'], *map(radians, cube['rotation']))]


def tree(cube, width, height):
    return {'pose': [*placed(cube), *cube['scale']], 'quads': box(cube, width, height), 'children': {child['name']: tree(child, width, height) for child in cube['children']}}


def flat(cube, out):
    out[cube['name']] = placed(cube)
    for child in cube['children']:
        flat(child, out)
    return out


ground = cubes('ground')
width, height = ground['textureWidth'], ground['textureHeight']
root = {'pose': [0, 0, 0, 0, 0, 0, 1, 1, 1], 'quads': [], 'children': {c['name']: tree(c, width, height) for c in ground['cubes']}}
poses = {}
for name in POSES:
    poses[name] = {}
    for cube in cubes(name)['cubes']:
        flat(cube, poses[name])

skins = [Image.open(io.BytesIO(jar.read(f'assets/iceandfire/textures/models/firedragon/{name}.png'))).convert('RGBA') for name in ('red_5', 'red_5_eyes')]
skin = Image.alpha_composite(*skins)

text = open(FILE, encoding='utf8').read()
data = json.loads(re.match(r'globalThis\.DungeonGameAssets = (.*);\s*$', text, re.S)[1])
atlas = Image.open(io.BytesIO(base64.b64decode(data['atlas'].split(',')[1]))).convert('RGBA')
top = data['mobs']['fire_dragon']['at'][1] if 'fire_dragon' in data['mobs'] else atlas.height
sheet = Image.new('RGBA', (atlas.width, top + skin.height))
sheet.paste(atlas.crop((0, 0, atlas.width, top)))
sheet.paste(skin, (0, top))
buffer = io.BytesIO()
sheet.save(buffer, 'PNG', optimize=True)
data['atlas'] = 'data:image/png;base64,' + base64.b64encode(buffer.getvalue()).decode()
data['atlasSize'] = sheet.size
data['models']['fire_dragon'] = root
data['mobs']['fire_dragon'] = {'model': 'fire_dragon', 'at': [0, top, skin.width, skin.height]}
data['poses'] = {'fire_dragon': poses}
with open(FILE, 'w', encoding='utf8') as file:
    file.write('globalThis.DungeonGameAssets = ' + json.dumps(data, separators=(',', ':')) + ';\n')
print(f'dragão com {len(poses["ground"])} peças e {len(poses)} poses; textura {skin.size}; atlas {sheet.size}')
