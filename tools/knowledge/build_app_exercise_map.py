"""Sinh knowledge/exercise-graph/app_exercise_map.json: bảng nối toàn bộ bài tập của app (seed V5: 32 bài tự soạn,
V16: 1295 bài nạp từ dataset, code 'ds-<id>') với id bài trong exercises-dataset-main (đồ thị tri thức exercise-graph)
và các bài thay thế nằm trong app.

Chạy:  python -I -X utf8 tools/knowledge/build_app_exercise_map.py [--table]
Chỉ dùng thư viện chuẩn. Đọc: V5__seed_exercises.sql, V15__seed_dataset_exercises.sql, exercises.json, exercise_enrichment.json, alternatives.json.
Không ghi gì ngoài app_exercise_map.json. Ghép sai nghĩa/khác dụng cụ thì để null (ưu tiên null hơn ghép sai).
"""
import argparse
import json
import re
import sys
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
MIG_DIR = ROOT / "backend" / "src" / "main" / "resources" / "db" / "migration"
SQL_PATH = MIG_DIR / "V5__seed_exercises.sql"
DATASET_SQL_PATH = MIG_DIR / "V15__seed_dataset_exercises.sql"
DATASET_SEEDED = 1295
DS_PATH = ROOT / "exercises-dataset-main" / "data" / "exercises.json"
GRAPH_DIR = ROOT / "knowledge" / "exercise-graph"
ENRICH_PATH = GRAPH_DIR / "exercise_enrichment.json"
ALT_PATH = GRAPH_DIR / "alternatives.json"
OUT_PATH = GRAPH_DIR / "app_exercise_map.json"

# Enum cột equipment của app -> chuỗi equipment trong dataset (NONE = tập tay không).
EQUIP_MAP = {
    "NONE": {"body weight"}, "DUMBBELL": {"dumbbell"}, "BARBELL": {"barbell"}, "CABLE": {"cable"},
    "MACHINE": {"leverage machine", "sled machine", "smith machine"}, "BAND": {"band", "resistance band"},
}
EQUIP_PREFIX = {"NONE": "", "DUMBBELL": "dumbbell ", "BARBELL": "barbell ", "CABLE": "cable ",
                "MACHINE": "lever ", "BAND": "band "}

# Ghép tay {app_code: (dataset_id | None, confidence, lý do)}. Mỗi dòng có lý do.
MANUAL = {
    "incline-dumbbell-press": ("0314", "high", "dataset gọi 'dumbbell incline bench press', cùng động tác ghế dốc + tạ đơn"),
    "lat-pulldown": ("0150", "medium", "'cable bar lateral pulldown' = kéo xô thanh dài bằng cáp; dataset còn nhiều biến thể pulldown khác (2330, 0198)"),
    "seated-cable-row": ("0861", "high", "'cable seated row' = kéo cáp ngồi"),
    "one-arm-dumbbell-row": ("0292", "high", "'dumbbell one arm bent-over row' (dấu gạch nối làm lệch tên)"),
    "dumbbell-shoulder-press": ("0405", "medium", "'dumbbell seated shoulder press' là bản ngồi; dataset không có bản đứng thuần 'dumbbell shoulder press'"),
    "lateral-raise": ("0334", "high", "'dumbbell lateral raise'; tên app bỏ tiền tố dụng cụ"),
    "dumbbell-curl": ("0294", "high", "'dumbbell biceps curl' là curl tạ đơn cơ bản"),
    "hammer-curl": ("0313", "high", "'dumbbell hammer curl'"),
    "overhead-dumbbell-extension": ("2188", "medium", "'dumbbell seated triceps extension' = duỗi tay sau qua đầu ngồi bằng tạ đơn; có thể chọn 0430 (bản đứng)"),
    "barbell-back-squat": ("0043", "medium", "'barbell full squat' là squat tạ đòn sâu (dataset không tách back/front; front squat là 0042)"),
    "leg-press": ("0739", "high", "'sled 45° leg press' (tên dataset có ký tự hỏng) = đạp đùi máy 45 độ"),
    "lying-leg-curl": ("0586", "high", "'lever lying leg curl' = cuốn đùi sau nằm trên máy"),
    "calf-raise": ("1373", "medium", "'bodyweight standing calf raise'; app để equipment theo bài tập tay không"),
    "glute-bridge": ("3013", "high", "'low glute bridge on floor' = cầu mông nằm sàn"),
    "pull-up": ("0652", "high", "'pull-up' tay không; app xếp equipment OTHER (xà đơn) nên bước tự động bỏ sót"),
    "romanian-deadlift": ("0085", "high", "'barbell romanian deadlift'; tên app dùng viết tắt RDL"),
    # Không có bài tương ứng trong dataset -> null (không ghép bài gần giống nhưng khác động tác).
    "plank": (None, None, "dataset không có plank thẳng tay/khuỷu cơ bản (chỉ có side plank, plank biến thể)"),
    "bird-dog": (None, None, "dataset không có bài 'bird dog'"),
    "bodyweight-squat": (None, None, "dataset không có squat không tạ thuần; bài gần nhất là goblet squat 1760 có tạ nên không ghép"),
}


def norm(s: str) -> str:
    """Chữ thường, bỏ dấu câu (gạch nối -> khoảng trắng), gộp khoảng trắng."""
    s = re.sub(r"[^a-z0-9 ]+", " ", s.lower().replace("-", " "))
    return " ".join(s.split())


def parse_seed(sql: str) -> list[dict]:
    rows = []
    pat = re.compile(r"^\s*\('([0-9a-f-]{36})', '([^']+)', '((?:[^']|'')*)', '(?:[^']|'')*', '([A-Z_]+)', '([A-Z_]+)', '([A-Z_]+)',",
                     re.M)
    for m in pat.finditer(sql):
        uid, code, name, group, equip, diff = m.groups()
        name = name.replace("''", "'")
        en = re.search(r"\(([^()]*)\)\s*$", name)
        rows.append({"id": uid, "code": code, "name": name, "group": group,
                     "equipment": equip, "difficulty": diff, "en": en.group(1) if en else name})
    return rows


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--table", action="store_true", help="in bảng app_name <-> dataset_name")
    args = ap.parse_args()

    apps = parse_seed(SQL_PATH.read_text(encoding="utf-8"))
    assert len(apps) == 32, f"cần 32 bài seed, đọc được {len(apps)}"
    assert len({a["code"] for a in apps}) == 32
    ds_apps = parse_seed(DATASET_SQL_PATH.read_text(encoding="utf-8"))
    assert len(ds_apps) == DATASET_SEEDED and all(a["code"].startswith("ds-") for a in ds_apps), len(ds_apps)
    ds = {x["id"]: x for x in json.loads(DS_PATH.read_text(encoding="utf-8"))}
    by_name: dict[str, list[dict]] = {}
    by_norm: dict[str, list[dict]] = {}
    for x in ds.values():
        by_name.setdefault(x["name"].lower(), []).append(x)
        by_norm.setdefault(norm(x["name"]), []).append(x)
    enrich = {x["id"]: x for x in json.loads(ENRICH_PATH.read_text(encoding="utf-8"))["items"]}
    edges = json.loads(ALT_PATH.read_text(encoding="utf-8"))["items"]
    assert set(MANUAL) <= {a["code"] for a in apps}, "MANUAL chứa code lạ"

    items = []
    for a in apps:
        eq_ok = EQUIP_MAP.get(a["equipment"], set())
        did = method = conf = None
        note = ""
        if a["code"] in MANUAL:
            did, conf, note = MANUAL[a["code"]]
            method = "manual" if did else "none"
            if did:
                assert did in ds, a["code"]
        else:
            # 1) tên tiếng Anh trong ngoặc trùng đúng tên dataset (chỉ khác hoa/thường); 2) sau khi bỏ dấu câu;
            # 3) thêm tiền tố dụng cụ của app (vd 'Cable Curl' -> 'cable curl'). Luôn yêu cầu dụng cụ tương thích.
            for meth, key, table in (("exact", a["en"].lower(), by_name), ("normalized", norm(a["en"]), by_norm),
                                     ("normalized", norm(EQUIP_PREFIX.get(a["equipment"], "") + a["en"]), by_norm)):
                cands = [x for x in table.get(key, []) if x["equipment"] in eq_ok]
                if len(cands) == 1:
                    did, method, conf = cands[0]["id"], meth, "high"
                    break
            if did is None:
                method, note = "none", "không khớp tên + dụng cụ"
            elif method == "exact":
                note = "tên tiếng Anh trùng tên dataset"
            else:
                note = "tên trùng sau khi chuẩn hóa (chữ thường, bỏ dấu câu / thêm tiền tố dụng cụ)"
        items.append(item(a, did, method, conf, note, ds, enrich))

    # V16: code 'ds-<id>' sinh thẳng từ bài dataset nên ghép chắc chắn.
    v5_ids = {it["dataset_id"] for it in items if it["dataset_id"]}
    for a in ds_apps:
        did = a["code"][3:]
        assert did in ds and did not in v5_ids, a["code"]
        items.append(item(a, did, "seed", "high", "bài nạp từ dataset (V16), code = ds-<id dataset>", ds, enrich))
    assert len({it["app_exercise_id"] for it in items}) == len(items)

    _link_alternatives(items, edges)

    out = {"$meta": {
        "source_name": "VieGym: seed V5 + V16 + exercises-dataset + exercise-graph",
        "source_url": "backend/src/main/resources/db/migration/V5__seed_exercises.sql; V15__seed_dataset_exercises.sql",
        "license": "internal", "retrieved_at": "2026-12-06",
        "generated_by": "tools/knowledge/build_app_exercise_map.py", "evidence": "INTERNAL"}, "items": items}
    OUT_PATH.write_text(json.dumps(out, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
    _report(items, args)


def item(a, did, method, conf, note, ds, enrich):
    d = ds.get(did) if did else None
    return {
            "app_exercise_id": a["id"], "app_code": a["code"], "app_name": a["name"],
            "app_muscle_group": a["group"], "app_equipment": a["equipment"], "app_difficulty": a["difficulty"],
            "dataset_id": did, "dataset_name": d["name"] if d else None,
            "match_method": method, "confidence": conf if did else "low",
            "movement_pattern": enrich[did]["movement_pattern"] if did else None,
            "note": note, "app_alternatives": [],
        }


def _link_alternatives(items, edges):
    """Bài thay thế nằm trong app: cạnh from=dataset_id của bài này, to=dataset_id của một bài app khác."""
    to_app = {it["dataset_id"]: it["app_code"] for it in items if it["dataset_id"]}
    by_from: dict[str, list[dict]] = {}
    for e in edges:
        by_from.setdefault(e["from"], []).append(e)
    for it in items:
        seen = set()
        for e in by_from.get(it["dataset_id"], []) if it["dataset_id"] else []:
            if e["to"] in to_app and to_app[e["to"]] != it["app_code"]:
                key = (to_app[e["to"]], e["type"])
                if key not in seen:
                    seen.add(key)
                    it["app_alternatives"].append({"app_code": key[0], "type": key[1]})


def _report(items, args):
    print(f"{len(items)} bài; match_method: {dict(Counter(i['match_method'] for i in items))}; "
          f"confidence: {dict(Counter(i['confidence'] for i in items))}")
    print(f"có >=1 app_alternative: {sum(1 for i in items if i['app_alternatives'])}")
    if args.table:
        for i in items:
            print(f"{i['app_code']:28} {i['app_name'][:38]:38} <-> {i['dataset_id']} {i['dataset_name']} "
                  f"[{i['match_method']}/{i['confidence']}] alts={[(x['app_code'], x['type']) for x in i['app_alternatives']]}")


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    main()
