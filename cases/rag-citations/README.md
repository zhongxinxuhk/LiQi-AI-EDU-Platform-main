# 实验十一　从检索结果中找出能支持答案的原文

建议用时 50 分钟。沿用[实验九](../rag-retrieval/)的知识库。第一问要找报告的提交时间，排名第一的段落却只提到要交哪些文件。你需要判断哪段话足以回答问题，并给出可回查的原文。

[输入文件](data/candidates.json)保存了实验九的前两名检索结果和新增的第六问。回归测试会重新检索并核对这份快照。先读问题，自己标注答案和来源，再从仓库根目录运行。

```powershell
docker build --build-arg CASE=rag-citations -t lqedu-case-rag-citations ./cases
docker run --rm --network none --read-only lqedu-case-rag-citations --limit 1 | Out-File -Encoding utf8 one.json
docker run --rm --network none --read-only lqedu-case-rag-citations --limit 2 | Out-File -Encoding utf8 two.json
```

1. 比较第一问的 `status`。只看 D1 时证据不足，加入 D2 后可以摘出“周五”。逐条验证 `source` 在可见候选里，`quote` 是对应段落的连续原文。
2. 比较第五问与第六问。前者没有候选，后者有两个候选，但都没有提交地点。两者都应返回 `insufficient`，引用及来源为空。
3. 在 [case.py](case.py) 查看规则。程序先匹配问题所需词，再在可见段落中按模式抽取短语。把 D2 的“周五”换成“周三”，答案应随证据改变。尝试把“截止时间”改写为“最晚何时”，指出规则会漏掉哪条证据。

提交原始数据的 `one.json`、`two.json` 和 [report.md](../assessment/report-template.md)。计算两种设置下有引用的回答占全部六问的比例，人工检查每条引用。这里练习离线抽取和引用核验，未调用生成模型。有引用的比例不能直接当作回答准确率。见[评测说明](../assessment/)。
