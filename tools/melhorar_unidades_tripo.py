"""Melhora as cores e poe contorno preto nos modelos novos das unidades terrestres (Tripo).

Uso (PowerShell, na raiz do projeto):
    & D:\\Blender\\blender.exe --background --factory-startup --python-exit-code 1 --python tools/melhorar_unidades_tripo.py -- todas
    ... -- dagger toxopid conquer     (so essas unidades)
    ... -- todas --sem-render         (sem as vistas em PNG)
    ... -- todas --contorno 0.014     (espessura do contorno, em unidades do modelo; 0 = sem contorno)
    ... -- todas --so-antes           (so renderiza as vistas "antes", na mesma orientacao)

Le modelos_tripo/unidades/<nome>.glb.glb (GLBs atualizados no Tripo) e grava em
modelos_tripo/melhorados/:
    <nome>.glb            malha unica, 2 materiais (corpo com a textura + contorno preto)
    <nome>.blend          cena do Blender
    <nome>-textura.png    textura do corpo (paleta restaurada a partir dos sprites 2D)
    <nome>-vista.png      vista 3/4 (frente para a camera)
    <nome>-topo.png       vista de cima (frente para cima, como o sprite 2D)

Cores: cada pixel da textura do Tripo e levado para a cor mais proxima da paleta original
das sprites da unidade (Lab, peso menor na luminosidade) e recebe de volta parte do
sombreamento original (razao de luminancia, limitada). Texturas que ja estao na paleta
exata (os modelos originais re-exportados) ficam como estao.
Contorno: casca invertida (hull) — copia da malha soldada, empurrada para fora ao longo
das normais, faces invertidas e material preto sem luz com backface culling; no glTF sai
com KHR_materials_unlit e doubleSided=false.
Orientacao: o modelo e girado para a frente ficar em -Y no Blender (= +Z no glTF), como
nos modelos anteriores. Ficam em GIRO_EXTRA os 4 que o Tripo gerou virados ao contrario.
"""

import argparse
import csv
import json
import math
import sys
import time
from collections import Counter
from pathlib import Path

import bmesh
import bpy
import numpy as np
from mathutils import Matrix, Vector

sys.path.insert(0, str(Path(__file__).resolve().parent))
from sprites_para_3d import RAIZ  # noqa: E402
from tripo_para_sprite import ler_rgba  # noqa: E402
from unidades_terrestres_dados import UNITS, assets, sprite_path  # noqa: E402

ENTRADA = RAIZ / "modelos_tripo/unidades"
SAIDA = RAIZ / "modelos_tripo/melhorados"
ANTES = RAIZ / "out/unidades_terrestres/tripo_novos/antes_norm"
CONTORNO_PADRAO = 0.012
# giro em torno de Z (graus) para a frente ir para -Y: a maioria esta com a frente em -X (+90)
GIRO_EXTRA = {"dagger": -90, "arkyid": -90, "spiroct": -90, "toxopid": -90}
VOXEL_PADRAO = 0.009      # tamanho do voxel do remesh que gera a casca do contorno
HULL_LIMITE = 5000        # triangulos maximos da casca do contorno

# parametros do mapeamento de cor
PESO_L = 0.35       # peso da luminosidade na busca da cor da paleta (menor = olha mais a cor)
SOMBRA = 0.45       # forca do sombreamento original que volta (0 = cores chapadas)
MIN_S, MAX_S = 0.74, 1.26   # limites da razao de luminancia aplicada


# ---------------------------------------------------------------------------------------------
# Cor: Lab, paleta original e mapeamento
# ---------------------------------------------------------------------------------------------

def rgb_para_lab(rgb):
    m = rgb > 0.04045
    lin = np.where(m, ((rgb + 0.055) / 1.055) ** 2.4, rgb / 12.92)
    M = np.array([[0.4124564, 0.3575761, 0.1804375],
                  [0.2126729, 0.7151522, 0.0721750],
                  [0.0193339, 0.1191920, 0.9503041]])
    xyz = lin @ M.T / np.array([0.95047, 1.0, 1.08883])
    f = np.where(xyz > 0.008856, np.cbrt(xyz), 7.787 * xyz + 16 / 116)
    return np.stack([116 * f[..., 1] - 16, 500 * (f[..., 0] - f[..., 1]), 200 * (f[..., 1] - f[..., 2])], -1)


def linear(rgb):
    return np.where(rgb > 0.04045, ((rgb + 0.055) / 1.055) ** 2.4, rgb / 12.92)


def srgb(lin):
    lin = np.clip(lin, 0.0, 1.0)
    return np.where(lin > 0.0031308, 1.055 * lin ** (1 / 2.4) - 0.055, 12.92 * lin)


LUZ = np.array([0.2126, 0.7152, 0.0722])


def paleta_de(u, dE_min=4.0, cobertura=0.97, max_cores=28):
    """Cores dominantes dos sprites 2D da unidade, sem variantes quase iguais."""
    cont = Counter()
    for s in assets(u):
        a = ler_rgba(sprite_path(s))
        for p in map(tuple, a[a[..., 3] > 200][:, :3].tolist()):
            cont[p] += 1
    total = sum(cont.values())
    cores = np.array([c for c, _ in cont.most_common()], dtype=np.float64) / 255.0
    pesos = np.array([n for _, n in cont.most_common()], dtype=np.float64)
    lab = rgb_para_lab(cores)
    escolhidas, soma = [], []
    for i in range(len(cores)):
        if escolhidas:
            d = np.sqrt(((lab[escolhidas] - lab[i]) ** 2).sum(1))
            j = int(d.argmin())
            if d[j] < dE_min:
                soma[j] += pesos[i]
                continue
        escolhidas.append(i)
        soma.append(pesos[i])
        if sum(soma) / total >= cobertura or len(escolhidas) >= max_cores:
            break
    return cores[escolhidas], np.array(soma)


def perto_da_paleta(rgb_u8, paleta_rgb, tol=2.0):
    """Fracao de pixels (fora da cor mais comum, que e o fundo do atlas) na paleta."""
    px = rgb_u8.reshape(-1, 3)
    if len(px) > 60000:
        px = px[np.linspace(0, len(px) - 1, 60000).astype(int)]
    chaves = rgb_u8.reshape(-1, 3).astype(np.int32)
    unicas, cont = np.unique(chaves, axis=0, return_counts=True)
    fundo = unicas[cont.argmax()]
    px = px[~np.all(px.astype(np.int32) == fundo, axis=1)]
    if len(px) == 0:
        return 1.0
    lab = rgb_para_lab(px.astype(np.float64) / 255.0)
    plab = rgb_para_lab(paleta_rgb)
    perto = 0
    for i in range(0, len(lab), 20000):
        b = lab[i:i + 20000]
        d2 = ((b[:, None, :] - plab[None, :, :]) ** 2).sum(-1)
        perto += int((np.sqrt(d2.min(1)) < tol).sum())
    return perto / len(lab)


def recolorir(rgb_u8, paleta_rgb, peso_l=PESO_L, sombra=SOMBRA, min_s=MIN_S, max_s=MAX_S):
    """Leva cada pixel para a cor mais proxima da paleta e devolve parte do sombreamento."""
    h, w = rgb_u8.shape[:2]
    rgb = rgb_u8.astype(np.float64) / 255.0
    px = rgb.reshape(-1, 3)
    lab = rgb_para_lab(px)
    plab = rgb_para_lab(paleta_rgb)
    plin = linear(paleta_rgb)
    py = np.maximum(plin @ LUZ, 1e-4)
    y = linear(px) @ LUZ
    saida = np.empty((len(px), 3), dtype=np.float64)
    for i in range(0, len(px), 30000):
        bloco = lab[i:i + 30000]
        d2 = peso_l * (bloco[:, None, 0] - plab[None, :, 0]) ** 2 + ((bloco[:, None, 1:] - plab[None, :, 1:]) ** 2).sum(-1)
        idx = d2.argmin(1)
        r = np.clip(y[i:i + 30000] / py[idx], min_s, max_s) ** sombra
        saida[i:i + 30000] = srgb(plin[idx] * r[:, None])
    return np.rint(np.clip(saida.reshape(h, w, 3), 0, 1) * 255).astype(np.uint8)


# ---------------------------------------------------------------------------------------------
# Imagem e materiais no Blender
# ---------------------------------------------------------------------------------------------

def ler_imagem(img):
    larg, alt = img.size
    bruto = np.empty(larg * alt * 4, dtype=np.float32)
    img.pixels.foreach_get(bruto)
    return np.rint(bruto.reshape(alt, larg, 4)[::-1, :, :3] * 255).astype(np.uint8)


def criar_imagem(nome, rgb, caminho):
    h, w = rgb.shape[:2]
    final = np.ones((h, w, 4), dtype=np.float32)
    final[..., :3] = rgb[::-1].astype(np.float32) / 255.0
    img = bpy.data.images.new(nome, w, h, alpha=False)
    img.pixels.foreach_set(final.ravel())
    img.update()
    img.filepath_raw = str(caminho)
    img.file_format = "PNG"
    img.save()
    img.pack()
    return img


def achar_basecolor(malha):
    for mat in malha.materials:
        if not mat or not mat.node_tree:
            continue
        for no in mat.node_tree.nodes:
            if no.type != "BSDF_PRINCIPLED":
                continue
            lig = no.inputs["Base Color"].links
            if lig and lig[0].from_node.type == "TEX_IMAGE" and lig[0].from_node.image:
                return lig[0].from_node.image
    raise RuntimeError("nao achei a textura base do modelo")


def criar_material_corpo(nome, imagem):
    mat = bpy.data.materials.new(nome)
    mat.use_nodes = True
    mat.use_backface_culling = True
    nos, ligar = mat.node_tree.nodes, mat.node_tree.links.new
    nos.clear()
    tex = nos.new("ShaderNodeTexImage")
    tex.image = imagem
    tex.interpolation = "Closest"
    bsdf = nos.new("ShaderNodeBsdfPrincipled")
    saida = nos.new("ShaderNodeOutputMaterial")
    bsdf.inputs["Roughness"].default_value = 1.0
    bsdf.inputs["Metallic"].default_value = 0.0
    for chave in ("Specular IOR Level", "Specular"):
        if chave in bsdf.inputs:
            bsdf.inputs[chave].default_value = 0.0
            break
    ligar(tex.outputs["Color"], bsdf.inputs["Base Color"])
    ligar(bsdf.outputs[0], saida.inputs["Surface"])
    return mat


def criar_material_contorno(nome):
    """Preto sem luz; arranjo que o exportador glTF reconhece como KHR_materials_unlit."""
    mat = bpy.data.materials.new(nome + "-contorno")
    mat.use_nodes = True
    mat.use_backface_culling = True
    nos, ligar = mat.node_tree.nodes, mat.node_tree.links.new
    nos.clear()
    raio, vazio = nos.new("ShaderNodeLightPath"), nos.new("ShaderNodeBsdfTransparent")
    cor, mistura = nos.new("ShaderNodeEmission"), nos.new("ShaderNodeMixShader")
    cor.inputs["Color"].default_value = (0.0, 0.0, 0.0, 1.0)
    cor.inputs["Strength"].default_value = 1.0
    ligar(raio.outputs["Is Camera Ray"], mistura.inputs[0])
    ligar(vazio.outputs[0], mistura.inputs[1])
    ligar(cor.outputs[0], mistura.inputs[2])
    saida = nos.new("ShaderNodeOutputMaterial")
    ligar(mistura.outputs[0], saida.inputs["Surface"])
    return mat


def criar_material_contorno_vista(nome):
    """Para o render no Cycles: preto so na face interna vista pela camera (simula o culling)."""
    mat = bpy.data.materials.new(nome + "-contorno-vista")
    mat.use_nodes = True
    nos, ligar = mat.node_tree.nodes, mat.node_tree.links.new
    nos.clear()
    geo = nos.new("ShaderNodeNewGeometry")
    raio = nos.new("ShaderNodeLightPath")
    frente = nos.new("ShaderNodeMath")
    frente.operation = "SUBTRACT"
    frente.inputs[0].default_value = 1.0
    ligar(geo.outputs["Backfacing"], frente.inputs[1])
    cam = nos.new("ShaderNodeMath")
    cam.operation = "MULTIPLY"
    ligar(frente.outputs[0], cam.inputs[0])
    ligar(raio.outputs["Is Camera Ray"], cam.inputs[1])
    vazio = nos.new("ShaderNodeBsdfTransparent")
    preto = nos.new("ShaderNodeEmission")
    preto.inputs["Color"].default_value = (0.0, 0.0, 0.0, 1.0)
    mistura = nos.new("ShaderNodeMixShader")
    ligar(cam.outputs[0], mistura.inputs[0])
    ligar(vazio.outputs[0], mistura.inputs[1])
    ligar(preto.outputs[0], mistura.inputs[2])
    saida = nos.new("ShaderNodeOutputMaterial")
    ligar(mistura.outputs[0], saida.inputs["Surface"])
    return mat


# ---------------------------------------------------------------------------------------------
# Vista previa
# ---------------------------------------------------------------------------------------------

def preparar_cena():
    cena = bpy.context.scene
    cena.render.engine = "CYCLES"
    cena.cycles.device = "CPU"
    cena.cycles.use_denoising = False
    cena.render.film_transparent = False
    cena.render.image_settings.file_format = "PNG"
    cena.render.image_settings.color_mode = "RGB"
    cena.view_settings.view_transform = "Standard"
    mundo = bpy.data.worlds.new("mundo")
    mundo.use_nodes = True
    fundo = mundo.node_tree.nodes.get("Background")
    fundo.inputs[0].default_value = (0.075, 0.085, 0.105, 1)
    fundo.inputs[1].default_value = 1.0
    cena.world = mundo
    camera = bpy.data.objects.new("camera", bpy.data.cameras.new("camera"))
    camera.data.type = "ORTHO"
    cena.collection.objects.link(camera)
    cena.camera = camera
    sol = bpy.data.objects.new("sol", bpy.data.lights.new("sol", "SUN"))
    sol.data.energy = 3.0
    sol.rotation_euler = (0.75, 0.2, 0.5)
    cena.collection.objects.link(sol)
    return cena, camera


def renderizar(cena, camera, caminho, lado, escala, direcao, centro, topo=False, amostras=12):
    alvo = Vector(centro)
    camera.location = alvo + Vector(direcao).normalized() * 100
    if topo:
        # olhando para baixo com a frente (-Y) para cima, como o sprite 2D
        camera.rotation_euler = (0.0, 0.0, math.pi)
    else:
        camera.rotation_euler = (alvo - camera.location).to_track_quat("-Z", "Y").to_euler()
    camera.data.ortho_scale = escala
    cena.render.resolution_x = cena.render.resolution_y = lado
    cena.cycles.samples = amostras
    cena.render.filepath = str(caminho)
    bpy.ops.render.render(write_still=True)


def construir_contorno(malha, nome, espessura, voxel=VOXEL_PADRAO, suavizar=2, limite=HULL_LIMITE):
    """Casca invertida a partir de um remesh por voxel: fecha buracos e sobreposicoes da malha
    do Tripo e gera um envelope limpo, empurrado para fora e com as faces invertidas."""
    hull = malha.copy()
    obj = bpy.data.objects.new(nome + "-contorno", hull)
    bpy.context.scene.collection.objects.link(obj)
    bpy.ops.object.select_all(action="DESELECT")
    obj.select_set(True)
    bpy.context.view_layer.objects.active = obj
    mod = obj.modifiers.new("remesh", "REMESH")
    mod.mode = "VOXEL"
    mod.voxel_size = voxel
    bpy.ops.object.modifier_apply(modifier=mod.name)
    if suavizar:
        mod = obj.modifiers.new("suave", "SMOOTH")
        mod.factor = 0.5
        mod.iterations = suavizar
        bpy.ops.object.modifier_apply(modifier=mod.name)
    bm = bmesh.new()
    bm.from_mesh(obj.data)
    bm.normal_update()
    for v in bm.verts:
        v.co += v.normal * espessura
    bmesh.ops.reverse_faces(bm, faces=bm.faces)
    bm.to_mesh(obj.data)
    bm.free()
    mod = obj.modifiers.new("tri", "TRIANGULATE")
    bpy.ops.object.modifier_apply(modifier=mod.name)
    if limite and len(obj.data.polygons) > limite:
        mod = obj.modifiers.new("reduzir", "DECIMATE")
        mod.ratio = limite / len(obj.data.polygons)
        bpy.ops.object.modifier_apply(modifier=mod.name)
    limpar_hull(obj.data)
    return obj


def limpar_hull(malha):
    """Solda, tira faces repetidas/degeneradas (o DECIMATE em malha nao-manifold as cria) e triangula."""
    bm = bmesh.new()
    bm.from_mesh(malha)
    bmesh.ops.remove_doubles(bm, verts=bm.verts, dist=1e-6)
    bm.verts.index_update()
    vistas, repetidas = set(), []
    for f in bm.faces:
        chave = tuple(sorted(v.index for v in f.verts))
        if len(chave) < 3 or chave in vistas or f.calc_area() < 1e-10:
            repetidas.append(f)
        else:
            vistas.add(chave)
    if repetidas:
        bmesh.ops.delete(bm, geom=repetidas, context="FACES")
    soltos = [v for v in bm.verts if not v.link_faces]
    if soltos:
        bmesh.ops.delete(bm, geom=soltos, context="VERTS")
    bmesh.ops.triangulate(bm, faces=bm.faces)
    bm.to_mesh(malha)
    bm.free()
    malha.update()


def caixa(malha):
    co = np.empty(len(malha.vertices) * 3, dtype=np.float32)
    malha.vertices.foreach_get("co", co)
    co = co.reshape(-1, 3)
    return co.min(0), co.max(0)


def vistas(nome, malha, pasta, sem_render=False):
    if sem_render:
        return
    minimo, maximo = caixa(malha)
    centro = ((minimo + maximo) / 2).tolist()
    tam = maximo - minimo
    cena, camera = preparar_cena()
    renderizar(cena, camera, pasta / (nome + "-vista.png"), 512, max(tam) * 1.25,
               (0.85, -1.15, 0.95), (centro[0], centro[1], centro[2] * 0.8), amostras=16)
    renderizar(cena, camera, pasta / (nome + "-topo.png"), 384, max(tam[0], tam[1]) * 1.12,
               (0, 0, 1), (centro[0], centro[1], centro[2]), topo=True, amostras=10)


# ---------------------------------------------------------------------------------------------
# Uma unidade
# ---------------------------------------------------------------------------------------------

def abrir(glb):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    bpy.ops.import_scene.gltf(filepath=str(glb))
    malhas = [o for o in bpy.context.scene.objects if o.type == "MESH"]
    if not malhas:
        raise RuntimeError(f"{glb.name}: sem malha")
    if len(malhas) > 1:
        bpy.ops.object.select_all(action="DESELECT")
        for o in malhas:
            o.select_set(True)
        bpy.context.view_layer.objects.active = malhas[0]
        bpy.ops.object.join()
        malhas = [bpy.context.view_layer.objects.active]
    obj = malhas[0]
    obj.data.transform(obj.matrix_world)
    obj.matrix_world = Matrix.Identity(4)
    for o in list(bpy.context.scene.objects):
        if o is not obj:
            bpy.data.objects.remove(o, do_unlink=True)
    return obj


def arquivo_de(nome):
    for suf in (".glb.glb", ".glb", ".GLB"):
        p = ENTRADA / (nome + suf)
        if p.exists():
            return p
    raise FileNotFoundError(f"{nome}: GLB nao encontrado em {ENTRADA}")


def antes(nome, u, args):
    glb = arquivo_de(nome)
    obj = abrir(glb)
    obj.data.transform(Matrix.Rotation(math.radians(GIRO_EXTRA.get(nome, 90)), 4, "Z"))
    ANTES.mkdir(parents=True, exist_ok=True)
    vistas(nome, obj.data, ANTES, args.sem_render)
    return dict(unidade=nome, antes="ok")


def melhorar(nome, u, args):
    inicio = time.time()
    glb = arquivo_de(nome)
    obj = abrir(glb)
    malha = obj.data
    tris = sum(len(p.vertices) - 2 for p in malha.polygons)
    img_orig = achar_basecolor(malha)
    tam_orig = tuple(img_orig.size)
    rgb_orig = ler_imagem(img_orig)
    paleta, _ = paleta_de(u)
    perto = perto_da_paleta(rgb_orig, paleta)
    if perto >= 0.85:
        # textura ja e o atlas original na paleta exata: nao mexe nas cores
        rgb = rgb_orig
        recolorido = "nao (paleta original)"
    else:
        rgb = recolorir(rgb_orig, paleta, peso_l=args.peso_l, sombra=args.sombra)
        recolorido = f"sim (paleta {len(paleta)} cores, {perto * 100:.0f}% perto)"

    pasta = args.saida / nome
    pasta.mkdir(parents=True, exist_ok=True)
    imagem = criar_imagem(nome + "-textura", rgb, pasta / (nome + "-textura.png"))
    for im in list(bpy.data.images):
        if im is not imagem:
            bpy.data.images.remove(im)
    malha.materials.clear()
    mat = criar_material_corpo(nome, imagem)
    malha.materials.append(mat)
    for m in list(bpy.data.materials):
        if m is not mat:
            bpy.data.materials.remove(m)

    # frente para -Y (igual aos modelos anteriores e ao +Z do glTF)
    malha.transform(Matrix.Rotation(math.radians(GIRO_EXTRA.get(nome, 90)), 4, "Z"))

    contorno = 0
    mat_contorno = None
    if args.contorno > 0:
        obj_h = construir_contorno(malha, nome, args.contorno, args.voxel)
        mat_contorno = criar_material_contorno(nome)
        obj_h.data.materials.clear()
        obj_h.data.materials.append(mat_contorno)
        bpy.ops.object.select_all(action="DESELECT")
        obj.select_set(True)
        obj_h.select_set(True)
        bpy.context.view_layer.objects.active = obj
        bpy.ops.object.join()
        contorno = sum(len(p.vertices) - 2 for p in obj.data.polygons) - tris
    obj.name = nome
    obj.data.name = nome

    blend = pasta / (nome + ".blend")
    bpy.ops.wm.save_as_mainfile(filepath=str(blend))
    saida_glb = pasta / (nome + ".glb")
    bpy.ops.object.select_all(action="DESELECT")
    obj.select_set(True)
    bpy.context.view_layer.objects.active = obj
    bpy.ops.export_scene.gltf(filepath=str(saida_glb), export_format="GLB", use_selection=True)

    if not args.sem_render:
        if mat_contorno is not None:
            obj.material_slots[1].material = criar_material_contorno_vista(nome)
        vistas(nome, obj.data, pasta, False)

    conf = conferir(saida_glb, tris, contorno, tam_orig)
    return dict(unidade=nome, tipo=u["kind"], linha=u.get("line", ""), tier=u.get("tier", 0),
                triangulos_corpo=tris, triangulos_contorno=contorno, triangulos_total=tris + contorno,
                textura=f"{rgb.shape[1]}x{rgb.shape[0]}", recolorido=recolorido, contorno_espessura=args.contorno,
                glb_kb=round(saida_glb.stat().st_size / 1024), confere=conf,
                segundos=round(time.time() - inicio, 1))


def conferir(glb, tris_corpo, tris_contorno, tamanho_textura):
    """Reimporta o GLB e confere malha, materiais, textura e contagem de triangulos."""
    bpy.ops.wm.read_factory_settings(use_empty=True)
    bpy.ops.import_scene.gltf(filepath=str(glb))
    malhas = [o for o in bpy.context.scene.objects if o.type == "MESH"]
    if len(malhas) != 1:
        raise RuntimeError(f"{glb.name}: esperava 1 malha, achei {len(malhas)}")
    malha = malhas[0].data
    tris = sum(len(p.vertices) - 2 for p in malha.polygons)
    mats = [m for m in malha.materials if m]
    imagens = []
    for m in mats:
        for no in m.node_tree.nodes if m.node_tree else []:
            if no.type == "TEX_IMAGE" and no.image and no.image.size[0]:
                imagens.append(tuple(no.image.size))
    problemas = []
    if len(mats) != (2 if tris_contorno else 1):
        problemas.append(f"{len(mats)} materiais")
    if imagens != [tamanho_textura]:
        problemas.append(f"texturas {imagens} != {[tamanho_textura]}")
    if tris != tris_corpo + tris_contorno:
        problemas.append(f"{tris} tris != {tris_corpo + tris_contorno}")
    if problemas:
        raise RuntimeError(f"{glb.name}: " + "; ".join(problemas))
    return "ok"


def main():
    argv = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    ap = argparse.ArgumentParser(prog="melhorar_unidades_tripo.py")
    ap.add_argument("nomes", nargs="+", help="unidades, ou: todas")
    ap.add_argument("--contorno", type=float, default=CONTORNO_PADRAO, help="espessura do contorno (0 = sem)")
    ap.add_argument("--voxel", type=float, default=VOXEL_PADRAO, help="tamanho do voxel da casca do contorno")
    ap.add_argument("--sombra", type=float, default=SOMBRA, help="sombreamento original que volta (0 = chapado)")
    ap.add_argument("--peso-l", type=float, default=PESO_L, help="peso da luminosidade na busca da cor da paleta")
    ap.add_argument("--sem-render", action="store_true")
    ap.add_argument("--saida", type=Path, default=SAIDA, help="pasta de destino")
    ap.add_argument("--so-antes", action="store_true", help="so renderiza as vistas antes, na orientacao normalizada")
    args = ap.parse_args(argv)
    args.saida = args.saida.resolve()
    nomes = [u["name"] for u in UNITS]
    escolhidas = nomes if args.nomes == ["todas"] else list(dict.fromkeys(args.nomes))
    ruins = [n for n in escolhidas if n not in nomes]
    if ruins:
        ap.error(f"unidades desconhecidas: {', '.join(ruins)}")
    if args.contorno < 0:
        ap.error("--contorno nao pode ser negativo")
    por_nome = {u["name"]: u for u in UNITS}

    if args.so_antes:
        for n in escolhidas:
            antes(n, por_nome[n], args)
            print(f"ANTES {n}", flush=True)
        return

    args.saida.mkdir(parents=True, exist_ok=True)
    linhas = []
    for n in escolhidas:
        linha = melhorar(n, por_nome[n], args)
        linhas.append(linha)
        print(f"GERADO {n}: {linha['triangulos_corpo']}+{linha['triangulos_contorno']} tris, "
              f"cor {linha['recolorido']}, glb {linha['glb_kb']} KB, {linha['segundos']} s", flush=True)

    indice = args.saida / "indice.csv"
    existentes = []
    if indice.exists():
        with open(indice, encoding="utf-8", newline="") as arq:
            existentes = [l for l in csv.DictReader(arq) if l["unidade"] not in {x["unidade"] for x in linhas}]
    todos = {l["unidade"]: l for l in existentes + linhas}
    with open(indice, "w", encoding="utf-8", newline="") as arq:
        wr = csv.DictWriter(arq, fieldnames=list(linhas[0].keys()))
        wr.writeheader()
        wr.writerows(todos[n] for n in nomes if n in todos)
    print(f"=== {len(linhas)} unidade(s); arquivos em {args.saida} ===")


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
