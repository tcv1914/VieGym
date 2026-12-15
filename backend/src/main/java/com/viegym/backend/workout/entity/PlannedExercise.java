package com.viegym.backend.workout.entity;

import java.math.BigDecimal;
import java.util.UUID;

/** Một bài dự kiến chụp lại lúc start session (D4), lưu trong {@code workout_sessions.planned_snapshot}. */
public record PlannedExercise(UUID exerciseId, String name, String nameVi, int sortOrder, int targetSets,
                              Integer targetRepsMin, Integer targetRepsMax, Integer targetDurationSeconds,
                              BigDecimal targetWeightKg, int restSeconds, String note, String movementPattern) {
}
