import csv
import json
from math import isfinite, sqrt
from pathlib import Path
from statistics import mean


DATA_PATH = Path(__file__).with_name("data") / "energy.csv"


def load_samples(path=DATA_PATH):
    samples = []
    with path.open(encoding="utf-8-sig", newline="") as source:
        for row in csv.DictReader(source):
            pair = tuple(map(float, (row["runtime_hours"], row["energy_kwh"])))
            if not all(isfinite(x) for x in pair):
                raise ValueError("样本必须是有限数值")
            samples.append(pair)
    if len(samples) < 4:
        raise ValueError("至少需要四条记录来划分训练和测试集")
    return samples


def fit_line(samples):
    center_hours = mean(hours for hours, _ in samples)
    center_energy = mean(energy for _, energy in samples)
    hours_variation = sum((hours - center_hours) ** 2 for hours, _ in samples)
    if hours_variation == 0:
        raise ValueError("训练样本需要包含至少两种不同的运行时长")

    covariation = sum(
        (hours - center_hours) * (energy - center_energy) for hours, energy in samples
    )
    slope = covariation / hours_variation
    return center_energy - slope * center_hours, slope


def error_metrics(errors):
    return {
        "mae_kwh": round(mean(abs(error) for error in errors), 4),
        "rmse_kwh": round(sqrt(mean(error ** 2 for error in errors)), 4),
    }


def evaluate(train, test):
    intercept, slope = fit_line(train)
    baseline = mean(energy for _, energy in train)
    estimates = [slope * hours + intercept for hours, _ in test]
    model_errors = [estimate - actual for estimate, (_, actual) in zip(estimates, test)]
    baseline_errors = [baseline - actual for _, actual in test]

    return {
        "train_size": len(train),
        "test_size": len(test),
        "intercept_kwh": round(intercept, 4),
        "slope_kwh_per_hour": round(slope, 4),
        "baseline_prediction_kwh": round(baseline, 4),
        "baseline_metrics": error_metrics(baseline_errors),
        "model_metrics": error_metrics(model_errors),
        "predictions": [
            {
                "runtime_hours": hours,
                "actual_kwh": actual,
                "predicted_kwh": round(estimate, 4),
            }
            for (hours, actual), estimate in zip(test, estimates)
        ],
    }


def main():
    samples = load_samples()
    train = []
    test = []
    for index, sample in enumerate(samples, start=1):
        if index % 4 == 0:
            test.append(sample)
        else:
            train.append(sample)
    print(json.dumps(evaluate(train, test), ensure_ascii=False, indent=2, allow_nan=False))


if __name__ == "__main__":
    try:
        main()
    except (OSError, KeyError, TypeError, ValueError, csv.Error, OverflowError) as error:
        raise SystemExit(f"请检查输入数据：{error}")
