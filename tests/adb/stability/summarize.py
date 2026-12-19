"""Aggregate phase logs. Each p95 is a window percentile, never pooled."""
import re
import sys
from pathlib import Path
from statistics import median


def summarize(path):
    lines = path.read_text(encoding="utf-8-sig").splitlines()
    phases, samples = [], []
    for line in lines:
        if "OrbitalStability: " not in line:
            continue
        data = dict(re.findall(r"(\w+)=([\w.-]+)", line))
        if "phase" in data:
            row = {k: float(v) for k, v in data.items() if k != "phase"}
            row["phase"] = data["phase"]
            (samples if "pssKB" in row else phases).append(row)
    print(path, next((line for line in lines if "OrbitalStability: PASS " in line), "INCOMPLETE"))
    for name in ("factory", "map", "trip"):
        rows = [r for r in phases if name in r["phase"]]
        if not rows:
            continue
        frames = sum(r["frames"] for r in rows)
        seconds = sum(r["seconds"] for r in rows)
        scans = sum(r["scans"] for r in rows)
        scan_ms = sum(r["scanMean"] * r["scans"] for r in rows)
        print(name, len(rows), f"{frames/seconds:.2f} fps",
              "worst window p95", max(r["p95"] for r in rows),
              "max", max(r["max"] for r in rows),
              {k: int(sum(r[k] for r in rows)) for k in ("frames", "over30", "over60", "stalls")},
              "scan mean/max", round(scan_ms / scans, 3) if scans else None, max(r["scanMax"] for r in rows))
        if name == "trip" and len(rows) > 1:
            peaks = [r["changeMax"] for r in rows[1:]]
            print("transition peaks first / median repeated / max repeated",
                  rows[0]["changeMax"], median(peaks), max(peaks))
    if samples:
        for k in ("pssKB", "nativeKB", "battery", "tempTenths", "plugged", "thermal"):
            values = [r[k] for r in samples if k in r]
            if values:
                print(k, "initial/min/max/end", values[0], min(values), max(values), values[-1])


if __name__ == "__main__":
    for argument in sys.argv[1:]:
        summarize(Path(argument))
