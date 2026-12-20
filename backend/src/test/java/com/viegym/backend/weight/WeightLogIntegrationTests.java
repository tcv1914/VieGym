package com.viegym.backend.weight;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.viegym.backend.TestAccounts;
import com.viegym.backend.TestcontainersConfiguration;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import org.hamcrest.Matchers;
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

/** API_specs.md §3 weight-logs (docs/52 4A) trên PostgreSQL thật. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class WeightLogIntegrationTests {
    private static final String LOGS = "/api/v1/weight-logs";
    private static final String PASSWORD = "Matkhau123";
    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    private static LocalDate today() {
        return LocalDate.now(ZONE);
    }

    @Test
    void putLatestDateCreatesThenUpdatesAndRecalculatesMetricsAndTarget() throws Exception {
        Account a = newAccountWithProfile();
        LocalDate yesterday = today().minusDays(1);
        // Profile onboarding đã ghi log hôm nay (70.2). Ghi đè hôm nay → ngày mới nhất → metric tính lại.
        // 80 kg: BMI 80 / 2.975625 = 26.885… → 26.89; BMR 800 + 1078.125 − 140 + 5 = 1743.125 → 1743.13;
        // TDEE 2701.84375 → 2701.84.
        weight(a, today(), "{\"weightKg\":80,\"note\":\" Buổi sáng \"}")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.weightLog.loggedDate").value(today().toString()))
            .andExpect(jsonPath("$.data.weightLog.weightKg").value(80.0))
            .andExpect(jsonPath("$.data.weightLog.note").value("Buổi sáng"))
            .andExpect(jsonPath("$.data.metricsUpdated").value(true))
            .andExpect(jsonPath("$.data.metrics.bmi").value(26.89))
            .andExpect(jsonPath("$.data.metrics.bmrKcal").value(1743.13))
            .andExpect(jsonPath("$.data.metrics.tdeeKcal").value(2701.84))
            .andExpect(jsonPath("$.data.nutritionTargetChanged").value(true));
        profile(a).andExpect(jsonPath("$.data.profile.currentWeightKg").value(80.0))
            .andExpect(jsonPath("$.data.metrics.bmi").value(26.89))
            // Target tính lại theo cân nặng mới (spec §6.4), không còn giá trị lúc onboarding (70.2 kg).
            .andExpect(jsonPath("$.data.nutritionTarget.proteinG").value(Matchers.not(140.4)))
            .andExpect(jsonPath("$.data.nutritionTarget.caloriesKcal").value(Matchers.not(2849.94)));

        // Retry cùng payload: 200, không đổi gì (updated_at giữ nguyên).
        Timestamp before = updatedAt(a, today());
        weight(a, today(), "{\"weightKg\":80,\"note\":\"Buổi sáng\"}").andExpect(status().isOk())
            .andExpect(jsonPath("$.data.weightLog.weightKg").value(80.0));
        assertThat(updatedAt(a, today())).isEqualTo(before);
        assertThat(count(a)).isEqualTo(1);

        // Ngày cũ hơn: tạo mới (201) nhưng không đụng metric hiện tại.
        weight(a, yesterday, "{\"weightKg\":60}")
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.weightLog.loggedDate").value(yesterday.toString()))
            .andExpect(jsonPath("$.data.metricsUpdated").value(false))
            .andExpect(jsonPath("$.data.metrics").value(Matchers.nullValue()))
            .andExpect(jsonPath("$.data.nutritionTargetChanged").value(false));
        weight(a, yesterday, "{\"weightKg\":61}").andExpect(status().isOk())
            .andExpect(jsonPath("$.data.metricsUpdated").value(false));
        profile(a).andExpect(jsonPath("$.data.profile.currentWeightKg").value(80.0))
            .andExpect(jsonPath("$.data.metrics.bmi").value(26.89));
    }

    @Test
    void weightDropBelowCalorieFloorClearsTargetAndRegainRestoresIt() throws Exception {
        Account a = newAccount();
        // Nữ 30 tuổi, 140 cm, ít vận động, giữ cân: 60 kg → 1757 kcal (đủ); 30 kg → 1037 kcal (< 1200).
        call(post("/api/v1/health/profile"), a.access, """
            {"dateOfBirth":"%s","gender":"FEMALE","calculationSex":"FEMALE","heightCm":140,"currentWeightKg":60,
             "activityLevel":"SEDENTARY","fitnessGoal":"MAINTAIN_WEIGHT","trainingExperience":"BEGINNER"}
            """.formatted(today().minusYears(30))).andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.nutritionTarget").exists());

        weight(a, today(), "{\"weightKg\":30}").andExpect(status().isOk());
        profile(a).andExpect(jsonPath("$.data.nutritionTarget").value(Matchers.nullValue()));
        assertThat(jdbc.queryForObject("select count(*) from nutrition_targets where user_id = ?", Integer.class,
            a.id)).isZero();

        weight(a, today(), "{\"weightKg\":60}").andExpect(status().isOk());
        profile(a).andExpect(jsonPath("$.data.nutritionTarget.caloriesKcal").exists());
        assertThat(jdbc.queryForObject("select count(*) from nutrition_targets where user_id = ?", Integer.class,
            a.id)).isEqualTo(1);
    }

    @Test
    void futureDateAndBadBodyAreRejected() throws Exception {
        Account a = newAccountWithProfile();
        weight(a, today().plusDays(1), "{\"weightKg\":70}").andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
            .andExpect(jsonPath("$.errors[?(@.field=='loggedDate')]").exists());
        weight(a, today(), "{\"weightKg\":300.01}").andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors[?(@.field=='weightKg')]").exists());
        weight(a, today(), "{}").andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors[?(@.field=='weightKg')]").exists());
        assertThat(count(a)).isEqualTo(1);
    }

    @Test
    void withoutHealthProfileLogIsSavedWithoutMetrics() throws Exception {
        Account a = newAccount();
        weight(a, today(), "{\"weightKg\":70}").andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.metricsUpdated").value(false))
            .andExpect(jsonPath("$.data.metrics").value(Matchers.nullValue()));
    }

    @Test
    void listIsPagedAndSortedByLoggedDate() throws Exception {
        Account a = newAccount();
        for (int i = 0; i < 5; i++) {
            weight(a, today().minusDays(i), "{\"weightKg\":%d}".formatted(70 + i)).andExpect(status().isCreated());
        }
        call(get(LOGS).param("size", "2"), a.access, null).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content.length()").value(2))
            .andExpect(jsonPath("$.data.content[0].loggedDate").value(today().toString()))
            .andExpect(jsonPath("$.data.content[1].loggedDate").value(today().minusDays(1).toString()))
            .andExpect(jsonPath("$.data.page").value(0))
            .andExpect(jsonPath("$.data.size").value(2))
            .andExpect(jsonPath("$.data.totalElements").value(5))
            .andExpect(jsonPath("$.data.totalPages").value(3))
            .andExpect(jsonPath("$.data.hasNext").value(true));
        call(get(LOGS).param("from", today().minusDays(3).toString()).param("to", today().minusDays(1).toString())
                .param("sort", "loggedDate,asc").param("page", "1").param("size", "2"), a.access, null)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content.length()").value(1))
            .andExpect(jsonPath("$.data.content[0].loggedDate").value(today().minusDays(1).toString()))
            .andExpect(jsonPath("$.data.totalElements").value(3))
            .andExpect(jsonPath("$.data.hasNext").value(false));
        call(get(LOGS).param("sort", "weightKg,desc"), a.access, null).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors[?(@.field=='sort')]").exists());
    }

    @Test
    void trendNeedsTwoPointsAndFollowsWindow() throws Exception {
        Account a = newAccount();
        trend(a, null).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.days").value(30))
            .andExpect(jsonPath("$.data.from").value(today().minusDays(29).toString()))
            .andExpect(jsonPath("$.data.to").value(today().toString()))
            .andExpect(jsonPath("$.data.sufficientData").value(false))
            .andExpect(jsonPath("$.data.changeKg").value(Matchers.nullValue()))
            .andExpect(jsonPath("$.data.direction").value(Matchers.nullValue()))
            .andExpect(jsonPath("$.data.points.length()").value(0));

        weight(a, today().minusDays(20), "{\"weightKg\":71.5}").andExpect(status().isCreated());
        trend(a, 30).andExpect(jsonPath("$.data.sufficientData").value(false))
            .andExpect(jsonPath("$.data.startWeightKg").value(71.5))
            .andExpect(jsonPath("$.data.currentWeightKg").value(71.5))
            .andExpect(jsonPath("$.data.changeKg").value(Matchers.nullValue()))
            .andExpect(jsonPath("$.data.direction").value(Matchers.nullValue()));

        weight(a, today(), "{\"weightKg\":70.2}").andExpect(status().isCreated());
        weight(a, today().minusDays(40), "{\"weightKg\":90}").andExpect(status().isCreated());
        trend(a, 30).andExpect(jsonPath("$.data.sufficientData").value(true))
            .andExpect(jsonPath("$.data.startWeightKg").value(71.5))
            .andExpect(jsonPath("$.data.currentWeightKg").value(70.2))
            .andExpect(jsonPath("$.data.changeKg").value(-1.3))
            .andExpect(jsonPath("$.data.direction").value("DOWN"))
            .andExpect(jsonPath("$.data.points.length()").value(2))
            .andExpect(jsonPath("$.data.points[0].date").value(today().minusDays(20).toString()))
            .andExpect(jsonPath("$.data.points[1].weightKg").value(70.2));
        // Cửa sổ 7 ngày chỉ còn 1 điểm.
        trend(a, 7).andExpect(jsonPath("$.data.from").value(today().minusDays(6).toString()))
            .andExpect(jsonPath("$.data.sufficientData").value(false));
        weight(a, today().minusDays(3), "{\"weightKg\":70.2}").andExpect(status().isCreated());
        trend(a, 7).andExpect(jsonPath("$.data.changeKg").value(0.0))
            .andExpect(jsonPath("$.data.direction").value("STABLE"));
        weight(a, today().minusDays(3), "{\"weightKg\":69}").andExpect(status().isOk());
        trend(a, 14).andExpect(jsonPath("$.data.direction").value("UP"));
        trend(a, 10).andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[?(@.field=='days')]").exists());
    }

    @Test
    void deletingLatestLogResyncsProfileFromPreviousLog() throws Exception {
        Account a = newAccountWithProfile();
        weight(a, today().minusDays(2), "{\"weightKg\":75}").andExpect(status().isCreated());
        call(delete(LOGS + "/" + today()), a.access, null).andExpect(status().isNoContent());
        profile(a).andExpect(jsonPath("$.data.profile.currentWeightKg").value(75.0));
        call(delete(LOGS + "/" + today()), a.access, null).andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        // Xóa log cuối cùng: profile giữ cân nặng hiện có.
        call(delete(LOGS + "/" + today().minusDays(2)), a.access, null).andExpect(status().isNoContent());
        profile(a).andExpect(jsonPath("$.data.profile.currentWeightKg").value(75.0));
    }

    @Test
    void usersOnlySeeTheirOwnLogsAndOldPostIsGone() throws Exception {
        Account a = newAccount();
        Account b = newAccount();
        weight(a, today(), "{\"weightKg\":70}").andExpect(status().isCreated());
        call(get(LOGS), b.access, null).andExpect(jsonPath("$.data.totalElements").value(0));
        call(delete(LOGS + "/" + today()), b.access, null).andExpect(status().isNotFound());
        call(post(LOGS), a.access, "{\"logDate\":\"%s\",\"weightKg\":65}".formatted(today()))
            .andExpect(status().is4xxClientError());
        assertThat(count(a)).isEqualTo(1);
    }

    // ---------- helpers ----------

    private record Account(UUID id, String access) {
    }

    private Account newAccount() throws Exception {
        String email = "w" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        TestAccounts.signUp(jdbc, email, PASSWORD, "Test");
        String body = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD)))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return new Account(UUID.fromString(JsonPath.read(body, "$.data.user.id")),
            JsonPath.read(body, "$.data.accessToken"));
    }

    /** Ví dụ API_specs: MALE 28 tuổi, 172.5 cm, 70.2 kg, MODERATE, GAIN_MUSCLE; log hôm nay 70.2. */
    private Account newAccountWithProfile() throws Exception {
        Account a = newAccount();
        call(post("/api/v1/health/profile"), a.access, """
            {"dateOfBirth":"%s","gender":"MALE","calculationSex":"MALE","heightCm":172.5,"currentWeightKg":70.2,
             "activityLevel":"MODERATE","fitnessGoal":"GAIN_MUSCLE","trainingExperience":"INTERMEDIATE"}
            """.formatted(today().minusYears(28))).andExpect(status().isCreated());
        return a;
    }

    private ResultActions weight(Account a, LocalDate date, String json) throws Exception {
        return call(put(LOGS + "/" + date), a.access, json);
    }

    private ResultActions trend(Account a, Integer days) throws Exception {
        return call(get(LOGS + "/trend" + (days == null ? "" : "?days=" + days)), a.access, null);
    }

    private ResultActions profile(Account a) throws Exception {
        return call(get("/api/v1/health/profile"), a.access, null).andExpect(status().isOk());
    }

    private Timestamp updatedAt(Account a, LocalDate date) {
        return jdbc.queryForObject("select updated_at from weight_logs where user_id = ? and logged_date = ?",
            Timestamp.class, a.id, date);
    }

    private int count(Account a) {
        return jdbc.queryForObject("select count(*) from weight_logs where user_id = ?", Integer.class, a.id);
    }

    private ResultActions call(MockHttpServletRequestBuilder request, String access, String json) throws Exception {
        request.header(HttpHeaders.AUTHORIZATION, "Bearer " + access);
        if (json != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return mvc.perform(request);
    }
}
