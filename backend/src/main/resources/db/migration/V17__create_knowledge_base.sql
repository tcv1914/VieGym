-- RAG văn bản (docs/44-rag-design.md). Cần image pgvector/pgvector:pg17 (Postgres 17 + extension vector).
CREATE EXTENSION IF NOT EXISTS vector;

-- Một hàng = một mục '## ' của file knowledge/**/*.md. Nạp/cập nhật bằng tools/knowledge/ingest_kb.py,
-- không sửa tay. Dữ liệu công khai, không chứa dữ liệu cá nhân.
CREATE TABLE kb_chunks (
    id VARCHAR(200) PRIMARY KEY,            -- '<doc id>#<số thứ tự 2 chữ số>', vd 'training-who-adults-aerobic#02'
    doc_id VARCHAR(120) NOT NULL,
    doc_title TEXT NOT NULL,
    heading TEXT NOT NULL,                  -- tiêu đề '## ' (không có dấu #)
    content TEXT NOT NULL,                  -- thân mục, gồm cả dòng 'Nguồn: ...'
    source_type VARCHAR(40) NOT NULL,
    source_name TEXT NOT NULL,
    source_url TEXT,
    license TEXT,
    evidence VARCHAR(20) NOT NULL,
    review_status VARCHAR(20) NOT NULL,
    attribution_notice TEXT,
    content_hash CHAR(64) NOT NULL,         -- sha256 hex của chuỗi đem nhúng; đổi → nhúng lại
    embedding vector(768),                  -- null khi chưa nhúng; đã chuẩn hóa độ dài 1
    embedding_model VARCHAR(80),
    search_tsv tsvector GENERATED ALWAYS AS (to_tsvector('simple', heading || ' ' || content)) STORED,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT kb_chunks_review_status_check CHECK (review_status IN ('DRAFT', 'REVIEWED')),
    CONSTRAINT kb_chunks_embedding_model_check CHECK ((embedding IS NULL) = (embedding_model IS NULL))
);

-- Vài trăm hàng: quét tuần tự cho vector là đủ nhanh và chính xác, chưa cần HNSW.
CREATE INDEX kb_chunks_search_tsv_idx ON kb_chunks USING gin (search_tsv);
CREATE INDEX kb_chunks_doc_id_idx ON kb_chunks (doc_id);

-- Chunk đã đưa vào prompt cho từng câu trả lời: để kiểm tra/đánh giá, không hiển thị cho user.
-- Không FK tới kb_chunks: nạp lại kho có thể xóa chunk cũ, lịch sử vẫn giữ.
CREATE TABLE ai_message_sources (
    message_id UUID NOT NULL REFERENCES ai_messages(id) ON DELETE CASCADE,
    chunk_id VARCHAR(200) NOT NULL,
    rank SMALLINT NOT NULL,                 -- 1 = liên quan nhất, trùng số [n] trong prompt
    similarity REAL,                        -- cosine similarity với câu truy vấn
    cited BOOLEAN NOT NULL DEFAULT FALSE,   -- câu trả lời có trích [rank]
    PRIMARY KEY (message_id, chunk_id),
    CONSTRAINT ai_message_sources_rank_check CHECK (rank >= 1)
);
