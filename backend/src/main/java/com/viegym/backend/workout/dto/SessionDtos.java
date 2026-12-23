package com.viegym.backend.workout.dto;

import com.viegym.backend.workout.entity.SessionStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** /workout-sessions (API_specs §4, contract docs/53 §3). */
public final class SessionDtos {
    public static final int MAX_EXERCISES = 30;
    public static final int MAX_SETS = 30;

    private SessionDtos() {
    }

    /**
     * Shape docs/53 §3. Mở rộng: {@code finishedAt}, {@code discardedAt}, {@code workoutLogId} (khi COMPLETED),
     * {@code version}.
     */
    public record SessionView(UUID id, UUID scheduleId, SessionStatus status, String title, Instant startedAt,
                              Instant pausedAt, int totalPausedSeconds, Instant serverNow, Instant finishedAt,
                              Instant discardedAt, UUID workoutLogId, int version,
                              List<SessionExercise> exercises) {
    }

    public record SessionExercise(UUID exerciseId, String name, String nameVi, int sortOrder, int targetSets,
                                  Integer targetRepsMin, Integer targetRepsMax, Integer targetDurationSeconds,
                                  BigDecimal targetWeightKg, int restSeconds, String note, String movementPattern,
                                  LastPerformance lastPerformance, String thumbnailUrl) {
    }

    public record LastPerformance(LocalDate date, List<PerformedSet> sets) {
    }

    public record PerformedSet(Integer reps, BigDecimal weightKg) {
    }

    /** Client không gửi tổng volume hay PR: backend tự tính. */
    public record FinishRequest(
        @Size(max = 1000, message = "Ghi chú tối đa 1000 ký tự")
        String note,

        @NotEmpty(message = "Cần ít nhất một bài")
        @Size(max = MAX_EXERCISES, message = "Tối đa " + MAX_EXERCISES + " bài mỗi buổi")
        List<@Valid @NotNull(message = "Bài tập không hợp lệ") FinishExercise> exercises
    ) {
    }

    public record FinishExercise(
        @NotNull(message = "Vui lòng chọn bài tập")
        UUID exerciseId,

        @Min(value = 1, message = "Thứ tự bài phải ≥ 1")
        @Max(value = 100, message = "Thứ tự bài tối đa 100")
        Integer sortOrder,

        @Min(value = 0, message = "Thời lượng từ 0 đến 86400 giây")
        @Max(value = 86400, message = "Thời lượng từ 0 đến 86400 giây")
        Integer durationSeconds,

        Boolean completed,

        @NotNull(message = "Thiếu danh sách hiệp")
        @Size(max = MAX_SETS, message = "Tối đa " + MAX_SETS + " hiệp mỗi bài")
        List<@Valid @NotNull(message = "Hiệp không hợp lệ") FinishSet> sets
    ) {
    }

    public record FinishSet(
        @NotNull(message = "Thiếu số thứ tự hiệp")
        @Min(value = 1, message = "Số thứ tự hiệp phải ≥ 1")
        Integer setNumber,

        @Min(value = 0, message = "Số lần từ 0 đến 1000")
        @Max(value = 1000, message = "Số lần từ 0 đến 1000")
        Integer reps,

        @DecimalMin(value = "0", message = "Mức tạ từ 0 đến 999,99 kg")
        @DecimalMax(value = "999.99", message = "Mức tạ từ 0 đến 999,99 kg")
        @Digits(integer = 3, fraction = 2, message = "Mức tạ tối đa 2 chữ số thập phân")
        BigDecimal weightKg,

        @Min(value = 0, message = "Thời lượng từ 0 đến 86400 giây")
        @Max(value = 86400, message = "Thời lượng từ 0 đến 86400 giây")
        Integer durationSeconds,

        @DecimalMin(value = "0", message = "RPE từ 0 đến 10")
        @DecimalMax(value = "10", message = "RPE từ 0 đến 10")
        @Digits(integer = 2, fraction = 1, message = "RPE tối đa 1 chữ số thập phân")
        BigDecimal rpe,

        /** null = true (mặc định DB). Hiệp false được lưu nhưng không tính volume/PR. */
        Boolean completed
    ) {
    }

    public record DiscardRequest(
        @Size(max = 500, message = "Lý do tối đa 500 ký tự")
        String reason
    ) {
    }
}
