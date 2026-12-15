package com.viegym.backend.health.entity;

import com.viegym.backend.health.HealthCalculator;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * database.md §5.2: một target hiện hành mỗi user (UNIQUE user_id). Chỉ ghi khi POST/PUT health profile có
 * {@code calculationStatus=COMPLETE}; ghi cân nặng không đổi target.
 */
@Entity
@Table(name = "nutrition_targets")
public class NutritionTarget {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "health_profile_id", nullable = false)
    private UUID healthProfileId;

    @Column(name = "calories_kcal", nullable = false, precision = 8, scale = 2)
    private BigDecimal caloriesKcal;

    @Column(name = "protein_g", nullable = false, precision = 7, scale = 2)
    private BigDecimal proteinG;

    @Column(name = "carbs_g", nullable = false, precision = 7, scale = 2)
    private BigDecimal carbsG;

    @Column(name = "fat_g", nullable = false, precision = 7, scale = 2)
    private BigDecimal fatG;

    @Column(name = "calculation_version", nullable = false, length = 30)
    private String calculationVersion;

    @Column(name = "effective_from", nullable = false)
    private Instant effectiveFrom;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected NutritionTarget() {
    }

    public NutritionTarget(UUID userId, Instant now) {
        this.userId = userId;
        this.createdAt = now;
    }

    public void apply(UUID healthProfileId, HealthCalculator.Target target, Instant now) {
        this.healthProfileId = healthProfileId;
        this.caloriesKcal = target.caloriesKcal();
        this.proteinG = target.proteinG();
        this.carbsG = target.carbsG();
        this.fatG = target.fatG();
        this.calculationVersion = HealthCalculator.CALCULATION_VERSION;
        this.effectiveFrom = now;
        this.updatedAt = now;
    }

    public UUID getUserId() {
        return userId;
    }

    public BigDecimal getCaloriesKcal() {
        return caloriesKcal;
    }

    public BigDecimal getProteinG() {
        return proteinG;
    }

    public BigDecimal getCarbsG() {
        return carbsG;
    }

    public BigDecimal getFatG() {
        return fatG;
    }

    public String getCalculationVersion() {
        return calculationVersion;
    }

    public Instant getEffectiveFrom() {
        return effectiveFrom;
    }
}
