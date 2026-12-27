import argparse
import json
from collections import defaultdict
from math import isfinite
from pathlib import Path


RULES_PATH = Path(__file__).with_name("data") / "expected.json"
MAX_RESULT_BYTES = 64 * 1024


def reject_constant(token):
    raise ValueError(f"{token} 不是 JSON 数值")


def finite_float(token):
    value = float(token)
    if not isfinite(value):
        raise ValueError("数值超出范围")
    return value


def unique_fields(pairs):
    fields = dict(pairs)
    if len(fields) != len(pairs):
        raise ValueError("字段名重复")
    return fields


def read_result(path):
    if path.is_symlink() or not path.is_file():
        return None, "missing_file"

    try:
        with path.open("rb") as source:
            content = source.read(MAX_RESULT_BYTES + 1)
    except OSError:
        return None, "unreadable_file"

    if len(content) > MAX_RESULT_BYTES:
        return None, "file_too_large"
    try:
        result = json.loads(
            content.decode("utf-8-sig"), parse_constant=reject_constant,
            parse_float=finite_float, object_pairs_hook=unique_fields,
        )
    except (ValueError, RecursionError):
        return None, "invalid_json"
    if not isinstance(result, dict):
        return None, "invalid_json"
    return result, None


UNIT_INTERVAL = {
    "accuracy", "baseline_accuracy", "explained_variance_ratio", "macro_f1",
    "f1", "recall_at_k", "mrr_at_k", "probabilities", "weights", "valid_rate", "input_shift",
    "original_box_iou", "train_iou", "test_iou", "matched_iou", "precision", "recall",
}


def mismatched_fields(expected, observed, field, tolerance=0.0001):
    if isinstance(expected, dict) and isinstance(observed, dict):
        extras = []
        if field in {"state", "state.summary", "response"} or field.startswith("state.summary."):
            extras = [f"{field}.{key}" for key in sorted(observed.keys() - expected.keys())]
        return extras + [
            item
            for key, expected_value in expected.items()
            for item in mismatched_fields(expected_value, observed.get(key), f"{field}.{key}", tolerance)
        ]
    if isinstance(expected, list) and isinstance(observed, list) and len(expected) == len(observed):
        return [
            item
            for index, (expected_value, actual_value) in enumerate(zip(expected, observed))
            for item in mismatched_fields(expected_value, actual_value, f"{field}[{index}]", tolerance)
        ]
    if type(expected) is float and type(observed) in (int, float):
        # 先校验量纲的取值范围，再处理小数舍入误差。
        metrics = {part.split("[", 1)[0] for part in field.split(".")}
        # 被因果掩码排除的位置和未匹配的检测框用精确的零标识。
        if metrics & {"weights", "matched_iou"} and expected == 0 and observed != 0:
            return [field]
        # 命中框即使在舍入容差内也不能跌破 IoU 匹配门槛。
        if "matched_iou" in metrics and 0 < observed < 0.5:
            return [field]
        if metrics & UNIT_INTERVAL and not 0 <= observed <= 1:
            return [field]
        if expected - tolerance <= observed <= expected + tolerance:
            return []
    if type(expected) is type(observed) and expected == observed:
        return []
    return [field]


def cluster_members(assignments):
    if not isinstance(assignments, list):
        return None

    groups = defaultdict(list)
    for item in assignments:
        if not isinstance(item, dict):
            return None
        cluster = item.get("cluster")
        sample_id = item.get("sample_id")
        if type(cluster) is not int or not isinstance(sample_id, str):
            return None
        groups[cluster].append(sample_id)
    return sorted(sorted(group) for group in groups.values())


def evaluate_file(directory, filename, rule):
    result, error = read_result(directory / filename)
    if error:
        return {"file": filename, "status": "failed", "reason": error}

    fields = rule["fields"]
    tolerance = rule.get("tolerance", 0.0001)
    if rule.get("allow_axis_flip"):
        # PCA 的轴可以反向，此时每个样本的投影分数也必须同时反向。
        flipped = [-value for value in fields["axis"]]
        if not mismatched_fields(flipped, result.get("axis"), "axis", tolerance):
            fields = {
                **fields,
                "axis": flipped,
                "reconstructions": [
                    {**row, "score": -row["score"]} for row in fields["reconstructions"]
                ],
            }
    differences = [
        item
        for key, expected in fields.items()
        for item in mismatched_fields(expected, result.get(key), key, tolerance)
    ]
    if "groups" in rule and cluster_members(result.get("assignments")) != sorted(rule["groups"]):
        differences.append("assignments")
    if differences:
        return {"file": filename, "status": "failed", "reason": "mismatch", "fields": differences}
    return {"file": filename, "status": "passed"}


def main():
    rules = json.loads(RULES_PATH.read_text(encoding="utf-8"))
    parser = argparse.ArgumentParser(description="检查 AI 教学实验提交的 JSON 结果")
    parser.add_argument("case", choices=rules, help="实验目录名")
    parser.add_argument("--submission-dir", type=Path, default=Path("/submission"), help="提交目录")
    args = parser.parse_args()

    checks = [
        evaluate_file(args.submission_dir, filename, rule)
        for filename, rule in rules[args.case].items()
    ]
    passed = all(check["status"] == "passed" for check in checks)
    report = {"case": args.case, "status": "passed" if passed else "failed", "files": checks}
    print(json.dumps(report, ensure_ascii=False, indent=2))
    return 0 if passed else 1


if __name__ == "__main__":
    raise SystemExit(main())
