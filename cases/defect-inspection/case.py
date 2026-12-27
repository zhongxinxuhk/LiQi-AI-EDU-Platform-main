"""From foreground components to inspection decisions and box-level metrics."""

import argparse
import json
from pathlib import Path


DATA = Path(__file__).with_name("data") / "panels.json"


def components(mask):
    if not mask or not mask[0] or any(len(row) != len(mask[0]) or set(row) - {".", "#"} for row in mask):
        raise ValueError("需要由 . 和 # 构成的非空矩形掩码")
    seen = set()
    for y, row in enumerate(mask):
        for x, label in enumerate(row):
            if label != "#" or (x, y) in seen:
                continue
            stack = [(x, y)]
            region = []
            seen.add((x, y))
            while stack:
                a, b = stack.pop()
                region.append((a, b))
                for i, j in ((a - 1, b), (a + 1, b), (a, b - 1), (a, b + 1)):
                    if 0 <= j < len(mask) and 0 <= i < len(row) and mask[j][i] == "#" and (i, j) not in seen:
                        stack.append((i, j))
                        seen.add((i, j))
            yield region


def box_iou(a, b):
    def area(box):
        return (box[2] - box[0]) * (box[3] - box[1])

    width = max(0, min(a[2], b[2]) - max(a[0], b[0]))
    height = max(0, min(a[3], b[3]) - max(a[1], b[1]))
    overlap = width * height
    return overlap / (area(a) + area(b) - overlap)


def inspect(mask, minimum):
    if minimum < 1:
        raise ValueError("最小面积必须为正数")
    boxes = []
    view = [["."] * len(row) for row in mask]
    for region in components(mask):
        if len(region) < minimum:
            continue
        xs, ys = zip(*region)
        boxes.append([min(xs), min(ys), max(xs) + 1, max(ys) + 1])
        for x, y in region:
            view[y][x] = "#"
    return {"mask": ["".join(row) for row in view], "boxes": boxes, "reject": bool(boxes)}


def match(boxes, truth):
    # 按扫描顺序贪心匹配；同一真值框只计一次，未配对用 0 表示。
    remaining = list(truth)
    matches = []
    for box in boxes:
        best = max(remaining, key=lambda target: box_iou(box, target), default=None)
        if best is not None and box_iou(box, best) >= 0.5:
            matches.append(round(box_iou(box, best), 6))
            remaining.remove(best)
        else:
            matches.append(0.0)
    return matches


def evaluate(panels, minimum):
    results, false_rejects, escapes = [], [], []
    tp = fp = fn = 0
    for panel in panels:
        name, mask, truth = panel["id"], panel["mask"], panel["truth"]
        result = inspect(mask, minimum)
        for box in truth:
            if (len(box) != 4 or any(type(v) is not int for v in box)
                    or not 0 <= box[0] < box[2] <= len(mask[0]) or not 0 <= box[1] < box[3] <= len(mask)):
                raise ValueError("真值框越界或面积为零")
        matches = match(result["boxes"], truth)
        hits = sum(value > 0 for value in matches)
        tp += hits
        fp += len(matches) - hits
        fn += len(truth) - hits
        if result["reject"] and not truth:
            false_rejects.append(name)
        if not result["reject"] and truth:
            escapes.append(name)
        results.append({"id": name, **result, "matched_iou": matches})
    return {"min_area": minimum, "panels": results, "tp": tp, "fp": fp, "fn": fn,
            "precision": round(tp / (tp + fp), 6) if tp + fp else 0.0,
            "recall": round(tp / (tp + fn), 6) if tp + fn else 0.0,
            "false_rejects": false_rejects, "escapes": escapes}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description="按连通域面积筛选模拟板材缺陷")
    parser.add_argument("--min-area", type=int, choices=(1, 2), default=1)
    parser.add_argument("--input", type=Path, default=DATA)
    args = parser.parse_args()
    panels = json.loads(args.input.read_text(encoding="utf-8-sig"))
    print(json.dumps(evaluate(panels, args.min_area), indent=2))
