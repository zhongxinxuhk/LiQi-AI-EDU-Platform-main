# 实验十八：板材缺陷质检

计算机视觉 · L3 综合 · 65 分钟。先修：二值分割、标注框与 IoU。

为模拟质检线比较两项规则：保留所有候选，或过滤单像素候选。分别统计定位错误和整板误判，说明何时需要人工复检。

[五块模拟板材](data/panels.json) 的 `id` 为 A 至 E，`mask` 是已分割的候选区域（`#` 为候选、`.` 为背景），不是标准答案。`truth` 是人工模拟的缺陷框列表，空列表表示合格品。框沿用实验十六的左上含、右下不含约定。无缺失值。本例用独立数据，无需运行前一实验。

## 运行

从仓库根目录用 PowerShell 执行。使用 Docker Linux 容器、CPU、Python 3.12 标准库。构建完成后可断网运行。

```powershell
docker build --build-arg CASE=defect-inspection -t lqedu-case-defect-inspection ./cases
docker run --rm --network none --read-only lqedu-case-defect-inspection --min-area 1 | Out-File -Encoding utf8 raw.json
docker run --rm --network none --read-only lqedu-case-defect-inspection --min-area 2 | Out-File -Encoding utf8 filtered.json
```

## 实验步骤

1. 从左上起逐行扫描，只把上下左右相邻的候选像素连成一块。面积按像素个数计，不按外接框面积计。画出 A 的两个候选框，并核对筛选后的 `mask` 和 `boxes`。
2. 按扫描顺序将每个框配给剩余真值框中 IoU 最大者，并列取列表中首个。IoU ≥ 0.5 才算命中，且真值框只用一次。`matched_iou` 中 0 表示未匹配。手算 D 的 IoU，说明恰在边界时怎样判定。
3. 汇总所有板的命中 TP、多报 FP 和漏报 FN。计算精确率 TP/(TP+FP) 和召回率 TP/(TP+FN)，分母为 0 时本例记 0。对比两次结果。
4. 只要有框就拒收整板（`reject`）。列出合格却被拒收的 `false_rejects` 和有缺陷却放行的 `escapes`。若每误拒一块损失 1、每漏放一块损失 8，两项规则各损失多少？给出复检建议，说明五块模拟板不能代表量产质量。

**排错**：A 上的噪点是多报的框，不一定造成整板误拒。若两次的检出数量相同，检查是否误把 `truth` 当成了待检测掩码。

## 提交与评分

提交 `raw.json`、`filtered.json` 和 [report.md](../assessment/report-template.md)。复核重点：两份结果、A 的标注图、D 的匹配过程、两组框指标和整板损失对比。详见[评测说明](../assessment/)。
