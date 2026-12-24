import argparse
import csv
import json
from collections import defaultdict
from pathlib import Path
from statistics import mean


DATA = Path(__file__).with_name("data") / "progress.csv"


def inspect(rows):
    if not rows:
        raise ValueError("缺少名单")
    attempts = set()
    for row in rows:
        key = (row["group"], row["learner"], int(row["attempt"]))
        if not all(key[:2]) or key in attempts or key[2] < 0:
            raise ValueError("班级、学员或提交序号无效")
        attempts.add(key)
        if key[2] == 0:
            if row["score"] != "":
                raise ValueError("未提交记录应留空")
        elif not 0 <= int(row["score"]) <= 100:
            raise ValueError("分数超出范围")
    return len(rows) - len({key[:2] for key in attempts})


def latest(rows):
    chosen = {}
    for row in rows:
        key = (row["group"], row["learner"])
        if key not in chosen or int(row["attempt"]) > int(chosen[key]["attempt"]):
            chosen[key] = row
    return list(chosen.values())


def summarize(rows):
    groups = defaultdict(list)
    for row in rows:
        groups[row["group"]].append(row["score"])
    result = {}
    for group, values in sorted(groups.items()):
        scores = [int(v) for v in values if v != ""]
        result[group] = {"enrolled": len(values), "submitted": len(scores),
                         "mean_score": round(mean(scores), 2) if scores else None}
    return result


def plan(state):
    if "duplicates" not in state:
        return "inspect"
    if state["duplicates"] and "latest" not in state:
        return "latest"
    if "summary" not in state:
        return "summarize"
    return "recommend"


def run(rows, budget):
    state, trace = {}, []
    for _ in range(budget):
        tool = plan(state)
        trace.append(tool)
        if tool == "inspect":
            state["duplicates"] = inspect(rows)
        elif tool == "latest":
            rows = latest(rows)
            state["latest"] = len(rows)
        elif tool == "summarize":
            state["summary"] = summarize(rows)
        else:
            rates = {g: v["submitted"] / v["enrolled"] for g, v in state["summary"].items()}
            lowest = min(rates.values())
            state["priority"] = [g for g in rates if rates[g] == lowest and lowest < 1]
            return {"status": "complete", "trace": trace, "state": state}
    return {"status": "budget_exhausted", "trace": trace, "state": state, "next": plan(state)}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description="用规则规划工具调用并分析模拟提交记录")
    parser.add_argument("--budget", type=int, choices=(1, 2, 3, 4), default=4)
    args = parser.parse_args()
    with DATA.open(encoding="utf-8-sig", newline="") as source:
        print(json.dumps(run(list(csv.DictReader(source)), args.budget), indent=2))
