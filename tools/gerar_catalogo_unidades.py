"""Gera core/assets/models/units3d.json: o catalogo 3D das unidades terrestres.

Uso: py -3.11 tools/gerar_catalogo_unidades.py

Le tools/unidades_terrestres_dados.py e mede os PNGs em sprites_separados/. O catalogo
guarda, por unidade, as partes (modelo .o3d, sprite de origem, tamanho em px), as armas
com offsets em px de sprite (offset do UnitTypes.java x 4, porque 4 px = 1 unidade de
mundo) e os parametros de perna/segmento necessarios para a pose.
"""

import csv
import json
from pathlib import Path

from PIL import Image

from unidades_terrestres_dados import RAIZ, SEP, UNITS, assets, model_name

DESTINO = RAIZ / "core/assets/models/units3d.json"
ESCALA = 4
# tamanho em px de sprite do modelo montado (largura, comprimento): base da escala do modelo unico
TAMANHOS_TRIPO = RAIZ / "modelos_tripo/indice.csv"
MODELOS = RAIZ / "core/assets/models"


def tamanhos_tripo():
    with open(TAMANHOS_TRIPO, encoding="utf-8") as arq:
        return {l["unidade"]: (int(l["largura_px"]), int(l["comprimento_px"])) for l in csv.DictReader(arq)}


def modelo_tripo(nome, px):
    """Malha unica melhorada no Tripo 3D (tools/unidades_tripo_para_jogo.py): corpo + contorno."""
    if px is None:
        return None
    modelo = f"unit3d-{nome}"
    for arquivo in (f"{modelo}.o3d", f"{modelo}.png", f"{modelo}-contorno.o3d"):
        if not (MODELOS / arquivo).exists():
            raise FileNotFoundError(f"modelo do jogo ausente: {MODELOS / arquivo} (rode tools/unidades_tripo_para_jogo.py)")
    w, h = px
    return dict(model=modelo, outline=f"{modelo}-contorno", w=w, h=h)


def peca(sprite):
    if not sprite:
        return None
    p = SEP / f"{sprite}.png"
    if not p.exists():
        raise FileNotFoundError(f"sprite ausente: {p}")
    im = Image.open(p).convert("RGBA")
    if im.getbbox() is None:
        return None  # merui-weapon e totalmente transparente
    w, h = im.size
    return dict(model=model_name(sprite), sprite=sprite, w=w, h=h)


def unidade(u, tripo=None):
    d = dict(name=u["name"], kind=u["kind"], line=u["line"], tier=u["tier"], hitSize=u["hit"],
             health=u["hp"], armor=u["armor"], speed=u["speed"], sprites=assets(u))
    if u["kind"] == "crawl":
        d["body"] = None
        d["segments"] = [peca(f"{u['name']}-segment{i}") for i in range(u["segments"])]
        d["segmentSpacing"] = u["hit"]
        d["segmentScl"] = u["segmentScl"]
        d["segmentPhase"] = u["segmentPhase"]
        d["segmentMag"] = u["segmentMag"]
    else:
        d["body"] = peca(u["name"])
    if u["kind"] == "mech":
        d["base"] = peca(u["base"])
        d["leg"] = peca(u["leg"])
    elif u["kind"] == "legs":
        d["base"] = peca(u.get("base"))
        d["leg"] = peca(u["leg"])
        d["legBase"] = peca(u.get("legBase"))
        d["joint"] = peca(u.get("joint"))
        d["jointBase"] = peca(u.get("jointBase"))
        d["foot"] = peca(u.get("foot"))
        for k in ("legCount", "legLength", "legBaseOffset", "legExtension", "legStraightness",
                  "baseLegStraightness", "lockLegBase", "legLengthScl"):
            d[k] = u[k]
        d["legStraightLength"] = u.get("legStraightLength", 1.0)
    elif u["kind"] == "tank":
        d["treads"] = peca(u["treads"])
    armas = []
    for sprite, x, y, mirror, rotate, base_rot, top in u["weapons"]:
        p = peca(sprite)
        if p is None:
            continue
        p.update(x=x * ESCALA, y=y * ESCALA, mirror=mirror, rotate=rotate, baseRotation=base_rot, top=top)
        armas.append(p)
    d["weapons"] = armas
    t = modelo_tripo(u["name"], (tripo or {}).get(u["name"]))
    if t is not None:
        d["tripo"] = t
    return d


def main():
    tripo = tamanhos_tripo() if TAMANHOS_TRIPO.exists() else {}
    catalogo = dict(scale=ESCALA, units=[unidade(u, tripo) for u in UNITS])
    DESTINO.write_text(json.dumps(catalogo, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
    total = sum(len(u["sprites"]) for u in catalogo["units"])
    modelos = sum(1 for u in catalogo["units"] if "tripo" in u)
    print(f"{len(catalogo['units'])} unidades, {total} referencias de sprite, {modelos} modelos unicos do Tripo em {DESTINO}")


if __name__ == "__main__":
    main()
