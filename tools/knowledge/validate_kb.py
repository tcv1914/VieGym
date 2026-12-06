"""Kiểm tra định dạng kho tri thức knowledge/ theo knowledge/README.md.

Chạy: python -I tools/knowledge/validate_kb.py   (thoát mã 1 nếu có lỗi)
"""

import json
import re
import sys
from pathlib import Path

sys.stdout.reconfigure(encoding="utf-8")  # python -I bỏ qua PYTHONIOENCODING; console Windows mặc định cp1252

ROOT = Path(__file__).resolve().parents[2] / "knowledge"
REQUIRED = ["id", "title", "source_type", "source_name", "source_url", "license", "retrieved_at",
            "language", "evidence", "review_status"]
SOURCE_TYPES = {"GLOSSARY", "APP_RULE", "NUTRITION_GUIDELINE", "FOOD_COMPOSITION", "TRAINING_GUIDELINE",
                "SPORTS_NUTRITION", "SAFETY_RULE"}
EVIDENCE = {"OFFICIAL", "PEER_REVIEWED", "INTERNAL", "CURATED"}
SKIP_MD = {"README.md", "SOURCES.md"}

errors: list[str] = []
warnings: list[str] = []
ids: dict[str, Path] = {}
stats = {"md": 0, "chunks": 0, "json": 0}


def parse_frontmatter(text: str) -> tuple[dict[str, str], str] | None:
    m = re.match(r"^---\r?\n(.*?)\r?\n---\r?\n(.*)$", text, re.S)
    if not m:
        return None
    meta = {}
    for line in m.group(1).splitlines():
        kv = re.match(r"^([a-z_]+):\s*(.*?)\s*(#.*)?$", line)
        if kv:
            meta[kv.group(1)] = kv.group(2).strip().strip('"')
    return meta, m.group(2)


def check_md(path: Path) -> None:
    rel = path.relative_to(ROOT)
    parsed = parse_frontmatter(path.read_text(encoding="utf-8"))
    if parsed is None:
        if path.name not in SKIP_MD and path.parent != ROOT:
            errors.append(f"{rel}: thiếu frontmatter")
        return
    meta, body = parsed
    stats["md"] += 1
    for key in REQUIRED:
        if key not in meta:
            errors.append(f"{rel}: thiếu trường '{key}'")
    if meta.get("source_type") not in SOURCE_TYPES:
        errors.append(f"{rel}: source_type không hợp lệ: {meta.get('source_type')}")
    if meta.get("evidence") not in EVIDENCE:
        errors.append(f"{rel}: evidence không hợp lệ: {meta.get('evidence')}")
    doc_id = meta.get("id", "")
    if doc_id in ids:
        errors.append(f"{rel}: id trùng với {ids[doc_id].relative_to(ROOT)}")
    ids[doc_id] = path
    sections = re.split(r"(?m)^## ", body)[1:]
    if not sections and path.name not in SKIP_MD:
        errors.append(f"{rel}: không có chunk '## '")
    for sec in sections:
        stats["chunks"] += 1
        title = sec.splitlines()[0].strip()
        words = len(re.findall(r"\w+", sec))
        if words < 40 or words > 550:
            warnings.append(f"{rel} › {title}: {words} từ (nên 80–400)")
        if path.name not in SKIP_MD and "Nguồn:" not in sec:
            warnings.append(f"{rel} › {title}: thiếu dòng 'Nguồn:'")


def check_json(path: Path) -> None:
    rel = path.relative_to(ROOT)
    try:
        data = json.loads(path.read_text(encoding="utf-8"))
    except (ValueError, UnicodeDecodeError) as exc:
        errors.append(f"{rel}: JSON lỗi: {exc}")
        return
    stats["json"] += 1
    if not isinstance(data, dict) or "$meta" not in data:
        errors.append(f"{rel}: thiếu '$meta'")
    elif not isinstance(data.get("items"), list):
        warnings.append(f"{rel}: không có mảng 'items'")


for p in sorted(ROOT.rglob("*")):
    if p.suffix == ".md":
        check_md(p)
    elif p.suffix == ".json":
        check_json(p)

for w in warnings:
    print("WARN ", w)
for e in errors:
    print("ERROR", e)
print(f"\n{stats['md']} file md, {stats['chunks']} chunk, {stats['json']} file json — "
      f"{len(errors)} lỗi, {len(warnings)} cảnh báo")
sys.exit(1 if errors else 0)
