import argparse
import json
from math import log, sqrt
from pathlib import Path


DATA = Path(__file__).with_name("data") / "library.json"


def retrieve(documents, queries, k):
    # 二值词频。只用知识库估计 IDF，不让测试问题影响词权重。
    tokens = {key: set(text.split()) for key, text in documents.items()}
    idf = {}
    for word in set().union(*tokens.values()):
        frequency = sum(word in words for words in tokens.values())
        idf[word] = 1 + log((1 + len(tokens)) / (1 + frequency))

    def vector(words):
        weights = {word: idf[word] for word in words if word in idf}
        norm = sqrt(sum(weight ** 2 for weight in weights.values()))
        return {word: weight / norm for word, weight in weights.items()}

    index = {key: vector(sorted(words)) for key, words in tokens.items()}
    results = []
    for question in queries:
        query = vector(question.split())
        scores = {key: sum(query.get(word, 0) * doc[word] for word in sorted(doc))
                  for key, doc in index.items()}
        ranked = sorted(scores, key=lambda key: (-scores[key], key))
        results.append([key for key in ranked if scores[key] > 0][:k])
    return results


def evaluate(k):
    data = json.loads(DATA.read_text(encoding="utf-8"))
    queries = data["queries"]
    rankings = retrieve(data["documents"], [q["words"] for q in queries], k)
    ranks = []
    abstentions = 0
    for question, found in zip(queries, rankings):
        target = question["source"]
        if target is None:
            abstentions += int(not found)
        elif target in found:
            ranks.append(1 / (found.index(target) + 1))
        else:
            ranks.append(0)
    if not ranks:
        raise ValueError("需要至少一个有参考来源的问题")
    return {"k": k, "sources": rankings, "correct_abstentions": abstentions,
            "recall_at_k": sum(rank > 0 for rank in ranks) / len(ranks),
            "mrr_at_k": round(sum(ranks) / len(ranks), 4)}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description="评估 RAG 的离线检索阶段")
    parser.add_argument("--k", type=int, choices=(1, 2, 3), default=1)
    print(json.dumps(evaluate(parser.parse_args().k), indent=2))
