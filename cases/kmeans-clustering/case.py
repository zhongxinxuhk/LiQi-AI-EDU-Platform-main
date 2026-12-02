import argparse
import csv
import json
from math import dist
from pathlib import Path
from statistics import mean


DATA_PATH = Path(__file__).with_name("data") / "measurements.csv"


def load_measurements():
    with DATA_PATH.open(encoding="utf-8", newline="") as source:
        return [
            (row["sample_id"], (float(row["feature_x"]), float(row["feature_y"])))
            for row in csv.DictReader(source)
        ]


def nearest_center(point, centers):
    return min(range(len(centers)), key=lambda index: dist(point, centers[index]))


def initial_centers(points, cluster_count):
    if len(set(points)) < cluster_count:
        raise ValueError("不同坐标的样本数量必须至少等于簇数")

    centers = [points[0]]
    while len(centers) < cluster_count:
        point = max(points, key=lambda sample: min(dist(sample, center) for center in centers))
        centers.append(point)
    return centers


def fit_clusters(points, cluster_count):
    centers = initial_centers(points, cluster_count)
    previous_assignments = None

    for iteration in range(1, 101):
        assignments = [nearest_center(point, centers) for point in points]
        if assignments == previous_assignments:
            return centers, assignments, iteration

        groups = [[] for _ in centers]
        for point, index in zip(points, assignments):
            groups[index].append(point)
        for index, group in enumerate(groups):
            if group:
                centers[index] = (mean(point[0] for point in group), mean(point[1] for point in group))
        previous_assignments = assignments

    raise ValueError("分组在 100 次迭代内未稳定")


def evaluate(measurements, cluster_count):
    points = [point for _, point in measurements]
    centers, assignments, iterations = fit_clusters(points, cluster_count)
    inertia = sum(dist(point, centers[index]) ** 2 for point, index in zip(points, assignments))

    return {
        "k": cluster_count,
        "sample_count": len(points),
        "iterations": iterations,
        "inertia": round(inertia, 4),
        "clusters": [
            {
                "cluster": index + 1,
                "center": [round(value, 4) for value in center],
                "sample_count": assignments.count(index),
            }
            for index, center in enumerate(centers)
        ],
        "assignments": [
            {"sample_id": sample_id, "cluster": index + 1}
            for (sample_id, _), index in zip(measurements, assignments)
        ],
    }


def main():
    parser = argparse.ArgumentParser(description="用 K-means 对二维模拟数据分组")
    parser.add_argument("--k", type=int, choices=(2, 3, 4), default=3, help="簇的数量")
    args = parser.parse_args()
    print(json.dumps(evaluate(load_measurements(), args.k), ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
