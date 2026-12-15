package com.viegym.backend.workout.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.viegym.backend.workout.entity.ProgramStatus;
import com.viegym.backend.workout.entity.ProgramType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Request/response của /workout-programs (API_specs.md §4 "Workout program CRUD", docs/53 D2–D3).
 * Trường cũ còn nhận để app cũ không vỡ: {@code templateId}, {@code activate} (POST/PUT), {@code targetReps}
 * (= min = max), {@code id} của buổi/bài (= {@code dayId}/{@code workoutExerciseId}).
 */
public final class ProgramDtos {
    public static final int MAX_DAYS = 7;
    public static final int MAX_EXERCISES_PER_DAY = 15;

    private ProgramDtos() {
    }

    /**
     * POST: {@code name} + {@code days} ({@code status} mặc định ACTIVE theo spec) hoặc {@code templateId} (cũ).
     * PUT: thêm {@code version} (lệch → 409 VERSION_CONFLICT), buổi/bài giữ lại gửi kèm ID để diff-update.
     */
    public record ProgramRequest(
        UUID templateId,

        @Size(max = 160, message = "Tên giáo án tối đa 160 ký tự")
        String name,

        ProgramType programType,

        @Size(max = 1000, message = "Mô tả tối đa 1000 ký tự")
        String description,

        ProgramStatus status,

        Boolean activate,

        Integer version,

        @Size(min = 1, max = MAX_DAYS, message = "Giáo án có từ 1 đến " + MAX_DAYS + " buổi")
        List<@Valid @NotNull(message = "Buổi không hợp lệ") DayRequest> days
    ) {
    }

    public record DayRequest(
        @JsonAlias("id")
        UUID dayId,

        @Min(value = 1, message = "Thứ tự buổi từ 1 đến " + MAX_DAYS)
        @Max(value = MAX_DAYS, message = "Thứ tự buổi từ 1 đến " + MAX_DAYS)
        Integer dayNumber,

        @NotBlank(message = "Vui lòng nhập tên buổi")
        @Size(max = 120, message = "Tên buổi tối đa 120 ký tự")
        String name,

        @Size(max = 1000, message = "Ghi chú tối đa 1000 ký tự")
        String note,

        @NotNull(message = "Buổi cần ít nhất một bài")
        @Size(min = 1, max = MAX_EXERCISES_PER_DAY,
            message = "Mỗi buổi có từ 1 đến " + MAX_EXERCISES_PER_DAY + " bài")
        List<@Valid @NotNull(message = "Bài không hợp lệ") ExerciseRequest> exercises
    ) {
    }

    /** Khoảng giá trị là giới hạn kỹ thuật, không phải khuyến nghị luyện tập. */
    public record ExerciseRequest(
        @JsonAlias("id")
        UUID workoutExerciseId,

        @NotNull(message = "Vui lòng chọn bài tập")
        UUID exerciseId,

        @Min(value = 1, message = "Thứ tự bài từ 1 đến " + MAX_EXERCISES_PER_DAY)
        @Max(value = MAX_EXERCISES_PER_DAY, message = "Thứ tự bài từ 1 đến " + MAX_EXERCISES_PER_DAY)
        Integer sortOrder,

        @NotNull(message = "Vui lòng nhập số hiệp")
        @Min(value = 1, message = "Số hiệp từ 1 đến 10")
        @Max(value = 10, message = "Số hiệp từ 1 đến 10")
        Integer targetSets,

        @Min(value = 1, message = "Số lần từ 1 đến 100")
        @Max(value = 100, message = "Số lần từ 1 đến 100")
        Integer targetRepsMin,

        @Min(value = 1, message = "Số lần từ 1 đến 100")
        @Max(value = 100, message = "Số lần từ 1 đến 100")
        Integer targetRepsMax,

        /** Cũ: một số reps = min = max. */
        @Min(value = 1, message = "Số lần từ 1 đến 100")
        @Max(value = 100, message = "Số lần từ 1 đến 100")
        Integer targetReps,

        @Min(value = 1, message = "Thời lượng từ 1 đến 7200 giây")
        @Max(value = 7200, message = "Thời lượng từ 1 đến 7200 giây")
        Integer targetDurationSeconds,

        @NotNull(message = "Vui lòng nhập thời gian nghỉ")
        @Min(value = 0, message = "Thời gian nghỉ từ 0 đến 600 giây")
        @Max(value = 600, message = "Thời gian nghỉ từ 0 đến 600 giây")
        Integer restSeconds,

        /** Mở rộng (docs/47 B2): null = chưa đặt, 0 = không dùng tạ ngoài. */
        @DecimalMin(value = "0", message = "Mức tạ từ 0 đến 999,99 kg")
        @DecimalMax(value = "999.99", message = "Mức tạ từ 0 đến 999,99 kg")
        @Digits(integer = 3, fraction = 2, message = "Mức tạ tối đa 2 chữ số thập phân")
        BigDecimal targetWeightKg,

        @Size(max = 1000, message = "Ghi chú tối đa 1000 ký tự")
        String note
    ) {
    }

    /** Body tùy chọn của POST /workout-programs/templates/{id}/copy. */
    public record CopyTemplateRequest(
        @Size(max = 160, message = "Tên giáo án tối đa 160 ký tự")
        String name,

        ProgramStatus status
    ) {
    }

    /** {@code isActive} giữ cho app cũ (= status ACTIVE). */
    public record ProgramSummary(UUID id, String name, ProgramType programType, String description,
                                 ProgramStatus status, boolean isTemplate, boolean isActive, int dayCount,
                                 int exerciseCount, UUID sourceTemplateId, Instant updatedAt) {
    }

    /**
     * {@code warnings}: bài đã tồn tại trong giáo án nhưng nay bị ẩn (giữ với {@code hidden=true} để user sửa
     * phần khác, API_specs §4).
     */
    public record ProgramDetail(UUID id, String name, ProgramType programType, String description,
                                ProgramStatus status, boolean isTemplate, boolean isActive, UUID sourceTemplateId,
                                int version, Instant updatedAt, List<DayItem> days, List<Warning> warnings) {
    }

    /** {@code dayOrder} = {@code dayNumber} (tên cũ). */
    public record DayItem(UUID id, UUID dayId, int dayNumber, int dayOrder, String name, String note,
                          List<ExerciseItem> exercises) {
    }

    /**
     * {@code exerciseActive = !hidden}; {@code orderNo} = {@code sortOrder}; {@code targetReps} = min (tên cũ).
     * {@code lastWeightKg} (docs/47 B2) chỉ có ở chi tiết lịch.
     */
    public record ExerciseItem(UUID id, UUID workoutExerciseId, int sortOrder, int orderNo, UUID exerciseId,
                               String exerciseName, String nameVi, String movementPattern, boolean hidden,
                               boolean exerciseActive, String thumbnailUrl, int targetSets, Integer targetRepsMin,
                               Integer targetRepsMax, Integer targetReps, Integer targetDurationSeconds,
                               int restSeconds, BigDecimal targetWeightKg, String note, BigDecimal lastWeightKg) {
    }

    public record Warning(String field, String code, String message) {
    }
}
