"""Trích nội dung tiếng Việt viết tay từ migration V5 (seed 32 bài) -> exercise/mappings/legacy_vi.json.

Khóa = id hasaneyldrm (4 chữ số trong đường dẫn media, ví dụ 'exercises/0025-xxx.jpg' -> '0025').
Chạy: python -I datasets/scripts/extract_legacy_vi.py
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from common import DATASETS_DIR, REPO_ROOT, BuildError, collapse_ws, read_json, write_json  # noqa: E402

V5_PATH = REPO_ROOT / "backend/src/main/resources/db/migration/V5__seed_exercises.sql"
OUT_PATH = DATASETS_DIR / "exercise" / "mappings" / "legacy_vi.json"
AUTHORED_PATH = DATASETS_DIR / "exercise" / "mappings" / "viegym_authored.json"
_EN_TAIL = re.compile(r"\(([^()]*)\)\s*$")
MEDIA_ID = re.compile(r"exercises/(\d{4})-")
_NULL = object()


def tokenize_values(sql: str) -> list[list[list]]:
    """Trả danh sách câu INSERT; mỗi câu là danh sách tuple; mỗi tuple là danh sách giá trị (str | None | str số).

    Chuỗi SQL: dấu nháy đơn, '' là nháy thoát, được phép nhiều dòng. Bỏ qua chú thích '--' và '/* */' ngoài chuỗi.
    """
    i, n = 0, len(sql)
    statements: list[list[list]] = []
    in_values = False
    tuples: list[list] = []
    cur: list | None = None
    word: list[str] = []

    def flush_word():
        if word and cur is not None:
            w = "".join(word)
            cur.append(None if w.upper() == "NULL" else w)
        word.clear()

    while i < n:
        c = sql[i]
        if c == "'":
            j, buf = i + 1, []
            while True:
                if j >= n:
                    raise BuildError("V5: chuỗi SQL không đóng")
                if sql[j] == "'":
                    if j + 1 < n and sql[j + 1] == "'":
                        buf.append("'")
                        j += 2
                        continue
                    break
                buf.append(sql[j])
                j += 1
            if cur is not None:
                cur.append("".join(buf))
            i = j + 1
            continue
        if sql.startswith("--", i):
            i = sql.find("\n", i)
            i = n if i < 0 else i
            continue
        if sql.startswith("/*", i):
            i = sql.find("*/", i)
            i = n if i < 0 else i + 2
            continue
        if not in_values:
            if re.match(r"values\b", sql[i:i + 7], re.I) and (i == 0 or not sql[i - 1].isalnum()):
                in_values, tuples = True, []
                i += 6
                continue
            i += 1
            continue
        if c == "(":
            cur = []
        elif c == ")":
            flush_word()
            if cur is not None:
                tuples.append(cur)
            cur = None
        elif c == ",":
            flush_word()
        elif c == ";" and cur is None:
            statements.append(tuples)
            in_values, tuples = False, []
        elif not c.isspace() and cur is not None:
            word.append(c)
        elif c.isspace():
            flush_word()
        i += 1
    if in_values and tuples:
        statements.append(tuples)
    return statements


def parse_columns(sql: str) -> list[str]:
    m = re.search(r"INSERT\s+INTO\s+\w+\s*\(([^)]*)\)\s*VALUES", sql, re.I)
    if not m:
        raise BuildError("V5: không thấy INSERT ... (cột) VALUES")
    return [c.strip() for c in m.group(1).split(",")]


def split_lines(text) -> list[str]:
    return [collapse_ws(s) for s in (text or "").split("\n") if collapse_ws(s)]


def extract(sql: str) -> dict[str, dict]:
    return extract_all(sql)[0]


def extract_all(sql: str) -> tuple[dict[str, dict], dict[str, dict]]:
    """(legacy theo id hasaneyldrm, authored theo legacyCode cho bài V5 không có media/bài tương ứng)."""
    cols = parse_columns(sql)
    out: dict[str, dict] = {}
    authored: dict[str, dict] = {}
    for stmt in tokenize_values(sql):
        for t in stmt:
            if len(t) != len(cols):
                raise BuildError(f"V5: tuple có {len(t)} giá trị, cần {len(cols)}: {t[:2]}")
            row = dict(zip(cols, t))
            m = MEDIA_ID.search(row.get("thumbnail_url") or row.get("media_url") or "")
            name = collapse_ws(row["name"])
            rec = {
                "legacyCode": row["code"],
                "nameVi": name,
                "instructionSteps": split_lines(row.get("instructions")),
                "commonMistakes": split_lines(row.get("common_mistakes")),
                "difficulty": row.get("difficulty"),
            }
            if not m:  # bài VieGym tự biên soạn, không có bài tương ứng trong hasaneyldrm
                en = _EN_TAIL.search(name)
                rec["nameEn"] = en.group(1).strip() if en else name
                authored[row["code"]] = rec
                continue
            if m.group(1) in out:
                raise BuildError(f"V5: id {m.group(1)} trùng")
            out[m.group(1)] = rec
    return out, authored


def main() -> int:
    try:
        data, authored = extract_all(V5_PATH.read_text(encoding="utf-8"))
    except BuildError as e:
        print(f"[extract_legacy_vi] LỖI: {e}", file=sys.stderr)
        return 1
    write_json(OUT_PATH, data)
    write_json(AUTHORED_PATH, authored)
    print(f"[extract_legacy_vi] {len(data)} bài (+{len(authored)} VieGym-authored) -> {OUT_PATH.relative_to(REPO_ROOT)}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
