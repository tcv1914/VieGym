package com.viegym.backend.progress;

import static org.assertj.core.api.Assertions.assertThat;

import com.viegym.backend.progress.AnalyticsDtos.Range;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/** Kỳ trước của phân tích phải căn theo kỳ, không chỉ lùi theo số ngày. */
class AnalyticsPreviousPeriodTests {

    @Test
    void weekComparesSameWeekdaysOfLastWeek() {
        LocalDate monday = LocalDate.of(2026, 12, 14);
        LocalDate[] prev = AnalyticsService.previousPeriod(Range.WEEK, monday, monday.plusDays(2)); // Thứ Hai..Thứ Tư
        assertThat(prev).containsExactly(LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 9));
    }

    @Test
    void monthComparesSameDayCountFromStartOfPreviousMonth() {
        LocalDate[] prev = AnalyticsService.previousPeriod(Range.MONTH, LocalDate.of(2026, 12, 1),
            LocalDate.of(2026, 12, 20));
        assertThat(prev).containsExactly(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 20));
    }

    @Test
    void monthIsClampedToEndOfShorterPreviousMonth() {
        LocalDate[] prev = AnalyticsService.previousPeriod(Range.MONTH, LocalDate.of(2026, 3, 1),
            LocalDate.of(2026, 3, 31));
        assertThat(prev).containsExactly(LocalDate.of(2026, 2, 1), LocalDate.of(2026, 2, 28));
    }

    @Test
    void quarterIsAdjacentWindowOfSameLength() {
        LocalDate today = LocalDate.of(2026, 12, 20);
        LocalDate from = today.minusDays(89);
        LocalDate[] prev = AnalyticsService.previousPeriod(Range.QUARTER, from, today);
        assertThat(prev).containsExactly(from.minusDays(90), from.minusDays(1));
    }
}
