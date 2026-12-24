import csv
import json
import math
import runpy
import tempfile
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]


def lab(name):
    return runpy.run_path(str(ROOT / name / "case.py"))


class AttentionTests(unittest.TestCase):
    def test_prefix_cannot_see_future(self):
        module = lab("causal-attention")
        attend = module["attention"]
        vectors = module["VECTORS"]
        causal = attend(vectors, True)
        full = attend(vectors, False)
        for index, weights in enumerate(causal["weights"]):
            self.assertAlmostEqual(sum(weights), 1, places=5)
            self.assertFalse(any(weights[index + 1:]))
        self.assertAlmostEqual(causal["weights"][1][0], 1 / (1 + math.exp(1 / math.sqrt(2))), places=6)
        self.assertEqual(causal["outputs"][-1], full["outputs"][-1])
        changed = vectors[:-1] + [(1000, 1000)]
        self.assertEqual(attend(changed, True)["outputs"][:-1], causal["outputs"][:-1])
        self.assertNotEqual(attend(changed, False)["outputs"][1], full["outputs"][1])


class CitationTests(unittest.TestCase):
    def test_snapshot_matches_retriever(self):
        source = lab("rag-retrieval")
        original = json.loads(source["DATA"].read_text(encoding="utf-8"))
        snapshot = json.loads(lab("rag-citations")["DATA"].read_text(encoding="utf-8"))
        self.assertEqual(snapshot["documents"], original["documents"])
        words = [q["words"] for q in snapshot["questions"]]
        self.assertEqual(words[:-1], [q["words"] for q in original["queries"]])
        rankings = source["retrieve"](original["documents"], words, 2)
        self.assertEqual(rankings, [q["candidates"] for q in snapshot["questions"]])

    def test_answers_require_a_visible_quote(self):
        module = lab("rag-citations")
        data = json.loads(module["DATA"].read_text(encoding="utf-8"))
        for limit in (1, 2):
            result = module["evaluate"](limit)
            self.assertEqual(result["supported_count"], 2 + limit)
            for question, answer in zip(data["questions"], result["answers"]):
                if answer["status"] == "supported":
                    self.assertIn(answer["source"], question["candidates"][:limit])
                    self.assertTrue(answer["quote"])
                    self.assertIn(answer["quote"], data["documents"][answer["source"]])
            self.assertEqual(result["answers"][-1]["status"], "insufficient")
        data["documents"]["D2"] = "实验 报告 截止 时间 为 周三"
        updated = module["answer"](data["documents"], data["questions"][0], 2)
        self.assertEqual(updated["quote"], "周三")


class AgentTests(unittest.TestCase):
    def setUp(self):
        module = lab("analysis-agent")
        self.execute = module["run"]
        with module["DATA"].open(encoding="utf-8") as src:
            self.rows = list(csv.DictReader(src))

    def test_latest_attempt_and_zero_score(self):
        result = self.execute(self.rows[::-1], 4)
        self.assertEqual(result["state"]["summary"]["A"]["mean_score"], 80)
        self.assertEqual(result["state"]["summary"]["B"]["mean_score"], 48)
        self.assertEqual(result["state"]["priority"], ["B"])
        for budget in (1, 2, 3):
            partial = self.execute(self.rows, budget)
            self.assertEqual(partial["trace"], result["trace"][:budget])
            self.assertEqual(partial["next"], result["trace"][budget])
            self.assertNotIn("priority", partial["state"])

    def test_skip_cleanup_and_handle_ties(self):
        result = self.execute([self.rows[3], self.rows[5]], 3)
        self.assertEqual(result["trace"], ["inspect", "summarize", "recommend"])
        self.assertEqual(result["state"]["priority"], ["A", "B"])
        self.assertIsNone(result["state"]["summary"]["B"]["mean_score"])
        self.assertEqual(self.execute(self.rows[:3], 3)["state"]["priority"], [])
        with self.assertRaises(ValueError):
            self.execute(self.rows + [self.rows[0]], 4)


class GradingTests(unittest.TestCase):
    def test_reject_out_of_range_even_inside_tolerance(self):
        check = lab("assessment")["mismatched_fields"]
        for field in ("accuracy", "macro_f1", "history[1].accuracy", "f1.课程", "recall_at_k"):
            self.assertEqual(check(1.0, 1.00009, field), [field])
            self.assertEqual(check(1.0, 0.99999, field), [])
        self.assertEqual(check(0.0, -0.00001, "weights[0][1]"), ["weights[0][1]"])
        self.assertEqual(check(1.0, 1.00009, "outputs[0][0]"), [])

    def test_no_unearned_conclusion_in_short_run(self):
        module = lab("assessment")
        rule = json.loads(module["RULES_PATH"].read_text(encoding="utf-8"))["analysis-agent"]["limited.json"]
        result = json.loads(json.dumps(rule["fields"]))
        result["state"]["priority"] = ["B"]
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "limited.json"
            path.write_text(json.dumps(result), encoding="utf-8")
            check = module["evaluate_file"](path.parent, path.name, rule)
            self.assertEqual(check["fields"], ["state.priority"])
