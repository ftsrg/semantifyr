import json
import pathlib
import re
import sys

output = pathlib.Path(sys.argv[1])


def size(metrics, level):
    found = metrics[level]
    return f"{found['variables']}/{found['operations']}/{found['expressions']}"


def flattened_text(case_directory):
    model = case_directory / "pipeline" / "flattened.semantifyr"
    if not model.exists():
        return None
    return model.read_text()


for optimization_directory in sorted(output.iterdir()):
    for shape_directory in sorted(optimization_directory.iterdir()):
        for model_directory in sorted(shape_directory.iterdir()):
            log = (model_directory / "verify.log").read_text()
            stage = re.findall(r"Evaluated .*", log) + re.findall(r"Phase: patterns done in .*", log)
            errors = [line for line in log.splitlines() if line.startswith("error")]
            for case_directory in sorted(path for path in model_directory.iterdir() if path.is_dir()):
                report_path = case_directory / "report.json"
                if not report_path.exists():
                    print(optimization_directory.name, shape_directory.name, case_directory.name, "no report")
                    continue
                report = json.loads(report_path.read_text())
                result = report["result"]
                metrics = result["metrics"]["verifier"]["compilation"]
                text = flattened_text(case_directory) or ""
                tracers = len(re.findall(r"var __transition_tracer\d+", text))
                same = ""
                if shape_directory.name != "today":
                    today = optimization_directory / "today" / model_directory.name / case_directory.name / "pipeline" / "flattened.semantifyr"
                    if today.exists():
                        same = "flattened=today" if today.read_text() == text else "flattened!=today"
                print(
                    optimization_directory.name,
                    shape_directory.name,
                    case_directory.name.split(".")[-1],
                    result["verdict"],
                    "inlined", size(metrics, "inlinedSize"),
                    "flattened", size(metrics, "flattenedSize"),
                    "tracers", tracers,
                    same,
                )
            for line in stage:
                print("   stage:", line)
            for line in errors:
                print("   ", line[:300])
