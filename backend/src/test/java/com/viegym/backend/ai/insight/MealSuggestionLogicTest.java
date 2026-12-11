package com.viegym.backend.ai.insight;

import static org.assertj.core.api.Assertions.assertThat;

import com.viegym.backend.ai.insight.MealSuggestionService.Candidate;
import com.viegym.backend.ai.insight.MealSuggestionService.FoodRow;
import com.viegym.backend.ai.insight.MealSuggestionService.Pick;
import com.viegym.backend.meal.entity.MealType;
import java.math.BigDecimal;
import java.util.List;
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

    @Test
    void mainDishesAreScaledToWithin15Percent() {
        Candidate rice = new Candidate("F1", food("Cơm gà", "COM_CAC_LOAI", "400"));
        Candidate pho = new Candidate("F2", food("Phở bò", "BANH_DA_BUN_PHO", "450"));
        Candidate fruit = new Candidate("F3", food("Chuối", "CAC_LOAI_TRAI_CAY", "100"));
        List<Pick> picks = List.of(new Pick(MealType.LUNCH, rice, BigDecimal.ONE),
            new Pick(MealType.DINNER, pho, BigDecimal.ONE), new Pick(MealType.DINNER, fruit, BigDecimal.ONE));
        BigDecimal target = new BigDecimal("2000");
        List<Pick> out = MealSuggestionService.adjustServings(picks, target);
        BigDecimal total = out.stream().map(p -> p.servings().multiply(p.candidate().food().kcal()))
            .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(MealSuggestionService.withinTolerance(total, target)).isTrue();
        // Món phụ giữ nguyên; món chính là bội 0,5 trong [0,5; 3].
        assertThat(out.get(2).servings()).isEqualByComparingTo("1");
        assertThat(out.subList(0, 2)).allSatisfy(p -> {
            assertThat(p.servings().remainder(new BigDecimal("0.5"))).isEqualByComparingTo("0");
            assertThat(p.servings()).isBetween(new BigDecimal("0.5"), new BigDecimal("3"));
        });
        // Đã trong ngưỡng thì không đổi.
        assertThat(MealSuggestionService.adjustServings(picks, new BigDecimal("950"))).isEqualTo(picks);
    }
}
