"""Kiểm tra kho tri thức an toàn khớp/đau (knowledge/safety/).

Chạy: python -I tools/knowledge/check_safety.py [đường_dẫn_repo]
Thoát mã 0 nếu mọi kiểm tra pass, 1 nếu có lỗi (in danh sách lỗi).

Kiểm tra:
- joint_load.json: enum movement_pattern/joint/load hợp lệ; phủ đủ mọi pattern (trừ other), mỗi pattern 1 lần.
- pain_rules.json: phủ đủ mọi joint + "general"; pattern hợp lệ; avoid / modify / safer đôi một không giao nhau;
  khớp tải high -> phải nằm trong avoid; tải moderate -> avoid hoặc modify; safer không được tải khớp đó;
  có red flag, lời khuyên nhắc bác sĩ/vật lý trị liệu.
- *.md: frontmatter đúng quy ước README; mỗi chunk `##` 80-400 từ, kết thúc bằng dòng "Nguồn:", có khuyên gặp
  bác sĩ/chuyên viên vật lý trị liệu; không tên thuốc/liều, không hứa phục hồi; mỗi joint có file; có chunk từ chối.
"""
import json
import re
import sys
from pathlib import Path

JOINTS = ["shoulder", "elbow", "wrist", "neck", "upper_back", "lower_back", "hip", "knee", "ankle"]
PATTERNS = [
    "horizontal_push", "vertical_push", "horizontal_pull", "vertical_pull", "squat", "hinge", "lunge",
    "carry", "core_flexion", "core_anti_extension", "core_rotation", "elbow_flexion", "elbow_extension",
    "shoulder_raise", "shoulder_shrug", "calf_raise", "knee_extension", "knee_flexion", "hip_abduction",
    "hip_adduction", "hip_extension_isolation", "wrist_forearm", "neck", "cardio", "mobility", "other",
]
REQUIRED_PATTERNS = [p for p in PATTERNS if p != "other"]
LOADS = {"high", "moderate"}
EMPTY_JOINTS_OK = {"mobility"}
META_KEYS = ["source_name", "source_url", "license", "retrieved_at"]
FM_KEYS = ["id", "title", "source_type", "source_name", "source_url", "license", "retrieved_at",
           "language", "evidence", "review_status"]
REFER_RE = re.compile(r"bác sĩ|vật lý trị liệu", re.IGNORECASE)
FORBIDDEN_RE = re.compile(
    r"\b\d+\s*(mg|mcg|ml|viên)\b|paracetamol|ibuprofen|aspirin|diclofenac|naproxen|corticoid|steroid"
    r"|khỏi hẳn|chắc chắn (sẽ )?khỏi|đảm bảo (hồi phục|khỏi)|cam kết (hồi phục|khỏi)",
    re.IGNORECASE,
)
ID_RE = re.compile(r"^[a-z0-9]+(-[a-z0-9]+)*$")

errors: list[str] = []


def err(msg: str) -> None:
    errors.append(msg)


def load_json(path: Path):
    try:
        return json.loads(path.read_text(encoding="utf-8"))
    except (OSError, ValueError) as e:
        err(f"{path.name}: không đọc được JSON ({e})")
        return None


def check_meta(name: str, data) -> list:
    if not isinstance(data, dict) or "$meta" not in data or "items" not in data:
        err(f"{name}: phải là {{\"$meta\":..., \"items\":[...]}}")
        return []
    if next(iter(data)) != "$meta":
        err(f"{name}: $meta phải đứng đầu file")
    meta = data["$meta"]
    for k in META_KEYS:
        if k not in meta:
            err(f"{name}: $meta thiếu {k}")
    if meta.get("evidence") != "CURATED":
        err(f"{name}: $meta.evidence phải là CURATED")
    items = data["items"]
    if not isinstance(items, list):
        err(f"{name}: items phải là mảng")
        return []
    return items


def check_joint_load(items) -> dict:
    """Trả về load[pattern][joint] = high|moderate."""
    load: dict[str, dict[str, str]] = {}
    for i, it in enumerate(items):
        p = it.get("movement_pattern")
        where = f"joint_load.json items[{i}] ({p})"
        if p not in PATTERNS or p == "other":
            err(f"{where}: movement_pattern không hợp lệ")
            continue
        if p in load:
            err(f"{where}: pattern lặp lại")
        joints = it.get("joints")
        if not isinstance(joints, list):
            err(f"{where}: joints phải là mảng")
            continue
        if not joints and p not in EMPTY_JOINTS_OK:
            err(f"{where}: joints rỗng")
        if not str(it.get("note", "")).strip():
            err(f"{where}: thiếu note")
        m: dict[str, str] = {}
        for j in joints:
            jn, ld = j.get("joint"), j.get("load")
            if jn not in JOINTS:
                err(f"{where}: joint không hợp lệ: {jn!r}")
            if ld not in LOADS:
                err(f"{where}: load không hợp lệ: {ld!r}")
            if jn in m:
                err(f"{where}: joint {jn} lặp lại")
            m[jn] = ld
        load[p] = m
    missing = [p for p in REQUIRED_PATTERNS if p not in load]
    if missing:
        err(f"joint_load.json: thiếu pattern {missing}")
    return load


def check_pain_rules(items, load: dict) -> None:
    seen = set()
    for i, it in enumerate(items):
        joint = it.get("joint")
        where = f"pain_rules.json items[{i}] ({joint})"
        if joint not in JOINTS and joint != "general":
            err(f"{where}: joint không hợp lệ")
            continue
        if joint in seen:
            err(f"{where}: joint lặp lại")
        seen.add(joint)

        avoid = it.get("avoid_patterns", [])
        modify_list = it.get("modify_patterns", [])
        safer = it.get("safer_patterns", [])
        if not all(isinstance(x, list) for x in (avoid, modify_list, safer)):
            err(f"{where}: avoid/modify/safer phải là mảng")
            continue
        modify = []
        for mp in modify_list:
            if not isinstance(mp, dict) or not str(mp.get("how_vi", "")).strip():
                err(f"{where}: modify_patterns cần {{pattern, how_vi}} không rỗng")
            modify.append(mp.get("pattern") if isinstance(mp, dict) else None)
        for label, lst in (("avoid", avoid), ("modify", modify), ("safer", safer)):
            for p in lst:
                if p not in PATTERNS or p == "other":
                    err(f"{where}: {label} có pattern không hợp lệ {p!r}")
            if len(set(lst)) != len(lst):
                err(f"{where}: {label} có pattern lặp")
        sa, sm, ss = set(avoid), set(modify), set(safer)
        for a, b, na, nb in ((sa, ss, "avoid", "safer"), (sa, sm, "avoid", "modify"), (sm, ss, "modify", "safer")):
            if a & b:
                err(f"{where}: {na} và {nb} giao nhau: {sorted(a & b)}")

        if not it.get("red_flags_vi"):
            err(f"{where}: thiếu red_flags_vi")
        advice = str(it.get("advice_vi", ""))
        if not REFER_RE.search(advice):
            err(f"{where}: advice_vi phải khuyên gặp bác sĩ/chuyên viên vật lý trị liệu")
        text = json.dumps(it, ensure_ascii=False)
        if FORBIDDEN_RE.search(text):
            err(f"{where}: có tên thuốc/liều hoặc lời hứa phục hồi: {FORBIDDEN_RE.search(text).group(0)!r}")

        if joint == "general":
            if it.get("stop_all_training_on_red_flag") is not True:
                err(f"{where}: cần stop_all_training_on_red_flag = true")
            if not it.get("clearance_required_vi"):
                err(f"{where}: thiếu clearance_required_vi")
            continue
        if not safer:
            err(f"{where}: safer_patterns rỗng")
        for p, m in load.items():
            lv = m.get(joint)
            if lv == "high" and p not in sa:
                err(f"{where}: {p} tải high lên {joint} nhưng không nằm trong avoid_patterns")
            if lv == "moderate" and p not in sa | sm:
                err(f"{where}: {p} tải moderate lên {joint} nhưng không nằm trong avoid/modify")
        for p in safer:
            if joint in load.get(p, {}):
                err(f"{where}: safer có {p} nhưng {p} tải {joint} ({load[p][joint]})")
    missing = [j for j in JOINTS + ["general"] if j not in seen]
    if missing:
        err(f"pain_rules.json: thiếu joint {missing}")


def parse_frontmatter(text: str):
    if not text.startswith("---\n"):
        return None, text
    end = text.find("\n---\n", 4)
    if end < 0:
        return None, text
    fm = {}
    for line in text[4:end].splitlines():
        if ":" in line and not line.startswith(" "):
            k, v = line.split(":", 1)
            fm[k.strip()] = v.split(" #")[0].strip().strip('"')
    return fm, text[end + 5:]


def check_markdown(safety_dir: Path) -> None:
    ids = set()
    joints_covered = set()
    has_refusal = False
    files = sorted(safety_dir.glob("*.md"))
    if not files:
        err("knowledge/safety: không có file .md")
    for f in files:
        text = f.read_text(encoding="utf-8").replace("\r\n", "\n")
        fm, body = parse_frontmatter(text)
        if fm is None:
            err(f"{f.name}: thiếu frontmatter YAML")
            continue
        for k in FM_KEYS:
            if not fm.get(k):
                err(f"{f.name}: frontmatter thiếu {k}")
        if fm.get("source_type") != "SAFETY_RULE":
            err(f"{f.name}: source_type phải là SAFETY_RULE")
        if fm.get("evidence") not in {"CURATED", "OFFICIAL"}:
            err(f"{f.name}: evidence phải là CURATED hoặc OFFICIAL")
        if fm.get("language") != "vi":
            err(f"{f.name}: language phải là vi")
        if fm.get("review_status") != "DRAFT":
            err(f"{f.name}: review_status phải là DRAFT")
        fid = fm.get("id", "")
        if not ID_RE.match(fid):
            err(f"{f.name}: id phải kebab-case")
        if fid in ids:
            err(f"{f.name}: id trùng {fid}")
        ids.add(fid)
        j = fm.get("joint")
        if j not in JOINTS and j != "general":
            err(f"{f.name}: frontmatter joint không hợp lệ: {j!r}")
        joints_covered.add(j)

        m = FORBIDDEN_RE.search(body)
        if m:
            err(f"{f.name}: có tên thuốc/liều hoặc lời hứa phục hồi: {m.group(0)!r}")
        chunks = re.split(r"(?m)^## ", body)
        if chunks[0].strip():
            err(f"{f.name}: có nội dung trước chunk ## đầu tiên")
        if len(chunks) < 2:
            err(f"{f.name}: không có chunk ##")
        for c in chunks[1:]:
            title, _, content = c.partition("\n")
            where = f"{f.name} [## {title.strip()}]"
            if "từ chối" in title.lower():
                has_refusal = True
            words = len(content.split())
            if not 80 <= words <= 400:
                err(f"{where}: {words} từ (cần 80-400)")
            lines = [ln for ln in content.strip().splitlines() if ln.strip()]
            if not lines or not lines[-1].startswith("Nguồn:"):
                err(f"{where}: phải kết thúc bằng dòng 'Nguồn: ...'")
            if not REFER_RE.search(content):
                err(f"{where}: phải khuyên gặp bác sĩ/chuyên viên vật lý trị liệu")
    missing = [j for j in JOINTS + ["general"] if j not in joints_covered]
    if missing:
        err(f"knowledge/safety/*.md: thiếu file cho joint {missing}")
    if not has_refusal:
        err("knowledge/safety/*.md: thiếu chunk 'Khi nào AI Coach phải từ chối ...'")


def main() -> int:
    # python -I bỏ qua PYTHONIOENCODING; console Windows mặc định cp1252 không in được tiếng Việt.
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    root = Path(sys.argv[1]) if len(sys.argv) > 1 else Path(__file__).resolve().parents[2]
    safety = root / "knowledge" / "safety"
    jl = load_json(safety / "joint_load.json")
    pr = load_json(safety / "pain_rules.json")
    load = check_joint_load(check_meta("joint_load.json", jl)) if jl is not None else {}
    if pr is not None:
        check_pain_rules(check_meta("pain_rules.json", pr), load)
    check_markdown(safety)
    if errors:
        print(f"FAIL: {len(errors)} lỗi")
        for e in errors:
            print(" -", e)
        return 1
    print(f"OK: {len(load)} pattern, {len(JOINTS)} joint + general, "
          f"{len(list(safety.glob('*.md')))} file .md hợp lệ")
    return 0


if __name__ == "__main__":
    sys.exit(main())
