package com.viegym.backend.auth.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.net.InetAddress;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "refresh_tokens")
public class RefreshToken {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "session_id", nullable = false, updatable = false)
    private AuthSession session;

    // Cột CHAR(64); khai báo CHAR để ddl-auto: validate không đòi VARCHAR.
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "token_hash", nullable = false, updatable = false, length = 64)
    private String tokenHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 30)
    private SessionAudience audience;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private RefreshTokenStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;

    /** Thời điểm đổi lấy token mới (xoay vòng). Giữ để nhận diện việc dùng lại token cũ. */
    @Column(name = "consumed_at")
    private Instant consumedAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "replaced_by_token_id")
    private UUID replacedByTokenId;

    /** Đã dùng lượt cấp lại duy nhất trong khoảng ân hạn sau khi xoay vòng (V48). */
    @Column(name = "grace_reissued_at")
    private Instant graceReissuedAt;

    @Column(name = "device_info")
    private String deviceInfo;

    /** Gói 3B (admin cookie): hash của CSRF secret, không lưu plaintext. */
    @Column(name = "csrf_secret_hash")
    private String csrfSecretHash;

    @JdbcTypeCode(SqlTypes.INET)
    @Column(name = "ip_address", updatable = false)
    private InetAddress ipAddress;

    protected RefreshToken() {
    }

    public RefreshToken(AuthSession session, String tokenHash, Instant now, Instant expiresAt,
                        String deviceInfo, InetAddress ipAddress) {
        this.session = session;
        this.tokenHash = tokenHash;
        this.audience = session.getAudience();
        this.status = RefreshTokenStatus.ACTIVE;
        this.createdAt = now;
        this.expiresAt = expiresAt;
        this.deviceInfo = deviceInfo;
        this.ipAddress = ipAddress;
    }

    public Instant getConsumedAt() {
        return consumedAt;
    }

    public Instant getRevokedAt() {
        return revokedAt;
    }

    public boolean isConsumed() {
        return consumedAt != null;
    }

    public boolean isUsable(Instant now) {
        return status == RefreshTokenStatus.ACTIVE && consumedAt == null && revokedAt == null
            && now.isBefore(expiresAt);
    }

    public boolean isGraceReissued() {
        return graceReissuedAt != null;
    }

    /** Ghi nhận lượt cấp lại trong ân hạn; mỗi token chỉ có một lượt. */
    public void markGraceReissued(Instant now) {
        graceReissuedAt = now;
    }

    /** Xoay vòng: token này hết dùng được, trỏ tới token thay thế. */
    public void rotate(Instant now, UUID replacement) {
        consumedAt = now;
        replacedByTokenId = replacement;
        status = RefreshTokenStatus.REVOKED;
    }


    public void setCsrfSecretHash(String csrfSecretHash) {
        this.csrfSecretHash = csrfSecretHash;
    }

    public UUID getId() {
        return id;
    }

    public AuthSession getSession() {
        return session;
    }

    public SessionAudience getAudience() {
        return audience;
    }

    public RefreshTokenStatus getStatus() {
        return status;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public String getCsrfSecretHash() {
        return csrfSecretHash;
    }
}
