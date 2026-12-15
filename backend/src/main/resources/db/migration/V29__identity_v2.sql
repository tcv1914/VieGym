-- Đợt 3A (docs/51): tài khoản USER theo database.md §4.1–§4.4, giữ PK UUID (docs/49 D7).

-- ---------- users ----------
ALTER TABLE users
    ALTER COLUMN role TYPE VARCHAR(20),
    ALTER COLUMN status TYPE VARCHAR(20),
    -- Tài khoản social-only (đợt sau) không có mật khẩu; LOCAL vẫn bắt buộc qua CHECK bên dưới.
    ALTER COLUMN password_hash DROP NOT NULL,
    ADD COLUMN auth_provider VARCHAR(20) NOT NULL DEFAULT 'LOCAL',
    ADD COLUMN provider_subject VARCHAR(255),
    ADD COLUMN email_verified_at TIMESTAMPTZ,
    ADD COLUMN last_login_at TIMESTAMPTZ;

-- Tài khoản có từ trước đã dùng được (không qua OTP): coi như đã xác minh lúc tạo. LOCKED giữ nguyên.
UPDATE users SET email_verified_at = created_at WHERE email_verified_at IS NULL;

ALTER TABLE users DROP CONSTRAINT users_status_check;
ALTER TABLE users
    ALTER COLUMN status SET DEFAULT 'PENDING',
    ADD CONSTRAINT users_status_check CHECK (status IN ('PENDING', 'ACTIVE', 'LOCKED')),
    ADD CONSTRAINT users_auth_provider_check CHECK (auth_provider IN ('LOCAL', 'GOOGLE', 'FACEBOOK')),
    ADD CONSTRAINT users_local_password_check CHECK (auth_provider <> 'LOCAL' OR password_hash IS NOT NULL);

CREATE UNIQUE INDEX uq_users_provider_subject ON users (auth_provider, provider_subject)
    WHERE provider_subject IS NOT NULL;

-- ---------- auth_sessions (họ token = một phiên) ----------
ALTER TABLE auth_sessions ADD COLUMN audience VARCHAR(30);
UPDATE auth_sessions s
SET audience = CASE WHEN u.role = 'ADMIN' THEN 'ADMIN_WEB' ELSE 'MOBILE_USER' END
FROM users u WHERE u.id = s.user_id;
ALTER TABLE auth_sessions
    ALTER COLUMN audience SET NOT NULL,
    ADD CONSTRAINT auth_sessions_audience_check CHECK (audience IN ('MOBILE_USER', 'ADMIN_WEB'));

CREATE INDEX idx_auth_sessions_user_audience ON auth_sessions (user_id, audience, revoked_at, expires_at);

-- ---------- refresh_tokens ----------
ALTER TABLE refresh_tokens
    ADD COLUMN audience VARCHAR(30),
    ADD COLUMN status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    ADD COLUMN replaced_by_token_id UUID REFERENCES refresh_tokens (id),
    ADD COLUMN device_info VARCHAR(255),
    -- 3B (admin cookie): hash của CSRF secret; không bao giờ lưu plaintext.
    ADD COLUMN csrf_secret_hash VARCHAR(255),
    ADD COLUMN ip_address INET;

UPDATE refresh_tokens t SET audience = s.audience FROM auth_sessions s WHERE s.id = t.session_id;
-- Token đã xoay vòng (consumed) hoặc đã thu hồi đều không dùng được nữa → REVOKED.
UPDATE refresh_tokens
SET status = CASE
    WHEN revoked_at IS NOT NULL OR consumed_at IS NOT NULL THEN 'REVOKED'
    WHEN expires_at <= now() THEN 'EXPIRED'
    ELSE 'ACTIVE' END;

ALTER TABLE refresh_tokens
    ALTER COLUMN audience SET NOT NULL,
    ADD CONSTRAINT refresh_tokens_audience_check CHECK (audience IN ('MOBILE_USER', 'ADMIN_WEB')),
    ADD CONSTRAINT refresh_tokens_status_check CHECK (status IN ('ACTIVE', 'REVOKED', 'EXPIRED'));

-- ---------- otp_codes (thay password_reset_tokens) ----------
CREATE TABLE otp_codes (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    -- NULL = challenge "mồi" chống dò email (email không đủ điều kiện): không gửi mã, verify luôn sai.
    user_id UUID REFERENCES users (id),
    destination VARCHAR(254) NOT NULL,
    purpose VARCHAR(30) NOT NULL,
    -- BCrypt của mã 6 số; không lưu mã gốc.
    code_hash VARCHAR(255) NOT NULL,
    attempt_count SMALLINT NOT NULL DEFAULT 0,
    max_attempts SMALLINT NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    resend_available_at TIMESTAMPTZ NOT NULL,
    consumed_at TIMESTAMPTZ,
    -- REGISTER: mật khẩu (đã hash) gắn với đúng lần đăng ký này. Đăng ký lại một email PENDING không ghi đè
    -- mật khẩu của người khác; chỉ ai nhập đúng mã của challenge này mới kích hoạt với mật khẩu này.
    pending_password_hash VARCHAR(255),
    -- PASSWORD_RESET: resetProof một lần (SHA-256 hex), TTL ngắn, cấp sau khi verify đúng mã.
    reset_proof_hash CHAR(64),
    reset_proof_expires_at TIMESTAMPTZ,
    reset_proof_consumed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT otp_codes_purpose_check CHECK (purpose IN ('REGISTER', 'PASSWORD_RESET')),
    CONSTRAINT otp_codes_attempt_check CHECK (attempt_count >= 0),
    CONSTRAINT otp_codes_max_attempts_check CHECK (max_attempts > 0),
    CONSTRAINT otp_codes_reset_proof_key UNIQUE (reset_proof_hash)
);

CREATE INDEX idx_otp_codes_user ON otp_codes (user_id, purpose, created_at DESC);

-- Mã cũ: TTL 15 phút, hash SHA-256(userId:mã) không tương thích; người dùng chỉ cần yêu cầu mã mới.
DROP TABLE password_reset_tokens;

-- ---------- security_rate_limit_events ----------
CREATE TABLE security_rate_limit_events (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    scope VARCHAR(30) NOT NULL,
    -- SHA-256 hex của khóa đã chuẩn hóa (vd. email); không lưu email gốc.
    subject_key_hash VARCHAR(128) NOT NULL,
    ip_address INET,
    succeeded BOOLEAN NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT security_rate_limit_events_scope_check CHECK (scope IN ('LOGIN', 'OTP_SEND', 'OTP_VERIFY'))
);

CREATE INDEX idx_security_events_subject ON security_rate_limit_events (scope, subject_key_hash, created_at);
CREATE INDEX idx_security_events_ip ON security_rate_limit_events (scope, ip_address, created_at);
CREATE INDEX idx_security_events_created ON security_rate_limit_events (created_at);
