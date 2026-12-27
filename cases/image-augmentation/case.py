"""Flip a grayscale tile and keep its pixel mask and bounding box aligned."""

import argparse
import json
from pathlib import Path


DATA = Path(__file__).with_name("data") / "tile.json"


def mask_box(mask):
    points = [(x, y) for y, row in enumerate(mask) for x, ch in enumerate(row) if ch == "#"]
    if not points:
        raise ValueError("标注中没有目标")
    xs, ys = zip(*points)
    return [min(xs), min(ys), max(xs) + 1, max(ys) + 1]


def augment(tile, mode):
    pixels, mask, box = tile["pixels"], tile["mask"], tile["box"]
    if not pixels or not pixels[0] or len(pixels) != len(mask):
        raise ValueError("图像和掩码必须有相同的非零尺寸")
    width = len(pixels[0])
    for row, labels in zip(pixels, mask):
        if len(row) != width or len(labels) != width or set(labels) - {".", "#"}:
            raise ValueError("像素与掩码宽度不一致或标签无效")
        if any(type(v) is not int or not 0 <= v <= 255 for v in row):
            raise ValueError("灰度值必须为 0 到 255 的整数")
    if any(type(v) is not int for v in box) or box != mask_box(mask):
        raise ValueError("输入框必须紧贴掩码，右下角边界不包含在框内")

    left, top, right, bottom = box
    if mode == "flip":
        pixels = [row[::-1] for row in pixels]
        mask = [row[::-1] for row in mask]
        box = [width - right, top, width - left, bottom]
    elif mode != "original":
        raise ValueError("未知变换")
    if box != mask_box(mask):
        raise ValueError("增强后标注未对齐")

    # 水平翻转不改变框高，交并比可以只算水平方向的长度。
    overlap = max(0, min(right, box[2]) - max(left, box[0]))
    union = 2 * (right - left) - overlap
    return {"mode": mode, "pixels": pixels, "mask": mask, "box": box,
            "original_box_iou": round(overlap / union, 6)}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description="比较原图与同步翻转后的标注")
    parser.add_argument("--mode", choices=("original", "flip"), default="original")
    parser.add_argument("--input", type=Path, default=DATA)
    args = parser.parse_args()
    print(json.dumps(augment(json.loads(args.input.read_text(encoding="utf-8-sig")), args.mode), indent=2))
