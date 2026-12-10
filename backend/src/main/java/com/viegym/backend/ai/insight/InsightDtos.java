package com.viegym.backend.ai.insight;

import com.viegym.backend.meal.entity.MealType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Request/response của /api/v1/ai/insights, /program-suggestions, /meal-suggestions (docs/45 §11.2). */
public final class InsightDtos {
    private InsightDtos() {
    }

    public enum Domain { TRAINING, NUTRITION }

    public enum Kind { EVALUATION, PROGRAM_SUGGESTION, MEAL_SUGGESTION }

    /** GYM = mọi dụng cụ; DUMBBELL_HOME = không dụng cụ/tạ đơn/dây; BODYWEIGHT = không dụng cụ (§5). */
    public enum EquipmentChoice { GYM, DUMBBELL_HOME, BODYWEIGHT }

    public record Reminder(String type, String message) {
    }

    public record Evaluation(String summary, List<String> points, Instant generatedAt) {
    }

    /**
     * {@code evaluationError}: chỉ ở GET khi gọi AI lỗi (AI_RATE_LIMITED, AI_UNAVAILABLE, AI_DISABLED,
     * AI_INVALID_OUTPUT); còn lại null.
     */
    public record InsightView(Domain domain, boolean hasActivePlan, List<Reminder> reminders, Evaluation evaluation,
                              String evaluationError, int refreshesLeft, int suggestionsLeft, boolean canSuggest) {
    }

    /** {@code date} null = hôm nay; khác hôm nay → 422 VALIDATION_ERROR. */
    public record NutritionRefreshRequest(LocalDate date) {
    }

    public record ProgramSuggestionRequest(
        @NotNull(message = "Vui lòng chọn số buổi mỗi tuần")
        @Min(value = 2, message = "Số buổi mỗi tuần từ 2 đến 6")
        @Max(value = 6, message = "Số buổi mỗi tuần từ 2 đến 6")
        Integer daysPerWeek,

        @NotNull(message = "Vui lòng chọn dụng cụ")
        EquipmentChoice equipment,

        /** 30, 45, 60 hoặc 90 (kiểm ở service). */
        @NotNull(message = "Vui lòng chọn thời lượng buổi tập")
        Integer sessionMinutes,

        @NotNull(message = "Thiếu mã yêu cầu")
        UUID clientRequestId) {
    }

    public record SuggestedExercise(UUID exerciseId, String exerciseName, String thumbnailUrl, String muscleGroup,
                                    int targetSets, int targetReps, int restSeconds) {
    }

    public record SuggestedDay(String name, List<SuggestedExercise> exercises) {
    }

    public record ProgramSuggestion(UUID id, String name, String description, String rationale,
                                    List<SuggestedDay> days, int suggestionsLeft) {
        ProgramSuggestion withSuggestionsLeft(int left) {
            return new ProgramSuggestion(id, name, description, rationale, days, left);
        }
    }

    public record MealSuggestionRequest(
        /** null = hôm nay; từ hôm nay đến +7 ngày. */
        LocalDate date,

        @Size(max = 4, message = "Tối đa 4 bữa")
        List<@NotNull(message = "Bữa không hợp lệ") MealType> mealTypes,

        /** 3 hoặc 4; null = 3. */
        Integer mealsPerDay,

        @Size(max = 200, message = "Tối đa 200 ký tự")
        String avoid,

        @NotNull(message = "Thiếu mã yêu cầu")
        UUID clientRequestId) {
    }

    public record SuggestedFood(UUID foodId, String foodName, String imageUrl, BigDecimal servings, BigDecimal kcal,
                                BigDecimal protein, BigDecimal carbs, BigDecimal fat) {
    }

    public record SuggestedMeal(MealType mealType, List<SuggestedFood> items) {
    }

    public record Macros(BigDecimal kcal, BigDecimal protein, BigDecimal carbs, BigDecimal fat) {
    }

    public record MealSuggestion(UUID id, LocalDate date, String rationale, List<SuggestedMeal> meals, Macros totals,
                                 Macros target, boolean applied, int suggestionsLeft) {
        MealSuggestion with(boolean appliedNow, int left) {
            return new MealSuggestion(id, date, rationale, meals, totals, target, appliedNow, left);
        }
    }
}
