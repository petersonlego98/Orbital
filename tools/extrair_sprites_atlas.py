"""Extrai cada sprite do atlas do jogo (core/assets/sprites) para um PNG separado.

Uso (na raiz do projeto, Python com Pillow):
    python tools/extrair_sprites_atlas.py

Le sprites.aatls e as paginas sprites*.png e grava cada regiao recortada
(sem a margem transparente) em sprites_separados/<nome>.png, na resolucao
original. Nomes repetidos em duas paginas sao gravados uma vez so (a primeira
ocorrencia) e listados em _indice.csv. Tambem grava _indice.csv com pagina,
posicao e tamanho de cada sprite.
"""

import csv
import struct
from pathlib import Path

from PIL import Image

RAIZ = Path(__file__).resolve().parent.parent
ATLAS = RAIZ / "core/assets/sprites/sprites.aatls"
PAGINAS = RAIZ / "core/assets/sprites"
DESTINO = RAIZ / "sprites_separados"


def ler_atlas():
    """Le o AATLS v0: header, versao, e por pagina um byte de EOF, nome, tamanho, filtros, wrap e regioes."""
    b = ATLAS.read_bytes()
    if b[:5] != b"AATLS":
        raise ValueError("cabecalho AATLS ausente")
    pos = 6  # 5 de magic + 1 de versao
    paginas = []
    while pos < len(b):
        pos += 1  # byte que Reads.checkEOF() consome
        n = struct.unpack_from(">H", b, pos)[0]
        pos += 2
        nome = b[pos:pos + n].decode("utf-8")
        pos += n
        w, h, minf, maxf, uw, vw, cnt = struct.unpack_from(">HHBBBBi", b, pos)
        pos += 12
        regs = []
        for _ in range(cnt):
            n = struct.unpack_from(">H", b, pos)[0]
            pos += 2
            rnome = b[pos:pos + n].decode("utf-8")
            pos += n
            left, top, rw, rh = struct.unpack_from(">HHHH", b, pos)
            pos += 8
            if b[pos]:
                pos += 9
            else:
                pos += 1
            for _campo in range(2):  # splits e pads: 4 shorts cada, opcionais
                if b[pos]:
                    pos += 9
                else:
                    pos += 1
            regs.append(dict(name=rnome, left=left, top=top, w=rw, h=rh))
        paginas.append(dict(name=nome, w=w, h=h, regs=regs))
    return paginas


def nome_seguro(nome):
    """Remove caracteres proibidos no Windows, se houver."""
    proibidos = '<>:"/\\|?*'
    limpo = "".join("_" if c in proibidos or ord(c) < 32 else c for c in nome).strip(" .")
    return limpo or "sem-nome"


def main():
    paginas = ler_atlas()
    DESTINO.mkdir(parents=True, exist_ok=True)
    imagens = {}
    indice = []
    vistos = set()
    repetidos = []
    total = 0
    for pg in paginas:
        im = imagens.get(pg["name"])
        if im is None:
            im = imagens[pg["name"]] = Image.open(PAGINAS / pg["name"]).convert("RGBA")
        for r in pg["regs"]:
            nome = nome_seguro(r["name"])
            if nome in vistos:
                repetidos.append((r["name"], pg["name"]))
                continue
            vistos.add(nome)
            crop = im.crop((r["left"], r["top"], r["left"] + r["w"], r["top"] + r["h"]))
            bbox = crop.getbbox()
            if bbox:
                crop = crop.crop(bbox)
            crop.save(DESTINO / f"{nome}.png", optimize=True)
            indice.append([nome, pg["name"], r["left"], r["top"], r["w"], r["h"], crop.size[0], crop.size[1]])
            total += 1
    with open(DESTINO / "_indice.csv", "w", newline="", encoding="utf-8") as arq:
        w = csv.writer(arq)
        w.writerow(["arquivo", "pagina", "x", "y", "largura_regiao", "altura_regiao", "largura", "altura"])
        w.writerows(indice)
    print(f"{total} sprites gravados em {DESTINO}")
    print(f"{len(repetidos)} nomes repetidos ignorados (ficaram com a primeira ocorrencia): {', '.join(n for n, _ in repetidos[:10])}...")


if __name__ == "__main__":
    main()
