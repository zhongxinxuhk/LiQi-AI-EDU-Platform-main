"""Build the lab images and check the prescribed submissions in offline containers."""

import json
import subprocess
import tempfile
from pathlib import Path


ROOT = Path(__file__).resolve().parent
RUNS = {
    "image-augmentation": {"original.json": ["--mode", "original"], "flip.json": ["--mode", "flip"]},
    "pixel-segmentation": {"fixed.json": ["--model", "fixed"], "fitted.json": ["--model", "fitted"]},
    "defect-inspection": {"raw.json": ["--min-area", "1"], "filtered.json": ["--min-area", "2"]},
    "prompt-evaluation": {"v1.json": ["--version", "v1"], "v2.json": ["--version", "v2"]},
    "mcp-progress": {"class-a.json": ["--group", "A"], "missing.json": ["--group", "C"]},
    "drift-monitor": {"immediate.json": ["--patience", "1"], "sustained.json": ["--patience", "2"]},
    "causal-attention": {"causal.json": [], "full.json": ["--bidirectional"]},
    "rag-citations": {"one.json": ["--limit", "1"], "two.json": ["--limit", "2"]},
    "analysis-agent": {"limited.json": ["--budget", "2"], "complete.json": ["--budget", "4"]},
    "neural-xor": {"short.json": ["--epochs", "20"], "long.json": ["--epochs", "2000"]},
    "text-classification": {"full.json": [], "masked.json": ["--mask-topic"]},
    "rag-retrieval": {"top1.json": ["--k", "1"], "top2.json": ["--k", "2"]},
    "data-preprocessing": {"original.json": [], "reordered.json": []},
    "knn-classification": {"standardized.json": [], "unscaled.json": ["--no-standardize"]},
    "linear-regression": {"original.json": [], "outlier.json": []},
    "kmeans-clustering": {f"k{k}.json": ["--k", str(k)] for k in (2, 3, 4)},
    "pca-reduction": {"standardized.json": [], "centered.json": ["--no-standardize"]},
    "time-series-forecast": {f"{s}.json": ["--stage", s] for s in ("validation", "test")},
}


def image(case):
    return "lqedu-case-" + case


def run(case, args, source=None, target=None):
    command = ["docker", "run", "--rm", "--network", "none", "--read-only"]
    if source is not None:
        command.extend(["--mount", f"type=bind,source={source},target={target},readonly"])
    result = subprocess.run(command + [image(case), *args], stdout=subprocess.PIPE, timeout=60)
    if result.returncode:
        raise RuntimeError(f"{case} {args} 运行失败 ({result.returncode})\n{result.stdout.decode()}")
    return result.stdout


def prepare_inputs(directory):
    # 只修改临时副本，并直接覆盖容器中的数据路径，保留仓库和镜像中的原始 CSV。
    sensors = directory / "sensors.csv"
    lines = (ROOT / "data-preprocessing/data/sensors.csv").read_text(encoding="utf-8").splitlines()
    reading = lines.pop(lines.index("D01,29"))
    lines.insert(lines.index("D01,22"), reading)
    sensors.write_text("\n".join(lines) + "\n", encoding="utf-8")
    energy = directory / "energy.csv"
    original = (ROOT / "linear-regression/data/energy.csv").read_text(encoding="utf-8")
    energy.write_text(original.replace("\n3,7.1\n", "\n3,25\n"), encoding="utf-8")
    return {("data-preprocessing", "reordered.json"): sensors, ("linear-regression", "outlier.json"): energy}


def verify(directory):
    rules = json.loads((ROOT / "assessment/data/expected.json").read_text(encoding="utf-8"))
    if {k: set(v) for k, v in RUNS.items()} != {k: set(v) for k, v in rules.items()}:
        raise ValueError("实验及文件清单与评测规则不一致")
    inputs = prepare_inputs(directory)
    total = 0
    for case in ("assessment", *RUNS):
        subprocess.run(
            ["docker", "build", "-q", "--build-arg", f"CASE={case}", "-t", image(case), str(ROOT)],
            check=True, timeout=300, stdout=subprocess.DEVNULL,
        )
        if case == "assessment":
            continue
        submission = directory / case
        submission.mkdir()
        for filename, args in RUNS[case].items():
            source = inputs.get((case, filename))
            output = run(case, args, source, f"/lab/data/{source.name}" if source else None)
            (submission / filename).write_bytes(output)
        report = json.loads(run("assessment", [case], submission, "/submission"))
        passed = {item["file"] for item in report["files"] if item["status"] == "passed"}
        if report["status"] != "passed" or passed != set(RUNS[case]):
            raise ValueError(report)
        total += len(passed)
        print(f"{case}: {len(passed)} passed", flush=True)
    print(f"{len(RUNS)} labs, {total} files passed")


if __name__ == "__main__":
    with tempfile.TemporaryDirectory(prefix="lqedu-cases-") as temp:
        verify(Path(temp))
