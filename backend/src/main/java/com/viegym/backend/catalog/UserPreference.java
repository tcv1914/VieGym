package com.viegym.backend.catalog;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * Tùy chọn người dùng (V26, database.md §4.6). Chỉ ánh xạ các cột đang dùng; cột JSONB
 * (disliked_foods, allergies...) có default trong DB. {@code equipmentOnboardingCompletedAt} null = chưa chọn
 * dụng cụ; khác null = đã chọn (có thể rỗng).
 */
@Entity
@Table(name = "user_preferences")
public class UserPreference {
    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "equipment_onboarding_completed_at")
    private Instant equipmentOnboardingCompletedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected UserPreference() {
    }

    public UserPreference(UUID userId, Instant now) {
        this.id = UUID.randomUUID();
        this.userId = userId;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void markEquipmentOnboardingCompleted(Instant now) {
        this.equipmentOnboardingCompletedAt = now;
        this.updatedAt = now;
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public Instant getEquipmentOnboardingCompletedAt() {
        return equipmentOnboardingCompletedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
