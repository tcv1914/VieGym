"""Food ETL (F0-F6): viendinhduong_mon_an.json -> viegym_foods_v1.json."""
from __future__ import annotations

import re
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from common import (  # noqa: E402
    DATASET_VERSION, DATASETS_DIR, REPO_ROOT, BuildError, collapse_ws, dedupe_slugs, normalize_search,
    read_json, sha256_file, slugify, write_json,
)

MAP_DIR = DATASETS_DIR / "nutrition" / "mappings"
REVIEW_DIR = DATASETS_DIR / "nutrition" / "review"
EXPORT_DIR = DATASETS_DIR / "exports"

SOURCE = "VIENDINHDUONG"
ATTRIBUTION = ("Viện Dinh dưỡng Quốc gia — Tra cứu giá trị dinh dưỡng món ăn (viendinhduong.vn), "
               "dùng cho mục đích học thuật")
DATA_SOURCE = "VIENDINHDUONG"  # mã ngắn, cột DB foods.data_source varchar(60)
SERVING_UNIT = "phần"
SERVING_DESCRIPTION = "1 phần ăn theo nguồn"
_NUM = re.compile(r"^\d+(\.\d+)?$")


def parse_amount(value):
    """Trả (số|None, lỗi|None). '' / None -> thiếu; số âm -> lỗi."""
    if value is None or value == "":
        return None, "thiếu"
    if isinstance(value, bool):
        return None, "không phải số"
    if isinstance(value, (int, float)):
        return (float(value), None) if value >= 0 else (None, f"âm: {value}")
    if isinstance(value, str) and _NUM.match(value.strip()):
        return float(value), None
    return None, f"không phải số không âm: {value!r}"


def macro_deviation(kcal: float, protein: float, carbs: float, fat: float) -> float:
    """|kcal - (4P+4C+9F)| / kcal."""
    return abs(kcal - (4 * protein + 4 * carbs + 9 * fat)) / kcal


def extract_macros(item: dict, nutrient_cfg: dict):
    """-> (values, reasons). Component chỉ nhận khi key + nameEn + đơn vị khớp mapping."""
    values, reasons = {}, []
    for macro, spec in nutrient_cfg["macros"].items():
        comp = None
        for c in item.get("nutritional_components", []):
            if c.get("key") in spec["keys"] and str(c.get("nameEn", "")).strip().lower() in spec["names"] \
                    and str(c.get("unit_name", "")).strip().lower() == spec["unit"]:
                comp = c
                break
        raw = comp.get("amount") if comp else None
        if comp is None and spec.get("fallback_field"):
            raw = item.get(spec["fallback_field"])
        val, err = parse_amount(raw)
        if err:
            reasons.append(f"{macro} {err}")
        else:
            values[macro] = round(val, 2)
    return values, reasons


def build(source: dict, cat_cfg: dict, nutrient_cfg: dict, source_version: str) -> dict:
    tol = nutrient_cfg["macro_sanity_tolerance"]
    region_by_id = {r["id"]: r["code"] for r in source["regions"]}
    cats = cat_cfg["categories"]
    unknown_cats = sorted({i["category_id"] for i in source["data"] if i["category_id"] not in cats})
    if unknown_cats:
        raise BuildError(f"Danh mục nguồn chưa có trong food_category_mapping.json: {unknown_cats}")

    rows, excluded, outliers = [], [], []
    for it in sorted(source["data"], key=lambda i: i["code"]):
        name = collapse_ws(it.get("name_vi") or "")
        values, reasons = extract_macros(it, nutrient_cfg)
        region = region_by_id.get(it.get("food_area_id"))
        if not region:
            reasons.append("vùng không xác định")
        if not name or len(name) > 150:
            reasons.append("tên rỗng hoặc quá 150 ký tự")
        if "calories" in values and values["calories"] <= 0:
            reasons.append("calories <= 0 (khẩu phần không hợp lệ)")
        if reasons:
            excluded.append({"importKey": f"{SOURCE}:{it['code']}", "name": name, "reasons": reasons})
            continue
        dev = macro_deviation(values["calories"], values["protein"], values["carbs"], values["fat"])
        outlier = dev > tol
        if outlier:
            outliers.append({
                "importKey": f"{SOURCE}:{it['code']}", "name": name, "calories": values["calories"],
                "atwater": round(4 * values["protein"] + 4 * values["carbs"] + 9 * values["fat"], 1),
                "deviation": round(dev, 4),
            })
        rows.append((it, name, region, values, outlier))

    slugs = dedupe_slugs([(f"{SOURCE}:{it['code']}", slugify(name)) for it, name, *_ in rows])
    foods = []
    for it, name, region, v, outlier in rows:
        key = f"{SOURCE}:{it['code']}"
        cat = cats[it["category_id"]]
        name_en = collapse_ws(it.get("name_en") or "") or None
        grams = None  # nguồn không ghi gram: không suy đoán
        foods.append({
            "importKey": key,
            "source": SOURCE,
            "sourceExternalId": it["code"],
            "sourceVersion": source_version,
            "name": name,
            "nameEn": name_en,
            "searchName": normalize_search(f"{name} {name_en or ''}"),
            "slug": slugs[key],
            "category": cat["code"],
            "categoryName": cat["nameVi"],
            "region": region,
            "servingAmount": 1,
            "servingUnit": SERVING_UNIT,
            "servingDescription": SERVING_DESCRIPTION,
            "gramsPerServing": grams,
            "caloriesPerServing": v["calories"],
            "proteinGPerServing": v["protein"],
            "carbsGPerServing": v["carbs"],
            "fatGPerServing": v["fat"],
            "dataSource": DATA_SOURCE,
            "sourceNote": ATTRIBUTION,
            "estimated": grams is None or outlier,
            "visibility": "HIDDEN" if outlier else "PUBLIC",
        })
    dup: dict[str, list] = {}
    for f in foods:
        dup.setdefault(normalize_search(f["name"]), []).append(
            {"importKey": f["importKey"], "region": f["region"], "kcal": f["caloriesPerServing"]})
    duplicates = [{"name": k, "records": v} for k, v in sorted(dup.items()) if len(v) > 1]
    return {
        "foods": foods,
        "reports": {"macro_outliers": outliers, "excluded_foods": excluded, "duplicate_names": duplicates},
    }


def run(repo_root: Path = REPO_ROOT, export_dir: Path = EXPORT_DIR, review_dir: Path = REVIEW_DIR) -> dict:
    manifest = read_json(DATASETS_DIR / "manifests" / "nutrition_sources.json")
    src = next(s for s in manifest["sources"] if s["source"] == SOURCE)
    required = ["url", "sourceVersion", "downloadedAt", "license", "dataFile", "dataChecksum",
                "redistributionAllowed", "mediaAllowed"]
    missing = [k for k in required if k not in src or src[k] in (None, "")]
    if missing:
        raise BuildError(f"nutrition_sources.json thiếu {missing}")
    if sha256_file(repo_root / src["dataFile"]) != src["dataChecksum"]:
        raise BuildError("Checksum món ăn đổi so với manifest; chạy pin_sources.py nếu có chủ đích")
    out = build(read_json(repo_root / src["dataFile"]), read_json(MAP_DIR / "food_category_mapping.json"),
                read_json(MAP_DIR / "nutrient_mapping.json"), src["sourceVersion"])
    for name, data in out["reports"].items():
        write_json(review_dir / f"{name}.json", data)
    write_json(export_dir / "viegym_foods_v1.json",
               {"dataset": "foods", "version": DATASET_VERSION, "count": len(out["foods"]), "items": out["foods"]})
    return out


def main() -> int:
    try:
        out = run()
    except BuildError as e:
        print(f"[build_foods] LỖI: {e}", file=sys.stderr)
        return 1
    foods = out["foods"]
    pub = sum(1 for f in foods if f["visibility"] == "PUBLIC")
    print(f"[build_foods] {len(foods)} món (PUBLIC {pub}, HIDDEN {len(foods) - pub}), "
          f"loại {len(out['reports']['excluded_foods'])}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
