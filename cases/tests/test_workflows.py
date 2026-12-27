import csv
import json
import runpy
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]


def lab(name):
    return runpy.run_path(str(ROOT / name / "case.py"))


class PromptTests(unittest.TestCase):
    def test_schema_and_duplicate_labels(self):
        parse = lab("prompt-evaluation")["parse_label"]
        for invalid in ('{"label":"课程","label":"课程"}', '["label","课程"]',
                        '{"label":"实验","why":""}', '{"label":"其他"}', '课程', None):
            self.assertIsNone(parse(invalid))
        self.assertEqual(parse(' { "label": "实验" } '), "实验")

    def test_invalid_answers_count_against_accuracy(self):
        evaluate = lab("prompt-evaluation")["evaluate"]
        rows = [{"id": "X", "label": "课程", "v1": "课程"},
                {"id": "Y", "label": "课程", "v1": '{"label":"课程"}'}]
        self.assertEqual(evaluate(rows, "v1")["accuracy"], 0.5)
        with self.assertRaises(ValueError):
            evaluate(rows * 2, "v1")


class ProtocolTests(unittest.TestCase):
    def test_groups_match_experiment_twelve(self):
        agent = lab("analysis-agent")
        with agent["DATA"].open(encoding="utf-8") as src:
            expected = agent["run"](list(csv.DictReader(src)), 4)["state"]["summary"]
        actual = json.loads(lab("mcp-progress")["DATA"].read_text(encoding="utf-8"))
        self.assertEqual(actual, expected)

    def test_stdio_handshake_and_data_boundary(self):
        tool = {"name": "group_progress", "arguments": {"group": "B"}}
        messages = [
            (1, "tools/list", {}),
            (2, "initialize", {"protocolVersion": "2025-11-25", "capabilities": {},
                               "clientInfo": {"name": "lab-test", "version": "1"}}),
            (None, "notifications/initialized", {}),
            (3, "tools/list", {}),
            (4, "tools/call", tool),
            (5, "tools/call", {**tool, "name": "other"}),
            (6, "tools/call", {**tool, "arguments": {"group": "A", "extra": 0}}),
            (7, "tools/call", {**tool, "arguments": {"group": "C"}}),
        ]
        lines = []
        for key, method, params in messages:
            request = {"jsonrpc": "2.0", "method": method, "params": params}
            if key is not None:
                request["id"] = key
            lines.append(json.dumps(request))
        result = subprocess.run(
            [sys.executable, "-B", str(ROOT / "mcp-progress/case.py"), "--stdio"],
            input=("\n".join(lines) + "\n").encode(), capture_output=True, timeout=10, check=True,
        )
        replies = [json.loads(line) for line in result.stdout.splitlines()]
        self.assertEqual([r["id"] for r in replies], list(range(1, 8)))
        self.assertEqual(replies[0]["error"]["code"], -32002)
        self.assertEqual(replies[1]["result"]["protocolVersion"], "2025-11-25")
        self.assertEqual([t["name"] for t in replies[2]["result"]["tools"]], ["group_progress"])
        self.assertEqual(json.loads(replies[3]["result"]["content"][0]["text"]),
                         {"enrolled": 4, "submitted": 2, "mean_score": 48})
        for reply in replies[4:6]:
            self.assertEqual(reply["error"]["code"], -32602)
        self.assertTrue(replies[6]["result"]["isError"])
        audit = [json.loads(line) for line in result.stderr.splitlines()]
        self.assertEqual([r["outcome"] for r in audit], ["ok", "invalid", "invalid", "missing"])
        self.assertTrue(all(set(row) == {"method", "outcome"} for row in audit))


class MonitorTests(unittest.TestCase):
    def setUp(self):
        case = lab("drift-monitor")
        self.monitor = case["monitor"]
        with case["DATA"].open(encoding="utf-8") as src:
            self.rows = list(csv.DictReader(src))

    def test_thresholds_and_recovery(self):
        result = self.monitor(self.rows, 2)
        self.assertEqual(result["alerts"], [{"window": "W5", "metric": "input_shift"},
                                            {"window": "W6", "metric": "accuracy_drop"}])
        self.assertEqual(result["windows"][6]["active"], ["accuracy_drop"])
        self.assertEqual(result["windows"][7]["active"], [])
        self.assertEqual(len(self.monitor(self.rows, 1)["alerts"]), 3)

    def test_normalize_and_validate_windows(self):
        scaled = {key: str(int(value) * 2) for key, value in self.rows[1].items() if key != "window"}
        result = self.monitor([self.rows[0], dict(scaled, window="W1")], 1)
        self.assertEqual(result["windows"][0]["input_shift"], 0.05)
        for changes in (dict(window="W2"), dict(correct=101), dict(low=-1), dict(low=0, medium=0, high=0)):
            with self.assertRaises(ValueError):
                self.monitor([self.rows[0], {**self.rows[1], **changes}], 1)


class SubmissionTests(unittest.TestCase):
    def test_rounded_metrics_must_not_change_alert_thresholds(self):
        grader = lab("assessment")
        rules = json.loads(grader["RULES_PATH"].read_text(encoding="utf-8"))
        for filename, rule in rules["drift-monitor"].items():
            for index, key, value in ((4, "accuracy", 0.8001), (3, "input_shift", 0.19999)):
                submission = json.loads(json.dumps(rule["fields"]))
                submission["windows"][index][key] = value
                with tempfile.TemporaryDirectory() as folder:
                    path = Path(folder) / filename
                    path.write_text(json.dumps(submission), encoding="utf-8")
                    verdict = grader["evaluate_file"](path.parent, filename, rule)
                    self.assertEqual(verdict["fields"], [f"windows[{index}].{key}"])

    def test_masked_future_and_exact_group_set(self):
        grader = lab("assessment")
        rules = json.loads(grader["RULES_PATH"].read_text(encoding="utf-8"))

        def check(case, filename, mutate):
            rule = rules[case][filename]
            result = json.loads(json.dumps(rule["fields"]))
            mutate(result)
            with tempfile.TemporaryDirectory() as folder:
                path = Path(folder) / filename
                path.write_text(json.dumps(result), encoding="utf-8")
                return grader["evaluate_file"](path.parent, filename, rule)

        def leak(item):
            item["weights"][0][:2] = [0.99991, 0.00009]

        self.assertIn("weights[0][1]", check("causal-attention", "causal.json", leak)["fields"])
        extra = check("analysis-agent", "complete.json", lambda x: x["state"]["summary"].update(C={}))
        self.assertIn("state.summary.C", extra["fields"])
        correct = check("analysis-agent", "complete.json",
                        lambda x: x["state"]["summary"]["A"].update(mean_score=80.0))
        self.assertEqual(correct["status"], "passed")
        extra = check("mcp-progress", "class-a.json", lambda x: x["response"].update(details=[]))
        self.assertIn("response.details", extra["fields"])
