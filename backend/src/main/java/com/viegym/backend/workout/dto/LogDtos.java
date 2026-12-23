package com.viegym.backend.workout.dto;

import com.viegym.backend.workout.entity.RecordType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** /workout-logs, /personal-records, /exercises/{id}/progress (API_specs §4, docs/53 §3, D6). */
public final class LogDtos {
    private LogDtos() {
    }

    /**
     * Shape docs/53 §3 (finish 201 và GET /workout-logs/{id}). Mở rộng: {@code id} (= workoutLogId),
     * {@code scheduleId}, {@code sessionId}, {@code workoutDate}, {@code note}, {@code estimated} (luôn true khi có
     * kcal: ước tính MET, D5).
     */
    public record LogDetail(UUID workoutLogId, UUID id, UUID scheduleId, UUID sessionId, String title,
                            LocalDate workoutDate, Instant startedAt, Instant completedAt, int durationSeconds,
                            BigDecimal totalVolumeKg, BigDecimal estimatedCaloriesKcal, boolean estimated,
                            int completedSets, int plannedSets, String note, List<LogExercise> exercises,
                            List<LogRecord> personalRecords) {
    }

    public record LogExercise(UUID exerciseId, String name, String nameVi, int sortOrder, Integer durationSeconds,
                              BigDecimal exerciseVolumeKg, boolean completed, List<LogSet> sets,
                              String thumbnailUrl) {
    }

    public record LogSet(int setNumber, Integer reps, BigDecimal weightKg, Integer durationSeconds, BigDecimal rpe,
                         boolean completed) {
    }

    /** Kỷ lục lập trong buổi. {@code previousValue} null = lần đầu (D6: huy hiệu chỉ hiện khi có previousValue). */
    public record LogRecord(UUID exerciseId, String exerciseName, RecordType type, BigDecimal value,
                            BigDecimal previousValue, boolean isNew) {
    }

    /** Item GET /workout-logs (docs/53 §3). Mở rộng: workoutDate, startedAt, scheduleId. */
    public record LogSummary(UUID id, String title, LocalDate workoutDate, Instant startedAt, Instant completedAt,
                             int durationSeconds, BigDecimal totalVolumeKg, int completedSets, int plannedSets,
                             int prCount, UUID scheduleId) {
    }

    public record PersonalRecordItem(UUID id, UUID exerciseId, String exerciseName, String nameVi, RecordType type,
                                     BigDecimal value, BigDecimal previousValue, Instant achievedAt,
                                     UUID workoutLogId) {
    }

    /** Một log có bài này (chỉ hiệp completed). {@code est1RmKg} null nếu không có hiệp có tạ với reps ≤ 12. */
    public record ProgressPoint(LocalDate workoutDate, UUID workoutLogId, BigDecimal maxWeightKg, BigDecimal est1RmKg,
                                BigDecimal volumeKg, int totalReps, int setCount) {
    }

    public record ExerciseProgress(UUID exerciseId, String exerciseName, LocalDate from, LocalDate to,
                                   boolean weighted, List<ProgressPoint> points) {
    }
}
