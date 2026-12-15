package com.viegym.backend.progress;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** GET /progress/analytics (docs/53 D7) và GET /progress/recovery (D8) cho MH28. Mở rộng có chủ đích. */
public final class AnalyticsDtos {
    private AnalyticsDtos() {
    }

    public enum Range {
        WEEK, MONTH, QUARTER
    }

    /**
     * {@code progressiveOverloadPct} = (volume kỳ này − kỳ trước cùng độ dài) / kỳ trước × 100, 1 chữ số; kỳ trước 0
     * → null. {@code volumeSeries}: theo ngày ({@code date}) cho WEEK/MONTH, theo tuần ({@code weekStart}) cho QUARTER.
     */
    public record AnalyticsView(Range range, LocalDate from, LocalDate to, Totals totals, Previous previous,
                                BigDecimal progressiveOverloadPct, Split split, List<SeriesPoint> volumeSeries,
                                Completion completion) {
    }

    public record Totals(BigDecimal volumeKg, int workouts, int durationMinutes, int completedSets) {
    }

    /** Mở rộng: from/to của kỳ trước. */
    public record Previous(BigDecimal volumeKg, LocalDate from, LocalDate to) {
    }

    public record Split(SplitPart PUSH, SplitPart PULL, SplitPart LEGS, SplitPart OTHER) {
    }

    /** {@code pct}: % trên tổng volume kỳ này, 1 chữ số (tổng 0 → 0.0). */
    public record SplitPart(BigDecimal volumeKg, BigDecimal pct) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record SeriesPoint(LocalDate date, LocalDate weekStart, BigDecimal volumeKg) {
    }

    /** {@code rate} = completed / eligible (0–1, 2 chữ số); eligible 0 → null. CANCELLED và lịch chưa tới hạn bị loại. */
    public record Completion(int completed, int eligible, BigDecimal rate) {
    }

    public enum RecoveryStatus {
        RECOVERING, PARTIAL, READY
    }

    /**
     * {@code lastTrainedAt}/{@code hoursSince} null khi chưa tập trong 14 ngày (READY). {@code recoveryPct} =
     * min(100, hoursSince / recoveryHours × 100), làm tròn xuống. Mở rộng: {@code code}.
     */
    public record RecoveryItem(UUID muscleGroupId, String code, String name, Instant lastTrainedAt,
                               Integer hoursSince, int recoveryHours, int recoveryPct, RecoveryStatus status) {
    }
}
