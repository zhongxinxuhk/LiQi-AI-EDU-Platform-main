import argparse
import csv
import json
from math import atan2, cos, hypot, isfinite, sin, sqrt
from pathlib import Path
from statistics import mean, pstdev


DATA_PATH = Path(__file__).with_name("data") / "parcels.csv"


def load_parcels(path):
    parcels = {}
    with path.open(encoding="utf-8-sig", newline="") as source:
        reader = csv.DictReader(source)
        if not {"sample_id", "volume_l", "mass_g"}.issubset(reader.fieldnames or ()):
            raise ValueError("需要 sample_id、volume_l 和 mass_g 三列")
        for row in reader:
            sample_id = (row["sample_id"] or "").strip()
            if not sample_id or sample_id in parcels:
                raise ValueError(f"第 {reader.line_num} 行编号为空或重复")
            values = (float(row["volume_l"] or ""), float(row["mass_g"] or ""))
            if not all(isfinite(value) and value > 0 for value in values):
                raise ValueError("体积和质量必须是有限正数")
            parcels[sample_id] = values
    return parcels


def principal_axis(points):
    # 二维协方差矩阵 [[a, b], [b, d]] 的最大特征值及其单位方向。
    a = mean(x * x for x, y in points)
    b = mean(x * y for x, y in points)
    d = mean(y * y for x, y in points)
    gap = hypot(a - d, 2 * b)
    if gap <= 1e-12 * (a + d):
        raise ValueError("两个方向的方差相同，无法确定唯一的第一主成分")
    angle = atan2(2 * b, a - d) / 2
    ratio = ((a + d + gap) / 2) / (a + d)
    return cos(angle), sin(angle), ratio


def evaluate(parcels, standardize):
    if len(parcels) < 2:
        raise ValueError("至少需要两个包裹")
    volumes, masses = zip(*parcels.values())
    center_x, center_y = mean(volumes), mean(masses)
    scale_x, scale_y = pstdev(volumes), pstdev(masses)
    if scale_x == 0 or scale_y == 0:
        raise ValueError("本实验要求体积和质量两列都有变化")
    if not standardize:
        scale_x = scale_y = 1.0
    points = [
        ((x - center_x) / scale_x, (y - center_y) / scale_y)
        for x, y in parcels.values()
    ]
    u, v, ratio = principal_axis(points)

    rows = []
    errors_x, errors_y = [], []
    for (sample_id, (volume, mass)), (x, y) in zip(parcels.items(), points):
        score = x * u + y * v
        # 用一个投影分数近似恢复两个特征，分别换回升和克后再计算误差。
        volume_hat = center_x + score * u * scale_x
        mass_hat = center_y + score * v * scale_y
        errors_x.append((volume_hat - volume) ** 2)
        errors_y.append((mass_hat - mass) ** 2)
        rows.append({
            "sample_id": sample_id,
            "score": round(score, 6),
            "volume_l": round(volume_hat, 6),
            "mass_g": round(mass_hat, 6),
        })
    return {
        "sample_count": len(parcels),
        "standardized": standardize,
        "axis": [round(u, 6), round(v, 6)],
        "explained_variance_ratio": round(ratio, 6),
        "rmse": {
            "volume_l": round(sqrt(mean(errors_x)), 6),
            "mass_g": round(sqrt(mean(errors_y)), 6),
        },
        "reconstructions": rows,
    }


def main():
    parser = argparse.ArgumentParser(description="将包裹的体积和质量投影到第一主成分")
    parser.add_argument("--input", type=Path, default=DATA_PATH, help="包裹 CSV 路径")
    parser.add_argument("--no-standardize", action="store_true", help="只做中心化")
    args = parser.parse_args()
    try:
        result = evaluate(load_parcels(args.input), not args.no_standardize)
        print(json.dumps(result, indent=2, allow_nan=False))
    except (ValueError, OSError, csv.Error, OverflowError) as error:
        parser.exit(1, f"输入处理失败：{error}\n")


if __name__ == "__main__":
    main()
