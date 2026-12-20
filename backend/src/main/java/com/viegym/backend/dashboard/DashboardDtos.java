package com.viegym.backend.dashboard;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.viegym.backend.weight.WeightLogDtos.Direction;
import com.viegym.backend.workout.entity.ScheduleStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

/** GET /dashboard (API_specs.md dòng 927–968, docs/52 D6). Mọi khối luôn có mặt; thiếu dữ liệu → null/rỗng. */
public final class DashboardDtos {
    private DashboardDtos() {
    }

    public record DashboardView(LocalDate date, Nutrition nutrition, Workout workout, Body body,
                                List<Object> recommendations, List<MissingData> missingData, Instant generatedAt) {
    }

    public enum MissingData {
        HEALTH_PROFILE,
        MEAL_PLAN,
        WORKOUT_SCHEDULE
    }

    public record Macros(BigDecimal caloriesKcal, BigDecimal proteinG, BigDecimal carbsG, BigDecimal fatG) {
    }

    /**
     * Mục tiêu lấy cùng nguồn với nhật ký ngày đó. {@code consumed} = tổng chỉ các món đã tích ăn
     * (món có trong thực đơn nhưng chưa tích không tính); consumed và remaining null khi ngày đó chưa có
     * thực đơn. {@code remaining} = target − consumed (âm = vượt), null khi thiếu một trong hai.
     */
    public record Nutrition(Macros target, Macros consumed, Macros remaining, boolean hasMealPlan) {
    }

    /**
     * {@code today}: lịch của {@code date} (kể cả đã hủy). {@code next}: buổi PLANNED sớm nhất từ hôm nay thực
     * (30 ngày). {@code completion}: cửa sổ 3 ngày kết thúc ở {@code date}.
     */
    public record Workout(List<ScheduleRef> today, ScheduleRef next, Completion completion) {
    }

    public record ScheduleRef(UUID scheduleId, LocalDate scheduledDate,
                              @JsonFormat(pattern = "HH:mm") LocalTime startTime, String name, String programName,
                              ScheduleStatus status, UUID workoutLogId) {
    }

    /**
     * {@code scheduledEligible} = lịch COMPLETED + lịch MISSED (quá cutoff + grace 4 giờ, docs/53 D1);
     * loại CANCELLED và lịch chưa đến hạn. {@code rate} 2 chữ số, null khi mẫu số 0.
     */
    public record Completion(LocalDate windowFrom, LocalDate windowTo, int scheduledEligible, int completedEligible,
                             BigDecimal rate) {
    }

    /** {@code trend}: hướng 30 ngày của weight log, null khi dưới 2 điểm. */
    public record Body(BigDecimal currentWeightKg, BigDecimal bmi, Direction trend) {
    }
}
