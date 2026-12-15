package com.viegym.backend.workout;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.viegym.backend.TestAccounts;
import com.viegym.backend.TestcontainersConfiguration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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

/** Tài khoản, request và body mẫu dùng chung cho test giáo án, lịch, buổi tập (đợt 5). */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
abstract class WorkoutTestSupport {
    static final String PASSWORD = "Matkhau123";
    static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    static final String PROGRAMS = "/api/v1/workout-programs";
    static final String SCHEDULES = "/api/v1/workout-schedules";
    static final String SESSIONS = "/api/v1/workout-sessions";
    static final String LOGS = "/api/v1/workout-logs";

    // ID cố định của seed V5 / V7.
    static final String PUSH_UP = "485e3b1c-daf3-5a2c-9b07-7093d2b0987d";
    static final String GOBLET_SQUAT = "2e724aa8-9b90-521e-afcd-f91c25632d60";
    static final String LAT_PULLDOWN = "8519ef28-d71f-5825-a3c1-430b9b1db93f";
    static final String GLUTE_BRIDGE = "8601567e-e57b-5e7d-8b53-60ec81901628";
    static final String DEAD_BUG = "4efb03fe-2cb8-5e67-8764-437eb6e44852";
    static final String FULL_BODY_TEMPLATE = "7e000000-0000-4000-8000-000000000001";
    static final String UPPER_LOWER_TEMPLATE = "7e000000-0000-4000-8000-000000000002";

    static final JsonMapper JSON = JsonMapper.builder().build();

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    static LocalDate today() {
        return LocalDate.now(ZONE);
    }

    static Map<String, Object> exercise(String id, int sets, int reps, int rest) {
        return exercise(id, sets, reps, reps, rest);
    }

    static Map<String, Object> exercise(String id, int sets, int repsMin, int repsMax, int rest) {
        Map<String, Object> e = new LinkedHashMap<>();
        e.put("exerciseId", id);
        e.put("targetSets", sets);
        e.put("targetRepsMin", repsMin);
        e.put("targetRepsMax", repsMax);
        e.put("restSeconds", rest);
        return e;
    }

    static Map<String, Object> day(String name, Map<?, ?>... exercises) {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("name", name);
        d.put("exercises", List.of(exercises));
        return d;
    }

    /** Giáo án 2 buổi × 2 bài. */
    static Map<String, Object> twoDayProgram(String name) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("name", name);
        p.put("programType", "CUSTOM");
        p.put("days", List.of(
            day("Buổi A", exercise(GOBLET_SQUAT, 3, 8, 12, 90), exercise(PUSH_UP, 3, 12, 60)),
            day("Buổi B", exercise(LAT_PULLDOWN, 4, 8, 120), exercise(GLUTE_BRIDGE, 2, 15, 45))));
        return p;
    }

    String newUser() throws Exception {
        String email = "w" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        TestAccounts.signUp(jdbc, email, PASSWORD, "Test");
        String body = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD)))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.accessToken");
    }

    ResultActions call(MockHttpServletRequestBuilder request, String token, Object body) throws Exception {
        request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON)
                .content(body instanceof String s ? s : JSON.writeValueAsString(body));
        }
        return mvc.perform(request);
    }

    ResultActions getJson(String token, String path) throws Exception {
        return call(get(path), token, null);
    }

    ResultActions postJson(String token, String path, Object body) throws Exception {
        return call(post(path), token, body);
    }

    ResultActions putJson(String token, String path, Object body) throws Exception {
        return call(put(path), token, body);
    }

    static String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString();
    }

    static String id(String body) {
        return JsonPath.read(body, "$.data.id");
    }

    /** Tạo giáo án, trả body 201. */
    String createProgram(String token, Object request) throws Exception {
        return body(postJson(token, PROGRAMS, request).andExpect(status().isCreated()));
    }

    String createSchedule(String token, String dayId, LocalDate date, String time) throws Exception {
        Map<String, Object> request = new HashMap<>(Map.of("workoutDayId", dayId, "scheduledDate", date.toString()));
        if (time != null) {
            request.put("scheduledTime", time);
        }
        return body(postJson(token, SCHEDULES, request).andExpect(status().isCreated()));
    }

    /** Lịch thủ công không gắn buổi (hôm nay), dời sang {@code date} bằng SQL nếu khác hôm nay. */
    String manualSchedule(String token, String title, LocalDate date) throws Exception {
        String scheduleId = id(body(postJson(token, SCHEDULES, Map.of("title", title,
            "scheduledDate", today().toString())).andExpect(status().isCreated())));
        if (!date.equals(today())) {
            jdbc.update("update workout_schedules set scheduled_date = ? where id = ?::uuid", date, scheduleId);
        }
        return scheduleId;
    }

    ResultActions start(String token, String scheduleId, String key) throws Exception {
        MockHttpServletRequestBuilder request = post(SESSIONS + "/" + scheduleId + "/start");
        if (key != null) {
            request.header("Idempotency-Key", key);
        }
        return call(request, token, null);
    }

    String startSession(String token, String scheduleId) throws Exception {
        return id(body(start(token, scheduleId, null).andExpect(status().isCreated())));
    }

    ResultActions finish(String token, String sessionId, Object request, String key) throws Exception {
        MockHttpServletRequestBuilder builder = post(SESSIONS + "/" + sessionId + "/finish");
        if (key != null) {
            builder.header("Idempotency-Key", key);
        }
        return call(builder, token, request);
    }

    static Map<String, Object> set(int setNumber, Integer reps, Double kg) {
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("setNumber", setNumber);
        s.put("reps", reps);
        s.put("weightKg", kg);
        s.put("completed", true);
        return s;
    }

    static Map<String, Object> done(String exerciseId, List<Map<String, Object>> sets) {
        Map<String, Object> e = new LinkedHashMap<>();
        e.put("exerciseId", exerciseId);
        e.put("sets", sets);
        return e;
    }

    static Map<String, Object> finishBody(Map<?, ?>... exercises) {
        return Map.of("exercises", List.of(exercises));
    }

    /**
     * Buổi hoàn thành ngày {@code date}: lịch thủ công → start → finish (chống đẩy 10 × 0 kg); dời ngày lịch/log
     * bằng SQL (API không tạo lịch quá khứ). Trả id log.
     */
    String completedWorkout(String token, LocalDate date) throws Exception {
        String scheduleId = manualSchedule(token, "Tự do", today());
        String sessionId = startSession(token, scheduleId);
        String logId = JsonPath.read(body(finish(token, sessionId,
            finishBody(done(PUSH_UP, List.of(set(1, 10, 0.0)))), null).andExpect(status().isCreated())),
            "$.data.workoutLogId");
        if (!date.equals(today())) {
            jdbc.update("update workout_schedules set scheduled_date = ? where id = ?::uuid", date, scheduleId);
            jdbc.update("update workout_logs set workout_date = ? where id = ?::uuid", date, logId);
        }
        return logId;
    }

    int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }
}
