package com.viegym.backend.workout.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.viegym.backend.workout.entity.ScheduleStatus;
import com.viegym.backend.workout.entity.SessionStatus;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

/**
 * Request/response của /workout-schedules (API_specs §4 "Workout schedule CRUD", docs/53 D1). Giờ nhận
 * "HH:mm" hoặc "HH:mm:ss"; {@code startTime} là tên cũ của {@code scheduledTime}.
 */
public final class ScheduleDtos {
    public static final int MAX_GENERATE_WEEKS = 12;

    private ScheduleDtos() {
    }

    /** {@code workoutDayId} null = lịch thủ công không gắn buổi (khi đó bắt buộc {@code title}). */
    public record CreateScheduleRequest(
        UUID workoutProgramId,

        UUID workoutDayId,

        @NotNull(message = "Vui lòng chọn ngày")
        LocalDate scheduledDate,

        @JsonAlias("startTime")
        LocalTime scheduledTime,

        @Size(max = 160, message = "Tên buổi tối đa 160 ký tự")
        String title,

        @Size(max = 500, message = "Ghi chú tối đa 500 ký tự")
        String note
    ) {
    }

    /** Sửa lịch PLANNED chưa quá hạn. {@code status=CANCELLED} (cũ) = hủy như DELETE. */
    public record UpdateScheduleRequest(
        @NotNull(message = "Vui lòng chọn ngày")
        LocalDate scheduledDate,

        @JsonAlias("startTime")
        LocalTime scheduledTime,

        @Size(max = 160, message = "Tên buổi tối đa 160 ký tự")
        String title,

        @Size(max = 500, message = "Ghi chú tối đa 500 ký tự")
        String note,

        ScheduleStatus status,

        @Size(max = 500, message = "Lý do tối đa 500 ký tự")
        String cancelReason
    ) {
    }

    /**
     * Mở rộng (MH14): sinh lịch theo thứ trong tuần trong N tuần, xoay vòng các buổi của giáo án theo thứ tự
     * ({@code dayIds} nếu gửi, ngược lại mọi buổi theo dayNumber). {@code weekdays}: ISO 1 = Thứ Hai … 7 = Chủ nhật.
     */
    public record GenerateSchedulesRequest(
        @NotNull(message = "Vui lòng chọn giáo án")
        UUID workoutProgramId,

        @NotNull(message = "Vui lòng chọn ngày bắt đầu")
        LocalDate startDate,

        @NotNull(message = "Vui lòng chọn số tuần")
        @Min(value = 1, message = "Số tuần từ 1 đến " + MAX_GENERATE_WEEKS)
        @Max(value = MAX_GENERATE_WEEKS, message = "Số tuần từ 1 đến " + MAX_GENERATE_WEEKS)
        Integer weeks,

        @NotEmpty(message = "Chọn ít nhất một thứ trong tuần")
        @Size(max = 7, message = "Tối đa 7 thứ")
        List<@NotNull @Min(value = 1, message = "Thứ từ 1 đến 7") @Max(value = 7, message = "Thứ từ 1 đến 7") Integer> weekdays,

        List<@NotNull UUID> dayIds,

        LocalTime scheduledTime
    ) {
    }

    public record ScheduleList(LocalDate from, LocalDate to, List<ScheduleItem> items) {
    }

    public record GenerateResult(int created, List<ScheduleItem> items) {
    }

    /**
     * {@code workoutLogId}: log khi COMPLETED; {@code activeSessionId}: session IN_PROGRESS/PAUSED nếu có.
     * {@code startTime} (HH:mm) là tên cũ của {@code scheduledTime}; {@code workoutDay} null khi lịch không gắn buổi.
     */
    public record ScheduleItem(UUID id, LocalDate scheduledDate,
                               @JsonFormat(pattern = "HH:mm:ss") LocalTime scheduledTime,
                               @JsonFormat(pattern = "HH:mm") LocalTime startTime, String title,
                               ScheduleStatus status, String note, String cancelReason, Instant completedAt,
                               UUID workoutProgramId, UUID workoutDayId, DayRef workoutDay, UUID workoutLogId,
                               UUID activeSessionId) {
    }

    /** {@code archived}: buổi cũ đã gỡ khỏi giáo án nhưng lịch này vẫn tập được. */
    public record DayRef(UUID id, String name, UUID programId, String programName, boolean archived) {
    }

    public record ActiveSessionRef(UUID id, SessionStatus status, Instant startedAt) {
    }

    /** Bài lấy từ buổi hiện tại của giáo án; buổi đang tập dùng snapshot của session (GET /workout-sessions). */
    public record ScheduleDetail(UUID id, LocalDate scheduledDate,
                                 @JsonFormat(pattern = "HH:mm:ss") LocalTime scheduledTime,
                                 @JsonFormat(pattern = "HH:mm") LocalTime startTime, String title,
                                 ScheduleStatus status, String note, String cancelReason, Instant completedAt,
                                 UUID workoutProgramId, UUID workoutDayId, DayRef workoutDay, UUID workoutLogId,
                                 ActiveSessionRef activeSession, List<ProgramDtos.ExerciseItem> exercises) {
    }
}
