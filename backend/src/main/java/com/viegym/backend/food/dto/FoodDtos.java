package com.viegym.backend.food.dto;

import com.viegym.backend.food.entity.DataQuality;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** Response của /foods, /food-categories, /food-filters (docs/50 §4; docs/05 §9). Không trả entity trực tiếp. */
public final class FoodDtos {
    private FoodDtos() {
    }

    public record Option(String code, String name) {
    }

    public record Serving(BigDecimal amount, String unit, BigDecimal gramsPerServing) {
    }

    public record Nutrition(BigDecimal caloriesKcal, BigDecimal proteinG, BigDecimal carbsG, BigDecimal fatG) {
    }

    /**
     * {@code category} là tên nhóm (chuỗi); bản cũ {@code {code,name}} chuyển sang {@code legacyCategory}.
     * Từ {@code code} trở xuống (trừ {@code legacyCategory}) là field cũ, deprecated: gỡ cuối đợt 2.
     * {@code servingSize}/{@code servingUnit} null khi khẩu phần không đo bằng g/ml.
     */
    public record FoodSummary(UUID id, String name, String category, Serving serving, Nutrition nutritionPerServing,
                              boolean estimated, boolean favorite, List<Object> media,
                              String code, Option legacyCategory, Option region, String servingDescription,
                              BigDecimal servingSize, String servingUnit, BigDecimal kcalPerServing,
                              BigDecimal proteinPerServing, BigDecimal carbsPerServing, BigDecimal fatPerServing,
                              DataQuality dataQuality, String imageUrl) {
    }

    public record FoodDetail(UUID id, String name, String nameEn, String category, Serving serving,
                             Nutrition nutritionPerServing, String dataSource, String sourceNote, boolean estimated,
                             boolean favorite, List<Object> media,
                             String code, Option legacyCategory, Option region, String servingDescription,
                             BigDecimal servingSize, String servingUnit, BigDecimal kcalPerServing,
                             BigDecimal proteinPerServing, BigDecimal carbsPerServing, BigDecimal fatPerServing,
                             DataQuality dataQuality, String source, String sourceUrl, String imageUrl,
                             int revision) {
    }

    public record FoodFilters(List<Option> categories, List<Option> regions) {
    }
}
