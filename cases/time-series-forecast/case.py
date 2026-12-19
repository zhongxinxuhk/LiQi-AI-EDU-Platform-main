import argparse
import csv
import json
from datetime import date, timedelta
from math import isfinite
from pathlib import Path
from statistics import mean


DATA_PATH = Path(__file__).with_name("data") / "energy.csv"
WEEK = 7
LAGS = (1, 7)


def load_days(path):
    days = []
    with path.open(encoding="utf-8-sig", newline="") as source:
        rows = csv.DictReader(source)
        if not {"date", "energy_kwh"}.issubset(rows.fieldnames or ()):
            raise ValueError("需要 date 和 energy_kwh 两列")
        for row in rows:
            day = date.fromisoformat(row["date"] or "")
            value = float(row["energy_kwh"] or "")
            if not isfinite(value) or value < 0:
                raise ValueError(f"{day} 的用电量必须是非负有限数值")
            if days and day != days[-1][0] + timedelta(days=1):
                raise ValueError(f"{day} 的日期不连续，请检查缺失、重复或乱序记录")
            days.append((day, value))
    if len(days) < 4 * WEEK:
        raise ValueError("至少需要四周数据，分别用于初始窗口、训练、验证和测试")
    return days


def fit(history, lag):
    # 去掉每个窗口自己的均值，学习过去某天的偏差与当天偏差之间的关系。
    features, targets = [], []
    for index in range(WEEK, len(history)):
        level = mean(history[index - WEEK:index])
        features.append(history[index - lag] - level)
        targets.append(history[index] - level)
    x_mean, y_mean = mean(features), mean(targets)
    variance = sum((x - x_mean) ** 2 for x in features)
    if variance == 0:
        return y_mean, 0.0
    slope = sum((x - x_mean) * (y - y_mean) for x, y in zip(features, targets)) / variance
    return y_mean - slope * x_mean, slope


def forecast(train, horizon, lag):
    history = [value for _, value in train]
    intercept, slope = fit(history, lag)
    predictions = []
    errors = []
    for day, actual in horizon:
        level = mean(history[-WEEK:])
        predicted = level + intercept + slope * (history[-lag] - level)
        errors.append(abs(actual - predicted))
        predictions.append({
            "date": day.isoformat(),
            "actual_kwh": actual,
            "predicted_kwh": round(predicted, 4),
            "residual_kwh": round(actual - predicted, 4),
        })
        # 每天只预测一步。当天读数揭晓后，才能放进下一天的窗口。
        history.append(actual)
    return mean(errors), predictions


def evaluate(days, stage):
    train, validation, test = days[:-2 * WEEK], days[-2 * WEEK:-WEEK], days[-WEEK:]
    scores = {lag: forecast(train, validation, lag)[0] for lag in LAGS}
    best = min(LAGS, key=scores.get)
    if stage == "validation":
        return {
            "stage": stage,
            "training_windows": len(train) - WEEK,
            "validation_start": validation[0][0].isoformat(),
            "validation_end": validation[-1][0].isoformat(),
            "mae_kwh_by_lag": {str(lag): round(score, 4) for lag, score in scores.items()},
            "selected_lag": best,
        }

    # 固定滞后天数后，用测试周之前的全部数据重新拟合一次。
    mae, predictions = forecast(train + validation, test, best)
    yesterday = days[-WEEK - 1:-1]
    baseline = mean(abs(actual - previous) for (_, actual), (_, previous) in zip(test, yesterday))
    return {
        "stage": stage,
        "training_windows": len(train) + len(validation) - WEEK,
        "selected_lag": best,
        "yesterday_mae_kwh": round(baseline, 4),
        "model_mae_kwh": round(mae, 4),
        "predictions": predictions,
    }


def main():
    parser = argparse.ArgumentParser(description="按时间顺序验证并预测每日用电量")
    parser.add_argument("--stage", choices=("validation", "test"), default="validation")
    parser.add_argument("--input", type=Path, default=DATA_PATH, help="按日期升序排列的每日用电量")
    args = parser.parse_args()
    try:
        result = evaluate(load_days(args.input), args.stage)
        print(json.dumps(result, indent=2, allow_nan=False))
    except (OSError, ValueError, csv.Error, OverflowError) as error:
        parser.exit(1, f"无法生成预测：{error}\n")


if __name__ == "__main__":
    main()
