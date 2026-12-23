package com.viegym.backend.health;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.viegym.backend.TestAccounts;
import com.viegym.backend.TestcontainersConfiguration;
import com.viegym.backend.health.repository.NutritionTargetRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** API_specs.md §3 GET/POST/PUT /health/profile, GET /health/metrics (docs/52 4A, D1–D3) trên PostgreSQL thật. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class HealthProfileIntegrationTests {
    private static final String PROFILE = "/api/v1/health/profile";
    private static final String METRICS = "/api/v1/health/metrics";
    private static final String PASSWORD = "Matkhau123";
    private static final ZoneId USER_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoSpyBean
    NutritionTargetRepository targetRepository;

    @Test
    void withoutProfileEverythingIsProfileRequired() throws Exception {
        Account a = newAccount();
        call(get(PROFILE), a.access, null).andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("HEALTH_PROFILE_REQUIRED"));
        call(get(METRICS), a.access, null).andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("HEALTH_PROFILE_REQUIRED"));
        call(put(PROFILE), a.access, updateBody("MALE", "GAIN_MUSCLE")).andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("HEALTH_PROFILE_REQUIRED"));
        call(get("/api/v1/users/me"), a.access, null)
            .andExpect(jsonPath("$.data.onboarding.healthProfileCompleted").value(false));
    }

    // Ví dụ API_specs §3 (tuổi 28). tdee/calories theo quy tắc làm tròn bước cuối: 2549.94/2849.94 (xem
    // HealthCalculatorTest — spec ghi 2549.95/2849.95).
    @Test
    void postCreatesProfileInitialWeightLogAndTarget() throws Exception {
        Account a = newAccount();
        LocalDate today = LocalDate.now(USER_ZONE);
        call(post(PROFILE), a.access, createBody(today.minusYears(28), "MALE", "70.2"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.profile.dateOfBirth").value(today.minusYears(28).toString()))
            .andExpect(jsonPath("$.data.profile.gender").value("MALE"))
            .andExpect(jsonPath("$.data.profile.calculationSex").value("MALE"))
            .andExpect(jsonPath("$.data.profile.heightCm").value(172.5))
            .andExpect(jsonPath("$.data.profile.currentWeightKg").value(70.2))
            .andExpect(jsonPath("$.data.profile.targetWeightKg").value(75.0))
            .andExpect(jsonPath("$.data.profile.trainingExperience").value("INTERMEDIATE"))
            .andExpect(jsonPath("$.data.profile.calculationVersion").value("health-v1"))
            .andExpect(jsonPath("$.data.profile.calculatedAt").isString())
            .andExpect(jsonPath("$.data.calculationStatus").value("COMPLETE"))
            .andExpect(jsonPath("$.data.incompleteReason").value(Matchers.nullValue()))
            .andExpect(jsonPath("$.data.metrics.bmi").value(23.59))
            .andExpect(jsonPath("$.data.metrics.bmrKcal").value(1645.13))
            .andExpect(jsonPath("$.data.metrics.tdeeKcal").value(2549.94))
            .andExpect(jsonPath("$.data.nutritionTarget.caloriesKcal").value(2849.94))
            .andExpect(jsonPath("$.data.nutritionTarget.proteinG").value(140.4))
            .andExpect(jsonPath("$.data.nutritionTarget.carbsG").value(393.96))
            .andExpect(jsonPath("$.data.nutritionTarget.fatG").value(79.17));

        // WeightLog đầu tiên = hôm nay theo timezone user; một target hiện hành.
        assertThat(jdbc.queryForObject("select weight_kg from weight_logs where user_id = ? and logged_date = ?",
            BigDecimal.class, a.id, today)).isEqualByComparingTo("70.2");
        assertThat(countRows("nutrition_targets", a.id)).isEqualTo(1);

        call(get(PROFILE), a.access, null).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.metrics.bmi").value(23.59))
            .andExpect(jsonPath("$.data.nutritionTarget.caloriesKcal").value(2849.94));
        call(get(METRICS), a.access, null).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.calculationStatus").value("COMPLETE"))
            .andExpect(jsonPath("$.data.bmi").value(23.59))
            .andExpect(jsonPath("$.data.bmrKcal").value(1645.13))
            .andExpect(jsonPath("$.data.tdeeKcal").value(2549.94))
            .andExpect(jsonPath("$.data.nutritionTarget.proteinG").value(140.4))
            .andExpect(jsonPath("$.data.calculationVersion").value("health-v1"))
            .andExpect(jsonPath("$.data.calculatedAt").isString());
        call(get("/api/v1/users/me"), a.access, null)
            .andExpect(jsonPath("$.data.onboarding.healthProfileCompleted").value(true));
        loginRequest(a.email).andExpect(jsonPath("$.data.user.onboarding.healthProfileCompleted").value(true));
    }

    @Test
    void secondPostIsConflictAndChangesNothing() throws Exception {
        Account a = newAccount();
        LocalDate dob = LocalDate.now(USER_ZONE).minusYears(28);
        call(post(PROFILE), a.access, createBody(dob, "MALE", "70.2")).andExpect(status().isCreated());
        call(post(PROFILE), a.access, createBody(dob, "MALE", "90")).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("HEALTH_PROFILE_ALREADY_EXISTS"));
        call(get(PROFILE), a.access, null).andExpect(jsonPath("$.data.profile.currentWeightKg").value(70.2));
        assertThat(countRows("health_profiles", a.id)).isEqualTo(1);
    }

    @Test
    void putRecalculatesAtomicallyAndKeepsWeight() throws Exception {
        Account a = newAccount();
        call(post(PROFILE), a.access, createBody(LocalDate.now(USER_ZONE).minusYears(28), "MALE", "70.2"))
            .andExpect(status().isCreated());
        // MAINTAIN_WEIGHT: calories = TDEE 2549.94375 → 2549.94; protein 70.2 × 1.4 = 98.28;
        // fat 637.4859375 / 9 = 70.83…; carbs (2549.94375 − 393.12 − 637.4859375) / 4 = 379.8344…
        call(put(PROFILE), a.access, updateBody("MALE", "MAINTAIN_WEIGHT"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.profile.fitnessGoal").value("MAINTAIN_WEIGHT"))
            .andExpect(jsonPath("$.data.profile.currentWeightKg").value(70.2))
            .andExpect(jsonPath("$.data.profile.targetWeightKg").value(Matchers.nullValue()))
            .andExpect(jsonPath("$.data.calculationStatus").value("COMPLETE"))
            .andExpect(jsonPath("$.data.nutritionTarget.caloriesKcal").value(2549.94))
            .andExpect(jsonPath("$.data.nutritionTarget.proteinG").value(98.28))
            .andExpect(jsonPath("$.data.nutritionTarget.fatG").value(70.83))
            .andExpect(jsonPath("$.data.nutritionTarget.carbsG").value(379.83));
        assertThat(countRows("nutrition_targets", a.id)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select calories_kcal from nutrition_targets where user_id = ?",
            BigDecimal.class, a.id)).isEqualByComparingTo("2549.94");

        // currentWeightKg bị từ chối (chỉ đổi qua weight log); client gửi metric thì bị bỏ qua.
        String withWeight = updateBody("MALE", "GAIN_MUSCLE").replaceFirst("\\{", "{\"currentWeightKg\":80,");
        call(put(PROFILE), a.access, withWeight).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
            .andExpect(jsonPath("$.errors[?(@.field=='currentWeightKg')]").exists());
        String forged = updateBody("MALE", "GAIN_MUSCLE").replaceFirst("\\{",
            "{\"bmi\":1,\"bmrKcal\":1,\"nutritionTarget\":{\"caloriesKcal\":9999},");
        call(put(PROFILE), a.access, forged).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.metrics.bmi").value(23.59))
            .andExpect(jsonPath("$.data.nutritionTarget.caloriesKcal").value(2849.94));
    }

    @Test
    void unspecifiedCalculationSexIsIncompleteAndRemovesTarget() throws Exception {
        Account a = newAccount();
        call(post(PROFILE), a.access, createBody(LocalDate.now(USER_ZONE).minusYears(28), "MALE", "70.2"))
            .andExpect(status().isCreated());
        assertThat(countRows("nutrition_targets", a.id)).isEqualTo(1);

        call(put(PROFILE), a.access, updateBody("UNSPECIFIED", "GAIN_MUSCLE"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.profile.gender").value("MALE"))
            .andExpect(jsonPath("$.data.profile.calculationSex").value("UNSPECIFIED"))
            .andExpect(jsonPath("$.data.calculationStatus").value("INCOMPLETE"))
            .andExpect(jsonPath("$.data.incompleteReason").value("CALCULATION_SEX_REQUIRED"))
            .andExpect(jsonPath("$.data.metrics.bmi").value(23.59))
            .andExpect(jsonPath("$.data.metrics.bmrKcal").value(Matchers.nullValue()))
            .andExpect(jsonPath("$.data.metrics.tdeeKcal").value(Matchers.nullValue()))
            .andExpect(jsonPath("$.data.nutritionTarget").value(Matchers.nullValue()));
        assertThat(countRows("nutrition_targets", a.id)).isZero();
        call(get(METRICS), a.access, null)
            .andExpect(jsonPath("$.data.incompleteReason").value("CALCULATION_SEX_REQUIRED"))
            .andExpect(jsonPath("$.data.nutritionTarget").value(Matchers.nullValue()));
    }

    @Test
    void underEighteenIsSavedAsUnsupportedAge() throws Exception {
        Account a = newAccount();
        LocalDate dob = LocalDate.now(USER_ZONE).minusYears(18).plusDays(1);
        call(post(PROFILE), a.access, createBody(dob, "MALE", "70.2"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.calculationStatus").value("INCOMPLETE"))
            .andExpect(jsonPath("$.data.incompleteReason").value("UNSUPPORTED_AGE"))
            .andExpect(jsonPath("$.data.metrics.bmi").value(23.59))
            .andExpect(jsonPath("$.data.nutritionTarget").value(Matchers.nullValue()));
        assertThat(countRows("nutrition_targets", a.id)).isZero();
        assertThat(countRows("weight_logs", a.id)).isEqualTo(1);
    }

    @Test
    void lowCaloriesKeepBmrTdeeWithoutTarget() throws Exception {
        Account a = newAccount();
        // Nữ 30 tuổi, 160 cm, 55 kg, SEDENTARY, LOSE_WEIGHT → 1086.8 kcal < 1200.
        String body = """
            {"dateOfBirth":"%s","gender":"FEMALE","calculationSex":"FEMALE","heightCm":160,"currentWeightKg":55,
             "activityLevel":"SEDENTARY","fitnessGoal":"LOSE_WEIGHT","trainingExperience":"BEGINNER"}
            """.formatted(LocalDate.now(USER_ZONE).minusYears(30));
        call(post(PROFILE), a.access, body).andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.incompleteReason").value("CALORIES_BELOW_SAFETY_THRESHOLD"))
            .andExpect(jsonPath("$.data.metrics.bmrKcal").value(1239.0))
            .andExpect(jsonPath("$.data.metrics.tdeeKcal").value(1486.8))
            .andExpect(jsonPath("$.data.nutritionTarget").value(Matchers.nullValue()));
    }

    @Test
    void invalidInputIsRejectedWithFieldErrors() throws Exception {
        Account a = newAccount();
        LocalDate today = LocalDate.now(USER_ZONE);
        record Case(String field, String json) {
        }
        String valid = createBody(today.minusYears(28), "MALE", "70.2");
        List<Case> cases = List.of(
            new Case("dateOfBirth", createBody(today.plusDays(1), "MALE", "70.2")),
            new Case("dateOfBirth", createBody(today.minusYears(101), "MALE", "70.2")),
            new Case("currentWeightKg", createBody(today.minusYears(28), "MALE", "29.9")),
            new Case("currentWeightKg", createBody(today.minusYears(28), "MALE", "70.255")),
            new Case("heightCm", valid.replace("\"heightCm\":172.5", "\"heightCm\":99")),
            new Case("trainingExperience", valid.replace(",\"trainingExperience\":\"INTERMEDIATE\"", "")),
            new Case("calculationSex", valid.replace("\"calculationSex\":\"MALE\"", "\"calculationSex\":\"OTHER\"")),
            new Case("fitnessGoal", valid.replace("GAIN_MUSCLE", "MAINTAIN")));
        for (Case c : cases) {
            call(post(PROFILE), a.access, c.json).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[?(@.field=='" + c.field + "')]").exists());
        }
        assertThat(countRows("health_profiles", a.id)).isZero();
        assertThat(countRows("weight_logs", a.id)).isZero();
    }

    // Giảm cân: mục tiêu phải nhẹ hơn cân hiện tại; tăng cân: phải nặng hơn (createBody: targetWeightKg 75).
    @Test
    void targetWeightMustMatchGoalDirection() throws Exception {
        Account a = newAccount();
        LocalDate dob = LocalDate.now(USER_ZONE).minusYears(28);
        String lose = createBody(dob, "MALE", "70.2").replace("GAIN_MUSCLE", "LOSE_WEIGHT");
        String gainBelow = createBody(dob, "MALE", "80").replace("GAIN_MUSCLE", "GAIN_WEIGHT");
        for (String body : List.of(lose, gainBelow)) {
            call(post(PROFILE), a.access, body).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[?(@.field=='targetWeightKg')]").exists());
        }
        assertThat(countRows("health_profiles", a.id)).isZero();

        call(post(PROFILE), a.access, lose.replace("\"targetWeightKg\":75", "\"targetWeightKg\":65"))
            .andExpect(status().isCreated());
        String update = updateBody("MALE", "LOSE_WEIGHT").replaceFirst("\\{", "{\"targetWeightKg\":75,");
        call(put(PROFILE), a.access, update).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
            .andExpect(jsonPath("$.errors[?(@.field=='targetWeightKg')]").exists());
        call(get(PROFILE), a.access, null).andExpect(jsonPath("$.data.profile.targetWeightKg").value(65.0));
    }

    @Test
    void concurrentPostsCreateOneProfile() throws Exception {
        Account a = newAccount();
        String body = createBody(LocalDate.now(USER_ZONE).minusYears(30), "MALE", "70");
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Callable<Integer> task = () -> {
                start.await();
                return call(post(PROFILE), a.access, body).andReturn().getResponse().getStatus();
            };
            Future<Integer> first = pool.submit(task);
            Future<Integer> second = pool.submit(task);
            start.countDown();
            assertThat(List.of(first.get(), second.get())).containsExactlyInAnyOrder(201, 409);
        } finally {
            pool.shutdownNow();
        }
        assertThat(countRows("health_profiles", a.id)).isEqualTo(1);
        assertThat(countRows("nutrition_targets", a.id)).isEqualTo(1);
        assertThat(countRows("weight_logs", a.id)).isEqualTo(1);
    }

    @Test
    void failureWhileSavingTargetRollsBackEverything() throws Exception {
        Account a = newAccount();
        doThrow(new IllegalStateException("lỗi giả lập")).when(targetRepository).save(any());
        call(post(PROFILE), a.access, createBody(LocalDate.now(USER_ZONE).minusYears(28), "MALE", "70.2"))
            .andExpect(status().isInternalServerError());
        assertThat(countRows("health_profiles", a.id)).isZero();
        assertThat(countRows("weight_logs", a.id)).isZero();
        assertThat(countRows("nutrition_targets", a.id)).isZero();
    }

    @Test
    void oldPathsAreGoneAndSessionRequired() throws Exception {
        mvc.perform(get(PROFILE)).andExpect(status().isUnauthorized());
        Account a = newAccount();
        call(get("/api/v1/health-profile/me"), a.access, null).andExpect(status().isNotFound());
    }

    // ---------- helpers ----------

    private record Account(String email, UUID id, String access) {
    }

    private Account newAccount() throws Exception {
        String email = "h" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        TestAccounts.signUp(jdbc, email, PASSWORD, "Test");
        String body = loginRequest(email).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return new Account(email, UUID.fromString(JsonPath.read(body, "$.data.user.id")),
            JsonPath.read(body, "$.data.accessToken"));
    }

    static String createBody(LocalDate dob, String calculationSex, String weightKg) {
        return """
            {"dateOfBirth":"%s","gender":"MALE","calculationSex":"%s","heightCm":172.5,"currentWeightKg":%s,"targetWeightKg":75,"activityLevel":"MODERATE","fitnessGoal":"GAIN_MUSCLE","trainingExperience":"INTERMEDIATE"}
            """.formatted(dob, calculationSex, weightKg).strip();
    }

    private static String updateBody(String calculationSex, String goal) {
        return """
            {"dateOfBirth":"%s","gender":"MALE","calculationSex":"%s","heightCm":172.5,
             "activityLevel":"MODERATE","fitnessGoal":"%s","trainingExperience":"INTERMEDIATE"}
            """.formatted(LocalDate.now(USER_ZONE).minusYears(28), calculationSex, goal);
    }

    private int countRows(String table, UUID userId) {
        return jdbc.queryForObject("select count(*) from " + table + " where user_id = ?", Integer.class, userId);
    }

    private ResultActions loginRequest(String email) throws Exception {
        return mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD)));
    }

    private ResultActions call(MockHttpServletRequestBuilder request, String access, String json) throws Exception {
        request.header(HttpHeaders.AUTHORIZATION, "Bearer " + access);
        if (json != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return mvc.perform(request);
    }
}
