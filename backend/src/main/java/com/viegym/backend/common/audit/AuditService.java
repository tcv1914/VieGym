package com.viegym.backend.common.audit;

import com.viegym.backend.common.web.CorrelationIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Clock;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import tools.jackson.databind.ObjectMapper;

/**
 * Ghi {@code audit_logs}. Hai chế độ:
 * <ul>
 *   <li>{@link #record}: cùng giao dịch với thao tác (MANDATORY) — mutation admin không có thay đổi nào thiếu
 *   dấu vết; audit lỗi thì thao tác rollback.</li>
 *   <li>{@link #recordSecurityEvent}: sự kiện bảo mật (đăng nhập admin, refresh reuse, đổi/đặt lại mật khẩu)
 *   ghi ở giao dịch riêng, sau khi giao dịch hiện tại (nếu có) kết thúc — tránh chờ khóa dòng users mà giao
 *   dịch ngoài đang giữ; lỗi ghi audit chỉ log, không làm hỏng thao tác chính.</li>
 * </ul>
 */
@Service
public class AuditService {
    private static final Logger log = LoggerFactory.getLogger(AuditService.class);
    private static final int USER_AGENT_MAX = 255;

    private final AuditLogRepository repository;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate requiresNew;
    private final Clock clock;

    public AuditService(AuditLogRepository repository, ObjectMapper objectMapper,
                        PlatformTransactionManager transactionManager, Clock clock) {
        this.repository = repository;
        this.objectMapper = objectMapper;
        this.requiresNew = new TransactionTemplate(transactionManager);
        this.requiresNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void record(AuditEvent event) {
        repository.save(build(event, RequestInfo.current()));
    }

    /** Không bao giờ ném lỗi. Trong giao dịch: ghi sau khi giao dịch kết thúc (commit hay rollback). */
    public void recordSecurityEvent(AuditEvent event) {
        RequestInfo info = RequestInfo.current();
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    writeSafely(event, info);
                }
            });
        } else {
            writeSafely(event, info);
        }
    }

    private void writeSafely(AuditEvent event, RequestInfo info) {
        try {
            requiresNew.executeWithoutResult(s -> repository.save(build(event, info)));
        } catch (RuntimeException ex) {
            log.warn("Không ghi được audit {} ({}): {}", event.action(), info.correlationId(), ex.toString());
        }
    }

    private AuditLog build(AuditEvent event, RequestInfo info) {
        return new AuditLog(event.actorId(), event.actorRole(), event.action(), event.targetType(), event.targetId(),
            event.result(), summaryJson(event.summary()), info.correlationId(), info.ip(), info.userAgent(),
            clock.instant());
    }

    String summaryJson(Object summary) {
        if (summary == null) {
            return null;
        }
        Object tree = AuditRedactor.redact(objectMapper.convertValue(summary, Object.class));
        if (tree instanceof Map<?, ?> map && map.isEmpty()) {
            return null;
        }
        return objectMapper.writeValueAsString(tree);
    }

    /** Thông tin request lúc phát sinh sự kiện (chụp ngay, vì ghi có thể chạy sau). */
    record RequestInfo(String correlationId, InetAddress ip, String userAgent) {
        static RequestInfo current() {
            HttpServletRequest request = RequestContextHolder.getRequestAttributes() instanceof
                ServletRequestAttributes attrs ? attrs.getRequest() : null;
            String correlationId = request == null ? null : CorrelationIdFilter.current(request);
            if (correlationId == null) {
                correlationId = MDC.get(CorrelationIdFilter.MDC_KEY);
            }
            if (correlationId == null) {
                correlationId = "system-" + UUID.randomUUID();
            }
            if (request == null) {
                return new RequestInfo(correlationId, null, null);
            }
            String ua = request.getHeader("User-Agent");
            if (ua != null && ua.length() > USER_AGENT_MAX) {
                ua = ua.substring(0, USER_AGENT_MAX);
            }
            return new RequestInfo(correlationId, parseIp(request.getRemoteAddr()), ua);
        }

        // Chỉ IP dạng số (remoteAddr), không tra DNS.
        private static InetAddress parseIp(String ip) {
            if (ip == null || !ip.matches("[0-9a-fA-F:.]+")) {
                return null;
            }
            try {
                return InetAddress.getByName(ip);
            } catch (UnknownHostException ex) {
                return null;
            }
        }
    }
}
