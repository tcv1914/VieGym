package com.viegym.backend.catalog;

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
import com.viegym.backend.exercise.SearchText;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.hamcrest.Matchers;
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

/**
 * Contract catalog đợt 2 (docs/50 §4) trên PostgreSQL thật. Dữ liệu thử là các bài "zqx ..." gắn nhóm cơ
 * thử ZQX_TEST (không hiện ở /muscle-groups vì is_active = false) nên không lẫn với seed/dataset.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CatalogApiIntegrationTests {
    private static final String PASSWORD = "Matkhau123";
    private static final UUID MUSCLE = UUID.fromString("00000000-0000-0000-0000-0000000c0000");
    private static final UUID DB_BENCH = id(1);
    private static final UUID CABLE_FLY = id(2);
    private static final UUID PUSH_UP = id(3);
    private static final UUID HIDDEN = id(4);
    private static final UUID DELETED = id(5);
    private static final UUID PLANK = id(6);
    private static final UUID TEST_EQUIPMENT = UUID.fromString("00000000-0000-0000-0000-0000000e0001");

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    private String access;
    private UUID userId;

    private static UUID id(int n) {
        return UUID.fromString("00000000-0000-0000-0000-0000000c00" + String.format("%02x", n));
    }

    @BeforeEach
    void setUp() throws Exception {
        jdbc.update("""
            insert into muscle_groups (id, code, name, name_en, region, sort_order, is_active)
            values (?, 'ZQX_TEST', 'Nhóm thử', 'Test group', 'CHEST', 99, false)
            """, MUSCLE);
        jdbc.update("""
            insert into equipment (id, code, name, name_en, sort_order, is_active)
            values (?, 'ZQX_EQ', 'Dụng cụ thử', 'Test equipment', 99, false)
            """, TEST_EQUIPMENT);
        exercise(DB_BENCH, "Zqx Dumbbell Bench Press", "Zqx Đẩy ngực tạ đơn", "INTERMEDIATE", "HORIZONTAL_PUSH", "PUBLIC", false);
        exercise(CABLE_FLY, "Zqx Cable Fly", "Zqx Ép ngực cáp", "ADVANCED", "ISOLATION_UPPER", "PUBLIC", false);
        exercise(PUSH_UP, "Zqx Push-up", "Zqx Hít đất", "BEGINNER", "HORIZONTAL_PUSH", "PUBLIC", false);
        // HIDDEN: is_active vẫn true, chỉ visibility ẩn; DELETED: PUBLIC nhưng có deleted_at.
        exercise(HIDDEN, "Zqx Hidden Press", "Zqx Đẩy ẩn", "BEGINNER", "HORIZONTAL_PUSH", "HIDDEN", false);
        exercise(DELETED, "Zqx Deleted Press", "Zqx Đẩy đã xóa", "BEGINNER", "HORIZONTAL_PUSH", "PUBLIC", true);
        muscle(DB_BENCH, "CHEST", "SECONDARY");
        muscle(DB_BENCH, "TRICEPS", "SECONDARY");
        for (UUID ex : List.of(DB_BENCH, CABLE_FLY, PUSH_UP, HIDDEN, DELETED)) {
            muscle(ex, "ZQX_TEST", "PRIMARY");
        }
        link(DB_BENCH, "DUMBBELL", true);
        link(DB_BENCH, "BENCH", true);
        link(DB_BENCH, "ADJUSTABLE_BENCH", false);
        link(CABLE_FLY, "CABLE_MACHINE", true);
        link(PUSH_UP, "BODYWEIGHT", true);
        link(HIDDEN, "BODYWEIGHT", true);
        link(DELETED, "BODYWEIGHT", true);
        // Bài ở nhóm cơ khác: không được lọt vào bài thay thế / lọc nhóm cơ thử.
        exercise(PLANK, "Zqx Plank", "Zqx Plank", "BEGINNER", "CORE_FLEXION", "PUBLIC", false);
        muscle(PLANK, "ABS", "PRIMARY");
        link(PLANK, "BODYWEIGHT", true);

        String email = "c" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        access = newAccess(email);
        userId = jdbc.queryForObject("select id from users where email = ?", UUID.class, email);
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("delete from favorite_exercises where exercise_id in (select id from exercises where code like 'zqx-%')");
        jdbc.update("delete from exercises where code like 'zqx-%'");
        jdbc.update("delete from user_equipment_preferences where equipment_id = ?", TEST_EQUIPMENT);
        jdbc.update("delete from equipment where id = ?", TEST_EQUIPMENT);
        jdbc.update("delete from muscle_groups where id = ?", MUSCLE);
    }

    private void exercise(UUID id, String name, String nameVi, String difficulty, String pattern, String visibility,
                          boolean deleted) {
        String search = SearchText.normalize(name + " " + nameVi);
        jdbc.update("""
            insert into exercises (id, code, slug, name, name_vi, search_name, difficulty, description,
                                   instruction_steps, common_mistakes, safety_notes, movement_pattern, is_active,
                                   visibility, deleted_at)
            values (?, ?, ?, ?, ?, ?, ?, 'Mô tả', '["Bước 1","Bước 2"]'::jsonb, '["Lỗi 1"]'::jsonb,
                    '["Lưu ý 1"]'::jsonb, ?, true, ?, case when ? then now() end)
            """, id, "zqx-" + id, "zqx-" + id, name, nameVi, search, difficulty, pattern, visibility, deleted);
    }

    private void muscle(UUID exercise, String code, String role) {
        jdbc.update("insert into exercise_muscle_groups (exercise_id, muscle_group_id, role) "
            + "select ?, id, ? from muscle_groups where code = ?", exercise, role, code);
    }

    private void link(UUID exercise, String code, boolean required) {
        jdbc.update("insert into exercise_equipment (exercise_id, equipment_id, is_required) "
            + "select ?, id, ? from equipment where code = ?", exercise, required, code);
    }

    private UUID equipmentId(String code) {
        return jdbc.queryForObject("select id from equipment where code = ?", UUID.class, code);
    }

    // ---- catalog ----

    @Test
    void catalogListsArePublicAndOrdered() throws Exception {
        mvc.perform(get("/api/v1/muscle-groups")).andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.length()").value(20))
            .andExpect(jsonPath("$.data[0].code").value("CHEST"))
            .andExpect(jsonPath("$.data[0].name").value("Ngực"))
            .andExpect(jsonPath("$.data[0].nameEn").value("Chest"))
            .andExpect(jsonPath("$.data[0].region").value("CHEST"))
            .andExpect(jsonPath("$.data[19].code").value("CARDIO"))
            .andExpect(jsonPath("$.data[?(@.code=='ZQX_TEST')]").isEmpty());
        mvc.perform(get("/api/v1/equipment")).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(20))
            .andExpect(jsonPath("$.data[0].code").value("BODYWEIGHT"))
            .andExpect(jsonPath("$.data[0].name").value("Tự trọng lượng cơ thể"))
            .andExpect(jsonPath("$.data[0].nameEn").value("Bodyweight"))
            .andExpect(jsonPath("$.data[?(@.code=='ZQX_EQ')]").isEmpty());
    }

    // ---- exercise list ----

    @Test
    void publicImagesRankFirstBeforePaginationWithoutDuplicateExercises() throws Exception {
        try {
            jdbc.update("""
                insert into media_objects (owner_type, owner_id, media_type, role, sort_order,
                    original_file_name, mime_type, file_size_bytes, visibility, status, upload_expires_at, uploaded_by)
                values ('EXERCISE', ?, 'IMAGE', 'GALLERY', 1, 'a.jpg', 'image/jpeg', 100, 'PUBLIC', 'READY', now(), ?),
                       ('EXERCISE', ?, 'IMAGE', 'GALLERY', 2, 'b.jpg', 'image/jpeg', 100, 'PUBLIC', 'READY', now(), ?),
                       ('EXERCISE', ?, 'IMAGE', 'THUMBNAIL', 1, 'c.jpg', 'image/jpeg', 100, 'PRIVATE', 'READY', now(), ?),
                       ('EXERCISE', ?, 'IMAGE', 'THUMBNAIL', 1, 'd.jpg', 'image/jpeg', 100, 'PUBLIC', 'ORPHANED', now(), ?)
                """, DB_BENCH, userId, DB_BENCH, userId, PLANK, userId, CABLE_FLY, userId);
            String url = "/api/v1/exercises?q=zqx";
            assertThat(ids(authed(url + "&size=1"))).containsExactly(DB_BENCH.toString());
            assertThat(ids(anonymous(url))).containsExactly(DB_BENCH.toString(), CABLE_FLY.toString(),
                PLANK.toString(), PUSH_UP.toString());
            assertThat(ids(anonymous(url + "&sort=name,asc&size=1"))).containsExactly(CABLE_FLY.toString());
        } finally {
            jdbc.update("delete from media_objects where uploaded_by = ?", userId);
        }
    }

    @Test
    void listFiltersByTextMuscleEquipmentAndDifficulty() throws Exception {
        // Chỉ bài PUBLIC chưa xóa; bài HIDDEN (is_active vẫn true) và bài deleted_at không lộ.
        assertThat(names(anonymous("/api/v1/exercises?q=zqx&sort=name,asc")))
            .containsExactly("Zqx Cable Fly", "Zqx Dumbbell Bench Press", "Zqx Plank", "Zqx Push-up");
        assertThat(names(anonymous("/api/v1/exercises?q=zqx&sort=name,desc")))
            .containsExactly("Zqx Push-up", "Zqx Plank", "Zqx Dumbbell Bench Press", "Zqx Cable Fly");
        // Tiếng Việt không dấu; keyword là alias của q; q thắng keyword.
        assertThat(ids(anonymous("/api/v1/exercises?q=zqx day nguc"))).containsExactly(DB_BENCH.toString());
        assertThat(ids(anonymous("/api/v1/exercises?q=ZQX ĐẨY NGỰC"))).containsExactly(DB_BENCH.toString());
        assertThat(ids(anonymous("/api/v1/exercises?keyword=zqx ep nguc"))).containsExactly(CABLE_FLY.toString());
        assertThat(ids(anonymous("/api/v1/exercises?q=zqx ep nguc&keyword=hit dat"))).containsExactly(CABLE_FLY.toString());

        assertThat(ids(anonymous("/api/v1/exercises?q=zqx&muscleGroupId=" + MUSCLE)))
            .containsExactlyInAnyOrder(DB_BENCH.toString(), CABLE_FLY.toString(), PUSH_UP.toString());
        assertThat(ids(anonymous("/api/v1/exercises?q=zqx&equipmentId=" + equipmentId("CABLE_MACHINE"))))
            .containsExactly(CABLE_FLY.toString());
        assertThat(ids(anonymous("/api/v1/exercises?q=zqx&difficulty=BEGINNER")))
            .containsExactlyInAnyOrder(PUSH_UP.toString(), PLANK.toString());
        assertThat(ids(anonymous("/api/v1/exercises?q=zqx&difficulty=ADVANCED&equipmentId="
            + equipmentId("CABLE_MACHINE")))).containsExactly(CABLE_FLY.toString());
        // Tổ hợp hợp lệ nhưng không có bài: 200 rỗng.
        anonymous("/api/v1/exercises?q=zqx&difficulty=ADVANCED&equipmentId=" + equipmentId("DUMBBELL"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(0));
    }

    @Test
    void listItemShapeAndValidation() throws Exception {
        String body = anonymous("/api/v1/exercises?q=zqx dumbbell").andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content.length()").value(1))
            .andExpect(jsonPath("$.data.content[0].name").value("Zqx Dumbbell Bench Press"))
            .andExpect(jsonPath("$.data.content[0].nameVi").value("Zqx Đẩy ngực tạ đơn"))
            .andExpect(jsonPath("$.data.content[0].difficulty").value("INTERMEDIATE"))
            .andExpect(jsonPath("$.data.content[0].movementPattern").value("HORIZONTAL_PUSH"))
            .andExpect(jsonPath("$.data.content[0].primaryMuscleGroups[0].code").value("ZQX_TEST"))
            .andExpect(jsonPath("$.data.content[0].primaryMuscleGroups.length()").value(1))
            .andExpect(jsonPath("$.data.content[0].equipment.length()").value(3))
            .andExpect(jsonPath("$.data.content[0].equipment[0].code").value("DUMBBELL"))
            .andExpect(jsonPath("$.data.content[0].equipment[0].required").value(true))
            .andExpect(jsonPath("$.data.content[0].equipment[2].code").value("ADJUSTABLE_BENCH"))
            .andExpect(jsonPath("$.data.content[0].equipment[2].required").value(false))
            .andExpect(jsonPath("$.data.content[0].favorite").value(false))
            .andExpect(jsonPath("$.data.content[0].media").isEmpty())
            .andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<String>read(body, "$.data.content[0].slug")).startsWith("zqx-");

        for (String bad : List.of("sort=price,asc", "sort=name,up", "sort=name,asc,x", "size=0", "size=101", "page=-1",
            "muscleGroupId=abc", "equipmentId=abc", "compatibleWithMyEquipment=maybe", "q=" + "a".repeat(101))) {
            anonymous("/api/v1/exercises?" + bad).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
        // q chỉ có khoảng trắng = không lọc theo tên; vẫn đúng phân trang.
        anonymous("/api/v1/exercises?q=   &size=3").andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content.length()").value(3));
    }

    // ---- compatibility ----

    @Test
    void compatibleWithMyEquipmentFollowsRequiredEquipmentRule() throws Exception {
        putEquipment(List.of(equipmentId("DUMBBELL"), equipmentId("BENCH"))).andExpect(status().isOk());

        // Cần DUMBBELL + BENCH (ADJUSTABLE_BENCH chỉ tùy chọn) -> hợp; cáp thì không; bodyweight luôn hợp.
        assertThat(ids(authed("/api/v1/exercises?q=zqx&compatibleWithMyEquipment=true&sort=name,asc")))
            .containsExactly(DB_BENCH.toString(), PLANK.toString(), PUSH_UP.toString());
        // Không bật cờ: không lọc; JWT + không sort -> bài hợp trước rồi mới tới Cable Fly.
        assertThat(ids(authed("/api/v1/exercises?q=zqx")))
            .containsExactly(DB_BENCH.toString(), PLANK.toString(), PUSH_UP.toString(), CABLE_FLY.toString());
        // Ẩn danh: cùng truy vấn xếp thuần theo tên.
        assertThat(ids(anonymous("/api/v1/exercises?q=zqx")))
            .containsExactly(CABLE_FLY.toString(), DB_BENCH.toString(), PLANK.toString(), PUSH_UP.toString());
        // Sort tường minh tắt ưu tiên tương thích.
        assertThat(ids(authed("/api/v1/exercises?q=zqx&sort=name,asc")))
            .containsExactly(CABLE_FLY.toString(), DB_BENCH.toString(), PLANK.toString(), PUSH_UP.toString());

        // Ẩn danh + compatible=true -> chỉ bài chỉ cần BODYWEIGHT.
        assertThat(ids(anonymous("/api/v1/exercises?q=zqx&compatibleWithMyEquipment=true")))
            .containsExactly(PLANK.toString(), PUSH_UP.toString());
        // Thiếu BENCH thì bài tạ đơn không còn hợp.
        putEquipment(List.of(equipmentId("DUMBBELL"))).andExpect(status().isOk());
        assertThat(ids(authed("/api/v1/exercises?q=zqx&compatibleWithMyEquipment=true")))
            .containsExactly(PLANK.toString(), PUSH_UP.toString());
        // Chọn rỗng -> như ẩn danh.
        putEquipment(List.of()).andExpect(status().isOk());
        assertThat(ids(authed("/api/v1/exercises?q=zqx&compatibleWithMyEquipment=true")))
            .containsExactly(PLANK.toString(), PUSH_UP.toString());
        // Phân trang vẫn đúng với truy vấn có subquery.
        authed("/api/v1/exercises?q=zqx&compatibleWithMyEquipment=true&size=1").andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalElements").value(2)).andExpect(jsonPath("$.data.hasNext").value(true));
    }

    // ---- detail ----

    @Test
    void detailShapeAndHiddenIs404() throws Exception {
        anonymous("/api/v1/exercises/" + DB_BENCH).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.id").value(DB_BENCH.toString()))
            .andExpect(jsonPath("$.data.name").value("Zqx Dumbbell Bench Press"))
            .andExpect(jsonPath("$.data.nameVi").value("Zqx Đẩy ngực tạ đơn"))
            .andExpect(jsonPath("$.data.description").value("Mô tả"))
            .andExpect(jsonPath("$.data.instructionSteps[1]").value("Bước 2"))
            .andExpect(jsonPath("$.data.commonMistakes[0]").value("Lỗi 1"))
            .andExpect(jsonPath("$.data.safetyNotes[0]").value("Lưu ý 1"))
            .andExpect(jsonPath("$.data.muscleGroups.length()").value(3))
            .andExpect(jsonPath("$.data.muscleGroups[0].role").value("PRIMARY"))
            .andExpect(jsonPath("$.data.muscleGroups[0].code").value("ZQX_TEST"))
            .andExpect(jsonPath("$.data.muscleGroups[1].code").value("CHEST"))
            .andExpect(jsonPath("$.data.muscleGroups[1].role").value("SECONDARY"))
            .andExpect(jsonPath("$.data.equipment[0].code").value("DUMBBELL"))
            .andExpect(jsonPath("$.data.equipment[0].required").value(true))
            .andExpect(jsonPath("$.data.favorite").value(false))
            .andExpect(jsonPath("$.data.media").isEmpty())
            // Field cũ vẫn có cho client cũ.
            .andExpect(jsonPath("$.data.instructions").value("Bước 1\nBước 2"))
            .andExpect(jsonPath("$.data.commonMistakesText").value("Lỗi 1"));

        for (UUID gone : List.of(HIDDEN, DELETED, UUID.randomUUID())) {
            anonymous("/api/v1/exercises/" + gone).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("EXERCISE_NOT_FOUND"));
        }
        anonymous("/api/v1/exercises/abc").andExpect(status().isBadRequest());
    }

    // ---- alternatives ----

    @Test
    void alternativesShareAPrimaryMuscleAndRankByCompatibility() throws Exception {
        mvc.perform(get("/api/v1/exercises/" + DB_BENCH + "/alternatives")).andExpect(status().isUnauthorized());

        // Chưa chọn thiết bị: Push-up (bodyweight) trước Cable Fly (cần cáp); loại chính nó, ẩn, đã xóa, khác cơ.
        assertThat(ids(authed("/api/v1/exercises/" + DB_BENCH + "/alternatives")))
            .containsExactly(PUSH_UP.toString(), CABLE_FLY.toString());
        // Nguồn Push-up, user có cáp: Cable Fly hợp thiết bị trước; Dumbbell Bench (cùng pattern nhưng thiếu đồ) sau.
        putEquipment(List.of(equipmentId("CABLE_MACHINE"))).andExpect(status().isOk());
        assertThat(ids(authed("/api/v1/exercises/" + PUSH_UP + "/alternatives")))
            .containsExactly(CABLE_FLY.toString(), DB_BENCH.toString());
        authed("/api/v1/exercises/" + PUSH_UP + "/alternatives?limit=1").andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(1)).andExpect(jsonPath("$.data[0].favorite").value(false));
        authed("/api/v1/exercises/" + PUSH_UP + "/alternatives?limit=21").andExpect(status().isBadRequest());
        authed("/api/v1/exercises/" + PUSH_UP + "/alternatives?limit=0").andExpect(status().isBadRequest());
        // Bài nguồn bị ẩn vẫn được gợi ý thay (giáo án cũ còn giữ bài đó); id không tồn tại mới 404.
        authed("/api/v1/exercises/" + HIDDEN + "/alternatives").andExpect(status().isOk());
        authed("/api/v1/exercises/" + java.util.UUID.randomUUID() + "/alternatives").andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("EXERCISE_NOT_FOUND"));
    }

    // ---- favorites ----

    @Test
    void favoriteExercisesAreIdempotentIsolatedAndHideHiddenOnes() throws Exception {
        mvc.perform(get("/api/v1/favorite-exercises")).andExpect(status().isUnauthorized());
        mvc.perform(put("/api/v1/favorite-exercises/" + PUSH_UP)).andExpect(status().isUnauthorized());

        for (int i = 0; i < 2; i++) {
            mvc.perform(put("/api/v1/favorite-exercises/" + PUSH_UP).header(HttpHeaders.AUTHORIZATION, bearer(access)))
                .andExpect(status().isNoContent());
        }
        mvc.perform(put("/api/v1/favorite-exercises/" + CABLE_FLY).header(HttpHeaders.AUTHORIZATION, bearer(access)))
            .andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("select count(*) from favorite_exercises where user_id = ?", Integer.class,
            userId)).isEqualTo(2);

        // PUT bài ẩn / đã xóa / không có -> 404.
        for (UUID gone : List.of(HIDDEN, DELETED, UUID.randomUUID())) {
            mvc.perform(put("/api/v1/favorite-exercises/" + gone).header(HttpHeaders.AUTHORIZATION, bearer(access)))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("EXERCISE_NOT_FOUND"));
        }

        authed("/api/v1/favorite-exercises").andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalElements").value(2))
            .andExpect(jsonPath("$.data.content[*].favorite", Matchers.everyItem(Matchers.is(true))));
        assertThat(ids(authed("/api/v1/favorite-exercises?q=cable"))).containsExactly(CABLE_FLY.toString());
        authed("/api/v1/exercises/" + PUSH_UP).andExpect(jsonPath("$.data.favorite").value(true));
        // Danh sách chung đánh dấu favorite đúng bài.
        authed("/api/v1/exercises?q=zqx push").andExpect(jsonPath("$.data.content[0].favorite").value(true));
        authed("/api/v1/exercises?q=zqx plank").andExpect(jsonPath("$.data.content[0].favorite").value(false));

        // Người khác không thấy yêu thích của mình.
        String other = newAccess("o" + UUID.randomUUID().toString().substring(0, 8) + "@example.com");
        mvc.perform(get("/api/v1/favorite-exercises").header(HttpHeaders.AUTHORIZATION, bearer(other)))
            .andExpect(jsonPath("$.data.totalElements").value(0));
        mvc.perform(get("/api/v1/exercises/" + PUSH_UP).header(HttpHeaders.AUTHORIZATION, bearer(other)))
            .andExpect(jsonPath("$.data.favorite").value(false));

        // Ẩn bài đã thích (chỉ đổi visibility) -> biến khỏi danh sách yêu thích.
        jdbc.update("update exercises set visibility = 'HIDDEN' where id = ?", CABLE_FLY);
        authed("/api/v1/favorite-exercises").andExpect(jsonPath("$.data.totalElements").value(1))
            .andExpect(jsonPath("$.data.content[0].id").value(PUSH_UP.toString()));

        // DELETE idempotent, kể cả bài đã ẩn.
        for (int i = 0; i < 2; i++) {
            mvc.perform(delete("/api/v1/favorite-exercises/" + PUSH_UP).header(HttpHeaders.AUTHORIZATION, bearer(access)))
                .andExpect(status().isNoContent());
        }
        mvc.perform(delete("/api/v1/favorite-exercises/" + CABLE_FLY).header(HttpHeaders.AUTHORIZATION, bearer(access)))
            .andExpect(status().isNoContent());
        authed("/api/v1/favorite-exercises").andExpect(jsonPath("$.data.totalElements").value(0));
    }

    // ---- preferences ----

    @Test
    void preferencesDefaultReplaceAndValidation() throws Exception {
        mvc.perform(get("/api/v1/preferences")).andExpect(status().isUnauthorized());
        authed("/api/v1/preferences").andExpect(status().isOk())
            .andExpect(jsonPath("$.data.dislikedFoods").isEmpty())
            .andExpect(jsonPath("$.data.allergies").isEmpty())
            .andExpect(jsonPath("$.data.dietaryConstraints").isEmpty())
            .andExpect(jsonPath("$.data.mealPreferences").isEmpty())
            .andExpect(jsonPath("$.data.trainingPreferences").isEmpty())
            .andExpect(jsonPath("$.data.preferredTrainingTime").doesNotExist());

        putPreferences("""
            {"dislikedFoods":["mướp đắng"],"allergies":["PEANUT"],"dietaryConstraints":["NO_PORK"],
             "mealPreferences":{"preferredCuisine":["VIETNAMESE"]},
             "trainingPreferences":{"preferredProgramType":"FULL_BODY","daysPerWeek":3},
             "preferredTrainingTime":"18:30:00"}""").andExpect(status().isOk())
            .andExpect(jsonPath("$.data.dislikedFoods[0]").value("mướp đắng"))
            .andExpect(jsonPath("$.data.preferredTrainingTime").value("18:30:00"));
        authed("/api/v1/preferences")
            .andExpect(jsonPath("$.data.allergies[0]").value("PEANUT"))
            .andExpect(jsonPath("$.data.dietaryConstraints[0]").value("NO_PORK"))
            .andExpect(jsonPath("$.data.mealPreferences.preferredCuisine[0]").value("VIETNAMESE"))
            .andExpect(jsonPath("$.data.trainingPreferences.daysPerWeek").value(3))
            .andExpect(jsonPath("$.data.preferredTrainingTime").value("18:30:00"));

        // PUT thay toàn bộ: field vắng bị xóa.
        putPreferences("{\"allergies\":[\"SHRIMP\"]}").andExpect(status().isOk());
        authed("/api/v1/preferences")
            .andExpect(jsonPath("$.data.allergies[0]").value("SHRIMP"))
            .andExpect(jsonPath("$.data.dislikedFoods").isEmpty())
            .andExpect(jsonPath("$.data.trainingPreferences").isEmpty())
            .andExpect(jsonPath("$.data.preferredTrainingTime").doesNotExist());
        assertThat(jdbc.queryForObject("select count(*) from user_preferences where user_id = ?", Integer.class,
            userId)).isEqualTo(1);

        String fiftyOne = "[" + String.join(",", Collections.nCopies(51, "\"a\"")) + "]";
        Map<String, String> bad = new LinkedHashMap<>();
        bad.put("{\"dislikedFoods\":[\"" + "x".repeat(101) + "\"]}", "dislikedFoods[0]");
        bad.put("{\"allergies\":" + fiftyOne + "}", "allergies");
        bad.put("{\"dietaryConstraints\":[\"\"]}", "dietaryConstraints[0]");
        bad.put("{\"dietaryConstraints\":[null]}", "dietaryConstraints[0]");
        bad.put("{\"preferredTrainingTime\":\"18:30\"}", "preferredTrainingTime");
        bad.put("{\"preferredTrainingTime\":\"25:00:00\"}", "preferredTrainingTime");
        bad.put("{\"mealPreferences\":{\"k\":\"" + "y".repeat(4100) + "\"}}", "mealPreferences");
        for (var e : bad.entrySet()) {
            putPreferences(e.getKey()).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[?(@.field=='" + e.getValue() + "')]").isNotEmpty());
        }
        // Sai kiểu (chuỗi thay vì mảng/đối tượng) -> 400 chứ không phải 500.
        putPreferences("{\"allergies\":\"PEANUT\"}").andExpect(status().isBadRequest());
        putPreferences("{\"trainingPreferences\":[1]}").andExpect(status().isBadRequest());
        // Lần PUT lỗi không làm đổi dữ liệu.
        authed("/api/v1/preferences").andExpect(jsonPath("$.data.allergies[0]").value("SHRIMP"));
    }

    @Test
    void equipmentPreferencesGetPutAndOnboarding() throws Exception {
        authed("/api/v1/preferences/equipment").andExpect(status().isOk())
            .andExpect(jsonPath("$.data.selectedEquipmentIds").isEmpty())
            .andExpect(jsonPath("$.data.onboardingCompleted").value(false))
            .andExpect(jsonPath("$.data.equipment.length()").value(20))
            .andExpect(jsonPath("$.data.equipment[0].code").value("BODYWEIGHT"))
            .andExpect(jsonPath("$.data.equipment[0].selected").value(false));

        // Rỗng hợp lệ và vẫn đánh dấu đã chọn xong.
        putEquipment(List.of()).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.selectedEquipmentIds").isEmpty())
            .andExpect(jsonPath("$.data.onboardingCompleted").value(true));

        UUID dumbbell = equipmentId("DUMBBELL");
        UUID bench = equipmentId("BENCH");
        putEquipment(List.of(bench, dumbbell, dumbbell)).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.selectedEquipmentIds.length()").value(2))
            .andExpect(jsonPath("$.data.selectedEquipmentIds[0]").value(dumbbell.toString()))
            .andExpect(jsonPath("$.data.equipment[?(@.code=='BENCH')].selected").value(true))
            .andExpect(jsonPath("$.data.equipment[?(@.code=='CABLE_MACHINE')].selected").value(false));
        authed("/api/v1/preferences/equipment").andExpect(jsonPath("$.data.selectedEquipmentIds.length()").value(2))
            .andExpect(jsonPath("$.data.onboardingCompleted").value(true));
        // Thay toàn bộ, không cộng dồn.
        putEquipment(List.of(bench)).andExpect(jsonPath("$.data.selectedEquipmentIds.length()").value(1));
        // Lại rỗng: xóa hết nhưng vẫn đã hoàn tất.
        putEquipment(List.of()).andExpect(jsonPath("$.data.selectedEquipmentIds").isEmpty())
            .andExpect(jsonPath("$.data.onboardingCompleted").value(true));

        // id không tồn tại / inactive / thiếu -> 400, dữ liệu giữ nguyên.
        putEquipment(List.of(bench)).andExpect(status().isOk());
        putEquipment(List.of(UUID.randomUUID())).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors[?(@.field=='equipmentIds')]").isNotEmpty());
        putEquipment(List.of(TEST_EQUIPMENT)).andExpect(status().isBadRequest());
        mvc.perform(put("/api/v1/preferences/equipment").header(HttpHeaders.AUTHORIZATION, bearer(access))
            .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isBadRequest());
        authed("/api/v1/preferences/equipment").andExpect(jsonPath("$.data.selectedEquipmentIds.length()").value(1));
        mvc.perform(get("/api/v1/preferences/equipment")).andExpect(status().isUnauthorized());
    }

    // ---- foods ----

    @Test
    void foodListDetailCategoryAndFavorites() throws Exception {
        mvc.perform(get("/api/v1/foods")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/food-categories")).andExpect(status().isUnauthorized());

        Map<String, Object> row = jdbc.queryForMap("""
            select f.id::text as id, f.name, f.category, c.code as category_code, f.search_name
            from foods f join food_categories c on c.id = f.category_id
            where f.is_active and f.visibility = 'PUBLIC' and f.deleted_at is null order by f.search_name, f.id limit 1
            """);
        String foodId = (String) row.get("id");
        String category = (String) row.get("category");

        String body = authed("/api/v1/foods?size=5&sort=name,asc").andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content.length()").value(5))
            .andExpect(jsonPath("$.data.content[0].id").value(foodId))
            .andExpect(jsonPath("$.data.content[0].category").value(category))
            .andExpect(jsonPath("$.data.content[0].serving.amount").isNumber())
            .andExpect(jsonPath("$.data.content[0].serving.unit").isString())
            .andExpect(jsonPath("$.data.content[0].nutritionPerServing.caloriesKcal").isNumber())
            .andExpect(jsonPath("$.data.content[0].nutritionPerServing.proteinG").isNumber())
            .andExpect(jsonPath("$.data.content[0].nutritionPerServing.carbsG").isNumber())
            .andExpect(jsonPath("$.data.content[0].nutritionPerServing.fatG").isNumber())
            .andExpect(jsonPath("$.data.content[0].estimated").isBoolean())
            .andExpect(jsonPath("$.data.content[0].favorite").value(false))
            .andExpect(jsonPath("$.data.content[0].media").isEmpty())
            // Field cũ vẫn còn: kcalPerServing; category cũ chuyển sang legacyCategory.
            .andExpect(jsonPath("$.data.content[0].kcalPerServing").isNumber())
            .andExpect(jsonPath("$.data.content[0].legacyCategory.code").value(row.get("category_code")))
            .andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(body, "$.data.content[*].name")).isNotEmpty();

        // Lọc theo tên nhóm và theo mã cũ cho cùng kết quả; nhóm lạ -> 400.
        int byName = JsonPath.read(authed("/api/v1/foods?size=1&category=" + category).andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString(), "$.data.totalElements");
        int byCode = JsonPath.read(authed("/api/v1/foods?size=1&category=" + row.get("category_code"))
            .andReturn().getResponse().getContentAsString(), "$.data.totalElements");
        assertThat(byName).isPositive().isEqualTo(byCode);
        authed("/api/v1/foods?category=KHONG_CO").andExpect(status().isBadRequest());
        authed("/api/v1/foods?sort=calories,asc").andExpect(status().isBadRequest());
        authed("/api/v1/food-categories").andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].code").isString()).andExpect(jsonPath("$.data[0].name").isString());

        // q chuẩn hóa không dấu.
        authed("/api/v1/foods?q=" + row.get("search_name") + "&size=100").andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content[?(@.id=='" + foodId + "')]").isNotEmpty());

        authed("/api/v1/foods/" + foodId).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.id").value(foodId))
            .andExpect(jsonPath("$.data.category").value(category))
            .andExpect(jsonPath("$.data.serving.amount").isNumber())
            .andExpect(jsonPath("$.data.nutritionPerServing.fatG").isNumber())
            .andExpect(jsonPath("$.data.estimated").isBoolean())
            .andExpect(jsonPath("$.data.favorite").value(false))
            .andExpect(jsonPath("$.data.media").isEmpty());

        // Yêu thích: idempotent, hiện ở list/detail, cô lập theo user.
        for (int i = 0; i < 2; i++) {
            mvc.perform(put("/api/v1/favorite-foods/" + foodId).header(HttpHeaders.AUTHORIZATION, bearer(access)))
                .andExpect(status().isNoContent());
        }
        authed("/api/v1/foods/" + foodId).andExpect(jsonPath("$.data.favorite").value(true));
        authed("/api/v1/foods?size=5&sort=name,asc").andExpect(jsonPath("$.data.content[0].favorite").value(true))
            .andExpect(jsonPath("$.data.content[1].favorite").value(false));
        authed("/api/v1/favorite-foods").andExpect(jsonPath("$.data.totalElements").value(1))
            .andExpect(jsonPath("$.data.content[0].id").value(foodId))
            .andExpect(jsonPath("$.data.content[0].favorite").value(true));
        String other = newAccess("f" + UUID.randomUUID().toString().substring(0, 8) + "@example.com");
        mvc.perform(get("/api/v1/favorite-foods").header(HttpHeaders.AUTHORIZATION, bearer(other)))
            .andExpect(jsonPath("$.data.totalElements").value(0));

        // Món ẩn (chỉ đổi visibility): 404 FOOD_NOT_FOUND, khỏi list và favorite, không PUT được.
        jdbc.update("update foods set visibility = 'HIDDEN' where id = ?::uuid", foodId);
        try {
            authed("/api/v1/foods/" + foodId).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("FOOD_NOT_FOUND"));
            authed("/api/v1/favorite-foods").andExpect(jsonPath("$.data.totalElements").value(0));
            authed("/api/v1/foods?size=1&sort=name,asc")
                .andExpect(jsonPath("$.data.content[0].id", Matchers.not(foodId)));
            mvc.perform(put("/api/v1/favorite-foods/" + foodId).header(HttpHeaders.AUTHORIZATION, bearer(other)))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("FOOD_NOT_FOUND"));
        } finally {
            jdbc.update("update foods set visibility = 'PUBLIC' where id = ?::uuid", foodId);
        }
        for (int i = 0; i < 2; i++) {
            mvc.perform(delete("/api/v1/favorite-foods/" + foodId).header(HttpHeaders.AUTHORIZATION, bearer(access)))
                .andExpect(status().isNoContent());
        }
        authed("/api/v1/favorite-foods").andExpect(jsonPath("$.data.totalElements").value(0));
    }

    // ---- helpers ----

    private static String enc(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    private ResultActions anonymous(String url) throws Exception {
        return mvc.perform(get(URI.create(encodeUrl(url))));
    }

    private ResultActions authed(String url) throws Exception {
        return mvc.perform(get(URI.create(encodeUrl(url))).header(HttpHeaders.AUTHORIZATION, bearer(access)));
    }

    /** Mã hóa phần query (giữ nguyên dấu = và &) để chuỗi có dấu/khoảng trắng thành URI hợp lệ. */
    private static String encodeUrl(String url) {
        int q = url.indexOf('?');
        if (q < 0) {
            return url;
        }
        StringBuilder out = new StringBuilder(url.substring(0, q + 1));
        for (String pair : url.substring(q + 1).split("&")) {
            int eq = pair.indexOf('=');
            if (out.charAt(out.length() - 1) != '?') {
                out.append('&');
            }
            out.append((eq < 0 ? enc(pair) : enc(pair.substring(0, eq)) + "=" + enc(pair.substring(eq + 1)))
                .replace("+", "%20"));
        }
        return out.toString();
    }

    /** Id của danh sách phân trang ({@code data.content}) hoặc mảng thuần ({@code data}). */
    private List<String> ids(ResultActions result) throws Exception {
        String body = result.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        Object data = JsonPath.read(body, "$.data");
        return data instanceof List<?> ? JsonPath.read(body, "$.data[*].id") : JsonPath.read(body, "$.data.content[*].id");
    }

    private List<String> names(ResultActions result) throws Exception {
        String body = result.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.content[*].name");
    }

    private ResultActions putEquipment(List<UUID> equipmentIds) throws Exception {
        String json = "{\"equipmentIds\":[" + String.join(",", equipmentIds.stream().map(u -> "\"" + u + "\"").toList()) + "]}";
        return mvc.perform(put("/api/v1/preferences/equipment").header(HttpHeaders.AUTHORIZATION, bearer(access))
            .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions putPreferences(String json) throws Exception {
        return mvc.perform(put("/api/v1/preferences").header(HttpHeaders.AUTHORIZATION, bearer(access))
            .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private String newAccess(String email) throws Exception {
        TestAccounts.signUp(jdbc, email, PASSWORD, "Test");
        String body = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD)))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.accessToken");
    }
}
