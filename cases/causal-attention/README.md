# 实验十　下一个词能改变现在的输出吗？

建议用时 40 分钟。先看 [case.py](case.py) 中的四个位置“我、在、学、AI”。它们各有一个手工指定的二维向量。这里用同一组向量做查询 Q、键 K 和值 V，便于手算单头缩放点积注意力。没有训练语言模型。

在仓库根目录运行两种设置，分别保存标准输出。

```powershell
docker build --build-arg CASE=causal-attention -t lqedu-case-causal-attention ./cases
docker run --rm --network none --read-only lqedu-case-causal-attention | Out-File -Encoding utf8 causal.json
docker run --rm --network none --read-only lqedu-case-causal-attention --bidirectional | Out-File -Encoding utf8 full.json
```

1. 选第二个位置“在”。把查询向量与每个可见键做点积，再除以 √2。因果模式只能看到前两个位置，分数是 0 和 1/√2。
2. 对可见分数做 softmax。为避免指数溢出，程序先给每个分数减去同一个最大值。核对 `weights[1]` 的前两项约为 0.330238、0.669762，后两项为零。把被遮挡位置的分数直接改成零再做 softmax 会怎样？
3. 用权重对值向量求加权和，核对 `outputs[1]`。双向模式可见全部位置，第二个输出变成约 [1, 0.858844]。最后一个位置在两种模式下都能看到全部输入。
4. 先预测把最后一个向量改为 [0, 0] 会影响哪些行。可在副本中验证，或从两组权重推导。考虑权重归一化后其他位置的变化。

提交原始向量对应的 `causal.json`、`full.json` 和 [report.md](../assessment/report-template.md)。写出第二行的手算过程，说明训练自回归模型时为何需要遮挡未来位置。见[评测说明](../assessment/)。
