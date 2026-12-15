package com.viegym.backend.health;

import static org.assertj.core.api.Assertions.assertThat;

import com.viegym.backend.health.HealthCalculator.Input;
import com.viegym.backend.health.HealthCalculator.Result;
import com.viegym.backend.health.entity.ActivityLevel;
import com.viegym.backend.health.entity.CalculationSex;
import com.viegym.backend.health.entity.FitnessGoal;
import com.viegym.backend.health.entity.HealthCalculationStatus;
import com.viegym.backend.health.entity.HealthIncompleteReason;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/**
 * specs.md §6 (docs/52 D1). Expected tính tay, không gọi lại code để ra expected. Không cần Spring/database.
 */
class HealthCalculatorTest {

    /**
     * Ví dụ API_specs.md §3 POST /health/profile: MALE, sinh 1998-05-20, 172,5 cm, 70,2 kg, MODERATE, GAIN_MUSCLE.
     * Tại 2026-08-19 (ngày trong ví dụ) tuổi = 28.
     * <p>
     * Theo đúng quy tắc "chỉ làm tròn ở bước cuối" (specs §6.5, D1): BMR = 702 + 1078,125 − 140 + 5 = 1645,125;
     * TDEE = 1645,125 × 1,55 = 2549,94375 → <b>2549,94</b>; calories = 2849,94375 → <b>2849,94</b>;
     * fat = 2849,94375 × 0,25 / 9 = 79,1651… → 79,17; carbs = (2849,94375 − 561,6 − 712,4859375) / 4 = 393,9644… → 393,96.
     * <p>
     * LỆCH VỚI VÍ DỤ SPEC: spec ghi tdee 2549,95 và calories 2849,95 — chỉ ra được khi làm tròn BMR trước
     * (1645,13 × 1,55 = 2549,9515) và dùng fat đã làm tròn cho carbs. Các số còn lại (bmi, bmr, protein, fat, carbs)
     * khớp spec. Không chỉnh code để khớp ví dụ; báo lại cho phiên chính (docs/52 §5).
     */
    @Test
    void specExampleMaleGainMuscle() {
        int age = HealthCalculator.ageOn(LocalDate.of(1998, 5, 20), LocalDate.of(2026, 8, 19));
        assertThat(age).isEqualTo(28);
        Result r = calc(CalculationSex.MALE, age, "172.5", "70.2", ActivityLevel.MODERATE, FitnessGoal.GAIN_MUSCLE);
        assertComplete(r, "23.59", "1645.13", "2549.94", "2849.94", "140.40", "393.96", "79.17");
    }

    // Nữ, LIGHT, MAINTAIN_WEIGHT: BMR 550 + 1000 − 150 − 161 = 1239; TDEE 1239 × 1,375 = 1703,625;
    // protein 55 × 1,4 = 77; fat 425,90625 / 9 = 47,3229…; carbs (1703,625 − 308 − 425,90625) / 4 = 242,4296875.
    @Test
    void femaleMaintainWeight() {
        Result r = calc(CalculationSex.FEMALE, 30, "160", "55", ActivityLevel.LIGHT, FitnessGoal.MAINTAIN_WEIGHT);
        assertComplete(r, "21.48", "1239.00", "1703.63", "1703.63", "77.00", "242.43", "47.32");
    }

    // GAIN_WEIGHT: BMR 600 + 1093,75 − 125 + 5 = 1573,75; TDEE × 1,725 = 2714,71875; +400 = 3114,71875;
    // protein 60 × 1,6 = 96; fat 778,6796875 / 9 = 86,5199…; carbs (3114,71875 − 384 − 778,6796875) / 4 = 488,0097…
    @Test
    void maleGainWeight() {
        Result r = calc(CalculationSex.MALE, 25, "175", "60", ActivityLevel.ACTIVE, FitnessGoal.GAIN_WEIGHT);
        assertComplete(r, "19.59", "1573.75", "2714.72", "3114.72", "96.00", "488.01", "86.52");
    }

    // VERY_ACTIVE + LOSE_WEIGHT: BMR 800 + 1125 − 200 + 5 = 1730; TDEE × 1,9 = 3287; −400 = 2887;
    // protein 80 × 2 = 160; fat 721,75 / 9 = 80,1944…; carbs (2887 − 640 − 721,75) / 4 = 381,3125 → 381,31.
    @Test
    void maleLoseWeightVeryActive() {
        Result r = calc(CalculationSex.MALE, 40, "180", "80", ActivityLevel.VERY_ACTIVE, FitnessGoal.LOSE_WEIGHT);
        assertComplete(r, "24.69", "1730.00", "3287.00", "2887.00", "160.00", "381.31", "80.19");
    }

    // Đúng 1.200 kcal vẫn COMPLETE: BMR 411 + 1000 − 250 − 161 = 1000; TDEE = 1200; MAINTAIN.
    // protein 41,1 × 1,4 = 57,54; fat 300 / 9 = 33,33; carbs (1200 − 230,16 − 300) / 4 = 167,46.
    @Test
    void exactlyMinimumCaloriesIsComplete() {
        Result r = calc(CalculationSex.FEMALE, 50, "160", "41.1", ActivityLevel.SEDENTARY, FitnessGoal.MAINTAIN_WEIGHT);
        assertComplete(r, "16.05", "1000.00", "1200.00", "1200.00", "57.54", "167.46", "33.33");
    }

    @Test
    void caloriesBelowThresholdKeepsBmrTdeeButNoTarget() {
        // BMR 550 + 1000 − 150 − 161 = 1239; TDEE 1486,8; −400 = 1086,8 < 1200.
        Result r = calc(CalculationSex.FEMALE, 30, "160", "55", ActivityLevel.SEDENTARY, FitnessGoal.LOSE_WEIGHT);
        assertIncomplete(r, HealthIncompleteReason.CALORIES_BELOW_SAFETY_THRESHOLD, "21.48", "1239.00", "1486.80");
        // 1 kcal dưới ngưỡng: BMR 999 → TDEE 1198,8.
        Result justBelow = calc(CalculationSex.FEMALE, 50, "160", "41.0", ActivityLevel.SEDENTARY,
            FitnessGoal.MAINTAIN_WEIGHT);
        assertIncomplete(justBelow, HealthIncompleteReason.CALORIES_BELOW_SAFETY_THRESHOLD, "16.02", "999.00",
            "1198.80");
    }

    @Test
    void negativeCarbsIsInvalidMacroResult() {
        // BMR 3000 + 625 − 500 − 161 = 2964; TDEE 3556,8; −400 = 3156,8; protein 600 g = 2400 kcal;
        // fat 789,2 kcal → carbs (3156,8 − 2400 − 789,2) / 4 = −8,1 < 0.
        Result r = calc(CalculationSex.FEMALE, 100, "100", "300", ActivityLevel.SEDENTARY, FitnessGoal.LOSE_WEIGHT);
        assertIncomplete(r, HealthIncompleteReason.INVALID_MACRO_RESULT, "300.00", "2964.00", "3556.80");
    }

    @Test
    void unspecifiedCalculationSexOnlyGivesBmi() {
        Result r = calc(CalculationSex.UNSPECIFIED, 30, "172.5", "70.2", ActivityLevel.MODERATE,
            FitnessGoal.GAIN_MUSCLE);
        assertIncomplete(r, HealthIncompleteReason.CALCULATION_SEX_REQUIRED, "23.59", null, null);
    }

    @Test
    void underEighteenIsUnsupportedAgeEvenWithoutSex() {
        Result r = calc(CalculationSex.MALE, 17, "172.5", "70.2", ActivityLevel.MODERATE, FitnessGoal.GAIN_MUSCLE);
        assertIncomplete(r, HealthIncompleteReason.UNSUPPORTED_AGE, "23.59", null, null);
        // Cả hai thiếu: tuổi được báo trước (bổ sung sex cũng không tính được).
        Result both = calc(CalculationSex.UNSPECIFIED, 17, "172.5", "70.2", ActivityLevel.MODERATE,
            FitnessGoal.GAIN_MUSCLE);
        assertThat(both.incompleteReason()).isEqualTo(HealthIncompleteReason.UNSUPPORTED_AGE);
        // Đúng 18 tuổi thì tính được.
        assertThat(calc(CalculationSex.MALE, 18, "172.5", "70.2", ActivityLevel.MODERATE, FitnessGoal.GAIN_MUSCLE)
            .status()).isEqualTo(HealthCalculationStatus.COMPLETE);
    }

    @Test
    void ageIsWholeYearsOnBirthday() {
        LocalDate dob = LocalDate.of(1998, 5, 20);
        assertThat(HealthCalculator.ageOn(dob, LocalDate.of(2026, 5, 19))).isEqualTo(27);
        assertThat(HealthCalculator.ageOn(dob, LocalDate.of(2026, 5, 20))).isEqualTo(28);
        // Sinh 29/2: năm không nhuận đủ tuổi từ 1/3.
        assertThat(HealthCalculator.ageOn(LocalDate.of(2004, 2, 29), LocalDate.of(2022, 2, 28))).isEqualTo(17);
        assertThat(HealthCalculator.ageOn(LocalDate.of(2004, 2, 29), LocalDate.of(2022, 3, 1))).isEqualTo(18);
    }

    private static Result calc(CalculationSex sex, int age, String heightCm, String weightKg, ActivityLevel activity,
                               FitnessGoal goal) {
        return HealthCalculator.calculate(new Input(sex, age, new BigDecimal(heightCm), new BigDecimal(weightKg),
            activity, goal));
    }

    private static void assertComplete(Result r, String bmi, String bmr, String tdee, String kcal, String protein,
                                       String carbs, String fat) {
        assertThat(r.status()).isEqualTo(HealthCalculationStatus.COMPLETE);
        assertThat(r.incompleteReason()).isNull();
        assertThat(r.bmi()).isEqualByComparingTo(bmi);
        assertThat(r.bmrKcal()).isEqualByComparingTo(bmr);
        assertThat(r.tdeeKcal()).isEqualByComparingTo(tdee);
        assertThat(r.target().caloriesKcal()).isEqualByComparingTo(kcal);
        assertThat(r.target().proteinG()).isEqualByComparingTo(protein);
        assertThat(r.target().carbsG()).isEqualByComparingTo(carbs);
        assertThat(r.target().fatG()).isEqualByComparingTo(fat);
        // Lưu tối đa 2 chữ số thập phân.
        assertThat(r.target().caloriesKcal().scale()).isEqualTo(2);
    }

    private static void assertIncomplete(Result r, HealthIncompleteReason reason, String bmi, String bmr,
                                         String tdee) {
        assertThat(r.status()).isEqualTo(HealthCalculationStatus.INCOMPLETE);
        assertThat(r.incompleteReason()).isEqualTo(reason);
        assertThat(r.bmi()).isEqualByComparingTo(bmi);
        assertThat(r.target()).isNull();
        if (bmr == null) {
            assertThat(r.bmrKcal()).isNull();
            assertThat(r.tdeeKcal()).isNull();
        } else {
            assertThat(r.bmrKcal()).isEqualByComparingTo(bmr);
            assertThat(r.tdeeKcal()).isEqualByComparingTo(tdee);
        }
    }
}
