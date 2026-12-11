# -*- coding: utf-8 -*-
"""Kiểm tra knowledge/glossary/vi-en-terms.json.

Chạy: python -I -X utf8 tools/knowledge/check_glossary.py
Kiểm: JSON hợp lệ, $meta, kind hợp lệ, phủ đủ giá trị dataset + enum README,
exercise_ids tồn tại, không trùng en trong cùng kind, từ lóng bắt buộc có mặt.
"""
import json
import re
import sys
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
GLOSSARY = ROOT / "knowledge" / "glossary" / "vi-en-terms.json"
DATASET = ROOT / "exercises-dataset-main" / "data" / "exercises.json"
README = ROOT / "knowledge" / "README.md"

KINDS = {"muscle", "body_part", "equipment", "exercise", "movement_pattern", "joint", "nutrition", "general"}
META_KEYS = {"source_name", "source_url", "license", "retrieved_at", "evidence"}

# từ lóng gym VN bắt buộc: (kind, en) -> các cách gọi phải có trong vi
SLANG = [
    ("muscle", "lats", ["xô"]),
    ("muscle", "pectorals", ["ngực", "cơ ngực"]),
    ("muscle", "biceps", ["bắp tay trước"]),
    ("muscle", "triceps", ["bắp tay sau"]),
    ("muscle", "quads", ["đùi trước"]),
    ("muscle", "hamstrings", ["đùi sau"]),
    ("muscle", "glutes", ["mông"]),
    ("muscle", "abs", ["bụng 6 múi"]),
    ("equipment", "dumbbell", ["tạ đơn"]),
    ("equipment", "barbell", ["tạ đòn"]),
    ("equipment", "cable", ["máy cáp"]),
    ("equipment", "resistance band", ["dây kháng lực"]),
]


def readme_enum(label):
    text = README.read_text(encoding="utf-8")
    m = re.search(r"\*\*" + re.escape(label) + r"\*\*(?:\s*\([^)]*\))?:\s*(.+)", text)
    if not m:
        raise SystemExit(f"README thiếu enum {label}")
    return re.findall(r"`([^`]+)`", m.group(1))


def main():
    errors = []

    data = json.loads(GLOSSARY.read_text(encoding="utf-8"))
    meta = data.get("$meta") or {}
    if set(meta) != META_KEYS or meta.get("evidence") != "CURATED":
        errors.append(f"$meta sai: {meta}")
    items = data.get("items")
    if not isinstance(items, list) or not items:
        raise SystemExit("items rỗng")

    ds = json.loads(DATASET.read_text(encoding="utf-8"))
    valid_ids = {x["id"] for x in ds}

    seen = set()
    by_kind = Counter()
    for i, it in enumerate(items):
        tag = f"items[{i}] {it.get('kind')}/{it.get('en')}"
        kind, en, vi = it.get("kind"), it.get("en"), it.get("vi")
        if kind not in KINDS:
            errors.append(f"{tag}: kind lạ")
        if not isinstance(en, str) or not en.strip():
            errors.append(f"{tag}: en rỗng")
        if (not isinstance(vi, list) or not vi
                or not all(isinstance(v, str) and v.strip() for v in vi)):
            errors.append(f"{tag}: vi phải là mảng chuỗi không rỗng")
        elif len(set(vi)) != len(vi):
            errors.append(f"{tag}: vi trùng lặp")
        key = (kind, en)
        if key in seen:
            errors.append(f"{tag}: trùng en trong cùng kind")
        seen.add(key)
        by_kind[kind] += 1
        extra = set(it) - {"kind", "en", "vi", "exercise_ids", "note"}
        if extra:
            errors.append(f"{tag}: trường lạ {extra}")
        if kind == "exercise":
            ids = it.get("exercise_ids")
            if not isinstance(ids, list):
                errors.append(f"{tag}: thiếu exercise_ids")
            else:
                bad = [x for x in ids if x not in valid_ids]
                if bad:
                    errors.append(f"{tag}: id không tồn tại {bad}")
                if len(set(ids)) != len(ids):
                    errors.append(f"{tag}: exercise_ids trùng")
        elif "exercise_ids" in it:
            errors.append(f"{tag}: exercise_ids chỉ dành cho kind=exercise")
        if "note" in it and not isinstance(it["note"], str):
            errors.append(f"{tag}: note phải là chuỗi")

    # Độ phủ
    required = []
    required += [("body_part", v) for v in {x["body_part"] for x in ds}]
    required += [("equipment", v) for v in {x["equipment"] for x in ds}]
    muscles = {x["target"] for x in ds} | {x["muscle_group"] for x in ds}
    muscles |= {s for x in ds for s in x["secondary_muscles"]}
    required += [("muscle", v) for v in muscles]
    required += [("joint", v) for v in readme_enum("joint")]
    required += [("movement_pattern", v) for v in readme_enum("movement_pattern")]
    # enum muscle trong README cũng phải có
    required += [("muscle", v) for v in readme_enum("muscle")]
    missing = sorted(set(required) - seen)
    for k, v in missing:
        errors.append(f"thiếu mục {k}: {v}")
    print(f"Giá trị bắt buộc: {len(set(required))}, thiếu: {len(missing)}")

    # Từ lóng
    index = {(it["kind"], it["en"]): it for it in items}
    for kind, en, terms in SLANG:
        it = index.get((kind, en))
        for t in terms:
            if not it or t not in it["vi"]:
                errors.append(f"thiếu từ lóng '{t}' ở {kind}/{en}")

    # Số lượng tối thiểu
    mins = {"exercise": 140, "nutrition": 55, "general": 35}
    for k, n in mins.items():
        if by_kind[k] < n:
            errors.append(f"kind {k} chỉ có {by_kind[k]} < {n}")

    ex_without = [it["en"] for it in items if it["kind"] == "exercise" and not it.get("exercise_ids")]
    print("Số mục theo kind:", dict(by_kind))
    print(f"Bài tập không có id khớp ({len(ex_without)}): {ex_without}")

    if errors:
        print(f"FAIL ({len(errors)} lỗi)")
        for e in errors:
            print(" -", e)
        sys.exit(1)
    print("PASS")


if __name__ == "__main__":
    main()
