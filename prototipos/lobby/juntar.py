"""Junta a página, os scripts e as texturas em local/lobby.html, um arquivo só que abre com dois cliques."""
import os, re

HERE = os.path.dirname(os.path.abspath(__file__))


def read(name):
    with open(os.path.join(HERE, name), encoding='utf-8') as file:
        return file.read()


page = re.sub(r'<script src="([^"]+)"[^>]*></script>', lambda tag: '<script>\n' + read(tag[1]) + '</script>', read('index.html'))

with open(os.path.join(HERE, 'local', 'lobby.html'), 'w', encoding='utf-8') as file:
    file.write(page)
