package com.viegym.backend.health.entity;

import com.viegym.backend.health.HealthCalculator;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * database.md §5.1 (PK UUID). Metric (bmi/bmr/tdee/trạng thái) do Backend tính và lưu cùng giao dịch với
 * input; client không ghi trực tiếp. {@code currentWeightKg} sau onboarding chỉ đổi qua WeightLog mới nhất.
 */
@Entity
@Table(name = "health_profiles")
public class HealthProfile {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "date_of_birth", nullable = false)
    private LocalDate dateOfBirth;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Gender gender;

    @Enumerated(EnumType.STRING)
    @Column(name = "calculation_sex", nullable = false, length = 20)
    private CalculationSex calculationSex;

    @Column(name = "height_cm", nullable = false, precision = 5, scale = 2)
    private BigDecimal heightCm;

    @Column(name = "current_weight_kg", nullable = false, precision = 6, scale = 2)
    private BigDecimal currentWeightKg;

    @Column(name = "target_weight_kg", precision = 6, scale = 2)
    private BigDecimal targetWeightKg;

    @Enumerated(EnumType.STRING)
    @Column(name = "activity_level", nullable = false, length = 20)
    private ActivityLevel activityLevel;

    @Enumerated(EnumType.STRING)
    @Column(name = "fitness_goal", nullable = false, length = 30)
    private FitnessGoal fitnessGoal;

    @Enumerated(EnumType.STRING)
    @Column(name = "training_experience", nullable = false, length = 30)
    private TrainingExperience trainingExperience;

    @Column(nullable = false, precision = 6, scale = 2)
    private BigDecimal bmi;

    @Column(name = "bmr_kcal", precision = 8, scale = 2)
    private BigDecimal bmrKcal;

    @Column(name = "tdee_kcal", precision = 8, scale = 2)
    private BigDecimal tdeeKcal;

    @Enumerated(EnumType.STRING)
    @Column(name = "calculation_status", nullable = false, length = 20)
    private HealthCalculationStatus calculationStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "incomplete_reason", length = 40)
    private HealthIncompleteReason incompleteReason;

    @Column(name = "calculation_version", nullable = false, length = 30)
    private String calculationVersion;

    @Column(name = "calculated_at", nullable = false)
    private Instant calculatedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected HealthProfile() {
    }

    public HealthProfile(UUID userId, BigDecimal currentWeightKg, Instant now) {
        this.userId = userId;
        this.currentWeightKg = currentWeightKg;
        this.createdAt = now;
    }

    /** Input chỉnh sửa được (POST/PUT); không gồm cân nặng hiện tại. Gọi {@link #applyMetrics} ngay sau. */
    public void replaceInputs(LocalDate dateOfBirth, Gender gender, CalculationSex calculationSex,
                              BigDecimal heightCm, BigDecimal targetWeightKg, ActivityLevel activityLevel,
                              FitnessGoal fitnessGoal, TrainingExperience trainingExperience, Instant now) {
        this.dateOfBirth = dateOfBirth;
        this.gender = gender;
        this.calculationSex = calculationSex;
        this.heightCm = heightCm;
        this.targetWeightKg = targetWeightKg;
        this.activityLevel = activityLevel;
        this.fitnessGoal = fitnessGoal;
        this.trainingExperience = trainingExperience;
        this.updatedAt = now;
    }

    /** Chỉ từ WeightLog mới nhất; gọi {@link #applyMetrics} ngay sau. */
    public void syncCurrentWeight(BigDecimal weightKg, Instant now) {
        this.currentWeightKg = weightKg;
        this.updatedAt = now;
    }

    public void applyMetrics(HealthCalculator.Result result, Instant now) {
        this.bmi = result.bmi();
        this.bmrKcal = result.bmrKcal();
        this.tdeeKcal = result.tdeeKcal();
        this.calculationStatus = result.status();
        this.incompleteReason = result.incompleteReason();
        this.calculationVersion = HealthCalculator.CALCULATION_VERSION;
        this.calculatedAt = now;
        this.updatedAt = now;
    }

    public HealthCalculator.Input calculationInput(int age) {
        return new HealthCalculator.Input(calculationSex, age, heightCm, currentWeightKg, activityLevel, fitnessGoal);
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public LocalDate getDateOfBirth() {
        return dateOfBirth;
    }

    public Gender getGender() {
        return gender;
    }

    public CalculationSex getCalculationSex() {
        return calculationSex;
    }

    public BigDecimal getHeightCm() {
        return heightCm;
    }

    public BigDecimal getCurrentWeightKg() {
        return currentWeightKg;
    }

    public BigDecimal getTargetWeightKg() {
        return targetWeightKg;
    }

    public ActivityLevel getActivityLevel() {
        return activityLevel;
    }

    public FitnessGoal getFitnessGoal() {
        return fitnessGoal;
    }

    public TrainingExperience getTrainingExperience() {
        return trainingExperience;
    }

    public BigDecimal getBmi() {
        return bmi;
    }

    public BigDecimal getBmrKcal() {
        return bmrKcal;
    }

    public BigDecimal getTdeeKcal() {
        return tdeeKcal;
    }

    public HealthCalculationStatus getCalculationStatus() {
        return calculationStatus;
    }

    public HealthIncompleteReason getIncompleteReason() {
        return incompleteReason;
    }

    public String getCalculationVersion() {
        return calculationVersion;
    }

    public Instant getCalculatedAt() {
        return calculatedAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
