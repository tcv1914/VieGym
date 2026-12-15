package com.viegym.backend.workout;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** docs/47 B: mức tạ dự kiến trong giáo án và tạ lần trước trong chi tiết lịch. */
class WorkoutTargetWeightIntegrationTests extends WorkoutTestSupport {
    private static final String BASE = "/api/v1/workout-programs";
    private static final String SCHEDULES = "/api/v1/workout-schedules";
    private static final String LOGS = "/api/v1/workout-logs";

    private static Map<String, Object> weighted(String id, int sets, int reps, int rest, Object kg) {
        Map<String, Object> e = new HashMap<>(exercise(id, sets, reps, rest));
        e.put("targetWeightKg", kg);
        return e;
    }

    private static Map<String, Object> set(int reps, Object kg) {
        return Map.of("reps", reps, "weightKg", kg);
    }

    private void freeLog(String token, LocalDate date, String exerciseId, Map<?, ?>... sets) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("clientRequestId", UUID.randomUUID().toString());
        body.put("workoutName", "Tự do");
        body.put("workoutDate", date.toString());
        body.put("exercises", List.of(Map.of("exerciseId", exerciseId, "sets", List.of(sets))));
        postJson(token, LOGS, body).andExpect(status().isCreated());
    }

    @Test
    void targetWeightIsSavedUpdatedAndTemplateCopyKeepsNull() throws Exception {
        String token = newUser();
        String program = createProgram(token, Map.of("name", "Có tạ", "days", List.of(
            day("A", weighted(GOBLET_SQUAT, 3, 10, 90, 20.5), exercise(PUSH_UP, 3, 12, 60)))));
        String id = JsonPath.read(program, "$.data.id");
        getJson(token, BASE + "/" + id).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.days[0].exercises[0].targetWeightKg").value(20.5))
            .andExpect(jsonPath("$.data.days[0].exercises[0].lastWeightKg").doesNotExist())
            .andExpect(jsonPath("$.data.days[0].exercises[1].targetWeightKg").doesNotExist());

        Map<String, Object> edit = Map.of("name", "Có tạ", "version", JsonPath.read(program, "$.data.version"),
            "days", List.of(Map.of("id", JsonPath.read(program, "$.data.days[0].id"), "name", "A", "exercises", List.of(
                exercise(GOBLET_SQUAT, 3, 10, 90), weighted(PUSH_UP, 3, 12, 60, 0)))));
        putJson(token, BASE + "/" + id, edit).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.days[0].exercises[0].targetWeightKg").doesNotExist())
            .andExpect(jsonPath("$.data.days[0].exercises[1].targetWeightKg").value(0.0));

        String copy = createProgram(token, Map.of("templateId", FULL_BODY_TEMPLATE));
        List<Object> weights = JsonPath.read(copy, "$.data.days[*].exercises[*].targetWeightKg");
        assertThat(weights).isNotEmpty().containsOnlyNulls();
    }

    @Test
    void targetWeightIsValidated() throws Exception {
        String token = newUser();
        for (Object bad : List.of(-1, 1000, 12.345)) {
            postJson(token, BASE, Map.of("name", "Sai", "days", List.of(
                    day("A", weighted(PUSH_UP, 3, 10, 60, bad)))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[?(@.field=='days[0].exercises[0].targetWeightKg')]").exists());
        }
        postJson(token, BASE, Map.of("name", "Biên", "days", List.of(
                day("A", weighted(PUSH_UP, 3, 10, 60, 999.99)))))
            .andExpect(status().isCreated());
    }

    @Test
    void scheduleDetailShowsHeaviestSetOfMostRecentOwnLog() throws Exception {
        String token = newUser();
        String other = newUser();
        String program = createProgram(token, Map.of("name", "Lịch tạ", "days", List.of(
            day("A", weighted(GOBLET_SQUAT, 3, 10, 90, 22.5), exercise(PUSH_UP, 3, 12, 60)))));
        String dayId = JsonPath.read(program, "$.data.days[0].id");
        String scheduleId = JsonPath.read(createSchedule(token, dayId, today(), null), "$.data.id");

        // Chưa ghi lần nào.
        getJson(token, SCHEDULES + "/" + scheduleId).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.exercises[0].targetWeightKg").value(22.5))
            .andExpect(jsonPath("$.data.exercises[0].lastWeightKg").doesNotExist())
            .andExpect(jsonPath("$.data.exercises[1].lastWeightKg").doesNotExist());

        // Gần nhất theo ngày tập: log hôm qua (max 25), dù log 3 ngày trước tạo sau có tạ nặng hơn.
        freeLog(token, today().minusDays(5), GOBLET_SQUAT, set(10, 40));
        freeLog(token, today().minusDays(1), GOBLET_SQUAT, set(10, 20), set(8, 25), set(6, 15));
        freeLog(token, today().minusDays(3), GOBLET_SQUAT, set(10, 50));
        // Log của người khác không tính.
        freeLog(other, today(), GOBLET_SQUAT, set(5, 100));

        getJson(token, SCHEDULES + "/" + scheduleId).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.exercises[0].exerciseId").value(GOBLET_SQUAT))
            .andExpect(jsonPath("$.data.exercises[0].targetWeightKg").value(22.5))
            .andExpect(jsonPath("$.data.exercises[0].lastWeightKg").value(25.0))
            .andExpect(jsonPath("$.data.exercises[1].lastWeightKg").doesNotExist());

        // Cùng ngày: log tạo sau là lần gần nhất; chống đẩy 0 kg vẫn là một mức tạ.
        freeLog(token, today().minusDays(1), GOBLET_SQUAT, set(10, 30));
        freeLog(token, today().minusDays(2), PUSH_UP, set(12, 0));
        getJson(token, SCHEDULES + "/" + scheduleId).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.exercises[0].lastWeightKg").value(30.0))
            .andExpect(jsonPath("$.data.exercises[1].lastWeightKg").value(0.0));

        // Chi tiết giáo án không tính tạ lần trước.
        getJson(token, BASE + "/" + JsonPath.read(program, "$.data.id")).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.days[0].exercises[0].lastWeightKg").doesNotExist());
    }
}
