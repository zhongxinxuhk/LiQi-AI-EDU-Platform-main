# 实验五　用 PCA 把包裹的两个特征压缩成一个数

仓库给每个包裹记录了体积和质量。如果每件只能保存一个数，之后还能多准确地还原这两项测量值？本实验用 [8 个模拟包裹](data/parcels.csv)练习主成分分析（PCA），观察计量单位对降维结果的影响。建议用时 35 分钟。

从仓库根目录构建一次镜像。两次运行使用同一份数据，依次保存为 `standardized.json` 和 `centered.json`。

```sh
docker build --build-arg CASE=pca-reduction -t lqedu-case-pca-reduction ./cases
docker run --rm --network none --read-only lqedu-case-pca-reduction
docker run --rm --network none --read-only lqedu-case-pca-reduction --no-standardize
```

1. 先看 CSV。全体包裹的平均体积是 4 L，平均质量是 1000 g。两次运行都会将各列减去均值，默认运行还会将各列除以各自的总体标准差。猜猜只做中心化时，哪一列会主导投影方向。
2. 查看 `axis`。第一主成分是投影后方差最大的方向。设处理后的坐标为 `(x, y)`，轴的单位向量为 `(u, v)`，则每个包裹仅保留 `score = x*u + y*v`。所有包裹共享均值、缩放系数和轴向。
3. 用 `(score*u, score*v)` 还原投影点，再逆转缩放和中心化。核对 `reconstructions` 中的估计值。默认运行时，P02 和 P03 的体积相差 2 L，质量相差 200 g，却都还原为 2 L、800 g。试着算出它们的投影分数，解释丢掉了什么信息。
4. 比较 `explained_variance_ratio` 和 `rmse`。前者衡量在各自处理后的坐标系中保留的方差比例，后者衡量原单位下各列的均方根误差。两组的方差比例分母不同，比较还原效果时应看同一特征的误差。

默认运行保留 **85%** 的方差，体积误差约 **0.87 L**。只中心化时保留约 **99.995%**，体积误差却升至 **1.60 L**。若换用另一个 PCA 实现，方向和投影分数可能同时变号，重建值仍相同。

提交两份 JSON 和 `report.md`。报告中写出 P02、P03 的计算过程，结合两列误差解释为何只中心化时体积还原更差，并说明优先估算包裹体积时会选哪种处理。提交格式见[评测说明](../assessment/)。
