package com.viegym.backend.workout;

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.viegym.backend.TestcontainersConfiguration;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;

/**
 * Cutoff lịch (docs/53 D1): cuối ngày theo timezone user + grace 4 giờ; MISSED materialize lười khi đọc; cancel sau
 * cutoff → 409; session active giữ lịch PLANNED; discard sau cutoff → MISSED, trước cutoff → start lại được.
 */
@Import({TestcontainersConfiguration.class, WorkoutScheduleCutoffIntegrationTests.ClockConfig.class})
class WorkoutScheduleCutoffIntegrationTests extends WorkoutTestSupport {
    @Autowired
    MutableClock clock;

    @AfterEach
    void systemTime() {
        clock.set(null);
    }

    /** {@code hour}:{@code minute} giờ Việt Nam của ngày sau {@code date}. */
    private void nextDayAt(LocalDate date, int hour, int minute) {
        clock.set(date.plusDays(1).atTime(hour, minute).atZone(ZONE).toInstant());
    }

    private String day(String token) throws Exception {
        return JsonPath.read(createProgram(token, twoDayProgram("Cutoff")), "$.data.days[0].id");
    }

    @Test
    void graceUntilFourAmThenMissedAndCancelRejected() throws Exception {
        String token = newUser();
        String dayId = day(token);
        LocalDate d = today();
        String s1 = id(createSchedule(token, dayId, d, null));
        String s2 = id(createSchedule(token, dayId, d, null));

        nextDayAt(d, 3, 59);
        getJson(token, SCHEDULES + "/" + s1).andExpect(jsonPath("$.data.status").value("PLANNED"));

        nextDayAt(d, 4, 0);
        getJson(token, SCHEDULES + "/" + s1).andExpect(jsonPath("$.data.status").value("MISSED"));
        call(delete(SCHEDULES + "/" + s2), token, null).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"));
        getJson(token, SCHEDULES + "/" + s2).andExpect(jsonPath("$.data.status").value("MISSED"));
        start(token, s2, null).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"));
        // Dashboard: lịch MISSED vào mẫu số completion.
        getJson(token, "/api/v1/dashboard?date=" + d).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.workout.completion.scheduledEligible").value(2))
            .andExpect(jsonPath("$.data.workout.completion.completedEligible").value(0));
    }

    @Test
    void activeSessionKeepsPlannedAndDiscardAfterCutoffMisses() throws Exception {
        String token = newUser();
        String dayId = day(token);
        LocalDate d = today();
        String scheduleId = id(createSchedule(token, dayId, d, null));
        String sessionId = startSession(token, scheduleId);

        nextDayAt(d, 5, 0);
        getJson(token, SCHEDULES + "/" + scheduleId).andExpect(jsonPath("$.data.status").value("PLANNED"))
            .andExpect(jsonPath("$.data.activeSession.id").value(sessionId));
        postJson(token, SESSIONS + "/" + sessionId + "/discard", Map.of("reason", "Quên bấm"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("DISCARDED"));
        getJson(token, SCHEDULES + "/" + scheduleId).andExpect(jsonPath("$.data.status").value("MISSED"))
            .andExpect(jsonPath("$.data.activeSession").value(nullValue()));
    }

    @Test
    void finishAfterCutoffStillCompletes() throws Exception {
        String token = newUser();
        String dayId = day(token);
        LocalDate d = today();
        String scheduleId = id(createSchedule(token, dayId, d, null));
        String sessionId = startSession(token, scheduleId);
        nextDayAt(d, 6, 0);
        finish(token, sessionId, finishBody(done(PUSH_UP, java.util.List.of(set(1, 10, 0.0)))), null)
            .andExpect(status().isCreated());
        getJson(token, SCHEDULES + "/" + scheduleId).andExpect(jsonPath("$.data.status").value("COMPLETED"));
    }

    @Test
    void discardBeforeCutoffAllowsRestart() throws Exception {
        String token = newUser();
        String scheduleId = id(createSchedule(token, day(token), today(), null));
        String first = startSession(token, scheduleId);
        postJson(token, SESSIONS + "/" + first + "/discard", null).andExpect(status().isOk());
        getJson(token, SCHEDULES + "/" + scheduleId).andExpect(jsonPath("$.data.status").value("PLANNED"));
        start(token, scheduleId, null).andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.status").value("IN_PROGRESS"));
    }

    /** Đồng hồ hệ thống, hoặc một thời điểm cố định khi đã {@code set}. */
    static class MutableClock extends Clock {
        private volatile Instant fixed;

        void set(Instant instant) {
            fixed = instant;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            MutableClock parent = this;
            return new Clock() {
                @Override
                public ZoneId getZone() {
                    return zone;
                }

                @Override
                public Clock withZone(ZoneId z) {
                    return parent.withZone(z);
                }

                @Override
                public Instant instant() {
                    return parent.instant();
                }
            };
        }

        @Override
        public Instant instant() {
            Instant f = fixed;
            return f != null ? f : Instant.now();
        }
    }

    @TestConfiguration
    static class ClockConfig {
        @Bean
        @Primary
        MutableClock workoutTestClock() {
            return new MutableClock();
        }
    }
}
