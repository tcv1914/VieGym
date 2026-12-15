package com.viegym.backend.workout.entity;

import java.math.BigDecimal;

/** Mục tiêu của một bài trong buổi (D3). Reps min/max cùng null hoặc cùng có; bài theo thời lượng có duration. */
public record ExerciseTarget(int sets, Integer repsMin, Integer repsMax, Integer durationSeconds, int restSeconds,
                             BigDecimal weightKg, String note) {
}
