"""Learn a one-parameter segmentation model from a labeled calibration image."""

import argparse
import json
from fractions import Fraction
from pathlib import Path


DATA = Path(__file__).with_name("data") / "tiles.json"


def samples(tile):
    pixels, mask = tile["pixels"], tile["mask"]
    if not pixels or not pixels[0] or len(pixels) != len(mask):
        raise ValueError("图像与掩码必须有相同的非零尺寸")
    for row, labels in zip(pixels, mask):
        if len(row) != len(pixels[0]) or len(labels) != len(row):
            raise ValueError("像素与掩码宽度不一致")
        for value, label in zip(row, labels):
            if type(value) is not int or not 0 <= value <= 255 or label not in (".", "#"):
                raise ValueError("需要 8 位灰度和二值掩码")
            yield value, label == "#"


def score(pairs, threshold):
    counts = {"tp": 0, "fp": 0, "fn": 0, "tn": 0}
    for value, foreground in pairs:
        predicted = value >= threshold
        key = ("t" if predicted == foreground else "f") + ("p" if predicted else "n")
        counts[key] += 1
    union = counts["tp"] + counts["fp"] + counts["fn"]
    iou = Fraction(counts["tp"], union) if union else Fraction(1)
    return counts, iou


def fit(train):
    if {label for _, label in train} != {True, False}:
        raise ValueError("训练图需要同时含前景与背景")
    candidates = {value for value, _ in train}
    # IoU 并列时取较高的阈值，不读测试图。
    return max(candidates, key=lambda t: (score(train, t)[1], t))


def experiment(tiles, model):
    train = list(samples(tiles["train"]))
    if model not in {"fixed", "fitted"}:
        raise ValueError("未知模型")
    threshold = fit(train) if model == "fitted" else 128
    _, train_iou = score(train, threshold)
    test = tiles["test"]
    counts, test_iou = score(samples(test), threshold)
    prediction = ["".join("#" if v >= threshold else "." for v in row) for row in test["pixels"]]
    return {"model": model, "threshold": threshold, "train_iou": round(float(train_iou), 6),
            "prediction": prediction, "counts": counts, "test_iou": round(float(test_iou), 6)}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description="比较固定阈值与训练得到的分割阈值")
    parser.add_argument("--model", choices=("fixed", "fitted"), default="fixed")
    parser.add_argument("--input", type=Path, default=DATA)
    args = parser.parse_args()
    tiles = json.loads(args.input.read_text(encoding="utf-8-sig"))
    print(json.dumps(experiment(tiles, args.model), indent=2))
