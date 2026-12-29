"""Copia do jogo instalado as texturas e a fonte usadas no lobby para local/, que fica fora do repositório."""
import base64, io, json, os, zipfile
from PIL import Image

JAR = os.path.expanduser('~/.gradle/caches/fabric-loom/26.2/minecraft-client.jar')
HERE = os.path.dirname(os.path.abspath(__file__))
BLOCKS = '''stone andesite tuff gravel dirt coarse_dirt grass_block_top grass_block_side snow stone_bricks mossy_stone_bricks cracked_stone_bricks
chiseled_stone_bricks polished_andesite cobblestone mossy_cobblestone polished_deepslate deepslate_bricks deepslate_tiles dark_oak_planks oak_planks
stripped_dark_oak_log dark_oak_log dark_oak_log_top oak_log oak_log_top oak_leaves spruce_log spruce_log_top spruce_leaves short_grass dandelion
cornflower oxeye_daisy lantern iron_bars gold_block red_concrete pink_concrete white_concrete brown_concrete moss_block smooth_stone'''.split()

jar = zipfile.ZipFile(JAR)


def picture(path):
    return Image.open(io.BytesIO(jar.read('assets/minecraft/textures/' + path))).convert('RGBA')


def url(image):
    out = io.BytesIO()
    image.save(out, 'PNG')
    return 'data:image/png;base64,' + base64.b64encode(out.getvalue()).decode()


def block(name):
    image = picture(f'block/{name}.png').crop((0, 0, 16, 16))
    if name == 'grass_block_side':
        overlay = picture('block/grass_block_side_overlay.png')
        for x in range(16):
            for y in range(16):
                r, g, b, a = overlay.getpixel((x, y))
                if a:
                    image.putpixel((x, y), (r * 121 // 255, g * 192 // 255, b * 90 // 255, 255))
    return url(image)


providers = json.loads(jar.read('assets/minecraft/font/include/default.json'))['providers']
fonts = []
for provider in providers:
    name = provider.get('file', '').split('/')[-1]
    if name in ('ascii.png', 'accented.png'):
        fonts.append({'image': url(picture('font/' + name)), 'chars': provider['chars'], 'height': provider.get('height', 8), 'ascent': provider['ascent']})

with open(os.path.join(HERE, 'local', 'jogo.js'), 'w', encoding='utf-8') as file:
    file.write('globalThis.GameAssets = ' + json.dumps({'blocks': {name: block(name) for name in BLOCKS}, 'fonts': fonts}, ensure_ascii=False) + ';\n')
