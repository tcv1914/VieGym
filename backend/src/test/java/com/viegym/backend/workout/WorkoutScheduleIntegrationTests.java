package com.viegym.backend.workout;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Lịch tập đợt 5 (API_specs §4, docs/53 D1): PLANNED/CANCELLED, sinh lịch theo thứ, chặn khi đang tập. */
class WorkoutScheduleIntegrationTests extends WorkoutTestSupport {

    private String[] days(String token) throws Exception {
        String program = createProgram(token, twoDayProgram("Lịch"));
        return new String[] {JsonPath.read(program, "$.data.days[0].id"), JsonPath.read(program, "$.data.days[1].id"),
            id(program)};
    }

    @Test
    void weekStartIsMonday() {
        assertThat(WorkoutScheduleService.weekStart(LocalDate.of(2026, 12, 20))).isEqualTo(LocalDate.of(2026, 12, 14));
        assertThat(WorkoutScheduleService.weekStart(LocalDate.of(2026, 12, 14))).isEqualTo(LocalDate.of(2026, 12, 14));
    }

    @Test
    void createListAndGet() throws Exception {
        String token = newUser();
        String[] d = days(token);
        LocalDate tomorrow = today().plusDays(1);
        String created = createSchedule(token, d[0], tomorrow, "18:30:00");
        assertThat((String) JsonPath.read(created, "$.data.status")).isEqualTo("PLANNED");
        assertThat((String) JsonPath.read(created, "$.data.title")).isEqualTo("Buổi A");
        assertThat((String) JsonPath.read(created, "$.data.scheduledTime")).isEqualTo("18:30:00");
        assertThat((String) JsonPath.read(created, "$.data.startTime")).isEqualTo("18:30");
        assertThat((String) JsonPath.read(created, "$.data.workoutProgramId")).isEqualTo(d[2]);
        assertThat((List<?>) JsonPath.read(created, "$.data.exercises")).hasSize(2);
        // Tên cũ startTime "HH:mm" vẫn nhận.
        postJson(token, SCHEDULES, Map.of("workoutDayId", d[1], "scheduledDate", tomorrow.toString(),
            "startTime", "07:00", "title", "Kéo sáng")).andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.scheduledTime").value("07:00:00"))
            .andExpect(jsonPath("$.data.title").value("Kéo sáng"));

        getJson(token, SCHEDULES + "?from=" + tomorrow + "&to=" + tomorrow).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.items", hasSize(2)))
            .andExpect(jsonPath("$.data.items[0].scheduledTime").value("07:00:00"))
            .andExpect(jsonPath("$.data.items[1].workoutDay.name").value("Buổi A"))
            .andExpect(jsonPath("$.data.items[1].activeSessionId").value(nullValue()));
        getJson(token, SCHEDULES + "?from=" + tomorrow + "&to=" + tomorrow + "&status=CANCELLED")
            .andExpect(jsonPath("$.data.items", hasSize(0)));
        getJson(token, SCHEDULES + "/" + id(created)).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.activeSession").value(nullValue()))
            .andExpect(jsonPath("$.data.exercises[0].targetRepsMin").value(8));
    }

    @Test
    void manualScheduleNeedsTitle() throws Exception {
        String token = newUser();
        postJson(token, SCHEDULES, Map.of("scheduledDate", today().toString())).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors[0].field").value("title"));
        postJson(token, SCHEDULES, Map.of("scheduledDate", today().toString(), "title", "Chạy bộ"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.workoutDay").value(nullValue()))
            .andExpect(jsonPath("$.data.exercises", hasSize(0)));
    }

    @Test
    void generateRotatesDaysOverSelectedWeekdays() throws Exception {
        String token = newUser();
        String[] d = days(token);
        LocalDate monday = today().with(TemporalAdjusters.next(DayOfWeek.MONDAY));
        String result = body(postJson(token, SCHEDULES + "/generate", Map.of("workoutProgramId", d[2],
            "startDate", monday.toString(), "weeks", 2, "weekdays", List.of(1, 3, 5), "scheduledTime", "18:00"))
            .andExpect(status().isCreated()));
        assertThat((Integer) JsonPath.read(result, "$.data.created")).isEqualTo(6);
        assertThat((List<String>) JsonPath.read(result, "$.data.items[*].title"))
            .containsExactly("Buổi A", "Buổi B", "Buổi A", "Buổi B", "Buổi A", "Buổi B");
        assertThat((List<String>) JsonPath.read(result, "$.data.items[*].scheduledDate")).containsExactly(
            monday.toString(), monday.plusDays(2).toString(), monday.plusDays(4).toString(),
            monday.plusDays(7).toString(), monday.plusDays(9).toString(), monday.plusDays(11).toString());
        postJson(token, SCHEDULES + "/generate", Map.of("workoutProgramId", d[2],
            "startDate", monday.toString(), "weeks", 13, "weekdays", List.of(1))).andExpect(status().isBadRequest());
        postJson(token, SCHEDULES + "/generate", Map.of("workoutProgramId", d[2],
            "startDate", monday.toString(), "weeks", 1, "weekdays", List.of(8))).andExpect(status().isBadRequest());
    }

    @Test
    void invalidRangePastDateAndDailyLimit() throws Exception {
        String token = newUser();
        String[] d = days(token);
        postJson(token, SCHEDULES, Map.of("workoutDayId", d[0], "scheduledDate", today().minusDays(1).toString()))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("scheduledDate"));
        getJson(token, SCHEDULES + "?from=" + today() + "&to=" + today().minusDays(1)).andExpect(status().isBadRequest());
        getJson(token, SCHEDULES + "?from=" + today() + "&to=" + today().plusDays(62)).andExpect(status().isBadRequest());
        getJson(token, SCHEDULES + "?from=" + today()).andExpect(status().isBadRequest());

        LocalDate date = today().plusDays(3);
        String first = id(createSchedule(token, d[0], date, null));
        for (int i = 1; i < WorkoutScheduleService.MAX_PER_DAY; i++) {
            createSchedule(token, d[1], date, null);
        }
        postJson(token, SCHEDULES, Map.of("workoutDayId", d[0], "scheduledDate", date.toString()))
            .andExpect(status().isBadRequest());
        // Lịch đã hủy không tính vào giới hạn.
        call(delete(SCHEDULES + "/" + first), token, null).andExpect(status().isOk());
        createSchedule(token, d[0], date, null);
    }

    @Test
    void rescheduleCancelAndTerminalStates() throws Exception {
        String token = newUser();
        String[] d = days(token);
        String scheduleId = id(createSchedule(token, d[0], today(), null));
        LocalDate later = today().plusDays(5);
        putJson(token, SCHEDULES + "/" + scheduleId, Map.of("scheduledDate", later.toString(),
            "scheduledTime", "06:15", "note", "Sáng sớm")).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.scheduledDate").value(later.toString()))
            .andExpect(jsonPath("$.data.note").value("Sáng sớm"))
            .andExpect(jsonPath("$.data.title").value("Buổi A"));
        putJson(token, SCHEDULES + "/" + scheduleId, Map.of("scheduledDate", later.toString(), "status", "COMPLETED"))
            .andExpect(status().isBadRequest());

        call(delete(SCHEDULES + "/" + scheduleId + "?cancelReason=Ốm"), token, null).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("CANCELLED"))
            .andExpect(jsonPath("$.data.cancelReason").value("Ốm"));
        call(delete(SCHEDULES + "/" + scheduleId), token, null).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"));
        putJson(token, SCHEDULES + "/" + scheduleId, Map.of("scheduledDate", later.toString()))
            .andExpect(status().isConflict());

        // Cũ: PUT status=CANCELLED vẫn hủy được.
        String other = id(createSchedule(token, d[1], today(), null));
        putJson(token, SCHEDULES + "/" + other, Map.of("scheduledDate", today().toString(), "status", "CANCELLED"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("CANCELLED"));
    }

    @Test
    void scheduleWithActiveSessionCannotBeCancelledOrMoved() throws Exception {
        String token = newUser();
        String[] d = days(token);
        String scheduleId = id(createSchedule(token, d[0], today(), null));
        String sessionId = startSession(token, scheduleId);
        getJson(token, SCHEDULES + "/" + scheduleId).andExpect(jsonPath("$.data.activeSession.id").value(sessionId))
            .andExpect(jsonPath("$.data.activeSession.status").value("IN_PROGRESS"));
        getJson(token, SCHEDULES + "?from=" + today() + "&to=" + today())
            .andExpect(jsonPath("$.data.items[0].activeSessionId").value(sessionId));
        call(delete(SCHEDULES + "/" + scheduleId), token, null).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"));
        putJson(token, SCHEDULES + "/" + scheduleId, Map.of("scheduledDate", today().plusDays(1).toString()))
            .andExpect(status().isConflict());
    }

    @Test
    void otherUsersDaysAndSchedulesAreInvisible() throws Exception {
        String owner = newUser();
        String stranger = newUser();
        String[] d = days(owner);
        String scheduleId = id(createSchedule(owner, d[0], today(), null));
        getJson(stranger, SCHEDULES + "/" + scheduleId).andExpect(status().isNotFound());
        putJson(stranger, SCHEDULES + "/" + scheduleId, Map.of("scheduledDate", today().toString()))
            .andExpect(status().isNotFound());
        call(delete(SCHEDULES + "/" + scheduleId), stranger, null).andExpect(status().isNotFound());
        postJson(stranger, SCHEDULES, Map.of("workoutDayId", d[0], "scheduledDate", today().toString()))
            .andExpect(status().isNotFound());
        start(stranger, scheduleId, null).andExpect(status().isNotFound());
        getJson(stranger, SCHEDULES).andExpect(jsonPath("$.data.items", hasSize(0)));
    }
}
