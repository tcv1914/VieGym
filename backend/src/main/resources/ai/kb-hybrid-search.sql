-- Tìm kiếm lai cho RAG (docs/44-rag-design.md §1, §3.3). Dùng chung bởi KnowledgeRetriever (Spring)
-- và tools/knowledge/eval_retrieval.py: chỉ tham số dạng tên-có-dấu-hai-chấm, ép kiểu bằng CAST.
-- Tham số
--   query_embedding  văn bản dạng '[0.1,0.2,...]' (768 số, đã chuẩn hóa độ dài 1)
--   query_tsquery    tsquery dạng văn bản, vd 'bữa <-> tối | bữa | tối' (rỗng → chỉ dùng vector)
--   allow_draft      true → dùng cả chunk DRAFT, false → chỉ REVIEWED
--   candidate_k      số ứng viên lấy từ mỗi nhánh (vector, full-text)
--   min_similarity   cosine similarity tối thiểu của kết quả
--   top_k            số chunk trả về
-- Gộp hai nhánh bằng Reciprocal Rank Fusion, k = 60. Kết quả xếp từ liên quan nhất.
WITH query AS (
    SELECT CAST(:query_embedding AS vector) AS embedding,
           CAST(:query_tsquery AS tsquery) AS tsq
),
eligible AS (
    SELECT c.id, c.embedding, c.search_tsv
    FROM kb_chunks c
    WHERE c.embedding IS NOT NULL
      AND (c.review_status = 'REVIEWED' OR :allow_draft)
),
vector_hits AS (
    SELECT e.id, ROW_NUMBER() OVER (ORDER BY e.embedding <=> q.embedding, e.id) AS rnk
    FROM eligible e CROSS JOIN query q
    ORDER BY rnk
    LIMIT :candidate_k
),
text_hits AS (
    SELECT e.id, ROW_NUMBER() OVER (ORDER BY ts_rank_cd(e.search_tsv, q.tsq) DESC, e.id) AS rnk
    FROM eligible e CROSS JOIN query q
    WHERE e.search_tsv @@ q.tsq
    ORDER BY rnk
    LIMIT :candidate_k
),
fused AS (
    SELECT h.id, SUM(1.0 / (60 + h.rnk)) AS score
    FROM (SELECT id, rnk FROM vector_hits UNION ALL SELECT id, rnk FROM text_hits) h
    GROUP BY h.id
),
scored AS (
    SELECT c.id, c.doc_title, c.heading, c.content, c.source_name, c.attribution_notice,
           1 - (c.embedding <=> q.embedding) AS similarity, f.score
    FROM fused f
    JOIN kb_chunks c ON c.id = f.id
    CROSS JOIN query q
)
SELECT id, doc_title, heading, content, source_name, attribution_notice, similarity
FROM scored
WHERE similarity >= :min_similarity
ORDER BY score DESC, similarity DESC, id
LIMIT :top_k
