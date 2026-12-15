import build_foods as bf
from common import read_json
from build_foods import MAP_DIR

CAT = read_json(MAP_DIR / "food_category_mapping.json")
NUT = read_json(MAP_DIR / "nutrient_mapping.json")
CAT_ID = next(iter(CAT["categories"]))


def comp(key, name_en, amount, unit):
    return {"key": key, "nameEn": name_en, "amount": amount, "unit_name": unit}


def item(code, kcal=200, p=10, c=20, f=8, name="Món thử"):
    comps = [comp("nang-luong", "Energy", kcal, "Kcal"), comp("chat-dam", "Protein", p, "g"),
             comp("chat-beo", "Lipid", f, "g"), comp("chat-bot-duong", "Glucid", c, "g")]
    return {"code": code, "name_vi": name, "name_en": "Test", "category_id": CAT_ID, "food_area_id": "r1",
            "total_energy": kcal, "nutritional_components": [x for x in comps if x["amount"] is not None]}


def build(*items):
    src = {"regions": [{"id": "r1", "code": "VPF"}], "data": list(items)}
    return bf.build(src, CAT, NUT, "t")


def test_macro_deviation():
    assert bf.macro_deviation(200, 10, 20, 8) == abs(200 - (40 + 80 + 72)) / 200


def test_ok_food_and_grams_never_invented():
    out = build(item("A-1"))["foods"][0]
    assert out["visibility"] == "PUBLIC" and out["gramsPerServing"] is None and out["estimated"] is True
    assert out["servingAmount"] == 1 and out["slug"] == "mon-thu"
    assert out["sourceNote"].startswith("Viện Dinh dưỡng")


def test_macro_outlier_hidden():
    out = build(item("A-1", kcal=100, p=10, c=20, f=8))     # atwater 192 vs 100
    assert out["foods"][0]["visibility"] == "HIDDEN" and out["foods"][0]["estimated"] is True
    assert [o["importKey"] for o in out["reports"]["macro_outliers"]] == ["VIENDINHDUONG:A-1"]


def test_within_tolerance_public():
    assert build(item("A-1", kcal=192, p=10, c=20, f=8))["foods"][0]["visibility"] == "PUBLIC"
    assert build(item("A-2", kcal=170, p=10, c=20, f=8))["foods"][0]["visibility"] == "PUBLIC"   # lệch 13%
    assert build(item("A-3", kcal=165, p=10, c=20, f=8))["foods"][0]["visibility"] == "HIDDEN"   # lệch 16.4%


def test_excluded_negative_zero_missing():
    out = build(item("A-1", kcal=0, p=0, c=0, f=0), item("A-2", p=-1), item("A-3", f=None), item("A-4", c="x"))
    assert out["foods"] == []
    reasons = {e["importKey"]: " ".join(e["reasons"]) for e in out["reports"]["excluded_foods"]}
    assert "calories" in reasons["VIENDINHDUONG:A-1"]
    assert "âm" in reasons["VIENDINHDUONG:A-2"]
    assert "thiếu" in reasons["VIENDINHDUONG:A-3"]
    assert "không phải số" in reasons["VIENDINHDUONG:A-4"]


def test_mislabelled_component_ignored():
    it = item("A-1")
    it["nutritional_components"][3] = comp("chat-bot-duong", "Lipid", 20, "g")   # nhãn sai
    assert build(it)["foods"] == []


def test_slug_dedupe():
    foods = build(item("A-1"), item("A-2"))["foods"]
    assert [f["slug"] for f in foods] == ["mon-thu", "mon-thu-2"]
