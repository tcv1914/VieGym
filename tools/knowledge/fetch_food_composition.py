"""Tai va chuan hoa Bang thanh phan thuc pham (nguyen lieu) tu Vien Dinh duong Quoc gia.

Chay: python -I tools/knowledge/fetch_food_composition.py [--refresh]
  - Tai API cong khai cua cong cu "Tra cuu gia tri dinh duong thuc pham"
    (<=1 request/giay, co cache theo trang).
  - Luu du lieu tho: data/external/food-composition-vn/raw.json (cache trang o _cache/).
  - Chuan hoa: knowledge/food-composition-vn/foods_raw.json
Chi dung thu vien chuan.
"""
import json
import sys
import time
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
RAW_DIR = ROOT / "data" / "external" / "food-composition-vn"
CACHE_DIR = RAW_DIR / "_cache"
OUT_DIR = ROOT / "knowledge" / "food-composition-vn"
BASE = "https://viendinhduong.vn"
API = BASE + "/api/fe/foodNatunal/getPageFoodData?page={page}&pageSize={size}"
PAGE_SIZE = 200
UA = "VieGymKnowledgeBot/0.1"
RETRIEVED_AT = "2026-11-30"
_last = [0.0]


def get(url, cache_file, refresh):
    if cache_file.exists() and not refresh:
        return json.loads(cache_file.read_text(encoding="utf-8"))
    for attempt in range(3):
        wait = 1.1 - (time.time() - _last[0])
        if wait > 0:
            time.sleep(wait)
        _last[0] = time.time()
        try:
            req = urllib.request.Request(url, headers={"User-Agent": UA, "Accept": "application/json"})
            with urllib.request.urlopen(req, timeout=60) as r:
                body = r.read().decode("utf-8")
            data = json.loads(body)
            cache_file.parent.mkdir(parents=True, exist_ok=True)
            cache_file.write_text(body, encoding="utf-8")
            return data
        except Exception as e:  # noqa: BLE001
            if attempt == 2:
                raise
            print("retry", url, e)
            time.sleep(2)


def fetch_all(refresh):
    pages, items, page, total = [], [], 1, None
    while True:
        url = API.format(page=page, size=PAGE_SIZE)
        d = get(url, CACHE_DIR / f"page_{page}_{PAGE_SIZE}.json", refresh)
        if total is None:
            total = d["total"]
        elif d["total"] != total:
            raise SystemExit("total changed during fetch; rerun with --refresh")
        rows = d["data"]
        pages.append({"url": url, "count": len(rows)})
        items.extend(rows)
        print(f"page {page}: {len(items)}/{total}")
        if not rows or len(items) >= total:
            break
        page += 1
    if len(items) != total or len({r["_id"] for r in items}) != total:
        raise SystemExit("missing or duplicate records")
    return {
        "source_url": BASE + "/vi/cong-cu-va-tien-ich/gia-tri-dinh-duong-thuc-pham",
        "api_url": BASE + "/api/fe/foodNatunal/getPageFoodData",
        "retrieved_at": RETRIEVED_AT,
        "total": total,
        "notes": "Du lieu API nguyen trang, khong sua.",
        "pages": pages,
        "data": items,
    }


# key API -> ten truong chuan hoa (don vi nam trong ten)
CORE = {
    "protein": "protein_g",
    "total-lipid-fat": "fat_g",
    "carbohydrate-by-difference": "carbs_g",
    "fibre-total-dietary": "fiber_g",
    "sugars-total": "sugar_g",
    "na": "sodium_mg",
    "ca": "calcium_mg",
    "fe": "iron_mg",
}
CORE_FIELDS = ["energy_kcal", "protein_g", "fat_g", "carbs_g", "fiber_g", "sugar_g",
               "sodium_mg", "calcium_mg", "iron_mg"]

RULES = {
    "source_document": "Regulation (EC) No 1924/2006 of the European Parliament and of the Council on nutrition and health claims made on foods (Annex: nutrition claims); NRV theo Regulation (EU) No 1169/2011 Annex XIII",
    "source_url": "https://eur-lex.europa.eu/eli/reg/2006/1924/oj",
    "basis": "Moi 100 g thuc pham. Ap nguong dang ran cho moi muc (khong phan biet chat long). Day la nhan tinh toan tu dong de truy xuat, khong phai tuyen bo dinh duong chinh thuc.",
    "tags": {
        "high_protein": "protein >= 20% nang luong (protein_g*4 / energy_kcal) VA protein_g >= 10 (dieu kien gram them cua VieGym: tranh gan nhan cho xi dau, sua, rau)",
        "source_of_protein": "protein >= 12% nang luong VA protein_g >= 5 (dieu kien gram them cua VieGym; va chua du high_protein)",
        "low_fat": "fat_g <= 3",
        "fat_free": "fat_g <= 0.5",
        "high_fiber": "fiber_g >= 6",
        "source_of_fiber": "fiber_g >= 3 (va chua du high_fiber)",
        "low_sugar": "sugar_g <= 5",
        "sugar_free": "sugar_g <= 0.5",
        "low_sodium": "sodium_mg <= 120",
        "very_low_sodium": "sodium_mg <= 40",
        "low_energy": "energy_kcal <= 40",
        "low_saturated_fat": "fatty_acids_total_saturated_g <= 1.5 va chiem <= 10% nang luong",
        "source_of_calcium": "calcium_mg >= 120 (15% NRV 800 mg)",
        "high_calcium": "calcium_mg >= 240 (30% NRV)",
        "source_of_iron": "iron_mg >= 2.1 (15% NRV 14 mg)",
        "high_iron": "iron_mg >= 4.2 (30% NRV)",
    },
    "null_policy": "Thieu chi so can thiet thi khong gan the tuong ung.",
}


def num(v):
    if v is None or isinstance(v, bool):
        return None
    if isinstance(v, (int, float)):
        return v
    s = str(v).strip().replace(",", ".")
    if s in ("", "-", "--"):
        return None
    try:
        return float(s)
    except ValueError:
        return None


def tags_for(p):
    t = []
    e, pr, fat, fib, sug, na = (p.get(k) for k in ("energy_kcal", "protein_g", "fat_g", "fiber_g", "sugar_g", "sodium_mg"))
    if pr is not None and e:
        share = pr * 4 / e
        if share >= 0.20 and pr >= 10:
            t.append("high_protein")
        elif share >= 0.12 and pr >= 5:
            t.append("source_of_protein")
    if fat is not None:
        if fat <= 3:
            t.append("low_fat")
        if fat <= 0.5:
            t.append("fat_free")
    if fib is not None:
        if fib >= 6:
            t.append("high_fiber")
        elif fib >= 3:
            t.append("source_of_fiber")
    if sug is not None:
        if sug <= 5:
            t.append("low_sugar")
        if sug <= 0.5:
            t.append("sugar_free")
    if na is not None:
        if na <= 120:
            t.append("low_sodium")
        if na <= 40:
            t.append("very_low_sodium")
    if e is not None and e <= 40:
        t.append("low_energy")
    sat = p.get("fatty_acids_total_saturated_g")
    if sat is not None and e and sat <= 1.5 and sat * 9 / e <= 0.10:
        t.append("low_saturated_fat")
    ca, fe = p.get("calcium_mg"), p.get("iron_mg")
    if ca is not None:
        if ca >= 240:
            t.append("high_calcium")
        elif ca >= 120:
            t.append("source_of_calcium")
    if fe is not None:
        if fe >= 4.2:
            t.append("high_iron")
        elif fe >= 2.1:
            t.append("source_of_iron")
    return t


def normalize(raw):
    items = []
    for r in raw["data"]:
        p = {k: None for k in CORE_FIELDS}
        p["energy_kcal"] = num(r.get("energy"))
        for n in r.get("nutrition") or []:
            key = n.get("key")
            if not key:
                continue
            unit = (n.get("unit") or "").strip()
            name = CORE.get(key) or (key.replace("-", "_") + ("_" + unit if unit else ""))
            val = num(n.get("value"))
            if name in p and p[name] is not None and val is None:
                continue
            p[name] = val
        items.append({
            "code": str(r.get("code") or "").strip(),
            "name_vi": (r.get("name_vi") or "").strip(),
            "name_en": (r.get("name_en") or "").strip() or None,
            "group_vi": (r.get("category") or "").strip() or None,
            "per_100g": p,
            "nutrient_tags": tags_for(p),
        })
    return {
        "$meta": {
            "source_name": "Viện Dinh dưỡng Quốc gia - Tra cứu giá trị dinh dưỡng thực phẩm (Bảng thành phần thực phẩm Việt Nam)",
            "source_url": raw["source_url"],
            "license": "Không công bố giấy phép mở; trang ghi 'Bản Quyền Thuộc Viện Dinh Dưỡng Quốc Gia'. Số liệu dinh dưỡng dùng ghi nguồn; xem README.",
            "retrieved_at": RETRIEVED_AT,
            "evidence": "OFFICIAL",
            "unit_basis": "per 100 g phần ăn được",
            "nutrient_tag_rules": RULES,
        },
        "items": items,
    }


def main():
    refresh = "--refresh" in sys.argv
    raw = fetch_all(refresh)
    RAW_DIR.mkdir(parents=True, exist_ok=True)
    (RAW_DIR / "raw.json").write_text(json.dumps(raw, ensure_ascii=False, indent=1), encoding="utf-8")
    out = normalize(raw)
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    (OUT_DIR / "foods_raw.json").write_text(json.dumps(out, ensure_ascii=False, indent=1), encoding="utf-8")
    its = out["items"]
    print("items:", len(its))
    print("missing energy:", sum(i["per_100g"]["energy_kcal"] is None for i in its))
    print("missing protein:", sum(i["per_100g"]["protein_g"] is None for i in its))
    print("missing fiber:", sum(i["per_100g"]["fiber_g"] is None for i in its))
    print("missing sodium:", sum(i["per_100g"]["sodium_mg"] is None for i in its))


if __name__ == "__main__":
    main()
