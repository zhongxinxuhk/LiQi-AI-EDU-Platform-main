# 实验七　神经网络学习异或

多训练几轮能纠正哪一条预测？建议用时 40 分钟。

输入按 00、01、10、11 排列，只有两位不同时标签为 1。先试着画一条直线将两类分开，再读 [train](case.py)，找出两个隐藏节点和一个输出节点。

所有节点使用 sigmoid。每次对四个样本做前向计算，再由二元交叉熵的梯度反向更新权重，学习率为 1。初始权重固定，分别训练 20 轮和 2000 轮。

从仓库根目录运行，按顺序保存两次输出。

```sh
docker build --build-arg CASE=neural-xor -t lqedu-case-neural-xor ./cases
docker run --rm --network none --read-only lqedu-case-neural-xor --epochs 20
docker run --rm --network none --read-only lqedu-case-neural-xor --epochs 2000
```

用 0.5 作阈值，找出短训练唯一预测错误的输入。对照两份 history，说明为什么第 20 轮和第 200 轮准确率相同，损失却在下降。长训练答对 4 组，交叉熵约为 0.012。四组输入全用于训练，不能据此估计其他任务的泛化能力。

提交`short.json`（`--epochs 20`）、`long.json`（`--epochs 2000`）和 [report.md](../assessment/report-template.md)。对比 20 轮和 2000 轮的损失与训练准确率，解释训练集全对的局限。详见[评测说明](../assessment/)。
