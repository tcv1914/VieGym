package com.viegym.backend.ai.consent;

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

/** database.md §8.1 {@code ai_consent_settings}: một dòng/user (docs/54 D8). */
@Entity
@Table(name = "ai_consent_settings")
public class AiConsentSetting {
    public enum Mode { ENABLED, DISABLED }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Mode mode;

    @Column(name = "consent_version", nullable = false, length = 30)
    private String consentVersion;

    @Column(name = "accepted_at")
    private Instant acceptedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected AiConsentSetting() {
    }

    public AiConsentSetting(UUID userId, String consentVersion, Instant now) {
        this.userId = userId;
        this.mode = Mode.DISABLED;
        this.consentVersion = consentVersion;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void change(Mode mode, String consentVersion, Instant now) {
        this.mode = mode;
        this.consentVersion = consentVersion;
        this.acceptedAt = mode == Mode.ENABLED ? now : null;
        this.updatedAt = now;
    }

    public UUID getUserId() {
        return userId;
    }

    public Mode getMode() {
        return mode;
    }

    public String getConsentVersion() {
        return consentVersion;
    }

    public Instant getAcceptedAt() {
        return acceptedAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
