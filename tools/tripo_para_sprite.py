"""Ajusta modelos do Tripo ao sprite original, dentro do Blender. Nao altera os arquivos de entrada.

Uso (PowerShell, na raiz do projeto):
    & D:\\Blender\\blender.exe --background --factory-startup --python tools/tripo_para_sprite.py -- oct malign

Para cada nome, le 3d/NOME.glb e:
  1. deita o modelo (a frente do Tripo vira o topo, o alto vira +Y);
  2. reduz a malha para --faces triangulos;
  3. estica X e Y para a caixa do sprite (32 px = 1 unidade) e limita a espessura;
  4. troca a textura pelo sprite projetado de cima.
Grava .glb, .blend e imagens em out/tripo3d/NOME e mede a diferenca para o sprite.

Modelos sem sprite: com --so-reduzir, so a malha diminui; posicao, escala e textura ficam.
    ... -- portal "ancient alien orbital ruin 3d model" --so-reduzir

Opcoes: --faces 60000  --espessura 0.35 (maximo, em fracao da largura)  --material fiel|luz
"""

import argparse
import sys
from pathlib import Path
from types import SimpleNamespace

import bpy
import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
from sprites_para_3d import PX, RAIZ, criar_material, preparar_cena, renderizar  # noqa: E402

SPRITES = RAIZ / "core/assets-raw/sprites"


def achar_sprite(nome):
    for padrao in (f"{nome}-preview.png", f"{nome}.png"):
        achados = [p for pasta in ("units", "blocks") for p in (SPRITES / pasta).glob(f"**/{padrao}")]
        if len(achados) == 1:
            return achados[0]
    raise FileNotFoundError(f"nao achei um sprite unico para '{nome}' em units/ ou blocks/")


def ler_rgba(caminho):
    img = bpy.data.images.load(str(caminho), check_existing=False)
    larg, alt = img.size
    bruto = np.empty(larg * alt * 4, dtype=np.float32)
    img.pixels.foreach_get(bruto)
    bpy.data.images.remove(img)
    return np.rint(bruto.reshape(alt, larg, 4)[::-1] * 255).astype(int)


def textura_estendida(nome, rgba):
    """Sprite com a cor da borda espalhada para fora, para cobrir sobras da malha."""
    cor, cheio = rgba[..., :3].copy(), rgba[..., 3] > 0
    while not cheio.all():
        novo_cor, novo_cheio = cor.copy(), cheio.copy()
        for eixo, passo in ((0, 1), (0, -1), (1, 1), (1, -1)):
            vizinho = np.roll(cheio, passo, eixo)
            # np.roll da a volta na imagem; a borda oposta nao e vizinha.
            fatia = [slice(None)] * 2
            fatia[eixo] = 0 if passo == 1 else -1
            vizinho[tuple(fatia)] = False
            usar = vizinho & ~novo_cheio
            novo_cor[usar] = np.roll(cor, passo, eixo)[usar]
            novo_cheio |= usar
        cor, cheio = novo_cor, novo_cheio
    alt, larg = cheio.shape
    final = np.ones((alt, larg, 4), dtype=np.float32)
    final[..., :3] = cor[::-1] / 255
    img = bpy.data.images.new(nome, larg, alt, alpha=False)
    img.pixels.foreach_set(final.ravel())
    img.update()
    img.pack()
    return img


def importar(caminho):
    bpy.ops.import_scene.gltf(filepath=str(caminho))
    objs = [o for o in bpy.context.scene.objects if o.type == "MESH"]
    bpy.ops.object.select_all(action="DESELECT")
    for o in objs:
        o.select_set(True)
    bpy.context.view_layer.objects.active = objs[0]
    if len(objs) > 1:
        bpy.ops.object.join()
    obj = bpy.context.view_layer.objects.active
    bpy.ops.object.parent_clear(type="CLEAR_KEEP_TRANSFORM")
    bpy.ops.object.transform_apply(location=True, rotation=True, scale=True)
    for o in list(bpy.context.scene.objects):
        if o != obj and o.type != "CAMERA":
            bpy.data.objects.remove(o)
    return obj


def reduzir(obj, faces, manter_uv=False):
    # As emendas de UV do Tripo duplicam vertices; sem soldar, a reducao abriria fendas nelas.
    malha = obj.data
    while malha.uv_layers and not manter_uv:
        malha.uv_layers.remove(malha.uv_layers[0])
    if malha.has_custom_normals:
        bpy.ops.mesh.customdata_custom_splitnormals_clear()
    solda = obj.modifiers.new("soldar", "WELD")
    solda.merge_threshold = 1e-5
    bpy.ops.object.modifier_apply(modifier=solda.name)
    if len(obj.data.polygons) > faces:
        mod = obj.modifiers.new("reduzir", "DECIMATE")
        mod.ratio = faces / len(obj.data.polygons)
        bpy.ops.object.modifier_apply(modifier=mod.name)


def encaixar(obj, rgba, espessura):
    malha = obj.data
    co = np.empty(len(malha.vertices) * 3, dtype=np.float32)
    malha.vertices.foreach_get("co", co)
    co = co.reshape(-1, 3)
    co = np.stack([co[:, 0], co[:, 2], -co[:, 1]], 1)

    alt, larg = rgba.shape[:2]
    lins, cols = np.nonzero(rgba[..., 3] > 0)
    alvo_min = np.array([cols.min() - larg / 2, alt / 2 - lins.max() - 1]) * PX
    alvo_max = np.array([cols.max() + 1 - larg / 2, alt / 2 - lins.min()]) * PX
    mn, mx = co.min(0), co.max(0)
    escala = (alvo_max - alvo_min) / (mx - mn)[:2]
    co[:, :2] = (co[:, :2] - mn[:2]) * escala + alvo_min
    esc_z = min(escala.mean(), espessura * (alvo_max - alvo_min).max() / (mx - mn)[2])
    co[:, 2] = (co[:, 2] - mn[2]) * esc_z
    malha.vertices.foreach_set("co", co.ravel())

    laco = np.empty(len(malha.loops), dtype=np.int32)
    malha.loops.foreach_get("vertex_index", laco)
    uv = co[laco, :2] / (np.array([larg, alt]) * PX) + 0.5
    malha.uv_layers.new(name="sprite").data.foreach_set("uv", uv.astype(np.float32).ravel())
    malha.shade_flat()
    malha.update()
    return escala[1] / escala[0], esc_z / escala.mean(), float(co[:, 2].max())


def medir(render, rgba):
    obtido, cheio = ler_rgba(render), rgba[..., 3] > 0
    tem = obtido[..., 3] > 127
    juntos = cheio & tem
    iguais = juntos & (np.abs(obtido[..., :3] - rgba[..., :3]).max(2) <= 1)
    return (100 * juntos.sum() / (cheio | tem).sum(), 100 * iguais.sum() / max(1, juntos.sum()),
            int((cheio & ~tem).sum()), int((tem & ~cheio).sum()))


def gerar(nome, args):
    cena, camera = preparar_cena()
    rgba = ler_rgba(achar_sprite(nome))
    obj = importar(args.entrada / f"{nome}.glb")
    antes = len(obj.data.polygons)
    reduzir(obj, args.faces)
    prop, achatado, altura = encaixar(obj, rgba, args.espessura)
    obj.name = obj.data.name = nome
    obj.data.materials.clear()
    for mat in list(bpy.data.materials):
        bpy.data.materials.remove(mat)
    for img in list(bpy.data.images):
        bpy.data.images.remove(img)
    imagem = textura_estendida(nome, rgba)
    obj.data.materials.append(criar_material(SimpleNamespace(nome=nome, imagem=imagem), args.material))

    pasta = args.saida / nome
    pasta.mkdir(parents=True, exist_ok=True)
    lado = max(rgba.shape[:2])
    topo = pasta / f"{nome}-topo.png"
    renderizar(cena, camera, topo, lado, lado * PX, (0, 0, 1), (0.031 * PX, 0.017 * PX, 0), 1, 0.01)
    linha = (f"{nome}: {antes} -> {len(obj.data.polygons)} faces, proporcao Y/X corrigida em "
             f"{100 * (prop - 1):+.1f}%, espessura x{achatado:.2f}")
    if args.material == "fiel":
        iou, cor, falta, sobra = medir(topo, rgba)
        linha += f", silhueta {iou:.1f}% (faltam {falta} px, sobram {sobra} px), cor {cor:.1f}%"
    else:
        sol = bpy.data.objects.new("sol", bpy.data.lights.new("sol", "SUN"))
        sol.data.energy, sol.rotation_euler = 3, (0.6, 0.3, 0)
        cena.collection.objects.link(sol)
    renderizar(cena, camera, pasta / f"{nome}-perspectiva.png", 768, lado * PX * 1.3,
               (0.8, -1.1, 1.0), (0, 0, altura / 2), 32, 1.5)

    bpy.ops.wm.save_as_mainfile(filepath=str(pasta / f"{nome}.blend"))
    bpy.ops.object.select_all(action="DESELECT")
    obj.select_set(True)
    bpy.ops.export_scene.gltf(filepath=str(pasta / f"{nome}.glb"), export_format="GLB",
                              use_selection=True)
    return linha


def so_reduzir(nome, args):
    cena, camera = preparar_cena()
    obj = importar(args.entrada / f"{nome}.glb")
    antes = len(obj.data.polygons)
    reduzir(obj, args.faces, manter_uv=True)
    bpy.ops.object.shade_smooth_by_angle(angle=0.6)
    curto = nome.replace(" 3d model", "").replace(" ", "-")
    obj.name = obj.data.name = curto
    for img in bpy.data.images:
        if max(img.size) > args.textura:
            fator = args.textura / max(img.size)
            img.scale(int(img.size[0] * fator), int(img.size[1] * fator))
            img.pack()
    texturas = [tuple(i.size) for i in bpy.data.images if i.size[0]]
    if not texturas:
        # Sem textura, o Tripo exporta branco puro, que estoura e esconde o relevo.
        cinza = bpy.data.materials.new("cinza")
        cinza.use_nodes = True
        bsdf = next(n for n in cinza.node_tree.nodes if n.type == "BSDF_PRINCIPLED")
        bsdf.inputs["Base Color"].default_value = (0.35, 0.36, 0.4, 1)
        bsdf.inputs["Roughness"].default_value = 0.6
        obj.data.materials.clear()
        obj.data.materials.append(cinza)

    pasta = args.saida / curto
    pasta.mkdir(parents=True, exist_ok=True)
    sol = bpy.data.objects.new("sol", bpy.data.lights.new("sol", "SUN"))
    sol.data.energy, sol.rotation_euler = 3, (0.9, 0.2, 0.5)
    cena.collection.objects.link(sol)
    cantos = np.array([obj.matrix_world @ v.co for v in obj.data.vertices])
    centro, lado = (cantos.min(0) + cantos.max(0)) / 2, float(np.ptp(cantos, 0).max())
    for vista, direcao, folga in (("frente", (0, -1, 0), 1.08), ("perspectiva", (0.8, -1.1, 0.7), 1.5)):
        renderizar(cena, camera, pasta / f"{curto}-{vista}.png", 768, lado * folga, direcao,
                   centro.tolist(), 32, 1.5)
    bpy.ops.wm.save_as_mainfile(filepath=str(pasta / f"{curto}.blend"))
    bpy.ops.object.select_all(action="DESELECT")
    obj.select_set(True)
    destino = pasta / f"{curto}.glb"
    bpy.ops.export_scene.gltf(filepath=str(destino), export_format="GLB", use_selection=True)
    return (f"{curto}: {antes} -> {len(obj.data.polygons)} faces, "
            f"{destino.stat().st_size / 1e6:.1f} MB, texturas {texturas or 'nenhuma'}")


def main():
    argv = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    ap = argparse.ArgumentParser(prog="tripo_para_sprite.py")
    ap.add_argument("nomes", nargs="+")
    ap.add_argument("--entrada", type=Path, default=RAIZ / "3d")
    ap.add_argument("--saida", type=Path, default=RAIZ / "out/tripo3d")
    ap.add_argument("--faces", type=int, default=60000)
    ap.add_argument("--espessura", type=float, default=0.35)
    ap.add_argument("--material", choices=("fiel", "luz"), default="fiel")
    ap.add_argument("--so-reduzir", action="store_true", help="nao usa sprite; so alivia a malha")
    ap.add_argument("--textura", type=int, default=2048, help="lado maximo com --so-reduzir")
    args = ap.parse_args(argv)
    if args.faces < 100 or args.espessura <= 0:
        ap.error("--faces minimo 100; --espessura maior que 0")
    args.entrada, args.saida = args.entrada.resolve(), args.saida.resolve()
    if args.entrada == args.saida:
        ap.error("--saida nao pode ser a pasta de entrada")
    for nome in args.nomes:
        print("RESULTADO " + (so_reduzir if args.so_reduzir else gerar)(nome, args), flush=True)
    return 0


if __name__ == "__main__":
    try:
        codigo = main()
    except Exception:
        import traceback
        traceback.print_exc()
        codigo = 1
    sys.stdout.flush()
    sys.exit(codigo)
