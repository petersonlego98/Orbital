"""Blender --background --factory-startup --python-exit-code 1 --python tools/batalha_tripo.py [-- nomes]"""
import sys
from math import pi
from pathlib import Path

import bpy
from mathutils import Matrix

sys.path.insert(0, str(Path(__file__).resolve().parent))
from modelos_para_jogo import DESTINO, RAIZ, TRIPO, converter, salvar_png
from tripo_para_sprite import importar, reduzir, encaixar, ler_rgba, textura_estendida

LOTE = {
    "oct-brood": ("oct-stellar-brood", 10000),
    "zenith-brood": ("zenith-stellar-brood", 4000),
    "flare-brood": ("flare-stellar-brood", 3000),
    "disperse": ("disperse-preview", 5000),
    "segment": ("segment", 2500),
}


def preparar(nome):
    sprite, limite = LOTE[nome]
    bpy.ops.wm.read_factory_settings(use_empty=True)
    rgba = ler_rgba(RAIZ / "sprites_separados" / f"{sprite}.png")
    objeto = importar(RAIZ / "3d" / f"{sprite}.glb")
    # O Tripo colocou a silhueta no plano YZ do GLB nestas quatro malhas.
    if nome != "segment":
        objeto.data.transform(Matrix.Rotation(pi / 2, 4, "Z"))
    else:
        # A Segment veio inclinada nos três eixos. Alinhamento medido pela silhueta do PNG.
        objeto.data.transform(Matrix((
            (0.688, 0.7257106, 0.000404),
            (-0.5980556, 0.5672936, -0.5661338),
            (-0.4110784, 0.3892585, 0.8243133),
        )).to_4x4())
    reduzir(objeto, limite)
    encaixar(objeto, rgba, 0.35)
    objeto.data.materials.clear()
    objeto.name = nome
    arquivo = TRIPO / nome / f"{nome}.blend"
    arquivo.parent.mkdir(parents=True, exist_ok=True)
    bpy.ops.wm.save_as_mainfile(filepath=str(arquivo))
    converter(nome, arquivo, limite)
    salvar_png(textura_estendida(nome, rgba), DESTINO / f"{nome}.png")


if __name__ == "__main__":
    for nome in (sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else LOTE):
        preparar(nome)
