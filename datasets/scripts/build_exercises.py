"""Exercise ETL (E0-E8): raw -> viegym_exercises_v1 / viegym_equipment_v1 / viegym_muscle_groups_v1."""
from __future__ import annotations

import re
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from common import (  # noqa: E402
    DATASET_VERSION, DATASETS_DIR, DIFFICULTIES, EQUIPMENT_CATALOG, EQUIPMENT_CODES, MOVEMENT_PATTERNS,
    MUSCLE_CATALOG, MUSCLE_CODES, REPO_ROOT, BuildError, collapse_ws, dedupe_slugs, normalize_search,
    read_json, sha256_bytes, sha256_file, slugify, write_json,
)

MAP_DIR = DATASETS_DIR / "exercise" / "mappings"
REVIEW_DIR = DATASETS_DIR / "exercise" / "review"
EXPORT_DIR = DATASETS_DIR / "exports"

FEDB, HASAN = "FREE_EXERCISE_DB", "HASANEYLDRM"
NULL_KEY = "__null__"
EXCLUDE = "__exclude__"

_SMALL = {"and", "or", "of", "to", "on", "in", "with", "the", "a", "an", "for", "at", "by", "from", "over", "off", "vs"}
_SPECIAL = {"ez": "EZ", "db": "DB", "kb": "KB", "bb": "BB", "ii": "II", "iii": "III"}
_WORD = re.compile(r"[A-Za-z]+(?:'[A-Za-z]+)?")


# ----------------------------------------------------------------------------- helpers

def title_case(text: str) -> str:
    def cap(m: re.Match) -> str:
        w = m.group(0).lower()
        return _SPECIAL.get(w, w[0].upper() + w[1:])

    out = []
    for i, word in enumerate(collapse_ws(text).split(" ")):
        out.append(word.lower() if i > 0 and word.lower() in _SMALL else _WORD.sub(cap, word))
    return " ".join(out)


def clean_name(name: str) -> str:
    return collapse_ws(name.replace("в°", "°"))


def norm_name(name: str) -> str:
    return normalize_search(re.sub(r"[^\w\s]", " ", name))


def load_config() -> dict:
    cfg = {
        "equipment": read_json(MAP_DIR / "equipment_mapping.json"),
        "muscle": read_json(MAP_DIR / "muscle_mapping.json"),
        "overrides": read_json(MAP_DIR / "multi_equipment_overrides.json"),
        "aliases": read_json(MAP_DIR / "exercise_aliases.json"),
        "pattern": read_json(MAP_DIR / "movement_pattern_rules.json"),
    }
    return cfg


def load_legacy_vi() -> dict[str, dict]:
    """Nội dung VI viết tay từ V5 (extract_legacy_vi.py), khóa = id hasaneyldrm."""
    return read_json(MAP_DIR / "legacy_vi.json")


def load_authored() -> tuple[dict, dict]:
    return read_json(MAP_DIR / "viegym_authored.json"), read_json(MAP_DIR / "viegym_authored_meta.json")


def load_safety_notes() -> dict[str, list[str]]:
    return read_json(MAP_DIR / "vi_safety_notes.json")


def verify_manifest(manifest: dict, repo_root: Path = REPO_ROOT) -> None:
    required = ["source", "url", "sourceVersion", "downloadedAt", "license", "dataFile", "dataChecksum",
                "redistributionAllowed", "mediaAllowed", "notes"]
    errors = []
    for s in manifest["sources"]:
        missing = [k for k in required if k not in s or s[k] in (None, "")]
        if missing:
            errors.append(f"{s.get('source')}: thiếu {missing}")
            continue
        if "*" in s["dataFile"]:
            continue  # nhóm file nháp VI: checksum kiểm ở load_vi_drafts
        actual = sha256_file(repo_root / s["dataFile"])
        if actual != s["dataChecksum"]:
            errors.append(f"{s['source']}: checksum raw đổi ({actual[:12]} != {s['dataChecksum'][:12]}); chạy pin_sources.py nếu có chủ đích")
        if s.get("licenseFile"):
            if sha256_file(repo_root / s["licenseFile"]) != s["licenseFileChecksum"]:
                errors.append(f"{s['source']}: checksum license đổi")
    if errors:
        raise BuildError("Manifest không hợp lệ:\n  " + "\n  ".join(errors))


# ----------------------------------------------------------------------------- E1 raw schema

FEDB_FIELDS = ["id", "name", "equipment", "primaryMuscles", "secondaryMuscles", "level", "category"]
HASAN_FIELDS = ["id", "name", "equipment", "target", "secondary_muscles"]


def validate_raw(fedb: list[dict], hasan: list[dict]) -> dict:
    errors, stats = [], {}
    for label, rows, fields in ((FEDB, fedb, FEDB_FIELDS), (HASAN, hasan, HASAN_FIELDS)):
        ids = [r.get("id") for r in rows]
        for r in rows:
            for f in fields:
                if f not in r:
                    errors.append(f"{label}:{r.get('id')} thiếu trường {f}")
        stats[label] = {
            "records": len(rows),
            "duplicateIds": len(ids) - len(set(ids)),
            "duplicateNames": len(rows) - len({norm_name(r.get("name", "")) for r in rows}),
            "nullEquipment": sum(1 for r in rows if r.get("equipment") is None),
        }
        if stats[label]["duplicateIds"]:
            errors.append(f"{label}: id trùng")
    if errors:
        raise BuildError("Raw schema lỗi:\n  " + "\n  ".join(errors[:20]))
    return stats


# ----------------------------------------------------------------------------- E3/E4 mapping

def _eq_key(v) -> str:
    return NULL_KEY if v is None else str(v)


def equipment_status(source: str, raw, name_lc: str, cfg: dict):
    """Trả ('ok', [codes]) | ('exclude', lý do) | ('unmapped', None)."""
    sec = cfg["equipment"][source]
    key = _eq_key(raw)
    if key in sec["map"]:
        v = sec["map"][key]
        return "ok", [v] if isinstance(v, str) else list(v)
    if key in sec.get("name_rules", {}):
        rule = sec["name_rules"][key]
        for r in rule["rules"]:
            if re.search(r["pattern"], name_lc):
                return "ok", list(r["equipment"])
        if rule.get("default") == EXCLUDE:
            return "exclude", f"equipment '{key}' không xác định được theo tên"
        return "unmapped", None
    if key in sec.get(EXCLUDE, []):
        return "exclude", f"equipment '{key}' bị loại (không có mã canonical)"
    return "unmapped", None


def apply_overrides(codes, name_lc: str, overrides: dict) -> list[str]:
    cur = list(codes)
    for rule in overrides["rules"]:
        if not re.search(rule["name_pattern"], name_lc):
            continue
        if rule.get("requires_any") and not (set(rule["requires_any"]) & set(cur)):
            continue
        if set(rule.get("requires_none", [])) & set(cur):
            continue
        cur = [c for c in cur if c not in rule.get("remove", [])]
        for c in rule.get("add", []):
            if c not in cur:
                cur.append(c)
    return sorted(set(cur), key=EQUIPMENT_CODES.index)


def muscle_lookup(source: str, raw: str, cfg: dict):
    """Trả mã | None (bỏ qua có chủ đích) | KeyError (chưa mapping)."""
    sec = cfg["muscle"][source]
    if raw in sec["map"]:
        return sec["map"][raw]
    if raw in sec.get("__ignore__", []):
        return None
    raise KeyError(raw)


def map_muscles(source: str, primary_raw: list[str], secondary_raw: list[str], name_lc: str, category, cfg: dict):
    sec = cfg["muscle"][source]
    primary: list[str] = []
    for raw in primary_raw:
        code = muscle_lookup(source, raw, cfg)
        if code is None:
            continue
        if raw in sec.get("generic_shoulder_values", []):
            for ref in cfg["muscle"]["shoulder_refinements"]:
                if re.search(ref["pattern"], name_lc):
                    code = ref["code"]
                    break
        if code not in primary:
            primary.append(code)
    secondary = []
    for raw in secondary_raw:
        code = muscle_lookup(source, raw, cfg)
        if code is not None and code not in primary and code not in secondary:
            secondary.append(code)
    if category in cfg["muscle"].get("cardio_categories", {}).get(source, []):
        secondary = [c for c in primary + secondary if c != "CARDIO"]
        primary = ["CARDIO"]
    return primary, secondary


def find_unmapped(records: list[dict], cfg: dict) -> dict:
    """Quét MỌI giá trị raw (kể cả bản ghi sau này bị loại)."""
    eq, mu = set(), set()
    for r in records:
        if equipment_status(r["source"], r["rawEquipment"], r["nameLc"], cfg)[0] == "unmapped":
            eq.add(f"{r['source']}:{_eq_key(r['rawEquipment'])}")
        for raw in r["rawPrimary"] + r["rawSecondary"]:
            try:
                muscle_lookup(r["source"], raw, cfg)
            except KeyError:
                mu.add(f"{r['source']}:{raw}")
    return {"equipment": sorted(eq), "muscle": sorted(mu)}


# ----------------------------------------------------------------------------- E6

def derive_pattern(name_lc: str, primary: list[str], mechanic, cfg: dict):
    rules = cfg["pattern"]
    for r in rules["rules"]:
        if re.search(r["pattern"], name_lc):
            return r["pattern_out"]
    p0 = primary[0]
    fb = rules["primary_fallback"]
    if p0 in fb["any"]:
        return fb["any"][p0]
    if mechanic in ("compound", "isolation"):
        return fb[mechanic].get(p0)
    return None


def derive_difficulty(level, name_lc: str, equipment: list[str], pattern, cfg: dict) -> str:
    d = cfg["pattern"]["difficulty"]
    if level in d["level_map"]:
        return d["level_map"][level]
    if re.search(d["heuristic_advanced"], name_lc):
        return "ADVANCED"
    if pattern in d["heuristic_beginner_pattern"] or (
        equipment and all(e in d["heuristic_beginner_equipment"] for e in equipment)
    ):
        return "BEGINNER"
    return d["default"]


# ----------------------------------------------------------------------------- VI drafts

_PAREN_TAIL = re.compile(r"\s*\(([^()]*)\)\s*$")


def clean_name_vi(name_vi: str, name_en: str) -> str:
    """Bỏ phần '(Tên tiếng Anh)' ở cuối nếu trùng nameEn (kể cả khi có ngoặc lồng nhau)."""
    name_vi = collapse_ws(name_vi or "")
    target = norm_name(name_en)
    for m in re.finditer(r"\s*\(", name_vi):
        tail = name_vi[m.end():].rstrip()
        if tail.endswith(")") and norm_name(tail[:-1]) == target:
            return name_vi[: m.start()].strip()
    return name_vi


def load_vi_drafts(vi_dir: Path) -> dict[str, dict]:
    drafts: dict[str, dict] = {}
    for p in sorted(vi_dir.glob("batch_*.json")):
        for r in read_json(p):
            drafts[str(r["id"])] = r
    return drafts


# ----------------------------------------------------------------------------- build

def _prepare(source, raw, cfg) -> dict:
    name = clean_name(raw["name"])
    if source == HASAN:
        ext, name_en = str(raw["id"]), title_case(name)
        prim, sec = [raw["target"]] if raw.get("target") else [], list(raw.get("secondary_muscles") or [])
        key = f"HASANEYLDRM:{ext}"
        level = mech = force = category = None
    else:
        ext, name_en = str(raw["id"]), name
        prim, sec = list(raw.get("primaryMuscles") or []), list(raw.get("secondaryMuscles") or [])
        key = f"FREE_EXERCISE_DB:{ext}"
        level, mech, force, category = raw.get("level"), raw.get("mechanic"), raw.get("force"), raw.get("category")
    return {
        "source": source, "externalId": ext, "importKey": key, "nameEn": name_en, "nameLc": name_en.lower(),
        "rawEquipment": raw.get("equipment"), "rawPrimary": prim, "rawSecondary": sec,
        "level": level, "mechanic": mech, "force": force, "category": category,
    }


def build(fedb: list[dict], hasan: list[dict], vi_drafts: dict, cfg: dict, source_versions: dict,
          legacy: dict | None = None, safety: dict | None = None,
          authored: dict | None = None, authored_meta: dict | None = None) -> dict:
    """Hàm thuần (không đụng file) -> {'exercises','equipment','muscles','reports'}. Lỗi mapping -> BuildError."""
    legacy, safety = legacy or {}, safety or {}
    authored, authored_meta = authored or {}, authored_meta or {}
    raw_stats = validate_raw(fedb, hasan)
    recs = [_prepare(HASAN, r, cfg) for r in hasan] + [_prepare(FEDB, r, cfg) for r in fedb]

    unmapped = find_unmapped(recs, cfg)
    if unmapped["equipment"] or unmapped["muscle"]:
        err = BuildError(
            "Giá trị raw chưa có trong mapping (thêm vào map/__exclude__/__ignore__ kèm _notes):\n"
            + "\n".join(f"  equipment {v}" for v in unmapped["equipment"])
            + "\n".join(f"  muscle {v}" for v in unmapped["muscle"])
        )
        err.unmapped = unmapped  # type: ignore[attr-defined]
        raise err

    included, excluded = [], []
    for r in recs:
        status, val = equipment_status(r["source"], r["rawEquipment"], r["nameLc"], cfg)
        if status == "exclude":
            excluded.append({"importKey": r["importKey"], "nameEn": r["nameEn"], "reason": val})
            continue
        r["equipment"] = apply_overrides(val, r["nameLc"], cfg["overrides"])
        r["primary"], r["secondary"] = map_muscles(
            r["source"], r["rawPrimary"], r["rawSecondary"], r["nameLc"], r["category"], cfg
        )
        if not r["primary"]:
            excluded.append({"importKey": r["importKey"], "nameEn": r["nameEn"],
                             "reason": f"không có cơ chính canonical (raw: {r['rawPrimary']})"})
            continue
        included.append(r)

    # E5: merge FEDB vào hasan
    hasan_by_name: dict[str, list[dict]] = {}
    for r in included:
        if r["source"] == HASAN:
            hasan_by_name.setdefault(norm_name(r["nameEn"]), []).append(r)
    merged_pairs, conflicts, fedb_only = [], [], []
    for r in sorted((x for x in included if x["source"] == FEDB), key=lambda x: x["importKey"]):
        cands = hasan_by_name.get(norm_name(r["nameEn"]), [])
        exact = [h for h in cands if h["equipment"] == r["equipment"] and h["primary"][0] == r["primary"][0]]
        if exact:
            base = sorted(exact, key=lambda x: x["importKey"])[0]
            base.setdefault("fedb", r)
            merged_pairs.append({"base": base["importKey"], "merged": r["importKey"], "nameEn": base["nameEn"]})
            for c in r["secondary"]:
                if c not in base["secondary"] and c not in base["primary"]:
                    base["secondary"].append(c)
            continue
        for h in cands:
            conflicts.append({
                "fedb": r["importKey"], "hasaneyldrm": h["importKey"], "nameEn": r["nameEn"],
                "fedbEquipment": r["equipment"], "hasanEquipment": h["equipment"],
                "fedbPrimary": r["primary"], "hasanPrimary": h["primary"],
                "reason": "tên trùng nhưng thiết bị hoặc cơ chính khác: không merge",
            })
        fedb_only.append(r)

    final = [r for r in included if r["source"] == HASAN] + fedb_only
    final.sort(key=lambda x: x["importKey"])

    # bài VieGym tự biên soạn: nếu trùng y hệt một bài hasaneyldrm (tên + thiết bị + cơ chính) thì gộp legacyCode
    auth_recs, merged_legacy = [], {}
    for code, a in sorted(authored.items()):
        meta = authored_meta[code]
        twin = next((h for h in final if h["source"] == HASAN and norm_name(h["nameEn"]) == norm_name(a["nameEn"])
                     and h["equipment"] == sorted(meta["equipment"], key=EQUIPMENT_CODES.index)
                     and h["primary"][0] == meta["primary"][0]), None)
        if twin:
            merged_legacy[twin["importKey"]] = code
            continue
        auth_recs.append({"source": "VIEGYM", "externalId": code, "importKey": f"VIEGYM:{code}", "nameEn": a["nameEn"],
                          "nameLc": a["nameEn"].lower(), "primary": list(meta["primary"]),
                          "secondary": list(meta.get("secondary", [])), "equipment": list(meta["equipment"]),
                          "level": None, "mechanic": None, "authored": a, "meta": meta})
    slugs = dedupe_slugs([(r["importKey"], slugify(r["nameEn"])) for r in auth_recs + final])
    final = sorted(final + auth_recs, key=lambda x: x["importKey"])
    aliases = cfg["aliases"].get("aliases", {})
    items = []
    for r in final:
        fe = r.get("fedb")
        au = r.get("authored")
        level = r["level"] or (fe["level"] if fe else None)
        mech = r["mechanic"] or (fe["mechanic"] if fe else None)
        pattern = derive_pattern(r["nameLc"], r["primary"], mech, cfg)
        assert pattern is None or pattern in MOVEMENT_PATTERNS
        difficulty = derive_difficulty(level, r["nameLc"], r["equipment"], pattern, cfg)
        name_vi, steps, mistakes = None, [], []
        legacy_code = None
        if r["source"] == HASAN:
            legacy_code = "ds-" + r["externalId"]  # V16 seed dùng code ds-NNNN
        if r["importKey"] in merged_legacy:
            legacy_code = merged_legacy[r["importKey"]]
        if au:
            legacy_code = au["legacyCode"]
            name_vi = collapse_ws(au["nameVi"])
            steps = [collapse_ws(s) for s in au["instructionSteps"] if collapse_ws(s)]
            mistakes = [collapse_ws(s) for s in au["commonMistakes"] if collapse_ws(s)]
            if au.get("difficulty") in DIFFICULTIES:
                difficulty = au["difficulty"]
            pattern = r["meta"].get("movementPattern")
            assert pattern is None or pattern in MOVEMENT_PATTERNS
        if r["source"] == HASAN and r["externalId"] in vi_drafts:
            d = vi_drafts[r["externalId"]]
            name_vi = clean_name_vi(d.get("name_vi"), r["nameEn"]) or None
            steps = [collapse_ws(s) for s in d.get("steps_vi") or [] if collapse_ws(s)]
            mistakes = [collapse_ws(s) for s in d.get("mistakes_vi") or [] if collapse_ws(s)]
        if r["source"] == HASAN and r["externalId"] in legacy:  # VieGym biên soạn > bản nháp dịch máy
            lg = legacy[r["externalId"]]
            legacy_code = lg["legacyCode"]
            name_vi = clean_name_vi(lg.get("nameVi"), r["nameEn"]) or name_vi
            steps = [collapse_ws(s) for s in lg.get("instructionSteps") or [] if collapse_ws(s)] or steps
            mistakes = [collapse_ws(s) for s in lg.get("commonMistakes") or [] if collapse_ws(s)] or mistakes
            if lg.get("difficulty") in DIFFICULTIES:
                difficulty = lg["difficulty"]
        public = bool(name_vi and steps)
        search_parts = [r["nameEn"], name_vi or ""] + aliases.get(norm_name(r["nameEn"]), [])
        items.append({
            "importKey": r["importKey"],
            "source": r["source"],
            "sourceExternalId": r["externalId"],
            "sourceVersion": source_versions.get(r["source"], "viegym-authored"),
            "legacyCode": legacy_code,
            "nameEn": r["nameEn"],
            "nameVi": name_vi,
            "searchName": normalize_search(" ".join(p for p in search_parts if p)),
            "slug": slugs[r["importKey"]],
            "difficulty": difficulty,
            "description": None,
            "instructionSteps": steps,
            "commonMistakes": mistakes,
            "safetyNotes": [],
            "goldenCandidate": False,
            "movementPattern": pattern,
            "visibility": "PUBLIC" if public else "HIDDEN",
            "verified": False,
            "muscleGroups": [{"code": c, "role": "PRIMARY"} for c in r["primary"]]
            + [{"code": c, "role": "SECONDARY"} for c in r["secondary"]],
            "equipment": [{"code": c, "required": True} for c in r["equipment"]],
            "media": [],
        })

    hand = frozenset(f"HASANEYLDRM:{k}" for k in legacy)
    golden = golden_candidates(items, hand_keys=hand)
    by_key_ = {x["importKey"]: x for x in items}
    unknown = sorted(set(safety) - set(by_key_))
    if unknown:
        raise BuildError(f"vi_safety_notes.json có importKey không tồn tại: {unknown[:5]}")
    for g in golden:
        by_key_[g["importKey"]]["goldenCandidate"] = True
    for k, notes in safety.items():
        by_key_[k]["safetyNotes"] = [collapse_ws(n) for n in notes if collapse_ws(n)]

    equipment = [{"code": c, "nameVi": vi, "nameEn": en, "sortOrder": i + 1, "isActive": True}
                 for i, (c, vi, en) in enumerate(EQUIPMENT_CATALOG)]
    muscles = [{"code": c, "nameVi": vi, "nameEn": en, "region": reg, "sortOrder": i + 1}
               for i, (c, vi, en, reg) in enumerate(MUSCLE_CATALOG)]
    reports = {
        "unmapped_values": unmapped,
        "merge_conflicts": sorted(conflicts, key=lambda c: (c["fedb"], c["hasaneyldrm"])),
        "merged_pairs": sorted(merged_pairs, key=lambda c: c["merged"]),
        "excluded_records": sorted(excluded, key=lambda c: c["importKey"]),
        "raw_stats": raw_stats,
        "golden_candidates": golden,
    }
    return {"exercises": items, "equipment": equipment, "muscles": muscles, "reports": reports}


# ----------------------------------------------------------------------------- golden candidates

GOLDEN_GROUPS = {
    "CHEST": {"CHEST"}, "BACK": {"LATS", "UPPER_BACK", "LOWER_BACK", "TRAPS"},
    "SHOULDERS": {"FRONT_DELTS", "SIDE_DELTS", "REAR_DELTS"}, "BICEPS": {"BICEPS"}, "TRICEPS": {"TRICEPS"},
    "QUADS": {"QUADRICEPS"}, "HAMSTRINGS": {"HAMSTRINGS"}, "GLUTES": {"GLUTES"}, "CALVES": {"CALVES"},
    "ABS": {"ABS", "OBLIQUES"}, "CARDIO": {"CARDIO"},
}
GOLDEN_EQUIPMENT = ["BODYWEIGHT", "DUMBBELL", "BARBELL", "BENCH", "CABLE_MACHINE", "MACHINE",
                    "RESISTANCE_BAND", "KETTLEBELL", "PULL_UP_BAR"]
GOLDEN_PRIORITY = [
    "barbell bench press", "dumbbell bench press", "dumbbell incline bench press", "barbell incline bench press",
    "push-up", "close-grip push-up", "dumbbell fly", "pull-up", "chin-up", "barbell bent over row",
    "dumbbell one arm bent-over row", "cable seated row", "cable bar lateral pulldown", "barbell deadlift",
    "barbell full squat", "barbell front squat", "dumbbell goblet squat", "dumbbell lunge",
    "barbell romanian deadlift", "barbell hip thrust", "low glute bridge on floor", "barbell standing calf raise",
    "bodyweight standing calf raise", "dumbbell lateral raise", "dumbbell seated shoulder press",
    "barbell overhead press", "dumbbell biceps curl", "barbell curl", "dumbbell hammer curl", "cable pushdown",
    "dumbbell seated triceps extension", "barbell lying triceps extension", "plank", "crunch", "kettlebell swing",
    "burpee", "jumping jack", "mountain climber", "lever lying leg curl", "dead bug",
]
GOLDEN_SIZE = 120
GOLDEN_COMMON = re.compile(
    r"bench press|squat|deadlift|curl|\brow\b|pulldown|pull-up|chin-up|push-up|lunge|lateral raise|front raise|"
    r"shoulder press|overhead press|triceps extension|leg extension|crunch|plank|\bfly\b|calf raise|hip thrust|"
    r"glute bridge|pushdown|shrug|burpee|jumping jack|mountain climber|swing|leg press|sit-up|good morning|"
    r"step-up|\brun\b|jump rope|bicycle|leg raise|face pull|pullover|kickback", re.I)
GOLDEN_BLOCK = re.compile(r"judo|bradford|guillotine|\bjm\b|rocky|around|flip|kick out|femoral|\bpike\b|"
                          r"twist|preacher|bottoms|hang clean|windmill|bench squat|bench front|elbow press|jerk|stepmill|"
                          r"cross trainer|wheel|push to run|pistol|plyo|one arm chin|rotation|assisted inverse|"
                          r"self assisted|rear pull-up|l-pull|bench pull|jack burpee|front raise and pullover|"
                          r"wide reverse|reverse-grip|lying wide|drag curl|overhead reach|stretch|hyght|stationary bike walk|ski step", re.I)


def golden_candidates(items: list[dict], size: int = GOLDEN_SIZE, hand_keys: frozenset = frozenset()) -> list[dict]:
    eligible = [x for x in items if x["visibility"] == "PUBLIC"
                and {e["code"] for e in x["equipment"]} <= set(GOLDEN_EQUIPMENT)
                and not GOLDEN_BLOCK.search(x["nameEn"])]
    by_name = {}
    for x in eligible:
        by_name.setdefault(norm_name(x["nameEn"]), x)
    picked: dict[str, dict] = {}
    eq_count = {e: 0 for e in GOLDEN_EQUIPMENT}

    def take(x):
        picked[x["importKey"]] = x
        for e in x["equipment"]:
            eq_count[e["code"]] += 1

    for name in GOLDEN_PRIORITY:
        x = by_name.get(norm_name(name))
        if x and x["importKey"] not in picked:
            take(x)
    # bài VieGym tự biên soạn (legacy V5) đáng tin hơn bản nháp dịch máy
    for x in sorted(eligible, key=lambda x: x["importKey"]):
        if x["importKey"] in hand_keys and x["importKey"] not in picked and len(picked) < size:
            take(x)

    def primary(x):
        return next(m["code"] for m in x["muscleGroups"] if m["role"] == "PRIMARY")

    def score(x):
        rarity = sum(1.0 / (1 + eq_count[e["code"]]) for e in x["equipment"])
        noisy = 1 if re.search(r"[()]|\bv\. ?\d|\d", x["nameEn"]) else 0
        common = 0 if GOLDEN_COMMON.search(x["nameEn"]) else 1
        return (noisy, common, -rarity, len(x["nameEn"]), x["importKey"])

    group_counts = {g: sum(1 for x in picked.values() if primary(x) in codes) for g, codes in GOLDEN_GROUPS.items()}
    while len(picked) < size:
        progressed = False
        for g in sorted(GOLDEN_GROUPS, key=lambda g: (group_counts[g], g)):
            names = {norm_name(p["nameEn"]) for p in picked.values()}
            pool = [x for x in eligible if x["importKey"] not in picked and primary(x) in GOLDEN_GROUPS[g]
                    and norm_name(x["nameEn"]) not in names]
            if not pool or len(picked) >= size:
                continue
            take(min(pool, key=score))
            group_counts[g] += 1
            progressed = True
        if not progressed:
            break
    out = []
    for x in sorted(picked.values(), key=lambda x: x["importKey"]):
        out.append({
            "importKey": x["importKey"], "nameEn": x["nameEn"], "nameVi": x["nameVi"],
            "primaryMuscle": primary(x), "equipment": [e["code"] for e in x["equipment"]],
        })
    return out


# ----------------------------------------------------------------------------- IO / main

def run(repo_root: Path = REPO_ROOT, export_dir: Path = EXPORT_DIR, review_dir: Path = REVIEW_DIR) -> dict:
    manifest = read_json(DATASETS_DIR / "manifests" / "exercise_sources.json")
    verify_manifest(manifest, repo_root)
    src = {s["source"]: s for s in manifest["sources"]}
    fedb = read_json(repo_root / src[FEDB]["dataFile"])
    hasan = read_json(repo_root / src[HASAN]["dataFile"])
    vi_dir = repo_root / "data" / "exercises-vi" / "out"
    drafts = load_vi_drafts(vi_dir)
    parts = [f"{p.name}:{sha256_file(p)}" for p in sorted(vi_dir.glob("batch_*.json"))]
    if sha256_bytes("\n".join(parts).encode("utf-8")) != src["VIEGYM_VI_DRAFT"]["dataChecksum"]:
        raise BuildError("Checksum bản nháp VI đổi; chạy pin_sources.py nếu có chủ đích")
    versions = {FEDB: src[FEDB]["sourceVersion"], HASAN: src[HASAN]["sourceVersion"],
                "VIEGYM": src["VIEGYM"]["sourceVersion"]}
    authored, authored_meta = load_authored()
    cfg = load_config()
    try:
        out = build(fedb, hasan, drafts, cfg, versions, load_legacy_vi(), load_safety_notes(), authored, authored_meta)
    except BuildError as e:
        if hasattr(e, "unmapped"):
            write_json(review_dir / "unmapped_values.json", e.unmapped)  # type: ignore[attr-defined]
        raise
    rep = out["reports"]
    for name in ("unmapped_values", "merge_conflicts", "merged_pairs", "excluded_records", "raw_stats", "golden_candidates"):
        write_json(review_dir / f"{name}.json", rep[name])
    wrap = lambda ds, items: {"dataset": ds, "version": DATASET_VERSION, "count": len(items), "items": items}  # noqa: E731
    write_json(export_dir / "viegym_exercises_v1.json", wrap("exercises", out["exercises"]))
    write_json(export_dir / "viegym_equipment_v1.json", wrap("equipment", out["equipment"]))
    write_json(export_dir / "viegym_muscle_groups_v1.json", wrap("muscle_groups", out["muscles"]))
    return out


def main() -> int:
    try:
        out = run()
    except BuildError as e:
        print(f"[build_exercises] LỖI: {e}", file=sys.stderr)
        return 1
    ex = out["exercises"]
    pub = sum(1 for x in ex if x["visibility"] == "PUBLIC")
    print(f"[build_exercises] {len(ex)} bài (PUBLIC {pub}, HIDDEN {len(ex) - pub}), "
          f"loại {len(out['reports']['excluded_records'])}, xung đột merge {len(out['reports']['merge_conflicts'])}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
