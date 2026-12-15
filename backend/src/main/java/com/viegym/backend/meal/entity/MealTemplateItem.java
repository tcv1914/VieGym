package com.viegym.backend.meal.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;

/** Một món trong mẫu; không snapshot dinh dưỡng — áp dụng mẫu lấy số liệu hiện tại của món. */
@Entity
@Table(name = "meal_template_items")
public class MealTemplateItem {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "meal_template_id", nullable = false, updatable = false)
    private UUID templateId;

    @Column(name = "food_id", nullable = false, updatable = false)
    private UUID foodId;

    @Enumerated(EnumType.STRING)
    @Column(name = "meal_type", nullable = false, length = 10)
    private MealType mealType;

    @org.hibernate.annotations.JdbcTypeCode(java.sql.Types.SMALLINT)
    @Column(name = "meal_sort_order", nullable = false)
    private int mealSortOrder;

    @Column(nullable = false)
    private int position;

    @Column(name = "serving_multiplier", nullable = false, precision = 7, scale = 3)
    private BigDecimal servingMultiplier;

    @Column(name = "input_amount", precision = 8, scale = 2)
    private BigDecimal inputAmount;

    @Column(name = "input_unit", length = 10)
    private String inputUnit;

    @Column(length = 200)
    private String note;

    protected MealTemplateItem() {
    }

    public MealTemplateItem(UUID templateId, UUID foodId, MealType mealType, int mealSortOrder, int position,
                            BigDecimal servingMultiplier, BigDecimal inputAmount, String inputUnit, String note) {
        this.templateId = templateId;
        this.foodId = foodId;
        this.mealType = mealType;
        this.mealSortOrder = mealSortOrder;
        this.position = position;
        this.servingMultiplier = servingMultiplier;
        this.inputAmount = inputAmount;
        this.inputUnit = inputUnit;
        this.note = note;
    }

    public UUID getId() {
        return id;
    }

    public UUID getTemplateId() {
        return templateId;
    }

    public UUID getFoodId() {
        return foodId;
    }

    public MealType getMealType() {
        return mealType;
    }

    public int getMealSortOrder() {
        return mealSortOrder;
    }

    public int getPosition() {
        return position;
    }

    public BigDecimal getServingMultiplier() {
        return servingMultiplier;
    }

    public BigDecimal getInputAmount() {
        return inputAmount;
    }

    public String getInputUnit() {
        return inputUnit;
    }

    public String getNote() {
        return note;
    }
}
