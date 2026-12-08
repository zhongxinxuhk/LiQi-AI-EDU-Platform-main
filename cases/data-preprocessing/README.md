# 实验一：清洗传感器读数

适合 AI 入门，建议用时 25 分钟。数据是手工构造的 11 条模拟读数，学习目标是识别缺失值、异常值和重复记录，并能解释清洗规则对结果的影响。

从仓库根目录运行：

```sh
docker build --build-arg CASE=data-preprocessing -t lqedu-case-data-preprocessing ./cases
docker run --rm --network none --read-only lqedu-case-data-preprocessing
```

1. 打开 `data/sensors.csv`，标出缺失温度、重复设备编号和异常读数。
2. 阅读 `case.py` 的规则。设备编号为空、温度无法解析、温度非有限数、低于 -40 °C 或高于 85 °C 的记录都记为无效。温度为空的记录可以保留。每个设备保留第一条未被判定为无效的记录。
3. 从去重后仍有温度的记录计算中位数，用它填补空白。运行案例，对照 JSON 的总数、各类计数和清洗结果。
4. 把 `D01` 的第二条读数移到第一条前面，重新构建并运行，对比保留的读数和填充值。

原始数据应得到 **11 条输入、4 条无效、1 条重复、6 条保留**。填补 2 条，填充值为 **26.5 °C**。`filled` 的记录已经包含在 `retained` 里。

提交原始和修改后的 `original.json`、`reordered.json`，并解释重复记录的顺序改变后为什么可能影响中位数。如果这批数据后续用于模型训练，就先划分训练集和测试集，再用训练集的中位数拟合填补规则。文件提交和检查见[评测说明](../assessment/)。
