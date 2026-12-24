"""Converte os modelos melhorados das unidades (modelos_tripo/melhorados) para o formato do jogo.

Uso (PowerShell, na raiz do projeto):
    & D:\\Blender\\blender.exe --background --factory-startup --python-exit-code 1 --python tools/unidades_tripo_para_jogo.py -- todas
    ... -- dagger quasar            (so essas unidades)

Le modelos_tripo/melhorados/<nome>/<nome>.blend (1 malha, 2 materiais: corpo com a textura e o
contorno preto) e grava em core/assets/models/:
    unit3d-<nome>.o3d            corpo: malha unica, textura da paleta restaurada
    unit3d-<nome>.png            textura do corpo (copia de <nome>-textura.png)
    unit3d-<nome>-contorno.o3d   casca invertida do contorno, mesma extensao do corpo
Formato .o3d igual ao de modelos_para_jogo.py: "O3D1", n de vertices, meia-extensao x/y/z,
14 bytes por vertice (posicao int16 fracao da meia-extensao, uv uint16, normal int8, luz int8).
Convencao do jogo: +Y para cima, frente em -Z, modelo centrado, lado maior = 1.
Os dois arquivos da unidade sao normalizados pela MESMA caixa (corpo + contorno), entao a mesma
matriz de transformacao encaixa o contorno em volta do corpo. A luz/oclusao vai neutra (127):
as unidades sao desenhadas com o shader sem luz (shaders/unit3d.*).
"""

import csv
import shutil
import sys
from pathlib import Path

import bpy
import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
from modelos_para_jogo import DESTINO  # noqa: E402
from sprites_para_3d import RAIZ  # noqa: E402
from unidades_terrestres_dados import UNITS  # noqa: E402

MELHORADOS = RAIZ / "modelos_tripo/melhorados"
INDICE_PX = RAIZ / "modelos_tripo/indice.csv"  # tamanho em px do modelo montado (largura, comprimento, altura)
SAIDA = RAIZ / "out/unidades_tripo_jogo"


def tamanhos_px():
    """largura, comprimento e altura em px de sprite do modelo montado de cada unidade."""
    with open(INDICE_PX, encoding="utf-8") as arq:
        return {l["unidade"]: (int(l["largura_px"]), int(l["comprimento_px"]), int(l["altura_px"]))
                for l in csv.DictReader(arq)}


def abrir(origem):
    bpy.ops.wm.open_mainfile(filepath=str(origem))
    objs = [o for o in bpy.context.scene.objects if o.type == "MESH"]
    if len(objs) != 1:
        raise RuntimeError(f"{origem.name}: esperava 1 malha, achei {len(objs)}")
    obj = objs[0]
    bpy.context.view_layer.objects.active = obj
    obj.select_set(True)
    mod = obj.modifiers.new("tri", "TRIANGULATE")
    bpy.ops.object.modifier_apply(modifier=mod.name)
    return obj


def dados_da_malha(obj):
    """Posicoes (por loop, em coordenadas do jogo), normais, UVs e material de cada loop."""
    malha = obj.data
    n = len(malha.loops)
    if n % 3:
        raise RuntimeError(f"{obj.name}: {n} loops nao e multiplo de 3 depois de triangular")
    co = np.empty(len(malha.vertices) * 3, dtype=np.float32)
    malha.vertices.foreach_get("co", co)
    co = co.reshape(-1, 3).astype(np.float64)
    matriz = np.array(obj.matrix_world, dtype=np.float64)
    co = co @ matriz[:3, :3].T + matriz[:3, 3]
    # Blender (frente -Y, Z para cima) -> jogo (frente -Z, Y para cima): (x, y, z) -> (-x, z, y)
    co = np.stack([-co[:, 0], co[:, 2], co[:, 1]], 1)

    indice = np.empty(n, dtype=np.int32)
    malha.loops.foreach_get("vertex_index", indice)

    nor = np.empty(n * 3, dtype=np.float32)
    malha.corner_normals.foreach_get("vector", nor)
    nor = nor.reshape(-1, 3).astype(np.float64) @ matriz[:3, :3].T
    nor = np.stack([-nor[:, 0], nor[:, 2], nor[:, 1]], 1)
    nor /= np.maximum(np.linalg.norm(nor, axis=1, keepdims=True), 1e-9)

    uv = np.zeros((n, 2), dtype=np.float64)
    if malha.uv_layers.active:
        bruto = np.empty(n * 2, dtype=np.float32)
        malha.uv_layers.active.data.foreach_get("uv", bruto)
        uv = bruto.reshape(-1, 2).astype(np.float64)
        uv[:, 1] = 1 - uv[:, 1]

    material_face = np.empty(len(malha.polygons), dtype=np.int32)
    malha.polygons.foreach_get("material_index", material_face)
    material_loop = np.repeat(material_face, 3)
    return co[indice], nor, uv, material_loop


def indices_dos_materiais(malha):
    corpo = contorno = None
    for i, mat in enumerate(malha.materials):
        if mat is None:
            continue
        if mat.name.endswith("-contorno"):
            contorno = i
        else:
            corpo = i
    if corpo is None or contorno is None:
        raise RuntimeError(f"{malha.name}: esperava os materiais corpo e contorno, achei "
                           f"{[m.name if m else None for m in malha.materials]}")
    return corpo, contorno


def escrever_o3d(caminho, pos, nor, uv, meia):
    n = len(pos)
    dados = np.zeros(n, dtype=[("p", ">i2", 3), ("t", ">u2", 2), ("n", "i1", 3), ("z", "i1")])
    dados["p"] = np.rint(np.clip(pos, -1, 1) * 32767)
    dados["t"] = np.rint(np.clip(uv, 0, 1) * 65535)
    dados["n"] = np.rint(np.clip(nor, -1, 1) * 127)
    dados["z"] = 127  # oclusao neutra: as unidades usam o shader sem luz
    with open(caminho, "wb") as arq:
        arq.write(b"O3D1" + np.array([n], dtype=">i4").tobytes() + meia.astype(">f4").tobytes())
        arq.write(dados.tobytes())
    return n


def conferir_o3d(caminho, vertices_esperados, meia_esperada):
    bruto = caminho.read_bytes()
    if bruto[:4] != b"O3D1":
        raise RuntimeError(f"{caminho.name}: assinatura invalida")
    n = int.from_bytes(bruto[4:8], "big", signed=True)
    meia = np.frombuffer(bruto[8:20], dtype=">f4")
    if n != vertices_esperados:
        raise RuntimeError(f"{caminho.name}: {n} vertices != {vertices_esperados}")
    if len(bruto) != 20 + n * 14:
        raise RuntimeError(f"{caminho.name}: {len(bruto)} bytes != {20 + n * 14}")
    if not np.allclose(meia, meia_esperada, atol=1e-6):
        raise RuntimeError(f"{caminho.name}: meia-extensao {meia} != {meia_esperada}")
    return n


def converter(nome, px):
    pasta = MELHORADOS / nome
    origem = pasta / (nome + ".blend")
    textura = pasta / (nome + "-textura.png")
    if not origem.exists() or not textura.exists():
        raise FileNotFoundError(f"{nome}: faltam {origem} ou {textura}")
    obj = abrir(origem)
    malha = obj.data
    pos, nor, uv, material_loop = dados_da_malha(obj)
    corpo, contorno = indices_dos_materiais(malha)
    e_corpo = material_loop == corpo
    e_contorno = material_loop == contorno
    if not e_corpo.any() or not e_contorno.any():
        raise RuntimeError(f"{nome}: malha sem faces de corpo ou de contorno")

    # caixa unica (corpo + contorno): o contorno tem de encaixar no corpo com a mesma matriz
    usado = e_corpo | e_contorno
    minimo, maximo = pos[usado].min(0), pos[usado].max(0)
    meio, meia = (minimo + maximo) / 2, (maximo - minimo) / 2
    escala = 1 / (2 * meia.max())
    normal = (pos - meio) / meia
    meia_final = (meia * escala).astype(np.float64)

    caminho_corpo = DESTINO / f"unit3d-{nome}.o3d"
    caminho_contorno = DESTINO / f"unit3d-{nome}-contorno.o3d"
    caminho_textura = DESTINO / f"unit3d-{nome}.png"
    n_corpo = escrever_o3d(caminho_corpo, normal[e_corpo], nor[e_corpo], uv[e_corpo], meia_final)
    n_contorno = escrever_o3d(caminho_contorno, normal[e_contorno], nor[e_contorno], uv[e_contorno], meia_final)
    shutil.copyfile(textura, caminho_textura)
    conferir_o3d(caminho_corpo, n_corpo, meia_final)
    conferir_o3d(caminho_contorno, n_contorno, meia_final)

    largura, comprimento, altura = px
    lado = max(largura, comprimento)
    medido = 2 * meia_final * lado
    return dict(unidade=nome, triangulos_corpo=n_corpo // 3, triangulos_contorno=n_contorno // 3,
                triangulos_total=(n_corpo + n_contorno) // 3, extensao_x=round(float(meia_final[0]), 4),
                extensao_y=round(float(meia_final[1]), 4), extensao_z=round(float(meia_final[2]), 4),
                largura_px=largura, comprimento_px=comprimento, altura_px=altura,
                largura_modelo_px=round(float(medido[0]), 1), comprimento_modelo_px=round(float(medido[2]), 1),
                altura_modelo_px=round(float(medido[1]), 1), o3d_kb=round((caminho_corpo.stat().st_size + caminho_contorno.stat().st_size) / 1024),
                textura=f"{caminho_textura.stat().st_size // 1024} KB", confere="ok")


def main():
    argv = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    nomes = [u["name"] for u in UNITS]
    if argv and argv != ["todas"]:
        ruins = [n for n in argv if n not in nomes]
        if ruins:
            raise SystemExit(f"unidades desconhecidas: {', '.join(ruins)}")
        nomes = argv
    px = tamanhos_px()
    SAIDA.mkdir(parents=True, exist_ok=True)
    linhas = []
    for nome in nomes:
        r = converter(nome, px[nome])
        linhas.append(r)
        print(f"GERADO {nome}: {r['triangulos_corpo']}+{r['triangulos_contorno']} tris, "
              f"extensao {r['extensao_x']} x {r['extensao_y']} x {r['extensao_z']}, "
              f"{r['largura_modelo_px']}x{r['comprimento_modelo_px']} px (sprite {r['largura_px']}x{r['comprimento_px']}), "
              f"{r['o3d_kb']} KB", flush=True)
    if len(nomes) == len(UNITS):
        with open(SAIDA / "indice.csv", "w", newline="", encoding="utf-8") as arq:
            w = csv.DictWriter(arq, fieldnames=list(linhas[0].keys()))
            w.writeheader()
            w.writerows(linhas)
        print(f"=== {len(linhas)} unidades; indice em {SAIDA / 'indice.csv'} ===")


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
