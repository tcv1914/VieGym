"""Nạp knowledge/**/*.md vào bảng kb_chunks (docs/44-rag-design.md §5).

Chạy: python -I -X utf8 tools/knowledge/ingest_kb.py [--dry-run] [--model gemini-embedding-001]
Biến môi trường: DB_URL (jdbc:postgresql://host:port/db), DB_USERNAME, DB_PASSWORD (bắt buộc),
AI_SERVICE_URL, AI_INTERNAL_KEY (bắt buộc trừ --dry-run). Thoát mã 1 nếu có lỗi.
"""

import argparse
import hashlib
import os
import re
import sys
import time
from pathlib import Path
from urllib.parse import urlparse

sys.stdout.reconfigure(encoding="utf-8")
sys.stderr.reconfigure(encoding="utf-8")

ROOT = Path(__file__).resolve().parents[2] / "knowledge"
# Gói miễn phí Gemini giới hạn số yêu cầu/token mỗi phút: lô nhỏ, gặp 502 (thường là 429 phía Google)
# thì chờ rồi thử lại.
BATCH = 20
RETRY_WAITS = (20, 40, 65)
DIMENSIONS = 768


class IngestError(Exception):
    pass


# Giống tools/knowledge/validate_kb.py (parse_frontmatter + tách '## '). README.md/SOURCES.md luôn bị bỏ
# (docs/44 §5): food-composition-vn/README.md có frontmatter nhưng chỉ mô tả cấu trúc file JSON,
# không phải tri thức để trả lời user — nên số chunk nạp (166) ít hơn số validate_kb đếm (171).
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


SKIP_MD = {"README.md", "SOURCES.md"}


def load_chunks() -> tuple[int, list[dict]]:
    chunks: list[dict] = []
    files = 0
    for path in sorted(ROOT.rglob("*.md")):
        if path.name in SKIP_MD:
            continue
        parsed = parse_frontmatter(path.read_text(encoding="utf-8"))
        if parsed is None:
            continue
        meta, body = parsed
        files += 1
        for key in ("id", "title", "source_type", "source_name", "evidence", "review_status"):
            if not meta.get(key):
                raise IngestError(f"{path.relative_to(ROOT)}: thiếu trường '{key}'")
        for i, sec in enumerate(re.split(r"(?m)^## ", body)[1:], start=1):
            heading, _, content = sec.partition("\n")
            heading, content = heading.strip(), content.strip()
            chunks.append({
                "id": f"{meta['id']}#{i:02d}",
                "doc_id": meta["id"],
                "doc_title": meta["title"],
                "heading": heading,
                "content": content,
                "source_type": meta["source_type"],
                "source_name": meta["source_name"],
                "source_url": meta.get("source_url") or None,
                "license": meta.get("license") or None,
                "evidence": meta["evidence"],
                "review_status": meta["review_status"],
                "attribution_notice": meta.get("attribution_notice") or None,
                "text": f"{meta['title']} — {heading}\n{content}",
            })
    ids = [c["id"] for c in chunks]
    if len(ids) != len(set(ids)):
        raise IngestError("id chunk bị trùng")
    return files, chunks


def conninfo(db_url: str, user: str, password: str) -> dict:
    url = db_url[len("jdbc:"):] if db_url.startswith("jdbc:") else db_url
    u = urlparse(url)
    if u.scheme not in ("postgresql", "postgres") or not u.path.strip("/"):
        raise IngestError("DB_URL không hợp lệ (cần jdbc:postgresql://host:port/db)")
    return {"host": u.hostname or "localhost", "port": u.port or 5432, "dbname": u.path.strip("/"),
            "user": user, "password": password, "connect_timeout": 10}


def embed(client, base: str, key: str, texts: list[str], model: str) -> list[list[float]]:
    out: list[list[float]] = []
    for i in range(0, len(texts), BATCH):
        batch = texts[i:i + BATCH]
        for wait in (*RETRY_WAITS, None):
            r = client.post(f"{base}/internal/embed", headers={"X-Internal-Key": key},
                            json={"texts": batch, "taskType": "RETRIEVAL_DOCUMENT"})
            if r.status_code not in (502, 504) or wait is None:
                break
            print(f"  /internal/embed trả {r.status_code}, chờ {wait} s rồi thử lại", flush=True)
            time.sleep(wait)
        if r.status_code != 200:
            raise IngestError(f"/internal/embed trả {r.status_code}")
        data = r.json()
        got = str(data.get("model", "")).removeprefix("models/")
        if got != model.removeprefix("models/"):
            raise IngestError(f"model trả về '{got}' khác --model '{model}'")
        vecs = data.get("vectors") or []
        if len(vecs) != len(batch) or any(len(v) != DIMENSIONS for v in vecs):
            raise IngestError("số vector hoặc số chiều không đúng")
        out.extend(vecs)
    return out


UPSERT = """
INSERT INTO kb_chunks (id, doc_id, doc_title, heading, content, source_type, source_name, source_url, license,
                       evidence, review_status, attribution_notice, content_hash, embedding, embedding_model)
VALUES (%(id)s, %(doc_id)s, %(doc_title)s, %(heading)s, %(content)s, %(source_type)s, %(source_name)s,
        %(source_url)s, %(license)s, %(evidence)s, %(review_status)s, %(attribution_notice)s, %(content_hash)s,
        CAST(%(vec)s AS vector), %(model)s)
ON CONFLICT (id) DO UPDATE SET
    doc_id = EXCLUDED.doc_id, doc_title = EXCLUDED.doc_title, heading = EXCLUDED.heading,
    content = EXCLUDED.content, source_type = EXCLUDED.source_type, source_name = EXCLUDED.source_name,
    source_url = EXCLUDED.source_url, license = EXCLUDED.license, evidence = EXCLUDED.evidence,
    review_status = EXCLUDED.review_status, attribution_notice = EXCLUDED.attribution_notice,
    content_hash = EXCLUDED.content_hash, embedding = EXCLUDED.embedding,
    embedding_model = EXCLUDED.embedding_model, updated_at = now()
"""

# Chỉ metadata đổi (hash giữ nguyên) thì không cần nhúng lại; hash gồm tiêu đề + heading + thân nên
# metadata nguồn đổi mà hash không đổi vẫn được cập nhật ở đây.
META_UPDATE = """
UPDATE kb_chunks SET doc_id = %(doc_id)s, source_type = %(source_type)s, source_name = %(source_name)s,
    source_url = %(source_url)s, license = %(license)s, evidence = %(evidence)s,
    review_status = %(review_status)s, attribution_notice = %(attribution_notice)s
WHERE id = %(id)s AND (doc_id, source_type, source_name, source_url, license, evidence, review_status,
    attribution_notice) IS DISTINCT FROM (%(doc_id)s, %(source_type)s, %(source_name)s, %(source_url)s,
    %(license)s, %(evidence)s, %(review_status)s, %(attribution_notice)s)
"""


def run(args) -> None:
    files, chunks = load_chunks()
    if args.dry_run:
        print(f"{files} file, {len(chunks)} chunk")
        for c in chunks[:3]:
            print(" ", c["id"])
        return

    password = os.environ.get("DB_PASSWORD")
    key = os.environ.get("AI_INTERNAL_KEY")
    if not password:
        raise IngestError("thiếu DB_PASSWORD")
    if not key:
        raise IngestError("thiếu AI_INTERNAL_KEY")
    import httpx
    import psycopg

    model = args.model
    for c in chunks:
        c["content_hash"] = hashlib.sha256(f"{model}\n{c['text']}".encode("utf-8")).hexdigest()
    conn_args = conninfo(os.environ.get("DB_URL", "jdbc:postgresql://127.0.0.1:5432/viegym"),
                         os.environ.get("DB_USERNAME", "viegym"), password)
    base = os.environ.get("AI_SERVICE_URL", "http://127.0.0.1:8000").rstrip("/")

    with psycopg.connect(**conn_args) as conn:
        existing = dict(conn.execute("SELECT id, content_hash FROM kb_chunks").fetchall())
        todo = [c for c in chunks if existing.get(c["id"]) != c["content_hash"]]
        new_ids = {c["id"] for c in chunks}
        gone = [i for i in existing if i not in new_ids]
        added = sum(1 for c in todo if c["id"] not in existing)
        updated = len(todo) - added

        vectors: list[list[float]] = []
        if todo:
            with httpx.Client(timeout=60) as client:
                vectors = embed(client, base, key, [c["text"] for c in todo], model)

        with conn.transaction():
            with conn.cursor() as cur:
                for c, v in zip(todo, vectors):
                    cur.execute(UPSERT, {**c, "vec": "[" + ",".join(repr(float(x)) for x in v) + "]",
                                         "model": model})
                todo_ids = {c["id"] for c in todo}
                for c in chunks:
                    if c["id"] not in todo_ids:
                        cur.execute(META_UPDATE, c)
                if gone:
                    cur.execute("DELETE FROM kb_chunks WHERE id = ANY(%s)", (gone,))
    print(f"thêm {added}, sửa {updated}, xóa {len(gone)}, giữ nguyên {len(chunks) - len(todo)}; "
          f"tổng {len(chunks)} chunk")


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("--dry-run", action="store_true", help="chỉ tách chunk, không gọi mạng/DB")
    ap.add_argument("--model", default="gemini-embedding-001", help="tên model dùng cho content_hash")
    args = ap.parse_args()
    try:
        run(args)
    except IngestError as exc:
        print(f"LỖI: {exc}", file=sys.stderr)
        sys.exit(1)
    except Exception as exc:  # không in chi tiết có thể chứa secret
        print(f"LỖI: {type(exc).__name__}", file=sys.stderr)
        sys.exit(1)


if __name__ == "__main__":
    main()
