package com.viegym.backend.workout;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

/** v1.1 (docs/42 §6): tập tự do, sửa/xóa log, kỷ lục cá nhân, tiến bộ theo bài. */
class WorkoutLogV11IntegrationTests extends WorkoutTestSupport {
    private static final String LOGS = "/api/v1/workout-logs";
    private static final String SCHEDULES = "/api/v1/workout-schedules";
    private static final String RECORDS = "/api/v1/workout-records";

    private static Map<String, Object> set(int reps, Object kg) {
        return Map.of("reps", reps, "weightKg", kg);
    }

    private static Map<String, Object> ex(String exerciseId, Map<?, ?>... sets) {
        return Map.of("exerciseId", exerciseId, "sets", List.of(sets));
    }

    /** Buổi tự do, mã yêu cầu mới; {@code date} null = mặc định hôm nay. */
    private static Map<String, Object> free(String name, LocalDate date, Map<?, ?>... exercises) {
        Map<String, Object> body = new HashMap<>();
        body.put("clientRequestId", UUID.randomUUID().toString());
        body.put("workoutName", name);
        if (date != null) {
            body.put("workoutDate", date.toString());
        }
        body.put("exercises", List.of(exercises));
        return body;
    }

    private static Map<String, Object> edit(int revision, Map<?, ?>... exercises) {
        Map<String, Object> body = new HashMap<>();
        body.put("revision", revision);
        body.put("exercises", List.of(exercises));
        return body;
    }

    private String createFree(String token, Map<String, Object> body) throws Exception {
        return JsonPath.read(body(postJson(token, LOGS, body).andExpect(status().isCreated())), "$.data.id");
    }

    private ResultActions deleteLog(String token, String logId, Object revision) throws Exception {
        return call(delete(LOGS + "/" + logId + (revision == null ? "" : "?revision=" + revision)), token, null);
    }

    /** Lịch hôm nay của buổi A (Goblet Squat, Chống đẩy), đã ghi một log; trả [scheduleId, logId]. */
    private String[] loggedSchedule(String token) throws Exception {
        String program = createProgram(token, twoDayProgram("Sửa xóa"));
        String dayA = JsonPath.read(program, "$.data.days[0].id");
        String scheduleId = JsonPath.read(createSchedule(token, dayA, today(), null), "$.data.id");
        Map<String, Object> body = new HashMap<>();
        body.put("scheduleId", scheduleId);
        body.put("clientRequestId", UUID.randomUUID().toString());
        body.put("workoutName", "Bị bỏ qua");
        body.put("exercises", List.of(ex(GOBLET_SQUAT, set(10, 20)), ex(PUSH_UP, set(12, 0))));
        String logId = JsonPath.read(body(postJson(token, LOGS, body).andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.free").value(false))
            .andExpect(jsonPath("$.data.workoutName").value("Buổi A"))
            .andExpect(jsonPath("$.data.revision").value(1))), "$.data.id");
        return new String[] {scheduleId, logId};
    }

    private String scheduleStatus(String scheduleId) {
        return jdbc.queryForObject("select status from workout_schedules where id = ?::uuid", String.class,
            scheduleId);
    }

    // ---------- F1: tập tự do ----------

    @Test
    void freeLogIsCreatedWithoutSchedule() throws Exception {
        String token = newUser();
        LocalDate date = today().minusDays(2);
        Map<String, Object> body = free("  Tập tự do  ", date, ex(GOBLET_SQUAT, set(10, 20)), ex(PUSH_UP, set(15, 0)));
        body.put("note", " Chân ");
        String logId = JsonPath.read(body(postJson(token, LOGS, body).andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.scheduleId").doesNotExist())
            .andExpect(jsonPath("$.data.free").value(true))
            .andExpect(jsonPath("$.data.programName").doesNotExist())
            .andExpect(jsonPath("$.data.workoutName").value("Tập tự do"))
            .andExpect(jsonPath("$.data.workoutDate").value(date.toString()))
            .andExpect(jsonPath("$.data.note").value("Chân"))
            .andExpect(jsonPath("$.data.revision").value(1))
            .andExpect(jsonPath("$.data.updatedAt").isNotEmpty())
            .andExpect(jsonPath("$.data.exerciseCount").value(2))
            .andExpect(jsonPath("$.data.totalVolumeKg").value(200.0))
            .andExpect(jsonPath("$.data.records", hasSize(0)))), "$.data.id");

        assertThat(count("select count(*) from workout_logs where id = ?::uuid and client_request_id = ?::uuid",
            logId, body.get("clientRequestId"))).isEqualTo(1);
        getJson(token, SCHEDULES + "?from=" + today().minusDays(7) + "&to=" + today())
            .andExpect(jsonPath("$.data.items", hasSize(0)));
        getJson(token, LOGS).andExpect(jsonPath("$.data.totalElements").value(1))
            .andExpect(jsonPath("$.data.content[0].free").value(true))
            .andExpect(jsonPath("$.data.content[0].revision").value(1))
            .andExpect(jsonPath("$.data.content[0].programName").doesNotExist());
        // Không gửi ngày → hôm nay theo múi giờ user.
        postJson(token, LOGS, free("Hôm nay", null, ex(PUSH_UP, set(10, 0)))).andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.workoutDate").value(today().toString()));
    }

    @Test
    void freeLogValidation() throws Exception {
        String token = newUser();
        Map<String, Object> noRequestId = free("Tự do", null, ex(PUSH_UP, set(10, 0)));
        noRequestId.remove("clientRequestId");
        expectField(postJson(token, LOGS, noRequestId), "clientRequestId");
        expectField(postJson(token, LOGS, free(null, null, ex(PUSH_UP, set(10, 0)))), "workoutName");
        expectField(postJson(token, LOGS, free("   ", null, ex(PUSH_UP, set(10, 0)))), "workoutName");
        expectField(postJson(token, LOGS, free("x".repeat(101), null, ex(PUSH_UP, set(10, 0)))), "workoutName");
        expectField(postJson(token, LOGS, free("Mai", today().plusDays(1), ex(PUSH_UP, set(10, 0)))), "workoutDate");
        expectField(postJson(token, LOGS, free("Cũ", today().minusDays(31), ex(PUSH_UP, set(10, 0)))),
            "workoutDate");
        getJson(token, LOGS).andExpect(jsonPath("$.data.totalElements").value(0));
        // Biên: đúng 30 ngày trước và 100 ký tự (sau khi cắt khoảng trắng) được nhận.
        postJson(token, LOGS, free("  " + "x".repeat(100) + "  ", today().minusDays(30), ex(PUSH_UP, set(10, 0))))
            .andExpect(status().isCreated());
    }

    @Test
    void freeLogResendReturnsExisting() throws Exception {
        String token = newUser();
        Map<String, Object> body = free("Tự do", null, ex(PUSH_UP, set(10, 0)));
        String logId = createFree(token, body);
        Map<String, Object> resend = new HashMap<>(body);
        resend.put("exercises", List.of(ex(PUSH_UP, set(99, 0))));
        postJson(token, LOGS, resend).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("WORKOUT_ALREADY_LOGGED"))
            .andExpect(jsonPath("$.data.workoutLogId").value(logId));
        assertThat(count("select count(*) from workout_logs where client_request_id = ?::uuid",
            body.get("clientRequestId"))).isEqualTo(1);
        // Người khác dùng cùng mã không đụng log này.
        String other = newUser();
        postJson(other, LOGS, body).andExpect(status().isCreated());
    }

    @Test
    void freeLogRejectsInactiveExerciseAndIsPrivate() throws Exception {
        String token = newUser();
        try {
            jdbc.update("update exercises set is_active = false where id = ?::uuid", DEAD_BUG);
            postJson(token, LOGS, free("Tự do", null, ex(PUSH_UP, set(10, 0)), ex(DEAD_BUG, set(10, 0))))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("EXERCISE_INACTIVE"))
                .andExpect(jsonPath("$.errors[?(@.field=='exercises[1].exerciseId')]").isNotEmpty());
        } finally {
            jdbc.update("update exercises set is_active = true where id = ?::uuid", DEAD_BUG);
        }
        String logId = createFree(token, free("Tự do", null, ex(PUSH_UP, set(10, 0))));
        String other = newUser();
        getJson(other, LOGS + "/" + logId).andExpect(status().isNotFound());
        getJson(other, LOGS).andExpect(jsonPath("$.data.totalElements").value(0));
        getJson(other, RECORDS).andExpect(jsonPath("$.data.items", hasSize(0)));
    }

    // ---------- F2: sửa ----------

    @Test
    void updateReplacesContentAndBumpsRevision() throws Exception {
        String token = newUser();
        String[] logged = loggedSchedule(token);
        String logId = logged[1];
        Map<String, Object> body = edit(1, ex(PUSH_UP, set(20, 0), set(18, 0)), ex(LAT_PULLDOWN, set(10, 30)));
        body.put("workoutName", "Không đổi được");
        body.put("note", "Đã sửa");
        putJson(token, LOGS + "/" + logId, body).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.revision").value(2))
            .andExpect(jsonPath("$.data.workoutName").value("Buổi A"))
            .andExpect(jsonPath("$.data.note").value("Đã sửa"))
            .andExpect(jsonPath("$.data.workoutDate").value(today().toString()))
            .andExpect(jsonPath("$.data.exercises", hasSize(2)))
            .andExpect(jsonPath("$.data.exercises[0].exerciseId").value(PUSH_UP))
            .andExpect(jsonPath("$.data.exercises[0].orderNo").value(1))
            .andExpect(jsonPath("$.data.exercises[0].sets[1].setNo").value(2))
            .andExpect(jsonPath("$.data.exercises[1].exerciseId").value(LAT_PULLDOWN))
            .andExpect(jsonPath("$.data.totalReps").value(48))
            .andExpect(jsonPath("$.data.totalVolumeKg").value(300.0));
        assertThat(count("select count(*) from workout_log_exercises where workout_log_id = ?::uuid", logId))
            .isEqualTo(2);
        assertThat(scheduleStatus(logged[0])).isEqualTo("COMPLETED");
        // Log theo lịch: clientRequestId gửi kèm bị bỏ qua.
        assertThat(count("select count(*) from workout_logs where id = ?::uuid and updated_at > created_at "
            + "and client_request_id is null", logId)).isEqualTo(1);

        // Bản cũ (revision 1) → 409, dữ liệu giữ bản đã sửa.
        putJson(token, LOGS + "/" + logId, edit(1, ex(PUSH_UP, set(5, 0)))).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("VERSION_CONFLICT"))
            .andExpect(jsonPath("$.data.currentRevision").value(2));
        getJson(token, LOGS + "/" + logId).andExpect(jsonPath("$.data.totalReps").value(48));
        // Ghi chú null = xóa.
        putJson(token, LOGS + "/" + logId, edit(2, ex(PUSH_UP, set(5, 0)))).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.note").doesNotExist())
            .andExpect(jsonPath("$.data.revision").value(3));
        // Log của người khác → 404; thiếu revision → 400.
        String other = newUser();
        putJson(other, LOGS + "/" + logId, edit(3, ex(PUSH_UP, set(5, 0)))).andExpect(status().isNotFound());
        Map<String, Object> noRevision = new HashMap<>(edit(3, ex(PUSH_UP, set(5, 0))));
        noRevision.remove("revision");
        expectField(putJson(token, LOGS + "/" + logId, noRevision), "revision");
    }

    @Test
    void updateRenamesOnlyFreeLogs() throws Exception {
        String token = newUser();
        String logId = createFree(token, free("Tự do", today().minusDays(1), ex(PUSH_UP, set(10, 0))));
        Map<String, Object> body = edit(1, ex(PUSH_UP, set(12, 0)));
        body.put("workoutName", "  Tay ngực  ");
        putJson(token, LOGS + "/" + logId, body).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.workoutName").value("Tay ngực"))
            .andExpect(jsonPath("$.data.workoutDate").value(today().minusDays(1).toString()))
            .andExpect(jsonPath("$.data.free").value(true));
        // Không gửi tên → giữ tên cũ; tên rỗng → 400.
        putJson(token, LOGS + "/" + logId, edit(2, ex(PUSH_UP, set(12, 0)))).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.workoutName").value("Tay ngực"));
        Map<String, Object> blank = edit(3, ex(PUSH_UP, set(12, 0)));
        blank.put("workoutName", " ");
        expectField(putJson(token, LOGS + "/" + logId, blank), "workoutName");
    }

    @Test
    void updateKeepsHiddenOldExerciseButRejectsNewHiddenOne() throws Exception {
        String token = newUser();
        String logId = createFree(token, free("Tự do", null, ex(GOBLET_SQUAT, set(10, 20))));
        String originalName = jdbc.queryForObject("select name from exercises where id = ?::uuid", String.class,
            GOBLET_SQUAT);
        try {
            jdbc.update("update exercises set is_active = false, name = 'Tên mới' where id = ?::uuid", GOBLET_SQUAT);
            jdbc.update("update exercises set is_active = false where id = ?::uuid", DEAD_BUG);
            putJson(token, LOGS + "/" + logId, edit(1, ex(GOBLET_SQUAT, set(12, 20)), ex(DEAD_BUG, set(10, 0))))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("EXERCISE_INACTIVE"))
                .andExpect(jsonPath("$.errors[?(@.field=='exercises[1].exerciseId')]").isNotEmpty());
            putJson(token, LOGS + "/" + logId, edit(1, ex(PUSH_UP, set(10, 0)), ex(GOBLET_SQUAT, set(12, 20))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.exercises[1].exerciseId").value(GOBLET_SQUAT))
                .andExpect(jsonPath("$.data.exercises[1].exerciseName").value(originalName))
                .andExpect(jsonPath("$.data.exercises[1].orderNo").value(2));
        } finally {
            jdbc.update("update exercises set is_active = true, name = ? where id = ?::uuid", originalName,
                GOBLET_SQUAT);
            jdbc.update("update exercises set is_active = true where id = ?::uuid", DEAD_BUG);
        }
    }

    // ---------- F3: xóa ----------

    @Test
    void deleteReopensScheduleAndAllowsRelog() throws Exception {
        String token = newUser();
        String[] logged = loggedSchedule(token);
        String scheduleId = logged[0];
        String logId = logged[1];

        deleteLog(token, logId, 2).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("VERSION_CONFLICT"))
            .andExpect(jsonPath("$.data.currentRevision").value(1));
        deleteLog(token, logId, null).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors[?(@.field=='revision')]").isNotEmpty());
        String other = newUser();
        deleteLog(other, logId, 1).andExpect(status().isNotFound());
        assertThat(scheduleStatus(scheduleId)).isEqualTo("COMPLETED");

        deleteLog(token, logId, 1).andExpect(status().isNoContent());
        assertThat(count("select count(*) from workout_logs where id = ?::uuid", logId)).isZero();
        assertThat(count("select count(*) from workout_log_exercises where workout_log_id = ?::uuid", logId)).isZero();
        assertThat(scheduleStatus(scheduleId)).isEqualTo("SCHEDULED");
        getJson(token, SCHEDULES + "/" + scheduleId).andExpect(jsonPath("$.data.status").value("SCHEDULED"))
            .andExpect(jsonPath("$.data.workoutLogId").doesNotExist());
        getJson(token, LOGS + "/" + logId).andExpect(status().isNotFound());
        deleteLog(token, logId, 1).andExpect(status().isNotFound());

        Map<String, Object> relog = new HashMap<>();
        relog.put("scheduleId", scheduleId);
        relog.put("exercises", List.of(ex(PUSH_UP, set(10, 0))));
        postJson(token, LOGS, relog).andExpect(status().isCreated());
        assertThat(scheduleStatus(scheduleId)).isEqualTo("COMPLETED");
    }

    @Test
    void deleteFreeLog() throws Exception {
        String token = newUser();
        String logId = createFree(token, free("Tự do", null, ex(PUSH_UP, set(10, 0))));
        deleteLog(token, logId, 1).andExpect(status().isNoContent());
        getJson(token, LOGS).andExpect(jsonPath("$.data.totalElements").value(0));
    }

    // ---------- F4: kỷ lục ----------

    @Test
    void weightRecordsAcrossLogs() throws Exception {
        String token = newUser();
        String first = createFree(token, free("B1", today().minusDays(3), ex(GOBLET_SQUAT, set(10, 20))));
        getJson(token, LOGS + "/" + first).andExpect(jsonPath("$.data.records", hasSize(0)));

        // Nặng hơn: MAX_WEIGHT 22,5 (trước 20) và 1RM 28,50 (trước 26,67).
        String second = JsonPath.read(body(postJson(token, LOGS,
                free("B2", today().minusDays(2), ex(PUSH_UP, set(10, 0)), ex(GOBLET_SQUAT, set(8, 22.5), set(10, 20))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.records", hasSize(2)))
            .andExpect(jsonPath("$.data.records[0].exerciseId").value(GOBLET_SQUAT))
            .andExpect(jsonPath("$.data.records[0].type").value("MAX_WEIGHT"))
            .andExpect(jsonPath("$.data.records[0].value").value(22.5))
            .andExpect(jsonPath("$.data.records[0].previousValue").value(20.0))
            .andExpect(jsonPath("$.data.records[1].type").value("EST_1RM"))
            .andExpect(jsonPath("$.data.records[1].value").value(28.5))
            .andExpect(jsonPath("$.data.records[1].previousValue").value(26.67))), "$.data.id");

        // Hòa không phải kỷ lục.
        String third = JsonPath.read(body(postJson(token, LOGS,
                free("B3", today().minusDays(1), ex(GOBLET_SQUAT, set(8, 22.5))))
            .andExpect(jsonPath("$.data.records", hasSize(0)))), "$.data.id");

        // Danh sách: hòa lấy log sớm nhất.
        getJson(token, RECORDS).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.items[?(@.exerciseId == '" + GOBLET_SQUAT + "' && @.type == 'MAX_WEIGHT')].value")
                .value(22.5))
            .andExpect(jsonPath("$.data.items[?(@.exerciseId == '" + GOBLET_SQUAT + "' && @.type == 'MAX_WEIGHT')]"
                + ".workoutLogId").value(second))
            .andExpect(jsonPath("$.data.items[?(@.exerciseId == '" + GOBLET_SQUAT + "' && @.type == 'MAX_WEIGHT')]"
                + ".achievedOn").value(today().minusDays(2).toString()));

        // Xóa buổi kỷ lục: danh sách quay về giá trị còn lại.
        deleteLog(token, second, 1).andExpect(status().isNoContent());
        getJson(token, RECORDS)
            .andExpect(jsonPath("$.data.items[?(@.exerciseId == '" + GOBLET_SQUAT + "' && @.type == 'MAX_WEIGHT')]"
                + ".workoutLogId").value(third));
        getJson(token, LOGS + "/" + third).andExpect(jsonPath("$.data.records[0].type").value("MAX_WEIGHT"))
            .andExpect(jsonPath("$.data.records[0].previousValue").value(20.0));
        deleteLog(token, third, 1).andExpect(status().isNoContent());
        getJson(token, RECORDS)
            .andExpect(jsonPath("$.data.items", hasSize(2)))
            .andExpect(jsonPath("$.data.items[0].type").value("MAX_WEIGHT"))
            .andExpect(jsonPath("$.data.items[0].value").value(20.0))
            .andExpect(jsonPath("$.data.items[0].workoutLogId").value(first))
            .andExpect(jsonPath("$.data.items[1].type").value("EST_1RM"))
            .andExpect(jsonPath("$.data.items[1].value").value(26.67));
    }

    @Test
    void estimatedOneRepMaxIgnoresHighReps() throws Exception {
        String token = newUser();
        createFree(token, free("B1", today().minusDays(2), ex(GOBLET_SQUAT, set(10, 20))));
        // 25 kg × 15: Epley sẽ ra 37,5 nếu tính, nhưng reps > 12 bị bỏ qua.
        postJson(token, LOGS, free("B2", today().minusDays(1), ex(GOBLET_SQUAT, set(15, 25))))
            .andExpect(jsonPath("$.data.records", hasSize(1)))
            .andExpect(jsonPath("$.data.records[0].type").value("MAX_WEIGHT"));
        getJson(token, RECORDS)
            .andExpect(jsonPath("$.data.items[?(@.type == 'EST_1RM')].value").value(26.67))
            .andExpect(jsonPath("$.data.items[?(@.type == 'MAX_WEIGHT')].value").value(25.0));
    }

    @Test
    void bodyweightExerciseTracksMaxReps() throws Exception {
        String token = newUser();
        createFree(token, free("B1", today().minusDays(3), ex(PUSH_UP, set(12, 0), set(10, 0))));
        String second = JsonPath.read(body(postJson(token, LOGS,
                free("B2", today().minusDays(2), ex(PUSH_UP, set(15, 0))))
            .andExpect(jsonPath("$.data.records", hasSize(1)))
            .andExpect(jsonPath("$.data.records[0].type").value("MAX_REPS"))
            .andExpect(jsonPath("$.data.records[0].value").value(15))
            .andExpect(jsonPath("$.data.records[0].previousValue").value(12))), "$.data.id");
        // Log có hiệp đeo tạ không tính vào MAX_REPS.
        postJson(token, LOGS, free("B3", today().minusDays(1), ex(PUSH_UP, set(30, 0), set(5, 10))))
            .andExpect(jsonPath("$.data.records", hasSize(0)));
        getJson(token, RECORDS)
            .andExpect(jsonPath("$.data.items[?(@.type == 'MAX_REPS')].value").value(15))
            .andExpect(jsonPath("$.data.items[?(@.type == 'MAX_REPS')].workoutLogId").value(second));
    }

    // ---------- F5: tiến bộ ----------

    @Test
    void progressDefaultsToNinetyDays() throws Exception {
        String token = newUser();
        String old = createFree(token, free("Cũ", today().minusDays(5), ex(GOBLET_SQUAT, set(10, 20))));
        // Ngoài 90 ngày mặc định.
        jdbc.update("update workout_logs set workout_date = ? where id = ?::uuid", today().minusDays(90),
            UUID.fromString(old));
        String a = createFree(token, free("A", today().minusDays(4), ex(GOBLET_SQUAT, set(10, 20), set(15, 22.5))));
        String b = createFree(token, free("B", today().minusDays(1), ex(PUSH_UP, set(10, 0)),
            ex(GOBLET_SQUAT, set(8, 25))));
        // Người khác tập cùng bài không lộ vào đây.
        String other = newUser();
        createFree(other, free("Khác", today(), ex(GOBLET_SQUAT, set(5, 100))));

        String path = "/api/v1/exercises/" + GOBLET_SQUAT + "/progress";
        getJson(token, path).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.exerciseId").value(GOBLET_SQUAT))
            .andExpect(jsonPath("$.data.exerciseName").isNotEmpty())
            .andExpect(jsonPath("$.data.from").value(today().minusDays(89).toString()))
            .andExpect(jsonPath("$.data.to").value(today().toString()))
            .andExpect(jsonPath("$.data.weighted").value(true))
            .andExpect(jsonPath("$.data.points", hasSize(2)))
            .andExpect(jsonPath("$.data.points[0].workoutLogId").value(a))
            .andExpect(jsonPath("$.data.points[0].maxWeightKg").value(22.5))
            .andExpect(jsonPath("$.data.points[0].est1RmKg").value(26.67))
            .andExpect(jsonPath("$.data.points[0].volumeKg").value(537.5))
            .andExpect(jsonPath("$.data.points[0].totalReps").value(25))
            .andExpect(jsonPath("$.data.points[0].setCount").value(2))
            .andExpect(jsonPath("$.data.points[1].workoutLogId").value(b))
            .andExpect(jsonPath("$.data.points[1].est1RmKg").value(31.67));
        getJson(token, path + "?from=" + today().minusDays(90) + "&to=" + today().minusDays(90))
            .andExpect(jsonPath("$.data.points", hasSize(1)))
            .andExpect(jsonPath("$.data.points[0].workoutLogId").value(old));
        // Bài không tạ: weighted false, không có 1RM.
        getJson(token, "/api/v1/exercises/" + PUSH_UP + "/progress")
            .andExpect(jsonPath("$.data.weighted").value(false))
            .andExpect(jsonPath("$.data.points[0].maxWeightKg").value(0.0))
            .andExpect(jsonPath("$.data.points[0].est1RmKg").doesNotExist());
    }

    @Test
    void progressValidation() throws Exception {
        String token = newUser();
        String path = "/api/v1/exercises/" + GOBLET_SQUAT + "/progress";
        getJson(token, path + "?from=" + today().minusDays(366) + "&to=" + today())
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[?(@.field=='to')]").isNotEmpty());
        getJson(token, path + "?from=" + today() + "&to=" + today().minusDays(1)).andExpect(status().isBadRequest());
        getJson(token, path + "?from=" + today().minusDays(365) + "&to=" + today()).andExpect(status().isOk());
        getJson(token, "/api/v1/exercises/00000000-0000-4000-8000-000000000000/progress")
            .andExpect(status().isNotFound());
        try {
            jdbc.update("update exercises set is_active = false where id = ?::uuid", DEAD_BUG);
            getJson(token, "/api/v1/exercises/" + DEAD_BUG + "/progress").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.points", hasSize(0)));
        } finally {
            jdbc.update("update exercises set is_active = true where id = ?::uuid", DEAD_BUG);
        }
    }

    // ---------- Đồng thời ----------

    @Test
    void concurrentDeleteAndUpdate() throws Exception {
        for (int i = 0; i < 3; i++) {
            String token = newUser();
            String[] logged = loggedSchedule(token);
            String logId = logged[1];
            List<Integer> statuses = race(
                () -> deleteLog(token, logId, 1).andReturn().getResponse().getStatus(),
                () -> putJson(token, LOGS + "/" + logId, edit(1, ex(PUSH_UP, set(5, 0))))
                    .andReturn().getResponse().getStatus());
            assertThat(statuses).doesNotContain(500);
            if (statuses.get(0) == 204) {
                assertThat(statuses.get(1)).isEqualTo(404);
                assertThat(scheduleStatus(logged[0])).isEqualTo("SCHEDULED");
            } else {
                assertThat(statuses).containsExactly(409, 200);
                assertThat(scheduleStatus(logged[0])).isEqualTo("COMPLETED");
            }
        }
    }

    private static void expectField(ResultActions result, String field) throws Exception {
        result.andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
            .andExpect(jsonPath("$.errors[?(@.field=='" + field + "')]").isNotEmpty());
    }

    @SafeVarargs
    private static List<Integer> race(Callable<Integer>... tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.length);
        try {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<Integer>> futures = new ArrayList<>();
            for (Callable<Integer> task : tasks) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return task.call();
                }));
            }
            start.countDown();
            List<Integer> result = new ArrayList<>();
            for (Future<Integer> f : futures) {
                result.add(f.get());
            }
            return result;
        } finally {
            pool.shutdownNow();
        }
    }
}
