package com.viegym.backend.common.audit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.net.InetAddress;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** database.md §9.3 (PK/target_id UUID). Chỉ thêm; change_summary đã qua {@link AuditRedactor}. */
@Entity
@Table(name = "audit_logs")
public class AuditLog {
    public enum Result { SUCCEEDED, DENIED, FAILED }

    @Id
    private UUID id;

    @Column(name = "actor_id", updatable = false)
    private UUID actorId;

    @Column(name = "actor_role", updatable = false, length = 20)
    private String actorRole;

    @Column(nullable = false, updatable = false, length = 80)
    private String action;

    @Column(name = "target_type", nullable = false, updatable = false, length = 80)
    private String targetType;

    @Column(name = "target_id", updatable = false)
    private UUID targetId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 20)
    private Result result;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "change_summary", columnDefinition = "jsonb", updatable = false)
    private String changeSummary;

    @Column(name = "correlation_id", nullable = false, updatable = false, length = 100)
    private String correlationId;

    @JdbcTypeCode(SqlTypes.INET)
    @Column(name = "ip_address", updatable = false)
    private InetAddress ipAddress;

    @Column(name = "user_agent", updatable = false, length = 255)
    private String userAgent;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected AuditLog() {
    }

    AuditLog(UUID actorId, String actorRole, String action, String targetType, UUID targetId, Result result,
             String changeSummary, String correlationId, InetAddress ipAddress, String userAgent, Instant createdAt) {
        this.id = UUID.randomUUID();
        this.actorId = actorId;
        this.actorRole = actorRole;
        this.action = action;
        this.targetType = targetType;
        this.targetId = targetId;
        this.result = result;
        this.changeSummary = changeSummary;
        this.correlationId = correlationId;
        this.ipAddress = ipAddress;
        this.userAgent = userAgent;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getActorId() {
        return actorId;
    }

    public String getActorRole() {
        return actorRole;
    }

    public String getAction() {
        return action;
    }

    public String getTargetType() {
        return targetType;
    }

    public UUID getTargetId() {
        return targetId;
    }

    public Result getResult() {
        return result;
    }

    public String getChangeSummary() {
        return changeSummary;
    }

    public String getCorrelationId() {
        return correlationId;
    }

    public InetAddress getIpAddress() {
        return ipAddress;
    }

    public String getUserAgent() {
        return userAgent;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
