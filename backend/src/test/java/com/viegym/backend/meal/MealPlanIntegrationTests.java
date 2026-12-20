package com.viegym.backend.meal;

import com.viegym.backend.TestAccounts;
import com.viegym.backend.TestHealth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.viegym.backend.TestcontainersConfiguration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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

/**
 * M01–M10 trong plan/huong-dan-ngay-10.md §6, theo quyết định ngày 2 (docs/23 §1). Món fixture
 * chèn riêng cho từng test và xóa sau test để không làm lệch số món của FoodLibraryIntegrationTests.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class MealPlanIntegrationTests {
    private static final String PLANS = "/api/v1/meal-plans";
    private static final String ENTRIES = PLANS + "/entries";
    private static final String DATED_ENTRIES = PLANS + "/{date}/entries";
    private static final String PASSWORD = "Matkhau123";
    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    private final List<String> fixtureFoods = new ArrayList<>();

    @AfterEach
    void removeFixtureFoods() {
        for (String id : fixtureFoods) {
            jdbc.update("delete from meal_template_items where food_id = ?::uuid", id);
            jdbc.update("delete from meal_entries where food_id = ?::uuid", id);
            jdbc.update("delete from foods where id = ?::uuid", id);
        }
    }

    /** Món A plan §4: mỗi phần 200 kcal / P10 / C30 / F4. */
    private String foodA() {
        return fixtureFood("Món A", "200", "10", "30", "4");
    }

    /** Món B plan §4: mỗi phần 100 kcal / P5 / C15 / F2. */
    private String foodB() {
        return fixtureFood("Món B", "100", "5", "15", "2");
    }

    private String fixtureFood(String name, String kcal, String protein, String carbs, String fat) {
        String code = "TEST-" + UUID.randomUUID().toString().substring(0, 8);
        String id = jdbc.queryForObject("""
            insert into foods (code, slug, name, search_name, category_id, category, serving_amount, serving_description,
                               calories_per_serving, protein_g_per_serving, carbs_g_per_serving, fat_g_per_serving, data_quality, source)
            values (?, 'test-' || gen_random_uuid(), ?, ?, (select id from food_categories order by sort_order limit 1), 'Test', 1, '1 phần test',
                    ?::numeric, ?::numeric, ?::numeric, ?::numeric, 'SOURCED', 'Fixture test ngày 10')
            returning id::text
            """, String.class, code, name, name.toLowerCase(), kcal, protein, carbs, fat);
        fixtureFoods.add(id);
        return id;
    }

    private static LocalDate today() {
        return LocalDate.now(ZONE);
    }

    private static Map<String, Object> entry(String mealType, String foodId, Object multiplier) {
        Map<String, Object> body = new HashMap<>();
        body.put("mealType", mealType);
        body.put("foodId", foodId);
        body.put("servingMultiplier", multiplier);
        return body;
    }

    private String newUser() throws Exception {
        String email = "m" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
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

    private ResultActions getPlan(String token, LocalDate date) throws Exception {
        return call(get(PLANS + (date == null ? "" : "?date=" + date)), token, null);
    }

    private ResultActions add(String token, LocalDate date, Object body) throws Exception {
        return call(post(DATED_ENTRIES, date), token, body);
    }

    private ResultActions update(String token, String entryId, Object body) throws Exception {
        return call(put(DATED_ENTRIES + "/{id}", today(), entryId), token, body);
    }

    private ResultActions remove(String token, String entryId) throws Exception {
        return call(delete(DATED_ENTRIES + "/{id}", today(), entryId), token, null);
    }

    private static String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString();
    }

    private String userId(String token) throws Exception {
        return JsonPath.read(body(call(get("/api/v1/users/me"), token, null).andExpect(status().isOk())), "$.data.id");
    }

    private int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    private int planCount(String token) throws Exception {
        return count("select count(*) from meal_plans where user_id = ?::uuid", userId(token));
    }

    private int entryCount(String token) throws Exception {
        return count("select count(*) from meal_entries e join meal_plans p on p.id = e.meal_plan_id "
            + "where p.user_id = ?::uuid", userId(token));
    }

    private static ResultActions expectTotals(ResultActions result, double kcal, double protein, double carbs,
                                              double fat) throws Exception {
        return result.andExpect(jsonPath("$.data.consumed.caloriesKcal").value(kcal))
            .andExpect(jsonPath("$.data.consumed.proteinG").value(protein))
            .andExpect(jsonPath("$.data.consumed.carbsG").value(carbs))
            .andExpect(jsonPath("$.data.consumed.fatG").value(fat));
    }

    private void putProfile(String token, String weightKg) throws Exception {
        call(post(TestHealth.PROFILE), token, TestHealth.create(today().minusYears(22), weightKg, "MAINTAIN_WEIGHT"))
            .andExpect(status().isCreated());
    }

    /** Target chỉ đổi qua PUT health profile (ghi cân nặng không đổi target). */
    private void changeGoal(String token, String fitnessGoal) throws Exception {
        call(put(TestHealth.PROFILE), token, TestHealth.update(today().minusYears(22), fitnessGoal))
            .andExpect(status().isOk());
    }

    // M01, A1, BR-N06 — fixture thêm/sửa/xóa khớp số cố định; thực đơn còn lại sau khi xóa.
    @Test
    void fixtureAddUpdateDelete() throws Exception {
        String token = newUser();
        String a = foodA();
        String b = foodB();
        LocalDate day = today();

        getPlan(token, day).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.planDate").value(day.toString()))
            .andExpect(jsonPath("$.data.entryCount").value(0))
            .andExpect(jsonPath("$.data.meals[0].entries", hasSize(0)))
            .andExpect(jsonPath("$.data.meals[3].entries", hasSize(0)))
            .andExpect(jsonPath("$.data.consumed.caloriesKcal").value(0.0))
            .andExpect(jsonPath("$.data.target").doesNotExist())
            .andExpect(jsonPath("$.data.remaining").doesNotExist());
        assertThat(planCount(token)).isZero();

        String first = body(add(token, day, entry("LUNCH", a, 1.5)).andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.meals[1].entries[0].foodName").value("Món A"))
            .andExpect(jsonPath("$.data.meals[1].entries[0].servingMultiplier").value(1.5))
            .andExpect(jsonPath("$.data.meals[1].entries[0].nutrition.caloriesKcal").value(300.0))
            .andExpect(jsonPath("$.data.meals[1].entries[0].nutrition.proteinG").value(15.0))
            .andExpect(jsonPath("$.data.meals[1].entries[0].servingDescription").value("1 phần test")));
        String entryA = JsonPath.read(first, "$.data.meals[1].entries[0].id");

        String second = body(expectTotals(add(token, day, entry("DINNER", b, 2)).andExpect(status().isCreated()),
            500.0, 25.0, 75.0, 10.0)
            .andExpect(jsonPath("$.data.entryCount").value(2))
            .andExpect(jsonPath("$.data.meals[1].totals.caloriesKcal").value(300.0))
            .andExpect(jsonPath("$.data.meals[2].totals.caloriesKcal").value(200.0))
            .andExpect(jsonPath("$.data.meals[0].totals.caloriesKcal").value(0.0)));
        String entryB = JsonPath.read(second, "$.data.meals[2].entries[0].id");

        expectTotals(update(token, entryA, Map.of("servingMultiplier", 1)).andExpect(status().isOk()), 400.0, 20.0, 60.0, 8.0)
            .andExpect(jsonPath("$.data.meals[1].entries[0].servingMultiplier").value(1.0));
        expectTotals(getPlan(token, day).andExpect(status().isOk()), 400.0, 20.0, 60.0, 8.0);

        expectTotals(remove(token, entryB).andExpect(status().isOk()), 200.0, 10.0, 30.0, 4.0)
            .andExpect(jsonPath("$.data.meals[2].entries", hasSize(0)));

        // Đổi bữa: mục chuyển sang bữa mới, tổng giữ nguyên.
        update(token, entryA, Map.of("mealType", "SNACK")).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.meals[1].entries", hasSize(0)))
            .andExpect(jsonPath("$.data.meals[3].entries[0].id").value(entryA))
            .andExpect(jsonPath("$.data.meals[3].totals.caloriesKcal").value(200.0))
            .andExpect(jsonPath("$.data.consumed.caloriesKcal").value(200.0));

        remove(token, entryA).andExpect(status().isOk()).andExpect(jsonPath("$.data.entryCount").value(0));
        assertThat(planCount(token)).isEqualTo(1);
        remove(token, entryA).andExpect(status().isNotFound());
    }

    // M02, A3 — dữ liệu sai bị từ chối, không tạo thực đơn hay mục nào.
    @Test
    void invalidInputIsRejected() throws Exception {
        String token = newUser();
        String a = foodA();
        LocalDate day = today();
        for (Object multiplier : java.util.Arrays.asList(0, -1, 20.01, 21, 1.2551, null)) {
            add(token, day, entry("LUNCH", a, multiplier)).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[?(@.field=='servingMultiplier')]").exists());
        }
        record Case(String field, Object body) {}
        List<Case> cases = List.of(
            new Case("servingMultiplier", entry("LUNCH", a, "abc")),
            new Case("mealType", entry("BRUNCH", a, 1)),
            new Case("mealType", entry(null, a, 1)),
            new Case("foodId", entry("LUNCH", null, 1)),
            new Case("foodId", entry("LUNCH", "khong-phai-uuid", 1)));
        for (Case c : cases) {
            add(token, day, c.body()).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[?(@.field=='" + c.field() + "')]").exists());
        }
        add(token, LocalDate.of(1999, 12, 31), entry("LUNCH", a, 1)).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors[?(@.field=='date')]").exists());
        call(post(ENTRIES), token, entry("LUNCH", a, 1)).andExpect(status().isNotFound());
        call(post(DATED_ENTRIES, day), token, "{").andExpect(status().isBadRequest());
        assertThat(planCount(token)).isZero();

        // Biên hợp lệ: 0.01 và 20.
        add(token, day, entry("LUNCH", a, 0.01)).andExpect(status().isCreated());
        String created = body(add(token, day, entry("LUNCH", a, 20)).andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.consumed.caloriesKcal").value(4002.0)));
        String entryId = JsonPath.read(created, "$.data.meals[1].entries[1].id");

        update(token, entryId, Map.of()).andExpect(status().isUnprocessableContent());
        update(token, entryId, Map.of("servingMultiplier", 0)).andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.errors[?(@.field=='servingMultiplier')]").exists());
        update(token, entryId, Map.of("servingMultiplier", 1.0001)).andExpect(status().isUnprocessableContent());
        update(token, entryId, Map.of("mealType", "BRUNCH")).andExpect(status().isBadRequest());
        getPlan(token, day).andExpect(jsonPath("$.data.consumed.caloriesKcal").value(4002.0));
        getPlan(token, null).andExpect(status().isOk());
        call(get(PLANS + "?date=2026-13-01"), token, null).andExpect(status().isBadRequest());
        call(put(DATED_ENTRIES + "/khong-phai-uuid", day), token, Map.of("servingMultiplier", 1)).andExpect(status().isBadRequest());
    }

    @Test
    void gramEntryRoundsMultiplierAndKeepsOriginalPortionForEdits() throws Exception {
        String token = newUser();
        String food = foodA();
        Map<String, Object> grams = Map.of("mealType", "SNACK", "mealSortOrder", 2,
            "foodId", food, "inputUnit", "GRAM", "inputAmount", 100);
        add(token, today(), grams).andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("GRAM_NOT_SUPPORTED"));
        jdbc.update("update foods set grams_per_serving = 150 where id = ?::uuid", food);
        Map<String, Object> both = new HashMap<>(grams);
        both.put("servingMultiplier", 1);
        add(token, today(), both).andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        String plan = body(add(token, today(), grams).andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.meals[4].sortOrder").value(2))
            .andExpect(jsonPath("$.data.meals[4].entries[0].inputAmount").value(100))
            .andExpect(jsonPath("$.data.meals[4].entries[0].servingMultiplier").value(0.667))
            .andExpect(jsonPath("$.data.meals[4].entries[0].servingSize").value(150))
            .andExpect(jsonPath("$.data.meals[4].entries[0].servingUnit").value("g"))
            .andExpect(jsonPath("$.data.consumed.caloriesKcal").value(133.4)));
        String id = JsonPath.read(plan, "$.data.meals[4].entries[0].id");
        jdbc.update("update foods set grams_per_serving = 300 where id = ?::uuid", food);
        update(token, id, Map.of("inputAmount", 75, "inputUnit", "GRAM")).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.meals[4].entries[0].servingMultiplier").value(0.5))
            .andExpect(jsonPath("$.data.consumed.caloriesKcal").value(100));
        call(delete(DATED_ENTRIES + "/{id}", today().minusDays(1), id), token, null)
            .andExpect(status().isNotFound());
    }

    @Test
    void templateMergeUsesCurrentPortionAndSkipsUnavailableFoods() throws Exception {
        String token = newUser();
        String other = newUser();
        String a = foodA();
        String b = foodB();
        jdbc.update("update foods set grams_per_serving = 100 where id = ?::uuid", a);
        add(token, today(), entry("BREAKFAST", b, 1)).andExpect(status().isCreated());
        String plan = body(add(token, today(), Map.of("foodId", a, "mealType", "LUNCH",
            "inputUnit", "GRAM", "inputAmount", 100)).andExpect(status().isCreated()));
        String planId = JsonPath.read(plan, "$.data.id");
        String base = "/api/v1/meal-templates";
        var source = Map.of("name", "Mẫu", "sourceMealPlanId", planId);
        call(post(base), other, source).andExpect(status().isNotFound());
        String created = body(call(post(base), token, source).andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.itemCount").value(2)));
        String path = base + "/" + JsonPath.read(created, "$.data.id");
        call(get(path), other, null).andExpect(status().isNotFound());
        call(put(path), token, Map.of("name", "Mẫu mới")).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.name").value("Mẫu mới"));
        LocalDate next = today().plusDays(1);
        add(token, next, entry("DINNER", b, 1)).andExpect(status().isCreated());
        jdbc.update("update foods set is_active = false where id = ?::uuid", b);
        jdbc.update("update foods set grams_per_serving = 200 where id = ?::uuid", a);
        var apply = Map.of("targetDate", next.toString(), "mode", "MERGE");
        call(post(path + "/apply"), other, apply).andExpect(status().isNotFound());
        call(post(path + "/apply"), token, apply).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.appliedCount").value(1))
            .andExpect(jsonPath("$.data.blockedItems[0].foodId").value(b))
            .andExpect(jsonPath("$.data.mealPlan.entryCount").value(2))
            .andExpect(jsonPath("$.data.mealPlan.meals[1].entries[0].servingMultiplier").value(0.5))
            .andExpect(jsonPath("$.data.mealPlan.consumed.caloriesKcal").value(200));
        call(delete(path), token, null).andExpect(status().isNoContent());
        call(get(path), token, null).andExpect(status().isNotFound());
        getPlan(token, today()).andExpect(jsonPath("$.data.entryCount").value(2));
    }

    // M03, M04, NUT-BR08, BR-N04 — mỗi lần thêm là một mục riêng; kcal app gửi lên bị bỏ qua.
    @Test
    void eachAddIsSeparateEntryAndClientNutritionIgnored() throws Exception {
        String token = newUser();
        String a = foodA();
        Map<String, Object> body = entry("BREAKFAST", a, 1);
        body.put("kcal", 1);
        body.put("kcalPerServing", 1);
        body.put("userId", UUID.randomUUID().toString());

        add(token, today(), body).andExpect(status().isCreated());
        add(token, today(), body).andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.meals[0].entries", hasSize(2)))
            .andExpect(jsonPath("$.data.meals[0].entries[0].nutrition.caloriesKcal").value(200.0))
            .andExpect(jsonPath("$.data.consumed.caloriesKcal").value(400.0));
        assertThat(entryCount(token)).isEqualTo(2);
        assertThat(planCount(token)).isEqualTo(1);
    }

    // M05, NUT-BR01 — hai request thêm món đầu ngày song song: một thực đơn, hai mục.
    @Test
    void concurrentFirstAddCreatesOnePlan() throws Exception {
        String token = newUser();
        String a = foodA();
        String b = foodB();
        LocalDate day = today().plusDays(1);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Callable<Integer>> tasks = List.of(a, b).stream().<Callable<Integer>>map(food -> () -> {
                start.await();
                return add(token, day, entry("LUNCH", food, 1)).andReturn().getResponse().getStatus();
            }).toList();
            List<Future<Integer>> results = tasks.stream().map(pool::submit).toList();
            start.countDown();
            for (Future<Integer> result : results) {
                assertThat(result.get()).isEqualTo(201);
            }
        } finally {
            pool.shutdownNow();
        }
        assertThat(planCount(token)).isEqualTo(1);
        expectTotals(getPlan(token, day), 300.0, 15.0, 45.0, 6.0).andExpect(jsonPath("$.data.entryCount").value(2));
    }

    // M06, NUT-BR05 — admin sửa món: mục đã ghi giữ tên và số liệu cũ, sửa số phần dùng snapshot cũ.
    @Test
    void foodEditDoesNotChangeEntries() throws Exception {
        String token = newUser();
        String a = foodA();
        String created = body(add(token, today(), entry("LUNCH", a, 1.5)).andExpect(status().isCreated()));
        String entryId = JsonPath.read(created, "$.data.meals[1].entries[0].id");
        assertThat(count("select food_revision from meal_entries where id = ?::uuid", entryId)).isEqualTo(1);

        jdbc.update("""
            update foods set name = 'Món A đã sửa', calories_per_serving = 999, protein_g_per_serving = 99,
                             revision = revision + 1 where id = ?::uuid
            """, a);

        getPlan(token, today()).andExpect(jsonPath("$.data.meals[1].entries[0].foodName").value("Món A"))
            .andExpect(jsonPath("$.data.meals[1].entries[0].nutrition.caloriesKcal").value(300.0));
        update(token, entryId, Map.of("servingMultiplier", 2)).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.meals[1].entries[0].foodName").value("Món A"))
            .andExpect(jsonPath("$.data.consumed.caloriesKcal").value(400.0))
            .andExpect(jsonPath("$.data.consumed.proteinG").value(20.0));

        // Mục thêm sau khi sửa lấy số liệu mới và revision mới.
        add(token, today(), entry("DINNER", a, 1)).andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.meals[2].entries[0].foodName").value("Món A đã sửa"))
            .andExpect(jsonPath("$.data.consumed.caloriesKcal").value(1399.0));
        assertThat(count("select max(food_revision) from meal_entries where food_id = ?::uuid", a)).isEqualTo(2);
    }

    // Snapshot phải chứa vừa món admin cho nhập (tên 180 ký tự, đơn vị 30 ký tự), không lỗi 500.
    @Test
    void longFoodNameAndUnitFitSnapshot() throws Exception {
        String token = newUser();
        String longName = "Đ".repeat(180);
        String food = fixtureFood(longName, "200", "10", "30", "4");
        jdbc.update("update foods set serving_unit = ? where id = ?::uuid", "u".repeat(30), food);
        add(token, today(), entry("LUNCH", food, 1)).andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.meals[1].entries[0].foodName").value(longName));
    }

    // M07, A4, NUT-BR06 — món bị ẩn: không thêm mới, mục đã ghi vẫn xem/sửa/xóa được.
    @Test
    void inactiveFoodBlocksNewEntriesOnly() throws Exception {
        String token = newUser();
        String a = foodA();
        String created = body(add(token, today(), entry("LUNCH", a, 1)).andExpect(status().isCreated()));
        String entryId = JsonPath.read(created, "$.data.meals[1].entries[0].id");
        jdbc.update("update foods set is_active = false where id = ?::uuid", a);

        add(token, today(), entry("LUNCH", a, 1)).andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        add(token, today(), entry("LUNCH", UUID.randomUUID().toString(), 1)).andExpect(status().isNotFound());
        assertThat(entryCount(token)).isEqualTo(1);

        getPlan(token, today()).andExpect(jsonPath("$.data.meals[1].entries[0].foodName").value("Món A"));
        update(token, entryId, Map.of("servingMultiplier", 2)).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.consumed.caloriesKcal").value(400.0));
        remove(token, entryId).andExpect(status().isOk()).andExpect(jsonPath("$.data.entryCount").value(0));
    }

    // M08, A9 — B không đọc/sửa/xóa được mục của A; ngày và tài khoản không trộn dữ liệu.
    @Test
    void entriesAreIsolatedPerUser() throws Exception {
        String tokenA = newUser();
        String tokenB = newUser();
        String a = foodA();
        String created = body(add(tokenA, today(), entry("LUNCH", a, 1)).andExpect(status().isCreated()));
        String entryId = JsonPath.read(created, "$.data.meals[1].entries[0].id");

        getPlan(tokenB, today()).andExpect(jsonPath("$.data.entryCount").value(0));
        update(tokenB, entryId, Map.of("servingMultiplier", 5)).andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        remove(tokenB, entryId).andExpect(status().isNotFound());
        getPlan(tokenA, today()).andExpect(jsonPath("$.data.meals[1].entries[0].servingMultiplier").value(1.0));
        getPlan(tokenA, today().minusDays(1)).andExpect(jsonPath("$.data.entryCount").value(0));
        assertThat(planCount(tokenB)).isZero();

        mvc.perform(get(PLANS)).andExpect(status().isUnauthorized());
        mvc.perform(post(DATED_ENTRIES, today()).contentType(MediaType.APPLICATION_JSON)
            .content(JSON.writeValueAsString(entry("LUNCH", a, 1)))).andExpect(status().isUnauthorized());
    }

    // M09, A7, A8, NUT-BR09 — so với mục tiêu hiện tại; vượt thì remaining âm; đổi hồ sơ không đổi mục đã ghi.
    @Test
    void comparesWithCurrentTarget() throws Exception {
        String token = newUser();
        String a = foodA();
        LocalDate yesterday = today().minusDays(1);
        add(token, yesterday, entry("DINNER", a, 1)).andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.target").doesNotExist());

        putProfile(token, "65");
        String plan = body(getPlan(token, yesterday).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.target.caloriesKcal").isNumber())
            .andExpect(jsonPath("$.data.targetSource").value("CURRENT")));
        double target = ((Number) JsonPath.read(plan, "$.data.target.caloriesKcal")).doubleValue();
        double remaining = ((Number) JsonPath.read(plan, "$.data.remaining.caloriesKcal")).doubleValue();
        assertThat(remaining).isEqualTo(target - 200.0);

        add(token, today(), entry("LUNCH", a, 20)).andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.remaining.caloriesKcal").value(org.hamcrest.Matchers.closeTo(target - 4000.0, 0.001), Double.class))
            .andExpect(jsonPath("$.data.warnings[0].code").value("CALORIES_OVER"))
            .andExpect(jsonPath("$.data.warnings[0].overBy").value(org.hamcrest.Matchers.closeTo(4000.0 - target, 0.001), Double.class));
        assertThat(target - 4000.0).isNegative();

        LocalDate withSnapshot = yesterday.minusDays(1);
        add(token, withSnapshot, entry("DINNER", a, 1)).andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.targetSource").value("SNAPSHOT"));
        changeGoal(token, "GAIN_WEIGHT");
        getPlan(token, withSnapshot).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.targetSource").value("SNAPSHOT"))
            .andExpect(jsonPath("$.data.target.caloriesKcal").value(target));
        String after = body(getPlan(token, yesterday));
        assertThat(((Number) JsonPath.read(after, "$.data.target.caloriesKcal")).doubleValue()).isGreaterThan(target);
        assertThat(((Number) JsonPath.read(after, "$.data.consumed.caloriesKcal")).doubleValue()).isEqualTo(200.0);
    }

    // M10, BR-N07 — ngày theo múi giờ user; tối đa 7 ngày tới; ngày quá khứ ghi được.
    @Test
    void datesFollowUserTimezone() throws Exception {
        String ahead = newUser();
        String behind = newUser();
        jdbc.update("update users set timezone = 'Pacific/Kiritimati' where id = ?::uuid", userId(ahead));
        jdbc.update("update users set timezone = 'Pacific/Pago_Pago' where id = ?::uuid", userId(behind));
        // UTC+14 và UTC−11 cách nhau 25 giờ: luôn khác ngày.
        LocalDate todayAhead = LocalDate.now(ZoneId.of("Pacific/Kiritimati"));
        LocalDate todayBehind = LocalDate.now(ZoneId.of("Pacific/Pago_Pago"));
        assertThat(todayAhead).isAfter(todayBehind);

        getPlan(ahead, null).andExpect(jsonPath("$.data.planDate").value(todayAhead.toString()));
        getPlan(behind, null).andExpect(jsonPath("$.data.planDate").value(todayBehind.toString()));

        String a = foodA();
        LocalDate lastAhead = todayAhead.plusDays(7);
        add(ahead, lastAhead, entry("LUNCH", a, 1)).andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.planDate").value(lastAhead.toString()));
        add(ahead, lastAhead.plusDays(1), entry("LUNCH", a, 1)).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors[?(@.field=='date')]").exists());
        // Cùng ngày đó là quá 7 ngày với user ở múi giờ chậm hơn.
        add(behind, lastAhead, entry("LUNCH", a, 1)).andExpect(status().isBadRequest());
        add(behind, todayBehind.minusDays(30), entry("LUNCH", a, 1)).andExpect(status().isCreated());
        assertThat(count("select count(*) from meal_plans where user_id = ?::uuid and plan_date = ?",
            userId(ahead), lastAhead)).isEqualTo(1);
    }

    private ResultActions setEaten(String token, String entryId, boolean eaten) throws Exception {
        return call(put(ENTRIES + "/" + entryId + "/eaten"), token, Map.of("eaten", eaten));
    }

    private ResultActions setMealEaten(String token, LocalDate date, String mealType, boolean eaten)
        throws Exception {
        return call(put(PLANS + "/eaten"), token,
            Map.of("date", date.toString(), "mealType", mealType, "eaten", eaten));
    }

    // D10: tích/bỏ tích không đổi consumed, sửa số phần không đổi eaten.
    @Test
    void markEntryEatenAndUneaten() throws Exception {
        String token = newUser();
        putProfile(token, "65");
        String a = foodA();
        String b = foodB();
        String first = body(add(token, today(), entry("LUNCH", a, 1.5)).andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.meals[1].entries[0].eaten").value(false))
            .andExpect(jsonPath("$.data.consumed.caloriesKcal").value(300.0))
            .andExpect(jsonPath("$.data.eaten.caloriesKcal").value(0.0)));
        String entryA = JsonPath.read(first, "$.data.meals[1].entries[0].id");
        add(token, today(), entry("DINNER", b, 2)).andExpect(status().isCreated());

        setEaten(token, entryA, true).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.meals[1].entries[0].eaten").value(true))
            .andExpect(jsonPath("$.data.meals[1].entries[0].eatenAt").isNotEmpty())
            .andExpect(jsonPath("$.data.meals[1].totals.caloriesKcal").value(300.0))
            .andExpect(jsonPath("$.data.meals[1].totals.proteinG").value(15.0))
            .andExpect(jsonPath("$.data.consumed.caloriesKcal").value(500.0))
            // Chỉ món đã tích: món A (1.5 phần = 300 kcal, 15 g đạm); món B chưa tích không tính.
            .andExpect(jsonPath("$.data.eaten.caloriesKcal").value(300.0))
            .andExpect(jsonPath("$.data.eaten.proteinG").value(15.0))
            .andExpect(jsonPath("$.data.remaining.caloriesKcal").isNumber());
        String eatenAt = jdbc.queryForObject("select eaten_at::text from meal_entries where id = ?::uuid",
            String.class, entryA);

        // Idempotent: giữ eaten_at cũ.
        setEaten(token, entryA, true).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("select eaten_at::text from meal_entries where id = ?::uuid",
            String.class, entryA)).isEqualTo(eatenAt);

        // Sửa số phần giữ eaten, tổng bữa thay đổi theo số phần mới.
        update(token, entryA, Map.of("servingMultiplier", 1)).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.meals[1].entries[0].eaten").value(true))
            .andExpect(jsonPath("$.data.meals[1].totals.caloriesKcal").value(200.0))
            .andExpect(jsonPath("$.data.eaten.caloriesKcal").value(200.0));

        setEaten(token, entryA, false).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.meals[1].entries[0].eaten").value(false))
            .andExpect(jsonPath("$.data.meals[1].entries[0].eatenAt").doesNotExist())
            .andExpect(jsonPath("$.data.consumed.caloriesKcal").value(400.0))
            .andExpect(jsonPath("$.data.eaten.caloriesKcal").value(0.0));
    }

    // docs/47 §A2 — cả bữa: chỉ bữa đó, bữa trống không đổi gì, bỏ đánh dấu cả bữa.
    @Test
    void markWholeMealEaten() throws Exception {
        String token = newUser();
        String a = foodA();
        String b = foodB();
        add(token, today(), entry("LUNCH", a, 1)).andExpect(status().isCreated());
        add(token, today(), entry("LUNCH", b, 2)).andExpect(status().isCreated());
        add(token, today(), entry("DINNER", b, 1)).andExpect(status().isCreated());

        setMealEaten(token, today(), "LUNCH", true).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.meals[1].entries[0].eaten").value(true))
            .andExpect(jsonPath("$.data.meals[1].entries[1].eaten").value(true))
            .andExpect(jsonPath("$.data.meals[2].entries[0].eaten").value(false))
            .andExpect(jsonPath("$.data.meals[1].totals.caloriesKcal").value(400.0))
            .andExpect(jsonPath("$.data.consumed.caloriesKcal").value(500.0));

        setMealEaten(token, today(), "BREAKFAST", true).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.meals[1].totals.caloriesKcal").value(400.0));

        setMealEaten(token, today(), "LUNCH", false).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.meals[1].entries[0].eaten").value(false))
            .andExpect(jsonPath("$.data.meals[1].entries[1].eaten").value(false))
            .andExpect(jsonPath("$.data.consumed.caloriesKcal").value(500.0));

        // Ngày chưa có thực đơn: 200, không tạo dữ liệu.
        setMealEaten(token, today().minusDays(3), "LUNCH", true).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.entryCount").value(0));
        assertThat(planCount(token)).isEqualTo(1);
    }

    // docs/47 §A2 — ngày tương lai 422 (cả hai endpoint); ngày đã qua được; user khác 404.
    @Test
    void eatenRejectsFutureAndOtherUsers() throws Exception {
        String token = newUser();
        String other = newUser();
        String a = foodA();
        LocalDate tomorrow = today().plusDays(1);
        String future = body(add(token, tomorrow, entry("LUNCH", a, 1)).andExpect(status().isCreated()));
        String futureEntry = JsonPath.read(future, "$.data.meals[1].entries[0].id");
        String past = body(add(token, today().minusDays(2), entry("LUNCH", a, 1)).andExpect(status().isCreated()));
        String pastEntry = JsonPath.read(past, "$.data.meals[1].entries[0].id");

        setEaten(token, futureEntry, true).andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.code").value("MEAL_DATE_IN_FUTURE"));
        setMealEaten(token, tomorrow, "LUNCH", true).andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.code").value("MEAL_DATE_IN_FUTURE"));
        assertThat(count("select count(*) from meal_entries where id = ?::uuid and eaten_at is not null", futureEntry)).isZero();

        setEaten(token, pastEntry, true).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.meals[1].entries[0].eaten").value(true))
            .andExpect(jsonPath("$.data.consumed.caloriesKcal").value(200.0));

        setEaten(other, pastEntry, true).andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        setEaten(token, UUID.randomUUID().toString(), true).andExpect(status().isNotFound());
        call(put(ENTRIES + "/" + pastEntry + "/eaten"), token, "{}").andExpect(status().isBadRequest());
    }
}
