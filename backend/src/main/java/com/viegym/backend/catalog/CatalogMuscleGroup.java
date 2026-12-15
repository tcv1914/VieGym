package com.viegym.backend.catalog;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

/** Danh mục nhóm cơ (V24, docs/49 §4.2). Tên lớp có tiền tố để không đụng enum {@code exercise.entity.MuscleGroup}. */
@Entity
@Table(name = "muscle_groups")
public class CatalogMuscleGroup {
    @Id
    private UUID id;

    @Column(nullable = false, updatable = false, length = 50)
    private String code;

    @Column(name = "name", nullable = false, length = 100)
    private String nameVi;

    @Column(name = "name_en", nullable = false, length = 100)
    private String nameEn;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    @Column(nullable = false, length = 12)
    private String region;

    @Column(name = "sort_order", nullable = false)
    private short sortOrder;

    protected CatalogMuscleGroup() {
    }

    public UUID getId() {
        return id;
    }

    public String getCode() {
        return code;
    }

    public String getNameVi() {
        return nameVi;
    }

    public String getNameEn() {
        return nameEn;
    }

    public String getRegion() {
        return region;
    }

    public boolean isActive() {
        return active;
    }

    public short getSortOrder() {
        return sortOrder;
    }
}
