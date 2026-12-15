package com.viegym.backend.admin.audit;

import com.viegym.backend.common.audit.AuditEvent;
import com.viegym.backend.common.audit.AuditLog.Result;
import com.viegym.backend.common.audit.AuditService;
import java.lang.reflect.RecordComponent;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Audit cho mutation admin, ghi vào {@code audit_logs} trong giao dịch của thao tác (MANDATORY): không có thay
 * đổi nào thiếu dấu vết. change_summary: {@code changedFields} (tên trường), {@code reason}, và với CREATE là
 * {@code after} = request đã redact.
 */
@Component
public class AdminAudit {
    public enum Action { CREATE, UPDATE, ACTIVATE, DEACTIVATE, LOCK, UNLOCK }

    public enum EntityType { FOOD, EXERCISE, USER }

    private final AuditService auditService;

    public AdminAudit(AuditService auditService) {
        this.auditService = auditService;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void record(UUID actorId, Action action, EntityType type, UUID entityId, String reason,
                       List<String> changedFields) {
        Map<String, Object> summary = new LinkedHashMap<>();
        if (reason != null) {
            summary.put("reason", reason);
        }
        if (changedFields != null && !changedFields.isEmpty()) {
            summary.put("changedFields", changedFields);
        }
        write(actorId, action, type, entityId, summary);
    }

    /** CREATE kèm giá trị đã gửi (request DTO), qua redact trung tâm. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordCreate(UUID actorId, EntityType type, UUID entityId, Object request) {
        write(actorId, Action.CREATE, type, entityId, Map.of("after", request));
    }

    private void write(UUID actorId, Action action, EntityType type, UUID entityId, Map<String, Object> summary) {
        // Route /api/v1/admin/** chỉ cho ROLE_ADMIN nên actor luôn là ADMIN.
        auditService.record(new AuditEvent(actorId, "ADMIN", action.name(), type.name(), entityId,
            Result.SUCCEEDED, summary));
    }

    /** Tên các thành phần record khác nhau; số so bằng compareTo (70.0 = 70.00). */
    public static List<String> diff(Record before, Record after) {
        List<String> changed = new ArrayList<>();
        for (RecordComponent component : before.getClass().getRecordComponents()) {
            try {
                Object a = component.getAccessor().invoke(before);
                Object b = component.getAccessor().invoke(after);
                if (!same(a, b)) {
                    changed.add(component.getName());
                }
            } catch (ReflectiveOperationException ex) {
                throw new IllegalStateException(ex);
            }
        }
        return changed;
    }

    private static boolean same(Object a, Object b) {
        if (a instanceof BigDecimal x && b instanceof BigDecimal y) {
            return x.compareTo(y) == 0;
        }
        return Objects.equals(a, b);
    }
}
