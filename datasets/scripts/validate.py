"""Quality gate (VieGym_Dataset.md §15.1, §15.2) + golden fixtures trên exports."""
from __future__ import annotations

import re
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from common import (  # noqa: E402
    DATASETS_DIR, DIFFICULTIES, EQUIPMENT_CODES, MOVEMENT_PATTERNS, MUSCLE_CODES, MUSCLE_REGION, REPO_ROOT, ROLES,
    VISIBILITIES, is_compatible, normalize_search, read_json, selectable, sha256_file,
)

EXPORT_DIR = DATASETS_DIR / "exports"
SLUG_RE = re.compile(r"^[a-z0-9]+(-[a-z0-9]+)*$")
MANIFEST_KEYS = ["source", "url", "sourceVersion", "downloadedAt", "license", "dataFile", "dataChecksum",
                 "redistributionAllowed", "mediaAllowed", "notes"]
GOLDEN_MUSCLES = {"CHEST", "LATS", "UPPER_BACK", "FRONT_DELTS", "BICEPS", "TRICEPS", "QUADRICEPS", "HAMSTRINGS",
                  "GLUTES", "CALVES", "ABS", "CARDIO"}
GOLDEN_EQUIPMENT = {"BODYWEIGHT", "DUMBBELL", "BARBELL", "BENCH", "CABLE_MACHINE", "MACHINE", "RESISTANCE_BAND",
                    "KETTLEBELL", "PULL_UP_BAR"}


def _dupes(values) -> list:
    seen, dup = set(), []
    for v in values:
        if v in seen:
            dup.append(v)
        seen.add(v)
    return dup


# ------------------------------------------------------------------ manifests

def check_manifest(manifest: dict, repo_root: Path = REPO_ROOT) -> list[str]:
    errs = []
    for s in manifest.get("sources", []):
        miss = [k for k in MANIFEST_KEYS if k not in s or s[k] in (None, "")]
        if miss:
            errs.append(f"manifest {s.get('source')}: thiếu {miss}")
        if not isinstance(s.get("redistributionAllowed"), bool) or not isinstance(s.get("mediaAllowed"), bool):
            errs.append(f"manifest {s.get('source')}: cờ redistributionAllowed/mediaAllowed phải là bool")
        if s.get("licenseFile") and not s.get("licenseFileChecksum"):
            errs.append(f"manifest {s.get('source')}: thiếu licenseFileChecksum")
        f = repo_root / s.get("dataFile", "")
        if "*" not in s.get("dataFile", "*") and f.is_file() and sha256_file(f) != s.get("dataChecksum"):
            errs.append(f"manifest {s.get('source')}: checksum raw không khớp")
    return errs


def check_lengths(key: str, rec: dict, limits: dict[str, int]) -> list[str]:
    """Giới hạn độ dài khớp cột DB (varchar)."""
    return [f"{key}: {f} dài {len(rec[f])} > {n}" for f, n in limits.items()
            if isinstance(rec.get(f), str) and len(rec[f]) > n]


# ------------------------------------------------------------------ exercise gate

def validate_exercises(items: list[dict], equipment: list[dict], muscles: list[dict],
                       media_allowed: bool = False) -> list[str]:
    errs: list[str] = []
    eq_codes = {e["code"] for e in equipment}
    mu_codes = {m["code"] for m in muscles}
    if eq_codes != set(EQUIPMENT_CODES) or len(equipment) != 20:
        errs.append("equipment export không đúng 20 mã canonical")
    if mu_codes != set(MUSCLE_CODES) or len(muscles) != 20:
        errs.append("muscle export không đúng 20 mã canonical")
    for m in muscles:
        if m["region"] != MUSCLE_REGION.get(m["code"]):
            errs.append(f"muscle {m['code']}: region sai")
    for d in _dupes(x["importKey"] for x in items):
        errs.append(f"importKey trùng: {d}")
    for d in _dupes(x["slug"] for x in items):
        errs.append(f"slug trùng: {d}")
    keys = [x["importKey"] for x in items]
    if keys != sorted(keys):
        errs.append("exercises không sắp theo importKey")
    for x in items:
        k = x["importKey"]
        if not re.match(r"^(HASANEYLDRM|FREE_EXERCISE_DB|VIEGYM):.+", k):
            errs.append(f"{k}: importKey sai định dạng")
        if not x.get("nameEn"):
            errs.append(f"{k}: thiếu nameEn")
        if not SLUG_RE.match(x.get("slug") or ""):
            errs.append(f"{k}: slug sai định dạng")
        errs += check_lengths(k, x, {"nameEn": 150, "nameVi": 200, "slug": 160})
        ext = x.get("sourceExternalId") or ""
        if len(ext) > 120:
            errs.append(f"{k}: sourceExternalId dài {len(ext)} > 120")
        if x.get("goldenCandidate") and not 1 <= len(x.get("safetyNotes") or []) <= 3:
            errs.append(f"{k}: golden candidate cần 1-3 safetyNotes")
        if x.get("difficulty") not in DIFFICULTIES:
            errs.append(f"{k}: difficulty không hợp lệ")
        if x.get("visibility") not in VISIBILITIES:
            errs.append(f"{k}: visibility không hợp lệ")
        if x.get("movementPattern") is not None and x["movementPattern"] not in MOVEMENT_PATTERNS:
            errs.append(f"{k}: movementPattern ngoài whitelist")
        mg = x.get("muscleGroups", [])
        if not any(m["role"] == "PRIMARY" for m in mg):
            errs.append(f"{k}: không có PRIMARY")
        for m in mg:
            if m["code"] not in mu_codes:
                errs.append(f"{k}: muscle {m['code']} không resolve")
            if m["role"] not in ROLES:
                errs.append(f"{k}: role {m['role']} sai")
        for d in _dupes(m["code"] for m in mg):
            errs.append(f"{k}: muscle trùng {d}")
        eq = x.get("equipment", [])
        if not eq:
            errs.append(f"{k}: không có equipment")
        for e in eq:
            if e["code"] not in eq_codes:
                errs.append(f"{k}: equipment {e['code']} không resolve")
        for d in _dupes(e["code"] for e in eq):
            errs.append(f"{k}: equipment trùng {d}")
        if eq and any(e["code"] == "BODYWEIGHT" for e in eq) and len(eq) > 1:
            errs.append(f"{k}: BODYWEIGHT lẫn thiết bị khác (rule tương thích không rõ)")
        if eq and {e["code"] for e in eq} == {"BODYWEIGHT"} and not is_compatible(x, set()):
            errs.append(f"{k}: bài bodyweight phải dùng được khi user chưa chọn thiết bị")
        if x.get("media") and not media_allowed:
            errs.append(f"{k}: có media nhưng nguồn mediaAllowed=false")
        if x["visibility"] == "PUBLIC":
            if not x.get("nameVi"):
                errs.append(f"{k}: PUBLIC thiếu nameVi")
            if not x.get("instructionSteps"):
                errs.append(f"{k}: PUBLIC thiếu instructionSteps tiếng Việt")
        s = x.get("searchName", "")
        if s != normalize_search(s) or normalize_search(x.get("nameEn", "")) not in s:
            errs.append(f"{k}: searchName sai")
        if x.get("nameVi") and normalize_search(x["nameVi"]) not in s:
            errs.append(f"{k}: searchName thiếu nameVi")
    return errs


def validate_golden_fixtures(items: list[dict]) -> list[str]:
    errs = []
    by_name = {}
    for x in items:
        by_name.setdefault(x["nameEn"].lower(), []).append(x)

    def eq(x):
        return {e["code"] for e in x["equipment"]}

    def need(name, codes):
        found = by_name.get(name.lower())
        if not found:
            errs.append(f"golden: không thấy '{name}'")
            return
        for x in found:
            if eq(x) != set(codes):
                errs.append(f"golden: {x['importKey']} cần {sorted(codes)} nhưng có {sorted(eq(x))}")

    need("Barbell Bench Press", {"BARBELL", "BENCH"})
    need("Incline Dumbbell Press", {"DUMBBELL", "ADJUSTABLE_BENCH"})
    need("Pull-Up", {"PULL_UP_BAR"})
    cable = [x for x in items if "CABLE_MACHINE" in eq(x)]
    if not cable:
        errs.append("golden: không có bài CABLE_MACHINE nào")
    for x in cable:
        if is_compatible(x, {"DUMBBELL", "BENCH"}):
            errs.append(f"golden: {x['importKey']} (cable) không được dùng được với {{DUMBBELL, BENCH}}")
    if any(not is_compatible(x, {"BARBELL", "BENCH"}) for x in by_name.get("barbell bench press", [])):
        errs.append("golden: Barbell Bench Press phải dùng được với {BARBELL, BENCH}")
    sel = selectable(items)
    hidden = [x for x in items if x["visibility"] == "HIDDEN"]
    if any(x["visibility"] != "PUBLIC" for x in sel) or set(map(id, sel)) & set(map(id, hidden)):
        errs.append("golden: HIDDEN lọt vào danh sách lựa chọn")
    return errs


def validate_golden_candidates(cands: list[dict], items: list[dict]) -> list[str]:
    errs = []
    if len(cands) != 120:
        errs.append(f"golden_candidates có {len(cands)} bài (cần 120)")
    pub = {x["importKey"]: x for x in items if x["visibility"] == "PUBLIC"}
    for c in cands:
        if c["importKey"] not in pub:
            errs.append(f"golden_candidates: {c['importKey']} không PUBLIC/không tồn tại")
    muscles = {c["primaryMuscle"] for c in cands}
    equip = {e for c in cands for e in c["equipment"]}
    if GOLDEN_MUSCLES - muscles:
        errs.append(f"golden_candidates thiếu nhóm cơ: {sorted(GOLDEN_MUSCLES - muscles)}")
    if GOLDEN_EQUIPMENT - equip:
        errs.append(f"golden_candidates thiếu thiết bị: {sorted(GOLDEN_EQUIPMENT - equip)}")
    return errs


# ------------------------------------------------------------------ food gate

def validate_foods(foods: list[dict], tolerance: float = 0.15) -> list[str]:
    errs = []
    for d in _dupes(f["importKey"] for f in foods):
        errs.append(f"food importKey trùng: {d}")
    for d in _dupes(f["slug"] for f in foods):
        errs.append(f"food slug trùng: {d}")
    keys = [f["importKey"] for f in foods]
    if keys != sorted(keys):
        errs.append("foods không sắp theo importKey")
    for f in foods:
        k = f["importKey"]
        for fld in ("name", "searchName", "slug", "category"):
            if not f.get(fld):
                errs.append(f"{k}: thiếu {fld}")
        if not f.get("servingAmount") or f["servingAmount"] <= 0:
            errs.append(f"{k}: servingAmount phải > 0")
        for fld in ("caloriesPerServing", "proteinGPerServing", "carbsGPerServing", "fatGPerServing"):
            v = f.get(fld)
            if not isinstance(v, (int, float)) or v < 0:
                errs.append(f"{k}: {fld} âm/thiếu")
        if not f.get("dataSource") and not f.get("sourceNote"):
            errs.append(f"{k}: thiếu dataSource/sourceNote")
        errs += check_lengths(k, f, {"dataSource": 60, "sourceNote": 300, "name": 150, "nameEn": 200, "slug": 180})
        g = f.get("gramsPerServing")
        if g is not None and g <= 0:
            errs.append(f"{k}: gramsPerServing không hợp lệ")
        if g is None and not f.get("estimated"):
            errs.append(f"{k}: không có gram nhưng estimated=false")
        if f.get("visibility") not in VISIBILITIES:
            errs.append(f"{k}: visibility không hợp lệ")
        kcal = f.get("caloriesPerServing") or 0
        if kcal > 0 and isinstance(f.get("proteinGPerServing"), (int, float)):
            dev = abs(kcal - (4 * f["proteinGPerServing"] + 4 * f["carbsGPerServing"] + 9 * f["fatGPerServing"])) / kcal
            if dev > tolerance and f["visibility"] == "PUBLIC":
                errs.append(f"{k}: macro outlier ({dev:.0%}) chưa ẩn")
            if dev > tolerance and not f.get("estimated"):
                errs.append(f"{k}: macro outlier nhưng estimated=false")
    return errs


# ------------------------------------------------------------------ main

def run(export_dir: Path = EXPORT_DIR, repo_root: Path = REPO_ROOT) -> list[str]:
    errs: list[str] = []
    ex_man = read_json(DATASETS_DIR / "manifests/exercise_sources.json")
    nu_man = read_json(DATASETS_DIR / "manifests/nutrition_sources.json")
    errs += check_manifest(ex_man, repo_root) + check_manifest(nu_man, repo_root)
    media_ok = any(s["mediaAllowed"] for s in ex_man["sources"])
    items = read_json(export_dir / "viegym_exercises_v1.json")["items"]
    equipment = read_json(export_dir / "viegym_equipment_v1.json")["items"]
    muscles = read_json(export_dir / "viegym_muscle_groups_v1.json")["items"]
    foods = read_json(export_dir / "viegym_foods_v1.json")["items"]
    errs += validate_exercises(items, equipment, muscles, media_allowed=media_ok)
    errs += validate_golden_fixtures(items)
    review = DATASETS_DIR / "exercise" / "review"
    unm = read_json(review / "unmapped_values.json")
    if unm.get("equipment") or unm.get("muscle"):
        errs.append(f"unmapped_values.json không rỗng: {unm}")
    errs += validate_golden_candidates(read_json(review / "golden_candidates.json"), items)
    errs += validate_foods(foods)
    return errs


def main() -> int:
    errs = run()
    if errs:
        print(f"[validate] {len(errs)} lỗi:", file=sys.stderr)
        for e in errs[:50]:
            print("  - " + e, file=sys.stderr)
        return 1
    print("[validate] OK: exercise gate, food gate, golden fixtures đều đạt")
    return 0


if __name__ == "__main__":
    sys.exit(main())
