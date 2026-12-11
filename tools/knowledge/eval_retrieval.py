"""Đánh giá truy xuất RAG (docs/44 §5) trên kb_chunks đã nạp bằng ingest_kb.py.

Dùng nguyên SQL của Spring (backend/src/main/resources/ai/kb-hybrid-search.sql) và cùng quy tắc tạo
câu truy vấn/tsquery như KnowledgeRetriever.java (từ dừng đọc thẳng từ file Java).

Chạy (ai-service đang chạy, cùng biến môi trường như ingest_kb.py):
  python -I -X utf8 tools/knowledge/eval_retrieval.py [--top-k 5] [--min-sim 0.6 0.65 0.7 ...] [--show]
"""

import argparse
import json
import os
import re
import sys
import time
import unicodedata
from pathlib import Path

import httpx
import psycopg

sys.stdout.reconfigure(encoding="utf-8")
sys.path.insert(0, str(Path(__file__).resolve().parent))
from ingest_kb import conninfo  # noqa: E402

REPO = Path(__file__).resolve().parents[2]
SQL_FILE = REPO / "backend/src/main/resources/ai/kb-hybrid-search.sql"
RETRIEVER = REPO / "backend/src/main/java/com/viegym/backend/ai/KnowledgeRetriever.java"
CASES = REPO / "knowledge/eval/retrieval_cases.jsonl"
SHORT_QUESTION = 60
MAX_TERMS = 64
ANSWERABLE = {"direct", "paraphrase", "no_diacritics", "followup"}


def stop_words() -> set[str]:
    src = RETRIEVER.read_text(encoding="utf-8")
    block = re.search(r"STOP_WORDS = Set\.of\((.*?)\);", src, re.S).group(1)
    return set(re.findall(r'"([^"]+)"', block))


STOP = stop_words()


def keep(w: str) -> bool:
    return len(w) >= 2 and w not in STOP


def ts_query(text: str) -> str:
    words = re.findall(r"[^\W_]+", unicodedata.normalize("NFC", text).lower())
    phrases, singles = {}, {}
    for i, w in enumerate(words):
        if not keep(w):
            continue
        singles[w] = None
        if i + 1 < len(words) and keep(words[i + 1]):
            phrases[f"{w} <-> {words[i + 1]}"] = None
    terms = list(phrases)[: MAX_TERMS // 2]
    terms += list(singles)[: MAX_TERMS - len(terms)]
    return " | ".join(terms)


def query_text(case: dict) -> str:
    q = case["question"]
    if len(q) < SHORT_QUESTION and case.get("previous"):
        return case["previous"] + "\n" + q
    return q


def to_psycopg(sql: str) -> str:
    # :name → %(name)s; file SQL không dùng '::' nên không nhầm với ép kiểu.
    return re.sub(r"(?<!:):([a-z_]+)", r"%(\1)s", sql.replace("%", "%%"))


def embed_queries(texts: list[str]) -> list[list[float]]:
    base = os.environ.get("AI_SERVICE_URL", "http://127.0.0.1:8000").rstrip("/")
    key = os.environ.get("AI_INTERNAL_KEY", "")
    if not key:
        sys.exit("Thiếu AI_INTERNAL_KEY")
    for wait in (20, 40, 65, None):  # gói miễn phí Gemini hay trả 429 → ai-service 502
        r = httpx.post(f"{base}/internal/embed", headers={"X-Internal-Key": key}, timeout=60,
                       json={"texts": texts, "taskType": "RETRIEVAL_QUERY"})
        if r.status_code not in (502, 504) or wait is None:
            break
        print(f"/internal/embed trả {r.status_code}, chờ {wait} s", flush=True)
        time.sleep(wait)
    r.raise_for_status()
    return r.json()["vectors"]


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--top-k", type=int, default=5)
    ap.add_argument("--candidate-k", type=int, default=20)
    ap.add_argument("--min-sim", type=float, nargs="+", default=[0.60])
    ap.add_argument("--cache", type=Path, help="file JSON lưu vector câu hỏi để chạy lại không gọi Gemini")
    ap.add_argument("--show", action="store_true", help="in kết quả từng câu (ngưỡng đầu tiên)")
    args = ap.parse_args()

    cases = [json.loads(line) for line in CASES.read_text(encoding="utf-8").splitlines() if line.strip()]
    texts = [query_text(c) for c in cases]
    cached = json.loads(args.cache.read_text(encoding="utf-8")) if args.cache and args.cache.exists() else {}
    missing = [t for t in texts if t not in cached]
    if missing:
        cached.update(zip(missing, embed_queries(missing)))
        if args.cache:
            args.cache.write_text(json.dumps(cached), encoding="utf-8")
    vectors = [cached[t] for t in texts]
    sql = to_psycopg(SQL_FILE.read_text(encoding="utf-8"))
    password = os.environ.get("DB_PASSWORD") or sys.exit("Thiếu DB_PASSWORD")
    conn_args = conninfo(os.environ.get("DB_URL", "jdbc:postgresql://127.0.0.1:5432/viegym"),
                         os.environ.get("DB_USERNAME", "viegym"), password)

    with psycopg.connect(**conn_args) as conn:
        for t_idx, min_sim in enumerate(args.min_sim):
            stats: dict[str, list] = {}
            for case, vec in zip(cases, vectors):
                params = {"query_embedding": "[" + ",".join(map(repr, vec)) + "]",
                          "query_tsquery": ts_query(query_text(case)), "allow_draft": True,
                          "candidate_k": args.candidate_k, "min_similarity": min_sim, "top_k": args.top_k}
                rows = conn.execute(sql, params).fetchall()
                got = [r[0] for r in rows]
                kind = case["kind"]
                rank = next((i + 1 for i, g in enumerate(got) if g in case["expected"]), None)
                stats.setdefault(kind, []).append((rank, len(got)))
                if args.show and t_idx == 0:
                    sims = ", ".join(f"{r[0]}({r[6]:.2f})" for r in rows)
                    mark = "OK " if (rank if kind in ANSWERABLE else not got) else "-- "
                    print(f"{mark}{case['id']} [{kind}] {case['question']}\n     → {sims or '(không có)'}")
            print(f"\n== min_similarity={min_sim} top_k={args.top_k}")
            ans = [s for k, v in stats.items() if k in ANSWERABLE for s in v]
            for kind, v in sorted(stats.items()):
                if kind in ANSWERABLE:
                    hit = sum(1 for r, _ in v if r)
                    mrr = sum(1 / r for r, _ in v if r) / len(v)
                    print(f"  {kind:14} hit@{args.top_k} {hit}/{len(v)}  MRR {mrr:.2f}")
                else:
                    empty = sum(1 for _, n in v if n == 0)
                    print(f"  {kind:14} không lấy chunk nào {empty}/{len(v)}  (trung bình {sum(n for _, n in v) / len(v):.1f} chunk)")
            hit = sum(1 for r, _ in ans if r)
            print(f"  {'TỔNG trả lời được':14} hit@{args.top_k} {hit}/{len(ans)}  MRR "
                  f"{sum(1 / r for r, _ in ans if r) / len(ans):.2f}")


if __name__ == "__main__":
    main()
