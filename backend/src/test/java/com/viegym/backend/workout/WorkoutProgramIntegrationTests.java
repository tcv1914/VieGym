package com.viegym.backend.workout;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Giáo án đợt 5 (API_specs §4, docs/53 D2–D3): status, programType, diff theo ID, mẫu, archive. */
class WorkoutProgramIntegrationTests extends WorkoutTestSupport {

    @Test
    void createDefaultsToActiveAndKeepsOneActiveProgram() throws Exception {
        String token = newUser();
        Map<String, Object> request = new LinkedHashMap<>(twoDayProgram("A"));
        // Tên cũ targetReps vẫn nhận (= min = max).
        request.put("days", List.of(((List<?>) request.get("days")).get(0), day("Buổi B",
            Map.of("exerciseId", LAT_PULLDOWN, "targetSets", 4, "targetReps", 10, "restSeconds", 120))));
        String a = createProgram(token, request);
        assertThat((String) JsonPath.read(a, "$.data.status")).isEqualTo("ACTIVE");
        assertThat((Boolean) JsonPath.read(a, "$.data.isActive")).isTrue();
        assertThat((String) JsonPath.read(a, "$.data.programType")).isEqualTo("CUSTOM");
        assertThat((Integer) JsonPath.read(a, "$.data.days[1].dayNumber")).isEqualTo(2);
        assertThat((Integer) JsonPath.read(a, "$.data.days[0].exercises[0].targetRepsMin")).isEqualTo(8);
        assertThat((Integer) JsonPath.read(a, "$.data.days[0].exercises[0].targetRepsMax")).isEqualTo(12);
        assertThat((Integer) JsonPath.read(a, "$.data.days[1].exercises[0].targetRepsMin")).isEqualTo(10);
        assertThat((Integer) JsonPath.read(a, "$.data.days[1].exercises[0].targetRepsMax")).isEqualTo(10);
        assertThat((Integer) JsonPath.read(a, "$.data.days[0].exercises[1].sortOrder")).isEqualTo(2);

        Map<String, Object> inactive = new LinkedHashMap<>(twoDayProgram("B"));
        inactive.put("status", "INACTIVE");
        createProgram(token, inactive);
        String c = createProgram(token, twoDayProgram("C"));

        getJson(token, PROGRAMS + "?status=ACTIVE").andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalElements").value(1))
            .andExpect(jsonPath("$.data.content[0].id").value(id(c)));
        getJson(token, PROGRAMS + "/" + id(a)).andExpect(jsonPath("$.data.status").value("INACTIVE"));
        getJson(token, PROGRAMS + "?size=2").andExpect(jsonPath("$.data.totalElements").value(3))
            .andExpect(jsonPath("$.data.content", hasSize(2)))
            .andExpect(jsonPath("$.data.hasNext").value(true));
    }

    @Test
    void invalidTargetsAreRejected() throws Exception {
        String token = newUser();
        Map<String, Object> badRange = Map.of("name", "X", "days", List.of(day("A", exercise(PUSH_UP, 3, 12, 8, 60))));
        postJson(token, PROGRAMS, badRange).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors[0].field").value("days[0].exercises[0].targetRepsMax"));

        Map<String, Object> noTarget = Map.of("name", "X", "days", List.of(day("A",
            Map.of("exerciseId", PUSH_UP, "targetSets", 3, "restSeconds", 60))));
        postJson(token, PROGRAMS, noTarget).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors[0].field").value("days[0].exercises[0].targetRepsMin"));

        Map<String, Object> duplicate = Map.of("name", "X", "days", List.of(day("A",
            exercise(PUSH_UP, 3, 10, 60), exercise(PUSH_UP, 3, 10, 60))));
        postJson(token, PROGRAMS, duplicate).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors[0].field").value("days[0].exercises[1].exerciseId"));

        Map<String, Object> archived = new LinkedHashMap<>(twoDayProgram("X"));
        archived.put("status", "ARCHIVED");
        postJson(token, PROGRAMS, archived).andExpect(status().isBadRequest());

        Map<String, Object> unknown = Map.of("name", "X", "days", List.of(day("A",
            exercise("00000000-0000-0000-0000-000000000001", 3, 10, 60))));
        postJson(token, PROGRAMS, unknown).andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("EXERCISE_INACTIVE"));
    }

    @Test
    void cardioExerciseAcceptsRepsOrDuration() throws Exception {
        String token = newUser();
        jdbc.update("update exercises set movement_pattern = 'CARDIO' where id = ?::uuid", GLUTE_BRIDGE);
        try {
            // Burpee, leo núi tại chỗ: CARDIO nhưng đếm theo lần.
            String repsOnly = createProgram(token, Map.of("name", "Cardio reps", "days", List.of(day("A",
                exercise(GLUTE_BRIDGE, 1, 10, 0)))));
            assertThat((Integer) JsonPath.read(repsOnly, "$.data.days[0].exercises[0].targetRepsMin")).isEqualTo(10);
            Map<String, Object> e = new LinkedHashMap<>(Map.of("exerciseId", GLUTE_BRIDGE, "targetSets", 1,
                "targetDurationSeconds", 600, "restSeconds", 0, "note", "Đều nhịp"));
            String created = createProgram(token, Map.of("name", "Cardio", "days", List.of(day("A", e))));
            assertThat((Integer) JsonPath.read(created, "$.data.days[0].exercises[0].targetDurationSeconds"))
                .isEqualTo(600);
            assertThat((Object) JsonPath.read(created, "$.data.days[0].exercises[0].targetRepsMin")).isNull();
            assertThat((String) JsonPath.read(created, "$.data.days[0].exercises[0].note")).isEqualTo("Đều nhịp");
        } finally {
            jdbc.update("update exercises set movement_pattern = null where id = ?::uuid", GLUTE_BRIDGE);
        }
    }

    @Test
    void templatesListAndCopy() throws Exception {
        String token = newUser();
        String templates = body(getJson(token, PROGRAMS + "/templates").andExpect(status().isOk()));
        assertThat((List<String>) JsonPath.read(templates, "$.data.content[?(@.id=='" + FULL_BODY_TEMPLATE
            + "')].programType")).containsExactly("FULL_BODY");
        assertThat((List<String>) JsonPath.read(templates, "$.data.content[?(@.id=='" + UPPER_LOWER_TEMPLATE
            + "')].programType")).containsExactly("UPPER_LOWER");
        assertThat((List<String>) JsonPath.read(templates, "$.data.content[*].programType")).contains("PPL");

        String copy = body(postJson(token, PROGRAMS + "/templates/" + FULL_BODY_TEMPLATE + "/copy", null)
            .andExpect(status().isCreated()));
        assertThat((String) JsonPath.read(copy, "$.data.sourceTemplateId")).isEqualTo(FULL_BODY_TEMPLATE);
        assertThat((String) JsonPath.read(copy, "$.data.programType")).isEqualTo("FULL_BODY");
        assertThat((String) JsonPath.read(copy, "$.data.status")).isEqualTo("ACTIVE");
        assertThat((Boolean) JsonPath.read(copy, "$.data.isTemplate")).isFalse();
        assertThat((List<?>) JsonPath.read(copy, "$.data.days")).hasSize(3);
        assertThat((String) JsonPath.read(copy, "$.data.days[0].id")).isNotEqualTo("7e000000-0000-4000-8000-000000000101");

        // Body tùy chọn: tên + INACTIVE; POST cũ với templateId vẫn chạy.
        String named = body(postJson(token, PROGRAMS + "/templates/" + UPPER_LOWER_TEMPLATE + "/copy",
            Map.of("name", "Của tôi", "status", "INACTIVE")).andExpect(status().isCreated()));
        assertThat((String) JsonPath.read(named, "$.data.name")).isEqualTo("Của tôi");
        assertThat((String) JsonPath.read(named, "$.data.status")).isEqualTo("INACTIVE");
        postJson(token, PROGRAMS, Map.of("templateId", UPPER_LOWER_TEMPLATE)).andExpect(status().isCreated());
        postJson(token, PROGRAMS + "/templates/00000000-0000-0000-0000-000000000009/copy", null)
            .andExpect(status().isNotFound());
        // Mẫu không sửa được.
        putJson(token, PROGRAMS + "/" + FULL_BODY_TEMPLATE, twoDayProgram("Sửa")).andExpect(status().isForbidden());
    }

    @Test
    void putDiffKeepsIdsAndChecksVersion() throws Exception {
        String token = newUser();
        String created = createProgram(token, twoDayProgram("Diff"));
        String dayA = JsonPath.read(created, "$.data.days[0].id");
        String dayB = JsonPath.read(created, "$.data.days[1].id");
        String squat = JsonPath.read(created, "$.data.days[0].exercises[0].workoutExerciseId");
        int version = JsonPath.read(created, "$.data.version");

        Map<String, Object> keptSquat = new LinkedHashMap<>(exercise(GOBLET_SQUAT, 4, 6, 8, 120));
        keptSquat.put("workoutExerciseId", squat);
        keptSquat.put("sortOrder", 2);
        Map<String, Object> newDeadBug = new LinkedHashMap<>(exercise(DEAD_BUG, 2, 10, 45));
        newDeadBug.put("sortOrder", 1);
        Map<String, Object> a = new LinkedHashMap<>(day("Buổi A2", newDeadBug, keptSquat));
        a.put("dayId", dayA);
        a.put("dayNumber", 2);
        a.put("note", "Ghi chú");
        Map<String, Object> b = new LinkedHashMap<>(day("Buổi B", exercise(LAT_PULLDOWN, 4, 8, 120)));
        b.put("id", dayB); // tên cũ của dayId
        b.put("dayNumber", 1);
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("name", "Diff 2");
        request.put("programType", "UPPER_LOWER");
        request.put("version", version);
        request.put("days", List.of(a, b));

        String updated = body(putJson(token, PROGRAMS + "/" + id(created), request).andExpect(status().isOk()));
        assertThat((String) JsonPath.read(updated, "$.data.programType")).isEqualTo("UPPER_LOWER");
        assertThat((Integer) JsonPath.read(updated, "$.data.version")).isGreaterThan(version);
        // Sắp theo dayNumber: B trước, A sau; ID ổn định.
        assertThat((String) JsonPath.read(updated, "$.data.days[0].id")).isEqualTo(dayB);
        assertThat((String) JsonPath.read(updated, "$.data.days[1].id")).isEqualTo(dayA);
        assertThat((String) JsonPath.read(updated, "$.data.days[1].note")).isEqualTo("Ghi chú");
        assertThat((String) JsonPath.read(updated, "$.data.days[1].exercises[1].workoutExerciseId")).isEqualTo(squat);
        assertThat((Integer) JsonPath.read(updated, "$.data.days[1].exercises[1].targetRepsMax")).isEqualTo(8);
        assertThat((String) JsonPath.read(updated, "$.data.days[1].exercises[0].exerciseId")).isEqualTo(DEAD_BUG);
        assertThat((List<?>) JsonPath.read(updated, "$.data.days[0].exercises")).hasSize(1);

        // version cũ → 409; thiếu version → 400; dayId lạ → 400.
        putJson(token, PROGRAMS + "/" + id(created), request).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("VERSION_CONFLICT"));
        request.remove("version");
        putJson(token, PROGRAMS + "/" + id(created), request).andExpect(status().isBadRequest());
        request.put("version", JsonPath.read(updated, "$.data.version"));
        b.put("id", "00000000-0000-0000-0000-000000000002");
        putJson(token, PROGRAMS + "/" + id(created), request).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors[0].field").value("days[1].dayId"));
    }

    @Test
    void removingDayWithPlannedScheduleIsRejectedUntilCancelled() throws Exception {
        String token = newUser();
        String created = createProgram(token, twoDayProgram("Lịch"));
        String dayA = JsonPath.read(created, "$.data.days[0].id");
        String dayB = JsonPath.read(created, "$.data.days[1].id");
        String scheduleId = id(createSchedule(token, dayB, today().plusDays(1), null));

        Map<String, Object> a = new LinkedHashMap<>(day("Buổi A", exercise(GOBLET_SQUAT, 3, 10, 90)));
        a.put("dayId", dayA);
        Map<String, Object> request = new LinkedHashMap<>(Map.of("name", "Lịch",
            "version", JsonPath.read(created, "$.data.version"), "days", List.of(a)));
        putJson(token, PROGRAMS + "/" + id(created), request).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("DAY_HAS_PLANNED_SCHEDULES"))
            .andExpect(jsonPath("$.data.dayIds[0]").value(dayB));

        call(delete(SCHEDULES + "/" + scheduleId + "?cancelReason=Bận"), token, null).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("CANCELLED"))
            .andExpect(jsonPath("$.data.cancelReason").value("Bận"));
        putJson(token, PROGRAMS + "/" + id(created), request).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.days", hasSize(1)));
        // Lịch terminal giữ snapshot tên buổi, FK buổi về null.
        getJson(token, SCHEDULES + "/" + scheduleId).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.title").value("Buổi B"))
            .andExpect(jsonPath("$.data.workoutDayId").value(nullValue()))
            .andExpect(jsonPath("$.data.exercises", hasSize(0)));
    }

    @Test
    void hiddenExerciseIsKeptWithWarningButCannotBeAdded() throws Exception {
        String token = newUser();
        String created = createProgram(token, Map.of("name", "Ẩn", "days", List.of(
            day("A", exercise(DEAD_BUG, 3, 10, 45)), day("B", exercise(PUSH_UP, 3, 10, 60)))));
        jdbc.update("update exercises set is_active = false, visibility = 'HIDDEN' where id = ?::uuid", DEAD_BUG);
        try {
            String detail = body(getJson(token, PROGRAMS + "/" + id(created)).andExpect(status().isOk()));
            assertThat((Boolean) JsonPath.read(detail, "$.data.days[0].exercises[0].hidden")).isTrue();
            assertThat((String) JsonPath.read(detail, "$.data.warnings[0].code")).isEqualTo("EXERCISE_HIDDEN");
            assertThat((String) JsonPath.read(detail, "$.data.warnings[0].field"))
                .isEqualTo("days[0].exercises[0].exerciseId");

            Map<String, Object> kept = new LinkedHashMap<>(exercise(DEAD_BUG, 4, 10, 45));
            kept.put("workoutExerciseId", JsonPath.read(detail, "$.data.days[0].exercises[0].id"));
            Map<String, Object> a = new LinkedHashMap<>(day("A", kept));
            a.put("dayId", JsonPath.read(detail, "$.data.days[0].id"));
            Map<String, Object> b = new LinkedHashMap<>(day("B", exercise(PUSH_UP, 3, 10, 60)));
            b.put("dayId", JsonPath.read(detail, "$.data.days[1].id"));
            List<Object> days = new ArrayList<>(List.of(a, b));
            Map<String, Object> request = new LinkedHashMap<>(Map.of("name", "Ẩn sửa",
                "version", JsonPath.read(detail, "$.data.version"), "days", days));
            String updated = body(putJson(token, PROGRAMS + "/" + id(created), request).andExpect(status().isOk()));
            assertThat((Integer) JsonPath.read(updated, "$.data.days[0].exercises[0].targetSets")).isEqualTo(4);
            assertThat((List<?>) JsonPath.read(updated, "$.data.warnings")).hasSize(1);

            // Thêm mới bài ẩn → 422; sao chép mẫu có bài ẩn → 422.
            b.put("exercises", List.of(exercise(PUSH_UP, 3, 10, 60), exercise(DEAD_BUG, 3, 10, 45)));
            request.put("version", JsonPath.read(updated, "$.data.version"));
            putJson(token, PROGRAMS + "/" + id(created), request).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("EXERCISE_INACTIVE"))
                .andExpect(jsonPath("$.errors[*].field", hasItem("days[1].exercises[1].exerciseId")));
            postJson(token, PROGRAMS + "/templates/" + FULL_BODY_TEMPLATE + "/copy", null)
                .andExpect(status().isUnprocessableContent());
        } finally {
            jdbc.update("update exercises set is_active = true, visibility = 'PUBLIC' where id = ?::uuid", DEAD_BUG);
        }
    }

    @Test
    void deleteArchivesProgramAndCancelsPlannedSchedules() throws Exception {
        String token = newUser();
        String created = createProgram(token, twoDayProgram("Xóa"));
        String dayA = JsonPath.read(created, "$.data.days[0].id");
        String scheduleId = id(createSchedule(token, dayA, today().plusDays(1), null));

        call(delete(PROGRAMS + "/" + id(created)), token, null).andExpect(status().isNoContent());
        getJson(token, PROGRAMS + "/" + id(created)).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("ARCHIVED"));
        getJson(token, PROGRAMS).andExpect(jsonPath("$.data.totalElements").value(0));
        // Giáo án đã xóa (deletedAt) không hiện cả khi lọc theo trạng thái; chỉ còn xem được theo id cho lịch sử.
        getJson(token, PROGRAMS + "?status=ARCHIVED").andExpect(jsonPath("$.data.totalElements").value(0));
        getJson(token, SCHEDULES + "/" + scheduleId).andExpect(jsonPath("$.data.status").value("CANCELLED"));
        call(delete(PROGRAMS + "/" + id(created)), token, null).andExpect(status().isNotFound());
        call(delete(PROGRAMS + "/" + FULL_BODY_TEMPLATE), token, null).andExpect(status().isNotFound());

        // Đang tập dở một buổi của giáo án → 409.
        String other = createProgram(token, twoDayProgram("Đang tập"));
        String s2 = id(createSchedule(token, JsonPath.read(other, "$.data.days[0].id"), today(), null));
        startSession(token, s2);
        call(delete(PROGRAMS + "/" + id(other)), token, null).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"));
    }

    @Test
    void otherUsersProgramIsInvisible() throws Exception {
        String owner = newUser();
        String stranger = newUser();
        String created = createProgram(owner, twoDayProgram("Riêng"));
        getJson(stranger, PROGRAMS + "/" + id(created)).andExpect(status().isNotFound());
        Map<String, Object> request = new LinkedHashMap<>(twoDayProgram("Chiếm"));
        request.put("version", 0);
        putJson(stranger, PROGRAMS + "/" + id(created), request).andExpect(status().isNotFound());
        call(delete(PROGRAMS + "/" + id(created)), stranger, null).andExpect(status().isNotFound());
        getJson(stranger, PROGRAMS).andExpect(jsonPath("$.data.totalElements").value(0));
    }
}
