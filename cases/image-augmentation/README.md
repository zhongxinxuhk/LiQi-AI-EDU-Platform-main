# 实验十六：图像增强与标注同步

计算机视觉 · L1 验证 · 35 分钟。先修：Python 列表与坐标。

水平翻转一张灰度图。用掩码独立检查标注框是否对齐，计算只翻转图像却沿用旧框的误差。

[模拟图块](data/tile.json) 的 `pixels` 为 4 行 7 列的灰度整数（0 至 255），`mask` 每行用 `#` 表示目标、`.` 表示背景。原点在左上角，x 向右、y 向下，像素从 0 编号。`box` 为紧贴目标的 [左, 上, 右, 下]，含左上、不含右下。输入没有缺失值。

## 运行

从仓库根目录用 PowerShell 执行。使用 Docker Linux 容器、CPU、Python 3.12 标准库。构建完成后可断网运行。

```powershell
docker build --build-arg CASE=image-augmentation -t lqedu-case-image-augmentation ./cases
docker run --rm --network none --read-only lqedu-case-image-augmentation --mode original | Out-File -Encoding utf8 original.json
docker run --rm --network none --read-only lqedu-case-image-augmentation --mode flip | Out-File -Encoding utf8 flip.json
```

## 实验步骤

1. 对照原图的第二行，找到灰度为 192 的像素，预测它的新列号。宽度为 W 时，像素 x 映射到 W−1−x，但边界 x 映射到 W−x。分别解释为什么。
2. 逐行画出翻转前后的 `mask`。从所有目标像素的极值推导新框，再核对 `box`。程序在变换前后分别检查框与掩码是否一致。
3. `original_box_iou` 衡量旧框和当前框的交集面积除以并集面积，不是目标像素占比。手算两个框的面积、交集和并集。若只翻转图片，训练标签会指向哪里？

**排错**：右边界看似比最后一个目标像素多 1 是正常现象。若提示输入框不贴合掩码，检查是否错用了闭区间。

## 提交与评分

提交 `original.json`、`flip.json` 和 [report.md](../assessment/report-template.md)。复核重点：两份结果、翻转前后掩码、坐标推导及旧框 IoU 手算。详见[评测说明](../assessment/)。
