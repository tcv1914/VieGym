package com.viegym.backend.workout;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Phân tích tập luyện (docs/53 D7) và độ hồi phục nhóm cơ (D8). */
class WorkoutAnalyticsIntegrationTests extends WorkoutTestSupport {
    private static final String ANALYTICS = "/api/v1/progress/analytics";
    private static final String RECOVERY = "/api/v1/progress/recovery";
    private final Map<String, String> patterns = new HashMap<>();

    @BeforeEach
    void patterns() {
        for (String id : List.of(PUSH_UP, GOBLET_SQUAT, LAT_PULLDOWN)) {
            patterns.put(id, jdbc.queryForObject("select movement_pattern from exercises where id = ?::uuid",
                String.class, id));
        }
        jdbc.update("update exercises set movement_pattern = 'HORIZONTAL_PUSH' where id = ?::uuid", PUSH_UP);
        jdbc.update("update exercises set movement_pattern = 'SQUAT' where id = ?::uuid", GOBLET_SQUAT);
        jdbc.update("update exercises set movement_pattern = 'VERTICAL_PULL' where id = ?::uuid", LAT_PULLDOWN);
    }

    @AfterEach
    void restore() {
        patterns.forEach((id, p) -> jdbc.update("update exercises set movement_pattern = ? where id = ?::uuid", p, id));
    }

    /** Buổi thủ công hoàn thành hôm nay với các bài cho sẵn; trả [scheduleId, logId]. */
    private String[] workout(String token, Map<?, ?>... exercises) throws Exception {
        String scheduleId = manualSchedule(token, "Phân tích", today());
        String sessionId = startSession(token, scheduleId);
        String logId = JsonPath.read(body(finish(token, sessionId, finishBody(exercises), null)
            .andExpect(status().isCreated())), "$.data.workoutLogId");
        return new String[] {scheduleId, logId};
    }

    @Test
    void weekAnalyticsTotalsSplitOverloadAndCompletion() throws Exception {
        String token = newUser();
        LocalDate today = today();
        LocalDate from = WorkoutScheduleService.weekStart(today);
        // Tuần trước: 200 kg kéo.
        String[] previous = workout(token, done(LAT_PULLDOWN, List.of(set(1, 10, 20.0))));
        jdbc.update("update workout_logs set workout_date = ? where id = ?::uuid", from.minusWeeks(1), previous[1]);
        jdbc.update("update workout_schedules set scheduled_date = ? where id = ?::uuid", from.minusWeeks(1), previous[0]);
        // Tuần này: 400 chân + 300 kéo + 100 đẩy (+ 1 hiệp không hoàn thành, không tính).
        Map<String, Object> skipped = set(3, 10, 20.0);
        skipped.put("completed", false);
        workout(token, done(GOBLET_SQUAT, List.of(set(1, 10, 20.0), set(2, 10, 20.0), skipped)),
            done(LAT_PULLDOWN, List.of(set(1, 10, 30.0))), done(PUSH_UP, List.of(set(1, 10, 10.0))));
        String missed = manualSchedule(token, "Bỏ lỡ", today);
        jdbc.update("update workout_schedules set status = 'MISSED' where id = ?::uuid", missed);
        manualSchedule(token, "Còn chờ", today); // PLANNED không vào mẫu số

        String view = body(getJson(token, ANALYTICS + "?range=WEEK").andExpect(status().isOk())
            .andExpect(jsonPath("$.data.range").value("WEEK"))
            .andExpect(jsonPath("$.data.from").value(from.toString()))
            .andExpect(jsonPath("$.data.to").value(today.toString()))
            .andExpect(jsonPath("$.data.totals.workouts").value(1))
            .andExpect(jsonPath("$.data.totals.completedSets").value(4))
            // Kỳ trước: tuần trước căn từ Thứ Hai, cùng số ngày với phần đã qua của tuần này.
            .andExpect(jsonPath("$.data.previous.from").value(from.minusWeeks(1).toString()))
            .andExpect(jsonPath("$.data.previous.to").value(from.minusWeeks(1)
                .plusDays(today.toEpochDay() - from.toEpochDay()).toString()))
            .andExpect(jsonPath("$.data.split.PUSH.pct").value(12.5))
            .andExpect(jsonPath("$.data.split.PULL.pct").value(37.5))
            .andExpect(jsonPath("$.data.split.LEGS.pct").value(50.0))
            .andExpect(jsonPath("$.data.split.OTHER.pct").value(0.0))
            .andExpect(jsonPath("$.data.completion.completed").value(1))
            .andExpect(jsonPath("$.data.completion.eligible").value(2))
            .andExpect(jsonPath("$.data.completion.rate").value(0.5))
            .andExpect(jsonPath("$.data.volumeSeries[0].date").value(from.toString()))
            .andExpect(jsonPath("$.data.volumeSeries[0].weekStart").doesNotExist()));
        assertThat(((Number) JsonPath.read(view, "$.data.totals.volumeKg")).doubleValue()).isEqualTo(800.0);
        assertThat(((Number) JsonPath.read(view, "$.data.previous.volumeKg")).doubleValue()).isEqualTo(200.0);
        assertThat(((Number) JsonPath.read(view, "$.data.progressiveOverloadPct")).doubleValue()).isEqualTo(300.0);
        assertThat((List<?>) JsonPath.read(view, "$.data.volumeSeries"))
            .hasSize((int) (today.toEpochDay() - from.toEpochDay() + 1));

        // Quý: chuỗi theo tuần (weekStart), không có date.
        getJson(token, ANALYTICS + "?range=QUARTER").andExpect(status().isOk())
            .andExpect(jsonPath("$.data.volumeSeries[0].weekStart").exists())
            .andExpect(jsonPath("$.data.volumeSeries[0].date").doesNotExist());
        getJson(token, ANALYTICS + "?range=YEAR").andExpect(status().isBadRequest());
    }

    @Test
    void emptyAnalyticsHasNullRates() throws Exception {
        String token = newUser();
        getJson(token, ANALYTICS).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.range").value("WEEK"))
            .andExpect(jsonPath("$.data.progressiveOverloadPct").value(nullValue()))
            .andExpect(jsonPath("$.data.completion.rate").value(nullValue()))
            .andExpect(jsonPath("$.data.totals.workouts").value(0));
    }

    @Test
    void recoveryFollowsLastTrainingOfPrimaryMuscles() throws Exception {
        String token = newUser();
        List<String> squatPrimary = jdbc.queryForList("""
            select mg.code from exercise_muscle_groups em join muscle_groups mg on mg.id = em.muscle_group_id
            where em.exercise_id = ?::uuid and em.role = 'PRIMARY' and mg.region <> 'CARDIO'
            """, String.class, GOBLET_SQUAT);
        assertThat(squatPrimary).isNotEmpty();
        String code = squatPrimary.get(0);

        String all = body(getJson(token, RECOVERY).andExpect(status().isOk()));
        int groups = count("select count(*) from muscle_groups where is_active and region <> 'CARDIO'");
        assertThat((List<?>) JsonPath.read(all, "$.data")).hasSize(groups);
        assertThat((List<String>) JsonPath.read(all, "$.data[*].status")).containsOnly("READY");

        String[] w = workout(token, done(GOBLET_SQUAT, List.of(set(1, 10, 20.0))));
        String path = "$.data[?(@.code=='" + code + "')]";
        String fresh = body(getJson(token, RECOVERY));
        int hours = ((List<Integer>) JsonPath.read(fresh, path + ".recoveryHours")).get(0);
        assertThat(hours).isIn(48, 72);
        assertThat((List<String>) JsonPath.read(fresh, path + ".status")).containsExactly("RECOVERING");
        assertThat((List<Integer>) JsonPath.read(fresh, path + ".recoveryPct")).containsExactly(0);
        assertThat((List<Integer>) JsonPath.read(fresh, path + ".hoursSince")).containsExactly(0);

        // Lùi buổi tập về 60% thời gian hồi phục → PARTIAL; quá thời gian → READY.
        jdbc.update("update workout_logs set completed_at = now() - make_interval(hours => ?) where id = ?::uuid",
            hours * 6 / 10, w[1]);
        String partial = body(getJson(token, RECOVERY));
        assertThat((List<String>) JsonPath.read(partial, path + ".status")).containsExactly("PARTIAL");
        assertThat(((List<Integer>) JsonPath.read(partial, path + ".recoveryPct")).get(0)).isBetween(59, 60);
        jdbc.update("update workout_logs set completed_at = now() - make_interval(hours => ?) where id = ?::uuid",
            hours + 1, w[1]);
        getJson(token, RECOVERY).andExpect(jsonPath(path + ".status").value("READY"))
            .andExpect(jsonPath(path + ".recoveryPct").value(100));
        // Ngoài cửa sổ 14 ngày → như chưa tập.
        jdbc.update("update workout_logs set completed_at = now() - interval '15 days' where id = ?::uuid", w[1]);
        String old = body(getJson(token, RECOVERY));
        assertThat((List<Object>) JsonPath.read(old, path + ".lastTrainedAt")).containsOnlyNulls();
        assertThat((List<String>) JsonPath.read(old, path + ".status")).containsExactly("READY");
    }
}
