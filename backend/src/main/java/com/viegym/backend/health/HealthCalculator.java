package com.viegym.backend.health;

import com.viegym.backend.health.entity.ActivityLevel;
import com.viegym.backend.health.entity.CalculationSex;
import com.viegym.backend.health.entity.FitnessGoal;
import com.viegym.backend.health.entity.HealthCalculationStatus;
import com.viegym.backend.health.entity.HealthIncompleteReason;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Period;

/**
 * specs.md §6.1–§6.5 (docs/52 D1): BMI, Mifflin–St Jeor, hệ số vận động, offset mục tiêu, macro. Tính bằng
 * decimal, chỉ làm tròn {@code HALF_UP} 2 chữ số ở bước cuối (giá trị trung gian không làm tròn). Không kẹp
 * âm thầm: thiếu điều kiện hoặc vượt ngưỡng an toàn → {@code INCOMPLETE} kèm lý do.
 * Không gọi database/HTTP; tuổi do nơi gọi tính tại ngày nghiệp vụ theo timezone user.
 * Đổi hằng số nào ở đây thì tăng {@link #CALCULATION_VERSION} và cập nhật test.
 */
public final class HealthCalculator {
    public static final String CALCULATION_VERSION = "health-v1";
    public static final int MIN_AGE = 18;
    public static final BigDecimal MIN_CALORIES_KCAL = BigDecimal.valueOf(1200);

    private static final MathContext MC = MathContext.DECIMAL128;
    private static final BigDecimal FOUR = BigDecimal.valueOf(4);
    private static final BigDecimal NINE = BigDecimal.valueOf(9);
    private static final BigDecimal FAT_RATIO = new BigDecimal("0.25");

    private HealthCalculator() {
    }

    public record Input(CalculationSex calculationSex, int age, BigDecimal heightCm, BigDecimal weightKg,
                        ActivityLevel activityLevel, FitnessGoal fitnessGoal) {
    }

    public record Target(BigDecimal caloriesKcal, BigDecimal proteinG, BigDecimal carbsG, BigDecimal fatG) {
    }

    /**
     * Đã làm tròn. {@code bmi} luôn có. INCOMPLETE do sex/tuổi → bmr/tdee/target null; INCOMPLETE do ngưỡng
     * kcal/macro → bmr/tdee vẫn có, target null.
     */
    public record Result(HealthCalculationStatus status, HealthIncompleteReason incompleteReason, BigDecimal bmi,
                         BigDecimal bmrKcal, BigDecimal tdeeKcal, Target target) {
        public boolean complete() {
            return status == HealthCalculationStatus.COMPLETE;
        }
    }

    /** Năm tròn theo sinh nhật. Sinh 29/2 thì năm không nhuận đủ tuổi từ 1/3 (cách của {@link Period}). */
    public static int ageOn(LocalDate dateOfBirth, LocalDate date) {
        return Period.between(dateOfBirth, date).getYears();
    }

    public static Result calculate(Input in) {
        BigDecimal heightM = in.heightCm().movePointLeft(2);
        BigDecimal bmi = round(in.weightKg().divide(heightM.multiply(heightM), MC));

        // Tuổi kiểm trước: dưới 18 thì bổ sung sex cũng không tính được.
        if (in.age() < MIN_AGE) {
            return incomplete(HealthIncompleteReason.UNSUPPORTED_AGE, bmi, null, null);
        }
        if (in.calculationSex() == null || in.calculationSex() == CalculationSex.UNSPECIFIED) {
            return incomplete(HealthIncompleteReason.CALCULATION_SEX_REQUIRED, bmi, null, null);
        }

        BigDecimal bmr = BigDecimal.TEN.multiply(in.weightKg())
            .add(new BigDecimal("6.25").multiply(in.heightCm()))
            .subtract(BigDecimal.valueOf(5L * in.age()))
            .add(in.calculationSex() == CalculationSex.MALE ? BigDecimal.valueOf(5) : BigDecimal.valueOf(-161));
        BigDecimal tdee = bmr.multiply(activityFactor(in.activityLevel()));
        BigDecimal calories = tdee.add(goalOffset(in.fitnessGoal()));
        if (bmr.signum() <= 0 || tdee.signum() <= 0) {
            return incomplete(HealthIncompleteReason.INVALID_MACRO_RESULT, bmi, null, null);
        }
        if (calories.compareTo(MIN_CALORIES_KCAL) < 0) {
            return incomplete(HealthIncompleteReason.CALORIES_BELOW_SAFETY_THRESHOLD, bmi, round(bmr), round(tdee));
        }

        BigDecimal protein = in.weightKg().multiply(proteinFactor(in.fitnessGoal()));
        BigDecimal fatKcal = calories.multiply(FAT_RATIO);
        BigDecimal fat = fatKcal.divide(NINE, MC);
        // fatKcal chính xác thay cho fat × 9 (fat đã bị cắt ở chữ số thứ 34).
        BigDecimal carbs = calories.subtract(protein.multiply(FOUR)).subtract(fatKcal).divide(FOUR, MC);
        if (carbs.signum() < 0) {
            return incomplete(HealthIncompleteReason.INVALID_MACRO_RESULT, bmi, round(bmr), round(tdee));
        }
        return new Result(HealthCalculationStatus.COMPLETE, null, bmi, round(bmr), round(tdee),
            new Target(round(calories), round(protein), round(carbs), round(fat)));
    }

    private static Result incomplete(HealthIncompleteReason reason, BigDecimal bmi, BigDecimal bmr,
                                     BigDecimal tdee) {
        return new Result(HealthCalculationStatus.INCOMPLETE, reason, bmi, bmr, tdee, null);
    }

    static BigDecimal activityFactor(ActivityLevel level) {
        return switch (level) {
            case SEDENTARY -> new BigDecimal("1.2");
            case LIGHT -> new BigDecimal("1.375");
            case MODERATE -> new BigDecimal("1.55");
            case ACTIVE -> new BigDecimal("1.725");
            case VERY_ACTIVE -> new BigDecimal("1.9");
        };
    }

    static BigDecimal goalOffset(FitnessGoal goal) {
        return switch (goal) {
            case LOSE_WEIGHT -> BigDecimal.valueOf(-400);
            case MAINTAIN_WEIGHT -> BigDecimal.ZERO;
            case GAIN_WEIGHT -> BigDecimal.valueOf(400);
            case GAIN_MUSCLE -> BigDecimal.valueOf(300);
        };
    }

    static BigDecimal proteinFactor(FitnessGoal goal) {
        return switch (goal) {
            case LOSE_WEIGHT, GAIN_MUSCLE -> new BigDecimal("2.0");
            case GAIN_WEIGHT -> new BigDecimal("1.6");
            case MAINTAIN_WEIGHT -> new BigDecimal("1.4");
        };
    }

    private static BigDecimal round(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }
}
