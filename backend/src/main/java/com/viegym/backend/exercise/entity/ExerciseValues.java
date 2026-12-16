package com.viegym.backend.exercise.entity;

import java.util.List;

/**
 * Các trường admin sửa được của một bài tập (docs/31 §3, API_specs Admin Exercise CRUD); đã kiểm tra hợp lệ
 * trước khi tạo. {@code legacyMuscleGroup}/{@code legacyEquipment} là cột enum cũ, suy từ bảng quan hệ.
 */
public record ExerciseValues(String name, String nameVi, String slug, Difficulty difficulty, String description,
                             List<String> instructionSteps, List<String> commonMistakes, List<String> safetyNotes,
                             String movementPattern, String visibility, MuscleGroup legacyMuscleGroup,
                             Equipment legacyEquipment, String youtubeUrl) {
}
