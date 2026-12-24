import argparse
import json
import re
from pathlib import Path


DATA = Path(__file__).with_name("data") / "candidates.json"
# 每条规则由问题中的必要词和证据句的抽取模式组成。括号内是需要引用的原文。
RULES = [
    ({"报告", "时间"}, r"报告 截止 时间 为 (.+)"),
    ({"视频", "播放"}, r"视频 在 (.+?) 播放"),
    ({"环境", "终端"}, r"环境 (.+?) 打开 终端"),
    ({"文件", "格式"}, r"文件 保存 格式 为 (.+)"),
]


def answer(documents, question, limit):
    tokens = set(question["words"].split())
    for source in question["candidates"][:limit]:
        passage = documents[source]
        for required, pattern in RULES:
            if required <= tokens:
                match = re.search(pattern, passage)
                if match:
                    return {"status": "supported", "source": source, "quote": match.group(1)}
    return {"status": "insufficient", "source": "", "quote": ""}


def evaluate(limit):
    data = json.loads(DATA.read_text(encoding="utf-8"))
    answers = [answer(data["documents"], q, limit) for q in data["questions"]]
    return {"limit": limit, "answers": answers,
            "supported_count": sum(a["status"] == "supported" for a in answers)}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description="核验候选证据并摘录答案")
    parser.add_argument("--limit", type=int, choices=(1, 2), default=2)
    print(json.dumps(evaluate(parser.parse_args().limit), indent=2))
