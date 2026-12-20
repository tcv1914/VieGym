package com.viegym.backend.admin;

import com.viegym.backend.TestAccounts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.viegym.backend.TestcontainersConfiguration;
import com.viegym.backend.auth.repository.UserRepository;
import jakarta.validation.Validator;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/** AD01–AD09 của plan/huong-dan-ngay-14.md §5 theo docs/05 §13 và docs/31. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AdminIntegrationTests {
    private static final String PASSWORD = "Matkhau123";
    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String FOODS = "/api/v1/admin/foods";
    private static final String EXERCISES = "/api/v1/admin/exercises";
    private static final String USERS = "/api/v1/admin/users";
    // Seed V5.
    private static final String CATEGORY = "Bánh đa, bún, phở";
    private static final String PUSH_UP = "485e3b1c-daf3-5a2c-9b07-7093d2b0987d";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    UserRepository userRepository;

    @Autowired
    com.viegym.backend.auth.SessionService sessionService;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    Validator validator;

    @Autowired
    Clock clock;

    @Autowired
    TransactionTemplate tx;

    /** Catalog test khác đếm chính xác số món/bài seed: xóa bản ghi admin test tạo (mã ADM-/admin-). */
    @AfterEach
    void removeCreatedCatalog() {
        jdbc.update("delete from meal_entries where food_id in (select id from foods where code like 'ADM-%')");
        jdbc.update("delete from foods where code like 'ADM-%'");
        jdbc.update("delete from food_categories where code like 'ADM\\_%'");
        String adminDays = "select workout_day_id from workout_exercises where exercise_id in "
            + "(select id from exercises where code like 'admin-%')";
        jdbc.update("delete from workout_schedules where workout_day_id in (" + adminDays + ")");
        jdbc.update("delete from workout_days where id in (" + adminDays + ")");
        jdbc.update("delete from exercises where code like 'admin-%'");
    }

    // AD01 — USER gọi thẳng API admin: 403; chưa đăng nhập: 401.
    @Test
    void onlyAdminsReachAdminApi() throws Exception {
        Account user = newUser();
        for (String path : List.of(FOODS, EXERCISES, USERS, "/api/v1/admin/food-options")) {
            call(get(path), user.access, null).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
            mvc.perform(get(path)).andExpect(status().isUnauthorized());
        }
        call(post(FOODS), user.access, food("Món lén", "200", "10", "30", "5", true)).andExpect(status().isForbidden());
        call(post(EXERCISES), user.access, exercise("Bài lén", false)).andExpect(status().isForbidden());
        call(delete(EXERCISES + "/" + PUSH_UP), user.access, null).andExpect(status().isForbidden());
        call(put(USERS + "/" + user.id + "/status"), user.access, Map.of("status", "LOCKED", "reason", "x"))
            .andExpect(status().isForbidden());
        // Field role trong đăng ký bị bỏ qua: không tự thành ADMIN.
        String email = "r" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"%s\",\"displayName\":\"X\",\"role\":\"ADMIN\",\"status\":\"ACTIVE\"}"
                    .formatted(email, PASSWORD)))
            .andExpect(status().isCreated());
        assertThat(jdbc.queryForObject("select role || '/' || status from users where email = ?", String.class, email))
            .isEqualTo("USER/PENDING");

        Account admin = newAdmin();
        call(delete(FOODS + "/" + UUID.randomUUID()), admin.access, null).andExpect(status().isNotFound());
    }

    // AD02 — admin tạo món đủ nguồn → user tìm thấy món PUBLIC; có audit CREATE.
    @Test
    void createdFoodIsVisibleToUsers() throws Exception {
        Account admin = newAdmin();
        Account user = newUser();
        String name = "Bún thử " + UUID.randomUUID().toString().substring(0, 6);
        String created = body(call(post(FOODS), admin.access, food(name, "400", "20", "60", "8.9", true))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.code").value(org.hamcrest.Matchers.startsWith("ADM-")))
            .andExpect(jsonPath("$.data.revision").value(1))
            .andExpect(jsonPath("$.data.visibility").value("PUBLIC"))
            .andExpect(jsonPath("$.data.slug").value(org.hamcrest.Matchers.startsWith("bun-thu-")))
            .andExpect(jsonPath("$.data.category").value(CATEGORY))
            .andExpect(jsonPath("$.data.servingUnit").value("phần"))
            .andExpect(jsonPath("$.data.estimated").value(true))
            .andExpect(jsonPath("$.data.warnings.length()").value(0)));
        String id = JsonPath.read(created, "$.data.id");
        assertThat(jdbc.queryForObject("select data_quality || ':' || is_active || ':' || source from foods "
            + "where id = ?::uuid", String.class, id)).isEqualTo("ESTIMATED:true:Tự đo tại bếp thử");

        call(get("/api/v1/foods?q=" + name), user.access, null).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content.length()").value(1))
            .andExpect(jsonPath("$.data.content[0].id").value(id));
        call(get("/api/v1/foods/" + id), user.access, null).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.dataSource").value("Tự đo tại bếp thử"));
        assertThat(audit("FOOD", id)).containsExactly("CREATE:null");
    }

    @Test
    void invalidFoodIsRejectedAndMacroMismatchOnlyWarns() throws Exception {
        Account admin = newAdmin();
        Map<String, Object> noName = food("x", "400", "20", "60", "8.9", true);
        noName.put("name", " ");
        expectFieldError(call(post(FOODS), admin.access, noName), "name");

        Map<String, Object> zeroAmount = food("Lượng 0", "400", "20", "60", "8.9", true);
        zeroAmount.put("servingAmount", 0);
        expectFieldError(call(post(FOODS), admin.access, zeroAmount), "servingAmount");

        Map<String, Object> zeroGrams = food("Gram 0", "400", "20", "60", "8.9", true);
        zeroGrams.put("gramsPerServing", 0);
        expectFieldError(call(post(FOODS), admin.access, zeroGrams), "gramsPerServing");

        Map<String, Object> badVisibility = food("Hiển thị lạ", "400", "20", "60", "8.9", true);
        badVisibility.put("visibility", "DELETED");
        expectFieldError(call(post(FOODS), admin.access, badVisibility), "visibility");

        Map<String, Object> withRevision = food("Có revision", "400", "20", "60", "8.9", true);
        withRevision.put("revision", 1);
        expectFieldError(call(post(FOODS), admin.access, withRevision), "revision");

        expectFieldError(call(post(FOODS), admin.access, food("Âm", "400", "-1", "60", "8.9", true)),
            "proteinGPerServing");
        expectFieldError(call(post(FOODS), admin.access, food("Âm kcal", "-5", "1", "6", "8.9", true)),
            "caloriesPerServing");

        // 4×20 + 4×60 + 9×8,9 = 400,1 kcal; ghi 600 → lệch > 15%: vẫn lưu được, kèm cảnh báo.
        String id = JsonPath.read(body(call(post(FOODS), admin.access, food("Lệch kcal", "600", "20", "60", "8.9", true))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.warnings.length()").value(1))
            .andExpect(jsonPath("$.data.visibility").value("PUBLIC"))), "$.data.id");
        call(get(FOODS + "/" + id), admin.access, null).andExpect(jsonPath("$.data.warnings.length()").value(1));
        // Nước: 0 kcal, 0 đạm/bột/béo là hợp lệ, không cảnh báo.
        call(post(FOODS), admin.access, food("Nước lọc thử", "0", "0", "0", "0", true)).andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.warnings.length()").value(0));

        // Sửa số liệu về đúng → hết cảnh báo; nhóm món chưa có được thêm mới.
        Map<String, Object> fix = food("Lệch kcal", "400", "20", "60", "8.9", true);
        fix.put("revision", 1);
        fix.put("category", "Nhóm thử " + UUID.randomUUID().toString().substring(0, 6));
        call(put(FOODS + "/" + id), admin.access, fix).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.warnings.length()").value(0))
            .andExpect(jsonPath("$.data.category").value(fix.get("category")));
        assertThat(count("select count(*) from foods f join food_categories c on c.id = f.category_id "
            + "where f.id = ?::uuid and c.name = f.category", id)).isEqualTo(1);
    }

    @Test
    void foodSlugIsUnique() throws Exception {
        Account admin = newAdmin();
        String slug = "slug-" + UUID.randomUUID().toString().substring(0, 8);
        Map<String, Object> first = food("Món slug A " + UUID.randomUUID(), "400", "20", "60", "8.9", true);
        first.put("slug", slug);
        call(post(FOODS), admin.access, first).andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.slug").value(slug));
        Map<String, Object> second = food("Món slug B " + UUID.randomUUID(), "400", "20", "60", "8.9", true);
        second.put("slug", slug);
        call(post(FOODS), admin.access, second).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("FOOD_SLUG_TAKEN"))
            .andExpect(jsonPath("$.errors[?(@.field=='slug')]").exists());
    }

    // AD03 — hai cửa sổ sửa cùng revision: request sau 409; lưu không đổi gì thì không tăng revision.
    @Test
    void staleRevisionConflicts() throws Exception {
        Account admin = newAdmin();
        String id = JsonPath.read(body(call(post(FOODS), admin.access,
            food("Phở thử " + UUID.randomUUID().toString().substring(0, 6), "400", "20", "60", "8.9", true))
            .andExpect(status().isCreated())), "$.data.id");

        Map<String, Object> unchanged = food(JsonPath.read(body(call(get(FOODS + "/" + id), admin.access, null)),
            "$.data.name"), "400", "20", "60", "8.9", true);
        unchanged.put("revision", 1);
        call(put(FOODS + "/" + id), admin.access, unchanged).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.revision").value(1));

        Map<String, Object> first = new HashMap<>(unchanged);
        first.put("caloriesPerServing", 410);
        Map<String, Object> second = new HashMap<>(unchanged);
        second.put("sourceNote", "Ghi chú khác");
        call(put(FOODS + "/" + id), admin.access, first).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.revision").value(2));
        call(put(FOODS + "/" + id), admin.access, second).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("VERSION_CONFLICT"))
            .andExpect(jsonPath("$.data.currentRevision").value(2));
        call(get(FOODS + "/" + id), admin.access, null)
            .andExpect(jsonPath("$.data.sourceNote").value("Giá trị trung bình"));

        Map<String, Object> missing = new HashMap<>(unchanged);
        missing.remove("revision");
        expectFieldError(call(put(FOODS + "/" + id), admin.access, missing), "revision");
        call(put(FOODS + "/" + UUID.randomUUID()), admin.access, unchanged).andExpect(status().isNotFound());
        assertThat(audit("FOOD", id)).containsExactly("CREATE:null", "UPDATE:kcalPerServing");
    }

    @Test
    void concurrentEditsWithSameRevisionSucceedOnce() throws Exception {
        Account admin = newAdmin();
        String id = JsonPath.read(body(call(post(FOODS), admin.access,
            food("Song song " + UUID.randomUUID().toString().substring(0, 6), "400", "20", "60", "8.9", true))), "$.data.id");
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<Integer>> results = List.of("1 bát", "1 đĩa").stream().map(label -> {
                Map<String, Object> body = food("Song song", "400", "20", "60", "8.9", true);
                body.put("sourceNote", label);
                body.put("revision", 1);
                Callable<Integer> c = () -> {
                    start.await();
                    return call(put(FOODS + "/" + id), admin.access, body).andReturn().getResponse().getStatus();
                };
                return pool.submit(c);
            }).toList();
            start.countDown();
            assertThat(List.of(results.get(0).get(), results.get(1).get())).containsExactlyInAnyOrder(200, 409);
        } finally {
            pool.shutdown();
        }
        assertThat(jdbc.queryForObject("select revision from foods where id = ?::uuid", Integer.class, id)).isEqualTo(2);
    }

    // AD04 — ẩn món đã có trong thực đơn: mất khỏi tìm kiếm, thực đơn cũ giữ đủ snapshot;
    // sửa số liệu không đổi snapshot (NUT-BR05); xóa mềm giữ nguyên snapshot.
    @Test
    void hiddenFoodKeepsMealSnapshots() throws Exception {
        Account admin = newAdmin();
        Account user = newUser();
        String name = "Cơm thử " + UUID.randomUUID().toString().substring(0, 6);
        String id = JsonPath.read(body(call(post(FOODS), admin.access, food(name, "400", "20", "60", "8.9", true))),
            "$.data.id");
        LocalDate today = LocalDate.now(ZONE);
        call(post("/api/v1/meal-plans/{date}/entries", today), user.access,
            Map.of("mealType", "LUNCH", "foodId", id, "servingMultiplier", 1.5))
            .andExpect(status().isCreated());

        Map<String, Object> edit = food(name, "500", "25", "75", "11.1", false);
        edit.put("revision", 1);
        call(put(FOODS + "/" + id), admin.access, edit).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.visibility").value("HIDDEN")).andExpect(jsonPath("$.data.revision").value(2));

        call(get("/api/v1/foods?q=" + name), user.access, null).andExpect(jsonPath("$.data.content.length()").value(0));
        call(get("/api/v1/foods/" + id), user.access, null).andExpect(status().isNotFound());
        call(get("/api/v1/meal-plans?date=" + today), user.access, null).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.meals[1].entries[0].foodName").value(name))
            .andExpect(jsonPath("$.data.meals[1].entries[0].nutrition.caloriesKcal").value(600.0));
        call(post("/api/v1/meal-plans/{date}/entries", today), user.access,
            Map.of("mealType", "DINNER", "foodId", id, "servingMultiplier", 1))
            .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
        // Admin vẫn thấy món ẩn.
        call(get(FOODS + "?visibility=HIDDEN&q=" + name), admin.access, null)
            .andExpect(jsonPath("$.data.content.length()").value(1));
        assertThat(audit("FOOD", id)).last().asString().startsWith("UPDATE:").contains("visibility", "kcalPerServing");

        // Chỉ bật lại → ACTIVATE.
        Map<String, Object> reactivate = food(name, "500", "25", "75", "11.1", true);
        reactivate.put("revision", 2);
        call(put(FOODS + "/" + id), admin.access, reactivate).andExpect(status().isOk());
        assertThat(audit("FOOD", id)).last().isEqualTo("ACTIVATE:visibility");

        // Xóa mềm: ẩn khỏi danh sách admin mặc định, vẫn đọc được theo id/includeDeleted, thực đơn cũ còn nguyên.
        call(delete(FOODS + "/" + id), admin.access, null).andExpect(status().isNoContent());
        call(get(FOODS + "?q=" + name), admin.access, null).andExpect(jsonPath("$.data.content.length()").value(0));
        call(get(FOODS + "?includeDeleted=true&q=" + name), admin.access, null)
            .andExpect(jsonPath("$.data.content.length()").value(1))
            .andExpect(jsonPath("$.data.content[0].deleted").value(true))
            .andExpect(jsonPath("$.data.content[0].visibility").value("HIDDEN"));
        call(get(FOODS + "/" + id), admin.access, null).andExpect(jsonPath("$.data.deleted").value(true));
        call(get("/api/v1/foods/" + id), user.access, null).andExpect(status().isNotFound());
        call(get("/api/v1/meal-plans?date=" + today), user.access, null)
            .andExpect(jsonPath("$.data.meals[1].entries[0].foodName").value(name));
        call(put(FOODS + "/" + id), admin.access, reactivate).andExpect(status().isNotFound());
        assertThat(audit("FOOD", id)).last().isEqualTo("DEACTIVATE:deleted");
    }

    // AD05 — xóa mềm bài đã có trong giáo án/lịch: lịch cũ vẫn hiển thị, bài không thêm mới được, public 404.
    @Test
    void exerciseYoutubeLinkIsValidatedPublishedAndRemovable() throws Exception {
        Account admin = newAdmin();
        var input = new java.util.HashMap<>(exercise("Video " + UUID.randomUUID(), true));
        for (String invalid : List.of("https://youtube.com.example.com/watch?v=abcdefghijk",
                "https://youtu.be/short", "https://www.youtube.com/watch?v=abcdefghijk&v=12345678901")) {
            input.put("youtubeUrl", invalid);
            expectFieldError(call(post(EXERCISES), admin.access, input), "youtubeUrl");
        }
        input.put("youtubeUrl", "https://youtu.be/abc_DEF-123?si=share");
        String normalized = "https://www.youtube.com/watch?v=abc_DEF-123";
        String created = body(call(post(EXERCISES), admin.access, input)
            .andExpect(status().isCreated()).andExpect(jsonPath("$.data.youtubeUrl").value(normalized)));
        String id = JsonPath.read(created, "$.data.id");
        call(get("/api/v1/exercises/" + id), newUser().access, null)
            .andExpect(jsonPath("$.data.youtubeUrl").value(normalized));
        input.put("revision", JsonPath.<Integer>read(created, "$.data.revision"));
        input.remove("youtubeUrl");
        call(put(EXERCISES + "/" + id), admin.access, input)
            .andExpect(jsonPath("$.data.youtubeUrl").value(normalized));
        input.put("youtubeUrl", "");
        call(put(EXERCISES + "/" + id), admin.access, input)
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.youtubeUrl").doesNotExist());
    }

    @Test
    void softDeletedExerciseKeepsWorkoutPrograms() throws Exception {
        Account admin = newAdmin();
        Account user = newUser();
        String name = "Bài thử " + UUID.randomUUID().toString().substring(0, 6);
        String created = body(call(post(EXERCISES), admin.access, exercise(name, true))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.code").value(org.hamcrest.Matchers.startsWith("admin-")))
            .andExpect(jsonPath("$.data.visibility").value("PUBLIC"))
            .andExpect(jsonPath("$.data.muscleGroups[0].code").value("CHEST"))
            .andExpect(jsonPath("$.data.muscleGroups[0].role").value("PRIMARY"))
            .andExpect(jsonPath("$.data.equipment[0].code").value("BODYWEIGHT"))
            .andExpect(jsonPath("$.data.instructionSteps.length()").value(2)));
        String id = JsonPath.read(created, "$.data.id");
        // Cột enum cũ suy từ quan hệ.
        assertThat(jdbc.queryForObject("select muscle_group || ':' || equipment || ':' || is_active from exercises "
            + "where id = ?::uuid", String.class, id)).isEqualTo("CHEST:NONE:true");
        call(get("/api/v1/exercises?q=" + name), user.access, null).andExpect(jsonPath("$.data.content.length()").value(1));
        call(get("/api/v1/exercises/" + id), user.access, null).andExpect(status().isOk());

        String program = body(call(post("/api/v1/workout-programs"), user.access, Map.of("name", "Thử", "days",
            List.of(Map.of("name", "A", "exercises", List.of(
                Map.of("exerciseId", PUSH_UP, "targetSets", 3, "targetReps", 10, "restSeconds", 60),
                Map.of("exerciseId", id, "targetSets", 3, "targetReps", 10, "restSeconds", 60))))))
            .andExpect(status().isCreated()));
        String dayId = JsonPath.read(program, "$.data.days[0].id");
        String schedule = JsonPath.read(body(call(post("/api/v1/workout-schedules"), user.access,
            Map.of("workoutDayId", dayId, "scheduledDate", LocalDate.now(ZONE).plusDays(1).toString()))
            .andExpect(status().isCreated())), "$.data.id");

        call(delete(EXERCISES + "/" + id), admin.access, null).andExpect(status().isNoContent());
        // Gọi lại là no-op.
        call(delete(EXERCISES + "/" + id), admin.access, null).andExpect(status().isNoContent());

        call(get("/api/v1/exercises?q=" + name), user.access, null).andExpect(jsonPath("$.data.content.length()").value(0));
        call(get("/api/v1/exercises/" + id), user.access, null).andExpect(status().isNotFound());
        call(get("/api/v1/workout-schedules/" + schedule), user.access, null).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.exercises[1].exerciseName").value(name))
            .andExpect(jsonPath("$.data.exercises[1].exerciseActive").value(false));
        call(get("/api/v1/workout-programs/" + JsonPath.read(program, "$.data.id")), user.access, null)
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.days[0].exercises.length()").value(2));
        call(post("/api/v1/workout-schedules"), user.access,
            Map.of("workoutDayId", dayId, "scheduledDate", LocalDate.now(ZONE).plusDays(2).toString()))
            .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("EXERCISE_INACTIVE"));
        // Admin: mặc định ẩn bài đã xóa; includeDeleted hiện lại; sửa bài đã xóa → 404.
        call(get(EXERCISES + "?q=" + name), admin.access, null).andExpect(jsonPath("$.data.content.length()").value(0));
        call(get(EXERCISES + "?q=" + name + "&includeDeleted=true"), admin.access, null)
            .andExpect(jsonPath("$.data.content.length()").value(1))
            .andExpect(jsonPath("$.data.content[0].deleted").value(true));
        Map<String, Object> edit = exercise(name, true);
        edit.put("revision", 1);
        call(put(EXERCISES + "/" + id), admin.access, edit).andExpect(status().isNotFound());
        assertThat(audit("EXERCISE", id)).containsExactly("CREATE:null", "DEACTIVATE:deleted");
    }

    // Nháp HIDDEN không cần nhóm cơ/dụng cụ; xuất bản thì phải đủ nội dung.
    @Test
    void draftThenPublishValidation() throws Exception {
        Account admin = newAdmin();
        Account user = newUser();
        String name = "Nháp " + UUID.randomUUID().toString().substring(0, 6);
        Map<String, Object> draft = new HashMap<>();
        draft.put("name", name);
        draft.put("difficulty", "BEGINNER");
        draft.put("visibility", "HIDDEN");
        String id = JsonPath.read(body(call(post(EXERCISES), admin.access, draft).andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.visibility").value("HIDDEN"))
            .andExpect(jsonPath("$.data.muscleGroups.length()").value(0))
            .andExpect(jsonPath("$.data.slug").value(org.hamcrest.Matchers.startsWith("nhap-")))), "$.data.id");
        call(get("/api/v1/exercises?q=" + name), user.access, null).andExpect(jsonPath("$.data.content.length()").value(0));

        // Xuất bản thiếu mọi thứ → lỗi theo từng trường.
        Map<String, Object> publish = new HashMap<>(draft);
        publish.put("visibility", "PUBLIC");
        publish.put("revision", 1);
        String errors = body(call(put(EXERCISES + "/" + id), admin.access, publish).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR")));
        assertThat(JsonPath.<List<String>>read(errors, "$.errors[*].field"))
            .contains("description", "instructionSteps", "muscleGroups", "equipment");
        // Có nhóm cơ nhưng chỉ SECONDARY → vẫn thiếu PRIMARY.
        Map<String, Object> secondaryOnly = new HashMap<>(publish);
        secondaryOnly.putAll(Map.of("description", "Mô tả", "instructionSteps", List.of("Bước 1"),
            "muscleGroups", List.of(Map.of("muscleGroupId", muscleId("CHEST"), "role", "SECONDARY")),
            "equipment", List.of(Map.of("equipmentId", equipmentId("BODYWEIGHT"), "required", true))));
        String secondaryErrors = body(call(put(EXERCISES + "/" + id), admin.access, secondaryOnly)
            .andExpect(status().isBadRequest()));
        assertThat(JsonPath.<List<String>>read(secondaryErrors, "$.errors[*].field")).containsExactly("muscleGroups");
        // Nhóm cơ không tồn tại.
        Map<String, Object> unknownMuscle = new HashMap<>(secondaryOnly);
        unknownMuscle.put("muscleGroups", List.of(Map.of("muscleGroupId", UUID.randomUUID(), "role", "PRIMARY")));
        expectFieldError(call(put(EXERCISES + "/" + id), admin.access, unknownMuscle), "muscleGroups");
        // Mẫu vận động ngoài whitelist.
        Map<String, Object> badPattern = new HashMap<>(draft);
        badPattern.put("name", name + " b");
        badPattern.put("movementPattern", "FLY");
        expectFieldError(call(post(EXERCISES), admin.access, badPattern), "movementPattern");

        // Đủ nội dung → xuất bản được; user thấy.
        Map<String, Object> ok = new HashMap<>(secondaryOnly);
        ok.put("muscleGroups", List.of(Map.of("muscleGroupId", muscleId("CHEST"), "role", "PRIMARY"),
            Map.of("muscleGroupId", muscleId("TRICEPS"), "role", "SECONDARY")));
        ok.put("movementPattern", "HORIZONTAL_PUSH");
        ok.put("nameVi", "Bài nháp");
        call(put(EXERCISES + "/" + id), admin.access, ok).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.visibility").value("PUBLIC"))
            .andExpect(jsonPath("$.data.revision").value(2))
            .andExpect(jsonPath("$.data.muscleGroups.length()").value(2))
            .andExpect(jsonPath("$.data.muscleGroups[0].role").value("PRIMARY"));
        call(get("/api/v1/exercises?q=" + name), user.access, null).andExpect(jsonPath("$.data.content.length()").value(1));
        call(get("/api/v1/exercises?q=bai nhap"), user.access, null)
            .andExpect(jsonPath("$.data.content.length()").value(1));
        assertThat(jdbc.queryForObject("select muscle_group || ':' || equipment from exercises where id = ?::uuid",
            String.class, id)).isEqualTo("CHEST:NONE");

        // Đổi nhóm cơ chính + dụng cụ: quan hệ được thay, cột cũ theo kịp, audit ghi tên trường.
        Map<String, Object> swap = new HashMap<>(ok);
        swap.put("revision", 2);
        swap.put("muscleGroups", List.of(Map.of("muscleGroupId", muscleId("QUADRICEPS"), "role", "PRIMARY")));
        swap.put("equipment", List.of(Map.of("equipmentId", equipmentId("BARBELL"), "required", true),
            Map.of("equipmentId", equipmentId("BENCH"), "required", false)));
        call(put(EXERCISES + "/" + id), admin.access, swap).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.muscleGroups.length()").value(1))
            .andExpect(jsonPath("$.data.equipment.length()").value(2));
        assertThat(jdbc.queryForObject("select muscle_group || ':' || equipment from exercises where id = ?::uuid",
            String.class, id)).isEqualTo("LEGS:BARBELL");
        assertThat(audit("EXERCISE", id)).last().isEqualTo("UPDATE:muscleGroups,equipment");

        // Danh sách admin: lọc theo nhóm cơ/dụng cụ/độ khó/hiển thị, trả nhóm cơ chính.
        call(get(EXERCISES + "?q=" + name + "&muscleGroupId=" + muscleId("QUADRICEPS") + "&equipmentId="
            + equipmentId("BENCH") + "&visibility=PUBLIC&difficulty=BEGINNER"), admin.access, null)
            .andExpect(jsonPath("$.data.content.length()").value(1))
            .andExpect(jsonPath("$.data.content[0].primaryMuscleGroups[0].code").value("QUADRICEPS"))
            .andExpect(jsonPath("$.data.content[0].nameVi").value("Bài nháp"));
        call(get(EXERCISES + "?q=" + name + "&muscleGroupId=" + muscleId("CHEST")), admin.access, null)
            .andExpect(jsonPath("$.data.content.length()").value(0));
        call(get(EXERCISES + "?q=" + name + "&visibility=HIDDEN"), admin.access, null)
            .andExpect(jsonPath("$.data.content.length()").value(0));
        call(get(EXERCISES + "?visibility=XYZ"), admin.access, null).andExpect(status().isBadRequest());
        call(get(EXERCISES + "?difficulty=KHONG_CO"), admin.access, null).andExpect(status().isBadRequest());
    }

    @Test
    void exerciseSlugAndNameMustBeUnique() throws Exception {
        Account admin = newAdmin();
        String name = "Trùng " + UUID.randomUUID().toString().substring(0, 6);
        Map<String, Object> first = exercise(name, true);
        String slug = "slug-" + UUID.randomUUID().toString().substring(0, 8);
        first.put("slug", slug);
        call(post(EXERCISES), admin.access, first).andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.slug").value(slug));

        Map<String, Object> sameSlug = exercise("Khác " + UUID.randomUUID(), true);
        sameSlug.put("slug", slug);
        call(post(EXERCISES), admin.access, sameSlug).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("EXERCISE_SLUG_TAKEN"))
            .andExpect(jsonPath("$.errors[?(@.field=='slug')]").exists());
        call(post(EXERCISES), admin.access, exercise(name.toUpperCase(), true)).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("EXERCISE_NAME_TAKEN"))
            .andExpect(jsonPath("$.errors[?(@.field=='name')]").exists());
        Map<String, Object> bad = exercise("Slug xấu " + UUID.randomUUID(), true);
        bad.put("slug", "Slug Xấu");
        expectFieldError(call(post(EXERCISES), admin.access, bad), "slug");
        Map<String, Object> noName = exercise("x", true);
        noName.put("name", "");
        expectFieldError(call(post(EXERCISES), admin.access, noName), "name");
        Map<String, Object> noVisibility = exercise("Thiếu hiển thị " + UUID.randomUUID(), true);
        noVisibility.remove("visibility");
        expectFieldError(call(post(EXERCISES), admin.access, noVisibility), "visibility");
        call(get(EXERCISES + "/" + UUID.randomUUID()), admin.access, null).andExpect(status().isNotFound());
    }

    // AD06–AD07 — khóa A đang đăng nhập: request kế tiếp thất bại, refresh/login bị chặn;
    // mở khóa: đăng nhập mới được, phiên cũ vẫn chết.
    @Test
    void lockRevokesSessionsAndUnlockNeedsNewLogin() throws Exception {
        Account admin = newAdmin();
        Account a = newUser();
        call(get("/api/v1/users/me"), a.access, null).andExpect(status().isOk());

        expectFieldError(call(put(USERS + "/" + a.id + "/status"), admin.access, Map.of("status", "LOCKED")), "reason");
        call(put(USERS + "/" + a.id + "/status"), admin.access, Map.of("status", "LOCKED", "reason", "Spam"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("LOCKED"))
            .andExpect(jsonPath("$.data.passwordHash").doesNotExist());

        call(get("/api/v1/users/me"), a.access, null).andExpect(status().isUnauthorized());
        refresh(a.refresh).andExpect(status().isUnauthorized());
        login(a.email).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCOUNT_LOCKED"));
        assertThat(count("select count(*) from auth_sessions where user_id = ? and revoked_at is null", a.id)).isZero();

        // Khóa lại lần nữa: no-op, không thêm audit.
        call(put(USERS + "/" + a.id + "/status"), admin.access, Map.of("status", "LOCKED", "reason", "Lại"))
            .andExpect(status().isOk());
        call(put(USERS + "/" + a.id + "/status"), admin.access, Map.of("status", "ACTIVE"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("ACTIVE"));

        call(get("/api/v1/users/me"), a.access, null).andExpect(status().isUnauthorized());
        refresh(a.refresh).andExpect(status().isUnauthorized());
        String fresh = JsonPath.read(body(login(a.email).andExpect(status().isOk())), "$.data.accessToken");
        call(get("/api/v1/users/me"), fresh, null).andExpect(status().isOk());

        assertThat(jdbc.queryForList("""
            select action || ':' || coalesce(change_summary->>'reason', '-') || ':' || actor_id from audit_logs
            where target_type = 'USER' and target_id = ? order by created_at""", String.class, a.id))
            .containsExactly("LOCK:Spam:" + admin.id, "UNLOCK:-:" + admin.id);
    }

    /** PENDING → ACTIVE: không đổi được gì nên 422, không ghi audit UNLOCK. */
    @Test
    void activatingPendingAccountIsRejectedWithoutAudit() throws Exception {
        Account admin = newAdmin();
        String email = "p" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"%s\",\"displayName\":\"Chờ\"}".formatted(email, PASSWORD)))
            .andExpect(status().isCreated());
        UUID id = jdbc.queryForObject("select id from users where email = ?", UUID.class, email);

        call(put(USERS + "/" + id + "/status"), admin.access, Map.of("status", "ACTIVE"))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("ACCOUNT_NOT_LOCKED"));
        assertThat(jdbc.queryForObject("select status from users where id = ?", String.class, id)).isEqualTo("PENDING");
        assertThat(count("select count(*) from audit_logs where target_type = 'USER' and target_id = ?", id)).isZero();
    }

    // AD09 — admin không tự khóa, không khóa admin khác; không có API đọc dữ liệu sức khỏe của user khác.
    @Test
    void adminCannotLockSelfOrOtherAdmins() throws Exception {
        Account admin = newAdmin();
        Account other = newAdmin();
        call(put(USERS + "/" + admin.id + "/status"), admin.access, Map.of("status", "LOCKED", "reason", "x"))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("CANNOT_CHANGE_OWN_STATUS"));
        call(put(USERS + "/" + other.id + "/status"), admin.access, Map.of("status", "LOCKED", "reason", "x"))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("ADMIN_ACCOUNT_PROTECTED"));
        call(put(USERS + "/" + UUID.randomUUID() + "/status"), admin.access, Map.of("status", "LOCKED", "reason", "x"))
            .andExpect(status().isNotFound());
        call(get(USERS + "/" + other.id), admin.access, null).andExpect(status().isNotFound());
        call(get("/api/v1/admin/users/" + other.id + "/health-profile"), admin.access, null)
            .andExpect(status().isNotFound());
        assertThat(count("select count(*) from users where id = ? and status = 'ACTIVE'", other.id)).isEqualTo(1);
    }

    @Test
    void userListIsPagedSearchableAndHidesSecrets() throws Exception {
        Account admin = newAdmin();
        String tag = UUID.randomUUID().toString().substring(0, 8);
        for (int i = 0; i < 3; i++) {
            register("list" + i + tag + "@example.com", "Người " + tag);
        }
        String page0 = body(call(get(USERS + "?keyword=" + tag.toUpperCase() + "&size=2"), admin.access, null)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalElements").value(3))
            .andExpect(jsonPath("$.data.content.length()").value(2))
            .andExpect(jsonPath("$.data.hasNext").value(true))
            .andExpect(jsonPath("$.data.content[0].passwordHash").doesNotExist())
            .andExpect(jsonPath("$.data.content[0].role").value("USER")));
        String page1 = body(call(get(USERS + "?keyword=" + tag + "&size=2&page=1"), admin.access, null)
            .andExpect(jsonPath("$.data.content.length()").value(1)));
        List<String> ids = new java.util.ArrayList<>(JsonPath.<List<String>>read(page0, "$.data.content[*].id"));
        ids.addAll(JsonPath.read(page1, "$.data.content[*].id"));
        assertThat(ids).doesNotHaveDuplicates().hasSize(3);
        assertThat(body(call(get(USERS + "?keyword=" + tag), admin.access, null)))
            .doesNotContain("bcrypt").doesNotContain("password");

        call(get(USERS + "?keyword=" + tag + "&status=LOCKED"), admin.access, null)
            .andExpect(jsonPath("$.data.totalElements").value(0));
        call(get(USERS + "?size=101"), admin.access, null).andExpect(status().isBadRequest());
        call(get(USERS + "?status=XYZ"), admin.access, null).andExpect(status().isBadRequest());
        // % và _ là chữ thường, không phải wildcard.
        call(get(USERS + "?keyword=%25"), admin.access, null).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalElements").value(0));
    }

    // AD08 — ký tự HTML được lưu và trả nguyên văn (frontend hiển thị dạng chữ).
    @Test
    void htmlInNamesIsStoredAsText() throws Exception {
        Account admin = newAdmin();
        String name = "<img src=x onerror=alert(1)> " + UUID.randomUUID().toString().substring(0, 6);
        call(post(FOODS), admin.access, food(name, "400", "20", "60", "8.9", true)).andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.name").value(name));
    }

    // docs/31 §2: tạo admin từ biến môi trường; không nâng quyền email USER có sẵn; cấu hình sai thì bỏ qua.
    @Test
    void bootstrapCreatesAdminOnlyForNewEmail() throws Exception {
        String email = "boot" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        bootstrap(" " + email.toUpperCase() + " ", "Quantri2026");
        assertThat(jdbc.queryForObject("select role from users where email = ?", String.class, email)).isEqualTo("ADMIN");
        assertThat(count("select count(*) from users where email = ? and status = 'ACTIVE' "
            + "and email_verified_at is not null", email)).isEqualTo(1);
        call(get(FOODS), adminAccount(email).access, null).andExpect(status().isOk());
        // Chạy lại: không tạo thêm, không đổi mật khẩu (403 ADMIN_WEB_ONLY chỉ khi đúng mật khẩu).
        bootstrap(email, "Khac123456");
        assertThat(count("select count(*) from users where email = ?", email)).isEqualTo(1);
        login(email, "Quantri2026").andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("ADMIN_WEB_ONLY"));
        login(email, "Khac123456").andExpect(status().isUnauthorized());

        Account user = newUser();
        bootstrap(user.email, "Quantri2026");
        assertThat(jdbc.queryForObject("select role from users where email = ?", String.class, user.email))
            .isEqualTo("USER");

        String weak = "weak" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        bootstrap(weak, "ngan");
        assertThat(count("select count(*) from users where email = ?", weak)).isZero();
    }

    // ---------- Hỗ trợ ----------

    private record Account(String email, UUID id, String access, String refresh) {
    }

    private void bootstrap(String email, String password) {
        AdminBootstrap runner = new AdminBootstrap(userRepository, passwordEncoder, validator, clock, email,
            password, "Quản trị thử");
        tx.executeWithoutResult(s -> runner.run(null));
    }

    private Account newUser() throws Exception {
        String email = "a" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        register(email, "Test");
        return loginAccount(email);
    }

    private Account newAdmin() throws Exception {
        String email = "adm" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        TestAccounts.createAdmin(jdbc, email, PASSWORD, "Admin");
        return adminAccount(email);
    }

    /** Admin không đăng nhập qua /auth/login (403 ADMIN_WEB_ONLY): phiên ADMIN_WEB tạo trực tiếp. */
    private Account adminAccount(String email) {
        var session = TestAccounts.adminWebSession(sessionService, userRepository, email);
        return new Account(session.user().getEmail(), session.user().getId(), session.accessToken(),
            session.refreshToken());
    }

    private void register(String email, String fullName) throws Exception {
        TestAccounts.signUp(jdbc, email, PASSWORD, fullName);
    }

    private Account loginAccount(String email) throws Exception {
        String body = body(login(email).andExpect(status().isOk()));
        return new Account(email, UUID.fromString(JsonPath.read(body, "$.data.user.id")), JsonPath.read(body, "$.data.accessToken"),
            JsonPath.read(body, "$.data.refreshToken"));
    }

    private ResultActions login(String email) throws Exception {
        return login(email, PASSWORD);
    }

    private ResultActions login(String email, String password) throws Exception {
        return mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password)));
    }

    private ResultActions refresh(String refreshToken) throws Exception {
        return mvc.perform(post("/api/v1/auth/refresh").contentType(MediaType.APPLICATION_JSON)
            .content("{\"refreshToken\":\"%s\"}".formatted(refreshToken)));
    }

    private ResultActions call(MockHttpServletRequestBuilder request, String token, Object body) throws Exception {
        request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(body));
        }
        return mvc.perform(request);
    }

    private static String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString();
    }

    private static void expectFieldError(ResultActions result, String field) throws Exception {
        result.andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
            .andExpect(jsonPath("$.errors[?(@.field=='" + field + "')]").exists());
    }

    private int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    private List<String> audit(String type, String id) {
        return jdbc.queryForList("""
            select action || ':' || coalesce((select string_agg(f, ',' order by n)
                from jsonb_array_elements_text(change_summary->'changedFields') with ordinality t(f, n)), 'null')
            from audit_logs where target_type = ? and target_id = ?::uuid order by created_at""", String.class, type, id);
    }

    private static Map<String, Object> food(String name, String kcal, String protein, String carbs, String fat,
                                            boolean publicNow) {
        Map<String, Object> body = new HashMap<>();
        body.put("name", name);
        body.put("category", CATEGORY);
        body.put("servingAmount", 1);
        body.put("servingUnit", "phần");
        body.put("gramsPerServing", 420);
        body.put("caloriesPerServing", new java.math.BigDecimal(kcal));
        body.put("proteinGPerServing", new java.math.BigDecimal(protein));
        body.put("carbsGPerServing", new java.math.BigDecimal(carbs));
        body.put("fatGPerServing", new java.math.BigDecimal(fat));
        body.put("dataSource", "Tự đo tại bếp thử");
        body.put("sourceNote", "Giá trị trung bình");
        body.put("estimated", true);
        body.put("visibility", publicNow ? "PUBLIC" : "HIDDEN");
        return body;
    }

    private UUID muscleId(String code) {
        return jdbc.queryForObject("select id from muscle_groups where code = ?", UUID.class, code);
    }

    private UUID equipmentId(String code) {
        return jdbc.queryForObject("select id from equipment where code = ?", UUID.class, code);
    }

    /** Bài đủ nội dung xuất bản (ngực/tự trọng); publicNow=false → nháp HIDDEN. */
    private Map<String, Object> exercise(String name, boolean publicNow) {
        Map<String, Object> body = new HashMap<>();
        body.put("name", name);
        body.put("difficulty", "BEGINNER");
        body.put("description", "Mô tả bài tập");
        body.put("instructionSteps", List.of("Bước 1", "Bước 2"));
        body.put("commonMistakes", List.of("Lỗi 1"));
        body.put("safetyNotes", List.of("Khởi động kỹ"));
        body.put("visibility", publicNow ? "PUBLIC" : "HIDDEN");
        body.put("muscleGroups", List.of(Map.of("muscleGroupId", muscleId("CHEST"), "role", "PRIMARY")));
        body.put("equipment", List.of(Map.of("equipmentId", equipmentId("BODYWEIGHT"), "required", true)));
        return body;
    }
}
