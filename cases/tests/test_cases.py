import json
import runpy
import tempfile
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
pca = runpy.run_path(str(ROOT / "pca-reduction/case.py"))
forecast = runpy.run_path(str(ROOT / "time-series-forecast/case.py"))
assessment = runpy.run_path(str(ROOT / "assessment/case.py"))
rules = json.loads(assessment["RULES_PATH"].read_text(encoding="utf-8"))


class LabChecks(unittest.TestCase):
    def test_previous_csv_formats(self):
        regression = runpy.run_path(str(ROOT / "linear-regression/case.py"))["load_samples"]
        clustering = runpy.run_path(str(ROOT / "kmeans-clustering/case.py"))["load_measurements"]
        with tempfile.TemporaryDirectory() as temp:
            path = Path(temp) / "input.csv"
            for read, name, count, invalid in (
                (regression, "linear-regression/data/energy.csv", 20, "21,NaN"),
                (clustering, "kmeans-clustering/data/measurements.csv", 15, "S01,5,5"),
            ):
                data = (ROOT / name).read_text(encoding="utf-8-sig").strip()
                path.write_text(data, encoding="utf-8-sig")
                self.assertEqual(len(read(path)), count)
                path.write_text(data + "\n" + invalid, encoding="utf-8-sig")
                with self.assertRaises(ValueError):
                    read(path)

    def test_xor_training(self):
        train = runpy.run_path(str(ROOT / "neural-xor/case.py"))["train"]
        short, long = train(20), train(2000)
        self.assertEqual(long["history"][:2], short["history"])
        self.assertLess(long["history"][-1]["loss"], short["history"][-1]["loss"])
        self.assertEqual(long["predictions"], [0, 1, 1, 0])

    def test_ticket_f1(self):
        evaluate = runpy.run_path(str(ROOT / "text-classification/case.py"))["evaluate"]
        self.assertEqual(evaluate(False)["macro_f1"], 1.0)
        self.assertEqual(evaluate(True)["macro_f1"], round((6 / 9 + 4 / 7) / 2, 4))

    def test_retrieval_ranking_and_unknown_terms(self):
        module = runpy.run_path(str(ROOT / "rag-retrieval/case.py"))
        rankings = module["retrieve"]({"B": "甲", "A": "甲"}, ["甲", "乙"], 2)
        self.assertEqual(rankings, [["A", "B"], []])
        self.assertEqual(module["evaluate"](1)["recall_at_k"], 3 / 4)
        self.assertEqual(module["evaluate"](2)["mrr_at_k"], (0.5 + 3) / 4)


class PcaTests(unittest.TestCase):
    def test_projection_on_a_line_is_lossless(self):
        parcels = {"a": (1, 8), "b": (2, 6), "c": (3, 4)}
        for scale in (True, False):
            result = pca["evaluate"](parcels, scale)
            self.assertEqual(result["explained_variance_ratio"], 1.0)
            self.assertEqual(result["rmse"], {"volume_l": 0, "mass_g": 0})

    def test_ambiguous_axis_and_constant_feature(self):
        square = {"a": (1, 1), "b": (1, 2), "c": (2, 1), "d": (2, 2)}
        for data in (square, {"a": (1, 2), "b": (1, 4)}):
            with self.assertRaises(ValueError):
                pca["evaluate"](data, True)


class ForecastTests(unittest.TestCase):
    def setUp(self):
        self.days = forecast["load_days"](forecast["DATA_PATH"])

    def test_no_lookahead(self):
        evaluate = forecast["evaluate"]
        validation = evaluate(self.days, "validation")
        reference = evaluate(self.days, "test")["predictions"]
        for index in range(7):
            days = self.days.copy()
            day, value = days[index - 7]
            days[index - 7] = (day, value + 30)
            self.assertEqual(evaluate(days, "validation"), validation)
            predictions = evaluate(days, "test")["predictions"]
            self.assertEqual(predictions[:index], reference[:index])
            self.assertEqual(predictions[index]["predicted_kwh"], reference[index]["predicted_kwh"])
            if index < 6:
                self.assertNotEqual(
                    predictions[index + 1]["predicted_kwh"], reference[index + 1]["predicted_kwh"]
                )

    def test_constant_week_ties_select_shorter_lag(self):
        days = [(day, 50.0) for day, _ in self.days[:28]]
        result = forecast["evaluate"](days, "test")
        self.assertEqual(result["selected_lag"], 1)
        self.assertEqual(result["model_mae_kwh"], 0)
        self.assertEqual(result["yesterday_mae_kwh"], 0)

    def test_invalid_daily_data(self):
        original = forecast["DATA_PATH"].read_text(encoding="utf-8").splitlines()
        with tempfile.TemporaryDirectory() as temp:
            path = Path(temp) / "daily.csv"
            for lines in (original[:28], original[:2] + original[3:], original + [original[-1]],
                          original + ["2026-04-13,NaN"]):
                path.write_text("\n".join(lines), encoding="utf-8")
                with self.assertRaises(ValueError):
                    forecast["load_days"](path)


class AssessmentTests(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.directory = Path(temp.name)

    def check(self, case, filename, result):
        (self.directory / filename).write_text(json.dumps(result), encoding="utf-8-sig")
        return assessment["evaluate_file"](self.directory, filename, rules[case][filename])

    def test_axis_and_scores_must_flip_together(self):
        result = pca["evaluate"](pca["load_parcels"](pca["DATA_PATH"]), True)
        result["axis"] = [-v for v in result["axis"]]
        wrong = self.check("pca-reduction", "standardized.json", result)
        self.assertIn("reconstructions[0].score", wrong["fields"])
        for row in result["reconstructions"]:
            row["score"] *= -1
        self.assertEqual(self.check("pca-reduction", "standardized.json", result)["status"], "passed")

    def test_wrong_prediction_despite_correct_summary(self):
        result = forecast["evaluate"](forecast["load_days"](forecast["DATA_PATH"]), "test")
        result["predictions"][2]["predicted_kwh"] += 1
        wrong = self.check("time-series-forecast", "test.json", result)
        self.assertEqual(wrong["fields"], ["predictions[2].predicted_kwh"])

    def test_invalid_submissions(self):
        path = self.directory / "test.json"
        read = assessment["read_result"]
        self.assertEqual(read(path)[1], "missing_file")
        for data in (b"[]", b'{"result": NaN}', b"{", b'{"x":1e500}', b'{"nested":{"x":0,"x":1}}'):
            path.write_bytes(data)
            self.assertEqual(read(path)[1], "invalid_json")
        path.write_bytes(b" " * (assessment["MAX_RESULT_BYTES"] + 1))
        self.assertEqual(read(path)[1], "file_too_large")
