import pytest

import build_exercises as be
import build_foods as bf
import validate as v
from common import REPO_ROOT, read_json

RAW = (REPO_ROOT / "exercises-dataset-main/data/exercises.json").is_file() \
    and (REPO_ROOT / "data/external/free-exercise-db/exercises.json").is_file() \
    and (REPO_ROOT / "data/viendinhduong_mon_an.json").is_file()


@pytest.mark.skipif(not RAW, reason="raw cục bộ không có")
def test_determinism(tmp_path):
    outs = []
    for i in range(2):
        d = tmp_path / f"run{i}"
        be.run(export_dir=d / "exports", review_dir=d / "review")
        bf.run(export_dir=d / "exports", review_dir=d / "nrev")
        outs.append(d)
    names = sorted(p.name for p in (outs[0] / "exports").iterdir())
    assert len(names) == 4
    for n in names:
        assert (outs[0] / "exports" / n).read_bytes() == (outs[1] / "exports" / n).read_bytes(), n
    for n in sorted(p.name for p in (outs[0] / "review").iterdir()):
        assert (outs[0] / "review" / n).read_bytes() == (outs[1] / "review" / n).read_bytes(), n


@pytest.mark.skipif(not RAW, reason="raw cục bộ không có")
def test_committed_exports_match_build(tmp_path):
    be.run(export_dir=tmp_path, review_dir=tmp_path / "r")
    for n in ("viegym_exercises_v1.json", "viegym_equipment_v1.json", "viegym_muscle_groups_v1.json"):
        assert (tmp_path / n).read_bytes() == (v.EXPORT_DIR / n).read_bytes(), n


def test_committed_exports_pass_all_gates():
    assert v.run() == []


def test_golden_fixtures_on_exports():
    items = read_json(v.EXPORT_DIR / "viegym_exercises_v1.json")["items"]
    assert v.validate_golden_fixtures(items) == []
    names = {x["nameEn"]: x for x in items}
    assert {e["code"] for e in names["Barbell Bench Press"]["equipment"]} == {"BARBELL", "BENCH"}
    assert {e["code"] for e in names["Incline Dumbbell Press"]["equipment"]} == {"DUMBBELL", "ADJUSTABLE_BENCH"}
    assert {e["code"] for e in names["Pull-Up"]["equipment"]} == {"PULL_UP_BAR"}


def test_golden_fixtures_detect_regressions():
    items = read_json(v.EXPORT_DIR / "viegym_exercises_v1.json")["items"]
    broken = [dict(x) for x in items]
    for x in broken:
        if x["nameEn"] == "Barbell Bench Press":
            x["equipment"] = [{"code": "BARBELL", "required": True}]
    assert any("Barbell Bench Press" in e or "BARBELL" in e for e in v.validate_golden_fixtures(broken))


def test_validator_catches_bad_records():
    items = read_json(v.EXPORT_DIR / "viegym_exercises_v1.json")["items"]
    eqs = read_json(v.EXPORT_DIR / "viegym_equipment_v1.json")["items"]
    mus = read_json(v.EXPORT_DIR / "viegym_muscle_groups_v1.json")["items"]
    bad = dict(items[0], muscleGroups=[{"code": "CHEST", "role": "SECONDARY"}], media=[{"url": "x"}],
               visibility="PUBLIC", nameVi=None)
    errs = v.validate_exercises([bad] + items[1:], eqs, mus)
    text = " ".join(errs)
    assert "PRIMARY" in text and "media" in text and "nameVi" in text


def test_hidden_flagged_and_not_selectable():
    items = read_json(v.EXPORT_DIR / "viegym_exercises_v1.json")["items"]
    hidden = [x for x in items if x["visibility"] == "HIDDEN"]
    assert hidden and all(x["nameVi"] is None or not x["instructionSteps"] for x in hidden)
    from common import selectable
    assert not {x["importKey"] for x in hidden} & {x["importKey"] for x in selectable(items)}


def test_manifests_complete():
    for f in ("exercise_sources.json", "nutrition_sources.json"):
        assert v.check_manifest(read_json(v.DATASETS_DIR / "manifests" / f)) == []
