"""Leitura local dos relatórios gerados pelo CampaignFunnel."""

import csv
from dataclasses import dataclass
from datetime import datetime, timezone
from pathlib import Path

DAY = 86_400_000


@dataclass(frozen=True)
class Sample:
    start: int
    until: int
    cohort: str
    restored: int | None
    days: frozenset[int]
    events: dict[str, int]
    review_start: int | None


def read_report(path, until):
    fields = {}
    for line in path.read_text(encoding="utf-8-sig").splitlines():
        if not line.strip() or line.lstrip().startswith(("#", "!")):
            continue
        key, sep, value = line.partition("=")
        key = key.strip()
        if not sep or not key or key in fields:
            raise ValueError("campo inválido ou repetido")
        fields[key] = value.strip()

    start = int(fields["startUtcDay"])
    cohort = fields["cohort"]
    if cohort not in {"new", "existing", "restored"} or start < 0:
        raise ValueError("grupo ou dia inicial inválido")
    days = set()
    for key, value in fields.items():
        if key in {"startUtcDay", "cohort"}:
            continue
        stamp = int(value)
        if not int(fields["D0"]) <= stamp <= until:
            raise ValueError("evento fora do período observado")
        if key.startswith("D"):
            day = int(key[1:])
            if not 0 <= day <= 30 or stamp // DAY != start + day:
                raise ValueError(f"dia UTC incompatível com {key}")
            days.add(day)
    if 0 not in days:
        raise ValueError("D0 ausente")
    restored = fields.get("restored.restored")
    if (cohort == "restored") != (restored is not None):
        raise ValueError("restauração inconsistente")
    events = {key: int(value) for key, value in fields.items() if "." in key}
    review_start = int(fields["reviewStart"]) if "reviewStart" in fields else None
    if review_start != int(fields["D0"]):
        # Earlier observations have no baseline for route and contract events.
        review_start = None
    return Sample(start, until, cohort, int(restored) if restored else None, frozenset(days),
                  events, review_start)


def load_manifest(path: Path):
    samples, ids, files = [], set(), set()
    with path.open(encoding="utf-8-sig", newline="") as source:
        for line, row in enumerate(csv.DictReader(source), 2):
            try:
                sample_id = (row["sample"] or "").strip()
                report = (path.parent / (row["report"] or "")).resolve()
                if not sample_id or sample_id in ids or report in files:
                    raise ValueError("amostra vazia ou repetida")
                end = datetime.fromisoformat((row["observed_until"] or "").replace("Z", "+00:00"))
                if end.tzinfo is None or end > datetime.now(timezone.utc):
                    raise ValueError("fim da observação sem fuso ou no futuro")
                samples.append(read_report(report, int(end.timestamp() * 1000)))
                ids.add(sample_id)
                files.add(report)
            except (KeyError, ValueError, OSError) as error:
                raise ValueError(f"linha {line}: {error}") from error
    if not samples:
        raise ValueError("manifesto sem amostras")
    return samples
