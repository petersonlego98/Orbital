"""Monta as pranchas (folhas de contato) dos modelos melhorados em modelos_tripo/melhorados/.

Uso (na raiz do projeto, com o Python que tem PIL):
    py -3.11 tools/pranchas_melhorados.py

Gera:
    prancha-antes-vista.png    as 28 unidades cruas do Tripo (vistas em out/.../tripo_novos/antes_norm)
    prancha-depois-vista.png   as 28 unidades melhoradas, vista 3/4
    prancha-depois-topo.png    as 28 unidades melhoradas, vista de cima
    prancha-comparativo.png    pares antes | depois (render com luz)
    prancha-cores.png          pares antes | depois em cor pura (emissao, sem luz), se as imagens
                               de out/unidades_terrestres/tripo_novos/unlit/ existirem
"""
import csv
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

RAIZ = Path(__file__).resolve().parent.parent
ANTES = RAIZ / "out/unidades_terrestres/tripo_novos/antes_norm"
UNLIT = RAIZ / "out/unidades_terrestres/tripo_novos/unlit"
MELH = RAIZ / "modelos_tripo/melhorados"
FUNDO = (77, 82, 91)
TEXTO = (225, 228, 232)
ROT = 22
FONTE = ImageFont.truetype("C:/Windows/Fonts/segoeui.ttf", 16)


def unidades():
    with open(MELH / "indice.csv", encoding="utf-8") as f:
        return [l["unidade"] for l in csv.DictReader(f)]


def folha(itens, cols, tile, destino):
    """itens: lista de (caminho, texto do rotulo)."""
    linhas = (len(itens) + cols - 1) // cols
    im = Image.new("RGB", (cols * tile, linhas * (tile + ROT)), FUNDO)
    d = ImageDraw.Draw(im)
    for i, (cam, texto) in enumerate(itens):
        x = (i % cols) * tile
        y = (i // cols) * (tile + ROT)
        if cam.exists():
            im.paste(Image.open(cam).convert("RGB").resize((tile, tile), Image.LANCZOS), (x, y))
        else:
            d.text((x + 8, y + tile // 2), "faltando", fill=(255, 90, 90), font=FONTE)
        d.text((x + 6, y + tile + 1), texto, fill=TEXTO, font=FONTE)
    im.save(destino, optimize=True)
    print("PRANCHA", destino.name, im.size, len(itens))


def pares(lista, tile, destino):
    """lista: [(caminho antes, caminho depois, nome)] -> 2 pares por linha (antes | depois | antes | depois)."""
    itens = []
    for antes, depois, nome in lista:
        itens.append((antes, f"{nome} - antes"))
        itens.append((depois, f"{nome} - depois"))
    cols = 4
    linhas = (len(itens) + cols - 1) // cols
    im = Image.new("RGB", (cols * tile, linhas * (tile + ROT)), FUNDO)
    d = ImageDraw.Draw(im)
    for i, (cam, texto) in enumerate(itens):
        x = (i % cols) * tile
        y = (i // cols) * (tile + ROT)
        im.paste(Image.open(cam).convert("RGB").resize((tile, tile), Image.LANCZOS), (x, y))
        d.text((x + 6, y + tile + 1), texto, fill=TEXTO, font=FONTE)
        if i % 2 == 1:
            d.line([(x + tile, y), (x + tile, y + tile)], fill=(40, 42, 48), width=2)
    im.save(destino, optimize=True)
    print("PRANCHA", destino.name, im.size)


def main():
    nomes = unidades()
    assert len(nomes) == 28, len(nomes)
    folha([(ANTES / f"{n}-vista.png", n) for n in nomes], 7, 256, MELH / "prancha-antes-vista.png")
    folha([(MELH / n / f"{n}-vista.png", n) for n in nomes], 7, 256, MELH / "prancha-depois-vista.png")
    folha([(MELH / n / f"{n}-topo.png", n) for n in nomes], 7, 224, MELH / "prancha-depois-topo.png")
    pares([(ANTES / f"{n}-vista.png", MELH / n / f"{n}-vista.png", n) for n in nomes],
          224, MELH / "prancha-comparativo.png")
    if all((UNLIT / "antes" / f"{n}.png").exists() and (UNLIT / "depois" / f"{n}.png").exists() for n in nomes):
        pares([(UNLIT / "antes" / f"{n}.png", UNLIT / "depois" / f"{n}.png", n) for n in nomes],
              224, MELH / "prancha-cores.png")
    else:
        print("sem as imagens de cor pura (out/.../tripo_novos/unlit) — prancha-cores.png nao gerada")


if __name__ == "__main__":
    main()
