package com.viegym.backend.dashboard;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.viegym.backend.TestAccounts;
import com.viegym.backend.TestcontainersConfiguration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

/** GET /dashboard (API_specs dòng 927–968, docs/52 D6) và GET /progress/summary (D4) trên PostgreSQL thật. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class DashboardIntegrationTests {
    private static final String DASHBOARD = "/api/v1/dashboard";
    private static final String PROGRESS = "/api/v1/progress/summary";
    private static final String PASSWORD = "Matkhau123";
    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String PUSH_UP = "485e3b1c-daf3-5a2c-9b07-7093d2b0987d";
    private static final String GOBLET_SQUAT = "2e724aa8-9b90-521e-afcd-f91c25632d60";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    private final List<String> fixtureFoods = new ArrayList<>();

    @AfterEach
    void removeFixtureFoods() {
        for (String id : fixtureFoods) {
            jdbc.update("delete from meal_entries where food_id = ?::uuid", id);
            jdbc.update("delete from foods where id = ?::uuid", id);
        }
    }

    @Test
    void newUserGetsSpecShapeWithMissingDataAndNoFakeValues() throws Exception {
        String token = newUser();
        dashboard(token, null).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.date").value(today().toString()))
            .andExpect(jsonPath("$.data.nutrition.target").value(nullValue()))
            .andExpect(jsonPath("$.data.nutrition.consumed").value(nullValue()))
            .andExpect(jsonPath("$.data.nutrition.remaining").value(nullValue()))
            .andExpect(jsonPath("$.data.nutrition.hasMealPlan").value(false))
            .andExpect(jsonPath("$.data.workout.today", hasSize(0)))
            .andExpect(jsonPath("$.data.workout.next").value(nullValue()))
            .andExpect(jsonPath("$.data.workout.completion.windowFrom").value(today().minusDays(2).toString()))
            .andExpect(jsonPath("$.data.workout.completion.windowTo").value(today().toString()))
            .andExpect(jsonPath("$.data.workout.completion.scheduledEligible").value(0))
            .andExpect(jsonPath("$.data.workout.completion.completedEligible").value(0))
            .andExpect(jsonPath("$.data.workout.completion.rate").value(nullValue()))
            .andExpect(jsonPath("$.data.body.currentWeightKg").value(nullValue()))
            .andExpect(jsonPath("$.data.body.bmi").value(nullValue()))
            .andExpect(jsonPath("$.data.body.trend").value(nullValue()))
            .andExpect(jsonPath("$.data.recommendations", hasSize(0)))
            .andExpect(jsonPath("$.data.missingData", contains("HEALTH_PROFILE", "MEAL_PLAN", "WORKOUT_SCHEDULE")))
            .andExpect(jsonPath("$.data.generatedAt").isString());
    }

    @Test
    void fullDayCombinesTargetConsumedWorkoutAndBody() throws Exception {
        String token = newUser();
        createProfile(token);
        // Cân nặng hôm qua 71 → hôm nay 70.2 (log onboarding): trend 30 ngày DOWN.
        call(put("/api/v1/weight-logs/" + today().minusDays(1)), token, Map.of("weightKg", 71))
            .andExpect(status().isCreated());
        String rice = fixtureFood("Cơm test", "500", "10", "100", "5");
        addEntry(token, today(), "LUNCH", rice, 1);
        String entry = JsonPath.read(body(call(get("/api/v1/meal-plans"), token, null)), "$.data.meals[1].entries[0].id");
        call(put("/api/v1/meal-plans/entries/" + entry + "/eaten"), token, Map.of("eaten", true))
            .andExpect(status().isOk());
        addEntry(token, today(), "DINNER", rice, 1);

        String day = workoutDay(token);
        String done = schedule(token, day, today(), "PLANNED");
        logWorkout(token, done);
        schedule(token, day, today().minusDays(2), "PLANNED"); // quá cutoff + grace → MISSED, vào mẫu số
        schedule(token, day, today().minusDays(1), "CANCELLED"); // loại
        String upcoming = schedule(token, day, today().plusDays(2), "PLANNED");

        dashboard(token, null).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.nutrition.target.caloriesKcal").value(2849.94))
            .andExpect(jsonPath("$.data.nutrition.target.proteinG").value(140.4))
            // Thực đơn 2 món, chỉ tích 1 món: "đã ăn" chỉ cộng món đã tích (500), không phải tổng thực đơn (1000).
            .andExpect(jsonPath("$.data.nutrition.consumed.caloriesKcal").value(500.0))
            .andExpect(jsonPath("$.data.nutrition.consumed.proteinG").value(10.0))
            .andExpect(jsonPath("$.data.nutrition.remaining.caloriesKcal").value(2349.94))
            .andExpect(jsonPath("$.data.nutrition.remaining.carbsG").value(293.96))
            .andExpect(jsonPath("$.data.nutrition.hasMealPlan").value(true))
            .andExpect(jsonPath("$.data.workout.today", hasSize(1)))
            .andExpect(jsonPath("$.data.workout.today[0].scheduleId").value(done))
            .andExpect(jsonPath("$.data.workout.today[0].status").value("COMPLETED"))
            .andExpect(jsonPath("$.data.workout.next.scheduleId").value(upcoming))
            .andExpect(jsonPath("$.data.workout.completion.scheduledEligible").value(2))
            .andExpect(jsonPath("$.data.workout.completion.completedEligible").value(1))
            .andExpect(jsonPath("$.data.workout.completion.rate").value(0.5))
            .andExpect(jsonPath("$.data.body.currentWeightKg").value(70.2))
            .andExpect(jsonPath("$.data.body.bmi").value(23.59))
            .andExpect(jsonPath("$.data.body.trend").value("DOWN"))
            .andExpect(jsonPath("$.data.missingData", hasSize(0)));
    }

    @Test
    void scheduledTodayIsNotYetEligibleAndDateParamIsValidated() throws Exception {
        String token = newUser();
        String day = workoutDay(token);
        schedule(token, day, today(), "PLANNED");
        dashboard(token, null)
            .andExpect(jsonPath("$.data.workout.today", hasSize(1)))
            .andExpect(jsonPath("$.data.workout.next.scheduledDate").value(today().toString()))
            .andExpect(jsonPath("$.data.workout.completion.scheduledEligible").value(0))
            .andExpect(jsonPath("$.data.workout.completion.rate").value(nullValue()))
            .andExpect(jsonPath("$.data.missingData", contains("HEALTH_PROFILE", "MEAL_PLAN")));
        dashboard(token, LocalDate.of(1999, 12, 31)).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors[?(@.field=='date')]").exists());
    }

    @Test
    void progressSummaryCountsTodaysWorkout() throws Exception {
        String token = newUser();
        createProfile(token);
        call(put("/api/v1/health/profile"), token, """
            {"dateOfBirth":"%s","gender":"MALE","calculationSex":"MALE","heightCm":172.5,"targetWeightKg":68,
             "activityLevel":"MODERATE","fitnessGoal":"LOSE_WEIGHT","trainingExperience":"BEGINNER"}
            """.formatted(today().minusYears(28))).andExpect(status().isOk());
        String day = workoutDay(token);
        logWorkout(token, schedule(token, day, today(), "PLANNED"));

        // Goblet squat 10×20 + 10×20 + 8×22.5 = 580; chống đẩy 0 kg; 45 phút.
        call(get(PROGRESS), token, null).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.streak.currentDays").value(1))
            .andExpect(jsonPath("$.data.streak.longestDays").value(1))
            .andExpect(jsonPath("$.data.last7Days", hasSize(7)))
            .andExpect(jsonPath("$.data.last7Days[0].date").value(today().minusDays(6).toString()))
            .andExpect(jsonPath("$.data.last7Days[0].workouts").value(0))
            .andExpect(jsonPath("$.data.last7Days[0].volumeKg").value(0.0))
            .andExpect(jsonPath("$.data.last7Days[0].isToday").value(false))
            .andExpect(jsonPath("$.data.last7Days[6].date").value(today().toString()))
            .andExpect(jsonPath("$.data.last7Days[6].isToday").value(true))
            .andExpect(jsonPath("$.data.last7Days[6].workouts").value(1))
            .andExpect(jsonPath("$.data.last7Days[6].volumeKg").value(580.0))
            .andExpect(jsonPath("$.data.last7Days[6].durationMinutes").value(45))
            .andExpect(jsonPath("$.data.weekTotals.workouts").value(1))
            .andExpect(jsonPath("$.data.weekTotals.volumeKg").value(580.0))
            .andExpect(jsonPath("$.data.weekTotals.durationMinutes").value(45))
            .andExpect(jsonPath("$.data.body.currentWeightKg").value(70.2))
            .andExpect(jsonPath("$.data.body.targetWeightKg").value(68.0))
            .andExpect(jsonPath("$.data.body.bmi").value(23.59));

        String fresh = newUser();
        call(get(PROGRESS), fresh, null).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.streak.currentDays").value(0))
            .andExpect(jsonPath("$.data.weekTotals.workouts").value(0))
            .andExpect(jsonPath("$.data.body.currentWeightKg").value(nullValue()));
    }

    // ---------- helpers ----------

    private static LocalDate today() {
        return LocalDate.now(ZONE);
    }

    private String fixtureFood(String name, String kcal, String protein, String carbs, String fat) {
        String code = "TEST-" + UUID.randomUUID().toString().substring(0, 8);
        String id = jdbc.queryForObject("""
            insert into foods (code, slug, name, search_name, category_id, category, serving_amount, serving_description,
                               calories_per_serving, protein_g_per_serving, carbs_g_per_serving, fat_g_per_serving, data_quality, source)
            values (?, 'test-' || gen_random_uuid(), ?, ?, (select id from food_categories order by sort_order limit 1), 'Test', 1, '1 phần test',
                    ?::numeric, ?::numeric, ?::numeric, ?::numeric, 'SOURCED', 'Fixture test đợt 4')
            returning id::text
            """, String.class, code, name, name.toLowerCase(), kcal, protein, carbs, fat);
        fixtureFoods.add(id);
        return id;
    }

    private String newUser() throws Exception {
        String email = "d" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        TestAccounts.signUp(jdbc, email, PASSWORD, "Test");
        String body = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD)))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.accessToken");
    }

    private ResultActions call(MockHttpServletRequestBuilder request, String token, Object body) throws Exception {
        request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON)
                .content(body instanceof String s ? s : JSON.writeValueAsString(body));
        }
        return mvc.perform(request);
    }

    private ResultActions dashboard(String token, LocalDate date) throws Exception {
        return call(get(DASHBOARD + (date == null ? "" : "?date=" + date)), token, null);
    }

    private static String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString();
    }

    private void addEntry(String token, LocalDate date, String mealType, String foodId, double servings)
        throws Exception {
        call(post("/api/v1/meal-plans/{date}/entries", date), token,
            Map.of("mealType", mealType, "foodId", foodId, "servingMultiplier", servings))
            .andExpect(status().isCreated());
    }

    /** Ví dụ API_specs (28 tuổi): target 2849.94 kcal, protein 140.4, carbs 393.96; log hôm nay 70.2 kg. */
    private void createProfile(String token) throws Exception {
        call(post("/api/v1/health/profile"), token, """
            {"dateOfBirth":"%s","gender":"MALE","calculationSex":"MALE","heightCm":172.5,"currentWeightKg":70.2,
             "activityLevel":"MODERATE","fitnessGoal":"GAIN_MUSCLE","trainingExperience":"INTERMEDIATE"}
            """.formatted(today().minusYears(28))).andExpect(status().isCreated());
    }

    /** Giáo án 1 buổi "Buổi A" (Goblet Squat, Chống đẩy); trả id buổi. */
    private String workoutDay(String token) throws Exception {
        Map<String, Object> program = Map.of("name", "Dashboard", "days", List.of(Map.of("name", "Buổi A",
            "exercises", List.of(
                Map.of("exerciseId", GOBLET_SQUAT, "targetSets", 3, "targetReps", 10, "restSeconds", 90),
                Map.of("exerciseId", PUSH_UP, "targetSets", 3, "targetReps", 12, "restSeconds", 60)))));
        String created = body(call(post("/api/v1/workout-programs"), token, program).andExpect(status().isCreated()));
        return JsonPath.read(created, "$.data.days[0].id");
    }

    /** Tạo lịch hôm nay qua API rồi dời sang {@code date} (API không cho tạo lịch quá khứ). */
    private String schedule(String token, String dayId, LocalDate date, String status) throws Exception {
        String created = body(call(post("/api/v1/workout-schedules"), token,
            Map.of("workoutDayId", dayId, "scheduledDate", today().toString())).andExpect(status().isCreated()));
        String id = JsonPath.read(created, "$.data.id");
        jdbc.update("update workout_schedules set scheduled_date = ?, status = ? where id = ?::uuid", date, status, id);
        return id;
    }

    private static Map<String, Object> set(int setNumber, int reps, double kg) {
        return Map.of("setNumber", setNumber, "reps", reps, "weightKg", kg);
    }

    /** Buổi thật (2 bài × 3 hiệp, 45 phút) cho lịch hôm nay qua session start → finish → lịch COMPLETED. */
    private void logWorkout(String token, String scheduleId) throws Exception {
        String session = JsonPath.read(body(call(post("/api/v1/workout-sessions/" + scheduleId + "/start"), token, null)
            .andExpect(status().isCreated())), "$.data.id");
        jdbc.update("update workout_sessions set started_at = now() - interval '45 minutes' where id = ?::uuid", session);
        Map<String, Object> log = new HashMap<>();
        log.put("exercises", List.of(
            Map.of("exerciseId", GOBLET_SQUAT, "sets", List.of(set(1, 10, 20), set(2, 10, 20), set(3, 8, 22.5))),
            Map.of("exerciseId", PUSH_UP, "sets", List.of(set(1, 12, 0), set(2, 10, 0), set(3, 10, 0)))));
        call(post("/api/v1/workout-sessions/" + session + "/finish"), token, log).andExpect(status().isCreated());
    }
}
