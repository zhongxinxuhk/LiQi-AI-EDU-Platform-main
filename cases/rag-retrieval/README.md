# 实验九　RAG 知识库检索评估

扩大候选范围会怎样改变召回和排序？建议用时 45 分钟。

本实验只做 RAG 的检索与来源核验，不调用大模型。查看[模拟知识库](data/library.json)，先遮住 source 自己找依据。按空格分词，用二值词频乘平滑 IDF，将向量归一化后按余弦相似度降序排列，同分按文档编号排序。只返回正分候选。

分别取前 1 和前 2 个来源。四个有答案的问题各有一个正确来源。命中比例为 Recall@k，首个正确来源排名倒数的平均值为 MRR@k，未命中记零。第五问单独核对空结果。

从仓库根目录运行，按顺序保存两次输出。

```sh
docker build --build-arg CASE=rag-retrieval -t lqedu-case-rag-retrieval ./cases
docker run --rm --network none --read-only lqedu-case-rag-retrieval --k 1
docker run --rm --network none --read-only lqedu-case-rag-retrieval --k 2
```

第一问需要截止时间，D1 只说交什么。查出 D2 的实际排名，摘录支持答案的原句。增大 k 后召回率从 0.75 提高到 1，MRR 只有 0.875。解释为什么取首条仍可能答错。食堂问题没有共同词，空列表仅说明检索未命中，无法保证所有无答案问题都能被识别。

提交`top1.json`（`--k 1`）、`top2.json`（`--k 2`）和 [report.md](../assessment/report-template.md)。给出第一问的正确来源，手算 Recall@2 和 MRR@2，解释无匹配时的行为。详见[评测说明](../assessment/)。
