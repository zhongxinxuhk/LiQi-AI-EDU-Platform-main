# AI 教学实验提交与评测

本试点包提供十五个 Docker 实验的结果文件约定、离线自动检查和教师复核要点。实验指导书在[案例总览](../README.md)中。自动检查针对指导书指定的模拟数据、输入改动和参数，教师结合学生说明评定其分析过程。

## 学生提交

为每个实验准备单独的提交目录。将容器标准输出保存为 UTF-8 JSON，另附一份 [report.md](report-template.md) 说明对照结果。修改数据时只读挂载副本，保留原始 CSV。JSON 的字段名不能重复，数值必须有限。不要把 Docker 构建日志写入 JSON。

| 实验 | JSON 文件和对应操作 | `report.md` 说明要点 |
| --- | --- | --- |
| `data-preprocessing` | `original.json` 使用原始数据。`reordered.json` 将 `D01` 的第二条读数移到第一条之前，其余记录顺序保持不变。 | 哪条记录被保留，中位数为什么变化，填补了哪些记录。 |
| `knn-classification` | `standardized.json` 用默认值 `--seed 42 --k 5`。`unscaled.json` 使用相同参数并加上 `--no-standardize`。 | 标准化怎样影响最近邻，哪类误判最多，能否由混淆矩阵算出 B 类召回率和 F1。 |
| `linear-regression` | `original.json` 使用原始数据。`outlier.json` 将训练记录中 3 小时的耗电量改为 25 kWh。 | 原始斜率的含义，异常值如何改变斜率和测试误差。 |
| `kmeans-clustering` | 将 `--k 2`、`--k 3`、`--k 4` 的结果分别保存为 `k2.json`、`k3.json`、`k4.json`。 | 为什么三组更易解释，第四组是由哪个原有簇拆出的。 |
| `pca-reduction` | `standardized.json` 使用默认值。`centered.json` 使用 `--no-standardize`。 | 手算 P02 和 P03 的投影，解释方差保留比例和体积还原误差为何同时升高。 |
| `time-series-forecast` | `validation.json` 使用 `--stage validation`。`test.json` 使用 `--stage test`。两份都用原始 CSV。 | 核对首个窗口、选择滞后天数的依据、最大误差日期，以及调低 4 月 8 日读数后的预测变化。 |
| `neural-xor` | `short.json`（`--epochs 20`）、`long.json`（`--epochs 2000`） | 对比 20 轮和 2000 轮的损失与训练准确率，解释训练集全对的局限。 |
| `text-classification` | `full.json`（`默认参数`）、`masked.json`（`--mask-topic`） | 根据两类的混淆计数手算宏平均 F1，找出一个受主题词影响的样本。 |
| `rag-retrieval` | `top1.json`（`--k 1`）、`top2.json`（`--k 2`） | 给出第一问的正确来源，手算 Recall@2 和 MRR@2，解释无匹配时的行为。 |
| `causal-attention` | 默认 `causal.json`，加 `--bidirectional` 保存 `full.json`。 | 手算注意力矩阵第二行，说明为何最后一行相同。 |
| `rag-citations` | `--limit 1` 和 `--limit 2` 分别保存 `one.json` 和 `two.json`。 | 逐条核对引用，区分没有候选与候选不足以作答。 |
| `analysis-agent` | `--budget 2` 和 `--budget 4` 分别保存 `limited.json` 和 `complete.json`。 | 解释何时停止、哪条提交有效，以及哪一班应优先跟进。 |
| `prompt-evaluation` | `--version v1` 和 `--version v2` 分别保存 `v1.json` 和 `v2.json`。 | 列出格式错误和分类错误，解释为什么无效回复也占分母。 |
| `mcp-progress` | `--group A` 和 `--group C` 分别保存 `class-a.json` 和 `missing.json`。 | 画出交互顺序，解释无数据和工具名错误的区别。 |
| `drift-monitor` | `--patience 1` 和 `--patience 2` 分别保存 `immediate.json` 和 `sustained.json`。 | 手算 W4 的分布变化，标出首次告警和恢复窗口。 |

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

输出为逐文件 JSON 报告。全部通过时退出码为 `0`，缺文件、无效 JSON 或字段不符时为 `1`。失败项会标出文件和字段路径，比如 `model_metrics.mae_kwh`。单文件上限为 64 KiB，参考值的绝对容差通常为 0.0001，PCA 为 0.000001。准确率、F1、召回率、MRR、方差保留比例、格式合规率、总变差距离、概率和注意力权重都必须在 [0, 1] 内。因果掩码遮挡位置的权重必须严格为零。数据分析助手的班级集合和 MCP 的汇总字段必须与任务一致。K-means 按簇成员核对，同一分组使用不同编号时仍能通过。PCA 允许主轴方向和全部投影分数同时变号。

## 教师复核与反馈

评测容器只核对指定的 JSON 字段。即使缺交报告，也可能得到 `passed`。教师应分别核对结果、过程和解释，再确认成绩。参考结果公开，不能仅凭数值一致认定学生独立完成了实验。

| 复核项 | 通过依据 | 常见错误与反馈 |
| --- | --- | --- |
| 运行与结果 | 文件齐全，参数符合要求，数据和指标可复现 | 两次结果完全相同时，核对容器中的 CSV、镜像标签和参数。 |
| 过程与证据 | 有手算、配置对照或复测记录，能定位到具体样本或字段 | 清洗时先核对去重顺序，分类时检查混淆矩阵行列，回归时确认异常值放在训练集。 |
| 分析与结论 | 能解释对照结果、误差来源和方法的适用条件 | 聚类要看簇成员，PCA 要按相同单位比较误差，时序预测要核对窗口中最晚的日期。 |

实验六按阶段复核。先看验证周选参依据，再看测试预测与昨日基线，最后核查改动读数的对照记录。把问题字段、修改建议和重交结论写入报告末尾。可将评测输出另存为 `assessment.json`，和原始提交分开留存。

## 试教参考答案

| 实验 | 可追问学生的关键证据 |
| --- | --- |
| 数据预处理 | 保留 D01 的 22 或 29 °C 时，中位数分别为 26.5 和 28.5 °C。D02、D07 的填充值随之改变。 |
| KNN 分类 | 标准化后 B 类召回率为 13/20，F1 为 26/34。未标准化时分别为 12/20 和 24/37。A 类误判从 5 次降到 1 次，B 类从 8 次降到 7 次。 |
| 线性回归 | 3 小时处的异常值把直线左端拉高，斜率从 1.2798 降至 1.0241 kWh/小时。测试集没变，MAE 从 0.3106 升至 1.4514 kWh。 |
| K-means 聚类 | 第四簇来自中间一组。S06、S09、S10 在一起，S07、S08 另成一组。应结合坐标解释这个拆分是否值得。 |
| PCA 降维 | 标准化后 P02 和 P03 沿主轴的投影相同。只中心化时质量以克计，数值波动主导了主轴，体积的还原误差更大。 |
| 时序数据预测 | 第一个窗口均值为 647/7 kWh，滞后 1 天和 7 天的特征分别为 53、100 减去该均值。验证周选 7 天。4 月 8 日实际值降低 30 kWh 后，当天预测仍为 121.7937 kWh，次日预测从 128.7839 变为 128.7665 kWh。 |
| 异或 | 短训练把 11 判成 1，长训练将其概率降到 0.0143。分类阈值内的概率变化仍会影响损失。 |
| 工单分类 | 遮词后课程类 F1 为 6/9，实验类为 4/7。两条“页面 无法 加载”同分，均判为课程。 |
| RAG 检索 | 第一问的 D2 排第二。有答案的四问对 MRR@2 的贡献为 1/2、1、1、1。第五问没有匹配，单独记录。 |
| 因果注意力 | 第二行的因果权重约为 [0.330238, 0.669762, 0, 0]。掩码要在归一化前生效。最后一个位置在两种模式下都能看到四个词。 |
| RAG 引用核验 | 带引用的回答从 3/6 增至 4/6。第一题只有 D2 提供“周五”，第六题虽有候选仍无地点证据。 |
| 数据分析助手 | 先从 10 行选出 8 人的最新记录。两步后尚未汇总。四步后 A 班提交率 75%、均分 80，B 班提交率 50%、均分 48，优先跟进 B 班。 |
| 提示词版本评测 | v1 格式合规 4/6，总体正确 2/6。v2 格式合规 6/6，总体正确 5/6。T6 出现“实验”一词，故障对象却是教学录像。 |
| MCP 进度查询 | A 班提交率为 75%。C 班没有数据，工具结果标记 isError。未知工具会返回协议错误。就绪通知不占用请求编号。 |
| 模型漂移与告警 | W4 距离为 (0.20 + 0 + 0.20) / 2 = 0.20。连续两窗策略过滤 W2 的短暂波动，在 W5 和 W6 分别触发两类告警，W7、W8 依次恢复。 |
