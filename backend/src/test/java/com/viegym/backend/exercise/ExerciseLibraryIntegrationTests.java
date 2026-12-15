package com.viegym.backend.exercise;

import com.viegym.backend.TestAccounts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.viegym.backend.TestcontainersConfiguration;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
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

/** Các tình huống EX01–EX11, EX16 trong plan/huong-dan-ngay-6.md §8, trên PostgreSQL thật. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ExerciseLibraryIntegrationTests {
    private static final String PASSWORD = "Matkhau123";
    // Test tìm/lọc chạy trên 32 bài V5; bài nạp từ dataset (V16, code 'ds-%') tạm ẩn trong mỗi test.
    private static final int SEEDED_ACTIVE = 32;
    private static final int DATASET_SEEDED = 1295;
    // Bài ẩn khớp mọi bộ lọc của bài "Đẩy ngực với tạ đơn": lộ ra ở đâu là test bắt được.
    private static final UUID INACTIVE_ID = UUID.fromString("00000000-0000-0000-0000-0000000e0699");
    private static final String PUSH_UP_ID = "485e3b1c-daf3-5a2c-9b07-7093d2b0987d";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    private String access;

    @BeforeEach
    void setUp() throws Exception {
        jdbc.update("""
            insert into exercises (id, code, slug, name, search_name, muscle_group, equipment, difficulty,
                                   description, instruction_steps, common_mistakes, is_active, visibility)
            values (?, 'test-inactive', 'test-inactive', 'Đẩy ngực ẩn (kiểm thử)', 'day nguc an (kiem thu)', 'CHEST',
                    'DUMBBELL', 'BEGINNER', '', '["Bước"]', '["Lỗi"]', false, 'HIDDEN')
            on conflict (code) do nothing
            """, INACTIVE_ID);
        jdbc.update("update exercises set is_active = false where code like 'ds-%'");
        access = newAccess();
    }

    @AfterEach
    void restoreDatasetExercises() {
        jdbc.update("update exercises set is_active = true where code like 'ds-%'");
    }

    // EX01, EX06 — đi hết các trang: đủ bài active, không trùng, không lẫn bài ẩn.
    @Test
    void pagesCoverAllActiveExercisesWithoutDuplicates() throws Exception {
        List<String> ids = new ArrayList<>();
        for (int page = 0; page < 4; page++) {
            String body = list(Map.of("page", page, "size", 10)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.page").value(page))
                .andExpect(jsonPath("$.data.size").value(10))
                .andExpect(jsonPath("$.data.totalElements").value(SEEDED_ACTIVE))
                .andExpect(jsonPath("$.data.totalPages").value(4))
                .andExpect(jsonPath("$.data.hasNext").value(page < 3))
                .andReturn().getResponse().getContentAsString();
            ids.addAll(JsonPath.read(body, "$.data.content[*].id"));
        }
        assertThat(ids).hasSize(SEEDED_ACTIVE).doesNotHaveDuplicates().doesNotContain(INACTIVE_ID.toString());

        list(Map.of("page", 4, "size", 10)).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content").isEmpty())
            .andExpect(jsonPath("$.data.hasNext").value(false));

        list(Map.of()).andExpect(jsonPath("$.data.size").value(20))
            .andExpect(jsonPath("$.data.content.length()").value(20))
            // Media Gym Visual đã bỏ (docs/49 D2).
            .andExpect(jsonPath("$.data.content[0].thumbnailUrl").doesNotExist())
            .andExpect(jsonPath("$.data.content[0].instructions").doesNotExist());
    }

    // EX02
    @Test
    void keywordIgnoresMarksCaseAndSpaces() throws Exception {
        Set<String> expected = Set.of("Đẩy ngực với tạ đòn (Barbell Bench Press)",
            "Đẩy ngực với tạ đơn (Dumbbell Bench Press)",
            "Đẩy ngực dốc lên với tạ đơn (Incline Dumbbell Press)");
        for (String keyword : List.of("Đẩy ngực", "day nguc", "  DAY   NGUC  ", "ĐẨY NGỰC")) {
            assertThat(names(Map.of("keyword", keyword))).as(keyword).isEqualTo(expected);
        }
        assertThat(names(Map.of("keyword", "bench press"))).hasSize(2);
        // Keyword chỉ có khoảng trắng = không tìm theo tên.
        list(Map.of("keyword", "   ")).andExpect(jsonPath("$.data.totalElements").value(SEEDED_ACTIVE));
    }

    // EX03, EX04, EX05
    @Test
    void filtersCombineWithAnd() throws Exception {
        list(Map.of("muscleGroup", "CHEST")).andExpect(jsonPath("$.data.totalElements").value(4))
            .andExpect(jsonPath("$.data.content[*].muscleGroup", everyItemIs("CHEST")));
        list(Map.of("equipment", "MACHINE")).andExpect(jsonPath("$.data.totalElements").value(2));
        list(Map.of("difficulty", "ADVANCED")).andExpect(jsonPath("$.data.totalElements").value(2));

        assertThat(names(Map.of("muscleGroup", "CHEST", "equipment", "DUMBBELL", "difficulty", "BEGINNER")))
            .containsExactly("Đẩy ngực với tạ đơn (Dumbbell Bench Press)");
        assertThat(names(Map.of("keyword", "tạ đơn", "muscleGroup", "SHOULDERS"))).hasSize(3);

        // Kết hợp hợp lệ nhưng không có bài: 200 rỗng, không phải lỗi.
        list(Map.of("muscleGroup", "CHEST", "equipment", "MACHINE")).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content").isEmpty())
            .andExpect(jsonPath("$.data.totalElements").value(0))
            .andExpect(jsonPath("$.data.totalPages").value(0));
        // Tham số rỗng coi như không lọc.
        list(Map.of("muscleGroup", "")).andExpect(jsonPath("$.data.totalElements").value(SEEDED_ACTIVE));
    }

    // EX07
    @Test
    void invalidQueryIsRejected() throws Exception {
        record Case(String param, Object value) {
        }
        List<Case> cases = List.of(new Case("page", -1), new Case("page", "abc"), new Case("size", 0),
            new Case("size", 101), new Case("muscleGroup", "FOO"), new Case("muscleGroup", "chest"),
            new Case("equipment", "BODYWEIGHT"), new Case("difficulty", "EASY"),
            new Case("keyword", "a".repeat(101)));
        for (Case c : cases) {
            list(Map.of(c.param, c.value)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[?(@.field=='" + c.param + "')]").exists());
        }
        list(Map.of("size", 100)).andExpect(status().isOk());
    }

    // EX08 — media Gym Visual đã bỏ (docs/49 D2): detail không còn trả media.
    @Test
    void detailHasInstructionsAndReachableMedia() throws Exception {
        String body = detail(PUSH_UP_ID).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.name").value("Hít đất (Push-up)"))
            .andExpect(jsonPath("$.data.muscleGroup").value("CHEST"))
            .andExpect(jsonPath("$.data.legacyEquipment").value("NONE"))
            .andExpect(jsonPath("$.data.mediaType").doesNotExist())
            .andExpect(jsonPath("$.data.mediaUrl").doesNotExist())
            .andExpect(jsonPath("$.data.thumbnailUrl").doesNotExist())
            .andReturn().getResponse().getContentAsString();
        String instructions = JsonPath.read(body, "$.data.instructions");
        assertThat(instructions.split("\n")).hasSize(4);
        assertThat(JsonPath.<String>read(body, "$.data.commonMistakesText").split("\n")).hasSize(3);

        mvc.perform(get("/media/exercises/0662-I4hDWkc.gif")).andExpect(status().isOk())
            .andExpect(content().contentType("image/gif"));
        mvc.perform(get("/media/exercises/khong-co.gif")).andExpect(status().isNotFound());

        String plankId = jdbc.queryForObject("select id::text from exercises where code = 'plank'", String.class);
        detail(plankId).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.mediaUrl").doesNotExist())
            .andExpect(jsonPath("$.data.mediaType").doesNotExist())
            .andExpect(jsonPath("$.data.thumbnailUrl").doesNotExist());
    }

    // EX09
    @Test
    void inactiveUnknownAndMalformedIds() throws Exception {
        detail(INACTIVE_ID.toString()).andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("EXERCISE_NOT_FOUND"));
        detail(UUID.randomUUID().toString()).andExpect(status().isNotFound());
        detail("abc").andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors[?(@.field=='id')]").exists());
    }

    // Giáo án giữ bài đã ẩn: vẫn xin được gợi ý thay, nhưng gợi ý chỉ gồm bài đang dùng được.
    @Test
    void alternativesWorkForHiddenSourceAndExcludeHiddenOnes() throws Exception {
        jdbc.update("""
            insert into exercise_muscle_groups (exercise_id, muscle_group_id, role)
            select ?, id, 'PRIMARY' from muscle_groups where code = 'CHEST' on conflict do nothing
            """, INACTIVE_ID);
        String body = mvc.perform(get("/api/v1/exercises/" + INACTIVE_ID + "/alternatives?limit=5")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + access))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<String> ids = JsonPath.read(body, "$.data[*].id");
        assertThat(ids).isNotEmpty().doesNotContain(INACTIVE_ID.toString());

        mvc.perform(get("/api/v1/exercises/" + UUID.randomUUID() + "/alternatives")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + access))
            .andExpect(status().isNotFound());
    }

    // EX10
    @Test
    void requiresActiveSession() throws Exception {
        // Catalog bài tập công khai từ đợt 2 (docs/50 §4); filters và favorite vẫn cần đăng nhập.
        mvc.perform(get("/api/v1/exercises")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/exercises/" + PUSH_UP_ID)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/favorite-exercises")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/exercise-filters")).andExpect(status().isUnauthorized());

        String email = "x" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        String token = newAccess(email);
        jdbc.update("update users set status = 'LOCKED' where email = ?", email);
        mvc.perform(get("/api/v1/exercises").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("ACCOUNT_LOCKED"));

        String login = login(newEmail()).andReturn().getResponse().getContentAsString();
        mvc.perform(post("/api/v1/auth/logout").contentType(MediaType.APPLICATION_JSON)
                .content("{\"refreshToken\":\"%s\"}".formatted(JsonPath.<String>read(login, "$.data.refreshToken"))))
            .andExpect(status().isOk());
        mvc.perform(get("/api/v1/exercises")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + JsonPath.read(login, "$.data.accessToken")))
            .andExpect(status().isUnauthorized());
    }

    // EX11 — ký tự đặc biệt được tìm như chữ thường, không thành wildcard hay lỗi SQL.
    @Test
    void specialCharactersAreLiteral() throws Exception {
        for (String keyword : List.of("%", "_", "\\", "'", "' or '1'='1", "%nguc")) {
            list(Map.of("keyword", keyword)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(0));
        }
        // "push-up" có dấu gạch: vẫn khớp đúng chữ.
        assertThat(names(Map.of("keyword", "push-up")))
            .containsExactlyInAnyOrder("Hít đất (Push-up)", "Hít đất tay hẹp (Close-grip Push-up)");
    }

    // EX16 — seed giữ ID/code ổn định, search_name khớp hàm chuẩn hóa của backend.
    @Test
    void seedIsConsistent() {
        List<Map<String, Object>> rows = jdbc.queryForList(
            "select code, name, search_name from exercises where code not like 'test-%'");
        assertThat(rows).hasSize(SEEDED_ACTIVE + DATASET_SEEDED);
        assertThat(rows).allSatisfy(row ->
            assertThat(row.get("search_name")).as((String) row.get("code"))
                .isEqualTo(SearchText.normalize((String) row.get("name"))));
        assertThat(jdbc.queryForObject("select id::text from exercises where code = 'push-up'", String.class))
            .isEqualTo(PUSH_UP_ID);
        assertThat(jdbc.queryForObject("select count(*) from exercises where media_url is not null or thumbnail_url is not null", Integer.class))
            .isZero();
    }

    // V16 — bài dataset: id = uuid5(NAMESPACE_URL, 'viegym:exercise:' + code), đủ nội dung, media có trong classpath.
    @Test
    void datasetSeedIsComplete() throws Exception {
        List<Map<String, Object>> rows = jdbc.queryForList("select id::text as id, code, instruction_steps::text as instructions, "
            + "jsonb_array_length(common_mistakes) as mistakes, thumbnail_url, media_url from exercises where code like 'ds-%'");
        assertThat(rows).hasSize(DATASET_SEEDED);
        for (Map<String, Object> row : rows) {
            String code = (String) row.get("code");
            assertThat(row.get("id")).as(code).isEqualTo(uuid5Url("viegym:exercise:" + code).toString());
            assertThat((String) row.get("instructions")).as(code).isNotEqualTo("[]");
            assertThat((Integer) row.get("mistakes")).as(code).isBetween(2, 3);
            // Media Gym Visual đã bỏ (docs/49 D2).
            assertThat(row.get("thumbnail_url")).as(code).isNull();
            assertThat(row.get("media_url")).as(code).isNull();
        }

        restoreDatasetExercises();
        assertThat(names(Map.of("keyword", "barbell seated calf raise"))).hasSize(2);
        list(Map.of()).andExpect(jsonPath("$.data.totalElements").value(SEEDED_ACTIVE + DATASET_SEEDED));
    }

    private static UUID uuid5Url(String name) throws Exception {
        MessageDigest sha1 = MessageDigest.getInstance("SHA-1");
        ByteBuffer ns = ByteBuffer.allocate(16);
        UUID url = UUID.fromString("6ba7b811-9dad-11d1-80b4-00c04fd430c8"); // NAMESPACE_URL
        ns.putLong(url.getMostSignificantBits()).putLong(url.getLeastSignificantBits());
        sha1.update(ns.array());
        byte[] h = sha1.digest(name.getBytes(StandardCharsets.UTF_8));
        h[6] = (byte) ((h[6] & 0x0f) | 0x50);
        h[8] = (byte) ((h[8] & 0x3f) | 0x80);
        ByteBuffer bb = ByteBuffer.wrap(h, 0, 16);
        return new UUID(bb.getLong(), bb.getLong());
    }

    @Test
    void filtersEndpointListsCodesAndLabels() throws Exception {
        mvc.perform(get("/api/v1/exercise-filters").header(HttpHeaders.AUTHORIZATION, "Bearer " + access))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.muscleGroups.length()").value(9))
            .andExpect(jsonPath("$.data.muscleGroups[0].code").value("CHEST"))
            .andExpect(jsonPath("$.data.muscleGroups[0].name").value("Ngực"))
            .andExpect(jsonPath("$.data.equipment.length()").value(7))
            .andExpect(jsonPath("$.data.difficulties[*].code").value(
                org.hamcrest.Matchers.contains("BEGINNER", "INTERMEDIATE", "ADVANCED")));
    }

    private static org.hamcrest.Matcher<Iterable<? extends String>> everyItemIs(String value) {
        return org.hamcrest.Matchers.everyItem(org.hamcrest.Matchers.is(value));
    }

    private Set<String> names(Map<String, Object> params) throws Exception {
        String body = list(params).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return new HashSet<>(JsonPath.<List<String>>read(body, "$.data.content[*].name"));
    }

    private ResultActions list(Map<String, ?> params) throws Exception {
        var request = get("/api/v1/exercises").header(HttpHeaders.AUTHORIZATION, "Bearer " + access);
        params.forEach((k, v) -> request.queryParam(k, String.valueOf(v)));
        return mvc.perform(request);
    }

    private ResultActions detail(String id) throws Exception {
        return mvc.perform(get("/api/v1/exercises/" + id).header(HttpHeaders.AUTHORIZATION, "Bearer " + access));
    }

    private static String newEmail() {
        return "e" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
    }

    private String newAccess() throws Exception {
        return newAccess(newEmail());
    }

    private String newAccess(String email) throws Exception {
        String body = login(email).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.accessToken");
    }

    /** Đăng ký rồi đăng nhập tài khoản mới. */
    private ResultActions login(String email) throws Exception {
        TestAccounts.signUp(jdbc, email, PASSWORD, "Test");
        return mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD)))
            .andExpect(status().isOk());
    }
}
