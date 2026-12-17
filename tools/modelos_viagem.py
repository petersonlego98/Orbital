"""Gera os modelos 3D da viagem de carga (nave, plataforma e colonia) em core/assets/models.

Uso, na raiz do projeto (so precisa de numpy e Pillow, sem Blender):
    python tools/modelos_viagem.py

O formato .o3d e o mesmo de modelos_para_jogo.py. Tudo sai da arte do proprio jogo: voyage.png junta a paleta dos
blocos com os sprites vistos de cima (capsula, plataforma, nucleo, conteiner...), e floor-*.png repete os pisos dos
setores. As cores saturadas (ambar) brilham no jogo como lampadas.
"""

import struct
from pathlib import Path

import numpy as np
from PIL import Image

RAIZ = Path(__file__).resolve().parent.parent
DESTINO, SPRITES = RAIZ / "core/assets/models", RAIZ / "core/assets-raw/sprites/blocks"
CLARO, CINZA, ESCURO, PRETO, AMBAR, LARANJA, LUZ, PAINEL = range(8)
PALETA = ["b0bac0", "989aa4", "6e7080", "2f2d39", "ffd37f", "d4816b", "ffe18f", "4b5070"]
FICHAS = ["campaign/launchpod", "campaign/advanced-launch-pad", "storage/core-shard", "storage/container",
          "storage/vault", "power/battery-large", "power/solar-panel-large", "lado"]
POD, PLATAFORMA, NUCLEO, CONTEINER, COFRE, BATERIA, SOLAR, LADO = range(8)
PISOS = ["ferric-stone", "ferric-craters", "carbon-stone", "ice", "snow", "dacite", "red-stone", "hotrock", "sand-floor", "grass",
         "shallow-water", "crystalline-stone", "crystal-floor", "arkyic-stone", "yellow-stone", "yellow-stone-plates", "dirt",
         "crater-stone", "stone", "beryllic-stone", "red-ice", "dense-red-stone"]
TAU = 2 * np.pi


class Malha:
    def __init__(self):
        self.tri, self.cor = [], []

    def face(self, *pontos, cor, miolo=None):
        """Com miolo, a face e virada para longe desse ponto."""
        p = [np.asarray(q, float) for q in pontos]
        if miolo is not None and np.dot(np.cross(p[1] - p[0], p[2] - p[0]), p[0] - miolo) < 0:
            p.reverse()
        for i in range(1, len(p) - 1):
            if np.linalg.norm(np.cross(p[i] - p[0], p[i + 1] - p[0])) > 1e-9:
                self.tri.append((p[0], p[i], p[i + 1]))
                self.cor.append(cor)

    def pintada(self, pontos, uvs, ficha, miolo):
        """Face com um pedaco de sprite; uvs de 0 a 1 dentro da ficha."""
        p = [np.asarray(q, float) for q in pontos]
        uv = [((ficha % 4 + 0.01 + 0.98 * u) / 4, (128 + (ficha // 4 + 0.01 + 0.98 * v) * 256) / 1024) for u, v in uvs]
        if np.dot(np.cross(p[1] - p[0], p[2] - p[0]), p[0] - miolo) < 0:
            p.reverse()
            uv.reverse()
        for i in range(1, len(p) - 1):
            if np.linalg.norm(np.cross(p[i] - p[0], p[i + 1] - p[0])) > 1e-9:
                self.tri.append((p[0], p[i], p[i + 1]))
                self.cor.append((uv[0], uv[i], uv[i + 1]))

    def bloco(self, forma, centro, metade, niveis, ficha, faixa=(0.0, 1.0), fundo=True):
        """Bloco do jogo em 3D: o sprite cobre o topo e os chanfros, a ficha LADO as paredes.

        forma: contorno de -1 a 1; niveis: [(escala, altura), ...] de baixo para cima."""
        cx, cz = centro
        meio = np.array((cx, (niveis[0][1] + niveis[-1][1]) / 2, cz))
        anel = lambda e, y: [np.array((cx + a * e * metade, y, cz + b * e * metade)) for a, b in forma]
        plano = lambda e: [(a * e * 0.5 + 0.5, b * e * 0.5 + 0.5) for a, b in forma]
        for (e0, y0), (e1, y1) in zip(niveis[:-1], niveis[1:]):
            q0, q1, t0, t1 = anel(e0, y0), anel(e1, y1), plano(e0), plano(e1)
            parede = e1 >= e0 - 0.02
            for i in range(len(forma)):
                j = (i + 1) % len(forma)
                largo = min(1.0, np.linalg.norm(q0[i] - q0[j]) / (2 * metade) * 1.1)
                uv = [(0, faixa[1]), (largo, faixa[1]), (largo, faixa[0]), (0, faixa[0])] if parede else [t0[i], t0[j], t1[j], t1[i]]
                self.pintada((q0[i], q0[j], q1[j], q1[i]), uv, LADO if parede else ficha, meio)
        self.pintada(anel(*niveis[-1]), plano(niveis[-1][0]), ficha, meio)
        if fundo:
            self.face(*anel(*niveis[0]), cor=PRETO, miolo=meio)

    def torno(self, perfil, cores, lados=20, centro=(0, 0), giro=0.0):
        """Gira um perfil [(raio, altura), ...] de baixo para cima em torno do eixo Y."""
        ang = giro + np.arange(lados + 1) * TAU / lados
        cx, cz = centro
        for k in range(len(perfil) - 1):
            (r0, y0), (r1, y1) = perfil[k], perfil[k + 1]
            cor = cores[k] if isinstance(cores, (list, tuple)) else cores
            for a, b in zip(ang[:-1], ang[1:]):
                self.face((cx + r0 * np.cos(a), y0, cz + r0 * np.sin(a)), (cx + r1 * np.cos(a), y1, cz + r1 * np.sin(a)),
                          (cx + r1 * np.cos(b), y1, cz + r1 * np.sin(b)), (cx + r0 * np.cos(b), y0, cz + r0 * np.sin(b)), cor=cor)

    def caixa(self, centro, tamanho, cor, giro=0.0, topo=None):
        c, (w, h, d) = np.asarray(centro, float), np.asarray(tamanho, float) / 2
        s, k = np.sin(giro), np.cos(giro)
        v = [c + np.array([x * w * k + z * d * s, y * h, -x * w * s + z * d * k]) for y in (-1, 1) for x, z in ((-1, -1), (1, -1), (1, 1), (-1, 1))]
        self.face(*v[:4], cor=cor, miolo=c)
        self.face(*v[4:], cor=cor if topo is None else topo, miolo=c)
        for i in range(4):
            j = (i + 1) % 4
            self.face(v[j], v[i], v[i + 4], v[j + 4], cor=cor, miolo=c)

    def barra(self, a, b, raio, cor, lados=6):
        a, b = np.asarray(a, float), np.asarray(b, float)
        eixo = (b - a) / np.linalg.norm(b - a)
        u = np.cross(eixo, (0, 1, 0) if abs(eixo[1]) < 0.9 else (1, 0, 0))
        u /= np.linalg.norm(u)
        w = np.cross(eixo, u)
        ang = np.arange(lados) * TAU / lados
        anel = [raio * (np.cos(t) * u + np.sin(t) * w) for t in ang]
        for i in range(lados):
            j = (i + 1) % lados
            self.face(a + anel[i], a + anel[j], b + anel[j], b + anel[i], cor=cor, miolo=(a + b) / 2)
        self.face(*[a + q for q in anel], cor=cor, miolo=b)
        self.face(*[b + q for q in anel], cor=cor, miolo=a)

    def salvar(self, nome, raios=48, alcance=0.2):
        p = np.array(self.tri)
        p -= (p.reshape(-1, 3).min(0) + p.reshape(-1, 3).max(0)) / 2
        p /= np.ptp(p.reshape(-1, 3), axis=0).max()
        n = np.cross(p[:, 1] - p[:, 0], p[:, 2] - p[:, 0])
        n /= np.linalg.norm(n, axis=1, keepdims=True)
        luz = oclusao(p, n, raios, alcance)
        meia = np.abs(p).max((0, 1))
        dados = bytearray(struct.pack(">iifff", 0x4F334431, len(p) * 3, *meia))
        for t in range(len(p)):
            c = self.cor[t]
            for k in range(3):
                u, v = c[k] if isinstance(c, tuple) else ((c + 0.5) / 8, 0.0625)
                u, v = int(u * 65535), int(v * 65535)
                q = np.rint(np.clip(p[t, k] / meia, -1, 1) * 32767).astype(int)
                dados += struct.pack(">hhhHHbbbb", *q, u, v, *np.rint(n[t] * 127).astype(int), int(round(luz[t, k] * 127)))
        (DESTINO / f"{nome}.o3d").write_bytes(dados)
        print(f"{nome}: {len(p)} triangulos, {len(dados) // 1024} KB, meia extensao {meia.round(3)}")


def oclusao(p, n, raios, alcance):
    """Fracao do ceu livre em cada canto, por raios contra todos os triangulos."""
    k = np.arange(raios) + 0.5
    z, fi = np.sqrt(1 - k / raios), k * np.pi * (1 + 5 ** 0.5)
    lobo = np.stack([np.cos(fi) * np.sqrt(1 - z * z), np.sin(fi) * np.sqrt(1 - z * z), z], 1)
    a, e1, e2 = p[:, 0], p[:, 1] - p[:, 0], p[:, 2] - p[:, 0]
    luz = np.ones((len(p), 3))
    for t in range(len(p)):
        x = np.cross(n[t], (0, 1, 0) if abs(n[t][1]) < 0.9 else (1, 0, 0))
        x /= np.linalg.norm(x)
        d = lobo @ np.stack([x, np.cross(n[t], x), n[t]])
        meio = p[t].mean(0)
        h = np.cross(d[:, None], e2[None])
        det = (e1[None] * h).sum(2)
        inv = 1 / np.where(np.abs(det) < 1e-12, 1e-12, det)
        for c in range(3):
            # um pouco para dentro da face, ou o canto enxerga atras da vizinha
            s = p[t, c] * 0.9 + meio * 0.1 + n[t] * 0.002 - a
            u = (s[None] * h).sum(2) * inv
            q = np.cross(s, e1)
            v = (d @ q.T) * inv
            dist = (e2 * q).sum(1)[None] * inv
            bate = (u >= 0) & (v >= 0) & (u + v <= 1) & (dist > 1e-4) & (dist < alcance)
            perto = np.where(bate, dist, np.inf).min(1)
            luz[t, c] = np.where(np.isinf(perto), 1.0, np.sqrt(np.minimum(perto, alcance) / alcance) * 0.6).mean()
    return luz


def polar(raio, ang, y):
    return raio * np.cos(ang), y, raio * np.sin(ang)


QUADRADO = [(-1, -1), (1, -1), (1, 1), (-1, 1)]


def chanfrado(c):
    return [(-1 + c, -1), (1 - c, -1), (1, -1 + c), (1, 1 - c), (1 - c, 1), (-1 + c, 1), (-1, 1 - c), (-1, -1 + c)]


def nave():
    """A capsula que o jogo lanca (launchpod), com a altura que o sprite visto de cima nao mostra."""
    m = Malha()
    # losango do sprite: as pontas viram os quatro propulsores com a garra ambar
    k = 0.20
    corpo = [(-k, -1), (k, -1), (1, -k), (1, k), (k, 1), (-k, 1), (-1, k), (-1, -k)]
    m.bloco(corpo, (0, 0), 0.50, [(0.62, 0.20), (0.86, 0.27), (0.86, 0.62), (0.70, 0.71), (0.50, 0.74)], POD)
    # cabine octogonal do centro do sprite, com a vigia acesa em volta
    octo = [(np.cos(a), np.sin(a)) for a in np.arange(8) * TAU / 8 + TAU / 16]
    m.bloco(octo, (0, 0), 0.50, [(0.44, 0.73), (0.44, 0.79)], POD, (0.0, 0.2))
    m.torno([(0.205, 0.79), (0.205, 0.83)], LUZ, 8, giro=TAU / 16)
    m.bloco(octo, (0, 0), 0.50, [(0.44, 0.83), (0.44, 0.86), (0.26, 0.95), (0.20, 0.955)], POD, (0.0, 0.1))
    m.barra((0.12, 0.90, 0.05), (0.12, 1.0, 0.05), 0.008, ESCURO, 5)
    for i in range(4):
        a = i * TAU / 4
        ex, ez = np.cos(a), np.sin(a)
        cx, cz = 0.44 * ex, 0.44 * ez
        # modulo do propulsor: garra ambar e laranja, saia escura, bocal e sapata
        m.caixa((cx, 0.43, cz), (0.17, 0.40, 0.20), CLARO, -a, topo=AMBAR)
        m.caixa((cx + 0.02 * ex, 0.60, cz + 0.02 * ez), (0.18, 0.09, 0.21), AMBAR, -a)
        m.caixa((cx + 0.02 * ex, 0.30, cz + 0.02 * ez), (0.18, 0.07, 0.21), LARANJA, -a)
        m.caixa((cx + 0.085 * ex, 0.45, cz + 0.085 * ez), (0.012, 0.14, 0.07), PRETO, -a)
        m.torno([(0.0, 0.215), (0.045, 0.215), (0.075, 0.12)], PRETO, 8, (cx, cz), TAU / 16 + a)
        m.torno([(0.082, 0.118), (0.055, 0.23)], ESCURO, 8, (cx, cz), TAU / 16 + a)
        # pernas curtas entre os propulsores
        b = a + TAU / 8
        pe = polar(0.40, b, 0.02)
        m.barra(polar(0.27, b, 0.30), pe, 0.022, CINZA, 4)
        m.barra(polar(0.20, b, 0.22), polar(0.34, b, 0.13), 0.014, ESCURO, 4)
        m.caixa(pe, (0.12, 0.04, 0.12), ESCURO, -b)
        # porta de carga em cada lado do losango
        x, y, z = polar(0.365, b, 0.44)
        m.caixa((x, y, z), (0.02, 0.20, 0.24), ESCURO, -b)
        for lado in (-0.058, 0.058):
            m.caixa((x + 0.008 * np.cos(b) - lado * np.sin(b), y, z + 0.008 * np.sin(b) + lado * np.cos(b)), (0.02, 0.17, 0.10), CINZA, -b)
        x, y, z = polar(0.372, b, 0.565)
        m.caixa((x, y, z), (0.02, 0.022, 0.20), LUZ, -b)
    # motor central
    m.torno([(0.0, 0.205), (0.07, 0.205), (0.125, 0.095)], PRETO, 8, giro=TAU / 16)
    m.torno([(0.135, 0.093), (0.08, 0.22)], ESCURO, 8, giro=TAU / 16)
    # as chamas do jogo saem nas diagonais: gira um oitavo de volta
    g = np.array([[1, 0, 1], [0, 2 ** 0.5, 0], [-1, 0, 1]]) / 2 ** 0.5
    m.tri = [tuple(g @ q for q in t) for t in m.tri]
    m.salvar("cargo")


def plataforma():
    """Plataforma de lancamento avancada: o sprite inteiro no topo."""
    m = Malha()
    m.bloco(chanfrado(0.30), (0, 0), 0.50, [(1.0, 0.0), (1.0, 0.050), (0.96, 0.062)], PLATAFORMA, (0.0, 0.16))
    m.salvar("pad")


def base():
    """Colonia em volta da plataforma, montada com blocos do jogo numa grade de 1 = 1 tile."""
    m = Malha()
    # nucleo 3x3, cofre 3x3, conteineres 2x2, bateria e painel 3x3
    m.bloco(chanfrado(0.06), (-4.5, -0.5), 1.5, [(1, 0), (1, 0.9), (0.84, 1.15), (0.52, 1.2)], NUCLEO)
    m.bloco(chanfrado(0.5), (-4.5, -0.5), 0.62, [(1, 1.15), (1, 1.5), (0.8, 1.6)], CONTEINER, (0, 0.2))
    m.bloco(chanfrado(0.06), (0.5, -1.5), 1.5, [(1, 0), (1, 0.75), (0.84, 0.95)], COFRE)
    for x, z in ((-1, 2), (1, 2), (3, 2)):
        m.bloco(chanfrado(0.06), (x, z), 0.97, [(1, 0), (1, 0.62), (0.80, 0.80)], CONTEINER, (0, 0.6))
    m.bloco(chanfrado(0.06), (4.5, -1.5), 1.5, [(1, 0), (1, 0.55), (0.90, 0.68)], BATERIA, (0, 0.5))
    for z in (-5, 5):
        for x in (-3.2, 0, 3.2):
            m.bloco(chanfrado(0.04), (x, z), 1.5, [(0.98, 0), (0.98, 0.22), (0.92, 0.28)], SOLAR, (0, 0.2))
    # esteiras ligando tudo
    for x0, z0, x1, z1 in ((-3, -0.5, -1, -0.5), (-2.5, 0.5, 5, 0.5), (2, -1.5, 3, -1.5), (-4.5, 1, -4.5, 3.5), (-4.5, -3.5, -4.5, -2)):
        ao_longo = x1 - x0 > 0
        n = int(round(max(x1 - x0, z1 - z0) / 0.5))
        meio = ((x0 + x1) / 2, 0.06, (z0 + z1) / 2)
        m.caixa(meio, (x1 - x0, 0.12, 0.96) if ao_longo else (0.96, 0.12, z1 - z0), ESCURO, topo=PAINEL)
        for i in range(n):
            t = (i + 0.5) / n
            m.caixa((x0 + (x1 - x0) * t, 0.13, z0 + (z1 - z0) * t), (0.16, 0.03, 0.5) if ao_longo else (0.5, 0.03, 0.16), AMBAR)
    m.salvar("depot")


def lado():
    """Parede dos blocos, desenhada no mesmo traco dos sprites (32 x 32 pixels)."""
    cor = [tuple(bytes.fromhex(c)) for c in PALETA]
    img = Image.new("RGB", (32, 32), cor[CINZA])
    img.paste(cor[CLARO], (0, 0, 32, 3))
    img.paste(cor[ESCURO], (0, 27, 32, 32))
    for x in range(0, 32, 16):
        img.paste(cor[ESCURO], (x, 3, x + 1, 27))
        img.paste(cor[CLARO], (x + 1, 3, x + 2, 27))
        img.paste(cor[ESCURO], (x + 5, 9, x + 12, 20))
        img.paste(cor[PAINEL], (x + 6, 10, x + 11, 19))
        img.paste(cor[AMBAR], (x + 5, 22, x + 12, 24))
        img.paste(cor[LARANJA], (x + 5, 24, x + 12, 25))
    return img


def fichas():
    img = Image.new("RGB", (1024, 1024), "#" + PALETA[CINZA])
    for i, cor in enumerate(PALETA):
        img.paste(tuple(bytes.fromhex(cor)), (i * 128, 0, i * 128 + 128, 128))
    for i, nome in enumerate(FICHAS):
        if nome == "lado":
            f = lado().convert("RGBA")
        else:
            f = Image.open(SPRITES / f"{nome}.png").convert("RGBA")
            if nome == "storage/core-shard":
                time = Image.open(SPRITES / f"{nome}-team.png").convert("RGBA")
                luz = np.asarray(time, float) * (1, 0xd3 / 255, 0x7f / 255, 1)
                f.alpha_composite(Image.fromarray(luz.astype(np.uint8), "RGBA"))
        fundo = Image.new("RGBA", f.size, "#" + PALETA[ESCURO])
        fundo.alpha_composite(f)
        img.paste(fundo.convert("RGB").resize((256, 256), Image.NEAREST), (i % 4 * 256, 128 + i // 4 * 256))
    img.save(DESTINO / "voyage.png", optimize=True)


def pisos():
    sorte = np.random.default_rng(7)
    for nome in PISOS:
        tipos = sorted((SPRITES / "environment").glob(f"{nome}[0-9].png")) or [SPRITES / "environment" / f"{nome}.png"]
        img = Image.new("RGB", (256, 256))
        for i in range(64):
            img.paste(Image.open(tipos[sorte.integers(len(tipos))]).convert("RGB").crop((0, 0, 32, 32)), (i % 8 * 32, i // 8 * 32))
        img.save(DESTINO / f"floor-{nome}.png", optimize=True)


if __name__ == "__main__":
    fichas()
    pisos()
    nave()
    plataforma()
    base()
