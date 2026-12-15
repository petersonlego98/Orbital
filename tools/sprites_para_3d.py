"""Gera modelos 3D das torres a partir dos sprites originais, dentro do Blender.

Uso (PowerShell, na raiz do projeto):
    & D:\\Blender\\blender.exe --background --factory-startup --python tools/sprites_para_3d.py -- duo hail
    ... -- pequenas          as 18 torres de 1x1 a 3x3, com as pecas separadas
    ... -- grandes           as 10 torres 4x4 e 5x5, em peca unica (usa o -preview, se houver)
    ... -- todas

Opcoes: --saida PASTA  --altura 1.0  --material fiel|luz  --sem-render

Cada pixel visivel vira uma celula da malha, com o proprio sprite como textura. A altura e
interpretada (um sprite de topo nao a contem): chanfro na borda, crista no eixo central e um
degrau por material. Como so o Z e inventado, a vista de cima continua identica ao sprite.
O script confere isso: renderiza de cima, 1 pixel por pixel, e compara com o original.

Escala: 32 px = 1 unidade. A frente da torre aponta para +Y.
Brilho (-heat) e liquido (-liquid) nao sao gerados: dependem do estado da torre no jogo.
"""

import argparse
import math
import sys
from pathlib import Path

import bpy
import numpy as np
from mathutils import Vector

RAIZ = Path(__file__).resolve().parent.parent
SPRITES = RAIZ / "core/assets-raw/sprites/blocks"
PX = 1 / 32

PEQUENAS = ("duo scatter scorch hail wave lancer arc swarmer salvo segment parallax "
            "fuse ripple cyclone tsunami breach diffuse sublimate").split()
GRANDES = "foreshadow spectre meltdown titan disperse afflict lustre scathe smite malign".split()


def par(sufixo, x=None, y=0):
    """Peca espelhada: o jogo desenha -r na direita e -l, invertida, na esquerda."""
    return [(sufixo + "-r", x, y, False), (sufixo + "-l", x, y, True)]


CORPO = [("", None, 0, False)]

# Camadas na ordem em que o jogo desenha (de baixo para cima), conforme Blocks.java:
# (sufixo, x, y, invertida). x/y = canto superior esquerdo em px; None = sprite do tamanho da torre.
CAMADAS = {
    "duo": [("-barrel-l", None, 0, False), ("-barrel-r", None, 0, False)] + CORPO,
    "scatter": CORPO + [("-mid", None, 0, False)],
    "wave": CORPO + [("-top", None, 0, False)],
    "salvo": [("-barrel", None, 0, False)] + par("-side"),
    "cyclone": [(f"-barrel-{i}", None, 0, False) for i in (3, 2, 1)] + CORPO,
    "tsunami": CORPO + [("-top", None, 0, False)],
    "diffuse": CORPO + par("-front"),
    "sublimate": par("-back", 43, 22) + par("-front", 39, 12) + CORPO + par("-nozzle")
                 + [("-top", None, 0, False)],
}
# foreshadow, spectre e meltdown ja sao um sprite unico, sem -preview.
CAMADAS.update({nome: [("-preview", None, 0, False)] for nome in GRANDES
                if nome not in ("foreshadow", "spectre", "meltdown")})


class Camada:
    """Um sprite posicionado na tela da torre. As matrizes tem a linha 0 no topo da imagem."""

    def __init__(self, caminho, x, y, invertida, tela):
        self.nome = caminho.stem
        self.invertida = invertida
        self.imagem = bpy.data.images.load(str(caminho))
        self.larg, self.alt = self.imagem.size
        bruto = np.empty(self.larg * self.alt * 4, dtype=np.float32)
        self.imagem.pixels.foreach_get(bruto)
        rgba = np.rint(bruto.reshape(self.alt, self.larg, 4)[::-1] * 255).astype(int)
        if invertida:
            rgba = rgba[:, ::-1]
        lado = tela or self.larg
        if x is None:
            x, y = (lado - self.larg) // 2, (lado - self.alt) // 2
        elif invertida:
            x = lado - x - self.larg
        self.x, self.y, self.lado = x, y, lado
        self.rgba = np.zeros((lado, lado, 4), dtype=int)
        # A margem transparente de uma peca pode passar da tela (sublimate-front).
        x0, y0, x1, y1 = max(x, 0), max(y, 0), min(x + self.larg, lado), min(y + self.alt, lado)
        self.rgba[y0:y1, x0:x1] = rgba[y0 - y:y1 - y, x0 - x:x1 - x]
        self.cheio = self.rgba[..., 3] > 0
        self.rgba[~self.cheio] = 0
        self.dz = 0.0

    def uv(self, col, lin):
        """UV do ponto (col, lin), em pixels da tela, na imagem original."""
        u = (col - self.x) / self.larg
        return (1 - u if self.invertida else u), 1 - (lin - self.y) / self.alt


def achar(nome):
    achados = [p for p in SPRITES.glob(f"**/{nome}.png")]
    if len(achados) != 1:
        raise FileNotFoundError(f"esperava 1 sprite '{nome}.png' em {SPRITES}, achei {len(achados)}")
    return achados[0]


def carregar(torre):
    camadas, tela = [], None
    corpo = next((c for c in CAMADAS.get(torre, CORPO) if c[0] == ""), None)
    if corpo:
        imagem = bpy.data.images.load(str(achar(torre)))
        tela = imagem.size[0]
        bpy.data.images.remove(imagem)
    for sufixo, x, y, invertida in CAMADAS.get(torre, CORPO):
        camada = Camada(achar(torre + sufixo), x, y, invertida, tela)
        tela = camada.lado
        camadas.append(camada)
    return camadas


def compor(camadas):
    total = np.zeros_like(camadas[0].rgba)
    for c in camadas:
        total[c.cheio] = c.rgba[c.cheio]
    return total


def niveis_por_cor(camadas):
    """Agrupa cada cor com a da face oposta (esquerda escura/direita clara = mesmo material)
    e ordena os materiais do mais escuro (fundo) ao mais claro (saliente)."""
    total = compor(camadas)
    oposto = total[:, ::-1]
    pares = {}
    for a, b in zip(total.reshape(-1, 4), oposto.reshape(-1, 4)):
        if a[3] and b[3]:
            votos = pares.setdefault(tuple(a[:3]), {})
            votos[tuple(b[:3])] = votos.get(tuple(b[:3]), 0) + 1
    luz = lambda c: 0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2]
    cores = {tuple(c) for k in camadas for c in k.rgba[k.cheio][:, :3]}
    brilho = {}
    for cor in cores:
        votos = pares.get(cor, {cor: 1})
        brilho[cor] = (luz(cor) + luz(max(votos, key=votos.get))) / 2
    niveis, nivel, anterior = {}, -1, None
    for cor in sorted(cores, key=lambda c: (brilho[c], c)):
        if anterior is None or brilho[cor] - anterior > 4:
            nivel += 1
        anterior = brilho[cor]
        niveis[cor] = nivel
    return niveis


def alturas(camada, niveis, fator):
    """Retorna o nivel de cada pixel e a altura-base (sem degrau) de cada canto da grade."""
    n = camada.lado
    nivel = np.full((n, n), -1)
    for lin, col in zip(*np.nonzero(camada.cheio)):
        nivel[lin, col] = niveis[tuple(camada.rgba[lin, col, :3])]

    borda = np.pad(camada.cheio, 1)
    toca_vazio = ~(borda[:-1, :-1] & borda[:-1, 1:] & borda[1:, :-1] & borda[1:, 1:])
    toca_cheio = borda[:-1, :-1] | borda[:-1, 1:] | borda[1:, :-1] | borda[1:, 1:]
    contorno = np.argwhere(toca_vazio & toca_cheio)
    dist = np.zeros((n + 1, n + 1))
    for lin in range(n + 1):
        cantos = np.stack([np.full(n + 1, lin), np.arange(n + 1)], 1)
        dist[lin] = np.sqrt(((cantos[:, None] - contorno[None]) ** 2).sum(2).min(1))

    largura = max(2.0, n * 0.06)
    chanfro = np.minimum(dist / largura, 1) * n * 0.06
    crista = (1 - np.abs(np.arange(n + 1) - n / 2) / (n / 2)) * n * 0.06
    base = n * 0.06 + chanfro + crista[None, :]
    return nivel, base * fator, n * 0.015 * fator


def empilhar(camadas):
    """Sobe cada peca o minimo para que, de cima, ela cubra as anteriores como no jogo."""
    def topo(c, reduz):
        z = c.base
        cantos = reduz.reduce([z[:-1, :-1], z[:-1, 1:], z[1:, :-1], z[1:, 1:]])
        return cantos + c.nivel * c.degrau

    for i, c in enumerate(camadas):
        for abaixo in camadas[:i]:
            juntos = c.cheio & abaixo.cheio
            if juntos.any():
                falta = (topo(abaixo, np.maximum) + abaixo.dz - topo(c, np.minimum))[juntos].max()
                c.dz = max(c.dz, falta + 0.25)
        # Pecas com o mesmo contorno teriam paredes no mesmo plano, que piscam ou saem pretas.
        # 0,02 px por camada as separa sem mudar nenhum pixel da vista de cima.
        c.folga = i * 0.02
        c.dz += c.folga


def criar_material(camada, modo):
    mat = bpy.data.materials.new(camada.nome)
    mat.use_nodes = True
    nos, ligar = mat.node_tree.nodes, mat.node_tree.links.new
    nos.clear()
    tex = nos.new("ShaderNodeTexImage")
    tex.image = camada.imagem
    tex.interpolation = "Closest"
    saida = nos.new("ShaderNodeOutputMaterial")
    if modo == "luz":
        bsdf = nos.new("ShaderNodeBsdfPrincipled")
        bsdf.inputs["Roughness"].default_value = 0.6
        ligar(tex.outputs["Color"], bsdf.inputs["Base Color"])
        ligar(bsdf.outputs[0], saida.inputs["Surface"])
    else:
        # Arranjo que o exportador glTF reconhece como material sem luz (KHR_materials_unlit).
        raio, vazio = nos.new("ShaderNodeLightPath"), nos.new("ShaderNodeBsdfTransparent")
        cor, mistura = nos.new("ShaderNodeEmission"), nos.new("ShaderNodeMixShader")
        ligar(tex.outputs["Color"], cor.inputs["Color"])
        ligar(raio.outputs["Is Camera Ray"], mistura.inputs[0])
        ligar(vazio.outputs[0], mistura.inputs[1])
        ligar(cor.outputs[0], mistura.inputs[2])
        ligar(mistura.outputs[0], saida.inputs["Surface"])
    return mat


def criar_objeto(camada, modo):
    n, nivel = camada.lado, camada.nivel
    verts, indice, faces, uvs = [], {}, [], []

    def vert(lin, col, niv):
        chave = (lin, col, niv)
        if chave not in indice:
            z = 0.0 if niv < 0 else camada.base[lin, col] + niv * camada.degrau
            indice[chave] = len(verts)
            verts.append(((col - n / 2) * PX, (n / 2 - lin) * PX, z * PX))
        return indice[chave]

    def face(cantos, uv):
        faces.append([vert(*c) for c in cantos])
        uvs.extend(uv)

    # Paredes usam um unico texel por cor: continuam na paleta e podem ser simplificadas.
    texel = {}
    for lin, col in zip(*np.nonzero(camada.cheio)):
        texel.setdefault(tuple(camada.rgba[lin, col, :3]), camada.uv(col + .5, lin + .5))

    def niv(lin, col):
        return int(nivel[lin, col]) if 0 <= lin < n and 0 <= col < n else -1

    for lin, col in zip(*(v.tolist() for v in np.nonzero(camada.cheio))):
        k = niv(lin, col)
        quad = [(lin + 1, col), (lin + 1, col + 1), (lin, col + 1), (lin, col)]
        uv = [camada.uv(c, l) for l, c in quad]
        face([(*p, k) for p in quad], uv)
        face([(*p, -1) for p in reversed(quad)], uv[::-1])
        cor = texel[tuple(camada.rgba[lin, col, :3])]
        vizinhos = (niv(lin + 1, col), niv(lin, col + 1), niv(lin - 1, col), niv(lin, col - 1))
        for i, v in enumerate(vizinhos):
            if v < k:
                a, b = quad[i], quad[(i + 1) % 4]
                face([(*a, v), (*b, v), (*b, k), (*a, k)], [cor] * 4)

    malha = bpy.data.meshes.new(camada.nome)
    malha.from_pydata(verts, [], faces)
    camada_uv = malha.uv_layers.new(name="sprite")
    camada_uv.data.foreach_set("uv", np.array(uvs, dtype=np.float32).ravel())
    malha.materials.append(criar_material(camada, modo))
    obj = bpy.data.objects.new(camada.nome, malha)
    obj.location = (camada.folga * PX, camada.folga * PX, camada.dz * PX)
    bpy.context.scene.collection.objects.link(obj)

    # Junta faces coplanares sem atravessar emendas de UV.
    bpy.context.view_layer.objects.active = obj
    obj.select_set(True)
    mod = obj.modifiers.new("simplificar", "DECIMATE")
    mod.decimate_type = "DISSOLVE"
    mod.angle_limit = math.radians(0.1)
    mod.delimit = {"UV"}
    bpy.ops.object.modifier_apply(modifier=mod.name)
    obj.select_set(False)
    return obj


def preparar_cena():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    cena = bpy.context.scene
    cena.render.engine = "CYCLES"
    cena.cycles.device = "CPU"
    cena.cycles.use_denoising = False
    cena.render.film_transparent = True
    cena.render.dither_intensity = 0
    cena.render.image_settings.file_format = "PNG"
    cena.render.image_settings.color_mode = "RGBA"
    cena.view_settings.view_transform = "Standard"
    mundo = bpy.data.worlds.new("mundo")
    cena.world = mundo
    camera = bpy.data.objects.new("camera", bpy.data.cameras.new("camera"))
    camera.data.type = "ORTHO"
    cena.collection.objects.link(camera)
    cena.camera = camera
    return cena, camera


def renderizar(cena, camera, destino, lado, escala, direcao, centro, amostras, filtro):
    alvo = Vector(centro)
    camera.location = alvo + Vector(direcao).normalized() * 50
    camera.rotation_euler = (alvo - camera.location).to_track_quat("-Z", "Y").to_euler()
    camera.data.ortho_scale = escala
    cena.render.resolution_x = cena.render.resolution_y = lado
    cena.cycles.samples = amostras
    cena.cycles.pixel_filter_type = "BOX" if filtro < 0.1 else "BLACKMAN_HARRIS"
    cena.cycles.filter_width = filtro
    cena.render.filepath = str(destino)
    bpy.ops.render.render(write_still=True)


def comparar(destino, esperado):
    """Conta pixels cuja silhueta ou cor (tolerancia de 1/255, arredondamento) difere."""
    img = bpy.data.images.load(str(destino), check_existing=False)
    lado = img.size[0]
    bruto = np.empty(lado * lado * 4, dtype=np.float32)
    img.pixels.foreach_get(bruto)
    obtido = np.rint(bruto.reshape(lado, lado, 4)[::-1] * 255).astype(int)
    bpy.data.images.remove(img)
    cheio = esperado[..., 3] > 0
    errado = (obtido[..., 3] > 127) != cheio
    errado |= cheio & (np.abs(obtido[..., :3] - esperado[..., :3]).max(2) > 1)
    return int(errado.sum()), int(cheio.sum())


def gerar(torre, args):
    cena, camera = preparar_cena()
    camadas = carregar(torre)
    niveis = niveis_por_cor(camadas)
    for c in camadas:
        c.nivel, c.base, c.degrau = alturas(c, niveis, args.altura)
    empilhar(camadas)

    raiz = bpy.data.objects.new(f"{torre}-raiz", None)
    cena.collection.objects.link(raiz)
    objetos = [criar_objeto(c, args.material) for c in camadas]
    for obj in objetos:
        obj.parent = raiz

    pasta = args.saida / torre
    pasta.mkdir(parents=True, exist_ok=True)
    lado = camadas[0].lado
    linha = f"{torre}: {len(objetos)} peca(s), {sum(len(o.data.polygons) for o in objetos)} faces"
    ok = True
    if not args.sem_render:
        topo = pasta / f"{torre}-topo.png"
        # Desvio minusculo: no centro exato do pixel o raio pode cair na diagonal entre dois
        # triangulos e sair preto, embora a malha esteja certa (acontecia no segment).
        renderizar(cena, camera, topo, lado, lado * PX, (0, 0, 1),
                   (0.031 * PX, 0.017 * PX, 0), 1, 0.01)
        if args.material == "fiel":
            erros, total = comparar(topo, compor(camadas))
            ok = erros == 0
            linha += f", vista de cima: {total - erros}/{total} pixels iguais"
        if args.material == "luz":
            sol = bpy.data.objects.new("sol", bpy.data.lights.new("sol", "SUN"))
            sol.data.energy = 3
            sol.rotation_euler = (0.6, 0.3, 0)
            cena.collection.objects.link(sol)
        renderizar(cena, camera, pasta / f"{torre}-perspectiva.png", 768, lado * PX * 1.35,
                   (0.8, -1.1, 1.0), (0, 0, lado * PX * 0.12), 32, 1.5)

    bpy.ops.file.pack_all()
    bpy.ops.wm.save_as_mainfile(filepath=str(pasta / f"{torre}.blend"))
    bpy.ops.object.select_all(action="DESELECT")
    for obj in [raiz, *objetos]:
        obj.select_set(True)
    bpy.ops.export_scene.gltf(filepath=str(pasta / f"{torre}.glb"), export_format="GLB",
                              use_selection=True)
    return ok, linha


def main():
    argv = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    ap = argparse.ArgumentParser(prog="sprites_para_3d.py")
    ap.add_argument("torres", nargs="+", help="nomes, ou: pequenas, grandes, todas")
    ap.add_argument("--saida", type=Path, default=RAIZ / "out/torres3d")
    ap.add_argument("--altura", type=float, default=1.0, help="multiplica o relevo")
    ap.add_argument("--material", choices=("fiel", "luz"), default="fiel",
                    help="fiel = cor exata, sem luz; luz = reage a iluminacao da cena")
    ap.add_argument("--sem-render", action="store_true", help="pula as imagens e a conferencia")
    args = ap.parse_args(argv)
    if args.altura <= 0:
        ap.error("--altura precisa ser maior que 0")
    args.saida = args.saida.resolve()

    grupos = {"pequenas": PEQUENAS, "grandes": GRANDES, "todas": PEQUENAS + GRANDES}
    nomes = list(dict.fromkeys(n for t in args.torres for n in grupos.get(t, [t])))
    ruins = [n for n in nomes if n not in grupos["todas"]]
    if ruins:
        ap.error(f"torre desconhecida: {', '.join(ruins)}. Conhecidas: {', '.join(grupos['todas'])}")

    resumo = []
    for nome in nomes:
        resumo.append(gerar(nome, args))
    print("\n=== RESUMO ===")
    for ok, linha in resumo:
        print(("OK    " if ok else "FALHA ") + linha)
    print(f"Arquivos em {args.saida}")
    return 0 if all(ok for ok, _ in resumo) else 1


if __name__ == "__main__":
    # O Blender sai com codigo 0 mesmo quando o script quebra; aqui o erro vira codigo 1.
    try:
        codigo = main()
    except Exception:
        import traceback
        traceback.print_exc()
        codigo = 1
    sys.stdout.flush()
    sys.exit(codigo)
