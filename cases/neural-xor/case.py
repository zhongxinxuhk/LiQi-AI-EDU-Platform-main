import argparse
import json
from math import exp, log


SAMPLES = [(0, 0, 0), (0, 1, 1), (1, 0, 1), (1, 1, 0)]


def sigmoid(z):
    return 1 / (1 + exp(-z))


def neuron(weights, x, y):
    return sigmoid(weights[0] * x + weights[1] * y + weights[2])


def train(epochs):
    # 两个隐藏节点和一个输出节点。每行依次为两个权重和偏置。
    weights = [[0.8, 0.6, -0.2], [-0.5, -0.9, 0.9], [0.4, -0.2, 0.1]]
    history = []
    for epoch in range(epochs + 1):
        gradients = [[0.0] * 3 for _ in weights]
        loss, probabilities = 0.0, []
        for x, y, label in SAMPLES:
            h1 = neuron(weights[0], x, y)
            h2 = neuron(weights[1], x, y)
            p = neuron(weights[2], h1, h2)
            probabilities.append(p)
            loss -= log(p if label else 1 - p)

            # 二元交叉熵对输出层线性输入的导数为 p - label。
            error = p - label
            for j, h in enumerate((h1, h2)):
                delta = error * weights[2][j] * h * (1 - h)
                for i, value in enumerate((x, y, 1)):
                    gradients[j][i] += delta * value
            for i, value in enumerate((h1, h2, 1)):
                gradients[2][i] += error * value

        labels = [int(p >= 0.5) for p in probabilities]
        if epoch in (0, 20, 200, epochs):
            correct = sum(pred == row[2] for pred, row in zip(labels, SAMPLES))
            history.append({"epoch": epoch, "loss": round(loss / len(SAMPLES), 6),
                            "accuracy": correct / len(SAMPLES)})
        if epoch == epochs:
            break
        for row, gradient in zip(weights, gradients):
            for i, value in enumerate(gradient):
                row[i] -= value / len(SAMPLES)

    return {"history": history, "probabilities": [round(p, 6) for p in probabilities],
            "predictions": labels}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description="用两个隐藏节点学习异或")
    parser.add_argument("--epochs", type=int, choices=(20, 200, 2000), default=2000)
    print(json.dumps(train(parser.parse_args().epochs), indent=2))
