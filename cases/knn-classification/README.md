# 实验二：KNN 分类与模型评估

适合 AI 入门，建议用时 35 分钟。程序用固定随机种子生成 200 条模拟样本。每条记录有宽度、长度和类别，两类样本的特征分布有重叠，两个特征的取值尺度不同。

从仓库根目录运行：

```sh
docker build --build-arg CASE=knn-classification -t lqedu-case-knn-classification ./cases
docker run --rm --network none --read-only lqedu-case-knn-classification
docker run --rm --network none --read-only lqedu-case-knn-classification --no-standardize
```

1. 查看每个类别如何分出 80 条训练记录和 20 条测试记录。程序先用训练集计算各特征的均值和标准差，再用同一组统计量变换两个数据集。
2. 用欧氏距离找出 5 个最近的训练样本，用多数投票预测类别。读取 JSON 中的准确率和混淆矩阵。混淆矩阵的行是真实类别，列是预测类别。
3. 比较默认结果和 `--no-standardize` 的结果，再选 `--k 1` 或 `--k 7` 做一次对照。保持种子一致可以让各组结果使用相同样本。
4. 把 `type-b` 当正类。记正确判为 B 的数量为 TP，A 错判为 B 的数量为 FP，B 错判为 A 的数量为 FN。用 `TP / (TP + FN)` 算召回率，用 `2 × TP / (2 × TP + FP + FN)` 算 F1，比较两次默认邻居数量下的结果。把算式和你对误判变化的解释写进报告。

默认输出包含 160 条训练样本、40 条测试样本，混淆矩阵的四格加起来应等于 40。因为测试集两类各半，始终猜同一类的基准准确率是 50%。在默认种子和 `k=5` 下，参考结果为标准化后答对 32 条（80%），关闭标准化后答对 27 条（67.5%）。

在相同默认种子和 `k=5` 下提交 `standardized.json` 和 `unscaled.json`。说明特征尺度如何影响距离，并用混淆矩阵指出最常见的误判方向。用测试集比较配置仅用于本实验观察，正式选参数时应使用训练集内部的验证集或交叉验证，并留一份最终测试集。文件提交和检查见[评测说明](../assessment/)。
