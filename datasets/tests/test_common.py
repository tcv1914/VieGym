import pytest

from common import (EQUIPMENT_CODES, MUSCLE_CODES, dedupe_slugs, dumps, is_compatible, normalize_search,
                    selectable, sha256_bytes, slugify)


def test_normalize_search_vietnamese():
    assert normalize_search("  Đùi   TRƯỚC  Gập Bụng ") == "dui truoc gap bung"
    assert normalize_search("Đẩy ngực dốc lên") == "day nguc doc len"
    assert normalize_search("") == ""


def test_slugify():
    assert slugify("Barbell Bench Press - Medium Grip") == "barbell-bench-press-medium-grip"
    assert slugify("Hít xà đơn (Pull-Up)") == "hit-xa-don-pull-up"
    assert slugify("3/4 Sit-Up") == "3-4-sit-up"


def test_dedupe_slugs_deterministic():
    pairs = [("a", "squat"), ("b", "squat"), ("c", "squat"), ("d", "squat-2")]
    r = dedupe_slugs(pairs)
    assert r["a"] == "squat" and r["b"] == "squat-2" and r["c"] == "squat-3"
    assert len(set(r.values())) == 4
    assert dedupe_slugs(pairs) == r


def test_dumps_deterministic_format():
    out = dumps({"b": 1, "a": "đ"})
    assert out == '{\n  "a": "đ",\n  "b": 1\n}\n'
    assert sha256_bytes(out.encode()) == sha256_bytes(dumps({"a": "đ", "b": 1}).encode())


def test_canonical_counts():
    assert len(EQUIPMENT_CODES) == 20 and len(MUSCLE_CODES) == 20


def ex(*codes, vis="PUBLIC"):
    return {"equipment": [{"code": c, "required": True} for c in codes], "visibility": vis}


def test_is_compatible():
    assert is_compatible(ex("DUMBBELL", "BENCH"), {"DUMBBELL", "BENCH"})
    assert not is_compatible(ex("DUMBBELL", "ADJUSTABLE_BENCH"), {"DUMBBELL", "BENCH"})
    assert not is_compatible(ex("CABLE_MACHINE"), {"DUMBBELL", "BENCH"})
    assert is_compatible(ex("BODYWEIGHT"), set())
    assert not is_compatible(ex("PULL_UP_BAR"), set())


def test_selectable_excludes_hidden():
    items = [ex("BODYWEIGHT"), ex("BODYWEIGHT", vis="HIDDEN")]
    assert len(selectable(items)) == 1
