# 实验八　校园工单文本分类

去掉主题词后，分类还可靠吗？建议用时 45 分钟。

[工单](data/tickets.csv)已用空格分词。前 8 条训练，后 8 条测试。按训练词频建立多项式朴素贝叶斯分类器。每个词的条件概率用（类内词频 + 1）除以（该类总词数 + 词表大小）。比较对数先验与各词对数概率之和，未见词忽略，同分取课程类。

先在完整测试文本上评估，再只从测试文本中去掉“课程”和“实验”。两次保持训练样本和标签不变。

从仓库根目录运行，按顺序保存两次输出。

```sh
docker build --build-arg CASE=text-classification -t lqedu-case-text-classification ./cases
docker run --rm --network none --read-only lqedu-case-text-classification
docker run --rm --network none --read-only lqedu-case-text-classification --mask-topic
```

按 CSV 测试行顺序核对 predictions。每类 F1 等于两倍正确命中数除以实际数与预测数之和。取两类 F1 的算术平均，遮词后应从 1 降到约 0.619。找出变成相同文本的两条工单。解释为何显式主题词会让这一小批样本看起来特别容易。

提交`full.json`（`默认参数`）、`masked.json`（`--mask-topic`）和 [report.md](../assessment/report-template.md)。根据两类的混淆计数手算宏平均 F1，找出一个受主题词影响的样本。详见[评测说明](../assessment/)。
