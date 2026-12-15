"""Gera as texturas procedurais da batalha 3D do portal em core/assets/models (arte original, sem fontes externas).

Uso (na raiz do projeto, Python com numpy e Pillow):
    python tools/texturas_batalha.py

detail-rock.png / detail-metal.png  512x512, repetem sem emenda: R e G = inclinacao do relevo, B = altura.
fx.png  512x512, quatro celulas de 256 com alfa pre-multiplicado: brilho, fumaca, onda de choque, estrela.
"""

from pathlib import Path

import numpy as np
from PIL import Image

DESTINO = Path(__file__).resolve().parent.parent / "core/assets/models"
N = 512
rng = np.random.default_rng(7)


def ruido(n, expoente, corte=0.0):
    """Ruido fractal que repete sem emenda (espectro 1/f^expoente), normalizado em 0..1."""
    fy, fx = np.meshgrid(np.fft.fftfreq(n) * n, np.fft.fftfreq(n) * n, indexing="ij")
    f = np.hypot(fx, fy)
    f[0, 0] = 1
    espectro = np.fft.fft2(rng.standard_normal((n, n))) * np.where(f < corte, 0, f ** -expoente)
    espectro[0, 0] = 0
    r = np.real(np.fft.ifft2(espectro))
    a, b = np.percentile(r, (0.5, 99.5))
    return np.clip((r - a) / (b - a), 0, 1)


def salvar_relevo(nome, h, forca):
    dx = (np.roll(h, -1, 1) - np.roll(h, 1, 1)) * forca
    dy = (np.roll(h, -1, 0) - np.roll(h, 1, 0)) * forca
    img = np.stack([0.5 + dx / 2, 0.5 + dy / 2, h], -1)
    Image.fromarray((np.clip(img, 0, 1) * 255).astype(np.uint8)).save(DESTINO / nome, optimize=True)


def rocha():
    h = 0.65 * ruido(N, 1.7) + 0.35 * np.abs(ruido(N, 1.4) * 2 - 1)
    y, x = np.mgrid[0:N, 0:N]
    for _ in range(70):
        cx, cy, r = rng.uniform(0, N), rng.uniform(0, N), rng.uniform(5, 15) ** 1.35
        d = np.hypot((x - cx + N / 2) % N - N / 2, (y - cy + N / 2) % N - N / 2) / r
        h += np.where(d < 1, (d ** 2 - 1) * 0.16, 0) + 0.06 * np.exp(-((d - 1) / 0.16) ** 2)
    salvar_relevo("detail-rock.png", (h - h.min()) / (h.max() - h.min()), 9)


def metal():
    h = np.zeros((N, N))

    def dividir(x, y, w, a, nivel):
        if nivel == 0 or min(w, a) < 20 or (nivel < 4 and rng.random() < 0.16):
            h[y:y + a, x:x + w] = rng.uniform(0.45, 0.85)
            h[y:y + a, x:x + 2] = h[y:y + 2, x:x + w] = 0.05
            if min(w, a) > 34 and rng.random() < 0.55:
                for px, py in ((6, 6), (w - 6, 6), (6, a - 6), (w - 6, a - 6)):
                    h[y + py - 1:y + py + 2, x + px - 1:x + px + 2] += 0.3
            if min(w, a) > 30 and rng.random() < 0.3:
                for fenda in range(y + 12, y + a - 10, 6):
                    h[fenda:fenda + 2, x + 10:x + w - 8] = 0.15
            return
        if w > a:
            c = int(w * rng.uniform(0.3, 0.7))
            dividir(x, y, c, a, nivel - 1)
            dividir(x + c, y, w - c, a, nivel - 1)
        else:
            c = int(a * rng.uniform(0.3, 0.7))
            dividir(x, y, w, c, nivel - 1)
            dividir(x, y + c, w, a - c, nivel - 1)

    dividir(0, 0, N, N, 7)
    h = (h + np.roll(h, 1, 0) + np.roll(h, 1, 1) + np.roll(h, (1, 1), (0, 1))) / 4
    salvar_relevo("detail-metal.png", np.clip(h * 0.88 + ruido(N, 1.1) * 0.12, 0, 1), 1.5)


def efeitos():
    n = N // 2
    y, x = (np.mgrid[0:n, 0:n] + 0.5) / n * 2 - 1
    d = np.hypot(x, y)
    borda = np.clip((0.97 - d) / 0.25, 0, 1)
    brilho = (np.exp(-d * d * 7) * 0.75 + np.exp(-d * d * 60) * 0.5) * borda
    nuvem = ruido(n, 1.75)
    fumaca = np.clip(nuvem * 1.9 - 0.25 - d ** 2 * 1.25, 0, 1) * borda
    onda = np.exp(-((d - 0.86) / 0.035) ** 2) + 0.35 * np.clip(d / 0.86, 0, 1) ** 5 * (d < 0.86)
    onda *= np.clip((0.99 - d) / 0.06, 0, 1) * (0.75 + 0.25 * ruido(n, 1.2))
    estrela = np.exp(-d * d * 45) + 0.8 * np.exp(-np.abs(y) * 55 - np.abs(x) * 3.4) + 0.8 * np.exp(-np.abs(x) * 55 - np.abs(y) * 3.4)
    estrela = estrela * borda
    folha = np.block([[brilho, fumaca], [onda, estrela]])
    v = (np.clip(folha, 0, 1) * 255).astype(np.uint8)
    Image.fromarray(np.stack([v] * 4, -1)).save(DESTINO / "fx.png", optimize=True)


if __name__ == "__main__":
    rocha()
    metal()
    efeitos()
    for nome in ("detail-rock", "detail-metal", "fx"):
        print(nome, (DESTINO / f"{nome}.png").stat().st_size // 1024, "KB")
