"""Conferencia da composicao: unidade 2D (regras do UnitType.draw/Weapon.draw) x unidade 3D montada.

Uso: py -3.11 tools/conferir_composicao_unidades.py [nomes...]

Le core/assets/models/units3d.json, os PNGs de sprites_separados/ e os .o3d unit-*.
Desenha a pose de repouso no canvas do sprite (4 px = 1 unidade de mundo) e rasteriza a
mesma pose com os modelos 3D (z-buffer por altura), comparando as duas vistas de topo.
Grava out/unidades_terrestres/composicao.csv e pranchas em out/unidades_terrestres/composicao/.
"""

import csv
import json
import math
import struct
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw

from unidades_terrestres_dados import RAIZ, SEP

MODELS = RAIZ / "core/assets/models"
OUT = RAIZ / "out/unidades_terrestres"
CATALOGO = json.loads((MODELS / "units3d.json").read_text(encoding="utf-8"))
ESCALA = CATALOGO["scale"]


def ler_o3d(nome):
    b = (MODELS / f"{nome}.o3d").read_bytes()
    magic, count, ex, ey, ez = struct.unpack(">4sI3f", b[:20])
    dt = np.dtype([("p", ">i2", 3), ("uv", ">u2", 2), ("n", "i1", 3), ("ao", "i1")])
    a = np.frombuffer(b[20:], dtype=dt)
    pos = a["p"].astype(np.float32) / 32767.0 * np.array([ex, ey, ez], dtype=np.float32)
    uv = a["uv"].astype(np.float32) / 65535.0
    return pos, uv, (ex, ey, ez)


_cache_o3d = {}
_cache_tex = {}


def o3d(nome):
    if nome not in _cache_o3d:
        _cache_o3d[nome] = ler_o3d(nome)
    return _cache_o3d[nome]


def textura(nome):
    if nome not in _cache_tex:
        _cache_tex[nome] = np.asarray(Image.open(MODELS / f"{nome}.png").convert("RGB"), dtype=np.float32)
    return _cache_tex[nome]


def altura_px(peca):
    """Altura da extrusao em px de sprite (igual a GroundUnitRenderer.height)."""
    _, _, ext = o3d(peca["model"])
    return 2.0 * ext[1] * max(peca["w"], peca["h"])


def sprite(nome):
    return Image.open(SEP / f"{nome}.png").convert("RGBA")


# ---------------------------------------------------------------------------------------------
# Pose 2D (lista de operacoes) e pose 3D (lista de pecas), na mesma ordem de UnitType.draw
# ---------------------------------------------------------------------------------------------

def ops_armas(u, y_armas):
    """Armas: (sprite, dx, dy_canvas, rot, flip) em px de sprite, e peca 3D correspondente."""
    ops2, ops3 = [], []
    for w in u["weapons"]:
        def add(dx, dy, rot, flip, wx, wz, yaw):
            im = sprite(w["sprite"])
            ops2.append(dict(img=im, dx=dx, dy=-dy, rot=rot, flip=flip))
            ops3.append(dict(model=w["model"], x=wx, z=wz, y=y_armas, rot=yaw, flip=flip, kind="part", w=w["w"], h=w["h"]))
        # original: x lateral, y frontal (canvas: dy = -y)
        add(w["x"], w["y"], w["baseRotation"], False, w["x"], -w["y"], w["baseRotation"])
        if w["mirror"]:
            add(-w["x"], w["y"], -w["baseRotation"], True, -w["x"], -w["y"], -w["baseRotation"])
    return ops2, ops3


def pose_unidade(u):
    kind = u["kind"]
    ops2, ops3 = [], []

    def parte(peca, dx=0.0, dy=0.0, rot=0.0, flip=False, y=0.0, kind3="part"):
        if peca is None:
            return
        ops2.append(dict(img=sprite(peca["sprite"]), dx=dx, dy=dy, rot=rot, flip=flip))
        ops3.append(dict(model=peca["model"], x=dx, z=dy, y=y, rot=rot, flip=flip, kind=kind3, w=peca["w"], h=peca["h"]))

    if kind == "mech":
        y = 0.0
        parte(u["leg"], 0, 0, 0, False, y)
        parte(u["leg"], 0, 0, 0, True, y + 0.02 * altura_px(u["leg"]))
        y += altura_px(u["leg"])
        parte(u["base"], 0, 0, 0, False, y); y += altura_px(u["base"])
        parte(u["body"], 0, 0, 0, False, y); y += altura_px(u["body"])
        a2, a3 = ops_armas(u, y); ops2 += a2; ops3 += a3
    elif kind == "tank":
        y = 0.0
        parte(u["treads"], 0, 0, 0, False, y); y += altura_px(u["treads"])
        parte(u["body"], 0, 0, 0, False, y); y += altura_px(u["body"])
        a2, a3 = ops_armas(u, y); ops2 += a2; ops3 += a3
    elif kind == "hover":
        y = 0.0
        parte(u["body"], 0, 0, 0, False, y); y += altura_px(u["body"])
        a2, a3 = ops_armas(u, y); ops2 += a2; ops3 += a3
    elif kind == "crawl":
        n = len(u["segments"])
        spacing = u["segmentSpacing"] * ESCALA
        for i, s in enumerate(u["segments"]):
            dy = (i - (n - 1) / 2.0) * spacing
            parte(s, 0, dy, 0, False, 0.0)
    elif kind == "legs":
        pose = pose_pernas(u)
        h_foot = altura_px(u["foot"]) if u["foot"] else 0.0
        h_leg = altura_px(u["leg"]) if u["leg"] else 0.0
        h_lb = altura_px(u["legBase"]) if u["legBase"] else 0.0
        h_j = altura_px(u["joint"]) if u["joint"] else 0.0
        h_jb = altura_px(u["jointBase"]) if u["jointBase"] else 0.0
        y_foot = 0.0
        y_leg = h_foot * 0.5
        y_lb = y_leg + h_leg * 0.25
        y_j = y_lb + h_lb * 0.25
        y_jb = y_j + h_j * 0.25
        y_base = y_jb + h_jb * 0.25
        y_body = y_base + (altura_px(u["base"]) if u["base"] else 0.0)
        y_arm = y_body + (altura_px(u["body"]) if u["body"] else 0.0)
        for i in range(u["legCount"]):
            if u["foot"]:
                parte(u["foot"], pose["fx"][i], pose["fy"][i], pose["fa"][i], False, y_foot)
        for i in range(u["legCount"]):
            if u["leg"]:
                ops2.append(dict(line=u["leg"]["sprite"], x1=pose["ax"][i], y1=pose["ay"][i],
                                 x2=pose["jx"][i], y2=pose["jy"][i]))
                ops3.append(dict(model=u["leg"]["model"], bone=True, x1=pose["ax"][i], z1=pose["ay"][i],
                                 x2=pose["jx"][i], z2=pose["jy"][i], y=y_leg, w=u["leg"]["w"], h=u["leg"]["h"],
                                 size=max(u["leg"]["w"], u["leg"]["h"])))
        for i in range(u["legCount"]):
            if u["legBase"]:
                ops2.append(dict(line=u["legBase"]["sprite"], x1=pose["sx"][i], y1=pose["sy"][i],
                                 x2=pose["fx"][i], y2=pose["fy"][i]))
                ops3.append(dict(model=u["legBase"]["model"], bone=True, x1=pose["sx"][i], z1=pose["sy"][i],
                                 x2=pose["fx"][i], z2=pose["fy"][i], y=y_lb, w=u["legBase"]["w"], h=u["legBase"]["h"],
                                 size=max(u["legBase"]["w"], u["legBase"]["h"])))
        for i in range(u["legCount"]):
            if u["joint"]:
                parte(u["joint"], pose["jx"][i], pose["jy"][i], 0, False, y_j)
        for i in range(u["legCount"]):
            if u["jointBase"]:
                parte(u["jointBase"], pose["ax"][i], pose["ay"][i], 0, False, y_jb)
        if u["base"]:
            parte(u["base"], 0, 0, 0, False, y_base)
        if u["body"]:
            parte(u["body"], 0, 0, 0, False, y_body)
        a2, a3 = ops_armas(u, y_arm); ops2 += a2; ops3 += a3
    return ops2, ops3


def pose_pernas(u):
    """Porte de LegsComp.resetLegs/legOffset/legAngle (baseRotation = 0), em px de canvas."""
    n = u["legCount"]
    length, base_off, ext = u["legLength"], u["legBaseOffset"], u["legExtension"]
    straight, base_straight, straight_len = u["legStraightness"], u["baseLegStraightness"], u.get("legStraightLength", 1.0)
    out = {k: [0.0] * n for k in ("ax", "ay", "jx", "jy", "fx", "fy", "sx", "sy", "fa")}
    for i in range(n):
        d = 360.0 / n * i + (360.0 / n) / 2.0
        ox, oy = math.cos(math.radians(d)) * base_off, math.sin(math.radians(d)) * base_off
        if straight > 0:
            a = d
            sx, sy = math.cos(math.radians(a)) * base_off, math.sin(math.radians(a)) * base_off
            sy = (1.0 if sy >= 0 else -1.0) * base_off * straight_len
            ox = ox + (sx - ox) * base_straight
            oy = oy + (sy - oy) * base_straight
        dst = d
        if straight > 0:
            target = -90.0 if i >= n // 2 else 90.0
            # Mathf.slerp: interpolacao pelo arco mais curto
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


# ---------------------------------------------------------------------------------------------
# Desenho 2D
# ---------------------------------------------------------------------------------------------

def bounds2(ops2):
    xs, ys = [], []
    for op in ops2:
        if "line" in op:
            xs += [op["x1"], op["x2"]]; ys += [op["y1"], op["y2"]]
        else:
            w, h = op["img"].size
            r = math.hypot(w, h) / 2
            xs += [op["dx"] - r, op["dx"] + r]; ys += [op["dy"] - r, op["dy"] + r]
    m = 6
    return int(math.floor(min(xs) - m)), int(math.floor(min(ys) - m)), int(math.ceil(max(xs) + m)), int(math.ceil(max(ys) + m))


def desenhar2(ops2, bounds):
    """Desenha a pose 2D por mapeamento inverso continuo (centro do pixel -> texel do sprite).

    E o mesmo contrato do desenho do jogo (quad com coordenadas fracionarias, sem
    arredondar a posicao da peca): pecas de dimensao impar ficam com o centro em
    meio pixel, e o raster 3D usa exatamente a mesma convencao.
    """
    x0, y0, x1, y1 = bounds
    W, H = x1 - x0, y1 - y0
    out = np.zeros((H, W, 4), dtype=np.float32)
    px = np.arange(W, dtype=np.float32) + x0 + 0.5
    py = np.arange(H, dtype=np.float32) + y0 + 0.5
    gx, gy = np.meshgrid(px, py)
    for op in ops2:
        if "line" in op:
            arr = np.asarray(sprite(op["line"]), dtype=np.float32)
            sh, sw = arr.shape[:2]
            dx, dy = op["x2"] - op["x1"], op["y2"] - op["y1"]
            L = math.hypot(dx, dy)
            if L < 1e-3:
                continue
            ux, uz = dx / L, dy / L
            rx, rz = gx - op["x1"], gy - op["y1"]
            t = rx * ux + rz * uz
            s = -rx * uz + rz * ux
            dentro = (t >= 0) & (t <= L) & (np.abs(s) <= sh / 2.0)
            i = np.clip(np.floor(t / L * sw).astype(int), 0, sw - 1)
            j = np.clip(np.floor((s / sh + 0.5) * sh).astype(int), 0, sh - 1)
            pintar = dentro & (arr[j, i, 3] > 0)
            out[pintar] = arr[j, i][pintar]
        else:
            arr = np.asarray(op["img"], dtype=np.float32)
            sh, sw = arr.shape[:2]
            rx, rz = gx - op["dx"], gy - op["dy"]
            rot = math.radians(op["rot"])
            c, sn = math.cos(rot), math.sin(rot)
            lx = rx * c - rz * sn
            lz = rx * sn + rz * c
            if op["flip"]:
                lx = -lx
            i = np.floor(lx + sw / 2.0).astype(int)
            j = np.floor(lz + sh / 2.0).astype(int)
            dentro = (i >= 0) & (i < sw) & (j >= 0) & (j < sh)
            ii = np.clip(i, 0, sw - 1)
            jj = np.clip(j, 0, sh - 1)
            pintar = dentro & (arr[jj, ii, 3] > 0)
            out[pintar] = arr[jj, ii][pintar]
    return out


# ---------------------------------------------------------------------------------------------
# Rasterizacao 3D (vista de topo, z-buffer global)
# ---------------------------------------------------------------------------------------------

def raster3(ops3, bounds):
    x0, y0, x1, y1 = bounds
    W, H = x1 - x0, y1 - y0
    cor = np.zeros((H, W, 3), dtype=np.float32)
    prof = np.full((H, W), -1e9, dtype=np.float32)
    px = np.arange(W, dtype=np.float32) + x0 + 0.5
    py = np.arange(H, dtype=np.float32) + y0 + 0.5
    for op in ops3:
        pos, uv, _ = o3d(op["model"])
        tex = textura(op["model"])
        th, tw = tex.shape[:2]
        tri = pos.reshape(-1, 3, 3)
        tuv = uv.reshape(-1, 3, 2)
        if op.get("bone"):
            dx, dz = op["x2"] - op["x1"], op["z2"] - op["z1"]
            L = math.hypot(dx, dz)
            if L < 1e-3:
                continue
            yaw = math.atan2(-dz, dx)
            s = op["size"]
            sx, sz = L * s / op["w"], s
            tx, tz = (op["x1"] + op["x2"]) / 2, (op["z1"] + op["z2"]) / 2
            c, sn = math.cos(yaw), math.sin(yaw)
            a, b, cc, d = sx * c, sz * sn, -sx * sn, sz * c
            yoff = op["y"]
        else:
            s = max(op["w"], op["h"])
            c, sn = math.cos(math.radians(op["rot"])), math.sin(math.radians(op["rot"]))
            sxx = s * (-1.0 if op["flip"] else 1.0)
            a, b, cc, d = sxx * c, s * sn, -sxx * sn, s * c
            tx, tz = op["x"], op["z"]
            yoff = op["y"]
        # projeta (X,Z) -> canvas
        cx = a * tri[..., 0] + b * tri[..., 2] + tx
        cy = cc * tri[..., 0] + d * tri[..., 2] + tz
        for t in range(len(tri)):
            X0, X1 = cx[t].min(), cx[t].max()
            Y0, Y1 = cy[t].min(), cy[t].max()
            c0 = max(0, int(np.searchsorted(px, X0) - 1)); c1 = min(W, int(np.searchsorted(px, X1) + 1))
            r0 = max(0, int(np.searchsorted(py, Y0) - 1)); r1 = min(H, int(np.searchsorted(py, Y1) + 1))
            if c0 >= c1 or r0 >= r1:
                continue
            ax, ay = cx[t, 0], cy[t, 0]
            bx, by = cx[t, 1], cy[t, 1]
            ex, ey = cx[t, 2], cy[t, 2]
            den = (by - ey) * (ax - ex) + (ex - bx) * (ay - ey)
            if abs(den) < 1e-12:
                continue
            gx, gy = np.meshgrid(px[c0:c1], py[r0:r1])
            w0 = ((by - ey) * (gx - ex) + (ex - bx) * (gy - ey)) / den
            w1 = ((ey - ay) * (gx - ex) + (ax - ex) * (gy - ey)) / den
            w2 = 1.0 - w0 - w1
            dentro = (w0 >= -1e-5) & (w1 >= -1e-5) & (w2 >= -1e-5)
            if not dentro.any():
                continue
            h = (w0 * tri[t, 0, 1] + w1 * tri[t, 1, 1] + w2 * tri[t, 2, 1]) + yoff
            rr, ccs = np.nonzero(dentro)
            rr += r0; ccs += c0
            hh = h[rr - r0, ccs - c0]
            melhor = hh > prof[rr, ccs]
            if not melhor.any():
                continue
            rr, ccs, hh = rr[melhor], ccs[melhor], hh[melhor]
            u = w0[rr - r0, ccs - c0] * tuv[t][0, 0] + w1[rr - r0, ccs - c0] * tuv[t][1, 0] + w2[rr - r0, ccs - c0] * tuv[t][2, 0]
            v = w0[rr - r0, ccs - c0] * tuv[t][0, 1] + w1[rr - r0, ccs - c0] * tuv[t][1, 1] + w2[rr - r0, ccs - c0] * tuv[t][2, 1]
            ti = np.clip((u * (tw - 1)).round().astype(int), 0, tw - 1)
            tj = np.clip((v * (th - 1)).round().astype(int), 0, th - 1)
            cor[rr, ccs] = tex[tj, ti]
            prof[rr, ccs] = hh
    return cor, prof > -1e8


def comparar(u):
    ops2, ops3 = pose_unidade(u)
    b = bounds2(ops2)
    ref = desenhar2(ops2, b)
    cor, mask = raster3(ops3, b)
    cheio = ref[..., 3] > 0
    inter = mask & cheio
    uni = mask | cheio
    iou = float(inter.sum() / uni.sum()) if uni.any() else 0.0
    if inter.any():
        dif = np.abs(cor[inter] - ref[..., :3][inter]).max(1)
        cor_ok = float((dif <= 8).mean())
        cor_med = float(dif.mean())
    else:
        cor_ok, cor_med = 0.0, 255.0
    return dict(nome=u["name"], W=b[2] - b[0], H=b[3] - b[1], iou=round(iou, 4), cor_ok=round(cor_ok, 4),
                cor_med=round(cor_med, 2), fora=int((mask & ~cheio).sum()), falta=int((~mask & cheio).sum())), (ref, cor, mask, b)


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    (OUT / "composicao").mkdir(parents=True, exist_ok=True)
    nomes = sys.argv[1:]
    linhas = []
    print(f"{'unidade':12s} {'canvas':>9s} {'IoU':>7s} {'cor':>7s} {'med':>5s} {'fora':>5s} {'falta':>5s}")
    for u in CATALOGO["units"]:
        try:
            r, (ref, cor, mask, b) = comparar(u)
        except FileNotFoundError as e:
            print(f"{u['name']:12s} AUSENTE ({e})")
            continue
        linhas.append(r)
        print(f"{r['nome']:12s} {r['W']:4d}x{r['H']:<4d} {r['iou']:.4f} {r['cor_ok']:.4f} {r['cor_med']:5.1f} {r['fora']:5d} {r['falta']:5d}")
        if not nomes or u["name"] in nomes:
            # prancha lado a lado: 2D | 3D | diferenca (verde = igual, vermelho = so no 3D, azul = so no 2D)
            h, w = ref.shape[:2]
            cheio = ref[..., 3] > 0
            inter = mask & cheio
            sheet = Image.new("RGBA", (w * 3 + 16, h + 4), (22, 24, 30, 255))
            a = Image.fromarray(ref.astype(np.uint8), "RGBA")
            b3 = np.zeros((h, w, 4), dtype=np.uint8); b3[..., :3] = cor.astype(np.uint8); b3[..., 3] = np.where(mask, 255, 0)
            c3 = Image.fromarray(b3, "RGBA")
            d = Image.new("RGBA", (w, h), (22, 24, 30, 255))
            da = np.asarray(d).copy()
            da[..., :3] = np.where(inter[..., None], (40, 160, 80), np.where((mask & ~cheio)[..., None], (220, 60, 60), np.where((~mask & cheio)[..., None], (60, 90, 220), (22, 24, 30))))
            dd = Image.fromarray(da, "RGBA")
            sheet.alpha_composite(a, (2, 2)); sheet.alpha_composite(c3, (w + 6, 2)); sheet.alpha_composite(dd, (w * 2 + 10, 2))
            sheet.convert("RGB").save(OUT / "composicao" / f"{u['name']}.png")
    if linhas:
        with open(OUT / "composicao.csv", "w", newline="", encoding="utf-8") as arq:
            wr = csv.DictWriter(arq, fieldnames=list(linhas[0].keys()))
            wr.writeheader(); wr.writerows(linhas)
        print(f"\n{len(linhas)} unidades, IoU medio {sum(r['iou'] for r in linhas) / len(linhas):.4f}, "
              f"cor media {sum(r['cor_ok'] for r in linhas) / len(linhas):.4f}")


if __name__ == "__main__":
    main()
