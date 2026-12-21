# 实验三：用线性回归预测耗电量

本实验使用手工构造的 20 条设备运行记录。通过运行时长预测耗电量，学习如何拟合一条直线，并分别用平均绝对误差（MAE）和均方根误差（RMSE）评估预测结果。建议用时 30 分钟。

从仓库根目录运行：

```sh
docker build --build-arg CASE=linear-regression -t lqedu-case-linear-regression ./cases
docker run --rm --network none --read-only lqedu-case-linear-regression
```

1. 打开 `data/energy.csv`。以每第 4 条数据作为测试样本，剩余数据作为训练样本，核对输出中的 15 条训练样本和 5 条测试样本。
2. 阅读 `fit_line`。最小二乘法用训练数据求出斜率和截距，让预测值与实际值之间的平方误差之和最小。把结果写成 `耗电量 = 斜率 × 运行时长 + 截距`。
3. 用 `predictions` 中的实际值和预测值手算 MAE，并与固定预测训练集平均耗电量的基线比较。观察误差较大的一条记录对 RMSE 的影响。
4. 复制 CSV，保留原文件。在副本中把 3 小时的训练记录从 7.1 改为 25 kWh，其他行保持原样。从仓库根目录用 PowerShell 只读挂载副本并比较两次输出。

```powershell
$copy = New-TemporaryFile
Copy-Item cases/linear-regression/data/energy.csv $copy.FullName
$copy.FullName
# 先按上面的要求编辑临时目录中的副本并保存，再运行下行。
docker run --rm --network none --read-only --mount "type=bind,source=$($copy.FullName),target=/lab/data/energy.csv,readonly" lqedu-case-linear-regression
```

原始数据的参考结果为模型 MAE **0.3106 kWh**、RMSE **0.3660 kWh**，固定均值基线的 MAE 为 **6.5213 kWh**。修改训练记录后，测试 MAE 升至 **1.4514 kWh**。手算时允许输出四舍五入造成的小幅差异。

提交修改前后的 `original.json` 和 `outlier.json`，并用斜率解释模型估计设备每多运行 1 小时会多消耗多少电量。耗电量模型只用于这个模拟数据和实验设置。文件提交和检查见[评测说明](../assessment/)。
