package com.viegym.backend.ai.insight;

import static org.assertj.core.api.Assertions.assertThat;

import com.viegym.backend.ai.insight.MealSuggestionService.Candidate;
import com.viegym.backend.ai.insight.MealSuggestionService.FoodRow;
import com.viegym.backend.ai.insight.MealSuggestionService.Pick;
import com.viegym.backend.meal.entity.MealType;
import java.math.BigDecimal;
import com.viegym.backend.meal.MealNutrition;
import java.util.List;
import java.util.Map;
import java.util.Set;
import com.viegym.backend.health.entity.FitnessGoal;
import com.viegym.backend.meal.MealPlanService.PlannedNutrition;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** docs/45 §5: lọc "không ăn" không dấu, làm tròn và chỉnh khẩu phần theo mục tiêu. */
class MealSuggestionLogicTest {
    private static FoodRow food(String name, String category, String kcal) {
        return new FoodRow(UUID.randomUUID(), name, name.toLowerCase(), category, "1 phần", new BigDecimal(kcal),
            BigDecimal.TEN, BigDecimal.TEN, BigDecimal.ONE, null);
    }

    @Test
    void avoidMatchesWholeWordsWithoutAccents() {
        List<FoodRow> foods = List.of(food("Tôm rang thịt", "MON_XAO", "300"), food("Cơm tấm", "COM_CAC_LOAI", "500"),
            food("Mực xào", "MON_XAO", "250"), food("Ốc luộc", "NGAO_OC", "100"), food("Phở bò", "BANH_DA_BUN_PHO", "450"),
            food("Bánh tôm Hồ Tây", "CAC_LOAI_BANH", "300"));
        assertThat(MealSuggestionService.avoidFilter(foods, "TOM")).extracting(FoodRow::name)
            .containsExactly("Cơm tấm", "Mực xào", "Ốc luộc", "Phở bò");
        assertThat(MealSuggestionService.avoidFilter(foods, "hải sản")).extracting(FoodRow::name)
            .containsExactly("Cơm tấm", "Phở bò");
        assertThat(MealSuggestionService.avoidFilter(foods, "  ")).hasSize(6);
        assertThat(MealSuggestionService.avoidFilter(foods, "mực và phở")).extracting(FoodRow::name)
            .doesNotContain("Mực xào", "Phở bò");
    }

    @Test
    void avoidTypedWithAccentsDoesNotDropLookAlikeWords() {
        List<FoodRow> foods = List.of(food("Phở bò", "BANH_DA_BUN_PHO", "450"),
            food("Sinh tố bơ", "CHE_CAC_LOAI_GIAI_KHAT", "200"), food("Cơm sườn lợn", "COM_CAC_LOAI", "600"),
            food("Bánh bao lớn", "CAC_LOAI_BANH", "300"), food("Canh cua rau đay", "MON_CANH", "120"),
            food("Bánh mì của Hội An", "CAC_LOAI_BANH", "350"), food("Óc heo hấp", "CAC_MON_KHAC", "200"));
        assertThat(MealSuggestionService.avoidFilter(foods, "thịt bò")).extracting(FoodRow::name)
            .doesNotContain("Phở bò").contains("Sinh tố bơ");
        assertThat(MealSuggestionService.avoidFilter(foods, "thịt lợn")).extracting(FoodRow::name)
            .doesNotContain("Cơm sườn lợn", "Óc heo hấp").contains("Bánh bao lớn");
        assertThat(MealSuggestionService.avoidFilter(foods, "hải sản")).extracting(FoodRow::name)
            .doesNotContain("Canh cua rau đay").contains("Bánh mì của Hội An", "Óc heo hấp");
        // gõ không dấu: vẫn lọc được (chấp nhận khớp rộng hơn)
        assertThat(MealSuggestionService.avoidFilter(foods, "thit bo")).extracting(FoodRow::name)
            .doesNotContain("Phở bò");
    }

    @Test
    void servingsRoundToHalfWithinBounds() {
        assertThat(MealSuggestionService.roundServings(new BigDecimal("1.26"))).isEqualByComparingTo("1.5");
        assertThat(MealSuggestionService.roundServings(new BigDecimal("1.24"))).isEqualByComparingTo("1.0");
        assertThat(MealSuggestionService.roundServings(new BigDecimal("0.1"))).isEqualByComparingTo("0.5");
        assertThat(MealSuggestionService.roundServings(new BigDecimal("7"))).isEqualByComparingTo("3");
    }

    private static final Map<MealType, BigDecimal> LUNCH = Map.of(MealType.LUNCH, BigDecimal.ONE);

    @Test
    void differentMacroTargetsChangeChoicesEvenWithIdenticalCalories() {
        var lean = new Candidate("F1", new FoodRow(UUID.randomUUID(), "A", "a", "COM", "1",
            new BigDecimal("200"), new BigDecimal("30"), new BigDecimal("20"), BigDecimal.ZERO, null));
        var rice = new Candidate("F2", new FoodRow(UUID.randomUUID(), "B", "b", "COM", "1",
            new BigDecimal("200"), new BigDecimal("10"), new BigDecimal("40"), BigDecimal.ZERO, null));
        var picks = List.of(new Pick(MealType.LUNCH, rice, BigDecimal.ONE),
            new Pick(MealType.LUNCH, lean, BigDecimal.ONE));
        var highProtein = MealSuggestionService.fitServings(picks, nutrition("400","60","40","0"), LUNCH, FitnessGoal.MAINTAIN_WEIGHT);
        var higherCarbs = MealSuggestionService.fitServings(picks, nutrition("400","20","80","0"), LUNCH, FitnessGoal.MAINTAIN_WEIGHT);
        assertThat(highProtein).containsExactly(new Pick(MealType.LUNCH, lean, new BigDecimal("2.0")));
        assertThat(higherCarbs).containsExactly(new Pick(MealType.LUNCH, rice, new BigDecimal("2.0")));
    }

    @Test
    void balancedChoiceBeatsCalorieOnlyMatch() {
        var goal = nutrition("500", "30", "60", "15");
        assertThat(MealSuggestionService.distance(nutrition("480", "29", "57", "14"), goal))
            .isLessThan(MealSuggestionService.distance(nutrition("500", "10", "60", "15"), goal));
    }

    private static MealNutrition nutrition(String k, String p, String c, String f) {
        return new MealNutrition(new BigDecimal(k), new BigDecimal(p), new BigDecimal(c), new BigDecimal(f));
    }

    private static BigDecimal servings(FitnessGoal objective, String kcal, String protein) {
        var pick = new Pick(MealType.LUNCH, new Candidate("F1", food("Cơm", "COM", "100")), BigDecimal.ONE);
        return MealSuggestionService.fitServings(List.of(pick), nutrition(kcal, protein, "15", "1.5"),
            LUNCH, objective).get(0).servings();
    }

    @Test
    void gainWeightUsesNearestServingAndBreaksTiesUpward() {
        assertThat(servings(FitnessGoal.GAIN_WEIGHT, "190", "15")).isEqualByComparingTo("2");
        assertThat(servings(FitnessGoal.GAIN_WEIGHT, "175", "15")).isEqualByComparingTo("2");
        assertThat(servings(FitnessGoal.GAIN_WEIGHT, "160", "15")).isEqualByComparingTo("1.5");
    }

    @Test
    void lossAndMaintenanceNeverCrossCalorieTarget() {
        for (var objective : List.of(FitnessGoal.LOSE_WEIGHT, FitnessGoal.MAINTAIN_WEIGHT)) {
            assertThat(servings(objective, "199", "20")).isEqualByComparingTo("1.5");
            assertThat(servings(objective, "200", "20")).isEqualByComparingTo("2");
        }
    }

    @Test
    void musclePrioritizesProteinAndEnergyEvenWhenCarbsAndFatAlreadyMatch() {
        assertThat(servings(FitnessGoal.GAIN_MUSCLE, "175", "20")).isEqualByComparingTo("2");
        assertThat(servings(FitnessGoal.GAIN_MUSCLE, "175", "15")).isEqualByComparingTo("1.5");
    }

    @Test
    void finalMealsCoverRemainingDayWhileIndividualMealKeepsItsShare() {
        var daily = nutrition("2000", "100", "250", "60");
        var planned = new PlannedNutrition(nutrition("200", "10", "30", "12"), Set.of(MealType.BREAKFAST));
        var lunchOnly = MealSuggestionService.budget(daily, List.of(MealType.LUNCH), false, planned);
        assertThat(lunchOnly.kcal()).isEqualByComparingTo("750");
        var rest = MealSuggestionService.budget(daily, List.of(MealType.LUNCH, MealType.DINNER), false, planned);
        assertThat(rest.kcal()).isEqualByComparingTo("1800");
        assertThat(rest.protein()).isEqualByComparingTo("90");
        assertThat(rest.carbs()).isEqualByComparingTo("220");
        assertThat(rest.fat()).isEqualByComparingTo("48");
    }
}
