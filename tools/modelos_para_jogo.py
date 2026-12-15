"""Converte os modelos leves de out/ para o formato do jogo (core/assets/models), dentro do Blender.

Uso (PowerShell, na raiz do projeto), depois de tripo_para_sprite.py e sprites_para_3d.py:
    & D:\\Blender\\blender.exe --background --factory-startup --python tools/modelos_para_jogo.py

Formato .o3d (big-endian, lido por orbital.graphics.g3d.Model3D):
    int "O3D1", int vertices, float meia-extensao x, y, z
    por vertice: short x, y, z (fracao da meia-extensao), ushort u, v, byte nx, ny, nz, byte luz
a luz e a oclusao ambiente gravada (0 = fresta escura, 127 = ceu aberto).
O modelo fica centrado, com o maior lado igual a 1, Y para cima e a frente da nave em -Z.
"""

import sys
from pathlib import Path

import bpy
import numpy as np
from mathutils import Vector, noise
from mathutils.bvhtree import BVHTree

sys.path.insert(0, str(Path(__file__).resolve().parent))
from sprites_para_3d import RAIZ  # noqa: E402
from tripo_para_sprite import ler_rgba, textura_estendida  # noqa: E402

DESTINO = RAIZ / "core/assets/models"
TRIPO, EXTRUSAO = RAIZ / "out/tripo3d", RAIZ / "out/torres3d"
UNIDADES = RAIZ / "core/assets-raw/sprites/units"

# nome no jogo: (arquivo .blend, triangulos no maximo)
MODELOS = {
    "oct": (TRIPO / "oct/oct.blend", 20000),
    "malign": (TRIPO / "malign/malign.blend", 5000),
    "foreshadow": (TRIPO / "foreshadow/foreshadow.blend", 5000),
    "swarmer": (TRIPO / "swarmer/swarmer.blend", 3000),
    "disperse": (EXTRUSAO / "disperse/disperse.blend", 5000),
    "segment": (EXTRUSAO / "segment/segment.blend", 2500),
    "portal": (TRIPO / "portal/portal.blend", 24000),
    "artifact": (TRIPO / "ancient-alien-energy-artifact/ancient-alien-energy-artifact.blend", 14000),
    "ruin": (TRIPO / "ancient-alien-orbital-ruin/ancient-alien-orbital-ruin.blend", 30000),
    "drone": (TRIPO / "futuristic-exploration-drone/futuristic-exploration-drone.blend", 4000),
}


def salvar_png(img, destino, lado_max=1024):
    if max(img.size) > lado_max:
        f = lado_max / max(img.size)
        img.scale(int(img.size[0] * f), int(img.size[1] * f))
    img.filepath_raw = str(destino)
    img.file_format = "PNG"
    img.save()


def oclusao(pos, nor, raios=40, alcance=0.22):
    """Fracao do ceu visivel de cada canto, por lancamento de raios contra a propria malha."""
    arvore = BVHTree.FromPolygons([tuple(p) for p in pos], [(i, i + 1, i + 2) for i in range(0, len(pos), 3)])
    k = np.arange(raios) + 0.5
    z, fi = np.sqrt(1 - k / raios), k * np.pi * (1 + 5 ** 0.5)
    lobo = np.stack([np.cos(fi) * np.sqrt(1 - z * z), np.sin(fi) * np.sqrt(1 - z * z), z], 1)
    luz, prontos = np.ones(len(pos), dtype=np.float32), {}
    for i, (p, n) in enumerate(zip(pos, nor)):
        chave = (*np.rint(p * 4000).astype(int), *np.rint(n * 12).astype(int))
        if chave not in prontos:
            t = np.cross(n, (0, 1, 0) if abs(n[1]) < 0.9 else (1, 0, 0))
            t /= np.linalg.norm(t)
            direcoes = lobo @ np.stack([t, np.cross(n, t), n])
            base, soma = Vector(p + n * 0.0025), 0.0
            for d in direcoes:
                dist = arvore.ray_cast(base, Vector(d), alcance)[3]
                soma += 1.0 if dist is None else (dist / alcance) ** 0.5 * 0.6
            prontos[chave] = soma / raios
        luz[i] = prontos[chave]
    return luz


def converter(nome, origem, limite):
    bpy.ops.wm.open_mainfile(filepath=str(origem))
    objs = [o for o in bpy.context.scene.objects if o.type == "MESH"]
    if len(objs) != 1:
        raise ValueError(f"{nome}: esperava 1 malha, achei {len(objs)}")
    obj = objs[0]
    bpy.context.view_layer.objects.active = obj
    obj.select_set(True)
    tri = obj.modifiers.new("tri", "TRIANGULATE")
    bpy.ops.object.modifier_apply(modifier=tri.name)
    if len(obj.data.polygons) > limite:
        mod = obj.modifiers.new("reduzir", "DECIMATE")
        mod.ratio = limite / len(obj.data.polygons)
        bpy.ops.object.modifier_apply(modifier=mod.name)
        tri = obj.modifiers.new("tri", "TRIANGULATE")
        bpy.ops.object.modifier_apply(modifier=tri.name)
    malha = obj.data

    n = len(malha.loops)
    co = np.empty(len(malha.vertices) * 3, dtype=np.float32)
    malha.vertices.foreach_get("co", co)
    matriz = np.array(obj.matrix_world, dtype=np.float32)
    co = co.reshape(-1, 3) @ matriz[:3, :3].T + matriz[:3, 3]
    co = np.stack([co[:, 0], co[:, 2], -co[:, 1]], 1)
    indice = np.empty(n, dtype=np.int32)
    malha.loops.foreach_get("vertex_index", indice)
    meio, meia = (co.min(0) + co.max(0)) / 2, (co.max(0) - co.min(0)) / 2
    escala = 1 / (2 * meia.max())
    pos = ((co - meio) / meia)[indice]
    meia = meia * escala

    nor = np.empty(n * 3, dtype=np.float32)
    malha.corner_normals.foreach_get("vector", nor)
    nor = nor.reshape(-1, 3) @ matriz[:3, :3].T
    nor = np.stack([nor[:, 0], nor[:, 2], -nor[:, 1]], 1)
    nor /= np.maximum(np.linalg.norm(nor, axis=1, keepdims=True), 1e-9)

    uv = np.zeros((n, 2), dtype=np.float32)
    if malha.uv_layers.active:
        bruto = np.empty(n * 2, dtype=np.float32)
        malha.uv_layers.active.data.foreach_get("uv", bruto)
        uv = bruto.reshape(-1, 2)
        uv[:, 1] = 1 - uv[:, 1]

    dados = np.zeros(n, dtype=[("p", ">i2", 3), ("t", ">u2", 2), ("n", "i1", 3), ("z", "i1")])
    dados["p"] = np.rint(np.clip(pos, -1, 1) * 32767)
    dados["t"] = np.rint(np.clip(uv, 0, 1) * 65535)
    dados["n"] = np.rint(nor * 127)
    dados["z"] = np.rint(oclusao(pos * meia, nor) * 127)
    with open(DESTINO / f"{nome}.o3d", "wb") as arq:
        arq.write(b"O3D1" + np.array([n], dtype=">i4").tobytes() + meia.astype(">f4").tobytes())
        arq.write(dados.tobytes())

    textura = None
    for mat in malha.materials:
        for no in mat.node_tree.nodes if mat and mat.node_tree else []:
            if no.type != "TEX_IMAGE" or not no.image:
                continue
            cor = any(l.to_socket.name in ("Base Color", "Color") for s in no.outputs for l in s.links)
            if cor:
                textura = no.image
    if textura and nome != "oct":
        salvar_png(textura, DESTINO / f"{nome}.png")
    print(f"RESULTADO {nome}: {n // 3} triangulos, extensao {np.round(meia * 2, 3)}, "
          f"textura {tuple(textura.size) if textura else 'nenhuma'}")


def criar_esfera(destino, divisoes, relevo=None, liso=True, achatar=1.0):
    """Esfera opcionalmente deformada: asteroides, estilhacos e a bolha do escudo. Arte original."""
    bpy.ops.wm.read_factory_settings(use_empty=True)
    bpy.ops.mesh.primitive_ico_sphere_add(subdivisions=divisoes, radius=1)
    malha = bpy.context.object.data
    for v in malha.vertices:
        d = v.co.normalized()
        v.co = d * (relevo(d) if relevo else 1)
        v.co.y *= achatar
    malha.shade_smooth() if liso else malha.shade_flat()
    bpy.ops.wm.save_as_mainfile(filepath=str(destino))


def relevo_rocha(d):
    h = 0.8 + 0.30 * noise.noise(d * 1.3) + 0.14 * noise.noise(d * 3.1) + 0.05 * noise.noise(d * 7.0)
    for centro, raio, fundo in (((0.7, 0.5, 0.5), 0.55, 0.16), ((-0.6, 0.2, 0.75), 0.4, 0.12),
                                ((0.1, -0.9, 0.4), 0.5, 0.14), ((-0.3, 0.6, -0.75), 0.6, 0.15)):
        t = (d - Vector(centro).normalized()).length / raio
        if t < 1.25:
            h += fundo * (min(t * t, 1) - 1) + 0.05 * max(0, 1 - abs(t - 1) / 0.25)
    return h


def main():
    DESTINO.mkdir(parents=True, exist_ok=True)
    temp = RAIZ / "out/forma.blend"
    for nome, divisoes, relevo, liso, achatar in (
        ("rock", 5, relevo_rocha, True, 0.85), ("rock-low", 4, relevo_rocha, True, 0.85),
        ("shard", 2, lambda d: 0.6 + 0.8 * noise.noise(d * 2.3 + Vector((5, 1, 9))), False, 0.4), ("sphere", 4, None, True, 1.0),
    ):
        criar_esfera(temp, divisoes, relevo, liso, achatar)
        converter(nome, temp, 99999)
    for nome, (origem, limite) in MODELOS.items():
        converter(nome, origem, limite)
    # O Oct inimigo usa a mesma malha: a variante Stellar Brood tem a mesma silhueta.
    for saida, sprite in (("oct", "oct"), ("oct-brood", "oct-stellar-brood")):
        salvar_png(textura_estendida(saida, ler_rgba(UNIDADES / f"{sprite}.png")), DESTINO / f"{saida}.png")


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
