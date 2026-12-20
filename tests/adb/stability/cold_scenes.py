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
    for line in path.read_text(encoding="utf-8-sig").splitlines():
        if "OrbitalStability: " not in line:
            continue
        event = line.split("OrbitalStability: ", 1)[1]
        fields = dict(re.findall(r"(\w+)=([\w.-]+)", event))
        if event.startswith("phase="):
            rows[fields["phase"]] = float(fields["max"])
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
    if len(baseline) == 6:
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
