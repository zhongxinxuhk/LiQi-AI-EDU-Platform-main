# 实验十五　模型漂移与告警

连续窗口能过滤哪次短暂波动？建议用时 50 分钟。

[监控记录](data/windows.csv)中，每行是一个固定长度的观测窗口。`low`、`medium`、`high` 是输入特征落入三个固定区间的样本数，`correct` 是标签回传后核对正确的样本数。数据来自手工模拟，未连接监控服务。

从仓库根目录用 PowerShell 运行。

```powershell
docker build --build-arg CASE=drift-monitor -t lqedu-case-drift-monitor ./cases
docker run --rm --network none --read-only lqedu-case-drift-monitor --patience 1 | Out-File -Encoding utf8 immediate.json
docker run --rm --network none --read-only lqedu-case-drift-monitor --patience 2 | Out-File -Encoding utf8 sustained.json
```

1. 分别把基线和当前窗口的三个计数转换成比例。三个比例差的绝对值之和除以 2，得到总变差距离。达到 0.20 计为输入分布发生明显变化。准确率比基线低至少 10 个百分点时，另记一次性能下降。阈值为课堂设定。
2. 两项指标独立计数。首次达到指定连续窗口数时，在 `alerts` 记录一条告警。持续异常只保留在 `active` 中，恢复时该指标的计数归零。分别追踪 W2、W4、W5 和 W6。
3. W7 的输入分布已接近基线，准确率却仍然偏低。为什么只看输入分布会漏掉这个问题？判断连续窗口策略节省了多少次告警，又让哪些告警推迟了一个窗口。
4. 写一段值班记录，区分已经观察到的现象与待验证的原因。列出下一步要检查的数据，例如分组正确率和标签回传完整性。分布变化本身不能证明模型退化。

### 提交

提交 `immediate.json`、`sustained.json` 和 [report.md](../assessment/report-template.md)。手算 W4 的分布变化，标出首次告警和恢复窗口。检查方式见[评测说明](../assessment/)。
