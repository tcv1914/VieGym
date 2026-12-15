"""Chạy toàn bộ pipeline: exercise + food + build_info.json. Lỗi mapping -> exit 1."""
from __future__ import annotations

import datetime as dt
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import build_exercises  # noqa: E402
import build_foods  # noqa: E402
from common import DATASET_VERSION, DATASETS_DIR, REPO_ROOT, BuildError, read_json, write_json  # noqa: E402


def write_build_info(ex_out: dict, food_out: dict, export_dir: Path = DATASETS_DIR / "exports") -> dict:
    sources = (read_json(DATASETS_DIR / "manifests/exercise_sources.json")["sources"]
               + read_json(DATASETS_DIR / "manifests/nutrition_sources.json")["sources"])
    ex, foods = ex_out["exercises"], food_out["foods"]
    info = {
        "datasetVersion": DATASET_VERSION,
        "builtAt": dt.datetime.now(dt.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "inputChecksums": {s["source"]: s["dataChecksum"] for s in sources},
        "counts": {
            "equipment": len(ex_out["equipment"]),
            "muscleGroups": len(ex_out["muscles"]),
            "exercises": len(ex),
            "exercisesPublic": sum(1 for x in ex if x["visibility"] == "PUBLIC"),
            "exercisesHidden": sum(1 for x in ex if x["visibility"] == "HIDDEN"),
            "exercisesExcluded": len(ex_out["reports"]["excluded_records"]),
            "exercisesMovementPatternNull": sum(1 for x in ex if x["movementPattern"] is None),
            "foods": len(foods),
            "foodsPublic": sum(1 for f in foods if f["visibility"] == "PUBLIC"),
            "foodsHidden": sum(1 for f in foods if f["visibility"] == "HIDDEN"),
            "foodsExcluded": len(food_out["reports"]["excluded_foods"]),
        },
    }
    write_json(export_dir / "build_info.json", info)
    return info


def main() -> int:
    try:
        ex_out = build_exercises.run()
        food_out = build_foods.run()
    except BuildError as e:
        print(f"[build_all] LỖI: {e}", file=sys.stderr)
        return 1
    info = write_build_info(ex_out, food_out)
    print("[build_all] OK", info["counts"])
    return 0


if __name__ == "__main__":
    sys.exit(main())
