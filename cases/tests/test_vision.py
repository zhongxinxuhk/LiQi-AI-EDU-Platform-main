import json
import runpy
import tempfile
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]


def lab(name):
    return runpy.run_path(str(ROOT / name / "case.py"))


def data(module):
    return json.loads(module["DATA"].read_text(encoding="utf-8"))


class AugmentationTests(unittest.TestCase):
    def test_flip_and_restore(self):
        module = lab("image-augmentation")
        tile = data(module)
        flipped = module["augment"](tile, "flip")
        self.assertEqual(flipped["box"], [3, 1, 6, 3])
        self.assertEqual(flipped["mask"][1], "....##.")
        self.assertEqual(flipped["pixels"][1][5], 192)
        self.assertAlmostEqual(flipped["original_box_iou"], 2 / 10)
        restored = module["augment"](flipped, "flip")
        for field in tile:
            self.assertEqual(restored[field], tile[field])

    def test_single_border_pixel(self):
        tile = {"pixels": [[255, 0]], "mask": ["#."], "box": [0, 0, 1, 1]}
        result = lab("image-augmentation")["augment"](tile, "flip")
        self.assertEqual(result["box"], [1, 0, 2, 1])
        self.assertEqual(result["original_box_iou"], 0)

    def test_invalid_annotation(self):
        module = lab("image-augmentation")
        tile = data(module)
        for change in ({"box": [1, 1, 3, 3]}, {"mask": ["......."] * 4}, {"mask": ["x"] * 4}):
            with self.assertRaises(ValueError):
                module["augment"]({**tile, **change}, "original")


class SegmentationTests(unittest.TestCase):
    def test_comparison(self):
        module = lab("pixel-segmentation")
        tiles = data(module)
        fixed = module["experiment"](tiles, "fixed")
        learned = module["experiment"](tiles, "fitted")
        self.assertEqual(fixed["counts"], {"tp": 4, "fp": 4, "fn": 0, "tn": 12})
        self.assertEqual(fixed["test_iou"], 4 / 8)
        self.assertEqual(learned["counts"], {"tp": 3, "fp": 1, "fn": 1, "tn": 15})
        self.assertEqual(learned["test_iou"], 3 / 5)
        self.assertEqual(learned["prediction"][2], "...#.")

    def test_only_train_pixels_determine_threshold(self):
        module = lab("pixel-segmentation")
        tiles = data(module)
        tiles["test"] = {"pixels": [[0, 1]], "mask": [".#"]}
        self.assertEqual(module["experiment"](tiles, "fitted")["threshold"], 170)
        tiles["train"] = {"pixels": [[44, 45]], "mask": [".#"]}
        self.assertEqual(module["experiment"](tiles, "fitted")["threshold"], 45)

    def test_tie_and_empty_union(self):
        module = lab("pixel-segmentation")
        # 两种阈值的交并比都是 1/2：2/4 与 1/2。
        self.assertEqual(module["fit"]([(2, True), (1, True), (1, False), (1, False)]), 2)
        self.assertEqual(module["score"]([(0, False)], 1)[1], 1)
        with self.assertRaises(ValueError):
            module["fit"]([(3, True)])

    def test_reject_invalid_pixels(self):
        samples = lab("pixel-segmentation")["samples"]
        for invalid in (256, -1, True, 1.1):
            with self.assertRaises(ValueError):
                list(samples({"pixels": [[invalid]], "mask": ["."]}))


class InspectionTests(unittest.TestCase):
    def test_area_is_pixel_count_not_box_area(self):
        inspect = lab("defect-inspection")["inspect"]
        self.assertEqual(inspect(["##", "#."], 3)["boxes"], [[0, 0, 2, 2]])
        self.assertFalse(inspect(["##", "#."], 4)["reject"])
        self.assertFalse(inspect(["#.", ".#"], 2)["reject"])

    def test_iou_cutoff_and_one_to_one(self):
        match = lab("defect-inspection")["match"]
        truth = [[0, 0, 4, 1]]
        boxes = [[0, 0, 1, 1], [0, 0, 2, 1], [2, 0, 4, 1]]
        self.assertEqual(match(boxes, truth), [0, 0.5, 0])
        self.assertEqual(truth, [[0, 0, 4, 1]])

    def test_distinguish_box_and_panel_errors(self):
        module = lab("defect-inspection")
        panels = data(module)
        raw = module["evaluate"](panels, 1)
        filtered = module["evaluate"](panels, 2)
        self.assertEqual((raw["tp"], raw["fp"], raw["fn"]), (3, 2, 0))
        self.assertEqual(raw["false_rejects"], ["B"])
        self.assertEqual((filtered["tp"], filtered["fp"], filtered["fn"]), (2, 0, 1))
        self.assertEqual(filtered["escapes"], ["C"])
        self.assertAlmostEqual(filtered["recall"], 2 / 3, places=6)

    def test_empty_and_out_of_bounds(self):
        evaluate = lab("defect-inspection")["evaluate"]
        panel = {"id": "empty", "mask": ["."], "truth": []}
        result = evaluate([panel], 1)
        self.assertEqual((result["precision"], result["recall"]), (0, 0))
        with self.assertRaises(ValueError):
            evaluate([{**panel, "truth": [[0, 0, 2, 1]]}], 1)


class VisionGradingTests(unittest.TestCase):
    def test_reject_bad_metrics_and_boxes(self):
        grader = lab("assessment")
        rules = json.loads(grader["RULES_PATH"].read_text(encoding="utf-8"))
        for field, expected, bad in (("panels[0].matched_iou[1]", 1.0, 1.0000001),
                                     ("panels[0].matched_iou[0]", 0.0, 0.0000001)):
            self.assertEqual(grader["mismatched_fields"](expected, bad, field), [field])
        field = "panels[3].matched_iou[0]"
        self.assertEqual(grader["mismatched_fields"](0.5, 0.499999, field, 0.000001), [field])
        self.assertEqual(grader["mismatched_fields"](0.5, 0.5, field, 0.000001), [])
        for name, filename, field, bad in (
            ("image-augmentation", "flip.json", "box", [1, 1, 4, 3]),
            ("pixel-segmentation", "fitted.json", "train_iou", 1.0000001),
            ("defect-inspection", "filtered.json", "escapes", []),
        ):
            rule = rules[name][filename]
            with tempfile.TemporaryDirectory() as folder:
                path = Path(folder) / filename
                path.write_text(json.dumps({**rule["fields"], field: bad}), encoding="utf-8")
                result = grader["evaluate_file"](path.parent, filename, rule)
                self.assertEqual(result["status"], "failed")
