package com.viegym.backend.catalog;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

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

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "disliked_foods", nullable = false, columnDefinition = "jsonb")
    private List<String> dislikedFoods = new ArrayList<>();

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private List<String> allergies = new ArrayList<>();

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "dietary_constraints", nullable = false, columnDefinition = "jsonb")
    private List<String> dietaryConstraints = new ArrayList<>();

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "meal_preferences", nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> mealPreferences = new LinkedHashMap<>();

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "training_preferences", nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> trainingPreferences = new LinkedHashMap<>();

    @Column(name = "preferred_training_time")
    private LocalTime preferredTrainingTime;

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

    /** PUT /preferences thay toàn bộ document. */
    public void replace(List<String> dislikedFoods, List<String> allergies, List<String> dietaryConstraints,
                        Map<String, Object> mealPreferences, Map<String, Object> trainingPreferences,
                        LocalTime preferredTrainingTime, Instant now) {
        this.dislikedFoods = new ArrayList<>(dislikedFoods);
        this.allergies = new ArrayList<>(allergies);
        this.dietaryConstraints = new ArrayList<>(dietaryConstraints);
        this.mealPreferences = new LinkedHashMap<>(mealPreferences);
        this.trainingPreferences = new LinkedHashMap<>(trainingPreferences);
        this.preferredTrainingTime = preferredTrainingTime;
        this.updatedAt = now;
    }

    public void markEquipmentOnboardingCompleted(Instant now) {
        this.equipmentOnboardingCompletedAt = now;
        this.updatedAt = now;
    }

    public List<String> getDislikedFoods() {
        return dislikedFoods;
    }

    public List<String> getAllergies() {
        return allergies;
    }

    public List<String> getDietaryConstraints() {
        return dietaryConstraints;
    }

    public Map<String, Object> getMealPreferences() {
        return mealPreferences;
    }

    public Map<String, Object> getTrainingPreferences() {
        return trainingPreferences;
    }

    public LocalTime getPreferredTrainingTime() {
        return preferredTrainingTime;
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
