package com.viegym.backend.ai.consent;

import com.viegym.backend.ai.consent.AiConsentSetting.Mode;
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

/** database.md §8.1 {@code ai_consent_histories}: ghi cùng transaction với setting, chỉ thêm. */
@Entity
@Table(name = "ai_consent_histories")
public class AiConsentHistory {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "previous_mode", length = 20, updatable = false)
    private Mode previousMode;

    @Enumerated(EnumType.STRING)
    @Column(name = "new_mode", nullable = false, length = 20, updatable = false)
    private Mode newMode;

    @Column(name = "consent_version", nullable = false, length = 30, updatable = false)
    private String consentVersion;

    @Column(nullable = false, length = 50, updatable = false)
    private String source;

    @Column(name = "changed_at", nullable = false, updatable = false)
    private Instant changedAt;

    @Column(name = "revoked_at", updatable = false)
    private Instant revokedAt;

    protected AiConsentHistory() {
    }

    public AiConsentHistory(UUID userId, Mode previousMode, Mode newMode, String consentVersion, String source,
                            Instant now) {
        this.userId = userId;
        this.previousMode = previousMode;
        this.newMode = newMode;
        this.consentVersion = consentVersion;
        this.source = source;
        this.changedAt = now;
        this.revokedAt = previousMode == Mode.ENABLED && newMode == Mode.DISABLED ? now : null;
    }
}
