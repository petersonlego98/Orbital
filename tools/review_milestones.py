"""Indicadores cumulativos por instalação, até o fim de cada dia UTC."""

from collections import Counter
from funnel_reports import DAY


def milestones(samples):
    lines = [
        "## Primeiros marcos acumulados por grupo",
        "",
        "| Até | Grupo | Elegíveis | Enviaram | Bloqueio | Entregaram | Repetiram rota | Aceitaram | Concluíram | Resgataram | Prévia | Interesse |",
        "|---|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|",
    ]
    rates = ["## Indicadores por instalação elegível", "",
             "| Até | Grupo | Tutorial concluído | Automação | Primeira entrega |",
             "|---|---|---:|---:|---:|"]
    keys = ("sent", "blocked", "delivered", "routeRepeated", "contractAccepted",
            "contractCompleted", "contractClaimed", "founderPreview", "founderInterest")
    for day in (0, 1, 7, 30):
        counts = {name: Counter() for name in ("new", "existing", "restored")}
        for sample in samples:
            end = (sample.start + day + 1) * DAY
            if sample.until < end or sample.review_start is None:
                continue
            if sample.restored is not None and sample.restored >= end:
                continue
            group = counts[sample.cohort]
            group["total"] += 1
            for key in keys + ("tutorialCompleted", "automation"):
                stamp = sample.events.get(f"{sample.cohort}.{key}")
                if stamp is not None and stamp < end:
                    group[key] += 1
        for name, group in counts.items():
            if group["total"]:
                cells = " | ".join(str(group[key]) for key in keys)
                lines.append(f"| D{day} | {name} | {group['total']} | {cells} |")
                values = " | ".join(f"{group[k] / group['total']:.1%}".replace(".", ",")
                                    for k in ("tutorialCompleted", "automation", "delivered"))
                rates.append(f"| D{day} | {name} | {values} |")
    if len(lines) == 4:
        return ["## Primeiros marcos acumulados por grupo", "",
                "Nenhuma instalação com D0 completo e cobertura dos novos marcos desde o início."] + diagnostics(samples)
    lines.extend([""] + rates)
    missing = sum(s.review_start is None for s in samples)
    lines.extend(["", f"Relatórios sem cobertura dos novos marcos desde D0: {missing}.",
                  "Cada coluna conta instalações, uma vez por grupo. Um bloqueio pode ser temporário.",
                  "Interesse na prévia não comprova pagamento. Conversão paga e perdas exigem outras evidências."])
    return lines + diagnostics(samples)


def diagnostics(samples):
    """Check collection separately from rates for closed UTC windows."""
    labels = {"sent": "Envio", "blocked": "Bloqueio", "delivered": "Entrega",
              "routeRepeated": "Rota repetida", "contractAccepted": "Contrato aceito",
              "contractCompleted": "Meta concluída", "contractClaimed": "Recompensa resgatada",
              "founderPreview": "Prévia", "founderInterest": "Interesse"}
    rows = ["", "## Conferência da coleta", "",
            "Relatórios com cada marco em qualquer grupo, inclusive dias em andamento. "
            "Estes totais não entram no cálculo das taxas.", ""]
    for key, label in labels.items():
        count = sum(any(f"{group}.{key}" in sample.events for group in ("new", "existing", "restored"))
                    for sample in samples)
        rows.append(f"- {label}: {count}")
    return rows
