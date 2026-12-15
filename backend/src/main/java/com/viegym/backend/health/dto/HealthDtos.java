package com.viegym.backend.health.dto;

import com.viegym.backend.health.HealthCalculator;
import com.viegym.backend.health.entity.ActivityLevel;
import com.viegym.backend.health.entity.CalculationSex;
import com.viegym.backend.health.entity.FitnessGoal;
import com.viegym.backend.health.entity.Gender;
import com.viegym.backend.health.entity.HealthCalculationStatus;
import com.viegym.backend.health.entity.HealthIncompleteReason;
import com.viegym.backend.health.entity.HealthProfile;
import com.viegym.backend.health.entity.NutritionTarget;
import com.viegym.backend.health.entity.TrainingExperience;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Null;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * API_specs.md §3 (health). Không có userId/BMI/kcal trong request: client không gửi kết quả tính; field lạ
 * bị bỏ qua. Ngày sinh "không ở tương lai" và tuổi tối đa kiểm ở service (phụ thuộc hôm nay theo timezone).
 */
public final class HealthDtos {
    private HealthDtos() {
    }

    /** POST /health/profile: tạo lần đầu, kèm cân nặng hiện tại (thành WeightLog đầu tiên). */
    public record CreateHealthProfileRequest(
        @NotNull(message = "Vui lòng nhập ngày sinh")
        LocalDate dateOfBirth,

        @NotNull(message = "Vui lòng chọn giới tính")
        Gender gender,

        @NotNull(message = "Vui lòng chọn giới tính dùng để tính (có thể chọn UNSPECIFIED)")
        CalculationSex calculationSex,

        @NotNull(message = "Vui lòng nhập chiều cao")
        @DecimalMin(value = "100.0", message = "Chiều cao từ 100 đến 250 cm")
        @DecimalMax(value = "250.0", message = "Chiều cao từ 100 đến 250 cm")
        @Digits(integer = 3, fraction = 2, message = "Chiều cao tối đa 2 chữ số thập phân")
        BigDecimal heightCm,

        @NotNull(message = "Vui lòng nhập cân nặng")
        @DecimalMin(value = "30.0", message = "Cân nặng từ 30 đến 300 kg")
        @DecimalMax(value = "300.0", message = "Cân nặng từ 30 đến 300 kg")
        @Digits(integer = 3, fraction = 2, message = "Cân nặng tối đa 2 chữ số thập phân")
        BigDecimal currentWeightKg,

        @DecimalMin(value = "30.0", message = "Cân nặng mục tiêu từ 30 đến 300 kg")
        @DecimalMax(value = "300.0", message = "Cân nặng mục tiêu từ 30 đến 300 kg")
        @Digits(integer = 3, fraction = 2, message = "Cân nặng mục tiêu tối đa 2 chữ số thập phân")
        BigDecimal targetWeightKg,

        @NotNull(message = "Vui lòng chọn mức vận động")
        ActivityLevel activityLevel,

        @NotNull(message = "Vui lòng chọn mục tiêu")
        FitnessGoal fitnessGoal,

        @NotNull(message = "Vui lòng chọn kinh nghiệm tập luyện")
        TrainingExperience trainingExperience
    ) {
    }

    /**
     * PUT /health/profile: thay toàn bộ field chỉnh sửa được. {@code currentWeightKg} bị TỪ CHỐI (400
     * VALIDATION_ERROR) thay vì bỏ qua âm thầm: sau onboarding cân nặng chỉ đổi qua PUT /weight-logs/{date}.
     * {@code targetWeightKg} null = xóa cân nặng mục tiêu.
     */
    public record UpdateHealthProfileRequest(
        @NotNull(message = "Vui lòng nhập ngày sinh")
        LocalDate dateOfBirth,

        @NotNull(message = "Vui lòng chọn giới tính")
        Gender gender,

        @NotNull(message = "Vui lòng chọn giới tính dùng để tính (có thể chọn UNSPECIFIED)")
        CalculationSex calculationSex,

        @NotNull(message = "Vui lòng nhập chiều cao")
        @DecimalMin(value = "100.0", message = "Chiều cao từ 100 đến 250 cm")
        @DecimalMax(value = "250.0", message = "Chiều cao từ 100 đến 250 cm")
        @Digits(integer = 3, fraction = 2, message = "Chiều cao tối đa 2 chữ số thập phân")
        BigDecimal heightCm,

        @Null(message = "Cân nặng hiện tại chỉ cập nhật qua nhật ký cân nặng (PUT /weight-logs/{loggedDate})")
        BigDecimal currentWeightKg,

        @DecimalMin(value = "30.0", message = "Cân nặng mục tiêu từ 30 đến 300 kg")
        @DecimalMax(value = "300.0", message = "Cân nặng mục tiêu từ 30 đến 300 kg")
        @Digits(integer = 3, fraction = 2, message = "Cân nặng mục tiêu tối đa 2 chữ số thập phân")
        BigDecimal targetWeightKg,

        @NotNull(message = "Vui lòng chọn mức vận động")
        ActivityLevel activityLevel,

        @NotNull(message = "Vui lòng chọn mục tiêu")
        FitnessGoal fitnessGoal,

        @NotNull(message = "Vui lòng chọn kinh nghiệm tập luyện")
        TrainingExperience trainingExperience
    ) {
    }

    public record ProfileView(LocalDate dateOfBirth, Gender gender, CalculationSex calculationSex,
                              BigDecimal heightCm, BigDecimal currentWeightKg, BigDecimal targetWeightKg,
                              ActivityLevel activityLevel, FitnessGoal fitnessGoal,
                              TrainingExperience trainingExperience, String calculationVersion,
                              Instant calculatedAt) {
        public static ProfileView of(HealthProfile p) {
            return new ProfileView(p.getDateOfBirth(), p.getGender(), p.getCalculationSex(), p.getHeightCm(),
                p.getCurrentWeightKg(), p.getTargetWeightKg(), p.getActivityLevel(), p.getFitnessGoal(),
                p.getTrainingExperience(), p.getCalculationVersion(), p.getCalculatedAt());
        }
    }

    public record Metrics(BigDecimal bmi, BigDecimal bmrKcal, BigDecimal tdeeKcal) {
        public static Metrics of(HealthProfile p) {
            return new Metrics(p.getBmi(), p.getBmrKcal(), p.getTdeeKcal());
        }
    }

    public record NutritionTargetView(BigDecimal caloriesKcal, BigDecimal proteinG, BigDecimal carbsG,
                                      BigDecimal fatG) {
        public static NutritionTargetView of(NutritionTarget t) {
            return t == null ? null : new NutritionTargetView(t.getCaloriesKcal(), t.getProteinG(), t.getCarbsG(),
                t.getFatG());
        }

        public static NutritionTargetView of(HealthCalculator.Target t) {
            return t == null ? null : new NutritionTargetView(t.caloriesKcal(), t.proteinG(), t.carbsG(), t.fatG());
        }
    }

    /** Response chung của GET/POST/PUT /health/profile. {@code incompleteReason} null khi COMPLETE. */
    public record HealthProfileResult(ProfileView profile, HealthCalculationStatus calculationStatus,
                                      HealthIncompleteReason incompleteReason, Metrics metrics,
                                      NutritionTargetView nutritionTarget) {
        public static HealthProfileResult of(HealthProfile p, NutritionTarget t) {
            return new HealthProfileResult(ProfileView.of(p), p.getCalculationStatus(), p.getIncompleteReason(),
                Metrics.of(p), NutritionTargetView.of(t));
        }
    }

    /** GET /health/metrics. */
    public record MetricsView(HealthCalculationStatus calculationStatus, HealthIncompleteReason incompleteReason,
                              BigDecimal bmi, BigDecimal bmrKcal, BigDecimal tdeeKcal,
                              NutritionTargetView nutritionTarget, String calculationVersion, Instant calculatedAt) {
        public static MetricsView of(HealthProfile p, NutritionTarget t) {
            return new MetricsView(p.getCalculationStatus(), p.getIncompleteReason(), p.getBmi(), p.getBmrKcal(),
                p.getTdeeKcal(), NutritionTargetView.of(t), p.getCalculationVersion(), p.getCalculatedAt());
        }
    }
}
