package com.viegym.backend.common;

import com.viegym.backend.TestAccounts;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.viegym.backend.TestcontainersConfiguration;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * T-D01 (ngày 16): "hôm nay" theo users.timezone (BR-G04) ở ranh giới nửa đêm, với đồng hồ cố định thay cho
 * đồng hồ thật — các test khác tính "hôm nay" theo giờ máy nên không chạm được giây 23:59:59.
 * Tại 00:00:00 giờ VN, ngày UTC vẫn là hôm trước: kết quả khác nhau giữa hai mốc chứng minh backend dùng
 * múi giờ user chứ không dùng UTC hay giờ JVM.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, UserDayBoundaryIntegrationTests.FixedClockConfig.class})
class UserDayBoundaryIntegrationTests {
    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");

    @Autowired
    MockMvc mvc;

    @Autowired
    org.springframework.jdbc.core.JdbcTemplate jdbc;

    @Autowired
    MutableClock clock;

    @AfterEach
    void systemTime() {
        clock.set(null);
    }

    @Test
    void todayFollowsUserTimezoneAcrossMidnight() throws Exception {
        // Mốc sau thời điểm thật để access token (hạn 15 phút, kiểm bằng giờ hệ thống) còn hiệu lực.
        LocalDate day = LocalDate.now(VN).plusDays(1);
        Instant lastSecond = day.plusDays(1).atStartOfDay(VN).toInstant().minusSeconds(1);
        Instant midnight = lastSecond.plusSeconds(1);
        LocalDate next = day.plusDays(1);
        // Ở cả hai mốc, ngày UTC đều là `day`.
        assert LocalDate.ofInstant(midnight, ZoneOffset.UTC).equals(day);

        clock.set(lastSecond);
        String token = newUser();
        String workoutDay = workoutDay(token);

        mealPlan(token).andExpect(status().isOk()).andExpect(jsonPath("$.data.planDate").value(day.toString()));
        dashboard(token).andExpect(jsonPath("$.data.date").value(day.toString()));
        weight(token, next).andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[?(@.field=='loggedDate')]").exists());
        weight(token, day).andExpect(status().isCreated());
        schedule(token, workoutDay, day).andExpect(status().isCreated());

        clock.set(midnight);
        mealPlan(token).andExpect(jsonPath("$.data.planDate").value(next.toString()));
        dashboard(token).andExpect(jsonPath("$.data.date").value(next.toString()));
        weight(token, next).andExpect(status().isCreated());
        // Ngày `day` đã qua theo giờ VN dù UTC vẫn đang là `day`.
        schedule(token, workoutDay, day).andExpect(status().isBadRequest());
        schedule(token, workoutDay, next).andExpect(status().isCreated());
    }

    @Test
    void remindersRespectLocalTimeAndStayIsolatedBetweenAccounts() throws Exception {
        LocalDate day = LocalDate.now(VN).plusDays(1);
        clock.set(day.atTime(9, 59).atZone(VN).toInstant());
        String owner = "Bearer " + newUser();
        String other = "Bearer " + newUser();
        String path = "/api/v1/notifications";
        String scheduled = mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, owner))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.unreadCount").value(0))
            .andExpect(jsonPath("$.data.items.length()").value(1))
            .andExpect(jsonPath("$.data.items[0].type").value("HYDRATION"))
            .andExpect(jsonPath("$.data.items[0].status").value("SCHEDULED"))
            .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(scheduled, "$.data.items[0].id");
        mvc.perform(post(path + "/read-all").header(HttpHeaders.AUTHORIZATION, owner))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.updatedCount").value(0));
        clock.set(day.atTime(10, 0).atZone(VN).toInstant());
        mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, owner))
            .andExpect(jsonPath("$.data.items.length()").value(1))
            .andExpect(jsonPath("$.data.items[0].id").value(id))
            .andExpect(jsonPath("$.data.items[0].status").value("SENT"))
            .andExpect(jsonPath("$.data.unreadCount").value(1));
        String item = path + "/" + id;
        mvc.perform(post(item + "/read").header(HttpHeaders.AUTHORIZATION, other)).andExpect(status().isNotFound());
        mvc.perform(delete(item).header(HttpHeaders.AUTHORIZATION, other)).andExpect(status().isNotFound());
        String read = mvc.perform(post(item + "/read").header(HttpHeaders.AUTHORIZATION, owner))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("READ"))
            .andExpect(jsonPath("$.data.readAt").isNotEmpty()).andReturn().getResponse().getContentAsString();
        String readAt = JsonPath.read(read, "$.data.readAt");
        mvc.perform(post(item + "/read").header(HttpHeaders.AUTHORIZATION, owner))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.readAt").value(readAt));
        mvc.perform(delete(item).header(HttpHeaders.AUTHORIZATION, owner)).andExpect(status().isNoContent());
        mvc.perform(delete(item).header(HttpHeaders.AUTHORIZATION, owner)).andExpect(status().isNoContent());
        mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, owner))
            .andExpect(jsonPath("$.data.items").isEmpty()).andExpect(jsonPath("$.data.unreadCount").value(0));
    }

    @Test
    void quietHoursDeferRemindersUntilQuietEnds() throws Exception {
        LocalDate day = LocalDate.now(VN).plusDays(1);
        clock.set(day.atTime(9, 0).atZone(VN).toInstant());
        String owner = "Bearer " + newUser();
        String path = "/api/v1/notifications";
        String prefs = """
            {"workoutEnabled":true,"mealEnabled":true,"weightEnabled":false,
             "recommendationEnabled":true,"weeklyReviewEnabled":false,
             "quietHoursStart":"22:00","quietHoursEnd":"%s","timezone":"Asia/Ho_Chi_Minh"}
            """;
        mvc.perform(put(path + "/preferences").header(HttpHeaders.AUTHORIZATION, owner)
            .contentType(MediaType.APPLICATION_JSON).content(prefs.formatted("11:00"))).andExpect(status().isOk());
        // Rơi vào giờ yên lặng thì dời tới hết giờ yên lặng (11:00), không bỏ.
        mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, owner))
            .andExpect(jsonPath("$.data.items[0].scheduledAt").value(day.atTime(11, 0).atZone(VN).toInstant().toString()));
        mvc.perform(put(path + "/preferences").header(HttpHeaders.AUTHORIZATION, owner)
            .contentType(MediaType.APPLICATION_JSON).content(prefs.formatted("10:00"))).andExpect(status().isOk());
        mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, owner))
            .andExpect(jsonPath("$.data.items[0].status").value("SCHEDULED"));
        mvc.perform(put(path + "/preferences").header(HttpHeaders.AUTHORIZATION, owner)
            .contentType(MediaType.APPLICATION_JSON).content(prefs.formatted("11:00"))).andExpect(status().isOk());
        clock.set(day.atTime(12, 0).atZone(VN).toInstant());
        // Hết giờ yên lặng: thông báo đã dời được gửi, chỉ một bản (không trùng).
        mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, owner))
            .andExpect(jsonPath("$.data.items.length()").value(1))
            .andExpect(jsonPath("$.data.items[0].status").value("SENT"))
            .andExpect(jsonPath("$.data.unreadCount").value(1));
    }

    @Test
    void reminderDeferredPastMidnightIsKeptAndSentNextMorning() throws Exception {
        // Chủ nhật sau hôm nay: "Tổng kết tuần" 20:00 rơi vào giờ yên lặng 19:00–07:00 → dời sang 07:00 thứ Hai.
        LocalDate sunday = LocalDate.now(VN).plusDays(1).with(java.time.temporal.TemporalAdjusters.nextOrSame(java.time.DayOfWeek.SUNDAY));
        LocalDate monday = sunday.plusDays(1);
        clock.set(sunday.atTime(19, 30).atZone(VN).toInstant());
        String owner = "Bearer " + newUser();
        String path = "/api/v1/notifications";
        mvc.perform(put(path + "/preferences").header(HttpHeaders.AUTHORIZATION, owner)
            .contentType(MediaType.APPLICATION_JSON).content("""
                {"workoutEnabled":false,"mealEnabled":false,"weightEnabled":false,
                 "recommendationEnabled":false,"weeklyReviewEnabled":true,
                 "quietHoursStart":"19:00","quietHoursEnd":"07:00","timezone":"Asia/Ho_Chi_Minh"}
                """)).andExpect(status().isOk());
        String monday7 = monday.atTime(7, 0).atZone(VN).toInstant().toString();
        mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, owner))
            .andExpect(jsonPath("$.data.items.length()").value(1))
            .andExpect(jsonPath("$.data.items[0].status").value("SCHEDULED"))
            .andExpect(jsonPath("$.data.items[0].scheduledAt").value(monday7));
        // Qua nửa đêm: lần làm mới đầu tiên của thứ Hai không được hủy thông báo của Chủ nhật đã dời sang.
        clock.set(monday.atTime(6, 0).atZone(VN).toInstant());
        mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, owner))
            .andExpect(jsonPath("$.data.items.length()").value(1))
            .andExpect(jsonPath("$.data.items[0].status").value("SCHEDULED"));
        clock.set(monday.atTime(8, 0).atZone(VN).toInstant());
        mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, owner))
            .andExpect(jsonPath("$.data.items.length()").value(1))
            .andExpect(jsonPath("$.data.items[0].scheduledAt").value(monday7))
            .andExpect(jsonPath("$.data.items[0].status").value("SENT"))
            .andExpect(jsonPath("$.data.unreadCount").value(1));
    }

    private String newUser() throws Exception {
        String email = "tz" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        TestAccounts.signUp(jdbc, email, "Matkhau123", "TZ");
        String body = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"Matkhau123\"}".formatted(email)))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.accessToken");
    }

    private String workoutDay(String token) throws Exception {
        String templates = mvc.perform(get("/api/v1/workout-programs").param("scope", "templates")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String templateId = JsonPath.read(templates, "$.data.content[0].id");
        String program = mvc.perform(post("/api/v1/workout-programs").header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"templateId\":\"%s\",\"activate\":true}".formatted(templateId)))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(program, "$.data.days[0].id");
    }

    private ResultActions mealPlan(String token) throws Exception {
        return mvc.perform(get("/api/v1/meal-plans").header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }

    private ResultActions dashboard(String token) throws Exception {
        return mvc.perform(get("/api/v1/dashboard").header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }

    private ResultActions weight(String token, LocalDate date) throws Exception {
        return mvc.perform(put("/api/v1/weight-logs/" + date).header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .contentType(MediaType.APPLICATION_JSON).content("{\"weightKg\":65}"));
    }

    private ResultActions schedule(String token, String dayId, LocalDate date) throws Exception {
        return mvc.perform(post("/api/v1/workout-schedules").header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"workoutDayId\":\"%s\",\"scheduledDate\":\"%s\"}".formatted(dayId, date)));
    }

    /** Đồng hồ hệ thống, hoặc một thời điểm cố định khi đã `set`. */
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
    static class FixedClockConfig {
        @Bean
        @Primary
        MutableClock testClock() {
            return new MutableClock();
        }
    }
}
