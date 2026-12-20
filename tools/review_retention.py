"""Resumo de retorno exato em D1, D7 e D30. Não envia dados."""

import argparse
import sys
from datetime import date, timedelta, datetime, timezone
from pathlib import Path

from funnel_reports import DAY, load_manifest
from review_milestones import milestones


def summarize(samples, day):
    groups = {name: [0, 0] for name in ("new", "existing", "restored")}
    incomplete = unknown = 0
    for sample in samples:
        end = (sample.start + day + 1) * DAY
        if sample.until < end:
            incomplete += 1
        elif sample.restored is not None and sample.restored >= end:
            # Older reports overwrite the initial cohort on restore.
            unknown += 1
        else:
            counts = groups[sample.cohort]
            counts[0] += int(day in sample.days)
            counts[1] += 1
    return groups, incomplete, unknown


def render(samples, version="não informada", source="não informada"):
    first = date(1970, 1, 1) + timedelta(days=min(s.start for s in samples))
    last = datetime.fromtimestamp(max(s.until for s in samples) / 1000, timezone.utc).date()
    lines = ["# Retorno por dia UTC de observação", "",
             f"Instalações na amostra: {len(samples)}. Período observado em UTC de {first} a {last}.",
             f"Versão {version}. Origem {source}.", "",
             "| Dia | Grupo | Retornos | Elegíveis | Taxa |",
             "|---|---|---:|---:|---:|"]
    notes = []
    for day in (1, 7, 30):
        groups, incomplete, unknown = summarize(samples, day)
        for group, (hits, total) in groups.items():
            rate = f"{hits / total:.1%}".replace(".", ",") if total else "—"
            lines.append(f"| D{day} | {group} | {hits} | {total} | {rate} |")
        notes.append(f"- D{day} excluiu {incomplete} por dia incompleto e {unknown} por grupo inicial desconhecido.")
    return "\n".join(lines + [""] + notes + [""] + milestones(samples))


if __name__ == "__main__":
    if not sys.stdout.isatty():
        sys.stdout.reconfigure(encoding="utf-8")
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("manifest", type=Path)
    parser.add_argument("--version", default="não informada", help="versão comum à amostra")
    parser.add_argument("--source", default="não informada", help="origem comum à amostra")
    args = parser.parse_args()
    try:
        print(render(load_manifest(args.manifest), args.version, args.source))
    except (ValueError, OSError) as error:
        parser.error(str(error))
