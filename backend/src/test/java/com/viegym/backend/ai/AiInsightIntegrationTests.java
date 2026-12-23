package com.viegym.backend.ai;

import com.viegym.backend.TestAccounts;
import com.viegym.backend.TestHealth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.viegym.backend.TestcontainersConfiguration;
import com.viegym.backend.ai.AiClient.AiCallException;
import com.viegym.backend.ai.AiClient.GenerateCall;
import com.viegym.backend.ai.AiClient.GenerateReply;
import com.viegym.backend.exercise.SearchText;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** docs/45 §9: đánh giá + gợi ý giáo án/thực đơn với AI giả (cùng context Spring với AiCoachIntegrationTests). */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, AiCoachIntegrationTests.FakeAiConfig.class})
class AiInsightIntegrationTests {
    private static final String PASSWORD = "Matkhau123";
    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String FULL_BODY_TEMPLATE = "7e000000-0000-4000-8000-000000000001";
    private static final String TRAINING = "/api/v1/ai/insights/training";
    private static final String NUTRITION = "/api/v1/ai/insights/nutrition";
    private static final String HEALTH = "/api/v1/ai/insights/health";
    private static final String PROGRAMS = "/api/v1/ai/program-suggestions";
    private static final String MEALS = "/api/v1/ai/meal-suggestions";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AiCoachIntegrationTests.FakeAiClient ai;

    private final List<String> fixtureFoods = new ArrayList<>();

    @BeforeEach
    void resetFake() {
        ai.generateCalls.clear();
        ai.generator = AiInsightIntegrationTests::fakeReply;
    }

    @AfterEach
    void cleanup() {
        ai.generator = c -> {
            throw new AiCallException(AiCallException.UPSTREAM);
        };
        for (String id : fixtureFoods) {
            jdbc.update("delete from meal_entries where food_id = ?::uuid", id);
            jdbc.update("delete from foods where id = ?::uuid", id);
        }
    }

    // ---------- AI giả ----------

    private static JsonNode ctx(GenerateCall call) {
        return JSON.valueToTree(call.context());
    }

    private static GenerateReply reply(Object content) {
        return new GenerateReply(JSON.valueToTree(content), "fake-gen", 10, 5);
    }

    /** Trả kết quả hợp lệ theo loại yêu cầu (nhận ra qua schema). */
    static GenerateReply fakeReply(GenerateCall call) {
        Object props = ((Map<?, ?>) call.responseSchema().get("properties")).keySet();
        Set<?> keys = (Set<?>) props;
        if (keys.contains("days")) {
            return reply(program(ctx(call), 10, 1));
        }
        if (keys.contains("meals")) {
            return reply(meals(ctx(call), "1"));
        }
        return reply(Map.of("summary", "Bạn tập khá đều, **giữ vững**.", "points", List.of("Ngủ đủ giấc",
            "Tăng tạ từ từ", "Uống đủ nước", "Ý thứ tư bị cắt")));
    }

    private static List<JsonNode> candidates(JsonNode ctx) {
        List<JsonNode> out = new ArrayList<>();
        ctx.get("candidates").forEach(out::add);
        return out;
    }

    static Map<String, Object> program(JsonNode ctx, int reps, int offset) {
        int days = ctx.get("request").get("daysPerWeek").asInt();
        int per = ctx.get("request").get("minExercisesPerDay").asInt();
        List<JsonNode> cands = candidates(ctx);
        List<Object> dayList = new ArrayList<>();
        for (int d = 0; d < days; d++) {
            List<Object> exercises = new ArrayList<>();
            for (int j = 0; j < per; j++) {
                String code = cands.get((d * per + j + offset) % cands.size()).get("code").asString();
                exercises.add(Map.of("code", code, "sets", 3, "reps", reps, "restSeconds", 90));
            }
            dayList.add(Map.of("name", "Buổi " + (d + 1), "exercises", exercises));
        }
        return Map.of("name", "Giáo án thử", "description", "Mô tả", "rationale", "Vì sao", "days", dayList);
    }

    /** Mỗi bữa 2 món (bữa chính: nhóm MAIN, SNACK: nhóm SNACK), servings cho trước; kèm số kcal rác. */
    static Map<String, Object> meals(JsonNode ctx, String servings) {
        List<JsonNode> cands = candidates(ctx);
        List<Object> meals = new ArrayList<>();
        int cursor = 0;
        for (JsonNode target : ctx.get("mealTargets")) {
            String type = target.get("mealType").asString();
            String group = "SNACK".equals(type) ? "SNACK" : "MAIN";
            List<Object> items = new ArrayList<>();
            for (int i = 0; i < cands.size() && items.size() < 2; i++) {
                JsonNode c = cands.get((cursor + i) % cands.size());
                if (group.equals(c.get("group").asString())) {
                    items.add(Map.of("code", c.get("code").asString(), "servings", new BigDecimal(servings),
                        "kcal", 99999));
                }
            }
            cursor += 2;
            meals.add(Map.of("mealType", type, "items", items));
        }
        return Map.of("rationale", "Cân đối", "meals", meals, "totals", Map.of("kcal", 1));
    }

    // ---------- helpers ----------

    private static LocalDate today() {
        return LocalDate.now(ZONE);
    }

    private String newUser() throws Exception {
        String email = "ins" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        TestAccounts.signUp(jdbc, email, PASSWORD, "Test");
        String body = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD)))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String token = JsonPath.read(body, "$.data.accessToken");
        consent(token, "ENABLED");
        return token;
    }

    private void consent(String token, String mode) throws Exception {
        call(put("/api/v1/ai/consent"), token, Map.of("mode", mode, "source", "SETTINGS", "consentVersion", "v1.0"))
            .andExpect(status().isOk());
    }

    private String userWithProfile() throws Exception {
        String token = newUser();
        call(post(TestHealth.PROFILE), token, TestHealth.create(today().minusYears(25), "65", "MAINTAIN_WEIGHT"))
            .andExpect(status().isCreated());
        return token;
    }

    private void activateTemplate(String token) throws Exception {
        call(post("/api/v1/workout-programs"), token, Map.of("templateId", FULL_BODY_TEMPLATE, "activate", true))
            .andExpect(status().isCreated());
    }

    private ResultActions call(MockHttpServletRequestBuilder request, String token, Object body) throws Exception {
        request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON)
                .content(body instanceof String s ? s : JSON.writeValueAsString(body));
        }
        return mvc.perform(request);
    }

    private static String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString();
    }

    private static Map<String, Object> programRequest(String equipment, UUID key) {
        Map<String, Object> m = new HashMap<>();
        m.put("daysPerWeek", 3);
        m.put("equipment", equipment);
        m.put("sessionMinutes", 45);
        m.put("clientRequestId", key.toString());
        return m;
    }

    private static Map<String, Object> mealRequest(UUID key, String avoid, List<String> mealTypes) {
        Map<String, Object> m = new HashMap<>();
        m.put("date", today().toString());
        m.put("clientRequestId", key.toString());
        if (avoid != null) {
            m.put("avoid", avoid);
        }
        if (mealTypes != null) {
            m.put("mealTypes", mealTypes);
        }
        return m;
    }

    private String userId(String token) throws Exception {
        return JsonPath.read(body(call(get("/api/v1/users/me"), token, null).andExpect(status().isOk())), "$.data.id");
    }

    // ---------- hồ sơ ----------

    @Test
    void profileRequired() throws Exception {
        String token = newUser();
        call(get(TRAINING), token, null).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("PROFILE_REQUIRED"));
        call(get(NUTRITION), token, null).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("PROFILE_REQUIRED"));
        call(get(HEALTH), token, null).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("PROFILE_REQUIRED"));
        call(post(PROGRAMS), token, programRequest("GYM", UUID.randomUUID())).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("PROFILE_REQUIRED"));
        call(post(MEALS), token, mealRequest(UUID.randomUUID(), null, null)).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("PROFILE_REQUIRED"));
        assertThat(ai.generateCalls).isEmpty();
    }

    // ---------- đánh giá ----------

    @Test
    void trainingWithoutPlanCanSuggestAndDoesNotCallAi() throws Exception {
        String token = userWithProfile();
        call(get(TRAINING), token, null).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.domain").value("TRAINING"))
            .andExpect(jsonPath("$.data.hasActivePlan").value(false))
            .andExpect(jsonPath("$.data.evaluation").isEmpty())
            .andExpect(jsonPath("$.data.evaluationError").isEmpty())
            .andExpect(jsonPath("$.data.canSuggest").value(true))
            .andExpect(jsonPath("$.data.refreshesLeft").value(0))
            .andExpect(jsonPath("$.data.suggestionsLeft").value(3));
        assertThat(ai.generateCalls).isEmpty();
    }

    private void addWeight(String token, LocalDate date, String kg) throws Exception {
        call(put("/api/v1/weight-logs/" + date), token, Map.of("weightKg", kg))
            .andExpect(status().is2xxSuccessful());
    }

    private String addLunchEntry(String token) throws Exception {
        String foodId = jdbc.queryForObject("select id::text from foods where is_active order by code limit 1",
            String.class);
        call(post("/api/v1/meal-plans/{date}/entries", today()), token, Map.of("mealType", "LUNCH",
            "foodId", foodId, "servingMultiplier", 1)).andExpect(status().isCreated());
        return foodId;
    }

    @Test
    void trainingAndNutritionNeverCallAi() throws Exception {
        String token = userWithProfile();
        activateTemplate(token);
        addLunchEntry(token);
        call(get(TRAINING), token, null).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.hasActivePlan").value(true))
            .andExpect(jsonPath("$.data.canSuggest").value(false))
            .andExpect(jsonPath("$.data.evaluation").isEmpty())
            .andExpect(jsonPath("$.data.evaluationError").isEmpty())
            .andExpect(jsonPath("$.data.refreshesLeft").value(0))
            .andExpect(jsonPath("$.data.reminders[?(@.type == 'NO_SCHEDULE_NEXT_WEEK')]").exists());
        call(get(NUTRITION), token, null).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.hasActivePlan").value(true))
            .andExpect(jsonPath("$.data.evaluation").isEmpty())
            .andExpect(jsonPath("$.data.evaluationError").isEmpty())
            .andExpect(jsonPath("$.data.refreshesLeft").value(0))
            .andExpect(jsonPath("$.data.reminders[?(@.type == 'PROTEIN_LOW' || @.type == 'KCAL_LOW')]").exists());
        call(post(TRAINING + "/refresh"), token, null).andExpect(status().is4xxClientError());
        call(post(NUTRITION + "/refresh"), token, null).andExpect(status().is4xxClientError());
        assertThat(ai.generateCalls).isEmpty();
    }

    @Test
    void healthWithoutDataDoesNotCallAi() throws Exception {
        String token = userWithProfile();
        // POST /health/profile tạo sẵn weight log hôm nay (đợt 4A); xóa để đúng là "chưa có dữ liệu".
        call(delete("/api/v1/weight-logs/" + today()), token, null).andExpect(status().isNoContent());
        call(get(HEALTH), token, null).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.domain").value("HEALTH"))
            .andExpect(jsonPath("$.data.hasActivePlan").value(false))
            .andExpect(jsonPath("$.data.evaluation").isEmpty())
            .andExpect(jsonPath("$.data.evaluationError").isEmpty())
            .andExpect(jsonPath("$.data.reminders.length()").value(0))
            .andExpect(jsonPath("$.data.canSuggest").value(false))
            .andExpect(jsonPath("$.data.suggestionsLeft").value(0))
            .andExpect(jsonPath("$.data.refreshesLeft").value(2));
        assertThat(ai.generateCalls).isEmpty();
    }

    @Test
    void healthEvaluationIsCachedForTheDayAndSendsWeightAndEatenCounts() throws Exception {
        String token = userWithProfile();
        addWeight(token, today().minusDays(10), "66.0");
        addWeight(token, today(), "64.5");
        addLunchEntry(token);
        addLunchEntry(token);
        jdbc.update("""
            update meal_entries set eaten_at = now() where id = (select e.id from meal_entries e
            join meal_plans p on p.id = e.meal_plan_id where p.user_id = ?::uuid limit 1)
            """, userId(token));
        String first = body(call(get(HEALTH), token, null).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.domain").value("HEALTH"))
            .andExpect(jsonPath("$.data.hasActivePlan").value(true))
            .andExpect(jsonPath("$.data.evaluation.summary").value("Bạn tập khá đều, **giữ vững**."))
            .andExpect(jsonPath("$.data.evaluation.points.length()").value(3))
            .andExpect(jsonPath("$.data.evaluationError").isEmpty())
            .andExpect(jsonPath("$.data.refreshesLeft").value(2)));
        assertThat(ai.generateCalls).hasSize(1);
        JsonNode sent = ctx(ai.generateCalls.get(0));
        assertThat(sent.toString()).doesNotContain("@example.com");
        JsonNode weight = sent.get("weight");
        assertThat(weight.get("logs").size()).isEqualTo(2);
        assertThat(weight.get("latestKg").decimalValue()).isEqualByComparingTo("64.5");
        assertThat(weight.get("changeKg").decimalValue()).isEqualByComparingTo("-1.5");
        JsonNode nutrition = sent.get("nutrition");
        assertThat(nutrition.get("plannedEntries").asInt()).isEqualTo(2);
        assertThat(nutrition.get("eatenEntries").asInt()).isEqualTo(1);
        assertThat(nutrition.get("daysWithPlan").asInt()).isEqualTo(1);
        assertThat(sent.get("training").get("stats").get("windowDays").asInt()).isEqualTo(28);

        String second = body(call(get(HEALTH), token, null).andExpect(status().isOk()));
        assertThat(ai.generateCalls).hasSize(1);
        assertThat((String) JsonPath.read(second, "$.data.evaluation.generatedAt"))
            .isEqualTo(JsonPath.read(first, "$.data.evaluation.generatedAt"));
    }

    @Test
    void healthWithOnlyWeightIsEligible() throws Exception {
        String token = userWithProfile();
        addWeight(token, today(), "65.0");
        call(get(HEALTH), token, null).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.evaluation.summary").exists());
        assertThat(ai.generateCalls).hasSize(1);
    }

    @Test
    void healthRefreshIsLimitedToTwicePerDay() throws Exception {
        String token = userWithProfile();
        addWeight(token, today(), "65.0");
        call(get(HEALTH), token, null).andExpect(jsonPath("$.data.refreshesLeft").value(2));
        call(post(HEALTH + "/refresh"), token, null).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.refreshesLeft").value(1));
        call(post(HEALTH + "/refresh"), token, null).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.refreshesLeft").value(0));
        call(post(HEALTH + "/refresh"), token, null).andExpect(status().isTooManyRequests())
            .andExpect(jsonPath("$.code").value("AI_REFRESH_LIMIT"));
        assertThat(ai.generateCalls).hasSize(3);
        call(get(HEALTH), token, null).andExpect(jsonPath("$.data.refreshesLeft").value(0));
        assertThat(ai.generateCalls).hasSize(3);
    }

    @Test
    void aiDownOnHealthGetReturnsErrorCode() throws Exception {
        String token = userWithProfile();
        addWeight(token, today(), "65.0");
        ai.generator = c -> {
            throw new AiCallException(AiCallException.TIMEOUT);
        };
        call(get(HEALTH), token, null).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.evaluation").isEmpty())
            .andExpect(jsonPath("$.data.evaluationError").value("AI_UNAVAILABLE"));
        call(post(HEALTH + "/refresh"), token, null).andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.code").value("AI_UNAVAILABLE"));
        // Lỗi AI không tốn lượt.
        assertThat(jdbc.queryForObject("select coalesce(sum(ai_call_count), 0) from ai_insights "
            + "where user_id = ?::uuid", Integer.class, userId(token))).isZero();
    }

    @Test
    void dailyQuotaIsSharedWithChat() throws Exception {
        String token = userWithProfile();
        activateTemplate(token);
        String userId = userId(token);
        jdbc.update("""
            insert into ai_insights (user_id, domain, insight_date, kind, status, ai_call_count)
            values (?::uuid, 'NUTRITION', ?, 'MEAL_SUGGESTION', 'FAILED', 10)
            """, userId, today());
        jdbc.update("""
            insert into ai_insights (user_id, domain, insight_date, kind, status, ai_call_count)
            select ?::uuid, 'NUTRITION', ?, 'MEAL_SUGGESTION', 'FAILED', 10 from generate_series(1, 4)
            """, userId, today());
        addWeight(token, today(), "65.0");
        call(get(HEALTH), token, null).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.evaluationError").value("AI_RATE_LIMITED"));
        call(post(PROGRAMS), token, programRequest("GYM", UUID.randomUUID()))
            .andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.code").value("AI_RATE_LIMITED"));
        // Chat cũng thấy hạn mức đã hết.
        String chatId = JsonPath.read(body(call(post("/api/v1/ai/conversations"), token, Map.of())
            .andExpect(status().isCreated())), "$.data.id");
        call(post("/api/v1/ai/conversations/{id}/messages", chatId), token, Map.of("content", "Xin chào"))
            .andExpect(status().isTooManyRequests());
        assertThat(ai.generateCalls).isEmpty();
    }

    // ---------- gợi ý giáo án ----------

    @Test
    void programCandidatesAreFilteredByEquipment() throws Exception {
        String token = userWithProfile();
        Map<String, Set<String>> allowed = Map.of("BODYWEIGHT", Set.of("NONE"),
            "DUMBBELL_HOME", Set.of("NONE", "DUMBBELL", "BAND"));
        for (var e : allowed.entrySet()) {
            ai.generateCalls.clear();
            String result = body(call(post(PROGRAMS), token, programRequest(e.getKey(), UUID.randomUUID()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.days.length()").value(3))
                .andExpect(jsonPath("$.data.days[0].exercises.length()").value(4))
                .andExpect(jsonPath("$.data.days[0].exercises[0].targetReps").value(10)));
            JsonNode sent = ctx(ai.generateCalls.get(0));
            List<JsonNode> cands = candidates(sent);
            assertThat(cands).isNotEmpty().hasSizeLessThanOrEqualTo(9 * 8);
            assertThat(cands).allSatisfy(c -> {
                assertThat(e.getValue()).contains(c.get("equipment").asString());
                assertThat(c.get("difficulty").asString()).isNotEqualTo("ADVANCED");
                assertThat(c.has("id")).isFalse();
            });
            // Bài trả về là bài thật, đúng dụng cụ.
            String exerciseId = JsonPath.read(result, "$.data.days[0].exercises[0].exerciseId");
            String equipment = jdbc.queryForObject("select equipment from exercises where id = ?::uuid",
                String.class, exerciseId);
            assertThat(e.getValue()).contains(equipment);
        }
    }

    @Test
    void invalidProgramOutputIsRetriedOnceThen422() throws Exception {
        String token = userWithProfile();
        AtomicInteger n = new AtomicInteger();
        ai.generator = c -> {
            if (n.incrementAndGet() == 1) {
                Map<String, Object> p = new LinkedHashMap<>(program(ctx(c), 10, 0));
                @SuppressWarnings("unchecked")
                List<Object> days = new ArrayList<>((List<Object>) p.get("days"));
                days.set(0, Map.of("name", "X", "exercises", List.of(Map.of("code", "E9999", "sets", 3, "reps", 10,
                    "restSeconds", 90))));
                p.put("days", days);
                return reply(p);
            }
            Map<String, Object> p = new LinkedHashMap<>(program(ctx(c), 10, 0));
            p.put("days", ((List<?>) p.get("days")).subList(0, 2));
            return reply(p);
        };
        call(post(PROGRAMS), token, programRequest("GYM", UUID.randomUUID()))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("AI_INVALID_OUTPUT"));
        assertThat(ai.generateCalls).hasSize(2);
        assertThat(ai.generateCalls.get(1).task()).contains("E9999").contains("KHÔNG hợp lệ").contains("cần 4–5 bài");
        // Hai lần gọi đều tính hạn mức, nhưng không tính lượt gợi ý.
        assertThat(jdbc.queryForObject("select sum(ai_call_count) from ai_insights where user_id = ?::uuid",
            Integer.class, userId(token))).isEqualTo(2);
        call(get(TRAINING), token, null).andExpect(jsonPath("$.data.suggestionsLeft").value(3));
    }

    @Test
    void repsOutOfRangeIsRetriedWithReason() throws Exception {
        String token = userWithProfile();
        AtomicInteger n = new AtomicInteger();
        ai.generator = c -> reply(program(ctx(c), n.incrementAndGet() == 1 ? 80 : 12, 0));
        call(post(PROGRAMS), token, programRequest("GYM", UUID.randomUUID())).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.days[0].exercises[0].targetReps").value(12))
            .andExpect(jsonPath("$.data.suggestionsLeft").value(2));
        assertThat(ai.generateCalls).hasSize(2);
        assertThat(ai.generateCalls.get(1).task()).contains("reps phải từ 1 đến 50");
    }

    @Test
    void programSuggestionLimitAndReplay() throws Exception {
        String token = userWithProfile();
        UUID key = UUID.randomUUID();
        String first = body(call(post(PROGRAMS), token, programRequest("GYM", key)).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.suggestionsLeft").value(2)));
        String replay = body(call(post(PROGRAMS), token, programRequest("GYM", key)).andExpect(status().isOk()));
        assertThat(ai.generateCalls).hasSize(1);
        assertThat((String) JsonPath.read(replay, "$.data.id")).isEqualTo(JsonPath.read(first, "$.data.id"));
        assertThat((String) JsonPath.read(replay, "$.data.days[0].exercises[0].exerciseId"))
            .isEqualTo(JsonPath.read(first, "$.data.days[0].exercises[0].exerciseId"));
        call(post(PROGRAMS), token, programRequest("GYM", UUID.randomUUID())).andExpect(status().isOk());
        call(post(PROGRAMS), token, programRequest("GYM", UUID.randomUUID())).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.suggestionsLeft").value(0));
        call(post(PROGRAMS), token, programRequest("GYM", UUID.randomUUID()))
            .andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.code").value("AI_SUGGESTION_LIMIT"));
        assertThat(ai.generateCalls).hasSize(3);
        Map<String, Object> bad = programRequest("GYM", UUID.randomUUID());
        bad.put("sessionMinutes", 50);
        call(post(PROGRAMS), token, bad).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    // ---------- gợi ý thực đơn ----------

    @Test
    void mealTotalsAreComputedByBackendAndScaled() throws Exception {
        String token = userWithProfile();
        ai.generator = c -> reply(meals(ctx(c), "0.5"));
        String result = body(call(post(MEALS), token, mealRequest(UUID.randomUUID(), null, null))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.meals.length()").value(3))
            .andExpect(jsonPath("$.data.applied").value(false))
            .andExpect(jsonPath("$.data.suggestionsLeft").value(2)));
        JsonNode root = JSON.readTree(result).get("data");
        BigDecimal sum = BigDecimal.ZERO;
        boolean scaled = false;
        for (JsonNode meal : root.get("meals")) {
            for (JsonNode item : meal.get("items")) {
                BigDecimal perServing = jdbc.queryForObject("select calories_per_serving from foods where id = ?::uuid",
                    BigDecimal.class, item.get("foodId").asString());
                BigDecimal servings = item.get("servings").decimalValue();
                assertThat(item.get("kcal").decimalValue())
                    .isEqualByComparingTo(servings.multiply(perServing).setScale(2, RoundingMode.HALF_UP));
                sum = sum.add(servings.multiply(perServing));
                scaled |= servings.compareTo(new BigDecimal("0.5")) != 0;
            }
        }
        BigDecimal total = root.get("totals").get("kcal").decimalValue();
        assertThat(total).isEqualByComparingTo(sum.setScale(2, RoundingMode.HALF_UP));
        assertThat(total).isNotEqualByComparingTo("1");
        assertThat(scaled).isTrue();
        assertThat(total).isLessThanOrEqualTo(root.get("target").get("kcal").decimalValue());
    }

    @Test
    void avoidListExcludesFoods() throws Exception {
        String token = userWithProfile();
        fixtureFood("Tôm hùm nướng thử nghiệm");
        fixtureFood("Cơm gà thử nghiệm");
        call(post(MEALS), token, mealRequest(UUID.randomUUID(), "TÔM, mực", List.of("DINNER")))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.meals.length()").value(1))
            .andExpect(jsonPath("$.data.meals[0].mealType").value("DINNER"));
        JsonNode sent = ctx(ai.generateCalls.get(0));
        assertThat(sent.get("avoid").asString()).isEqualTo("TÔM, mực");
        assertThat(candidates(sent)).isNotEmpty().noneSatisfy(c -> {
            String name = " " + SearchText.normalize(c.get("name").asString()) + " ";
            assertThat(name.contains(" tom ") || name.contains(" muc ")).isTrue();
        });
        assertThat(ai.generateCalls.get(0).task()).contains("không ăn");
    }

    @Test
    void storedDislikedFoodsAndAllergiesAreExcluded() throws Exception {
        String token = userWithProfile();
        call(put("/api/v1/preferences"), token,
            Map.of("dislikedFoods", List.of("bò"), "allergies", List.of("tôm", "Bò")))
            .andExpect(status().isOk());
        // Ẩn tạm món khác để danh sách ứng viên không phụ thuộc lấy mẫu ngẫu nhiên.
        List<String> hidden = jdbc.queryForList(
            "update foods set is_active = false where is_active returning id::text", String.class);
        try {
            fixtureFood("Phở bò thử nghiệm");
            fixtureFood("Tôm hùm nướng thử nghiệm");
            fixtureFood("Cơm gà thử nghiệm");
            call(post(MEALS), token, mealRequest(UUID.randomUUID(), null, List.of("DINNER")))
                .andExpect(status().isOk());
        } finally {
            hidden.forEach(id -> jdbc.update("update foods set is_active = true where id = ?::uuid", id));
        }
        JsonNode sent = ctx(ai.generateCalls.get(0));
        assertThat(candidates(sent)).extracting(c -> c.get("name").asString()).containsExactly("Cơm gà thử nghiệm");
        assertThat(sent.get("avoid").asString()).isEqualTo("bò, tôm");
    }

    @Test
    void changingFitnessGoalUpdatesLimitsAndInvalidatesPendingPlan() throws Exception {
        String token = userWithProfile();
        UUID key = UUID.randomUUID();
        var first = mealRequest(key, null, null);
        JsonNode old = JSON.readTree(body(call(post(MEALS), token, first)
            .andExpect(status().isOk()))).get("data");
        call(put(TestHealth.PROFILE), token, TestHealth.update(today().minusYears(25), "GAIN_MUSCLE"))
            .andExpect(status().isOk());
        call(post(MEALS + "/" + old.get("id").asString() + "/apply"), token, null)
            .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("MEAL_TARGET_CHANGED"));
        call(post(MEALS), token, first).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("MEAL_TARGET_CHANGED"));
        call(get("/api/v1/meal-plans?date=" + today()), token, null)
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.entryCount").value(0));
        JsonNode updated = JSON.readTree(body(call(post(MEALS), token, mealRequest(UUID.randomUUID(), null, null))
            .andExpect(status().isOk()))).get("data");
        for (String metric : List.of("kcal", "protein", "carbs", "fat")) {
            BigDecimal limit = updated.get("target").get(metric).decimalValue();
            assertThat(limit).isNotEqualByComparingTo(old.get("target").get(metric).decimalValue());
            assertThat(updated.get("totals").get(metric).decimalValue()).isPositive();
        }
    }

    @Test
    void applyOnceOwnerOnly() throws Exception {
        String token = userWithProfile();
        String other = userWithProfile();
        UUID key = UUID.randomUUID();
        String result = body(call(post(MEALS), token, mealRequest(key, null, List.of("LUNCH", "DINNER")))
            .andExpect(status().isOk()));
        String id = JsonPath.read(result, "$.data.id");
        int items = ((List<?>) JsonPath.read(result, "$.data.meals[*].items[*]")).size();

        call(post(MEALS + "/" + id + "/apply"), other, null).andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        consent(token, "DISABLED");
        call(get(NUTRITION), token, null).andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("AI_CONSENT_REQUIRED"));
        call(post(MEALS + "/" + id + "/apply"), token, null).andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("AI_CONSENT_REQUIRED"));
        consent(token, "ENABLED");
        call(post(MEALS + "/" + id + "/apply"), token, null).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.entryCount").value(items))
            .andExpect(jsonPath("$.data.consumed.caloriesKcal").isNumber())
            .andExpect(jsonPath("$.data.meals[1].entries[0].nutrition.caloriesKcal").isNumber())
            .andExpect(jsonPath("$.data.planDate").value(today().toString()));
        call(post(MEALS + "/" + id + "/apply"), token, null).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("SUGGESTION_ALREADY_APPLIED"));
        // Gửi lặp sau khi áp dụng: trả bản đã lưu, applied = true, không gọi AI.
        call(post(MEALS), token, mealRequest(key, null, List.of("LUNCH", "DINNER"))).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.id").value(id)).andExpect(jsonPath("$.data.applied").value(true));
        assertThat(ai.generateCalls).hasSize(1);
    }

    @Test
    void applyWithInactiveFoodAddsNothing() throws Exception {
        String token = userWithProfile();
        String result = body(call(post(MEALS), token, mealRequest(UUID.randomUUID(), null, List.of("LUNCH")))
            .andExpect(status().isOk()));
        String id = JsonPath.read(result, "$.data.id");
        List<String> foods = JsonPath.read(result, "$.data.meals[*].items[*].foodId");
        String hidden = foods.get(foods.size() - 1);
        jdbc.update("update foods set is_active = false where id = ?::uuid", hidden);
        try {
            call(post(MEALS + "/" + id + "/apply"), token, null).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("FOOD_INACTIVE"));
            call(get("/api/v1/meal-plans?date=" + today()), token, null).andExpect(jsonPath("$.data.entryCount").value(0));
        } finally {
            jdbc.update("update foods set is_active = true where id = ?::uuid", hidden);
        }
        call(post(MEALS + "/" + id + "/apply"), token, null).andExpect(status().isOk());
    }

    private void fixtureFood(String name) {
        String code = "TEST-" + UUID.randomUUID().toString().substring(0, 8);
        String id = jdbc.queryForObject("""
            insert into foods (code, slug, name, search_name, category_id, category, serving_amount, serving_description,
                               calories_per_serving, protein_g_per_serving, carbs_g_per_serving, fat_g_per_serving, data_quality, source)
            values (?, 'test-' || gen_random_uuid(), ?, ?, (select id from food_categories where code = 'COM_CAC_LOAI'), 'Test', 1, '1 phần test',
                    450, 25, 50, 12, 'ESTIMATED', 'Fixture test docs/45')
            returning id::text
            """, String.class, code, name, SearchText.normalize(name));
        fixtureFoods.add(id);
    }
}
