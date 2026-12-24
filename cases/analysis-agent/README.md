# 实验十二　让数据分析助手决定下一步

建议用时 60 分钟。教师需要知道哪个班应优先跟进实验提交。用[模拟记录](data/progress.csv)完成一次有步骤限制的数据分析。这个助手由本地规则选择工具，每一步只读任务状态和实验数据，不调用在线模型。

## 先确定统计口径

每个班按学员编号计算人数。一个人可能有多次提交，取提交序号最大的记录。序号 0 表示未提交，成绩为空。已提交的 0 分计入均分。需要优先跟进的是提交率最低且仍有人未交的班级，并列时全部列出。

## 运行并复核

从仓库根目录运行，`--budget` 表示最多允许调用多少次工具。

```powershell
docker build --build-arg CASE=analysis-agent -t lqedu-case-analysis-agent ./cases
docker run --rm --network none --read-only lqedu-case-analysis-agent --budget 2 | Out-File -Encoding utf8 limited.json
docker run --rm --network none --read-only lqedu-case-analysis-agent --budget 4 | Out-File -Encoding utf8 complete.json
```

1. 画出 [plan](case.py) 选择工具的条件。检查、保留最新记录、分班汇总、提出建议各用一步。没有重复记录时会跳过第二步。
2. 核对 `limited.json` 的 `trace`、`state` 和 `next`。两步只够检查和去重，应停在 `budget_exhausted`。在报告中写出此时已知的事实，以及还不能做出的判断。
3. 手算两班人数、提交率和均分，核对 `complete.json`。A 班提交 3 人，B 班提交 2 人。对照 S02 的两条记录，说明为何不能简单保留文件最后一行。
4. 设想全班都未提交。为什么均分应留空？如果两个班都已交齐，优先跟进列表应为空。尝试解释这两种情况下各工具提供的证据。

提交 `limited.json`、`complete.json` 和 [report.md](../assessment/report-template.md)。附工具路径、复算过程和给教师的建议，说明选错重复记录或漏算 0 分会怎样影响结论。见[评测说明](../assessment/)。
