package com.viegym.backend.workout.dto;

import java.time.LocalDate;
import java.util.List;

/** Response của GET /workout-calendar (docs/43 §3) và khối streak của dashboard. */
public final class CalendarDtos {
    private CalendarDtos() {
    }

    public record CalendarView(String month, LocalDate from, LocalDate to, LocalDate today, List<CalendarDay> days,
                               CalendarSummary summary, Streak streak) {
    }

    public record CalendarDay(LocalDate date, int logCount, int freeLogCount, int scheduledCount,
                              int completedCount, int cancelledCount) {
    }

    public record CalendarSummary(int workoutDays, int logCount, int freeLogCount, int scheduledCount,
                                  int completedCount, int cancelledCount) {
    }

    /** BR-W16. {@code lastWorkoutDate} null khi chưa có log nào ≤ hôm nay. */
    public record Streak(int current, int longest, LocalDate lastWorkoutDate, boolean activeToday) {
    }
}
