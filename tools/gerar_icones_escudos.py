"""Gera os sprites proprios dos oito escudos (force-projector-<kind>).

Cada sprite parte do desenho do projetor de forca (force-projector.png), troca a
paleta quente pela cor do escudo e recebe, no centro, um brasao com o simbolo
que o campo desenha em jogo (domo, chevrons, anel segmentado, hexagonos...).
A saida vai para core/assets-raw/sprites/blocks/defense/; o gradle tools:pack
gera a partir dela os icones block-<nome>-full / block-<nome>-ui do atlas.

Uso:  python tools/gerar_icones_escudos.py [pasta_de_previa]
"""
import colorsys
import math
import sys
from pathlib import Path

from PIL import Image, ImageDraw
from escudos_emblemas import DRAW, regular

ROOT = Path(__file__).resolve().parents[1]
# icone cheio do projetor de forca (corpo + emissores da frente), usado como molde
BASE = ROOT / "tools/icones/force-projector-base.png"
OUT = ROOT / "core/assets-raw/sprites/blocks/defense"

SIZE = 96
SS = 4  # supersampling do brasao

LIGHT = (176, 185, 192)
MID = (152, 154, 164)
DARK = (110, 112, 128)

# nome, cor principal, cor de destaque (mesmos valores de HadesShield.java)
SHIELDS = {
    "alpha":       ((255, 183, 64), (255, 248, 220)),
    "impulse":     ((255, 100, 36),  (255, 208, 138)),
    "regenerating": ((77, 255, 134), (200, 255, 216)),
    "omega":       ((79, 134, 255),  (184, 208, 255)),
    "blast":       ((255, 82, 82),   (255, 192, 176)),
    "mirror":      ((60, 228, 255), (255, 255, 255)),
    "ally":        ((192, 123, 255), (236, 214, 255)),
    "motion":      ((255, 226, 58),  (255, 247, 176)),
}


def clamp(v, lo=0.0, hi=1.0):
    return max(lo, min(hi, v))


def mix(a, b, t):
    return tuple(round(a[i] + (b[i] - a[i]) * t) for i in range(3))


def deepen(rgb, min_sat=0.78, max_val=0.98):
    """Mantem o matiz, mas garante saturacao para o traco aparecer no icone claro."""
    r, g, b = (c / 255.0 for c in rgb)
    h, s, v = colorsys.rgb_to_hsv(r, g, b)
    s = max(s, min_sat)
    v = min(max(v, 0.82), max_val)
    r, g, b = colorsys.hsv_to_rgb(h, s, v)
    return tuple(round(c * 255) for c in (r, g, b))


def recolor(base, main, accent):
    """Troca a paleta neutra+quente do projetor pela paleta do escudo."""
    ink = deepen(main)
    hi = mix(ink, (255, 255, 255), 0.42)

    dark_c = mix(DARK, ink, 0.22)
    mid_c = mix(MID, ink, 0.08)
    light_c = mix(LIGHT, hi, 0.05)

    out = Image.new("RGBA", base.size)
    src = base.convert("RGBA").load()
    dst = out.load()
    for y in range(base.height):
        for x in range(base.width):
            r, g, b, _ = src[x, y]
            warm = clamp(((r - b) + 16.0) / 122.0)
            lum = 0.299 * r + 0.587 * g + 0.114 * b

            t = clamp((lum - 113.0) / (183.0 - 113.0))
            if t < 0.59:
                cool = mix(dark_c, mid_c, t / 0.59)
            else:
                cool = mix(mid_c, light_c, (t - 0.59) / 0.41)

            tw = clamp((lum - 150.7) / (213.9 - 150.7))
            warmc = mix(ink, hi, tw)

            dst[x, y] = mix(cool, warmc, warm) + (255,)
    return out, ink


class Pen:
    """Caneta em coordenadas de 96 px desenhando no canvas ampliado."""

    def __init__(self, draw, cx, cy, s):
        self.d, self.cx, self.cy, self.s = draw, cx, cy, s

    def p(self, x, y):
        return (self.cx + x * self.s, self.cy + y * self.s)

    def line(self, pts, width, color, closed=False, round_caps=True):
        pts = [self.p(*q) for q in pts]
        if closed:
            pts = pts + [pts[0]]
        w = max(1, round(width * self.s))
        self.d.line(pts, fill=color + (255,), width=w, joint="curve")
        if round_caps:
            r = w / 2.0
            for q in (pts[0], pts[-1]):
                self.d.ellipse((q[0] - r, q[1] - r, q[0] + r, q[1] + r), fill=color + (255,))

    def circle(self, x, y, r, width=None, color=None, fill=None):
        q = self.p(x, y)
        rr = r * self.s
        if fill is not None:
            self.d.ellipse((q[0] - rr, q[1] - rr, q[0] + rr, q[1] + rr), fill=fill + (255,))
        if width is not None and color is not None:
            w = max(1, round(width * self.s))
            self.d.ellipse((q[0] - rr, q[1] - rr, q[0] + rr, q[1] + rr), outline=color + (255,), width=w)

    def poly(self, pts, width, color, fill=None, closed=True):
        pts2 = [self.p(*q) for q in pts]
        if fill is not None:
            self.d.polygon(pts2, fill=fill + (255,))
        if width and color is not None:
            self.line(pts, width, color, closed=closed, round_caps=True)

    def arc(self, x, y, r, a0, a1, width, color):
        box = (self.cx + (x - r) * self.s, self.cy + (y - r) * self.s,
               self.cx + (x + r) * self.s, self.cy + (y + r) * self.s)
        w = max(1, round(width * self.s))
        self.d.arc(box, a0, a1, fill=color + (255,), width=w)
        # pontas arredondadas
        rad = w / 2.0
        for a in (a0, a1):
            px = self.cx + (x + (r - width / 2) * math.cos(math.radians(a))) * self.s
            py = self.cy + (y + (r - width / 2) * math.sin(math.radians(a))) * self.s
            self.d.ellipse((px - rad, py - rad, px + rad, py + rad), fill=color + (255,))


def make_icon(base, kind, main, accent):
    # As quatro travas ficam visíveis mesmo na miniatura do módulo equipado.
    recolored, ink = recolor(base, main, accent)
    big = recolored.resize((SIZE * SS, SIZE * SS), Image.NEAREST)
    pen = Pen(ImageDraw.Draw(big), SIZE * SS // 2 - 0.5, SIZE * SS // 2 - 0.5, SS)
    steel = (50, 56, 76)
    dark = mix((9, 15, 33), ink, 0.12)
    pen.poly(regular(8, 34, 22.5), 2, steel, fill=(90, 99, 123))
    pen.poly(regular(8, 31.5, 22.5), 1, (174, 188, 202), fill=steel)
    for a in range(0, 360, 90):
        pen.arc(0, 0, 29, a-16, a+16, 4, ink)
        pen.arc(0, 0, 28, a-11, a+11, 1.5, accent)
        pen.arc(0, 0, 30, a+33, a+57, 2, (146, 157, 180))
    pen.circle(0, 0, 24, width=2, color=main, fill=dark)
    pen.circle(0, 0, 21, width=1, color=mix(dark, ink, 0.55))
    pen.s *= 1.36
    DRAW[kind](pen, ink, accent, dark)
    return big.resize((SIZE, SIZE), Image.LANCZOS)


def main():
    base = Image.open(BASE).convert("RGBA")
    preview_dir = Path(sys.argv[1]) if len(sys.argv) > 1 else None
    icons = {}
    for kind, (main, accent) in SHIELDS.items():
        icon = make_icon(base, kind, main, accent)
        icons[kind] = icon
        icon.save(OUT / ("force-projector-" + kind + ".png"))
        print("gerado", kind)
    if preview_dir:
        preview_dir.mkdir(parents=True, exist_ok=True)
        cells = [base] + [icons[k] for k in SHIELDS]
        sheet = Image.new("RGBA", (4 * 288, 3 * 288), (18, 22, 40, 255))
        for i, icon in enumerate(cells):
            big = icon.resize((288, 288), Image.LANCZOS)
            sheet.paste(big, ((i % 4) * 288, (i // 4) * 288), big)
        sheet.save(preview_dir / "escudos_icones.png")


if __name__ == "__main__":
    main()
