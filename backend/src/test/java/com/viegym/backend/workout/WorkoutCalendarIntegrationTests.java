package com.viegym.backend.workout;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

/** v1.2 (docs/43 §6): lịch tháng (BR-W15) và chuỗi ngày tập (BR-W16). */
class WorkoutCalendarIntegrationTests extends WorkoutTestSupport {
    private static final String LOGS = "/api/v1/workout-logs";
    private static final String SCHEDULES = "/api/v1/workout-schedules";
    private static final String CALENDAR = "/api/v1/workout-calendar";
    private static final String DASHBOARD = "/api/v1/dashboard";

    private String freeLog(String token, LocalDate date) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("clientRequestId", UUID.randomUUID().toString());
        body.put("workoutName", "Tự do");
        body.put("workoutDate", date.toString());
        body.put("exercises", List.of(Map.of("exerciseId", PUSH_UP, "sets", List.of(Map.of("reps", 10, "weightKg", 0)))));
        return JsonPath.read(body(postJson(token, LOGS, body).andExpect(status().isCreated())), "$.data.id");
    }

    private String logForSchedule(String token, String scheduleId) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("scheduleId", scheduleId);
        body.put("clientRequestId", UUID.randomUUID().toString());
        body.put("exercises", List.of(Map.of("exerciseId", GOBLET_SQUAT,
            "sets", List.of(Map.of("reps", 10, "weightKg", 20)))));
        return JsonPath.read(body(postJson(token, LOGS, body).andExpect(status().isCreated())), "$.data.id");
    }

    private ResultActions deleteLog(String token, String logId) throws Exception {
        return call(delete(LOGS + "/" + logId + "?revision=1"), token, null);
    }

    private String[] dayIds(String token) throws Exception {
        String program = createProgram(token, twoDayProgram("Lịch tháng"));
        return new String[] {JsonPath.read(program, "$.data.days[0].id"), JsonPath.read(program, "$.data.days[1].id")};
    }

    private void cancel(String token, String scheduleId, LocalDate date) throws Exception {
        call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(SCHEDULES + "/" + scheduleId),
            token, Map.of("scheduledDate", date.toString(), "status", "CANCELLED")).andExpect(status().isOk());
    }

    private ResultActions calendar(String token, String month) throws Exception {
        return getJson(token, month == null ? CALENDAR : CALENDAR + "?month=" + month);
    }

    // ---------- BR-W15 ----------

    @Test
    void requiresAuthentication() throws Exception {
        mvc.perform(get(CALENDAR)).andExpect(status().isUnauthorized());
    }

    @Test
    void defaultsToCurrentMonthAndEmptyMonthHasNoDays() throws Exception {
        String token = newUser();
        YearMonth ym = YearMonth.from(today());
        calendar(token, null).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.month").value(ym.toString()))
            .andExpect(jsonPath("$.data.from").value(ym.atDay(1).toString()))
            .andExpect(jsonPath("$.data.to").value(ym.atEndOfMonth().toString()))
            .andExpect(jsonPath("$.data.today").value(today().toString()))
            .andExpect(jsonPath("$.data.days", hasSize(0)))
            .andExpect(jsonPath("$.data.summary.workoutDays").value(0))
            .andExpect(jsonPath("$.data.summary.logCount").value(0))
            .andExpect(jsonPath("$.data.summary.scheduledCount").value(0))
            .andExpect(jsonPath("$.data.streak.current").value(0));
        calendar(token, "2024-02").andExpect(jsonPath("$.data.from").value("2024-02-01"))
            .andExpect(jsonPath("$.data.to").value("2024-02-29"));
    }

    @Test
    void invalidMonthIsRejected() throws Exception {
        String token = newUser();
        for (String bad : new String[] {"2026-13", "2026-00", "2026-1", "1999-12", "2100-01", "abc", "2026-11-01", "202611"}) {
            calendar(token, bad).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[?(@.field=='month')]").isNotEmpty());
        }
        calendar(token, "2000-01").andExpect(status().isOk());
        calendar(token, "2099-12").andExpect(status().isOk());
    }

    @Test
    void countsLogsAndSchedulesPerDay() throws Exception {
        String token = newUser();
        String[] days = dayIds(token);
        LocalDate today = today();
        String completedSchedule = JsonPath.read(createSchedule(token, days[0], today, null), "$.data.id");
        createSchedule(token, days[1], today, null); // còn chờ
        String cancelledSchedule = JsonPath.read(createSchedule(token, days[1], today, null), "$.data.id");
        cancel(token, cancelledSchedule, today);
        String scheduledLog = logForSchedule(token, completedSchedule);
        freeLog(token, today);

        calendar(token, YearMonth.from(today).toString()).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.days", hasSize(1)))
            .andExpect(jsonPath("$.data.days[0].date").value(today.toString()))
            .andExpect(jsonPath("$.data.days[0].logCount").value(2))
            .andExpect(jsonPath("$.data.days[0].freeLogCount").value(1))
            .andExpect(jsonPath("$.data.days[0].scheduledCount").value(1))
            .andExpect(jsonPath("$.data.days[0].completedCount").value(1))
            .andExpect(jsonPath("$.data.days[0].cancelledCount").value(1))
            .andExpect(jsonPath("$.data.summary.workoutDays").value(1))
            .andExpect(jsonPath("$.data.summary.logCount").value(2))
            .andExpect(jsonPath("$.data.summary.freeLogCount").value(1))
            .andExpect(jsonPath("$.data.summary.scheduledCount").value(1))
            .andExpect(jsonPath("$.data.summary.completedCount").value(1))
            .andExpect(jsonPath("$.data.summary.cancelledCount").value(1));

        // Xóa log theo lịch: log giảm, lịch COMPLETED về SCHEDULED.
        deleteLog(token, scheduledLog).andExpect(status().isNoContent());
        calendar(token, YearMonth.from(today).toString())
            .andExpect(jsonPath("$.data.days[0].logCount").value(1))
            .andExpect(jsonPath("$.data.days[0].freeLogCount").value(1))
            .andExpect(jsonPath("$.data.days[0].scheduledCount").value(2))
            .andExpect(jsonPath("$.data.days[0].completedCount").value(0))
            .andExpect(jsonPath("$.data.days[0].cancelledCount").value(1))
            .andExpect(jsonPath("$.data.summary.logCount").value(1));
    }

    @Test
    void futureScheduleMonthIsSortedAndOmitsEmptyDays() throws Exception {
        String token = newUser();
        String[] days = dayIds(token);
        LocalDate d10 = LocalDate.of(2031, 3, 10);
        LocalDate d02 = LocalDate.of(2031, 3, 2);
        createSchedule(token, days[0], d10, "07:00");
        String cancelled = JsonPath.read(createSchedule(token, days[1], d02, null), "$.data.id");
        cancel(token, cancelled, d02);
        createSchedule(token, days[1], LocalDate.of(2031, 4, 1), null); // tháng khác, không lọt vào

        calendar(token, "2031-03").andExpect(status().isOk())
            .andExpect(jsonPath("$.data.month").value("2031-03"))
            .andExpect(jsonPath("$.data.to").value("2031-03-31"))
            .andExpect(jsonPath("$.data.days", hasSize(2)))
            .andExpect(jsonPath("$.data.days[0].date").value("2031-03-02"))
            .andExpect(jsonPath("$.data.days[0].cancelledCount").value(1))
            .andExpect(jsonPath("$.data.days[0].scheduledCount").value(0))
            .andExpect(jsonPath("$.data.days[0].logCount").value(0))
            .andExpect(jsonPath("$.data.days[1].date").value("2031-03-10"))
            .andExpect(jsonPath("$.data.days[1].scheduledCount").value(1))
            .andExpect(jsonPath("$.data.summary.workoutDays").value(0))
            .andExpect(jsonPath("$.data.summary.scheduledCount").value(1))
            .andExpect(jsonPath("$.data.summary.cancelledCount").value(1));
    }

    @Test
    void otherUsersDataDoesNotLeak() throws Exception {
        String token = newUser();
        String other = newUser();
        String[] days = dayIds(other);
        createSchedule(other, days[0], today(), null);
        freeLog(other, today());
        calendar(token, YearMonth.from(today()).toString()).andExpect(jsonPath("$.data.days", hasSize(0)))
            .andExpect(jsonPath("$.data.summary.logCount").value(0))
            .andExpect(jsonPath("$.data.streak.longest").value(0));
        calendar(other, YearMonth.from(today()).toString()).andExpect(jsonPath("$.data.days", hasSize(1)));
    }

    // ---------- BR-W16 ----------

    @Test
    void streakWithoutLogsIsEmpty() throws Exception {
        String token = newUser();
        calendar(token, null)
            .andExpect(jsonPath("$.data.streak.current").value(0))
            .andExpect(jsonPath("$.data.streak.longest").value(0))
            .andExpect(jsonPath("$.data.streak.lastWorkoutDate").doesNotExist())
            .andExpect(jsonPath("$.data.streak.activeToday").value(false));
        getJson(token, DASHBOARD)
            .andExpect(jsonPath("$.data.training.streak.current").value(0))
            .andExpect(jsonPath("$.data.training.streak.longest").value(0))
            .andExpect(jsonPath("$.data.training.streak.lastWorkoutDate").doesNotExist())
            .andExpect(jsonPath("$.data.training.streak.activeToday").value(false));
    }

    @Test
    void streakTodayAndYesterday() throws Exception {
        String token = newUser();
        freeLog(token, today());
        freeLog(token, today().minusDays(1));
        calendar(token, null)
            .andExpect(jsonPath("$.data.streak.current").value(2))
            .andExpect(jsonPath("$.data.streak.longest").value(2))
            .andExpect(jsonPath("$.data.streak.lastWorkoutDate").value(today().toString()))
            .andExpect(jsonPath("$.data.streak.activeToday").value(true));
    }

    @Test
    void streakKeptAliveUntilEndOfToday() throws Exception {
        String token = newUser();
        freeLog(token, today().minusDays(1));
        freeLog(token, today().minusDays(2));
        calendar(token, null)
            .andExpect(jsonPath("$.data.streak.current").value(2))
            .andExpect(jsonPath("$.data.streak.longest").value(2))
            .andExpect(jsonPath("$.data.streak.lastWorkoutDate").value(today().minusDays(1).toString()))
            .andExpect(jsonPath("$.data.streak.activeToday").value(false));
    }

    @Test
    void streakBrokenWhenLastWorkoutTwoDaysAgo() throws Exception {
        String token = newUser();
        freeLog(token, today().minusDays(2));
        freeLog(token, today().minusDays(3));
        freeLog(token, today().minusDays(4));
        calendar(token, null)
            .andExpect(jsonPath("$.data.streak.current").value(0))
            .andExpect(jsonPath("$.data.streak.longest").value(3))
            .andExpect(jsonPath("$.data.streak.lastWorkoutDate").value(today().minusDays(2).toString()))
            .andExpect(jsonPath("$.data.streak.activeToday").value(false));
    }

    @Test
    void longestKeepsOlderRunAndSameDayCountsOnce() throws Exception {
        String token = newUser();
        // Dãy cũ 3 ngày (-10..-8), dãy hiện tại 2 ngày (-1, hôm nay) với hai log cùng ngày hôm nay.
        for (int i = 8; i <= 10; i++) {
            freeLog(token, today().minusDays(i));
        }
        freeLog(token, today().minusDays(1));
        freeLog(token, today());
        freeLog(token, today());
        calendar(token, null)
            .andExpect(jsonPath("$.data.streak.current").value(2))
            .andExpect(jsonPath("$.data.streak.longest").value(3))
            .andExpect(jsonPath("$.data.streak.activeToday").value(true));
    }

    @Test
    void deletingMiddleLogBreaksStreak() throws Exception {
        String token = newUser();
        freeLog(token, today());
        String middle = freeLog(token, today().minusDays(1));
        freeLog(token, today().minusDays(2));
        calendar(token, null).andExpect(jsonPath("$.data.streak.current").value(3));
        deleteLog(token, middle).andExpect(status().isNoContent());
        calendar(token, null)
            .andExpect(jsonPath("$.data.streak.current").value(1))
            .andExpect(jsonPath("$.data.streak.longest").value(1))
            .andExpect(jsonPath("$.data.streak.activeToday").value(true));
    }

    @Test
    void dashboardStreakMatchesCalendarAndIgnoresDashboardDate() throws Exception {
        String token = newUser();
        freeLog(token, today());
        freeLog(token, today().minusDays(1));
        freeLog(token, today().minusDays(2));
        getJson(token, DASHBOARD)
            .andExpect(jsonPath("$.data.training.streak.current").value(3))
            .andExpect(jsonPath("$.data.training.streak.longest").value(3))
            .andExpect(jsonPath("$.data.training.streak.lastWorkoutDate").value(today().toString()))
            .andExpect(jsonPath("$.data.training.streak.activeToday").value(true));
        // Xem dashboard của một ngày khác: chuỗi vẫn tính theo hôm nay thực.
        getJson(token, DASHBOARD + "?date=" + today().minusDays(40))
            .andExpect(jsonPath("$.data.training.streak.current").value(3))
            .andExpect(jsonPath("$.data.training.streak.activeToday").value(true));
    }
}
