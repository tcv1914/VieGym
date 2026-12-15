package com.viegym.backend.food.entity;

import java.math.BigDecimal;

/** Các trường admin sửa được của một món (docs/31 §3, API_specs Admin Food CRUD); đã kiểm tra hợp lệ. */
public record FoodValues(String name, String nameEn, String slug, FoodCategory category, BigDecimal servingAmount,
                         String servingUnit, BigDecimal gramsPerServing, BigDecimal kcalPerServing,
                         BigDecimal proteinPerServing, BigDecimal carbsPerServing, BigDecimal fatPerServing,
                         String dataSource, String sourceNote, boolean estimated, String visibility) {
}
