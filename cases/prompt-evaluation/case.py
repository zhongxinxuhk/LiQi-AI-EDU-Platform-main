import argparse
import json
from pathlib import Path


DATA = Path(__file__).with_name("data") / "replies.json"
LABELS = ("课程", "实验")


def parse_label(reply):
    # 保留键值对，重复 label 也算违反“只有一个字段”的约定。
    if not isinstance(reply, str):
        return None
    try:
        pairs = json.loads(reply, object_pairs_hook=tuple)
    except (ValueError, RecursionError):
        return None
    if not isinstance(pairs, tuple) or len(pairs) != 1:
        return None
    key, value = pairs[0]
    return value if key == "label" and value in LABELS else None


def evaluate(samples, version):
    if not samples:
        raise ValueError("缺少工单")
    invalid, wrong, seen = [], [], set()
    for row in samples:
        key = row["id"]
        if not key or key in seen or row["label"] not in LABELS:
            raise ValueError("工单编号或参考标签无效")
        seen.add(key)
        prediction = parse_label(row[version])
        if prediction is None:
            invalid.append(key)
        elif prediction != row["label"]:
            wrong.append(key)
    valid = len(samples) - len(invalid)
    return {"version": version, "total": len(samples), "invalid_format": invalid,
            "wrong_label": wrong, "valid_rate": round(valid / len(samples), 4),
            "accuracy": round((valid - len(wrong)) / len(samples), 4)}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description="对比两版提示词的模拟回复")
    parser.add_argument("--version", choices=("v1", "v2"), default="v1")
    parser.add_argument("--input", type=Path, default=DATA)
    args = parser.parse_args()
    dataset = json.loads(args.input.read_text(encoding="utf-8-sig"))
    print(json.dumps(evaluate(dataset["samples"], args.version), indent=2))
