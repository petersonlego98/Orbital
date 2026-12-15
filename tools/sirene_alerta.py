#!/usr/bin/env python3
"""Sintetiza a sirene do alerta de cometa (som original, sem dependencias).

Um ciclo completo de subida e descida, com fase fechada: repete sem estalo.
Uso: python tools/sirene_alerta.py
"""
import math
import struct
import wave
from pathlib import Path

DESTINO = Path(__file__).resolve().parent.parent / "core/assets/sounds/loops/loopSiren.wav"
TAXA = 22050
DURACAO = 2.0
GRAVE, AGUDO = 430.0, 980.0


def main():
    total = int(TAXA * DURACAO)
    # sobe rapido, segura no agudo e desce: o desenho de uma sirene de defesa civil
    freq = [GRAVE + (AGUDO - GRAVE) * (0.5 - 0.5 * math.cos(2 * math.pi * i / total)) ** 0.7 for i in range(total)]
    ciclos = sum(freq) / TAXA
    ajuste = round(ciclos) / ciclos
    fase, seco = 0.0, []
    for f in freq:
        fase += 2 * math.pi * f * ajuste / TAXA
        # corneta: harmonicos impares fortes, saturados
        s = math.sin(fase) + 0.45 * math.sin(3 * fase) + 0.22 * math.sin(5 * fase) + 0.18 * math.sin(2 * fase)
        seco.append(math.tanh(1.5 * s))
    # ecos circulares: dao distancia e mantem a emenda perfeita
    atrasos = [(int(TAXA * 0.11), 0.30), (int(TAXA * 0.23), 0.20), (int(TAXA * 0.37), 0.12)]
    som = [seco[i] + sum(seco[i - d] * g for d, g in atrasos) for i in range(total)]
    pico = max(abs(s) for s in som)
    with wave.open(str(DESTINO), "wb") as arquivo:
        arquivo.setnchannels(1)
        arquivo.setsampwidth(2)
        arquivo.setframerate(TAXA)
        arquivo.writeframes(b"".join(struct.pack("<h", int(s / pico * 26000)) for s in som))
    print(DESTINO, total)


if __name__ == "__main__":
    main()
