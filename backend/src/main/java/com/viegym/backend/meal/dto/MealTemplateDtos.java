package com.viegym.backend.meal.dto;

import com.viegym.backend.meal.dto.MealDtos.MealPlanResponse;
import com.viegym.backend.meal.entity.MealType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Request/response của /meal-templates (API_specs §5 "Meal template contract", docs/54 D7). */
public final class MealTemplateDtos {
    private MealTemplateDtos() {
    }

    /** Một món trong mẫu; số lượng theo cùng luật với POST entry (servingMultiplier hoặc gram). */
    public record ItemRequest(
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

    /**
     * POST: {@code name} + đúng một trong {@code items} / {@code sourceMealPlanId}. PUT: {@code name} và/hoặc
     * {@code items} (thay toàn bộ món); {@code sourceMealPlanId} bị bỏ qua.
     */
    public record TemplateRequest(
        @Size(max = 160, message = "Tên mẫu tối đa 160 ký tự")
        String name,

        @Valid
        List<ItemRequest> items,

        UUID sourceMealPlanId) {
    }

    /** {@code mode} mặc định và duy nhất ở P0: MERGE (thêm vào thực đơn đang có). */
    public record ApplyRequest(
        @NotNull(message = "Vui lòng chọn ngày")
        LocalDate targetDate,

        String mode) {
    }

    /** {@code available=false}: món đã bị ẩn/xóa, sẽ bị chặn khi áp dụng. */
    public record ItemView(UUID id, UUID foodId, String foodName, MealType mealType, int mealSortOrder,
                           BigDecimal servingMultiplier, BigDecimal inputAmount, String inputUnit, String note,
                           boolean available) {
    }

    public record TemplateView(UUID id, String name, int itemCount, List<ItemView> items, Instant createdAt,
                               Instant updatedAt) {
    }

    public record TemplateList(List<TemplateView> items) {
    }

    /** reason: FOOD_UNAVAILABLE hoặc GRAM_NOT_SUPPORTED. */
    public record BlockedItem(UUID itemId, UUID foodId, String foodName, String reason) {
    }

    public record ApplyResult(String mode, LocalDate targetDate, int appliedCount, List<BlockedItem> blockedItems,
                              MealPlanResponse mealPlan) {
    }
}
