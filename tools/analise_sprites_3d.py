"""Analisa os sprites 2D usados (ou candidatos) na batalha 3D e gera as imagens de apoio.

Uso (na raiz do projeto, Python com Pillow):
    python tools/analise_sprites_3d.py

Somente leitura sobre os sprites. Gera:
    docs/imagens/analise_sprites_3d/prancha_sprites.png        sprites recortados e ampliados
    docs/imagens/analise_sprites_3d/prancha_modelos_atuais.png renders dos modelos .blend ja gerados
    docs/imagens/analise_sprites_3d/referencias/<nome>.png     sprite no bbox, 1024x1024, fundo neutro
    out/analise_sprites/medicoes.csv                           todas as medicoes em CSV

As medicoes impressas no fim sao as mesmas que o relatorio
docs/ANALISE_SPRITES_BATALHA_3D.md cita. Nao altera nenhum asset do jogo.
"""

import csv
import colorsys
import struct
from collections import Counter
from pathlib import Path

from PIL import Image, ImageDraw

RAIZ = Path(__file__).resolve().parent.parent
SPRITES = RAIZ / "core/assets-raw/sprites"
MODELOS = RAIZ / "core/assets/models"
IMAGENS = RAIZ / "docs/imagens/analise_sprites_3d"
SAIDA = RAIZ / "out/analise_sprites"

# (chave, arquivo, papel na batalha 3D)
PRINCIPAIS = [
    ("oct", "units/oct.png", "casco da nave do jogador (Kind.oct) e RemoteOct"),
    ("oct-stellar-brood", "units/oct-stellar-brood.png", "textura da variante inimiga (boss brood)"),
    ("oct-eclipse-herald", "units/oct-eclipse-herald.png", "variante de textura do mesmo casco"),
    ("foreshadow", "blocks/turrets/foreshadow.png", "torre montada (Gun.foreshadow)"),
    ("swarmer", "blocks/turrets/swarmer.png", "torre montada (Gun.swarmer)"),
    ("segment", "blocks/defense/segment.png", "torre montada (Gun.segment)"),
    ("malign", "blocks/turrets/malign/malign-preview.png", "torre montada (Gun.malign)"),
    ("disperse", "blocks/turrets/disperse/disperse-preview.png", "torre montada (Gun.disperse)"),
]

# sprites de apoio: camadas e brilho das torres compostas
APOIO = [
    ("foreshadow-heat", "blocks/turrets/foreshadow-heat.png"),
    ("malign-main", "blocks/turrets/malign/malign-main.png"),
    ("malign-mouth", "blocks/turrets/malign/malign-mouth.png"),
    ("malign-end", "blocks/turrets/malign/malign-end.png"),
    ("malign-front-l", "blocks/turrets/malign/malign-front-l.png"),
    ("malign-front-r", "blocks/turrets/malign/malign-front-r.png"),
    ("malign-back-l", "blocks/turrets/malign/malign-back-l.png"),
    ("malign-back-r", "blocks/turrets/malign/malign-back-r.png"),
    ("malign-mid", "blocks/turrets/malign/malign-mid.png"),
    ("malign-spine-l", "blocks/turrets/malign/malign-spine-l.png"),
    ("malign-spine-r", "blocks/turrets/malign/malign-spine-r.png"),
    ("malign-mouth-heat", "blocks/turrets/malign/malign-mouth-heat.png"),
    ("malign-front-heat", "blocks/turrets/malign/malign-front-heat.png"),
    ("malign-back-heat", "blocks/turrets/malign/malign-back-heat.png"),
    ("malign-mid-heat", "blocks/turrets/malign/malign-mid-heat.png"),
    ("malign-spine-heat", "blocks/turrets/malign/malign-spine-heat.png"),
    ("disperse-mid", "blocks/turrets/disperse/disperse-mid.png"),
    ("disperse-blade-l", "blocks/turrets/disperse/disperse-blade-l.png"),
    ("disperse-blade-r", "blocks/turrets/disperse/disperse-blade-r.png"),
    ("disperse-side-l", "blocks/turrets/disperse/disperse-side-l.png"),
    ("disperse-side-r", "blocks/turrets/disperse/disperse-side-r.png"),
    ("disperse-mid-heat", "blocks/turrets/disperse/disperse-mid-heat.png"),
    ("disperse-blade-heat", "blocks/turrets/disperse/disperse-blade-heat.png"),
]

# modelos .o3d que a batalha 3D usa hoje (chave = nome do arquivo)
MODELOS_BATALHA = ["oct", "malign", "foreshadow", "disperse", "swarmer", "segment", "drone", "portal",
                   "artifact", "ruin", "rock", "rock-low", "shard", "sphere"]

# renders de conferencia que ja existem em out/ (para a prancha comparativa)
RENDERS = [
    ("oct", "out/tripo3d/oct/oct-perspectiva.png"),
    ("malign", "out/tripo3d/malign/malign-perspectiva.png"),
    ("foreshadow", "out/tripo3d/foreshadow/foreshadow-perspectiva.png"),
    ("swarmer", "out/tripo3d/swarmer/swarmer-perspectiva.png"),
    ("disperse", "out/torres3d/disperse/disperse-perspectiva.png"),
    ("segment", "out/torres3d/segment/segment-perspectiva.png"),
]


def abrir(rel):
    return Image.open(SPRITES / rel).convert("RGBA")


def medir(rel):
    im = abrir(rel)
    w, h = im.size
    px = im.load()
    xs, ys, op = [], [], Counter()
    semi = 0
    mask = [[False] * w for _ in range(h)]
    for y in range(h):
        for x in range(w):
            r, g, b, a = px[x, y]
            if a > 0:
                xs.append(x)
                ys.append(y)
                if a > 127:
                    mask[y][x] = True
                    op[(r, g, b)] += 1
                else:
                    semi += 1
    if not xs:
        return None
    x0, y0, x1, y1 = min(xs), min(ys), max(xs) + 1, max(ys) + 1
    inter = uni = 0
    for y in range(h):
        row = mask[y]
        for x in range(w):
            a1, a2 = row[x], row[w - 1 - x]
            if a1 and a2:
                inter += 1
            if a1 or a2:
                uni += 1
    total_op = sum(op.values())
    paleta = []
    for (r, g, b), n in op.most_common(8):
        hh, ss, vv = colorsys.rgb_to_hsv(r / 255, g / 255, b / 255)
        paleta.append((f"#{r:02x}{g:02x}{b:02x}", n, 100 * n / total_op, hh * 360, ss, vv))
    return dict(tela=(w, h), bbox=(x0, y0, x1 - x0, y1 - y0), largura=x1 - x0, altura=y1 - y0,
                cobertura=len(xs) / (w * h), semi=semi / len(xs), simetria=inter / uni if uni else 0,
                cores=len(op), opacos=total_op, paleta=paleta)


def mascara(rel):
    im = abrir(rel)
    w, h = im.size
    px = im.load()
    return [[px[x, y][3] > 127 for x in range(w)] for y in range(h)], w, h


def iou(a, b):
    """IoU das silhuetas alinhadas pelo centro (sprites da mesma tela)."""
    ma, wa, ha = a
    mb, wb, hb = b
    inter = uni = 0
    for y in range(max(ha, hb)):
        for x in range(max(wa, wb)):
            xa, xb = x + (wa - max(wa, wb)) // 2, x + (wb - max(wa, wb)) // 2
            ya, yb = y + (ha - max(ha, hb)) // 2, y + (hb - max(ha, hb)) // 2
            v1 = ma[ya][xa] if 0 <= ya < ha and 0 <= xa < wa else False
            v2 = mb[yb][xb] if 0 <= yb < hb and 0 <= xb < wb else False
            if v1 and v2:
                inter += 1
            if v1 or v2:
                uni += 1
    return inter / uni if uni else 0


def perfil(rel, faixas=12):
    im = abrir(rel)
    w, h = im.size
    px = im.load()
    ys = [y for y in range(h) if any(px[x, y][3] > 127 for x in range(w))]
    xs = [x for x in range(w) if any(px[x, y][3] > 127 for y in range(h))]
    y0, y1, x0, x1 = min(ys), max(ys), min(xs), max(xs)
    larg, alt = x1 - x0 + 1, y1 - y0 + 1
    linhas = []
    for i in range(faixas):
        ya = y0 + round(i * (alt - 1) / (faixas - 1))
        row = [x for x in range(x0, x1 + 1) if px[x, ya][3] > 127]
        linhas.append((100 * i / (faixas - 1), row[-1] - row[0] + 1 if row else 0, 100 * (row[-1] - row[0] + 1) / larg if row else 0))
    return larg, alt, linhas


def ler_o3d(nome):
    p = MODELOS / f"{nome}.o3d"
    if not p.exists():
        return None
    b = p.read_bytes()
    n = struct.unpack(">i", b[4:8])[0]
    meia = struct.unpack(">3f", b[8:20])
    tex = MODELOS / f"{nome}.png"
    ts = Image.open(tex).size if tex.exists() else None
    return dict(tris=n // 3, meia=meia, textura=ts, kb=p.stat().st_size // 1024)


def recortar(rel):
    im = abrir(rel)
    bbox = im.getbbox()
    return im.crop(bbox) if bbox else im


def prancha_sprites(destino):
    cel, cols = 360, 4
    linhas = (len(PRINCIPAIS) + cols - 1) // cols
    folha = Image.new("RGBA", (cols * cel, linhas * (cel + 34)), (18, 20, 26, 255))
    d = ImageDraw.Draw(folha)
    for i, (nome, rel, _) in enumerate(PRINCIPAIS):
        im = recortar(rel)
        w, h = im.size
        escala = min((cel - 24) / w, (cel - 24) / h)
        im = im.resize((max(1, int(w * escala)), max(1, int(h * escala))), Image.NEAREST)
        x = (i % cols) * cel + (cel - im.size[0]) // 2
        y = (i // cols) * (cel + 34) + (cel - im.size[1]) // 2
        folha.alpha_composite(im, (x, y))
        d.text(((i % cols) * cel + 8, (i // cols) * (cel + 34) + cel + 8),
               f"{nome}  {w}x{h}px  tela {abrir(rel).size[0]}", fill=(232, 232, 232, 255))
    destino.parent.mkdir(parents=True, exist_ok=True)
    folha.save(destino)


def prancha_modelos(destino):
    cel = 380
    folha = Image.new("RGBA", (3 * cel, 2 * cel), (18, 20, 26, 255))
    d = ImageDraw.Draw(folha)
    for i, (nome, rel) in enumerate(RENDERS):
        p = RAIZ / rel
        if not p.exists():
            continue
        im = Image.open(p).convert("RGBA")
        im.thumbnail((cel - 12, cel - 28))
        x, y = (i % 3) * cel + (cel - im.size[0]) // 2, (i // 3) * cel + 4
        folha.alpha_composite(im, (x, y))
        d.text(((i % 3) * cel + 10, (i // 3) * cel + cel - 20), nome, fill=(232, 232, 232, 255))
    folha.save(destino)


def referencias(pasta):
    pasta.mkdir(parents=True, exist_ok=True)
    lado, margem = 1024, 0.08
    for nome, rel, _ in PRINCIPAIS:
        im = recortar(rel)
        w, h = im.size
        util = lado * (1 - 2 * margem)
        escala = min(util / w, util / h)
        im = im.resize((max(1, int(w * escala)), max(1, int(h * escala))), Image.NEAREST)
        fundo = Image.new("RGBA", (lado, lado), (32, 36, 44, 255))
        fundo.alpha_composite(im, ((lado - im.size[0]) // 2, (lado - im.size[1]) // 2))
        fundo.convert("RGB").save(pasta / f"{nome}.png", optimize=True)


def main():
    IMAGENS.mkdir(parents=True, exist_ok=True)
    SAIDA.mkdir(parents=True, exist_ok=True)
    prancha_sprites(IMAGENS / "prancha_sprites.png")
    prancha_modelos(IMAGENS / "prancha_modelos_atuais.png")
    referencias(IMAGENS / "referencias")

    linhas_csv = []
    print("== SPRITES PRINCIPAIS")
    med = {}
    for nome, rel, papel in PRINCIPAIS:
        m = medir(rel)
        med[nome] = m
        x0, y0, bw, bh = m["bbox"]
        print(f"{nome:18s} tela={m['tela'][0]}x{m['tela'][1]} bbox=({x0},{y0},{bw},{bh}) "
              f"L/A={bw / bh:.3f} cob={m['cobertura']:.2f} semi={m['semi']:.2f} sim={m['simetria']:.2f} "
              f"cores={m['cores']} op={m['opacos']}")
        for hexa, n, pct, hh, ss, vv in m["paleta"]:
            print(f"      {hexa} {n:6d}px {pct:5.1f}%  matiz={hh:3.0f} sat={ss:.2f} val={vv:.2f}")
        linhas_csv.append([nome, rel, m["tela"][0], m["tela"][1], x0, y0, bw, bh, round(bw / bh, 3),
                           round(m["cobertura"], 3), round(m["semi"], 3), round(m["simetria"], 3), m["cores"],
                           " ".join(f"{h}:{p:.1f}%" for h, _, p, _, _, _ in m["paleta"])])

    print("\n== SILHUETAS DAS VARIANTES DO OCT")
    base = mascara(PRINCIPAIS[0][1])
    for nome, rel, _ in PRINCIPAIS[1:3]:
        print(f"{nome:18s} IoU com oct = {iou(base, mascara(rel)):.3f}")

    print("\n== SPRITES DE APOIO (camadas e brilho)")
    for nome, rel in APOIO:
        m = medir(rel)
        if m is None:
            print(f"{nome:18s} vazio")
            continue
        x0, y0, bw, bh = m["bbox"]
        print(f"{nome:18s} tela={m['tela'][0]}x{m['tela'][1]} bbox=({x0},{y0},{bw},{bh}) cores={m['cores']} "
              f"semi={m['semi']:.2f}")
        linhas_csv.append([nome, rel, m["tela"][0], m["tela"][1], x0, y0, bw, bh, round(bw / bh, 3),
                           round(m["cobertura"], 3), round(m["semi"], 3), round(m["simetria"], 3), m["cores"], ""])

    print("\n== PERFIL DE LARGURA (oct e torres)")
    for nome, rel, _ in PRINCIPAIS:
        if nome == "oct-stellar-brood" or nome == "oct-eclipse-herald":
            continue
        larg, alt, linhas = perfil(rel)
        print(f"{nome}: {larg}x{alt}")
        print("   " + "  ".join(f"{p:.0f}%:{l:.0f}%" for p, _, l in linhas))

    print("\n== MODELOS 3D ATUAIS (core/assets/models)")
    deitados = {"oct", "malign", "foreshadow", "disperse", "swarmer", "segment", "drone", "portal"}
    for nome in MODELOS_BATALHA:
        o = ler_o3d(nome)
        if o is None:
            print(f"{nome:12s} ausente")
            continue
        mx, my, mz = o["meia"]
        if nome in deitados:
            planta = max(2 * mx, 2 * mz)
            print(f"{nome:12s} tris={o['tris']:6d} planta=({2 * mx:.3f},{2 * mz:.3f}) "
                  f"altura={2 * my:.3f} altura/planta={2 * my / planta:.3f} "
                  f"textura={o['textura']} {o['kb']}KB")
        else:
            print(f"{nome:12s} tris={o['tris']:6d} extensao=({2 * mx:.3f},{2 * my:.3f},{2 * mz:.3f}) "
                  f"eixo_fino={2 * min(mx, my, mz):.3f} textura={o['textura']} {o['kb']}KB")

    with open(SAIDA / "medicoes.csv", "w", newline="", encoding="utf-8") as arq:
        w = csv.writer(arq)
        w.writerow(["nome", "arquivo", "tela_l", "tela_a", "bbox_x", "bbox_y", "bbox_l", "bbox_a", "L/A",
                    "cobertura", "semi", "simetria", "cores", "paleta"])
        w.writerows(linhas_csv)
    print(f"\nArquivos em {IMAGENS} e {SAIDA}")


if __name__ == "__main__":
    main()
