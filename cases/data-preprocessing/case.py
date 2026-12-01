import argparse
import csv
import json
from math import isfinite
from pathlib import Path
from statistics import median


DEFAULT_INPUT = Path(__file__).with_name("data") / "sensors.csv"


def parse_temperature(value):
    value = (value or "").strip()
    if not value:
        return None

    reading = float(value)
    if not isfinite(reading) or not -40 <= reading <= 85:
        raise ValueError("温度必须是 -40 到 85 摄氏度之间的有限数值")
    return reading


def clean_readings(input_path):
    accepted = {}
    counts = {"input": 0, "invalid": 0, "duplicates": 0, "filled": 0}

    with input_path.open(encoding="utf-8-sig", newline="") as source:
        reader = csv.DictReader(source)
        if not {"device_id", "temperature_c"}.issubset(reader.fieldnames or ()):
            raise ValueError("CSV 必须包含 device_id 和 temperature_c 列")

        for row in reader:
            counts["input"] += 1
            device_id = (row["device_id"] or "").strip()
            if not device_id:
                counts["invalid"] += 1
                continue

            try:
                temperature = parse_temperature(row["temperature_c"])
            except ValueError:
                counts["invalid"] += 1
                continue

            if device_id in accepted:
                counts["duplicates"] += 1
                continue
            accepted[device_id] = temperature

    observed = [value for value in accepted.values() if value is not None]
    if not observed:
        raise ValueError("没有可用于计算中位数的有效温度")

    fill_value = median(observed)
    rows = []
    for device_id, value in accepted.items():
        if value is None:
            value = fill_value
            counts["filled"] += 1
        rows.append({"device_id": device_id, "temperature_c": value})
    counts["retained"] = len(rows)
    return {"counts": counts, "median_temperature_c": fill_value, "rows": rows}


def main():
    parser = argparse.ArgumentParser(description="清洗传感器读数 CSV")
    parser.add_argument("--input", type=Path, default=DEFAULT_INPUT, help="输入 CSV 路径")
    args = parser.parse_args()
    try:
        result = clean_readings(args.input)
    except (OSError, ValueError, csv.Error) as error:
        parser.exit(1, f"输入处理失败：{error}\n")
    print(json.dumps(result, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
