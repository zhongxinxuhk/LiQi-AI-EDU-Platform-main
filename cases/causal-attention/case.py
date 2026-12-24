import argparse
import json
from math import exp, sqrt


# 简化为恒等映射，Q、K、V 共用一组二维向量。位置顺序为“我 / 在 / 学 / AI”。
VECTORS = [(1, 0), (0, 1), (1, 1), (2, 1)]


def attention(vectors, causal):
    weights, outputs = [], []
    for i, query in enumerate(vectors):
        visible = vectors[:i + 1] if causal else vectors
        scores = [sum(x * y for x, y in zip(query, key)) / sqrt(len(query)) for key in visible]
        peak = max(scores)
        values = [exp(score - peak) for score in scores]
        total = sum(values)
        row = [value / total for value in values]
        output = [sum(w * x for w, x in zip(row, column)) for column in zip(*visible)]
        weights.append([round(w, 6) for w in row] + [0.0] * (len(vectors) - len(row)))
        outputs.append([round(x, 6) for x in output])
    return {"causal": causal, "weights": weights, "outputs": outputs}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description="比较因果注意力与双向注意力")
    parser.add_argument("--bidirectional", action="store_true", help="允许查看后续位置")
    print(json.dumps(attention(VECTORS, not parser.parse_args().bidirectional), indent=2))
