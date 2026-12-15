package com.viegym.backend.auth.otp;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Một challenge OTP (database.md §4.3). {@code id} chính là {@code challengeId} trả cho client (docs/51 D3).
 * {@code userId == null} là challenge "mồi" chống dò email: không gửi mã, verify luôn sai.
 */
@Entity
@Table(name = "otp_codes")
public class OtpCode {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", updatable = false)
    private UUID userId;

    @Column(nullable = false, updatable = false, length = 254)
    private String destination;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 30)
    private OtpPurpose purpose;

    @Column(name = "code_hash", nullable = false)
    private String codeHash;

    @Column(name = "attempt_count", nullable = false)
    private short attemptCount;

    @Column(name = "max_attempts", nullable = false, updatable = false)
    private short maxAttempts;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "resend_available_at", nullable = false)
    private Instant resendAvailableAt;

    @Column(name = "consumed_at")
    private Instant consumedAt;

    @Column(name = "pending_password_hash", updatable = false)
    private String pendingPasswordHash;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "reset_proof_hash", length = 64)
    private String resetProofHash;

    @Column(name = "reset_proof_expires_at")
    private Instant resetProofExpiresAt;

    @Column(name = "reset_proof_consumed_at")
    private Instant resetProofConsumedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected OtpCode() {
    }

    OtpCode(UUID userId, String destination, OtpPurpose purpose, String codeHash, int maxAttempts,
            String pendingPasswordHash, Instant now, Instant expiresAt, Instant resendAvailableAt) {
        this.userId = userId;
        this.destination = destination;
        this.purpose = purpose;
        this.codeHash = codeHash;
        this.maxAttempts = (short) maxAttempts;
        this.pendingPasswordHash = pendingPasswordHash;
        this.createdAt = now;
        this.expiresAt = expiresAt;
        this.resendAvailableAt = resendAvailableAt;
    }

    /** Gửi lại: mã mới, đếm lại số lần thử, gia hạn. */
    void reissue(String newCodeHash, Instant expiresAt, Instant resendAvailableAt) {
        this.codeHash = newCodeHash;
        this.attemptCount = 0;
        this.expiresAt = expiresAt;
        this.resendAvailableAt = resendAvailableAt;
    }

    void recordFailedAttempt() {
        attemptCount++;
    }

    boolean attemptsExhausted() {
        return attemptCount >= maxAttempts;
    }

    void consume(Instant now) {
        consumedAt = now;
    }

    void attachResetProof(String proofHash, Instant expiresAt) {
        this.resetProofHash = proofHash;
        this.resetProofExpiresAt = expiresAt;
    }

    void consumeResetProof(Instant now) {
        this.resetProofConsumedAt = now;
    }

    boolean resetProofUsable(Instant now) {
        return resetProofHash != null && resetProofConsumedAt == null && now.isBefore(resetProofExpiresAt);
    }

    boolean isDecoy() {
        return userId == null;
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getDestination() {
        return destination;
    }

    public OtpPurpose getPurpose() {
        return purpose;
    }

    String getCodeHash() {
        return codeHash;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public Instant getResendAvailableAt() {
        return resendAvailableAt;
    }

    public Instant getConsumedAt() {
        return consumedAt;
    }

    public String getPendingPasswordHash() {
        return pendingPasswordHash;
    }
}
