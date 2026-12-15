package com.viegym.backend.progress;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** GET /progress/summary (docs/52 D4, mở rộng có chủ đích cho MH26). Ngày theo timezone user. */
public final class ProgressDtos {
    private ProgressDtos() {
    }

    public record ProgressSummary(Streak streak, List<DayStats> last7Days, Totals weekTotals, Body body) {
    }

    /** Chuỗi ngày có workout log, cùng quy tắc với lịch tháng (BR-W16). */
    public record Streak(int currentDays, int longestDays) {
    }

    /**
     * Một ngày trong 7 ngày gần nhất (tăng dần, ngày cuối là hôm nay). {@code volumeKg} = Σ(kg × reps) các hiệp
     * đã ghi; {@code durationMinutes} = Σ(ended_at − started_at) của log có đủ hai mốc, làm tròn phút.
     */
    public record DayStats(LocalDate date, BigDecimal volumeKg, int durationMinutes, int workouts, boolean isToday) {
    }

    /** Tổng của đúng 7 ngày trong {@code last7Days} (cửa sổ trượt, không phải tuần lịch). */
    public record Totals(BigDecimal volumeKg, int durationMinutes, int workouts) {
    }

    /** Lấy từ health profile; null khi chưa onboarding. */
    public record Body(BigDecimal currentWeightKg, BigDecimal targetWeightKg, BigDecimal bmi) {
    }
}
