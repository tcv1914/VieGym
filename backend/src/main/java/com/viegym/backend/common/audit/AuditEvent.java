package com.viegym.backend.common.audit;

import com.viegym.backend.common.audit.AuditLog.Result;
import java.util.UUID;

/**
 * Một sự kiện cần ghi. {@code summary} là Map/record/DTO bất kỳ; được chuyển sang JSON và redact trước khi lưu.
 * Correlation id, IP, user agent lấy từ request hiện tại.
 */
public record AuditEvent(UUID actorId, String actorRole, String action, String targetType, UUID targetId,
                         Result result, Object summary) {
}
