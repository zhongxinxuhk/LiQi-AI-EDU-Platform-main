import argparse
import json
import random
from collections import Counter
from math import dist
from statistics import mean, pstdev


LABELS = ("type-a", "type-b")


def split_samples(seed):
    rng = random.Random(seed)
    train = []
    test = []

    for label, mean_width, mean_height in zip(LABELS, (4.4, 6.0), (90.0, 122.0)):
        samples = [
            ((rng.gauss(mean_width, 0.9), rng.gauss(mean_height, 24.0)), label)
            for _ in range(100)
        ]
        rng.shuffle(samples)
        train.extend(samples[:80])
        test.extend(samples[80:])

    return train, test


def fit_standardization(train):
    feature_columns = zip(*(features for features, _ in train))
    return [(mean(column), pstdev(column) or 1.0) for column in feature_columns]


def standardize(features, parameters):
    return tuple((value - center) / scale for value, (center, scale) in zip(features, parameters))


def predict(train, sample, neighbors):
    nearest = sorted(train, key=lambda entry: dist(entry[0], sample))[:neighbors]
    votes = Counter(label for _, label in nearest)
    return votes.most_common(1)[0][0]


def evaluate(seed, neighbors, use_standardization):
    train, test = split_samples(seed)
    baseline_label = Counter(label for _, label in train).most_common(1)[0][0]

    if use_standardization:
        parameters = fit_standardization(train)
        train = [(standardize(features, parameters), label) for features, label in train]
        test = [(standardize(features, parameters), label) for features, label in test]

    confusion = {actual: {predicted: 0 for predicted in LABELS} for actual in LABELS}
    for features, actual in test:
        predicted = predict(train, features, neighbors)
        confusion[actual][predicted] += 1

    return {
        "seed": seed,
        "k": neighbors,
        "standardized": use_standardization,
        "train_size": len(train),
        "test_size": len(test),
        "baseline_accuracy": sum(label == baseline_label for _, label in test) / len(test),
        "accuracy": sum(confusion[label][label] for label in LABELS) / len(test),
        "confusion_matrix": confusion,
    }


def main():
    parser = argparse.ArgumentParser(description="使用 KNN 对两类模拟样本分类")
    parser.add_argument("--seed", type=int, default=42, help="生成数据和抽样的随机种子")
    parser.add_argument("--k", type=int, choices=(1, 3, 5, 7), default=5, help="邻居数量")
    parser.add_argument("--no-standardize", action="store_true", help="跳过特征标准化，作为对照")
    args = parser.parse_args()

    result = evaluate(args.seed, args.k, not args.no_standardize)
    print(json.dumps(result, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
