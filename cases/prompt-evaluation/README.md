# 实验十三　提示词版本评测

格式合规时分类就一定正确吗？建议用时 40 分钟。

打开 [replies.json](data/replies.json)，比较两个模板对输出和分类依据的约束。把同一条工单代入两个模板的 `{ticket}` 位置，先给出你的判断。文件中的回复均为教学人员模拟，实验离线评分，不调用大模型。

从仓库根目录用 PowerShell 运行。

```powershell
docker build --build-arg CASE=prompt-evaluation -t lqedu-case-prompt-evaluation ./cases
docker run --rm --network none --read-only lqedu-case-prompt-evaluation --version v1 | Out-File -Encoding utf8 v1.json
docker run --rm --network none --read-only lqedu-case-prompt-evaluation --version v2 | Out-File -Encoding utf8 v2.json
```

1. 每条回复必须是只含一个 `label` 字段的 JSON 对象，取值为“课程”或“实验”。纯文本、额外字段和重复字段都算格式错误。比较 T2 与 T4 的失败原因。
2. 格式通过后，再检查标签。格式合规率等于有效回复数除以总数。准确率等于分类正确且格式合规的回复数除以总数。手算两版准确率，并解释 T6 为什么两版都答错。
3. 改进版在这组样本上的准确率为 5/6。写一个针对 T6 的新例子，再设计两道未见过的题。不要用这六条人工回复推断某个真实模型的提升幅度。

扩展练习可在数据副本中填入自己收集的两版回复，通过只读挂载替换 `/lab/data/replies.json`。改模板本身不会自动产生新回复，正式提交使用原文件。

### 提交

提交 `v1.json`、`v2.json` 和 [report.md](../assessment/report-template.md)。列出格式错误和分类错误，解释为什么无效回复也占分母。检查方式见[评测说明](../assessment/)。
