# AI 入门实验提交与评测

本试点包提供已有四个 Docker 实验的结果文件约定、离线自动检查和教师复核要点。实验指导书在[案例总览](../README.md)中。自动检查针对指导书指定的模拟数据、输入改动和参数，教师结合学生说明评定其分析过程。

## 学生提交

为每个实验准备单独的提交目录。将容器标准输出保存为 UTF-8 JSON，另附一份 `report.md` 说明对照结果。修改数据的实验需要重新构建镜像再运行。不要把 Docker 构建日志写入 JSON。

| 实验 | JSON 文件和对应操作 | `report.md` 说明要点 |
| --- | --- | --- |
| `data-preprocessing` | `original.json` 使用原始数据。`reordered.json` 将 `D01` 的第二条读数移到第一条之前，其余记录顺序保持不变。 | 哪条记录被保留，中位数为什么变化，填补了哪些记录。 |
| `knn-classification` | `standardized.json` 用默认值 `--seed 42 --k 5`。`unscaled.json` 使用相同参数并加上 `--no-standardize`。 | 为什么标准化会改变最近邻，混淆矩阵中哪类误判最多。 |
| `linear-regression` | `original.json` 使用原始数据。`outlier.json` 将训练记录中 3 小时的耗电量改为 25 kWh。 | 原始斜率的含义，异常值如何改变斜率和测试误差。 |
| `kmeans-clustering` | 将 `--k 2`、`--k 3`、`--k 4` 的结果分别保存为 `k2.json`、`k3.json`、`k4.json`。 | 为什么三组更易解释，第四组是由哪个原有簇拆出的。 |

例如，按实验指导书完成构建后，使用 PowerShell 保存一份结果。其余结果采用表内指定的文件名。

```powershell
New-Item -ItemType Directory -Path case-submission -Force | Out-Null
docker run --rm --network none --read-only lqedu-case-data-preprocessing |
  Out-File -Encoding utf8 case-submission/original.json
```

## 教师运行检查

从仓库根目录构建评测镜像。把示例中的 `case-submission` 和实验目录名替换成当前提交目录和对应实验名。

```sh
docker build --build-arg CASE=assessment -t lqedu-case-assessment ./cases
docker run --rm --network none --read-only --mount "type=bind,source=${PWD}/case-submission,target=/submission,readonly" lqedu-case-assessment data-preprocessing
```

输出为逐文件 JSON 报告。全部通过时退出码为 `0`，缺文件、无效 JSON 或字段不符时为 `1`。失败项会标出文件和字段路径，比如 `model_metrics.mae_kwh`。单文件上限为 64 KiB，参考值的小数容差为 0.0001。K-means 按簇成员核对，同一分组使用不同编号时仍能通过。评测容器只读取提交的 JSON。

教师再按表格右列检查 `report.md`。试教时可记录每个实验的完成率、常见错项和学生解释中的误解，用于调整指导书和评分规则。
