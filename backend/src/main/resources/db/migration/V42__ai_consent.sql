-- Đợt 6 (docs/54 D8–D9): AI consent. Mặc định DISABLED; tài khoản cũ KHÔNG có dòng setting
-- (đọc lười = DISABLED), tức không tự bật cho ai. Setting + history ghi cùng transaction.

CREATE TABLE ai_consent_settings (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL UNIQUE REFERENCES users(id) ON DELETE CASCADE,
    mode VARCHAR(20) NOT NULL DEFAULT 'DISABLED',
    consent_version VARCHAR(30) NOT NULL,
    accepted_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ai_consent_settings_mode_check CHECK (mode IN ('ENABLED', 'DISABLED')),
    CONSTRAINT ai_consent_settings_accepted_check CHECK (mode <> 'ENABLED' OR accepted_at IS NOT NULL)
);

CREATE TABLE ai_consent_histories (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    previous_mode VARCHAR(20),
    new_mode VARCHAR(20) NOT NULL,
    consent_version VARCHAR(30) NOT NULL,
    source VARCHAR(50) NOT NULL,
    changed_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ,
    CONSTRAINT ai_consent_histories_mode_check CHECK (new_mode IN ('ENABLED', 'DISABLED'))
);
CREATE INDEX ai_consent_histories_user_idx ON ai_consent_histories (user_id, changed_at);

-- D9: chế độ người dùng yêu cầu khi tạo hội thoại; chế độ thực tế của từng lượt hỏi (theo consent lúc gửi).
-- requested_mode = điều người dùng yêu cầu (hội thoại cũ: PERSONALIZED như hành vi cũ); consent vẫn là cổng
-- quyết định từng lượt hỏi, nên không có dòng nào được cá nhân hóa khi consent chưa bật.
ALTER TABLE ai_conversations
    ADD COLUMN requested_mode VARCHAR(30) NOT NULL DEFAULT 'PERSONALIZED',
    ADD CONSTRAINT ai_conversations_requested_mode_check
        CHECK (requested_mode IN ('PERSONALIZED', 'GENERAL_KNOWLEDGE'));
ALTER TABLE ai_chat_requests
    ADD COLUMN mode VARCHAR(30) NOT NULL DEFAULT 'GENERAL_KNOWLEDGE',
    ADD CONSTRAINT ai_chat_requests_mode_check CHECK (mode IN ('PERSONALIZED', 'GENERAL_KNOWLEDGE'));
