package com.viegym.backend.admin;

import com.viegym.backend.auth.entity.User;
import com.viegym.backend.auth.repository.UserRepository;
import com.viegym.backend.common.audit.AuditLog;
import com.viegym.backend.common.audit.AuditLog.Result;
import com.viegym.backend.common.audit.AuditLogRepository;
import com.viegym.backend.common.exception.ApiException;
import com.viegym.backend.common.web.PageResponse;
import jakarta.persistence.criteria.Predicate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * API_specs §8 {@code GET /admin/audit-logs}: lọc + phân trang, mới nhất trước. change_summary đã redact lúc
 * ghi; không có cột nào chứa token/mật khẩu.
 */
@RestController
@RequestMapping("/api/v1/admin/audit-logs")
public class AdminAuditLogController {
    private static final Sort ORDER = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

    public record AuditLogItem(UUID id, UUID actorId, String actorEmail, String actorRole, String action,
                               String targetType, UUID targetId, Result result, JsonNode changeSummary,
                               String correlationId, String ipAddress, String userAgent, Instant createdAt) {
    }

    private final AuditLogRepository repository;
    private final UserRepository userRepository;
    private final ObjectMapper objectMapper;

    public AdminAuditLogController(AuditLogRepository repository, UserRepository userRepository,
                                   ObjectMapper objectMapper) {
        this.repository = repository;
        this.userRepository = userRepository;
        this.objectMapper = objectMapper;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public PageResponse<AuditLogItem> search(@RequestParam(required = false) UUID actorId,
                                             @RequestParam(required = false) String action,
                                             @RequestParam(required = false) String targetType,
                                             @RequestParam(required = false) UUID targetId,
                                             @RequestParam(required = false) Result result,
                                             @RequestParam(required = false) Instant from,
                                             @RequestParam(required = false) Instant to,
                                             @RequestParam(required = false) String correlationId,
                                             @RequestParam(defaultValue = "0") int page,
                                             @RequestParam(defaultValue = "20") int size) {
        AdminSupport.checkPage(page, size);
        if (from != null && to != null && from.isAfter(to)) {
            throw ApiException.validation("from", "from phải trước hoặc bằng to");
        }
        Specification<AuditLog> spec = (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            if (actorId != null) {
                p.add(cb.equal(root.get("actorId"), actorId));
            }
            if (action != null && !action.isBlank()) {
                p.add(cb.equal(root.get("action"), action.strip()));
            }
            if (targetType != null && !targetType.isBlank()) {
                p.add(cb.equal(root.get("targetType"), targetType.strip()));
            }
            if (targetId != null) {
                p.add(cb.equal(root.get("targetId"), targetId));
            }
            if (result != null) {
                p.add(cb.equal(root.get("result"), result));
            }
            if (from != null) {
                p.add(cb.greaterThanOrEqualTo(root.get("createdAt"), from));
            }
            if (to != null) {
                p.add(cb.lessThanOrEqualTo(root.get("createdAt"), to));
            }
            if (correlationId != null && !correlationId.isBlank()) {
                p.add(cb.equal(root.get("correlationId"), correlationId.strip()));
            }
            return cb.and(p.toArray(Predicate[]::new));
        };
        Page<AuditLog> logs = repository.findAll(spec, PageRequest.of(page, size, ORDER));
        // Một truy vấn cho email của các actor trong trang.
        List<UUID> actorIds = logs.getContent().stream().map(AuditLog::getActorId).filter(Objects::nonNull)
            .distinct().toList();
        Map<UUID, String> emails = actorIds.isEmpty() ? Map.of() : userRepository.findAllById(actorIds).stream()
            .collect(Collectors.toMap(User::getId, User::getEmail));
        return PageResponse.of(logs, toItem(emails));
    }

    private Function<AuditLog, AuditLogItem> toItem(Map<UUID, String> emails) {
        return log -> new AuditLogItem(log.getId(), log.getActorId(),
            log.getActorId() == null ? null : emails.get(log.getActorId()), log.getActorRole(),
            log.getAction(), log.getTargetType(), log.getTargetId(), log.getResult(),
            log.getChangeSummary() == null ? null : objectMapper.readTree(log.getChangeSummary()),
            log.getCorrelationId(), log.getIpAddress() == null ? null : log.getIpAddress().getHostAddress(),
            log.getUserAgent(), log.getCreatedAt());
    }
}
