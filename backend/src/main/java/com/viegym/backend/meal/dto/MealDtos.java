package com.viegym.backend.meal.dto;

import com.viegym.backend.food.entity.DataQuality;
import com.viegym.backend.meal.entity.MealType;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Request/response của /meal-plans (docs/05 §10, docs/23). */
public final class MealDtos {
    private MealDtos() {
    }

    /**
     * Không nhận kcal/macro hay userId: dinh dưỡng lấy từ món trên server (BR-N04); trường lạ
     * trong body bị bỏ qua.
     */
    public record AddEntryRequest(
        @NotNull(message = "Vui lòng chọn ngày")
        LocalDate date,

        @NotNull(message = "Vui lòng chọn bữa")
        MealType mealType,

        @NotNull(message = "Vui lòng chọn món")
        UUID foodId,

        @NotNull(message = "Vui lòng nhập số khẩu phần")
        @DecimalMin(value = "0", inclusive = false, message = "Số khẩu phần phải lớn hơn 0")
        @DecimalMax(value = "20", message = "Số khẩu phần tối đa 20")
        @Digits(integer = 2, fraction = 2, message = "Số khẩu phần tối đa 2 chữ số thập phân")
        BigDecimal servings) {
    }

    /**
     * Body POST /meal-plans/{date}/entries (docs/54 §3). Đúng một trong hai: {@code servingMultiplier} hoặc
     * ({@code inputAmount} + {@code inputUnit="GRAM"}); kiểm ở service (422 VALIDATION_ERROR). Không nhận
     * kcal/macro hay userId: dinh dưỡng lấy từ món trên server (BR-N04).
     */
    public record EntryRequest(
        @NotNull(message = "Vui lòng chọn bữa")
        MealType mealType,

        Integer mealSortOrder,

        @NotNull(message = "Vui lòng chọn món")
        UUID foodId,

        BigDecimal servingMultiplier,
        BigDecimal inputAmount,
        String inputUnit,

        @Size(max = 200, message = "Ghi chú tối đa 200 ký tự")
        String note) {
    }

    /** Body PUT /meal-plans/{date}/entries/{id}: trường null = giữ nguyên; note rỗng = xóa ghi chú. */
    public record EntryUpdateRequest(
        MealType mealType,
        Integer mealSortOrder,
        BigDecimal servingMultiplier,
        BigDecimal inputAmount,
        String inputUnit,

        @Size(max = 200, message = "Ghi chú tối đa 200 ký tự")
        String note) {
    }

    /** kcal + macro theo tên trường của API v2 (làm tròn 2 chữ số khi trả về). */
    public record MacroTotals(BigDecimal caloriesKcal, BigDecimal proteinG, BigDecimal carbsG, BigDecimal fatG) {
    }

    /** code: CALORIES_OVER | PROTEIN_OVER | CARBS_OVER | FAT_OVER; overBy = consumed − target (docs/54 D3). */
    public record MealWarning(String code, BigDecimal overBy, BigDecimal targetValue) {
    }

    public record EntryDetail(UUID id, UUID foodId, String foodName, BigDecimal servingMultiplier,
                              BigDecimal inputAmount, String inputUnit, BigDecimal servingSize, String servingUnit,
                              String servingDescription, boolean eaten, Instant eatenAt, String note,
                              MacroTotals nutrition, boolean estimated, String imageUrl, Instant createdAt) {
    }

    /** Một bữa = mealType + sortOrder; luôn có sortOrder 1 cho cả bốn loại bữa (có thể rỗng). */
    public record MealSection(MealType mealType, int sortOrder, MacroTotals totals, List<EntryDetail> entries) {
    }

    /**
     * Thực đơn ngày theo contract docs/54 §3 (GET và sau mỗi thay đổi). {@code id} null khi chưa có thực đơn.
     * {@code target}/{@code remaining} null khi user chưa có mục tiêu; {@code remaining} âm = vượt.
     * {@code consumed} tính mọi mục (đã ăn hay chưa) — "Tổng" theo thực đơn; {@code remaining} và
     * {@code warnings} tính theo nó. {@code eaten} chỉ cộng các mục đã tích ăn ({@code eatenAt != null}).
     */
    public record MealPlanResponse(UUID id, LocalDate planDate, String targetSource, MacroTotals target,
                                   MacroTotals consumed, MacroTotals eaten, MacroTotals remaining, List<MealWarning> warnings,
                                   int entryCount, List<MealSection> meals) {
    }

    /** Đánh dấu một món đã ăn / chưa ăn (docs/47 §A2). */
    public record EatenRequest(@NotNull(message = "Vui lòng chọn trạng thái") Boolean eaten) {
    }

    /** Đánh dấu cả bữa trong ngày. */
    public record MealEatenRequest(
        @NotNull(message = "Vui lòng chọn ngày")
        LocalDate date,

        @NotNull(message = "Vui lòng chọn bữa")
        MealType mealType,

        @NotNull(message = "Vui lòng chọn trạng thái")
        Boolean eaten) {
    }

    /** kcal và gram đạm/tinh bột/béo, làm tròn 2 chữ số khi trả về (NUT-BR07). */
    public record Nutrients(BigDecimal kcal, BigDecimal proteinG, BigDecimal carbsG, BigDecimal fatG) {
    }

    /**
     * Một mục món. {@code *PerServing} là snapshot lúc thêm (để app xem trước khi sửa số phần);
     * {@code kcal}/{@code proteinG}/... = servings × snapshot.
     * {@code imageUrl} lấy từ món hiện tại (không snapshot), null khi món không có ảnh.
     */
    public record EntryItem(UUID id, UUID foodId, String foodName, MealType mealType, String servingDescription,
                            BigDecimal servingSize, String servingUnit, BigDecimal servings,
                            BigDecimal kcalPerServing, BigDecimal proteinPerServingG,
                            BigDecimal carbsPerServingG, BigDecimal fatPerServingG, BigDecimal kcal,
                            BigDecimal proteinG, BigDecimal carbsG, BigDecimal fatG, DataQuality dataQuality,
                            Instant createdAt, boolean eaten, Instant eatenAt, String imageUrl) {
    }

    /**
     * Thực đơn cả ngày, cũng là response của POST/PUT/DELETE để app cập nhật tổng ngay.
     * {@code targets}/{@code remaining} null khi chưa có mục tiêu (UC07-A8); {@code remaining} âm =
     * vượt (A7). Mục tiêu là mục tiêu <b>hiện tại</b>, tính lúc {@code targetsCalculatedAt}
     * (NUT-BR09), kể cả khi xem ngày cũ. {@code totals}/{@code remaining} là theo <b>kế hoạch</b>;
     * {@code eatenTotals}/{@code eatenRemaining} chỉ tính món đã tích (docs/47 §A3).
     */
    public record MealPlanView(LocalDate date, int entryCount, Map<MealType, List<EntryItem>> meals,
                               Map<MealType, Nutrients> mealTotals, Nutrients totals, Nutrients targets,
                               Nutrients remaining, Instant targetsCalculatedAt, Nutrients eatenTotals,
                               Nutrients eatenRemaining) {
    }
}
