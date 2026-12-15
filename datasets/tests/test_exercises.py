import pytest

import build_exercises as be
from common import BuildError

VERSIONS = {"FREE_EXERCISE_DB": "t", "HASANEYLDRM": "t"}
CFG = be.load_config()


def hasan(id_, name, equipment, target="pectorals", secondary=None):
    return {"id": id_, "name": name, "equipment": equipment, "target": target, "secondary_muscles": secondary or [],
            "category": "chest", "body_part": "chest"}


def fedb(id_, name, equipment, primary=("chest",), secondary=(), level="beginner", mechanic="compound", category="strength"):
    return {"id": id_, "name": name, "equipment": equipment, "primaryMuscles": list(primary),
            "secondaryMuscles": list(secondary), "level": level, "mechanic": mechanic, "category": category}


def run(fe=(), ha=(), drafts=None):
    return be.build(list(fe), list(ha), drafts or {}, CFG, VERSIONS)


def by_key(out):
    return {x["importKey"]: x for x in out["exercises"]}


def eq(x):
    return {e["code"] for e in x["equipment"]}


def test_unmapped_equipment_fails():
    with pytest.raises(BuildError) as e:
        run(ha=[hasan("1", "mystery press", "antigravity boots")])
    assert "antigravity boots" in str(e.value)
    assert e.value.unmapped["equipment"] == ["HASANEYLDRM:antigravity boots"]


def test_unmapped_muscle_fails():
    with pytest.raises(BuildError) as e:
        run(ha=[hasan("1", "x curl", "dumbbell", target="third eye")])
    assert e.value.unmapped["muscle"] == ["HASANEYLDRM:third eye"]


def test_never_defaults_to_machine():
    out = run(ha=[hasan("1", "x", "hammer"), hasan("2", "y", "tire"), hasan("3", "assisted stretch", "assisted")])
    assert out["exercises"] == []
    assert len(out["reports"]["excluded_records"]) == 3


def test_weighted_name_rules():
    out = by_key(run(ha=[hasan("1", "weighted pull-up", "weighted", target="lats"),
                         hasan("2", "weighted squat", "weighted", target="glutes")]))
    assert eq(out["HASANEYLDRM:1"]) == {"PULL_UP_BAR"}
    assert "HASANEYLDRM:2" not in out


def test_multi_equipment_overrides():
    out = by_key(run(ha=[
        hasan("1", "barbell bench press", "barbell"),
        hasan("2", "dumbbell incline press", "dumbbell"),
        hasan("3", "pull-up", "body weight", target="lats"),
        hasan("4", "leg press", "leverage machine", target="glutes"),
        hasan("5", "smith machine bench press", "smith machine"),
        hasan("6", "ez barbell curl", "barbell", target="biceps"),
        hasan("7", "triceps dip", "body weight", target="triceps"),
        hasan("8", "push-up", "body weight"),
        hasan("9", "cable fly", "cable"),
        hasan("10", "decline sit-up", "body weight", target="abs"),
    ]))
    assert eq(out["HASANEYLDRM:1"]) == {"BARBELL", "BENCH"}
    assert eq(out["HASANEYLDRM:2"]) == {"DUMBBELL", "ADJUSTABLE_BENCH"}
    assert eq(out["HASANEYLDRM:3"]) == {"PULL_UP_BAR"}
    assert eq(out["HASANEYLDRM:4"]) == {"LEG_PRESS"}
    assert eq(out["HASANEYLDRM:5"]) == {"SMITH_MACHINE", "BENCH"}
    assert eq(out["HASANEYLDRM:6"]) == {"EZ_BAR"}
    assert eq(out["HASANEYLDRM:7"]) == {"DIP_STATION"}
    assert eq(out["HASANEYLDRM:8"]) == {"BODYWEIGHT"}
    assert eq(out["HASANEYLDRM:9"]) == {"CABLE_MACHINE"}
    assert eq(out["HASANEYLDRM:10"]) == {"BODYWEIGHT"}


def test_visibility_and_vi_drafts():
    drafts = {"1": {"id": "1", "name_vi": "Đẩy ngực (Bench Press)", "steps_vi": ["Nằm xuống."], "mistakes_vi": ["Nảy tạ."]}}
    out = by_key(run(ha=[hasan("1", "bench press", "barbell"), hasan("2", "dumbbell fly", "dumbbell")], drafts=drafts))
    a, b = out["HASANEYLDRM:1"], out["HASANEYLDRM:2"]
    assert a["visibility"] == "PUBLIC" and a["nameVi"] == "Đẩy ngực"
    assert a["searchName"] == "bench press day nguc"
    assert b["visibility"] == "HIDDEN" and b["nameVi"] is None and b["instructionSteps"] == []
    assert a["verified"] is False and a["media"] == []
    assert a["nameEn"] == "Bench Press"


def test_merge_exact_and_conflict():
    out = run(
        ha=[hasan("1", "dumbbell fly", "dumbbell"), hasan("2", "cable curl", "cable", target="biceps")],
        fe=[fedb("Dumbbell_Fly", "Dumbbell Fly", "dumbbell", level="expert"),
            fedb("Cable_Curl", "Cable Curl", "dumbbell", primary=("biceps",))],
    )
    items = by_key(out)
    assert "FREE_EXERCISE_DB:Dumbbell_Fly" not in items          # đã merge vào hasan
    assert items["HASANEYLDRM:1"]["difficulty"] == "ADVANCED"      # lấy level FEDB
    assert "FREE_EXERCISE_DB:Cable_Curl" in items                  # xung đột: giữ riêng
    assert items["FREE_EXERCISE_DB:Cable_Curl"]["visibility"] == "HIDDEN"
    assert len(out["reports"]["merge_conflicts"]) == 1
    assert len(out["reports"]["merged_pairs"]) == 1


def test_shoulder_mapping_and_primary_required():
    out = by_key(run(ha=[hasan("1", "dumbbell lateral raise", "dumbbell", target="delts"),
                         hasan("2", "dumbbell press", "dumbbell", target="delts", secondary=["triceps", "wrists"]),
                         hasan("3", "neck thing", "dumbbell", target="serratus anterior")]))
    assert out["HASANEYLDRM:1"]["muscleGroups"][0]["code"] == "SIDE_DELTS"
    assert [m["code"] for m in out["HASANEYLDRM:2"]["muscleGroups"]] == ["FRONT_DELTS", "TRICEPS"]
    assert "HASANEYLDRM:3" not in out


def test_slug_unique():
    out = run(ha=[hasan("1", "dumbbell fly", "dumbbell"), hasan("2", "dumbbell fly", "dumbbell")])
    assert sorted(x["slug"] for x in out["exercises"]) == ["dumbbell-fly", "dumbbell-fly-2"]


def test_title_case():
    assert be.title_case("3/4 sit-up") == "3/4 Sit-Up"
    assert be.title_case("ez barbell curl on bench") == "EZ Barbell Curl on Bench"


def test_movement_pattern_whitelist():
    out = run(ha=[hasan("1", "barbell bench press", "barbell"), hasan("2", "walking lunge", "body weight", target="glutes"),
                  hasan("3", "weird thing", "body weight", target="glutes")])
    p = {x["sourceExternalId"]: x["movementPattern"] for x in out["exercises"]}
    assert p["1"] == "HORIZONTAL_PUSH" and p["2"] == "LUNGE" and p["3"] is None


# ----------------------------------------------------------------------------- legacy V5 (VieGym biên soạn)

import extract_legacy_vi as lv  # noqa: E402
import validate as val  # noqa: E402

SQL = """-- chú thích 'không phải chuỗi'
INSERT INTO exercises (id, code, name, name_search, muscle_group, equipment, difficulty,
                       instructions, common_mistakes, thumbnail_url)
VALUES
    ('u1', 'bench-x', 'Đẩy ngực (Bench X)', 'x', 'CHEST', 'BARBELL', 'INTERMEDIATE', 'Bước 1: nằm ngửa, tay''s rộng.
Bước 2: đẩy; (xong), rồi hạ.

Bước 3: lặp lại.', 'Nảy đòn;
Nhấc mông.', 'exercises/0025-AbC.jpg'),
    ('u2', 'plank', 'Plank', 'plank', 'ABS', 'NONE', 'BEGINNER', 'Giữ thân thẳng.', NULL, NULL);
"""


def test_legacy_parse_escapes_multiline_and_skips_no_media():
    out = lv.extract(SQL)
    assert list(out) == ["0025"]  # plank không có media -> bỏ
    r = out["0025"]
    assert r["legacyCode"] == "bench-x" and r["difficulty"] == "INTERMEDIATE"
    assert r["nameVi"] == "Đẩy ngực (Bench X)"
    assert r["instructionSteps"] == ["Bước 1: nằm ngửa, tay's rộng.", "Bước 2: đẩy; (xong), rồi hạ.", "Bước 3: lặp lại."]
    assert r["commonMistakes"] == ["Nảy đòn;", "Nhấc mông."]


def test_legacy_tuple_arity_mismatch_fails():
    with pytest.raises(BuildError):
        lv.extract(SQL.replace("'u2', 'plank',", "'u2',"))


def test_legacy_priority_over_draft_and_legacy_code():
    drafts = {"1": {"id": "1", "name_vi": "Nháp máy", "steps_vi": ["Bước máy."], "mistakes_vi": ["Lỗi máy."]}}
    legacy = {"1": {"legacyCode": "bench-x", "nameVi": "Đẩy ngực (Bench Press)", "instructionSteps": ["Bước tay."],
                    "commonMistakes": ["Lỗi tay."], "difficulty": "ADVANCED"}}
    out = by_key(be.build([], [hasan("1", "bench press", "barbell"), hasan("2", "dumbbell fly", "dumbbell")],
                          drafts, CFG, VERSIONS, legacy))
    a, b = out["HASANEYLDRM:1"], out["HASANEYLDRM:2"]
    assert a["nameVi"] == "Đẩy ngực" and a["instructionSteps"] == ["Bước tay."] and a["commonMistakes"] == ["Lỗi tay."]
    assert a["difficulty"] == "ADVANCED" and a["legacyCode"] == "bench-x" and a["visibility"] == "PUBLIC"
    assert b["legacyCode"] == "ds-2" and b["visibility"] == "HIDDEN"  # không có legacy: mã V16


def test_legacy_alone_makes_public_and_fedb_has_no_legacy_code():
    legacy = {"1": {"legacyCode": "x", "nameVi": "Bài X", "instructionSteps": ["a"], "commonMistakes": [],
                    "difficulty": "BEGINNER"}}
    out = by_key(be.build([fedb("F1", "Cable Fly", "cable")], [hasan("1", "bench press", "barbell")], {}, CFG, VERSIONS, legacy))
    assert out["HASANEYLDRM:1"]["visibility"] == "PUBLIC"
    assert out["FREE_EXERCISE_DB:F1"]["legacyCode"] is None


def test_safety_notes_and_golden_flag():
    ha = [hasan("1", "bench press", "barbell")]
    legacy = {"1": {"legacyCode": "x", "nameVi": "Bài X", "instructionSteps": ["a"], "commonMistakes": [], "difficulty": "BEGINNER"}}
    out = be.build([], ha, {}, CFG, VERSIONS, legacy, {"HASANEYLDRM:1": ["Khởi động kỹ."]})
    x = by_key(out)["HASANEYLDRM:1"]
    assert x["safetyNotes"] == ["Khởi động kỹ."] and x["goldenCandidate"] is True and x["verified"] is False
    with pytest.raises(BuildError):
        be.build([], ha, {}, CFG, VERSIONS, legacy, {"HASANEYLDRM:999": ["x"]})


def test_length_checks():
    assert val.check_lengths("k", {"a": "x" * 61}, {"a": 60}) and not val.check_lengths("k", {"a": "x" * 60}, {"a": 60})
    foods = [{"importKey": "A:1", "slug": "s", "name": "n", "searchName": "n", "category": "c", "servingAmount": 1,
              "caloriesPerServing": 100, "proteinGPerServing": 10, "carbsGPerServing": 10, "fatGPerServing": 2.2,
              "dataSource": "D" * 61, "sourceNote": "N" * 301, "gramsPerServing": None, "estimated": True,
              "visibility": "PUBLIC"}]
    errs = val.validate_foods(foods)
    assert any("dataSource dài" in e for e in errs) and any("sourceNote dài" in e for e in errs)


def test_committed_export_lengths_and_data_source():
    import build_foods as bf
    assert len(bf.DATA_SOURCE) <= 60 and bf.DATA_SOURCE == "VIENDINHDUONG" and len(bf.ATTRIBUTION) <= 300


def test_authored_viegym_records_and_slug_priority():
    authored = {"plank": {"legacyCode": "plank", "nameEn": "Plank", "nameVi": "Plank", "instructionSteps": ["Giữ thân thẳng."],
                          "commonMistakes": ["Võng lưng."], "difficulty": "BEGINNER"}}
    meta = {"plank": {"primary": ["ABS"], "secondary": ["OBLIQUES"], "equipment": ["BODYWEIGHT"], "movementPattern": "ANTI_ROTATION"}}
    out = by_key(be.build([fedb("Plank", "Plank", "body only", primary=("abdominals",))], [], {}, CFG, VERSIONS,
                          authored=authored, authored_meta=meta))
    a = out["VIEGYM:plank"]
    assert a["source"] == "VIEGYM" and a["sourceExternalId"] == "plank" and a["legacyCode"] == "plank"
    assert a["visibility"] == "PUBLIC" and a["nameEn"] == "Plank" and a["movementPattern"] == "ANTI_ROTATION"
    assert [m["code"] for m in a["muscleGroups"]] == ["ABS", "OBLIQUES"] and a["slug"] == "plank"
    assert out["FREE_EXERCISE_DB:Plank"]["slug"] == "plank-2"


def test_authored_merges_into_identical_hasan():
    authored = {"x": {"legacyCode": "x", "nameEn": "Dead Bug", "nameVi": "X", "instructionSteps": ["a"],
                      "commonMistakes": [], "difficulty": "BEGINNER"}}
    meta = {"x": {"primary": ["ABS"], "equipment": ["BODYWEIGHT"]}}
    out = by_key(be.build([], [hasan("1", "dead bug", "body weight", target="abs")], {}, CFG, VERSIONS,
                          authored=authored, authored_meta=meta))
    assert list(out) == ["HASANEYLDRM:1"] and out["HASANEYLDRM:1"]["legacyCode"] == "x"


def test_extract_authored_name_en():
    legacy, authored = lv.extract_all(SQL.replace("'u2', 'plank', 'Plank'", "'u2', 'plank', 'Giữ plank (Plank Hold)'"))
    assert authored["plank"]["nameEn"] == "Plank Hold" and list(legacy) == ["0025"]
