"""Gera os modelos 3D das unidades terrestres para o Tripo 3D, dentro do Blender.

Uso (PowerShell, na raiz do projeto):
    & D:\\Blender\\blender.exe --background --factory-startup --python-exit-code 1 --python tools/unidades_terrestres_tripo.py -- todas
    ... -- dagger toxopid            (so essas unidades)
    ... -- todas --sem-render        (sem as vistas em PNG)
    ... -- todas --limite 12000      (orcamento de triangulos por unidade; 0 = nao reduz)

Para cada unidade monta as pecas na pose de repouso (as mesmas regras do jogo em
GroundUnitRenderer/conferir_composicao_unidades.py), junta tudo numa malha so com um atlas
unico dos sprites (cores originais, borda estendida) e grava em modelos_tripo/unidades/<nome>/:
    <nome>.glb            malha unica + textura embutida (para o Tripo 3D)
    <nome>.blend          cena do Blender (malha + atlas empacotado)
    <nome>-textura.png    atlas usado na malha
    <nome>-sprite.png     sprite 2D de referencia (corpo; unidades crawl nao tem um unico)
    <nome>-vista.png      vista 3/4
    <nome>-topo.png       vista de cima

Convencao do GLB (glTF): +Y para cima, frente da unidade em +Z, 1 unidade = 32 px de sprite
(no jogo 4 px = 1 unidade de mundo). O .blend fica em Z para cima, frente em -Y.
As pecas de origem sao os .blend de out/unidades3d/<sprite>/; se faltar, refaz pelo sprite.
"""

import argparse
import csv
import json
import math
import shutil
import sys
import time
from pathlib import Path

import bmesh
import bpy
import numpy as np
from mathutils import Matrix, Vector

sys.path.insert(0, str(Path(__file__).resolve().parent))
from sprites_para_3d import Camada, alturas, criar_objeto, niveis_por_cor, PX, RAIZ  # noqa: E402
from tripo_para_sprite import ler_rgba  # noqa: E402
from unidades_terrestres_dados import model_name  # noqa: E402

CATALOGO = json.loads((RAIZ / "core/assets/models/units3d.json").read_text(encoding="utf-8"))
ESCALA = CATALOGO["scale"]          # px de sprite por unidade de mundo (4)
SEP = RAIZ / "sprites_separados"
OUT3D = RAIZ / "out/unidades3d"
DESTINO = RAIZ / "modelos_tripo"
PASTA = DESTINO / "unidades"
PAD = 2                             # pixels de borda estendida em volta de cada sprite no atlas
LIMITE_PADRAO = 16000


# ---------------------------------------------------------------------------------------------
# Atlas de texturas: um PNG unico com os sprites da unidade (cor da borda espalhada)
# ---------------------------------------------------------------------------------------------

def estender(rgba):
    """RGB do sprite com a cor da borda espalhada para fora (igual a textura_estendida)."""
    cor, cheio = rgba[..., :3].astype(np.float32), rgba[..., 3] > 0
    while not cheio.all():
        novo_cor, novo_cheio = cor.copy(), cheio.copy()
        for eixo, passo in ((0, 1), (0, -1), (1, 1), (1, -1)):
            vizinho = np.roll(cheio, passo, eixo)
            fatia = [slice(None)] * 2
            fatia[eixo] = 0 if passo == 1 else -1
            vizinho[tuple(fatia)] = False
            usar = vizinho & ~novo_cheio
            novo_cor[usar] = np.roll(cor, passo, eixo)[usar]
            novo_cheio |= usar
        cor, cheio = novo_cor, novo_cheio
    return cor


def montar_atlas(sprites):
    """Empacota os sprites (topo para baixo) num atlas retangular. Retorna W, H, rgb, celulas."""
    imagens = {}
    for s in sprites:
        rgb = estender(ler_rgba(SEP / (s + ".png")))
        imagens[s] = np.pad(rgb, ((PAD, PAD), (PAD, PAD), (0, 0)), mode="edge")
    area = sum(im.shape[0] * im.shape[1] for im in imagens.values())
    largo = max(im.shape[1] for im in imagens.values())
    W = 1
    while W < max(largo, math.ceil(math.sqrt(area) * 1.05)):
        W *= 2
    ordem = sorted(imagens, key=lambda s: (-imagens[s].shape[0], -imagens[s].shape[1]))
    pos, x, y, altura_linha = {}, PAD, PAD, 0
    for s in ordem:
        h, w = imagens[s].shape[:2]
        if x + w + PAD > W:
            x, y, altura_linha = PAD, y + altura_linha + PAD, 0
        pos[s] = (x, y)
        x += w + PAD
        altura_linha = max(altura_linha, h)
    H = 1
    while H < y + altura_linha + PAD:
        H *= 2
    atlas = np.full((H, W, 3), (30, 32, 38), dtype=np.float32)
    celulas = {}
    for s in ordem:
        im = imagens[s]
        h, w = im.shape[:2]
        px, py = pos[s]
        atlas[py:py + h, px:px + w] = im
        celulas[s] = (px + PAD, py + PAD, w - 2 * PAD, h - 2 * PAD)
    return W, H, atlas, celulas


def criar_imagem(nome, W, H, rgb, caminho):
    final = np.ones((H, W, 4), dtype=np.float32)
    final[..., :3] = rgb[::-1].astype(np.float32) / 255.0
    img = bpy.data.images.new(nome, W, H, alpha=False)
    img.pixels.foreach_set(final.ravel())
    img.update()
    img.filepath_raw = str(caminho)
    img.file_format = "PNG"
    img.save()
    img.pack()
    return img


def criar_material(nome, imagem):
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


# ---------------------------------------------------------------------------------------------
# Pose de repouso (mesmas regras de conferir_composicao_unidades.py / GroundUnitRenderer)
# ---------------------------------------------------------------------------------------------

def pose_pernas(u):
    """LegsComp.resetLegs/legOffset/legAngle/slerp (baseRotation = 0), em px de canvas."""
    n = u["legCount"]
    length, base_off, ext = u["legLength"], u["legBaseOffset"], u["legExtension"]
    straight = u["legStraightness"]
    base_straight = u["baseLegStraightness"]
    straight_len = u.get("legStraightLength", 1.0)
    out = {k: [0.0] * n for k in ("ax", "ay", "jx", "jy", "fx", "fy", "sx", "sy", "fa")}
    for i in range(n):
        d = 360.0 / n * i + (360.0 / n) / 2.0
        ox, oy = math.cos(math.radians(d)) * base_off, math.sin(math.radians(d)) * base_off
        if straight > 0:
            sx, sy = math.cos(math.radians(d)) * base_off, math.sin(math.radians(d)) * base_off
            sy = (1.0 if sy >= 0 else -1.0) * base_off * straight_len
            ox = ox + (sx - ox) * base_straight
            oy = oy + (sy - oy) * base_straight
        dst = d
        if straight > 0:
            target = -90.0 if i >= n // 2 else 90.0
            diff = (target - d + 180.0) % 360.0 - 180.0
            dst = d + diff * straight
        jx, jy = ox + math.cos(math.radians(dst)) * length * 0.5, oy + math.sin(math.radians(dst)) * length * 0.5
        bx, by = ox + math.cos(math.radians(dst)) * length, oy + math.sin(math.radians(dst)) * length
        dx, dy = bx - jx, by - jy
        dl = math.hypot(dx, dy)
        vx, vy = (-dx / dl * ext, -dy / dl * ext) if dl > 1e-4 else (0.0, 0.0)
        # jogo (x frente, y esquerda) -> canvas (x direita, y baixo): (-y, -x) * 4
        out["ax"][i], out["ay"][i] = -oy * ESCALA, -ox * ESCALA
        out["jx"][i], out["jy"][i] = -jy * ESCALA, -jx * ESCALA
        out["fx"][i], out["fy"][i] = -by * ESCALA, -bx * ESCALA
        out["sx"][i], out["sy"][i] = -(jy + vy) * ESCALA, -(jx + vx) * ESCALA
        out["fa"][i] = math.degrees(math.atan2(by - oy, bx - ox))
    return out


def pose_unidade(u, altura):
    """Lista de pecas na ordem de UnitType.draw; x/z em px de canvas (z para baixo), y = altura."""
    kind = u["kind"]
    ops = []

    def parte(peca, dx=0.0, dy=0.0, rot=0.0, flip=False, y=0.0):
        if peca is None:
            return
        ops.append(dict(sprite=peca["sprite"], bone=False, x=dx, z=dy, rot=rot, flip=flip, y=y))

    def osso(peca, x1, z1, x2, z2, y):
        if peca is None:
            return
        ops.append(dict(sprite=peca["sprite"], bone=True, x1=x1, z1=z1, x2=x2, z2=z2, y=y))

    def armas(y):
        for w in u.get("weapons", []):
            parte(w, w["x"], w["y"], w["baseRotation"], False, y)
            if w["mirror"]:
                parte(w, -w["x"], w["y"], -w["baseRotation"], True, y)

    if kind == "mech":
        y = 0.0
        parte(u["leg"], y=y)
        parte(u["leg"], flip=True, y=y + 0.02 * altura(u["leg"]))
        y += altura(u["leg"])
        parte(u["base"], y=y)
        y += altura(u["base"])
        parte(u["body"], y=y)
        y += altura(u["body"])
        armas(y)
    elif kind == "tank":
        y = 0.0
        parte(u["treads"], y=y)
        y += altura(u["treads"])
        parte(u["body"], y=y)
        y += altura(u["body"])
        armas(y)
    elif kind == "hover":
        y = 0.0
        parte(u["body"], y=y)
        y += altura(u["body"])
        armas(y)
    elif kind == "crawl":
        n = len(u["segments"])
        spacing = u["segmentSpacing"] * ESCALA
        for i, s in enumerate(u["segments"]):
            parte(s, dy=(i - (n - 1) / 2.0) * spacing)
    elif kind == "legs":
        pose = pose_pernas(u)
        h_foot = altura(u["foot"]) if u.get("foot") else 0.0
        h_leg = altura(u["leg"]) if u.get("leg") else 0.0
        h_lb = altura(u["legBase"]) if u.get("legBase") else 0.0
        h_j = altura(u["joint"]) if u.get("joint") else 0.0
        h_jb = altura(u["jointBase"]) if u.get("jointBase") else 0.0
        y_foot = 0.0
        y_leg = h_foot * 0.5
        y_lb = y_leg + h_leg * 0.25
        y_j = y_lb + h_lb * 0.25
        y_jb = y_j + h_j * 0.25
        y_base = y_jb + h_jb * 0.25
        y_body = y_base + (altura(u["base"]) if u.get("base") else 0.0)
        y_arm = y_body + (altura(u["body"]) if u.get("body") else 0.0)
        for i in range(u["legCount"]):
            if u.get("foot"):
                parte(u["foot"], pose["fx"][i], pose["fy"][i], pose["fa"][i], False, y_foot)
        for i in range(u["legCount"]):
            osso(u.get("leg"), pose["ax"][i], pose["ay"][i], pose["jx"][i], pose["jy"][i], y_leg)
        for i in range(u["legCount"]):
            osso(u.get("legBase"), pose["sx"][i], pose["sy"][i], pose["fx"][i], pose["fy"][i], y_lb)
        for i in range(u["legCount"]):
            if u.get("joint"):
                parte(u["joint"], pose["jx"][i], pose["jy"][i], 0, False, y_j)
        for i in range(u["legCount"]):
            if u.get("jointBase"):
                parte(u["jointBase"], pose["ax"][i], pose["ay"][i], 0, False, y_jb)
        if u.get("base"):
            parte(u["base"], y=y_base)
        if u.get("body"):
            parte(u["body"], y=y_body)
        armas(y_arm)
    return ops


def matriz(op, w, h):
    """Afim da peca: local do Blender (X direita, Y frente, Z altura) -> mundo (X, Y para tras, Z).

    x/z em px de canvas; PX converte px para a unidade do Blender. O eixo Y local (frente do
    sprite) vira -Y no mundo, entao no glTF a frente fica em +Z.
    """
    s = max(w, h)
    if op["bone"]:
        dx, dz = op["x2"] - op["x1"], op["z2"] - op["z1"]
        L = math.hypot(dx, dz)
        if L < 1e-3:
            return None
        yaw = math.atan2(-dz, dx)
        c, sn = math.cos(yaw), math.sin(yaw)
        A, B, C, D = (L / w) * c, sn, -(L / w) * sn, c
        tx, ty = (op["x1"] + op["x2"]) / 2.0, (op["z1"] + op["z2"]) / 2.0
    else:
        rot = math.radians(op["rot"])
        c, sn = math.cos(rot), math.sin(rot)
        f = -1.0 if op["flip"] else 1.0
        A, B, C, D = f * c, sn, -f * sn, c
        tx, ty = op["x"], op["z"]
    return Matrix(((A, -B, 0.0, tx * PX), (C, -D, 0.0, ty * PX), (0.0, 0.0, 1.0, op["y"] * PX), (0.0, 0.0, 0.0, 1.0)))


# ---------------------------------------------------------------------------------------------
# Pecas: carrega o .blend de out/unidades3d ou refaz pelo sprite
# ---------------------------------------------------------------------------------------------

def carregar_peca(sprite):
    nome = model_name(sprite)
    arquivo = OUT3D / sprite / (nome + ".blend")
    if arquivo.exists():
        with bpy.data.libraries.load(str(arquivo), link=False) as (de, para):
            para.objects = list(de.objects)
        obj = next(o for o in para.objects if o is not None and o.type == "MESH")
        bpy.context.scene.collection.objects.link(obj)
        return obj
    fonte = SEP / (sprite + ".png")
    rgba = ler_rgba(fonte)
    lado = max(rgba.shape[:2])
    camada = Camada(fonte, None, None, False, lado)
    camada.nivel, camada.base, camada.degrau = alturas(camada, niveis_por_cor([camada]), 1.0)
    camada.folga = 0.0
    return criar_objeto(camada, "fiel")


def altura_da_malha(mesh):
    co = np.empty(len(mesh.vertices) * 3, dtype=np.float32)
    mesh.vertices.foreach_get("co", co)
    return float(co.reshape(-1, 3)[:, 2].max()) / PX


def instanciar(ops, pecas, celulas, W, H, material):
    objetos = []
    for i, op in enumerate(ops):
        peca = pecas[op["sprite"]]
        m = matriz(op, peca["w"], peca["h"])
        if m is None:
            continue
        malha = peca["malha"].copy()
        cx, cy, cw, ch = celulas[op["sprite"]]
        uvl = malha.uv_layers.active
        uv = np.empty(len(malha.loops) * 2, dtype=np.float32)
        uvl.data.foreach_get("uv", uv)
        uv = uv.reshape(-1, 2)
        uv[:, 0] = (cx + uv[:, 0] * cw) / W
        uv[:, 1] = (H - (cy + ch)) / H + uv[:, 1] * (ch / H)
        uvl.data.foreach_set("uv", uv.ravel())
        obj = bpy.data.objects.new("%s-%02d" % (op["sprite"], i), malha)
        bpy.context.scene.collection.objects.link(obj)
        obj.matrix_world = m
        malha.materials.clear()
        malha.materials.append(material)
        objetos.append(obj)
    return objetos


def aplicar_modificador(obj, mod):
    bpy.ops.object.select_all(action="DESELECT")
    obj.select_set(True)
    bpy.context.view_layer.objects.active = obj
    bpy.ops.object.modifier_apply(modifier=mod.name)


def limpar_nao_usados(manter):
    for o in list(bpy.data.objects):
        if o is not manter:
            bpy.data.objects.remove(o, do_unlink=True)
    for bloco in (bpy.data.meshes, bpy.data.materials, bpy.data.images):
        for d in list(bloco):
            if d.users == 0:
                bloco.remove(d)


# ---------------------------------------------------------------------------------------------
# Vista previa (Cycles, luz ambiente + sol)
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


def renderizar(cena, camera, caminho, lado, escala, direcao, centro, amostras=12):
    alvo = Vector(centro)
    camera.location = alvo + Vector(direcao).normalized() * 100
    camera.rotation_euler = (alvo - camera.location).to_track_quat("-Z", "Y").to_euler()
    camera.data.ortho_scale = escala
    cena.render.resolution_x = cena.render.resolution_y = lado
    cena.cycles.samples = amostras
    cena.render.filepath = str(caminho)
    bpy.ops.render.render(write_still=True)


# ---------------------------------------------------------------------------------------------
# Uma unidade
# ---------------------------------------------------------------------------------------------

def caixa(malha):
    co = np.empty(len(malha.vertices) * 3, dtype=np.float32)
    malha.vertices.foreach_get("co", co)
    co = co.reshape(-1, 3)
    return co.min(0), co.max(0)


def gerar(u, args):
    nome = u["name"]
    inicio = time.time()
    bpy.ops.wm.read_factory_settings(use_empty=True)

    # 1. sprites usados e atlas
    ops_sprites = []
    for w in u.get("weapons", []):
        ops_sprites.append(w["sprite"])
    for chave in ("treads", "foot", "leg", "legBase", "joint", "jointBase", "base", "body"):
        if u.get(chave):
            ops_sprites.append(u[chave]["sprite"])
    for s in u.get("segments", []):
        ops_sprites.append(s["sprite"])
    sprites = list(dict.fromkeys(ops_sprites))
    W, H, rgb, celulas = montar_atlas(sprites)

    pasta = PASTA / nome
    pasta.mkdir(parents=True, exist_ok=True)
    img = criar_imagem(nome + "-atlas", W, H, rgb, pasta / (nome + "-textura.png"))
    material = criar_material(nome, img)

    # 2. pecas (malha completa, sem a reducao do .o3d) e alturas em px
    pecas = {}
    for s in sprites:
        obj = carregar_peca(s)
        pecas[s] = dict(malha=obj.data, w=None, h=None)
    # dimensoes do sprite no catalogo
    for chave in ("treads", "foot", "leg", "legBase", "joint", "jointBase", "base", "body"):
        if u.get(chave):
            pecas[u[chave]["sprite"]].update(w=u[chave]["w"], h=u[chave]["h"])
    for s in u.get("segments", []):
        pecas[s["sprite"]].update(w=s["w"], h=s["h"])
    for w in u.get("weapons", []):
        pecas[w["sprite"]].update(w=w["w"], h=w["h"])
    alturas_px = {s: altura_da_malha(p["malha"]) for s, p in pecas.items()}

    def altura(peca):
        return alturas_px[peca["sprite"]]

    # 3. instancias na pose de repouso
    ops = pose_unidade(u, altura)
    objetos = instanciar(ops, pecas, celulas, W, H, material)
    if not objetos:
        raise RuntimeError(f"{nome}: nenhuma peca gerada")

    # 4. junta tudo numa malha so
    bpy.ops.object.select_all(action="DESELECT")
    for o in objetos:
        o.select_set(True)
    bpy.context.view_layer.objects.active = objetos[0]
    bpy.ops.object.join()
    obj = bpy.context.view_layer.objects.active
    bpy.ops.object.transform_apply(location=True, rotation=True, scale=True)
    obj.name = nome
    obj.data.name = nome
    malha = obj.data

    mod = obj.modifiers.new("tri", "TRIANGULATE")
    aplicar_modificador(obj, mod)
    antes = len(malha.polygons)
    if args.limite and antes > args.limite:
        mod = obj.modifiers.new("reduzir", "DECIMATE")
        mod.ratio = args.limite / antes
        aplicar_modificador(obj, mod)
        mod = obj.modifiers.new("tri", "TRIANGULATE")
        aplicar_modificador(obj, mod)
    triangulos = len(malha.polygons)

    bm = bmesh.new()
    bm.from_mesh(malha)
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    bm.to_mesh(malha)
    bm.free()
    malha.update()
    limpar_nao_usados(obj)

    # 5. grava .blend e .glb
    blend = pasta / (nome + ".blend")
    glb = pasta / (nome + ".glb")
    bpy.ops.wm.save_as_mainfile(filepath=str(blend))
    bpy.ops.object.select_all(action="DESELECT")
    obj.select_set(True)
    bpy.context.view_layer.objects.active = obj
    bpy.ops.export_scene.gltf(filepath=str(glb), export_format="GLB", use_selection=True)

    # sprite 2D de referencia
    if u.get("body"):
        shutil.copyfile(SEP / (u["body"]["sprite"] + ".png"), pasta / (nome + "-sprite.png"))

    # 6. vistas
    minimo, maximo = caixa(malha)
    centro = ((minimo + maximo) / 2).tolist()
    tamanho = maximo - minimo
    if not args.sem_render:
        cena, camera = preparar_cena()
        lado_top = max(tamanho[0], tamanho[1])
        renderizar(cena, camera, pasta / (nome + "-topo.png"), 512, lado_top * 1.12,
                   (0, 0, 1), (centro[0], centro[1], 0), 12)
        renderizar(cena, camera, pasta / (nome + "-vista.png"), 640, max(tamanho) * 1.25,
                   (0.85, -1.15, 0.95), (centro[0], centro[1], centro[2] * 0.8), 16)

    # 7. confere o GLB reimportando numa cena limpa
    conferencia = conferir_glb(glb, W, H, tamanho, triangulos)
    px = 1.0 / PX
    linha = dict(
        unidade=nome, tipo=u["kind"], linha=u.get("line", ""), tier=u.get("tier", 0),
        triangulos=triangulos, triangulos_antes=antes, atlas=f"{W}x{H}",
        sprites=len(sprites), glb_kb=round(glb.stat().st_size / 1024),
        blend_kb=round(blend.stat().st_size / 1024),
        largura_px=round(float(tamanho[0]) * px), comprimento_px=round(float(tamanho[1]) * px),
        altura_px=round(float(tamanho[2]) * px),
        confere=conferencia, segundos=round(time.time() - inicio, 1),
    )
    return linha


def conferir_glb(caminho, W, H, tamanho, triangulos):
    """Reimporta o GLB e confere malha unica, material, textura e medidas."""
    bpy.ops.wm.read_factory_settings(use_empty=True)
    bpy.ops.import_scene.gltf(filepath=str(caminho))
    malhas = [o for o in bpy.context.scene.objects if o.type == "MESH"]
    if len(malhas) != 1:
        raise RuntimeError(f"{caminho.name}: esperava 1 malha, achei {len(malhas)}")
    obj = malhas[0]
    malha = obj.data
    tris = sum(len(p.vertices) - 2 for p in malha.polygons)
    mats = [m for m in malha.materials if m]
    imagens = []
    for m in mats:
        for no in m.node_tree.nodes if m.node_tree else []:
            if no.type == "TEX_IMAGE" and no.image and no.image.size[0]:
                imagens.append(tuple(no.image.size))
    matriz = np.array(obj.matrix_world, dtype=np.float32)
    co = np.empty(len(malha.vertices) * 3, dtype=np.float32)
    malha.vertices.foreach_get("co", co)
    co = co.reshape(-1, 3) @ matriz[:3, :3].T + matriz[:3, 3]
    ext = co.max(0) - co.min(0)
    uv = np.empty(len(malha.loops) * 2, dtype=np.float32)
    malha.uv_layers.active.data.foreach_get("uv", uv)
    uv = uv.reshape(-1, 2)
    problemas = []
    if len(mats) != 1:
        problemas.append(f"{len(mats)} materiais")
    if imagens != [(W, H)]:
        problemas.append(f"textura {imagens}")
    if tris != triangulos:
        problemas.append(f"{tris} tris != {triangulos}")
    if np.abs(ext - tamanho).max() > 0.002:
        problemas.append(f"medidas {np.round(ext, 4)} != {np.round(tamanho, 4)}")
    if uv.min() < -0.001 or uv.max() > 1.001:
        problemas.append(f"uv fora de 0..1 ({uv.min():.3f}..{uv.max():.3f})")
    if problemas:
        raise RuntimeError(f"{caminho.name}: " + "; ".join(problemas))
    return "ok"


def main():
    argv = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    ap = argparse.ArgumentParser(prog="unidades_terrestres_tripo.py")
    ap.add_argument("nomes", nargs="+", help="unidades, ou: todas")
    ap.add_argument("--limite", type=int, default=LIMITE_PADRAO, help="triangulos por unidade (0 = nao reduz)")
    ap.add_argument("--sem-render", action="store_true", help="pula as vistas em PNG")
    args = ap.parse_args(argv)
    nomes = [u["name"] for u in CATALOGO["units"]]
    escolhidas = nomes if args.nomes == ["todas"] else list(dict.fromkeys(args.nomes))
    ruins = [n for n in escolhidas if n not in nomes]
    if ruins:
        ap.error(f"unidades desconhecidas: {', '.join(ruins)}")

    DESTINO.mkdir(parents=True, exist_ok=True)
    PASTA.mkdir(parents=True, exist_ok=True)
    por_nome = {u["name"]: u for u in CATALOGO["units"]}
    linhas = []
    for n in escolhidas:
        linha = gerar(por_nome[n], args)
        linhas.append(linha)
        print(f"GERADO {n}: {linha['triangulos']} tris (antes {linha['triangulos_antes']}), atlas {linha['atlas']}, "
              f"glb {linha['glb_kb']} KB, {linha['segundos']} s", flush=True)

    indice = DESTINO / "indice.csv"
    existentes = []
    if indice.exists():
        with open(indice, encoding="utf-8", newline="") as arq:
            existentes = [l for l in csv.DictReader(arq) if l["unidade"] not in {x["unidade"] for x in linhas}]
    todos = {l["unidade"]: l for l in existentes + linhas}
    ordem = [n for n in nomes if n in todos]
    with open(indice, "w", encoding="utf-8", newline="") as arq:
        wr = csv.DictWriter(arq, fieldnames=list(linhas[0].keys()))
        wr.writeheader()
        wr.writerows(todos[n] for n in ordem)
    print(f"=== {len(linhas)} unidade(s) geradas; arquivos em {PASTA}; indice em {indice} ===")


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
