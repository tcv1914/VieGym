package com.viegym.backend.workout;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;

/** Buổi tập trực tiếp (API_specs §4, docs/53 §3, D4–D6): vòng đời session, idempotency, finish, PR, lịch sử. */
class WorkoutSessionIntegrationTests extends WorkoutTestSupport {

    /** Giáo án 1 buổi "Buổi A": Goblet squat 3×8–12 (gợi ý 20 kg) + chống đẩy 3×12; trả id buổi. */
    private String dayId(String token) throws Exception {
        Map<String, Object> squat = new LinkedHashMap<>(exercise(GOBLET_SQUAT, 3, 8, 12, 90));
        squat.put("targetWeightKg", 20);
        squat.put("note", "Lưng thẳng");
        return JsonPath.read(createProgram(token, Map.of("name", "Session", "days", List.of(
            day("Buổi A", squat, exercise(PUSH_UP, 3, 12, 60))))), "$.data.days[0].id");
    }

    private void profile(String token, double weightKg) throws Exception {
        postJson(token, "/api/v1/health/profile", """
            {"dateOfBirth":"%s","gender":"MALE","calculationSex":"MALE","heightCm":172.5,"currentWeightKg":%s,
             "activityLevel":"MODERATE","fitnessGoal":"GAIN_MUSCLE","trainingExperience":"INTERMEDIATE"}
            """.formatted(today().minusYears(28), weightKg)).andExpect(status().isCreated());
    }

    private static Map<String, Object> set(int n, Integer reps, Double kg, boolean completed) {
        Map<String, Object> s = WorkoutTestSupport.set(n, reps, kg);
        s.put("completed", completed);
        return s;
    }

    @Test
    void fullLifecycleComputesVolumeDurationKcalAndRecords() throws Exception {
        String token = newUser();
        profile(token, 70);
        String day = dayId(token);
        String scheduleId = id(createSchedule(token, day, today(), null));

        String started = body(start(token, scheduleId, "start-1").andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.status").value("IN_PROGRESS"))
            .andExpect(jsonPath("$.data.scheduleId").value(scheduleId))
            .andExpect(jsonPath("$.data.title").value("Buổi A"))
            .andExpect(jsonPath("$.data.serverNow").value(notNullValue()))
            .andExpect(jsonPath("$.data.totalPausedSeconds").value(0))
            .andExpect(jsonPath("$.data.exercises", hasSize(2)))
            .andExpect(jsonPath("$.data.exercises[0].exerciseId").value(GOBLET_SQUAT))
            .andExpect(jsonPath("$.data.exercises[0].sortOrder").value(1))
            .andExpect(jsonPath("$.data.exercises[0].targetRepsMin").value(8))
            .andExpect(jsonPath("$.data.exercises[0].targetRepsMax").value(12))
            .andExpect(jsonPath("$.data.exercises[0].targetWeightKg").value(20.0))
            .andExpect(jsonPath("$.data.exercises[0].restSeconds").value(90))
            .andExpect(jsonPath("$.data.exercises[0].note").value("Lưng thẳng"))
            .andExpect(jsonPath("$.data.exercises[0].lastPerformance").value(nullValue())));
        String sessionId = id(started);
        // Retry cùng Idempotency-Key trả resource cũ.
        start(token, scheduleId, "start-1").andExpect(status().isCreated()).andExpect(jsonPath("$.data.id").value(sessionId));
        getJson(token, SESSIONS + "/active").andExpect(jsonPath("$.data.id").value(sessionId));

        postJson(token, SESSIONS + "/" + sessionId + "/pause", null).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("PAUSED"))
            .andExpect(jsonPath("$.data.pausedAt").value(notNullValue()));
        postJson(token, SESSIONS + "/" + sessionId + "/pause", null).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"));
        postJson(token, SESSIONS + "/" + sessionId + "/resume", null).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("IN_PROGRESS"))
            .andExpect(jsonPath("$.data.pausedAt").value(nullValue()));
        postJson(token, SESSIONS + "/" + sessionId + "/resume", null).andExpect(status().isConflict());

        // Giả lập buổi đã bắt đầu 60 phút trước, nghỉ tổng 10 phút → thời lượng ≈ 50 phút.
        jdbc.update("update workout_sessions set started_at = now() - interval '60 minutes', "
            + "total_paused_seconds = 600 where id = ?::uuid", sessionId);
        Map<String, Object> request = finishBody(
            done(GOBLET_SQUAT, List.of(set(1, 10, 20.0), set(2, 10, 22.5), set(3, 8, 25.0, false))),
            done(PUSH_UP, List.of(set(1, 12, 0.0), set(2, 10, 0.0))));
        String log = body(finish(token, sessionId, request, "finish-1").andExpect(status().isCreated()));
        String logId = JsonPath.read(log, "$.data.workoutLogId");
        assertThat(((Number) JsonPath.read(log, "$.data.totalVolumeKg")).doubleValue()).isEqualTo(425.0);
        assertThat((Integer) JsonPath.read(log, "$.data.completedSets")).isEqualTo(4);
        assertThat((Integer) JsonPath.read(log, "$.data.plannedSets")).isEqualTo(6);
        assertThat((Integer) JsonPath.read(log, "$.data.durationSeconds")).isBetween(2990, 3010);
        // 5.0 MET × 70 kg × ~0.833 h ≈ 291.7 kcal.
        assertThat(((Number) JsonPath.read(log, "$.data.estimatedCaloriesKcal")).doubleValue()).isBetween(290.5, 292.5);
        assertThat((Boolean) JsonPath.read(log, "$.data.estimated")).isTrue();
        assertThat(((Number) JsonPath.read(log, "$.data.exercises[0].exerciseVolumeKg")).doubleValue()).isEqualTo(425.0);
        assertThat((List<?>) JsonPath.read(log, "$.data.exercises[0].sets")).hasSize(3);
        assertThat((Boolean) JsonPath.read(log, "$.data.exercises[0].sets[2].completed")).isFalse();
        assertThat(((Number) JsonPath.read(log, "$.data.exercises[1].exerciseVolumeKg")).doubleValue()).isEqualTo(0.0);
        // Lần đầu tập: PR với previousValue null; hiệp completed=false (25 kg) không tính; chống đẩy chỉ MAX_REPS.
        assertThat((List<String>) JsonPath.read(log, "$.data.personalRecords[*].type"))
            .containsExactly("MAX_WEIGHT", "MAX_REPS", "MAX_VOLUME", "MAX_REPS");
        assertThat(((List<Number>) JsonPath.read(log, "$.data.personalRecords[*].value")).stream()
            .map(Number::doubleValue).toList())
            .containsExactly(22.5, 10.0, 225.0, 12.0);
        assertThat((List<Object>) JsonPath.read(log, "$.data.personalRecords[*].previousValue"))
            .containsOnlyNulls();

        // Retry finish cùng key → cùng log; không key → 409 kèm workoutLogId.
        finish(token, sessionId, request, "finish-1").andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.workoutLogId").value(logId));
        finish(token, sessionId, request, null).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"))
            .andExpect(jsonPath("$.data.workoutLogId").value(logId));
        getJson(token, SESSIONS + "/active").andExpect(status().isOk()).andExpect(jsonPath("$.data").value(nullValue()));
        getJson(token, SESSIONS + "/" + sessionId).andExpect(jsonPath("$.data.status").value("COMPLETED"))
            .andExpect(jsonPath("$.data.workoutLogId").value(logId));
        getJson(token, SCHEDULES + "/" + scheduleId).andExpect(jsonPath("$.data.status").value("COMPLETED"))
            .andExpect(jsonPath("$.data.workoutLogId").value(logId))
            .andExpect(jsonPath("$.data.completedAt").value(notNullValue()))
            .andExpect(jsonPath("$.data.exercises[0].lastWeightKg").value(22.5));
        getJson(token, LOGS + "/" + logId).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalVolumeKg").value(425.0))
            .andExpect(jsonPath("$.data.personalRecords", hasSize(4)));
        getJson(token, LOGS).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content[0].id").value(logId))
            .andExpect(jsonPath("$.data.content[0].title").value("Buổi A"))
            .andExpect(jsonPath("$.data.content[0].completedSets").value(4))
            .andExpect(jsonPath("$.data.content[0].plannedSets").value(6))
            .andExpect(jsonPath("$.data.content[0].prCount").value(4));
        getJson(token, LOGS + "?sort=name").andExpect(status().isBadRequest());

        // Buổi 2: lastPerformance từ buổi 1 (chỉ hiệp completed); bằng kỷ lục cũ không phải PR, hơn hẳn mới là PR.
        String second = id(createSchedule(token, day, today(), null));
        String s2 = id(body(start(token, second, null).andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.exercises[0].lastPerformance.date").value(today().toString()))
            .andExpect(jsonPath("$.data.exercises[0].lastPerformance.sets", hasSize(2)))
            .andExpect(jsonPath("$.data.exercises[0].lastPerformance.sets[1].weightKg").value(22.5))));
        String log2 = body(finish(token, s2, finishBody(
            done(GOBLET_SQUAT, List.of(set(1, 10, 22.5))),
            done(PUSH_UP, List.of(set(1, 13, 0.0)))), null).andExpect(status().isCreated()));
        assertThat((List<?>) JsonPath.read(log2, "$.data.personalRecords")).hasSize(1);
        assertThat((String) JsonPath.read(log2, "$.data.personalRecords[0].type")).isEqualTo("MAX_REPS");
        assertThat(((Number) JsonPath.read(log2, "$.data.personalRecords[0].value")).doubleValue()).isEqualTo(13.0);
        assertThat(((Number) JsonPath.read(log2, "$.data.personalRecords[0].previousValue")).doubleValue()).isEqualTo(12.0);

        getJson(token, "/api/v1/personal-records").andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalElements").value(4))
            .andExpect(jsonPath("$.data.content[0].exerciseId").value(PUSH_UP))
            .andExpect(jsonPath("$.data.content[0].value").value(13.0))
            .andExpect(jsonPath("$.data.content[0].previousValue").value(12.0));
        getJson(token, "/api/v1/personal-records?type=MAX_WEIGHT&exerciseId=" + GOBLET_SQUAT)
            .andExpect(jsonPath("$.data.totalElements").value(1))
            .andExpect(jsonPath("$.data.content[0].value").value(22.5))
            .andExpect(jsonPath("$.data.content[0].workoutLogId").value(logId));
        getJson(token, "/api/v1/exercises/" + GOBLET_SQUAT + "/progress").andExpect(status().isOk())
            // Hai buổi đều hôm nay (không còn được bắt đầu lịch ngày mai) → 2 điểm.
            .andExpect(jsonPath("$.data.points", hasSize(2)));
    }

    @Test
    void oneActiveSessionPerUser() throws Exception {
        String token = newUser();
        String day = dayId(token);
        String a = id(createSchedule(token, day, today(), null));
        String b = id(createSchedule(token, day, today(), null));
        String sessionA = startSession(token, a);
        start(token, b, null).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("ACTIVE_SESSION_EXISTS"))
            .andExpect(jsonPath("$.data.activeSessionId").value(sessionA));
        // Start lại đúng lịch đang tập trả session cũ; key đã dùng cho lịch khác → 409.
        start(token, a, null).andExpect(status().isCreated()).andExpect(jsonPath("$.data.id").value(sessionA));
        String c = id(createSchedule(token, day, today(), null));
        postJson(token, SESSIONS + "/" + sessionA + "/discard", null).andExpect(status().isOk());
        start(token, c, "k-1").andExpect(status().isCreated());
        start(token, b, "k-1").andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
    }

    @Test
    void concurrentStartsLeaveOneActiveSession() throws Exception {
        String token = newUser();
        String day = dayId(token);
        List<String> schedules = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            schedules.add(id(createSchedule(token, day, today(), null)));
        }
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            List<Future<Integer>> results = new ArrayList<>();
            for (String s : schedules) {
                Callable<Integer> task = () -> start(token, s, null).andReturn().getResponse().getStatus();
                results.add(pool.submit(task));
            }
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> f : results) {
                statuses.add(f.get());
            }
            assertThat(statuses).containsOnly(201, 409);
            assertThat(statuses.stream().filter(x -> x == 201).count()).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void finishValidationUsesFieldPathsAndKeepsSessionOpen() throws Exception {
        String token = newUser();
        String sessionId = startSession(token, id(createSchedule(token, dayId(token), today(), null)));
        String url = SESSIONS + "/" + sessionId + "/finish";

        finish(token, sessionId, finishBody(done(GOBLET_SQUAT, List.of(set(1, 10, 20.0), set(2, 1001, 20.0)))), null)
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
            .andExpect(jsonPath("$.errors[0].field").value("exercises[0].sets[1].reps"));
        Map<String, Object> rpe = set(1, 10, 20.0);
        rpe.put("rpe", 10.5);
        finish(token, sessionId, finishBody(done(GOBLET_SQUAT, List.of(rpe))), null)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors[0].field").value("exercises[0].sets[0].rpe"));
        finish(token, sessionId, finishBody(done(GOBLET_SQUAT, List.of(set(1, 10, 1000.0)))), null)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors[0].field").value("exercises[0].sets[0].weightKg"));
        finish(token, sessionId, Map.of("exercises", List.of()), null).andExpect(status().isBadRequest());

        finish(token, sessionId, finishBody(done(GOBLET_SQUAT, List.of(set(1, 10, 20.0), set(3, 10, 20.0)))), null)
            .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("SESSION_LOG_INVALID"))
            .andExpect(jsonPath("$.errors[0].field").value("exercises[0].sets[1].setNumber"));
        finish(token, sessionId, finishBody(done(GOBLET_SQUAT, List.of(set(1, 10, 20.0))),
            done(GOBLET_SQUAT, List.of(set(1, 10, 20.0)))), null)
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.errors[0].field").value("exercises[1].exerciseId"));
        finish(token, sessionId, finishBody(done("00000000-0000-0000-0000-000000000007", List.of(set(1, 5, 0.0)))),
            null).andExpect(status().isUnprocessableContent());
        jdbc.update("update exercises set is_active = false, visibility = 'HIDDEN' where id = ?::uuid", DEAD_BUG);
        try {
            finish(token, sessionId, finishBody(done(PUSH_UP, List.of(set(1, 10, 0.0))),
                done(DEAD_BUG, List.of(set(1, 10, 0.0)))), null)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errors[0].field").value("exercises[1].exerciseId"));
        } finally {
            jdbc.update("update exercises set is_active = true, visibility = 'PUBLIC' where id = ?::uuid", DEAD_BUG);
        }
        getJson(token, SESSIONS + "/" + sessionId).andExpect(jsonPath("$.data.status").value("IN_PROGRESS"));

        // Bài PUBLIC ngoài kế hoạch được thêm trong buổi; reps 0 / kg null hợp lệ.
        assertThat(url).isNotBlank();
        finish(token, sessionId, finishBody(done(DEAD_BUG, List.of(set(1, 0, null), set(2, 12, null)))), null)
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.exercises[0].exerciseId").value(DEAD_BUG))
            .andExpect(jsonPath("$.data.totalVolumeKg").value(0.0))
            .andExpect(jsonPath("$.data.estimatedCaloriesKcal").value(nullValue()))
            .andExpect(jsonPath("$.data.personalRecords[0].type").value("MAX_REPS"));
    }

    @Test
    void discardCreatesNoLogAndOwnershipIsEnforced() throws Exception {
        String token = newUser();
        String stranger = newUser();
        String scheduleId = id(createSchedule(token, dayId(token), today(), null));
        String sessionId = startSession(token, scheduleId);
        getJson(stranger, SESSIONS + "/" + sessionId).andExpect(status().isNotFound());
        postJson(stranger, SESSIONS + "/" + sessionId + "/pause", null).andExpect(status().isNotFound());
        finish(stranger, sessionId, finishBody(done(PUSH_UP, List.of(set(1, 10, 0.0)))), null)
            .andExpect(status().isNotFound());

        postJson(token, SESSIONS + "/" + sessionId + "/discard", Map.of("reason", "Bắt đầu nhầm buổi"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("DISCARDED"))
            .andExpect(jsonPath("$.data.discardedAt").value(notNullValue()));
        postJson(token, SESSIONS + "/" + sessionId + "/discard", null).andExpect(status().isConflict());
        postJson(token, SESSIONS + "/" + sessionId + "/pause", null).andExpect(status().isConflict());
        finish(token, sessionId, finishBody(done(PUSH_UP, List.of(set(1, 10, 0.0)))), null)
            .andExpect(status().isConflict());
        assertThat(count("select count(*) from workout_logs where workout_session_id = ?::uuid", sessionId)).isZero();
        getJson(token, LOGS).andExpect(jsonPath("$.data.totalElements").value(0));
        getJson(token, LOGS + "/" + sessionId).andExpect(status().isNotFound());
    }

    @Test
    void startRejectsScheduleInFutureButAllowsToday() throws Exception {
        String token = newUser();
        String day = dayId(token);
        String future = id(createSchedule(token, day, today().plusDays(2), null));
        start(token, future, null).andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.code").value("SCHEDULE_IN_FUTURE"));
        assertThat(count("select count(*) from workout_sessions where workout_schedule_id = ?::uuid", future)).isZero();
        String now = id(createSchedule(token, day, today(), null));
        start(token, now, null).andExpect(status().isCreated());
    }

    @Test
    void finishWithoutAnyCompletedSetIsRejectedAndSessionStaysOpen() throws Exception {
        String token = newUser();
        String sessionId = startSession(token, id(createSchedule(token, dayId(token), today(), null)));
        finish(token, sessionId, finishBody(done(PUSH_UP, List.of(set(1, 10, 0.0, false)))), null)
            .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("NO_COMPLETED_SETS"));
        assertThat(count("select count(*) from workout_logs where workout_session_id = ?::uuid", sessionId)).isZero();
        getJson(token, SESSIONS + "/" + sessionId).andExpect(jsonPath("$.data.status").value("IN_PROGRESS"));
        finish(token, sessionId, finishBody(done(PUSH_UP, List.of(set(1, 10, 0.0, true)))), null)
            .andExpect(status().isCreated());
    }

    @Test
    void estimatedOneRepMaxEqualsWeightForSingleRep() throws Exception {
        String token = newUser();
        String sessionId = startSession(token, id(createSchedule(token, dayId(token), today(), null)));
        finish(token, sessionId, finishBody(done(GOBLET_SQUAT, List.of(set(1, 1, 100.0, true)))), null)
            .andExpect(status().isCreated());
        getJson(token, "/api/v1/exercises/" + GOBLET_SQUAT + "/progress").andExpect(status().isOk())
            .andExpect(jsonPath("$.data.points[0].est1RmKg").value(100.0));
    }
}
