"""Compare fresh process runs of the Android stability scenario."""
import re
import sys
from pathlib import Path
from statistics import median


def read_run(path):
    rows = {}
    warm = None
    passed = False
    immediate = detail = previews = None
    direct = draw = frame = rendered = None
    for line in path.read_text(encoding="utf-8-sig").splitlines():
        if "OrbitalStability: " not in line:
            continue
        event = line.split("OrbitalStability: ", 1)[1]
        fields = dict(re.findall(r"(\w+)=([\w.-]+)", event))
        if event.startswith("phase="):
            rows[fields["phase"]] = float(fields["max"])
        if "directMs" in fields:
            direct = (int(fields["completed"]), float(fields["directMs"]))
        if fields.get("launch") == "1-trip1":
            draw, frame = float(fields["draw"]), float(fields["frame"])
        if fields.get("scene") == "1-trip1":
            rendered = float(fields["renderedByMs"])
        if "immediateMs" in fields:
            immediate = float(fields["immediateMs"])
        if "detailMs" in fields and detail is None:
            detail = float(fields["detailMs"])
            previews = int(fields["previewFrames"])
        if fields.get("warm") == ("1-map" if immediate is not None else "1-factory"):
            warm = float(fields["maxMs"])
        if event.startswith("PASS "):
            passed = int(fields["deliveries"]) >= 3
    if not passed:
        raise ValueError(f"Ensaio incompleto em {path}")
    if direct is not None:
        steps, request = direct
        if steps not in (0, 8) or (steps == 0 and not 250 <= request < 750):
            raise ValueError(f"Partida fora da janela em {path}")
        return [steps, request, frame, draw, rendered, rows["1-trip1"], rows["1-trip2"], rows["1-trip3"]]
    if immediate is not None:
        if not 250 <= immediate < 750:
            raise ValueError(f"Abertura fora da janela em {path}")
        return [immediate, rows["1-map"], rows["1-trip1"], detail, previews, warm]
    return [rows["1-factory"], rows["1-map"], rows["1-trip1"], warm]


def format_row(label, values):
    cells = ["—" if v is None else f"{v:.2f}".replace(".", ",") for v in values]
    return "| " + " | ".join([label] + cells) + " |"


def compare(paths):
    baseline, *runs = [read_run(p) for p in paths]
    if any(len(row) != len(baseline) for row in runs):
        raise ValueError("Não misture aberturas imediatas e preparadas")
    if not runs or any(None in row for row in runs):
        raise ValueError("Informe a referência e pelo menos uma execução com preparação medida")
    if len(baseline) == 8:
        if any(row[0] != baseline[0] for row in runs):
            raise ValueError("Não misture estágios de partida")
        yield "| Execução | Etapas prontas | Pedido (ms) | Quadro inicial (ms) | Desenho 3D (ms) | Cena até (ms) | Pico 1 (ms) | Pico 2 (ms) | Pico 3 (ms) |"
        yield "|---|---:|---:|---:|---:|---:|---:|---:|---:|"
    elif len(baseline) == 6:
        yield "| Execução | Entrada (ms) | Mapa (ms) | Primeira viagem (ms) | Detalhe (ms) | Quadros leves | Maior etapa (ms) |"
        yield "|---|---:|---:|---:|---:|---:|---:|"
    else:
        yield "| Execução | Fábrica (ms) | Mapa (ms) | Primeira viagem (ms) | Maior etapa de preparação (ms) |"
        yield "|---|---:|---:|---:|---:|"
    yield format_row(paths[0].parent.name, baseline)
    for path, row in zip(paths[1:], runs):
        yield format_row(path.parent.name, row)
    yield format_row("Mediana após ajuste", [median(col) for col in zip(*runs)])


if __name__ == "__main__":
    print("\n".join(compare([Path(arg) for arg in sys.argv[1:]])))
