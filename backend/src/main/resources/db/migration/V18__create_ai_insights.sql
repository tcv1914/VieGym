-- docs/45 §7: đánh giá AI (cache 1 lần/ngày/domain) và bản nháp gợi ý giáo án / thực đơn.
-- Admin không có API đọc bảng này (BR-AD02).
-- Thêm so với §7: error_code (mã lỗi khi FAILED) và ai_call_count (số lần gọi AI đã nhận phản hồi,
-- kể cả lần gọi lại do AI trả sai) để đếm hạn mức AI hằng ngày chung với chat (§6).
CREATE TABLE ai_insights (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    domain VARCHAR(10) NOT NULL,
    insight_date DATE NOT NULL,
    kind VARCHAR(20) NOT NULL,
    request_json JSONB,
    result_json JSONB,
    status VARCHAR(10) NOT NULL,
    error_code VARCHAR(50),
    ai_call_count SMALLINT NOT NULL DEFAULT 0,
    applied_at TIMESTAMPTZ,
    client_request_id UUID,
    model VARCHAR(100),
    prompt_tokens INTEGER,
    completion_tokens INTEGER,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_ai_insights_domain CHECK (domain IN ('TRAINING', 'NUTRITION')),
    CONSTRAINT ck_ai_insights_kind CHECK (kind IN ('EVALUATION', 'PROGRAM_SUGGESTION', 'MEAL_SUGGESTION')),
    CONSTRAINT ck_ai_insights_status CHECK (status IN ('SUCCEEDED', 'FAILED')),
    CONSTRAINT ck_ai_insights_calls CHECK (ai_call_count BETWEEN 0 AND 10)
);

CREATE INDEX ix_ai_insights_user_day ON ai_insights (user_id, domain, insight_date, kind);
CREATE INDEX ix_ai_insights_user_created ON ai_insights (user_id, created_at);
CREATE UNIQUE INDEX ux_ai_insights_client_request ON ai_insights (user_id, client_request_id)
    WHERE client_request_id IS NOT NULL;
