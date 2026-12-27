# 实验十七：训练像素分割阈值

计算机视觉 · L2 应用 · 50 分钟。先修：灰度、二值掩码与交并比。

在训练图上拟合一个参数，再到另一张图上评估。观察前景 IoU 提升时哪一个像素反而被漏掉。这是阈值模型，不是神经网络。

[两张模拟图块](data/tiles.json) 各有 4 行 5 列，`pixels` 为 0 至 255 的灰度整数，`mask` 的 `#` 是前景，`.` 是背景。无缺失值。只用 `train` 选阈值，`test` 的标注只用于评价。

## 运行

从仓库根目录用 PowerShell 执行。使用 Docker Linux 容器、CPU、Python 3.12 标准库。构建完成后可断网运行。

```powershell
docker build --build-arg CASE=pixel-segmentation -t lqedu-case-pixel-segmentation ./cases
docker run --rm --network none --read-only lqedu-case-pixel-segmentation --model fixed | Out-File -Encoding utf8 fixed.json
docker run --rm --network none --read-only lqedu-case-pixel-segmentation --model fitted | Out-File -Encoding utf8 fitted.json
```

## 实验步骤

1. 固定阈值为 128。灰度大于或等于阈值就预测为前景。把 `prediction` 逐行与测试标注并排，标记真阳性 TP、误报 FP、漏报 FN 和真阴性 TN。四项总数应该是 20。
2. 训练时逐个尝试训练图中不同的灰度值，以前景 IoU 最大为准，并列时取较大阈值。前景 IoU = TP / (TP + FP + FN)；预测和标注均为空时约定为 1。根据最亮背景和最暗前景解释选择结果。
3. 核对 `train_iou`、`test_iou` 与测试集 `counts`。定位测试图上灰度为 142 和 171 的像素。哪个属于目标？为什么仅靠调高一个阈值不能同时改对它们？

**排错**：训练图只有一类时无法完成本实验。若手算 IoU 偏高，检查是否把大量背景 TN 也算进了分子。

## 提交与评分

提交 `fixed.json`、`fitted.json` 和 [report.md](../assessment/report-template.md)。复核重点：两份结果、并排的预测和标注、测试集混淆计数及两处误判分析。详见[评测说明](../assessment/)。
