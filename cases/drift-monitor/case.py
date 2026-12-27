import argparse
import csv
import json
from fractions import Fraction
from pathlib import Path


DATA = Path(__file__).with_name("data") / "windows.csv"
THRESHOLDS = {"input_shift": Fraction(1, 5), "accuracy_drop": Fraction(1, 10)}


def rates(row):
    counts = [int(row[key]) for key in ("low", "medium", "high")]
    total = sum(counts)
    correct = int(row["correct"])
    if min(counts) < 0 or total == 0 or not 0 <= correct <= total:
        raise ValueError("窗口计数无效")
    return [Fraction(n, total) for n in counts], Fraction(correct, total)


def monitor(rows, patience):
    if len(rows) < 2 or rows[0]["window"] != "baseline" or patience < 1:
        raise ValueError("需要基线、观测窗口和正整数告警持续时间")
    baseline, accuracy = rates(rows[0])
    streak = dict.fromkeys(THRESHOLDS, 0)
    trace, alerts = [], []
    for index, row in enumerate(rows[1:], 1):
        name = row["window"]
        if name != f"W{index}":
            raise ValueError("窗口需要按 W1、W2 等连续排列")
        distribution, current = rates(row)
        shift = sum(abs(a - b) for a, b in zip(baseline, distribution)) / 2
        values = {"input_shift": shift, "accuracy_drop": accuracy - current}
        active = []
        for key, threshold in THRESHOLDS.items():
            streak[key] = streak[key] + 1 if values[key] >= threshold else 0
            if streak[key] == patience:
                alerts.append({"window": name, "metric": key})
            if streak[key] >= patience:
                active.append(key)
        trace.append({"window": name, "input_shift": round(float(shift), 4),
                      "accuracy": round(float(current), 4), "active": active})
    return {"patience": patience, "windows": trace, "alerts": alerts}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description="比较模型监控的即时告警和连续窗口告警")
    parser.add_argument("--patience", type=int, choices=(1, 2, 3), default=2)
    parser.add_argument("--input", type=Path, default=DATA)
    args = parser.parse_args()
    with args.input.open(encoding="utf-8-sig", newline="") as source:
        print(json.dumps(monitor(list(csv.DictReader(source)), args.patience), indent=2))
