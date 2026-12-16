package com.viegym.backend.exercise.dto;

import com.viegym.backend.exercise.entity.Difficulty;
import com.viegym.backend.exercise.entity.Equipment;
import com.viegym.backend.exercise.entity.MediaType;
import com.viegym.backend.exercise.entity.MuscleGroup;
import java.util.List;
import java.util.UUID;

/**
 * GET /exercises/{id} (docs/50 §4). Từ {@code muscleGroup} trở xuống là field cũ, deprecated:
 * {@code instructions}/{@code commonMistakes} là chuỗi mỗi dòng một ý (thay bằng instructionSteps/commonMistakes
 * mảng — key {@code commonMistakes} đã đổi kiểu sang mảng, bản chuỗi cũ nằm ở {@code commonMistakesText}).
 */
public record ExerciseDetail(UUID id, String name, String nameVi, String slug, Difficulty difficulty,
                             String movementPattern, String description, List<String> instructionSteps,
                             List<String> commonMistakes, List<String> safetyNotes, List<MuscleDetail> muscleGroups,
                             List<ExerciseSummary.EquipmentRef> equipment, boolean favorite, List<Object> media,
                             MuscleGroup muscleGroup, Equipment legacyEquipment, String thumbnailUrl,
                             String instructions, String commonMistakesText, MediaType mediaType, String mediaUrl,
                             String contentSource, String mediaLicense, String youtubeUrl) {
    public record MuscleDetail(UUID id, String code, String name, String role) {
    }
}
