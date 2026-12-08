# 实验四：用 K-means 对数据分组

本实验使用 15 条手工构造的二维样本，数据没有类别标签。学习目标是理解 K-means 怎样反复分配样本和更新中心，并通过不同的 `k` 值观察分组变化。建议用时 35 分钟。

从仓库根目录运行：

```sh
docker build --build-arg CASE=kmeans-clustering -t lqedu-case-kmeans-clustering ./cases
docker run --rm --network none --read-only lqedu-case-kmeans-clustering
docker run --rm --network none --read-only lqedu-case-kmeans-clustering --k 2
docker run --rm --network none --read-only lqedu-case-kmeans-clustering --k 4
```

1. 查看 `data/measurements.csv`，把两个特征当作平面上的坐标，先目测可能有几组。
2. 阅读 `initial_centers`。程序从第一条样本开始，每次选择到已有中心的最短距离最大的样本作为新中心。
3. 每轮先把各样本划到最近的中心，再用簇内样本坐标的均值更新中心，直到各点的分组保持稳定。核对 `clusters` 和 `assignments`，找出每个簇的成员。
4. 分别用 `k=2`、`k=3`、`k=4` 运行。比较分组和 `inertia`，即所有样本到所属中心的平方距离之和。观察 `k` 增大时，一组样本是否被继续拆开。

默认 `k=3` 会得到每组 5 条记录，`inertia` 为 **4.328**。增加到 `k=4` 时，其中一组被分成 3 条和 2 条，其余两组各保留 5 条。簇编号取决于初始中心顺序，比较时以成员为准。

提交三次运行的 `k2.json`、`k3.json`、`k4.json`，解释这批数据为什么适合分成三组。比较 `inertia` 时，同时说明多分一组会怎样改变各组的解释。文件提交和检查见[评测说明](../assessment/)。
