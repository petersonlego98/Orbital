"""Conferencia dos modelos 3D das unidades terrestres.

Uso (na raiz do projeto, Python com numpy e Pillow):
    py -3.11 tools/conferir_unidades_3d.py [nomes...]

Le core/assets/models/unit-*.o3d e o PNG original de sprites_separados/, rasteriza
a vista de topo (ortografica, 1 pixel por pixel do sprite, z-buffer por altura) e
compara com o sprite. Sem Blender. Grava out/unidades_terrestres/conferencia.csv
e, se pedido, pranchas de conferencia.
"""

import csv
import struct
import sys
from pathlib import Path

import numpy as np
from PIL import Image

from unidades_terrestres_dados import RAIZ, SEP, UNITS, assets

MODELS = RAIZ / "core/assets/models"
OUT = RAIZ / "out/unidades_terrestres"


def ler_o3d(nome):
    b = (MODELS / f"{nome}.o3d").read_bytes()
    magic, count, ex, ey, ez = struct.unpack(">4sI3f", b[:20])
    if magic != b"O3D1":
        raise ValueError(f"{nome}: cabecalho invalido")
    dt = np.dtype([("p", ">i2", 3), ("uv", ">u2", 2), ("n", "i1", 3), ("ao", "i1")])
    a = np.frombuffer(b[20:], dtype=dt)
    if len(a) != count:
        raise ValueError(f"{nome}: esperava {count} vertices, achei {len(a)}")
    pos = a["p"].astype(np.float32) / 32767.0 * np.array([ex, ey, ez], dtype=np.float32)
    uv = a["uv"].astype(np.float32) / 65535.0
    return pos, uv, (ex, ey, ez)


def textura(nome):
    p = MODELS / f"{nome}.png"
    if not p.exists():
        return None
    return np.asarray(Image.open(p).convert("RGB"), dtype=np.float32)


def raster_topo(pos, uv, tex, W, H, maxdim, tol=0.5):
    """Vista de topo no canvas do sprite (W x H). Retorna cor RGB e mascara de cobertura."""
    cor = np.zeros((H, W, 3), dtype=np.float32)
    prof = np.full((H, W), -1e9, dtype=np.float32)
    tri = pos.reshape(-1, 3, 3)
    tuv = uv.reshape(-1, 3, 2)
    th, tw = tex.shape[:2]
    # coordenadas do canvas -> modelo
    xs = (np.arange(W, dtype=np.float32) + 0.5 - W / 2) / maxdim
    zs = (np.arange(H, dtype=np.float32) + 0.5 - H / 2) / maxdim
    for t in range(len(tri)):
        p = tri[t]
        x0, x1 = p[:, 0].min(), p[:, 0].max()
        z0, z1 = p[:, 2].min(), p[:, 2].max()
        c0 = max(0, int(np.searchsorted(xs, x0) - 1))
        c1 = min(W, int(np.searchsorted(xs, x1) + 1))
        r0 = max(0, int(np.searchsorted(zs, z0) - 1))
        r1 = min(H, int(np.searchsorted(zs, z1) + 1))
        if c0 >= c1 or r0 >= r1:
            continue
        ax, az = p[0, 0], p[0, 2]
        bx, bz = p[1, 0], p[1, 2]
        cx, cz = p[2, 0], p[2, 2]
        den = (bz - cz) * (ax - cx) + (cx - bx) * (az - cz)
        if abs(den) < 1e-12:
            continue
        gx, gz = np.meshgrid(xs[c0:c1], zs[r0:r1])
        w0 = ((bz - cz) * (gx - cx) + (cx - bx) * (gz - cz)) / den
        w1 = ((cz - az) * (gx - cx) + (ax - cx) * (gz - cz)) / den
        w2 = 1.0 - w0 - w1
        dentro = (w0 >= -1e-5) & (w1 >= -1e-5) & (w2 >= -1e-5)
        if not dentro.any():
            continue
        y = w0 * p[0, 1] + w1 * p[1, 1] + w2 * p[2, 1]
        rr, cc = np.nonzero(dentro)
        rr += r0
        cc += c0
        yy = y[rr - r0, cc - c0]
        melhor = yy > prof[rr, cc]
        if not melhor.any():
            continue
        rr, cc, yy = rr[melhor], cc[melhor], yy[melhor]
        u = w0[rr - r0, cc - c0] * tuv[t][0, 0] + w1[rr - r0, cc - c0] * tuv[t][1, 0] + w2[rr - r0, cc - c0] * tuv[t][2, 0]
        v = w0[rr - r0, cc - c0] * tuv[t][0, 1] + w1[rr - r0, cc - c0] * tuv[t][1, 1] + w2[rr - r0, cc - c0] * tuv[t][2, 1]
        # O converter grava v com origem no topo do PNG (o mesmo sentido da linha 0 da imagem).
        ti = np.clip((u * (tw - 1)).round().astype(int), 0, tw - 1)
        tj = np.clip((v * (th - 1)).round().astype(int), 0, th - 1)
        cor[rr, cc] = tex[tj, ti]
        prof[rr, cc] = yy
    return cor, prof > -1e8


def conferir(nome, sprite=None):
    """Compara unit-<sprite>.o3d com sprites_separados/<sprite>.png."""
    sprite = sprite or nome
    alvo = Image.open(SEP / f"{sprite}.png").convert("RGBA")
    ref = np.asarray(alvo, dtype=np.float32)
    H, W = ref.shape[:2]
    pos, uv, ext = ler_o3d(nome)
    tex = textura(nome)
    if tex is None:
        raise FileNotFoundError(f"{nome}.png ausente")
    cor, mask = raster_topo(pos, uv, tex, W, H, max(W, H))
    cheio = ref[..., 3] > 0        # mesma mascara do Camada em sprites_para_3d.py
    opaco = ref[..., 3] > 127      # pixels chapados do sprite
    inter_mask = mask & cheio
    inter = int(inter_mask.sum())
    uni = int((mask | cheio).sum())
    iou = inter / uni if uni else 0.0
    if inter:
        dif = np.abs(cor[inter_mask] - ref[..., :3][inter_mask]).max(1)
        cor_ok = float((dif <= 8).mean())
        cor_med = float(dif.mean())
    else:
        cor_ok, cor_med = 0.0, 255.0
    op_mask = opaco & mask
    if opaco.any() and op_mask.any():
        dop = np.abs(cor[op_mask] - ref[..., :3][op_mask]).max(1)
        op_ok = float((dop <= 8).sum() / opaco.sum())
    else:
        op_ok = 0.0
    fora = int((mask & ~cheio).sum())
    falta = int((~mask & cheio).sum())
    return dict(nome=nome, tris=len(pos) // 3, W=W, H=H, iou=round(float(iou), 4),
                cor_ok=round(float(cor_ok), 4), op_ok=round(float(op_ok), 4), cor_med=round(cor_med, 2),
                fora=fora, falta=falta)


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    nomes = sys.argv[1:]
    if not nomes:
        vistos = []
        for u in UNITS:
            for s in assets(u):
                if s not in vistos:
                    vistos.append(s)
        nomes = [f"unit-{s}" for s in vistos]
    linhas = []
    print(f"{'modelo':28s} {'tris':>6s} {'IoU':>6s} {'cor':>6s} {'op':>6s} {'med':>5s} {'fora':>5s} {'falta':>5s}")
    for n in nomes:
        sprite = n[5:] if n.startswith("unit-") else n
        try:
            r = conferir(n, sprite)
        except FileNotFoundError as e:
            print(f"{n:28s} AUSENTE ({e})")
            continue
        linhas.append(r)
        print(f"{r['nome']:28s} {r['tris']:6d} {r['iou']:.4f} {r['cor_ok']:.4f} {r['op_ok']:.4f} {r['cor_med']:5.1f} {r['fora']:5d} {r['falta']:5d}")
    if linhas:
        with open(OUT / "conferencia.csv", "w", newline="", encoding="utf-8") as arq:
            w = csv.DictWriter(arq, fieldnames=list(linhas[0].keys()))
            w.writeheader()
            w.writerows(linhas)
        tot = sum(r["tris"] for r in linhas)
        print(f"\n{len(linhas)} modelos, {tot} triangulos, IoU medio {sum(r['iou'] for r in linhas) / len(linhas):.4f}")


if __name__ == "__main__":
    main()
