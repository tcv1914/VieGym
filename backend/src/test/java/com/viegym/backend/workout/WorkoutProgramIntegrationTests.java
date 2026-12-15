package com.viegym.backend.workout;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;

/** W01–W06, W12 trong plan/huong-dan-ngay-7.md §8, trên PostgreSQL thật. */
class WorkoutProgramIntegrationTests extends WorkoutTestSupport {
    private static final String BASE = "/api/v1/workout-programs";

    // W01
    @Test
    void customProgramKeepsOrderAndValues() throws Exception {
        String token = newUser();
        String created = createProgram(token, twoDayProgram("Giáo án của tôi"));
        String id = JsonPath.read(created, "$.data.id");

        getJson(token, BASE + "/" + id).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.name").value("Giáo án của tôi"))
            .andExpect(jsonPath("$.data.isTemplate").value(false))
            .andExpect(jsonPath("$.data.isActive").value(false))
            .andExpect(jsonPath("$.data.version").value(0))
            .andExpect(jsonPath("$.data.days[*].name", contains("Buổi A", "Buổi B")))
            .andExpect(jsonPath("$.data.days[*].dayOrder", contains(1, 2)))
            .andExpect(jsonPath("$.data.days[0].exercises[*].exerciseId", contains(GOBLET_SQUAT, PUSH_UP)))
            .andExpect(jsonPath("$.data.days[0].exercises[*].orderNo", contains(1, 2)))
            .andExpect(jsonPath("$.data.days[0].exercises[1].exerciseName").value("Hít đất (Push-up)"))
            .andExpect(jsonPath("$.data.days[0].exercises[1].exerciseActive").value(true))
            .andExpect(jsonPath("$.data.days[1].exercises[0].targetSets").value(4))
            .andExpect(jsonPath("$.data.days[1].exercises[0].targetReps").value(8))
            .andExpect(jsonPath("$.data.days[1].exercises[0].restSeconds").value(120));

        getJson(token, BASE).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.items", hasSize(1)))
            .andExpect(jsonPath("$.data.items[0].id").value(id))
            .andExpect(jsonPath("$.data.items[0].dayCount").value(2));
    }

    // W02 — chọn mẫu = sao chép; sửa bản sao không đổi mẫu; mẫu không sửa được.
    @Test
    void templateCopyIsIndependent() throws Exception {
        String token = newUser();
        // Test khác có thể thêm mẫu kiểm thử: chỉ khẳng định hai mẫu seed có mặt.
        String templates = body(getJson(token, BASE + "?scope=templates").andExpect(status().isOk()));
        assertThat(JsonPath.<List<String>>read(templates, "$.data.items[*].id"))
            .contains(FULL_BODY_TEMPLATE, UPPER_LOWER_TEMPLATE);
        assertThat(JsonPath.<List<Boolean>>read(templates, "$.data.items[*].isTemplate")).containsOnly(true);
        assertThat(JsonPath.<List<Integer>>read(templates,
            "$.data.items[?(@.id == '" + FULL_BODY_TEMPLATE + "')].dayCount")).containsExactly(3);
        String templateBefore = body(getJson(token, BASE + "/" + FULL_BODY_TEMPLATE).andExpect(status().isOk()));

        String copy = createProgram(token, Map.of("templateId", FULL_BODY_TEMPLATE, "activate", true));
        String copyId = JsonPath.read(copy, "$.data.id");
        assertThat(copyId).isNotEqualTo(FULL_BODY_TEMPLATE);
        assertThat(JsonPath.<String>read(copy, "$.data.sourceTemplateId")).isEqualTo(FULL_BODY_TEMPLATE);
        assertThat(JsonPath.<Boolean>read(copy, "$.data.isTemplate")).isFalse();
        assertThat(JsonPath.<Boolean>read(copy, "$.data.isActive")).isTrue();
        assertThat(JsonPath.<List<String>>read(copy, "$.data.days[*].name")).containsExactly("Buổi A", "Buổi B", "Buổi C");
        // Bài giữ nguyên tham chiếu thư viện, nhưng dòng trong giáo án là bản mới.
        assertThat(JsonPath.<List<String>>read(copy, "$.data.days[0].exercises[*].exerciseId"))
            .isEqualTo(JsonPath.read(templateBefore, "$.data.days[0].exercises[*].exerciseId"));
        assertThat(JsonPath.<List<String>>read(copy, "$.data.days[*].id"))
            .doesNotContainAnyElementsOf(JsonPath.read(templateBefore, "$.data.days[*].id"));

        // Sửa bản sao: bỏ buổi C, đổi số liệu buổi A.
        Map<String, Object> edit = Map.of("name", "Bản của tôi", "version", JsonPath.read(copy, "$.data.version"), "days", List.of(
            Map.of("id", JsonPath.read(copy, "$.data.days[0].id"), "name", "Buổi A",
                "exercises", List.of(exercise(GOBLET_SQUAT, 5, 5, 180)))));
        putJson(token, BASE + "/" + copyId, edit).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.days", hasSize(1)));

        assertThat(body(getJson(token, BASE + "/" + FULL_BODY_TEMPLATE))).isEqualTo(templateBefore);
        putJson(token, BASE + "/" + FULL_BODY_TEMPLATE, edit).andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        postJson(token, BASE + "/" + FULL_BODY_TEMPLATE + "/activate", null).andExpect(status().isForbidden());

        // Template không tồn tại; templateId kèm days.
        postJson(token, BASE, Map.of("templateId", UUID.randomUUID())).andExpect(status().isNotFound());
        Map<String, Object> both = new HashMap<>(twoDayProgram("X"));
        both.put("templateId", FULL_BODY_TEMPLATE);
        postJson(token, BASE, both).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors[?(@.field=='templateId')]").exists());
        // Mẫu không lẫn vào danh sách của user.
        getJson(token, BASE).andExpect(jsonPath("$.data.items[*].id", contains(copyId)));
    }

    // W03 — mỗi lỗi trả 400 theo trường và không lưu gì.
    @Test
    void invalidContentIsRejectedWithoutSaving() throws Exception {
        String token = newUser();
        record Case(Object body, String field) {
        }
        List<Case> cases = List.of(
            new Case(Map.of("name", "X", "days", List.of()), "days"),
            new Case(Map.of("name", "X"), "days"),
            new Case(Map.of("days", List.of(day("A", exercise(PUSH_UP, 3, 10, 60)))), "name"),
            new Case(Map.of("name", "  ", "days", List.of(day("A", exercise(PUSH_UP, 3, 10, 60)))), "name"),
            new Case(Map.of("name", "X", "days", List.of(Map.of("name", "A", "exercises", List.of()))),
                "days[0].exercises"),
            new Case(Map.of("name", "X", "days", List.of(day(" ", exercise(PUSH_UP, 3, 10, 60)))), "days[0].name"),
            new Case(Map.of("name", "X", "days", List.of(
                day("A", exercise(PUSH_UP, 3, 10, 60)),
                day("B", exercise(PUSH_UP, 3, 10, 60), exercise(PUSH_UP, 4, 8, 60)))),
                "days[1].exercises[1].exerciseId"),
            new Case(Map.of("name", "X", "days", List.of(day("A", exercise(PUSH_UP, 0, 10, 60)))),
                "days[0].exercises[0].targetSets"),
            new Case(Map.of("name", "X", "days", List.of(day("A", exercise(PUSH_UP, 11, 10, 60)))),
                "days[0].exercises[0].targetSets"),
            new Case(Map.of("name", "X", "days", List.of(day("A", exercise(PUSH_UP, 3, 101, 60)))),
                "days[0].exercises[0].targetReps"),
            new Case(Map.of("name", "X", "days", List.of(day("A", exercise(PUSH_UP, 3, 10, 601)))),
                "days[0].exercises[0].restSeconds"),
            new Case(Map.of("name", "a".repeat(101), "days", List.of(day("A", exercise(PUSH_UP, 3, 10, 60)))),
                "name"),
            new Case(Map.of("name", "X", "version", 0, "days", List.of(day("A", exercise(PUSH_UP, 3, 10, 60)))),
                "version"),
            new Case(Map.of("name", "X", "days", List.of(Map.of("id", UUID.randomUUID(), "name", "A",
                "exercises", List.of(exercise(PUSH_UP, 3, 10, 60)))))
                , "days[0].id"),
            new Case(Map.of("name", "X", "days", List.of(day("A", Map.of("exerciseId", PUSH_UP)))),
                "days[0].exercises[0].targetSets"));
        for (Case c : cases) {
            postJson(token, BASE, c.body()).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[?(@.field=='" + c.field() + "')]").exists());
        }
        List<Map<String, Object>> eightDays = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            eightDays.add(day("B" + i, exercise(PUSH_UP, 3, 10, 60)));
        }
        postJson(token, BASE, Map.of("name", "X", "days", eightDays)).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors[?(@.field=='days')]").exists());
        postJson(token, BASE, "{\"name\":").andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("MALFORMED_JSON"));

        getJson(token, BASE).andExpect(jsonPath("$.data.items").isEmpty());
    }

    // W04 — bài ẩn hoặc ID lạ: 422 chỉ rõ dòng, không lưu một phần.
    @Test
    void inactiveOrUnknownExerciseIsRejected() throws Exception {
        String token = newUser();
        UUID inactive = UUID.randomUUID();
        jdbc.update("""
            insert into exercises (id, code, slug, name, search_name, muscle_group, equipment, difficulty,
                                   description, instruction_steps, common_mistakes, is_active)
            values (?, ?, 'test-' || gen_random_uuid(), ?, 'bai an', 'CHEST', 'NONE', 'BEGINNER',
                    '', '["Bước"]', '["Lỗi"]', false)
            """, inactive, "test-inactive-" + inactive, "Bài ẩn " + inactive);
        Map<String, Object> request = Map.of("name", "X", "days", List.of(
            day("A", exercise(PUSH_UP, 3, 10, 60), exercise(inactive.toString(), 3, 10, 60)),
            day("B", exercise(UUID.randomUUID().toString(), 3, 10, 60))));
        postJson(token, BASE, request).andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("EXERCISE_INACTIVE"))
            .andExpect(jsonPath("$.errors[?(@.field=='days[0].exercises[1].exerciseId')]").exists())
            .andExpect(jsonPath("$.errors[?(@.field=='days[1].exercises[0].exerciseId')]").exists())
            .andExpect(jsonPath("$.errors[?(@.field=='days[0].exercises[0].exerciseId')]").doesNotExist());
        getJson(token, BASE).andExpect(jsonPath("$.data.items").isEmpty());
    }

    // Mẫu chứa bài đã bị ẩn: từ chối sao chép, không âm thầm bỏ bài rồi báo thành công.
    @Test
    void templateWithHiddenExerciseCannotBeCopied() throws Exception {
        String token = newUser();
        UUID hidden = UUID.randomUUID();
        UUID template = UUID.randomUUID();
        UUID day = UUID.randomUUID();
        jdbc.update("""
            insert into exercises (id, code, slug, name, search_name, muscle_group, equipment, difficulty,
                                   description, instruction_steps, common_mistakes, is_active)
            values (?, ?, 'test-' || gen_random_uuid(), ?, 'an trong mau', 'CHEST', 'NONE', 'BEGINNER',
                    '', '["Bước"]', '["Lỗi"]', false)
            """, hidden, "test-tpl-hidden-" + hidden, "Ẩn trong mẫu " + hidden);
        jdbc.update("insert into workout_programs (id, name, is_template) values (?, 'Mẫu kiểm thử', true)",
            template);
        jdbc.update("insert into workout_days (id, program_id, day_order, name) values (?, ?, 1, 'A')", day,
            template);
        jdbc.update("""
            insert into workout_exercises (workout_day_id, exercise_id, order_no, target_sets, target_reps,
                                           rest_seconds)
            values (?, ?::uuid, 1, 3, 10, 60), (?, ?, 2, 3, 10, 60)
            """, day, PUSH_UP, day, hidden);

        postJson(token, BASE, Map.of("templateId", template)).andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("EXERCISE_INACTIVE"))
            .andExpect(jsonPath("$.errors[?(@.field=='days[0].exercises[1].exerciseId')]").exists());
        getJson(token, BASE).andExpect(jsonPath("$.data.items").isEmpty());
    }

    // W05 — tài nguyên riêng tư: của người khác trả 404 như không tồn tại.
    @Test
    void otherUsersProgramIsInvisible() throws Exception {
        String a = newUser();
        String b = newUser();
        String program = createProgram(a, twoDayProgram("Của A"));
        String id = JsonPath.read(program, "$.data.id");
        Map<String, Object> edit = new HashMap<>(twoDayProgram("B sửa"));
        edit.put("version", 0);

        getJson(b, BASE + "/" + id).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
        putJson(b, BASE + "/" + id, edit).andExpect(status().isNotFound());
        postJson(b, BASE + "/" + id + "/activate", null).andExpect(status().isNotFound());
        getJson(b, BASE).andExpect(jsonPath("$.data.items").isEmpty());
        getJson(a, BASE + "/" + id).andExpect(jsonPath("$.data.name").value("Của A"))
            .andExpect(jsonPath("$.data.isActive").value(false));

        getJson(a, BASE + "/abc").andExpect(status().isBadRequest());
        getJson(a, BASE + "?scope=all").andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors[?(@.field=='scope')]").exists());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(BASE))
            .andExpect(status().isUnauthorized());
    }

    // W06 — kích hoạt đồng thời nhiều giáo án: cuối cùng đúng một bản active.
    @Test
    void concurrentActivationLeavesOneActive() throws Exception {
        String token = newUser();
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            ids.add(JsonPath.read(createProgram(token, twoDayProgram("P" + i)), "$.data.id"));
        }
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Callable<Integer>> tasks = new ArrayList<>();
            for (int i = 0; i < 16; i++) {
                String id = ids.get(i % ids.size());
                tasks.add(() -> postJson(token, BASE + "/" + id + "/activate", null)
                    .andReturn().getResponse().getStatus());
            }
            for (Future<Integer> f : pool.invokeAll(tasks)) {
                assertThat(f.get()).isEqualTo(200);
            }
        } finally {
            pool.shutdown();
        }
        String userId = jdbc.queryForObject("select user_id::text from workout_programs where id = ?::uuid",
            String.class, ids.get(0));
        assertThat(count("select count(*) from workout_programs where user_id = ?::uuid and is_active", userId))
            .isEqualTo(1);

        // Kích hoạt bản khác tắt bản cũ; kích hoạt lại bản đang active không lỗi.
        postJson(token, BASE + "/" + ids.get(2) + "/activate", null).andExpect(jsonPath("$.data.isActive").value(true));
        postJson(token, BASE + "/" + ids.get(2) + "/activate", null).andExpect(status().isOk());
        getJson(token, BASE).andExpect(jsonPath("$.data.items[?(@.isActive == true)].id", contains(ids.get(2))));
    }

    // W12 — hai màn sửa cùng version: màn sau nhận 409, không ghi đè im lặng.
    @Test
    void staleVersionIsRejected() throws Exception {
        String token = newUser();
        String program = createProgram(token, twoDayProgram("Gốc"));
        String id = JsonPath.read(program, "$.data.id");
        Map<String, Object> first = new HashMap<>(twoDayProgram("Màn 1"));
        first.put("version", 0);
        putJson(token, BASE + "/" + id, first).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.version").value(1));

        Map<String, Object> second = new HashMap<>(twoDayProgram("Màn 2"));
        second.put("version", 0);
        putJson(token, BASE + "/" + id, second).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("VERSION_CONFLICT"));
        second.remove("version");
        putJson(token, BASE + "/" + id, second).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors[?(@.field=='version')]").exists());
        getJson(token, BASE + "/" + id).andExpect(jsonPath("$.data.name").value("Màn 1"))
            .andExpect(jsonPath("$.data.version").value(1));
    }

    // PUT giữ buổi có id, đổi thứ tự, xóa buổi không có lịch; activate:false tắt, null giữ nguyên.
    @Test
    void updateReordersKeepsIdsAndDeletesUnusedDays() throws Exception {
        String token = newUser();
        Map<String, Object> three = Map.of("name", "Ba buổi", "activate", true, "days", List.of(
            day("A", exercise(PUSH_UP, 3, 10, 60)),
            day("B", exercise(GOBLET_SQUAT, 3, 10, 60)),
            day("C", exercise(LAT_PULLDOWN, 3, 10, 60), exercise(DEAD_BUG, 3, 10, 30))));
        String program = createProgram(token, three);
        String id = JsonPath.read(program, "$.data.id");
        String a = JsonPath.read(program, "$.data.days[0].id");
        String b = JsonPath.read(program, "$.data.days[1].id");
        String c = JsonPath.read(program, "$.data.days[2].id");
        int version = JsonPath.read(program, "$.data.version");

        Map<String, Object> edit = Map.of("name", "Đã sửa", "version", version, "days", List.of(
            Map.of("id", c, "name", "C mới", "exercises", List.of(exercise(DEAD_BUG, 2, 12, 30),
                exercise(LAT_PULLDOWN, 3, 10, 60))),
            Map.of("id", a, "name", "A", "exercises", List.of(exercise(PUSH_UP, 3, 10, 60))),
            day("D", exercise(GLUTE_BRIDGE, 3, 15, 45))));
        String updated = body(putJson(token, BASE + "/" + id, edit).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.isActive").value(true))
            .andExpect(jsonPath("$.data.days[*].name", contains("C mới", "A", "D")))
            .andExpect(jsonPath("$.data.days[*].dayOrder", contains(1, 2, 3)))
            .andExpect(jsonPath("$.data.days[0].id").value(c))
            .andExpect(jsonPath("$.data.days[1].id").value(a))
            .andExpect(jsonPath("$.data.days[0].exercises[*].exerciseId", contains(DEAD_BUG, LAT_PULLDOWN))));
        assertThat(count("select count(*) from workout_days where id = ?::uuid", b)).isZero();
        assertThat(count("select count(*) from workout_days where program_id = ?::uuid", id)).isEqualTo(3);

        Map<String, Object> off = new HashMap<>(edit);
        off.put("version", JsonPath.read(updated, "$.data.version"));
        off.put("activate", false);
        off.put("days", List.of(day("Một buổi", exercise(PUSH_UP, 3, 10, 60))));
        putJson(token, BASE + "/" + id, off).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.isActive").value(false))
            .andExpect(jsonPath("$.data.days", hasSize(1)));
    }

    // ---- docs/46 §1: xóa giáo án ----

    private org.springframework.test.web.servlet.ResultActions deleteProgram(String token, String id)
        throws Exception {
        return call(delete(BASE + "/" + id), token, null);
    }

    private String scheduleStatus(String id) {
        return jdbc.queryForObject("select status from workout_schedules where id = ?::uuid", String.class, id);
    }

    @Test
    void deleteWithoutSchedulesRemovesProgramForGood() throws Exception {
        String token = newUser();
        String program = createProgram(token, Map.of("name", "Xóa hẳn", "activate", true, "days", List.of(
            day("A", exercise(PUSH_UP, 3, 10, 60)))));
        String id = JsonPath.read(program, "$.data.id");
        String dayId = JsonPath.read(program, "$.data.days[0].id");

        deleteProgram(token, id).andExpect(status().isNoContent());

        assertThat(count("select count(*) from workout_programs where id = ?::uuid", id)).isZero();
        assertThat(count("select count(*) from workout_days where id = ?::uuid", dayId)).isZero();
        getJson(token, BASE + "/" + id).andExpect(status().isNotFound());
        deleteProgram(token, id).andExpect(status().isNotFound());
        getJson(token, BASE).andExpect(jsonPath("$.data.items", hasSize(0)));
    }

    @Test
    void deleteWithSchedulesIsSoftAndKeepsHistory() throws Exception {
        String token = newUser();
        String program = createProgram(token, Map.of("name", "Xóa mềm", "activate", true, "days", List.of(
            day("A", exercise(GOBLET_SQUAT, 3, 10, 60), exercise(PUSH_UP, 3, 12, 60)),
            day("B", exercise(LAT_PULLDOWN, 4, 8, 90)))));
        String id = JsonPath.read(program, "$.data.id");
        String dayA = JsonPath.read(program, "$.data.days[0].id");
        String dayB = JsonPath.read(program, "$.data.days[1].id");

        String done = JsonPath.read(createSchedule(token, dayA, today(), "08:00"), "$.data.id");
        String future = JsonPath.read(createSchedule(token, dayB, today().plusDays(2), "08:00"), "$.data.id");
        String past = JsonPath.read(createSchedule(token, dayA, today().plusDays(1), null), "$.data.id");
        Map<String, Object> log = new HashMap<>();
        log.put("scheduleId", done);
        log.put("exercises", List.of(Map.of("exerciseId", PUSH_UP, "sets", List.of(Map.of("reps", 10, "weightKg", 0)))));
        String logBody = body(postJson(token, "/api/v1/workout-logs", log).andExpect(status().isCreated()));
        String logId = JsonPath.read(logBody, "$.data.id");

        deleteProgram(token, id).andExpect(status().isNoContent());

        assertThat(count("select count(*) from workout_programs where id = ?::uuid and deleted_at is not null "
            + "and not is_active", id)).isEqualTo(1);
        assertThat(scheduleStatus(done)).isEqualTo("COMPLETED");
        assertThat(scheduleStatus(future)).isEqualTo("CANCELLED");
        assertThat(scheduleStatus(past)).isEqualTo("CANCELLED");
        assertThat(count("select count(*) from workout_logs where id = ?::uuid", logId)).isEqualTo(1);

        getJson(token, "/api/v1/workout-schedules/" + done).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("COMPLETED"));
        getJson(token, "/api/v1/workout-logs/" + logId).andExpect(status().isOk());
        getJson(token, "/api/v1/workout-calendar?month=" + today().toString().substring(0, 7))
            .andExpect(status().isOk());
        getJson(token, "/api/v1/workout-logs").andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content[*].id", org.hamcrest.Matchers.hasItem(logId)));

        // Giáo án đã xóa: ẩn khỏi danh sách, 404 cho mọi thao tác.
        getJson(token, BASE).andExpect(jsonPath("$.data.items", hasSize(0)));
        getJson(token, BASE + "/" + id).andExpect(status().isNotFound());
        putJson(token, BASE + "/" + id, twoDayProgram("Sửa")).andExpect(status().isNotFound());
        postJson(token, BASE + "/" + id + "/activate", null).andExpect(status().isNotFound());
        deleteProgram(token, id).andExpect(status().isNotFound());
        postJson(token, "/api/v1/workout-schedules", Map.of("workoutDayId", dayA,
            "scheduledDate", today().plusDays(3).toString())).andExpect(status().isNotFound());
    }

    @Test
    void deleteActiveProgramLeavesNoActiveProgram() throws Exception {
        String token = newUser();
        String program = createProgram(token, Map.of("name", "Đang dùng", "activate", true, "days", List.of(
            day("A", exercise(PUSH_UP, 3, 10, 60)))));
        String id = JsonPath.read(program, "$.data.id");
        createSchedule(token, JsonPath.read(program, "$.data.days[0].id"), today().plusDays(1), null);

        deleteProgram(token, id).andExpect(status().isNoContent());

        assertThat(count("select count(*) from workout_programs where user_id = (select user_id from "
            + "workout_programs where id = ?::uuid) and is_active", id)).isZero();
        // Tạo và kích hoạt giáo án khác vẫn được (không vướng chỉ mục một giáo án active).
        createProgram(token, Map.of("name", "Mới", "activate", true, "days", List.of(
            day("A", exercise(PUSH_UP, 3, 10, 60)))));
    }

    @Test
    void deleteRejectsTemplateAndOtherUsersProgram() throws Exception {
        String owner = newUser();
        String other = newUser();
        String id = JsonPath.read(createProgram(owner, twoDayProgram("Của owner")), "$.data.id");

        deleteProgram(other, id).andExpect(status().isNotFound());
        deleteProgram(owner, FULL_BODY_TEMPLATE).andExpect(status().isNotFound());
        deleteProgram(owner, UUID.randomUUID().toString()).andExpect(status().isNotFound());
        getJson(owner, BASE + "/" + id).andExpect(status().isOk());
        getJson(owner, BASE + "/" + FULL_BODY_TEMPLATE).andExpect(status().isOk());
    }

    @Test
    void deletedProgramsDoNotCountTowardLimit() throws Exception {
        String token = newUser();
        String first = null;
        for (int i = 0; i < WorkoutProgramService.MAX_PROGRAMS_PER_USER; i++) {
            String id = JsonPath.read(createProgram(token, twoDayProgram("P" + i)), "$.data.id");
            if (i == 0) {
                first = id;
            }
        }
        postJson(token, BASE, twoDayProgram("Thừa")).andExpect(status().isConflict());
        // Có lịch nên xóa mềm; hàng vẫn còn nhưng không tính vào giới hạn.
        String dayId = JsonPath.read(body(getJson(token, BASE + "/" + first)), "$.data.days[0].id");
        createSchedule(token, dayId, today().plusDays(1), null);
        deleteProgram(token, first).andExpect(status().isNoContent());
        createProgram(token, twoDayProgram("Vừa đủ"));
        postJson(token, BASE, twoDayProgram("Lại thừa")).andExpect(status().isConflict());
    }
}
