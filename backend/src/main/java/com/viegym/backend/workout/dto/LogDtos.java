package com.viegym.backend.workout.dto;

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

/** Request/response của /workout-logs (docs/05 §8, docs/18). */
public final class LogDtos {
    public static final int MAX_EXERCISES = 20;
    public static final int MAX_SETS = 20;

    private LogDtos() {
    }

    /**
     * Không nhận userId, tên bài hay tổng: server lấy từ lịch/thư viện và tự tính.
     * {@code setNo}/{@code orderNo} do server đánh theo thứ tự mảng (BR-W08).
     * {@code scheduleId} null = tập tự do (docs/42 F1): khi đó bắt buộc {@code clientRequestId} và
     * {@code workoutName}; khi có lịch thì ba trường tự do bị bỏ qua.
     */
    public record CreateLogRequest(
        UUID scheduleId,

        UUID clientRequestId,

        /** Kiểm tra độ dài sau khi cắt khoảng trắng ở service. */
        String workoutName,

        /** Mặc định hôm nay theo múi giờ user; từ hôm nay − 30 ngày đến hôm nay. */
        LocalDate workoutDate,

        /** Thời điểm thực tế, có offset hoặc Z; tùy chọn. */
        Instant startedAt,

        Instant endedAt,

        @Size(max = 1000, message = "Ghi chú tối đa 1000 ký tự")
        String note,

        @NotEmpty(message = "Cần ghi ít nhất một bài với một hiệp")
        @Size(max = MAX_EXERCISES, message = "Tối đa " + MAX_EXERCISES + " bài mỗi buổi")
        List<@Valid @NotNull(message = "Bài tập không hợp lệ") LogExerciseRequest> exercises
    ) {
    }

    /**
     * Sửa log (docs/42 F2): thay toàn bộ bài/hiệp. Không đổi ngày tập. {@code workoutName} chỉ áp
     * dụng cho log tự do; null = giữ tên cũ. {@code startedAt}/{@code endedAt}/{@code note} null = xóa.
     */
    public record UpdateLogRequest(
        @NotNull(message = "Thiếu revision của buổi tập đang sửa")
        Integer revision,

        String workoutName,

        Instant startedAt,

        Instant endedAt,

        @Size(max = 1000, message = "Ghi chú tối đa 1000 ký tự")
        String note,

        @NotEmpty(message = "Cần ghi ít nhất một bài với một hiệp")
        @Size(max = MAX_EXERCISES, message = "Tối đa " + MAX_EXERCISES + " bài mỗi buổi")
        List<@Valid @NotNull(message = "Bài tập không hợp lệ") LogExerciseRequest> exercises
    ) {
    }

    public record LogExerciseRequest(
        @NotNull(message = "Vui lòng chọn bài tập")
        UUID exerciseId,

        @NotEmpty(message = "Cần ít nhất một hiệp")
        @Size(max = MAX_SETS, message = "Tối đa " + MAX_SETS + " hiệp mỗi bài")
        List<@Valid @NotNull(message = "Hiệp không hợp lệ") SetRequest> sets
    ) {
    }

    /** Mức tạ bắt buộc: bỏ trống không được hiểu là 0 (0 = không dùng tạ ngoài). */
    public record SetRequest(
        @NotNull(message = "Vui lòng nhập số lần")
        @Min(value = 1, message = "Số lần từ 1 đến 1000")
        @Max(value = 1000, message = "Số lần từ 1 đến 1000")
        Integer reps,

        @NotNull(message = "Vui lòng nhập mức tạ (0 nếu không dùng tạ)")
        @DecimalMin(value = "0", message = "Mức tạ từ 0 đến 999,99 kg")
        @DecimalMax(value = "999.99", message = "Mức tạ từ 0 đến 999,99 kg")
        @Digits(integer = 3, fraction = 2, message = "Mức tạ tối đa 2 chữ số thập phân")
        BigDecimal weightKg
    ) {
    }

    public record SetItem(int setNo, int reps, BigDecimal weightKg) {
    }

    public record LogExerciseItem(int orderNo, UUID exerciseId, String exerciseName, List<SetItem> sets) {
    }

    /** Loại kỷ lục cá nhân (docs/42 F4). */
    public enum RecordType {
        MAX_WEIGHT, EST_1RM, MAX_REPS
    }

    /** Kỷ lục mà log này lập được: {@code value} lớn hơn hẳn {@code previousValue} của các log trước. */
    public record LogRecord(UUID exerciseId, String exerciseName, RecordType type, BigDecimal value,
                            BigDecimal previousValue) {
    }

    /**
     * {@code totalVolumeKg} = Σ reps × weightKg, chỉ tính tạ ngoài: bài không tạ có volume 0
     * nhưng vẫn được tính vào {@code totalReps}. {@code free} = tập tự do ({@code scheduleId} null,
     * {@code programName} null).
     */
    public record LogDetail(UUID id, UUID scheduleId, boolean free, LocalDate workoutDate, String workoutName,
                            String programName, Instant startedAt, Instant endedAt, String note, int revision,
                            Instant createdAt, Instant updatedAt, int exerciseCount, int setCount, int totalReps,
                            BigDecimal totalVolumeKg, List<LogExerciseItem> exercises, List<LogRecord> records) {
    }

    public record LogSummary(UUID id, UUID scheduleId, boolean free, LocalDate workoutDate, String workoutName,
                             String programName, Instant startedAt, Instant endedAt, int revision, Instant updatedAt,
                             int exerciseCount, int setCount, int totalReps, BigDecimal totalVolumeKg) {
    }

    /** Kỷ lục hiện tại, một dòng mỗi (bài, loại); tên bài là tên hiện tại trong thư viện. */
    public record RecordItem(UUID exerciseId, String exerciseName, RecordType type, BigDecimal value,
                             LocalDate achievedOn, UUID workoutLogId) {
    }

    public record RecordList(List<RecordItem> items) {
    }

    /** Một log có bài này. {@code est1RmKg} null nếu không có hiệp có tạ với reps ≤ 12. */
    public record ProgressPoint(LocalDate workoutDate, UUID workoutLogId, BigDecimal maxWeightKg, BigDecimal est1RmKg,
                                BigDecimal volumeKg, int totalReps, int setCount) {
    }

    public record ExerciseProgress(UUID exerciseId, String exerciseName, LocalDate from, LocalDate to,
                                   boolean weighted, List<ProgressPoint> points) {
    }
}
