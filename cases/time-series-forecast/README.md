# 实验六：预测教学楼明天的用电量

明天是周一。如果直接用周日的读数做预测，可能错多少？这项 130 分钟的综合实验对应“数据挖掘”中的时序数据预测。你将从 42 天的模拟用电量构造滑动窗口，用验证周选择特征，再用最后一周检验预测。建议先完成[线性回归](../linear-regression/)。

## 观察数据，划分时间段（25 分钟）

查看 [energy.csv](data/energy.csv)，每行是连续一天的用电量，单位为 kWh。按周排列前 28 天，找出一周中用电较少的两天，记录每周一的变化。先写下你对“昨天”和“上周同一天”两个特征的判断。

| 时间 | 用途 |
| --- | --- |
| 3 月 2 日至 8 日 | 为第一条训练样本提供 7 天历史 |
| 3 月 9 日至 29 日 | 训练两条回归直线，各有 21 个窗口 |
| 3 月 30 日至 4 月 5 日 | 按平均绝对误差（MAE）选择滞后天数 |
| 4 月 6 日至 12 日 | 只用于最终评估 |

## 构造特征，比较模型（45 分钟）

预测某天时，先求之前 7 天的平均用电量 `m`。把昨天或上周同一天的读数减去 `m` 得到特征 `x`，把当天读数减去 `m` 作为训练目标。回归直线学到的是偏离周均值的程度。预测时加回 `m`，即 `预测值 = m + 截距 + 斜率 × x`。

1. 用 3 月 2 日至 8 日的数据手算 3 月 9 日的 `m` 和两种 `x`。对照 [case.py](case.py) 的 `fit` 函数，确认当天的读数只出现在训练目标中。
2. 在仓库根目录构建镜像并生成验证结果。以下命令使用 PowerShell，输出可直接交给[离线评测](../assessment/)。

```powershell
docker build --build-arg CASE=time-series-forecast -t lqedu-case-time-series-forecast ./cases
New-Item -ItemType Directory -Path forecast-submission -Force | Out-Null
docker run --rm --network none --read-only lqedu-case-time-series-forecast --stage validation |
  Out-File -Encoding utf8 forecast-submission/validation.json
```

3. 阅读 `mae_kwh_by_lag`，先在报告里写下你选的滞后天数和理由。程序按未舍入的 MAE 选最小值，完全相同时选 1 天。

## 在最后一周逐日预测（40 分钟）

```powershell
docker run --rm --network none --read-only lqedu-case-time-series-forecast --stage test |
  Out-File -Encoding utf8 forecast-submission/test.json
```

程序重算验证结果，固定胜出的滞后天数，合并训练周和验证周的 28 个窗口重新拟合。每天先预测，再把当天的实际读数加入下一天的窗口。整个测试周的回归参数保持不变。这里模拟每天获得新读数后预测明天，一次性预测未来七天时无法使用这些新读数。

按 `实际值 − 预测值` 核对每天的残差，取绝对值后求平均。对照模型和“直接沿用昨天读数”的基线。原始数据上两者的测试 MAE 分别约为 **6.1541 kWh** 和 **24.1429 kWh**。哪一天贡献了最大的绝对误差？仅凭这份数据能确认原因吗？

做一次时间顺序检查。将 CSV 复制到仓库根目录并把副本中 4 月 8 日的读数从 151 改为 121，保留原始提交文件。

```powershell
(Get-Content cases/time-series-forecast/data/energy.csv) -replace '^2026-04-08,151$', '2026-04-08,121' |
  Set-Content -Encoding ascii forecast-check.csv
docker run --rm --network none --read-only --mount "type=bind,source=${PWD}/forecast-check.csv,target=/check.csv,readonly" lqedu-case-time-series-forecast --stage test --input /check.csv
```

对比两次的 `predicted_kwh`。4 月 8 日及之前的预测应保持一致，4 月 9 日才可能受新读数影响。解释为什么 4 月 8 日的残差会立刻变化。

## 提交报告（20 分钟）

提交原始数据的 `validation.json`、`test.json` 和 [report.md](../assessment/report-template.md)。附上第一个窗口的手算结果、验证周选参依据和最大误差日期。用两次运行的数据说明预测时可以使用哪些读数，并提出一种能帮助解释异常的额外数据。
