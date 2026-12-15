-- Đợt 3B (docs/51): audit_logs theo database.md §9.3, thay admin_audit_logs (V14).
-- Lệch có chủ ý: PK và target_id là UUID (docs/49 D7). Chỉ thêm, ứng dụng không sửa/xóa.
-- change_summary đã redact (AuditRedactor): không có mật khẩu, token, OTP, CSRF, API key.
CREATE TABLE audit_logs (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    actor_id       UUID REFERENCES users (id),
    actor_role     VARCHAR(20),
    action         VARCHAR(80)  NOT NULL,
    target_type    VARCHAR(80)  NOT NULL,
    target_id      UUID,
    result         VARCHAR(20)  NOT NULL,
    change_summary JSONB,
    correlation_id VARCHAR(100) NOT NULL,
    ip_address     INET,
    user_agent     VARCHAR(255),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT audit_logs_result_check CHECK (result IN ('SUCCEEDED', 'DENIED', 'FAILED'))
);

CREATE INDEX audit_logs_created_idx ON audit_logs (created_at DESC, id);
CREATE INDEX audit_logs_actor_idx ON audit_logs (actor_id, created_at DESC);
CREATE INDEX audit_logs_target_idx ON audit_logs (target_type, target_id, created_at DESC);
CREATE INDEX audit_logs_correlation_idx ON audit_logs (correlation_id);

-- Chuyển dữ liệu cũ: entity_* → target_*, reason/changed_fields → change_summary.
INSERT INTO audit_logs (id, actor_id, actor_role, action, target_type, target_id, result, change_summary,
                        correlation_id, created_at)
SELECT id, actor_id, 'ADMIN', action, entity_type, entity_id, 'SUCCEEDED',
       NULLIF(jsonb_strip_nulls(jsonb_build_object(
           'reason', reason,
           'changedFields', CASE WHEN changed_fields IS NULL THEN NULL
                                 ELSE to_jsonb(string_to_array(changed_fields, ',')) END)), '{}'::jsonb),
       'legacy', created_at
FROM admin_audit_logs;

DROP TABLE admin_audit_logs;
