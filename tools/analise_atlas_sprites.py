"""Analisa o atlas de sprites 2D do jogo (core/assets/sprites) e gera as imagens de apoio.

Uso (na raiz do projeto, Python com Pillow):
    python tools/analise_atlas_sprites.py

Le sprites.aatls (formato binario AATLS do Arc) e as paginas sprites*.png.
Somente leitura sobre o atlas. Gera:
    docs/imagens/analise_atlas_3d/prancha_batalha.png        pecas da batalha 3D
    docs/imagens/analise_atlas_3d/prancha_unidades_aereas.png as 20 unidades aereas
    docs/imagens/analise_atlas_3d/prancha_torres.png          as 28 torres
    docs/imagens/analise_atlas_3d/prancha_misseis.png         projeteis e misseis
    docs/imagens/analise_atlas_3d/prancha_categorias.png      amostra das familias do atlas
    docs/imagens/analise_atlas_3d/referencias/<nome>.png      recorte em 1024x1024, fundo neutro
    out/analise_atlas/catalogo.csv                            todas as regioes do atlas
"""

import csv
import struct
from collections import Counter
from pathlib import Path

from PIL import Image, ImageDraw

RAIZ = Path(__file__).resolve().parent.parent
ATLAS = RAIZ / "core/assets/sprites/sprites.aatls"
PAGINAS = RAIZ / "core/assets/sprites"
IMAGENS = RAIZ / "docs/imagens/analise_atlas_3d"
SAIDA = RAIZ / "out/analise_atlas"

# pecas que a batalha 3D usa hoje (nome da regiao no atlas)
BATALHA = [
    ("oct", "oct"),
    ("oct-stellar-brood", "oct-stellar-brood"),
    ("oct-eclipse-herald", "oct-eclipse-herald"),
    ("foreshadow", "foreshadow"),
    ("swarmer", "swarmer"),
    ("segment", "segment"),
    ("malign-preview", "malign"),
    ("disperse-preview", "disperse"),
]

AEREAS = "mono flare poly alpha beta gamma evoke incite emanate horizon avert mega zenith obviate quell quad antumbra disrupt eclipse oct".split()

TORRES = ("duo scatter scorch hail wave lancer arc swarmer salvo segment parallax fuse ripple cyclone tsunami "
          "breach diffuse sublimate foreshadow spectre meltdown titan disperse afflict lustre scathe smite malign").split()

MISSEIS = ["missile-large", "missile-large-back", "missile", "missile-back", "large-bomb", "large-bomb-back",
           "mine-bullet", "mine-bullet-back", "bullet", "bullet-back", "shell", "shell-back",
           "scathe-missile", "disrupt-missile", "quell-missile", "anthicus-missile"]

CATEGORIAS = ["advanced-launch-pad", "block-malign-full", "unit-oct-full", "item-beryllium", "status-burning",
              "rune-overlay", "sector-aegis", "metal-floor", "fluid-gas-0", "ore-beryllium1", "cracks-1-0",
              "character-overlay", "button-disabled", "white-tree", "terminus-broodmother", "assembly-drone"]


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
            ox = oy = ow = oh = None
            if b[pos]:
                pos += 1
                ox, oy, ow, oh = struct.unpack_from(">HHHH", b, pos)
                pos += 8
            else:
                pos += 1
            for _campo in range(2):  # splits e pads: 4 shorts cada, opcionais
                if b[pos]:
                    pos += 9
                else:
                    pos += 1
            regs.append(dict(name=rnome, left=left, top=top, w=rw, h=rh, ox=ox, oy=oy, ow=ow, oh=oh))
        paginas.append(dict(name=nome, w=w, h=h, minf=minf, maxf=maxf, uw=uw, vw=vw, regs=regs))
    return paginas


def categoria(nome):
    """Classificacao aproximada so pelo nome: o atlas nao guarda categoria."""
    if nome.startswith("block-") and nome.endswith(("-full", "-ui")):
        return "icone de bloco (UI)"
    if nome.startswith("unit-") and nome.endswith(("-full", "-ui")):
        return "icone de unidade (UI)"
    if "-wreck" in nome:
        return "destroco"
    if nome.endswith("-cell"):
        return "celula"
    if nome.startswith("status-"):
        return "status"
    if nome.startswith("item-"):
        return "item"
    if nome.startswith("ore-"):
        return "minerio"
    if nome.startswith("fluid-"):
        return "fluido"
    if nome.startswith("liquid-"):
        return "liquido"
    if nome.startswith("sector-"):
        return "setor"
    if nome.startswith("rune-"):
        return "runa"
    if nome.startswith("cracks-"):
        return "rachadura"
    if nome.startswith("character-"):
        return "personagem (UI)"
    if nome.startswith("button-"):
        return "botao (UI)"
    if nome.startswith("metal-"):
        return "piso metalico"
    if nome.startswith("colored-"):
        return "piso colorido"
    if nome.startswith("tile-"):
        return "tile de logica"
    if nome.endswith("-outline"):
        return "contorno"
    if nome.endswith("-heat"):
        return "brilho (heat)"
    if nome.endswith("-top"):
        return "camada superior"
    if nome.endswith("-preview"):
        return "previa composta"
    return "demais sprites do mundo"


def recortar(reg, cache):
    pg = reg["_pg"]
    im = cache.get(pg)
    if im is None:
        im = cache[pg] = Image.open(PAGINAS / pg).convert("RGBA")
    crop = im.crop((reg["left"], reg["top"], reg["left"] + reg["w"], reg["top"] + reg["h"]))
    bbox = crop.getbbox()
    return crop.crop(bbox) if bbox else crop


def medir(im):
    w, h = im.size
    px = im.load()
    cores = Counter()
    op = 0
    for y in range(h):
        for x in range(w):
            r, g, b, a = px[x, y]
            if a > 127:
                cores[(r, g, b)] += 1
                op += 1
    return dict(w=w, h=h, cores=len(cores), opacos=op, cobertura=op / (w * h) if w * h else 0)


def prancha(itens, destino, cols, cel, rodape=30):
    linhas = (len(itens) + cols - 1) // cols
    folha = Image.new("RGBA", (cols * cel, linhas * (cel + rodape)), (18, 20, 26, 255))
    d = ImageDraw.Draw(folha)
    for i, (rotulo, im) in enumerate(itens):
        w, h = im.size
        escala = min((cel - 24) / w, (cel - 24) / h)
        novo = im.resize((max(1, int(w * escala)), max(1, int(h * escala))), Image.NEAREST)
        x = (i % cols) * cel + (cel - novo.size[0]) // 2
        y = (i // cols) * (cel + rodape) + (cel - novo.size[1]) // 2
        folha.alpha_composite(novo, (x, y))
        d.text(((i % cols) * cel + 8, (i // cols) * (cel + rodape) + cel + 8),
               f"{rotulo}  {w}x{h}px", fill=(232, 232, 232, 255))
    destino.parent.mkdir(parents=True, exist_ok=True)
    folha.save(destino)


def referencias(itens, pasta):
    pasta.mkdir(parents=True, exist_ok=True)
    lado, margem = 1024, 0.08
    for nome, im in itens:
        w, h = im.size
        util = lado * (1 - 2 * margem)
        escala = min(util / w, util / h)
        novo = im.resize((max(1, int(w * escala)), max(1, int(h * escala))), Image.NEAREST)
        fundo = Image.new("RGBA", (lado, lado), (32, 36, 44, 255))
        fundo.alpha_composite(novo, ((lado - novo.size[0]) // 2, (lado - novo.size[1]) // 2))
        fundo.convert("RGB").save(pasta / f"{nome}.png", optimize=True)


def main():
    paginas = ler_atlas()
    idx = {}
    for pg in paginas:
        for r in pg["regs"]:
            r["_pg"] = pg["name"]
            idx.setdefault(r["name"], r)
    cache = {}

    print("== PAGINAS DO ATLAS")
    for pg in paginas:
        area = sum(r["w"] * r["h"] for r in pg["regs"])
        print(f"{pg['name']:14s} {pg['w']}x{pg['h']} regioes={len(pg['regs']):4d} "
              f"ocupacao={100 * area / (pg['w'] * pg['h']):5.1f}% filtros={pg['minf']}/{pg['maxf']} wrap={pg['uw']}/{pg['vw']}")
    todas = [r for pg in paginas for r in pg["regs"]]
    print(f"total de regioes: {len(todas)}, nomes unicos: {len(idx)}, duplicados: {len(todas) - len(idx)}")

    print("\n== CATEGORIAS (aproximadas por nome)")
    cats = Counter(categoria(r["name"]) for r in todas)
    for c, n in cats.most_common():
        print(f"{c:28s} {n:5d}")
    print(f"soma: {sum(cats.values())}")

    print("\n== PECAS DA BATALHA 3D NO ATLAS")
    batalha = []
    for nome, rotulo in BATALHA:
        r = idx[nome]
        im = recortar(r, cache)
        m = medir(im)
        orig = f"{r['ow']}x{r['oh']}" if r["ow"] else "="
        print(f"{nome:22s} pg={r['_pg']:13s} regiao={r['w']}x{r['h']} orig={orig} "
              f"recorte={m['w']}x{m['h']} cores={m['cores']} cobertura={m['cobertura']:.2f}")
        batalha.append((rotulo, im))
    prancha(batalha, IMAGENS / "prancha_batalha.png", 4, 360)

    print("\n== UNIDADES AEREAS (nome base, sem variantes)")
    aereas = []
    for u in AEREAS:
        r = idx.get(u)
        if r is None:
            print(f"{u:12s} ausente")
            continue
        im = recortar(r, cache)
        m = medir(im)
        print(f"{u:12s} regiao={r['w']:3d}x{r['h']:<3d} orig={r['ow'] or '-'}x{r['oh'] or '-'} "
              f"recorte={m['w']:3d}x{m['h']:<3d} cores={m['cores']}")
        aereas.append((u, im))
    prancha(aereas, IMAGENS / "prancha_unidades_aereas.png", 5, 240)

    print("\n== TORRES (28; usa -preview quando existe)")
    torres = []
    for t in TORRES:
        nome = t + "-preview" if (t + "-preview") in idx else t
        r = idx.get(nome)
        if r is None:
            print(f"{t:12s} ausente")
            continue
        im = recortar(r, cache)
        m = medir(im)
        print(f"{t:12s} regiao={nome:20s} {r['w']:3d}x{r['h']:<3d} recorte={m['w']:3d}x{m['h']:<3d} cores={m['cores']}")
        torres.append((t, im))
    prancha(torres, IMAGENS / "prancha_torres.png", 7, 190)

    print("\n== PROJETEIS E MISSEIS")
    misseis = []
    for nome in MISSEIS:
        r = idx.get(nome)
        if r is None:
            print(f"{nome:20s} ausente")
            continue
        im = recortar(r, cache)
        m = medir(im)
        print(f"{nome:20s} regiao={r['w']:3d}x{r['h']:<3d} recorte={m['w']:3d}x{m['h']:<3d} cores={m['cores']}")
        misseis.append((nome, im))
    prancha(misseis, IMAGENS / "prancha_misseis.png", 4, 240)

    print("\n== AMOSTRA DE CATEGORIAS")
    amostra = []
    for nome in CATEGORIAS:
        r = idx.get(nome)
        if r is None:
            print(f"{nome:22s} ausente")
            continue
        im = recortar(r, cache)
        m = medir(im)
        print(f"{nome:22s} {categoria(nome):24s} regiao={r['w']:3d}x{r['h']:<3d} recorte={m['w']:3d}x{m['h']:<3d} cores={m['cores']}")
        amostra.append((nome, im))
    prancha(amostra, IMAGENS / "prancha_categorias.png", 4, 240)

    referencias([("oct", recortar(idx["oct"], cache)),
                 ("oct-stellar-brood", recortar(idx["oct-stellar-brood"], cache)),
                 ("oct-eclipse-herald", recortar(idx["oct-eclipse-herald"], cache)),
                 ("foreshadow", recortar(idx["foreshadow"], cache)),
                 ("swarmer", recortar(idx["swarmer"], cache)),
                 ("segment", recortar(idx["segment"], cache)),
                 ("malign", recortar(idx["malign-preview"], cache)),
                 ("disperse", recortar(idx["disperse-preview"], cache)),
                 ("assembly-drone", recortar(idx["assembly-drone"], cache))],
                IMAGENS / "referencias")

    SAIDA.mkdir(parents=True, exist_ok=True)
    with open(SAIDA / "catalogo.csv", "w", newline="", encoding="utf-8") as arq:
        w = csv.writer(arq)
        w.writerow(["nome", "pagina", "x", "y", "largura", "altura", "orig_l", "orig_a", "categoria"])
        for r in todas:
            w.writerow([r["name"], r["_pg"], r["left"], r["top"], r["w"], r["h"], r["ow"] or "", r["oh"] or "",
                        categoria(r["name"])])
    print(f"\nArquivos em {IMAGENS} e {SAIDA}")


if __name__ == "__main__":
    main()
