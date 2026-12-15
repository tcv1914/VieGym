package com.viegym.backend.exercise.dto;

import com.viegym.backend.exercise.entity.Difficulty;
import com.viegym.backend.exercise.entity.Equipment;
import com.viegym.backend.exercise.entity.MuscleGroup;
import java.util.List;
import java.util.UUID;

/**
 * Phần tử danh sách GET /exercises (docs/50 §4). {@code muscleGroup}, {@code legacyEquipment},
 * {@code thumbnailUrl} là field cũ, deprecated: gỡ cuối đợt 2 khi mobile/admin đã chuyển.
 */
public record ExerciseSummary(UUID id, String name, String nameVi, String slug, Difficulty difficulty,
                              String movementPattern, List<MuscleRef> primaryMuscleGroups,
                              List<EquipmentRef> equipment, boolean favorite, List<Object> media,
                              MuscleGroup muscleGroup, Equipment legacyEquipment, String thumbnailUrl) {
    public record MuscleRef(UUID id, String code, String name) {
    }

    public record EquipmentRef(UUID id, String code, String name, boolean required) {
    }
}
