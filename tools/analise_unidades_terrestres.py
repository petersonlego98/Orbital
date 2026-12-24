"""Inventario e paletas exatas das unidades terrestres do Orbital.

Uso (na raiz do projeto, Python com Pillow):
    py -3.11 tools/analise_unidades_terrestres.py

Le sprites_separados/*.png (o recorte do atlas que o jogo desenha) e
tools/unidades_terrestres_dados.py. Somente leitura sobre os sprites. Grava:
    out/unidades_terrestres/inventario.json
    out/unidades_terrestres/inventario.md
    out/unidades_terrestres/paletas.csv
    docs/imagens/unidades_terrestres/prancha_unidades.png
"""

import colorsys
import csv
import json
from collections import Counter
from pathlib import Path

from PIL import Image, ImageDraw

from unidades_terrestres_dados import BY_NAME, RAIZ, UNITS, assets, parts_of, sprite_path

OUT = RAIZ / "out/unidades_terrestres"
IMGS = RAIZ / "docs/imagens/unidades_terrestres"


def paleta(caminho, top=8):
    im = Image.open(caminho).convert("RGBA")
    w, h = im.size
    px = im.load()
    cores = Counter()
    opacos = 0
    xs, ys = [], []
    for y in range(h):
        for x in range(w):
            r, g, b, a = px[x, y]
            if a > 127:
                cores[(r, g, b)] += 1
                opacos += 1
                xs.append(x)
                ys.append(y)
    itens = []
    for (r, g, b), n in cores.most_common(top):
        itens.append(dict(hex=f"#{r:02x}{g:02x}{b:02x}", rgb=[r, g, b], pixels=n,
                          pct=round(100 * n / opacos, 1)))
    bbox = [min(xs), min(ys), max(xs) - min(xs) + 1, max(ys) - min(ys) + 1] if xs else None
    return dict(tamanho=[w, h], opacos=opacos, bbox=bbox, total_cores=len(cores), top=itens)


def simetria(caminho):
    im = Image.open(caminho).convert("RGBA")
    w, h = im.size
    px = im.load()
    inter = uni = 0
    for y in range(h):
        for x in range(w):
            a = px[x, y][3] > 127
            b = px[w - 1 - x, y][3] > 127
            inter += a and b
            uni += a or b
    return round(inter / uni, 3) if uni else 0.0


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    IMGS.mkdir(parents=True, exist_ok=True)
    inventario = []
    linhas_csv = []
    for u in UNITS:
        partes = parts_of(u)
        sprites = assets(u)
        pal = {}
        for s in sprites:
            p = sprite_path(s)
            if not p.exists():
                raise FileNotFoundError(f"sprite ausente: {p}")
            pal[s] = paleta(p)
        inventario.append(dict(
            nome=u["name"], tipo=u["kind"], linha=u["line"], tier=u["tier"],
            hitSize=u["hit"], vida=u["hp"], armadura=u["armor"], velocidade=u["speed"],
            partes=partes, sprites=sprites, paletas=pal, simetria=simetria(sprite_path(u["name"])),
        ))
        for s, p in pal.items():
            linhas_csv.append([u["name"], s, p["tamanho"][0], p["tamanho"][1], p["opacos"], p["total_cores"],
                               " ".join(f"{c['hex']}:{c['pct']}%" for c in p["top"])])

    with open(OUT / "inventario.json", "w", encoding="utf-8") as arq:
        json.dump(inventario, arq, ensure_ascii=False, indent=1)
    with open(OUT / "paletas.csv", "w", newline="", encoding="utf-8") as arq:
        w = csv.writer(arq)
        w.writerow(["unidade", "sprite", "largura", "altura", "pixels_opacos", "total_cores", "paleta_top"])
        w.writerows(linhas_csv)

    # relatorio legivel
    linhas = ["# Inventario das unidades terrestres e paletas exatas", "",
              "Fonte dos sprites: `sprites_separados/` (recorte do atlas `core/assets/sprites`).",
              "Fonte das camadas/armas: `core/src/orbital/content/UnitTypes.java`.", "",
              f"Total: **{len(UNITS)} unidades terrestres** "
              f"({sum(1 for u in UNITS if u['line'].startswith('Serpulo'))} de Serpulo, "
              f"{sum(1 for u in UNITS if u['line'].startswith('Erekir'))} de Erekir).", "",
              "| Unidade | Linha | Tipo | T | hitSize | Vida | Armadura | Sprites (camadas) | Cores do corpo |",
              "|---|---|---|---:|---:|---:|---:|---|---|"]
    for it in inventario:
        corpo = it["paletas"].get(it["nome"]) or it["paletas"][it["sprites"][0]]
        cores = " · ".join(f"`{c['hex']}` {c['pct']}%" for c in corpo["top"][:5])
        linhas.append(f"| **{it['nome']}** | {it['linha']} | {it['tipo']} | {it['tier']} | {it['hitSize']:g} | "
                      f"{it['vida']} | {it['armadura']} | {', '.join(it['sprites'])} | {cores} |")
    linhas += ["", "## Paletas por sprite (top 8 cores opacas, % dos pixels opacos)", ""]
    for it in inventario:
        linhas.append(f"### {it['nome']}")
        for s, p in it["paletas"].items():
            cores = " · ".join(f"`{c['hex']}` {c['pct']}% ({c['pixels']}px)" for c in p["top"])
            linhas.append(f"- **{s}** {p['tamanho'][0]}×{p['tamanho'][1]}, {p['opacos']} px opacos, "
                          f"{p['total_cores']} cores: {cores}")
        linhas.append("")
    (OUT / "inventario.md").write_text("\n".join(linhas), encoding="utf-8")

    # prancha unica
    cel, cols = 190, 7
    rows = (len(UNITS) + cols - 1) // cols
    folha = Image.new("RGBA", (cols * cel, rows * (cel + 30)), (18, 20, 26, 255))
    d = ImageDraw.Draw(folha)
    for i, u in enumerate(UNITS):
        im = Image.open(sprite_path(u["name"])).convert("RGBA")
        escala = min((cel - 24) / im.size[0], (cel - 24) / im.size[1], 4)
        im = im.resize((max(1, int(im.size[0] * escala)), max(1, int(im.size[1] * escala))), Image.NEAREST)
        x = (i % cols) * cel + (cel - im.size[0]) // 2
        y = (i // cols) * (cel + 30) + 6 + (cel - im.size[1]) // 2
        folha.alpha_composite(im, (x, y))
        d.text(((i % cols) * cel + 8, (i // cols) * (cel + 30) + cel + 6),
               f"{u['name']}  {u['kind']}  T{u['tier']}", fill=(232, 232, 232, 255))
    folha.convert("RGB").save(IMGS / "prancha_unidades.png")

    print(f"{len(UNITS)} unidades terrestres; {len(linhas_csv)} sprites medidos.")
    print(f"Relatorios em {OUT} e prancha em {IMGS / 'prancha_unidades.png'}")
    for u in UNITS:
        pals = next(x for x in inventario if x["nome"] == u["name"])["paletas"]
        corpo = pals.get(u["name"]) or pals[assets(u)[0]]
        print(f"{u['name']:10s} {u['kind']:5s} T{u['tier']} hit={u['hit']:>2g} "
              f"corpo {corpo['tamanho'][0]}x{corpo['tamanho'][1]} {corpo['total_cores']:3d} cores  "
              + " ".join(f"{c['hex']}:{c['pct']}%" for c in corpo["top"][:4]))


if __name__ == "__main__":
    main()
