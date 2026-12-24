"""Gera os modelos 3D das unidades terrestres, dentro do Blender.

Uso (PowerShell, na raiz do projeto):
    & D:\\Blender\\blender.exe --background --factory-startup --python-exit-code 1 --python tools/unidades_terrestres_3d.py -- todas
    ... -- dagger stell conquer          (so esses sprites)
    ... -- todas --limite 3000           (forca um limite de triangulos, para calibrar)

Cada sprite de camada vira um modelo `unit-<sprite>` em core/assets/models (.o3d + .png),
com .blend/.glb em out/unidades3d/<sprite>/. Reaproveita o mesmo pipeline da batalha 3D:
extrusao fiel de sprites_para_3d.py (material fiel, sem luz) e o conversor de modelos_para_jogo.py.
"""

import sys
from pathlib import Path

import bpy

sys.path.insert(0, str(Path(__file__).resolve().parent))
from sprites_para_3d import Camada, alturas, criar_objeto, niveis_por_cor, RAIZ  # noqa: E402
from modelos_para_jogo import converter, DESTINO, salvar_png  # noqa: E402
from tripo_para_sprite import ler_rgba, textura_estendida  # noqa: E402
from unidades_terrestres_dados import UNITS, assets, model_name  # noqa: E402

SAIDA = RAIZ / "out/unidades3d"

# Orcamento de triangulos por sprite. A fidelidade da vista de topo cai quando o DECIMATE
# colapsa demais: sprites de ate ~1.200 px opacos cabem inteiros; os grandes recebem mais tris.
# Ajustado com tools/conferir_unidades_3d.py (meta: cor >= 0,98 e IoU >= 0,97).
LIMITES_ESPECIAIS = {"vela": 14000, "corvus": 16000, "vanquish": 16000, "tecta": 12000}


def limite_de(sprite, forcar=None, rgba=None):
    if forcar:
        return forcar
    if sprite in LIMITES_ESPECIAIS:
        return LIMITES_ESPECIAIS[sprite]
    if rgba is None:
        rgba = ler_rgba(RAIZ / "sprites_separados" / (sprite + ".png"))
    px = int((rgba[..., 3] > 127).sum())
    if px <= 1200:
        return 6000
    if px <= 3000:
        return 7000
    if px <= 6000:
        return 8000
    if px <= 12000:
        return 10000
    if px <= 20000:
        return 12000
    return 16000


def exportar(sprite, forcar=None):
    nome = model_name(sprite)
    fonte = RAIZ / "sprites_separados" / (sprite + ".png")
    if not fonte.exists():
        raise FileNotFoundError(f"prite ausente: {fonte}")
    bpy.ops.wm.read_factory_settings(use_empty=True)
    rgba = ler_rgba(fonte)
    if (rgba[..., 3] > 0).sum() == 0:
        print(f"PULADO {sprite}: sprite vazio (sem pixels visiveis)")
        return None, None
    lado = max(rgba.shape[:2])
    camada = Camada(fonte, None, None, False, lado)
    camada.nivel, camada.base, camada.degrau = alturas(camada, niveis_por_cor([camada]), 1.0)
    camada.folga = 0.0

    obj = criar_objeto(camada, "fiel")
    obj.name = nome
    obj.data.name = nome
    obj.data.materials.clear()
    arquivo = SAIDA / sprite / (nome + ".blend")
    arquivo.parent.mkdir(parents=True, exist_ok=True)
    bpy.ops.wm.save_as_mainfile(filepath=str(arquivo))

    limite = limite_de(sprite, forcar, rgba)
    converter(nome, arquivo, limite)
    salvar_png(textura_estendida(nome, rgba), DESTINO / (nome + ".png"))
    return nome, limite


def main():
    argv = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    forcar = None
    nomes = []
    i = 0
    while i < len(argv):
        if argv[i] == "--limite":
            forcar = int(argv[i + 1])
            i += 2
        else:
            nomes.append(argv[i])
            i += 1
    todos = list(dict.fromkeys(s for u in UNITS for s in assets(u)))
    if not nomes or nomes == ["todas"]:
        nomes = todos
    elif nomes == ["corpos"]:
        nomes = [u["name"] for u in UNITS if u["kind"] != "crawl"] + [f"{u['name']}-segment{i}" for u in UNITS if u["kind"] == "crawl" for i in range(u["segments"])]
    ruins = [n for n in nomes if n not in todos]
    if ruins:
        raise SystemExit(f"sprites desconhecidos: {', '.join(ruins)}")
    SAIDA.mkdir(parents=True, exist_ok=True)
    for n in nomes:
        nome, limite = exportar(n, forcar)
        if nome is not None:
            print(f"GERADO {n} -> {nome} (limite {limite})")
    print(f"=== {len(nomes)} sprites processados; modelos em {DESTINO} ===")


if __name__ == "__main__":
    try:
        main()
        codigo = 0
    except Exception:
        import traceback
        traceback.print_exc()
        codigo = 1
    sys.stdout.flush()
    sys.exit(codigo)
