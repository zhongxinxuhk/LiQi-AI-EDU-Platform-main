import argparse
import csv
import json
from collections import Counter
from math import log
from pathlib import Path


DATA = Path(__file__).with_name("data") / "tickets.csv"
LABELS = ("课程", "实验")


def evaluate(mask_topic):
    with DATA.open(encoding="utf-8-sig", newline="") as source:
        rows = list(csv.DictReader(source))
    counts = {label: Counter() for label in LABELS}
    documents = Counter()
    test = []
    for row in rows:
        label, words = row["label"], row["text"].split()
        if label not in LABELS or row["split"] not in ("train", "test"):
            raise ValueError("请检查标签和数据划分")
        if row["split"] == "train":
            counts[label].update(words)
            documents[label] += 1
        else:
            test.append(words)
    if set(documents) != set(LABELS) or not test:
        raise ValueError("两类都需要训练文本，并且要有测试文本")
    vocabulary = set().union(*counts.values())

    def score(label, words):
        # 多项式朴素贝叶斯，加一平滑。未出现在训练词表中的词不参与计算。
        denominator = sum(counts[label].values()) + len(vocabulary)
        prior = documents[label] / sum(documents.values())
        return log(prior) + sum(log((counts[label][word] + 1) / denominator)
                                for word in words if word in vocabulary)

    predictions = []
    for words in test:
        if mask_topic:
            words = [word for word in words if word not in LABELS]
        predictions.append(max(LABELS, key=lambda label: score(label, words)))

    truth = [row["label"] for row in rows if row["split"] == "test"]
    f1 = {}
    for label in LABELS:
        hits = sum(actual == predicted == label for actual, predicted in zip(truth, predictions))
        total = truth.count(label) + predictions.count(label)
        f1[label] = 2 * hits / total if total else 0.0
    return {"mask_topic": mask_topic, "vocabulary_size": len(vocabulary),
            "predictions": predictions, "f1": {k: round(v, 4) for k, v in f1.items()},
            "macro_f1": round(sum(f1.values()) / len(LABELS), 4)}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description="用分词后的工单预测受理类别")
    parser.add_argument("--mask-topic", action="store_true", help="隐藏测试文本中的课程和实验两词")
    print(json.dumps(evaluate(parser.parse_args().mask_topic), ensure_ascii=False, indent=2))
