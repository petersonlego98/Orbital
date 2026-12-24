"""Blender --background --factory-startup --python-exit-code 1 --python tools/arachnus.py"""
import sys
from pathlib import Path
import bpy

sys.path.insert(0, str(Path(__file__).resolve().parent))
from sprites_para_3d import Camada, alturas, criar_objeto, niveis_por_cor, RAIZ
from modelos_para_jogo import converter, DESTINO, salvar_png
from tripo_para_sprite import ler_rgba, textura_estendida


def exportar(nome, limite):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    fonte = RAIZ / "sprites_separados" / (nome + ".png")
    rgba = ler_rgba(fonte)
    camada = Camada(fonte, None, None, False, max(rgba.shape[:2]))
    camada.nivel, camada.base, camada.degrau = alturas(camada, niveis_por_cor([camada]), 1.0)
    camada.folga = 0.0
    obj = criar_objeto(camada, "fiel")
    obj.data.materials.clear()
    arquivo = RAIZ / "out/arachnus" / (nome + ".blend")
    arquivo.parent.mkdir(parents=True, exist_ok=True)
    bpy.ops.wm.save_as_mainfile(filepath=str(arquivo))
    converter(nome, arquivo, limite)
    salvar_png(textura_estendida(nome, rgba), DESTINO / (nome + ".png"))


for nome in ("toxopid-leg-base", "toxopid-leg", "toxopid-foot", "toxopid-joint-base", "spectre", "scathe-preview"):
    exportar(nome, 1800 if nome in ("spectre", "scathe-preview") else 480)

