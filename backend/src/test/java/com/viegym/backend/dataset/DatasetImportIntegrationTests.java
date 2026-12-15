package com.viegym.backend.dataset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.viegym.backend.TestcontainersConfiguration;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Importer dataset v2 (docs/49 §7, VieGym_Dataset.md §15.3). Import ẩn hàng loạt bài/món seed nên chạy trên
 * context (và container PostgreSQL) riêng — property {@code viegym.test.isolated} chỉ để Spring không dùng
 * chung context với test khác; đóng context sau class. Các bước nối tiếp nhau theo @Order.
 */
@SpringBootTest(properties = "viegym.test.isolated=dataset-import")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class DatasetImportIntegrationTests {
    // Seed V5, được giáo án mẫu V7 tham chiếu.
    private static final UUID PUSH_UP = UUID.fromString("485e3b1c-daf3-5a2c-9b07-7093d2b0987d");
    // Seed V10.
    private static final UUID HERRING = UUID.fromString("c6b2d831-7bed-5576-9ad6-6d4aa7a73ab0");
    private static final List<Dataset> ALL = List.of(Dataset.values());
    // searchName dài của "Glute Bridge FX" trong fixture v1 (> 180 ký tự, phải cắt ở ranh giới từ).
    private static final String LONG_SEARCH = "glute bridge cau mong "
        + String.join(" ", java.util.Collections.nCopies(4, "nang hong tren san de siet co mong va dui sau"));

    @Autowired
    DatasetImportService service;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MockMvc mvc;

    // Mã lạ → cả lô FAILED, bản ghi hợp lệ đứng trước cũng bị rollback.
    @Test
    @Order(1)
    void unknownEquipmentCodeFailsWholeBatch() throws Exception {
        int before = count("select count(*) from exercises");
        var result = service.importFile(Dataset.EXERCISE, fixture("bad").resolve("viegym_exercises_v1.json"));

        assertThat(result.status()).isEqualTo("FAILED");
        assertThat(result.error()).contains("HOVERBOARD");
        assertThat(count("select count(*) from exercises")).isEqualTo(before);
        assertThat(count("select count(*) from exercises where slug = 'bad-batch-valid-fx'")).isZero();
        assertThat(count("select count(*) from exercise_import_registry")).isZero();
        assertThat(count("select count(*) from exercises where visibility = 'HIDDEN' and code like 'ds-%'")).isZero();
        Map<String, Object> batch = jdbc.queryForMap("select status, completed_at, inserted_records, error_summary "
            + "from dataset_import_batches where id = ?", result.batchId());
        assertThat(batch.get("status")).isEqualTo("FAILED");
        assertThat(batch.get("completed_at")).isNotNull();
        assertThat(batch.get("inserted_records")).isEqualTo(0);
        assertThat((String) batch.get("error_summary")).contains("HOVERBOARD");
    }

    @Test
    @Order(2)
    void firstImportAdoptsLegacyRowsInsertsNewAndHidesTheRest() throws Exception {
        int legacyVisible = count("select count(*) from exercises where is_active and code not like 'admin-%'");
        int foodsVisible = count("select count(*) from foods where is_active and code not like 'ADM-%'");
        int templateRefs = count("select count(*) from workout_exercises where exercise_id = '" + PUSH_UP + "'");
        assertThat(templateRefs).isPositive();
        String chestLink = "select ctid::text from exercise_muscle_groups where exercise_id = ? and role = 'PRIMARY' "
            + "and muscle_group_id = (select id from muscle_groups where code = 'CHEST')";
        String chestCtid = jdbc.queryForObject(chestLink, String.class, PUSH_UP);

        var results = service.importDirectory(fixture("v1"), ALL);

        assertThat(results).extracting(DatasetImportService.Result::status).containsOnly("SUCCEEDED");
        assertThat(results.get(0).report().updated()).isEqualTo(1);
        assertThat(jdbc.queryForObject("select name from equipment where code = 'BODYWEIGHT'", String.class))
            .isEqualTo("Trọng lượng cơ thể");

        var exercises = results.get(2).report();
        assertThat(exercises.total()).isEqualTo(6);
        assertThat(exercises.inserted()).isEqualTo(4);
        assertThat(exercises.adopted()).isEqualTo(1);
        assertThat(exercises.rejectedCount()).isEqualTo(1);
        // Mọi bài seed cũ còn hiển thị, trừ push-up được nhận lại.
        assertThat(exercises.hidden()).isEqualTo(legacyVisible - 1);

        // Nhận lại push-up: giữ UUID và code, giáo án mẫu vẫn trỏ tới, media bị bỏ, link đúng sẵn giữ nguyên dòng.
        Map<String, Object> pushUp = jdbc.queryForMap("select *, instruction_steps::text as steps from exercises "
            + "where id = ?", PUSH_UP);
        assertThat(pushUp.get("code")).isEqualTo("push-up");
        assertThat(pushUp.get("name")).isEqualTo("Push-up");
        assertThat(pushUp.get("name_vi")).isEqualTo("Hít đất");
        assertThat(pushUp.get("search_name")).isEqualTo("push-up hit dat");
        assertThat(pushUp.get("slug")).isEqualTo("push-up");
        assertThat(pushUp.get("steps")).isEqualTo("[\"Bước một.\", \"Bước hai.\"]");
        assertThat(pushUp.get("is_active")).isEqualTo(true);
        assertThat(pushUp.get("revision")).isEqualTo(2);
        for (String column : List.of("thumbnail_url", "media_url", "media_type", "media_license")) {
            assertThat(pushUp.get(column)).as(column).isNull();
        }
        assertThat(count("select count(*) from workout_exercises where exercise_id = '" + PUSH_UP + "'"))
            .isEqualTo(templateRefs);
        assertThat(links(PUSH_UP)).containsExactlyInAnyOrder("E:BODYWEIGHT:true", "M:CHEST:PRIMARY",
            "M:TRICEPS:SECONDARY");
        assertThat(jdbc.queryForObject(chestLink, String.class, PUSH_UP)).isEqualTo(chestCtid);
        Map<String, Object> registry = jdbc.queryForMap("select * from exercise_import_registry "
            + "where source = 'HASANEYLDRM' and source_external_id = '0662'");
        assertThat(registry.get("exercise_id")).isEqualTo(PUSH_UP);
        assertThat(registry.get("last_import_batch_id")).isEqualTo(results.get(2).batchId());
        assertThat((String) registry.get("record_checksum")).hasSize(64);

        Map<String, Object> bench = bySlug("barbell-bench-press-fx");
        assertThat(bench.get("code")).isEqualTo("barbell-bench-press-fx");
        assertThat(bench.get("equipment")).isEqualTo("BARBELL");
        assertThat(bench.get("muscle_group")).isEqualTo("CHEST");
        assertThat(links((UUID) bench.get("id"))).containsExactlyInAnyOrder("E:BARBELL:true", "E:BENCH:true",
            "M:CHEST:PRIMARY", "M:TRICEPS:SECONDARY", "M:FRONT_DELTS:SECONDARY");
        assertThat(bySlug("incline-dumbbell-press-fx").get("equipment")).isEqualTo("DUMBBELL");
        Map<String, Object> glute = bySlug("glute-bridge-fx");
        assertThat(glute.get("muscle_group")).isEqualTo("GLUTES");
        assertThat(glute.get("instruction_steps").toString()).isEqualTo("[]");
        String search = (String) glute.get("search_name");
        assertThat(search.length()).isBetween(151, 180);
        assertThat(LONG_SEARCH).startsWith(search);
        assertThat(LONG_SEARCH.charAt(search.length())).isEqualTo(' ');
        Map<String, Object> hidden = bySlug("zqx-hidden-stretch");
        assertThat(hidden.get("visibility")).isEqualTo("HIDDEN");
        assertThat(hidden.get("is_active")).isEqualTo(false);
        assertThat(count("select count(*) from exercises where slug = 'missing-name-fx'")).isZero();
        // Bài seed cũ không được nhận: ẩn, không xóa.
        assertThat(count("select count(*) from exercises where code = 'barbell-bench-press' and not is_active "
            + "and visibility = 'HIDDEN'")).isEqualTo(1);

        var foods = results.get(3).report();
        assertThat(foods.inserted()).isEqualTo(2);
        assertThat(foods.adopted()).isEqualTo(1);
        assertThat(foods.rejectedCount()).isEqualTo(1);
        assertThat(foods.hidden()).isEqualTo(foodsVisible - 1);
        Map<String, Object> herring = jdbc.queryForMap("select * from foods where id = ?", HERRING);
        assertThat(herring.get("code")).isEqualTo("VPF-000432");
        assertThat(herring.get("slug")).isEqualTo("ca-trich-hop-sot-ca-chua");
        assertThat(herring.get("category")).isEqualTo("Các món chế biến sẵn");
        assertThat(herring.get("is_active")).isEqualTo(true);
        assertThat(herring.get("image_url")).isNull();
        Map<String, Object> noodle = jdbc.queryForMap("select f.*, c.code as category_code from foods f "
            + "join food_categories c on c.id = f.category_id where f.code = 'HAN-999001'");
        assertThat(noodle.get("category_code")).isEqualTo("TEST_IMPORT_CAT");
        assertThat(noodle.get("category")).isEqualTo("Danh mục thử nhập");
        assertThat((java.math.BigDecimal) noodle.get("grams_per_serving")).isEqualByComparingTo("350");
        assertThat(noodle.get("serving_unit")).isEqualTo("phần");
        assertThat(noodle.get("data_quality")).isEqualTo("ESTIMATED");
        assertThat(noodle.get("is_estimated")).isEqualTo(true);
        Map<String, Object> hiddenFood = jdbc.queryForMap("select * from foods where code = 'VPF-999002'");
        assertThat(hiddenFood.get("region")).isNull();
        assertThat(hiddenFood.get("is_active")).isEqualTo(false);

        Map<String, Object> batch = jdbc.queryForMap("select *, report::text as report_text "
            + "from dataset_import_batches where id = ?", results.get(2).batchId());
        assertThat(batch.get("status")).isEqualTo("SUCCEEDED");
        assertThat(batch.get("dataset_type")).isEqualTo("EXERCISE");
        assertThat(batch.get("dataset_version")).isEqualTo("v1");
        assertThat((String) batch.get("source_checksum")).hasSize(64);
        assertThat(batch.get("total_records")).isEqualTo(6);
        assertThat(batch.get("inserted_records")).isEqualTo(4);
        assertThat(batch.get("adopted_records")).isEqualTo(1);
        assertThat(batch.get("rejected_records")).isEqualTo(1);
        assertThat((String) batch.get("report_text")).contains("HASANEYLDRM:0901", "thiếu nameEn");
    }

    // Chạy lại cùng file: mọi key đã có trong registry → skipped; 0 thêm, 0 sửa, không trùng, revision giữ nguyên.
    @Test
    @Order(3)
    void rerunOfSameFilesIsNoOp() throws Exception {
        int exercises = count("select count(*) from exercises");
        int foods = count("select count(*) from foods");
        int registry = count("select count(*) from exercise_import_registry")
            + count("select count(*) from food_import_registry");
        int revisions = count("select sum(revision) from exercises") + count("select sum(revision) from foods");

        var results = service.importDirectory(fixture("v1"), ALL);

        for (var result : results) {
            String name = result.dataset().name();
            assertThat(result.status()).as(name).isEqualTo("SUCCEEDED");
            assertThat(result.report().inserted()).as(name).isZero();
            assertThat(result.report().adopted()).as(name).isZero();
            assertThat(result.report().updated()).as(name).isZero();
            assertThat(result.report().hidden()).as(name).isZero();
        }
        assertThat(results.get(2).report().skipped()).isEqualTo(5);
        assertThat(results.get(3).report().skipped()).isEqualTo(3);
        assertThat(count("select count(*) from exercises")).isEqualTo(exercises);
        assertThat(count("select count(*) from foods")).isEqualTo(foods);
        assertThat(count("select count(*) from exercise_import_registry")
            + count("select count(*) from food_import_registry")).isEqualTo(registry);
        assertThat(count("select sum(revision) from exercises") + count("select sum(revision) from foods"))
            .isEqualTo(revisions);
    }

    // Insert-only: bản ghi nguồn đổi không ghi đè nội dung Admin đã sửa, chỉ báo cáo để review.
    @Test
    @Order(4)
    void changedSourceRecordsDoNotOverwriteAdminEdits() throws Exception {
        UUID bench = (UUID) bySlug("barbell-bench-press-fx").get("id");
        jdbc.update("update exercises set name = 'Admin đã sửa' where id = ?", bench);
        int revision = (Integer) bySlug("barbell-bench-press-fx").get("revision");

        var result = service.importFile(Dataset.EXERCISE, fixture("changed").resolve("viegym_exercises_v1.json"));

        assertThat(result.status()).isEqualTo("SUCCEEDED");
        assertThat(result.report().skipped()).isEqualTo(5);
        assertThat(result.report().inserted()).isZero();
        Map<String, Object> row = bySlug("barbell-bench-press-fx");
        assertThat(row.get("name")).isEqualTo("Admin đã sửa");
        assertThat(row.get("revision")).isEqualTo(revision);
        assertThat(links(bench)).contains("E:BENCH:true", "M:FRONT_DELTS:SECONDARY");
        assertThat(jdbc.queryForObject("select report::text from dataset_import_batches where id = ?", String.class,
            result.batchId())).contains("changedSinceImport", "FREE_EXERCISE_DB:Barbell_Bench_Press_FX",
            "HASANEYLDRM:0900");
    }

    // Bài HIDDEN không lộ ra trong API danh sách công khai; bài được nhận lại vẫn hiện.
    @Test
    @Order(5)
    void hiddenExerciseIsNotListedByPublicApi() throws Exception {
        String access = newAccess();
        mvc.perform(get("/api/v1/exercises").queryParam("keyword", "zqx hidden")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + access))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalElements").value(0));
        mvc.perform(get("/api/v1/exercises").queryParam("keyword", "hit dat")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + access))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content[*].id").value(org.hamcrest.Matchers.hasItem(PUSH_UP.toString())));
    }

    private Map<String, Object> bySlug(String slug) {
        return jdbc.queryForMap("select * from exercises where slug = ?", slug);
    }

    private List<String> links(UUID exerciseId) {
        List<String> out = new java.util.ArrayList<>(jdbc.queryForList("select 'E:' || q.code || ':' || l.is_required "
            + "from exercise_equipment l join equipment q on q.id = l.equipment_id where l.exercise_id = ?",
            String.class, exerciseId));
        out.addAll(jdbc.queryForList("select 'M:' || m.code || ':' || l.role from exercise_muscle_groups l "
            + "join muscle_groups m on m.id = l.muscle_group_id where l.exercise_id = ?", String.class, exerciseId));
        return out;
    }

    private int count(String sql) {
        Integer value = jdbc.queryForObject(sql, Integer.class);
        return value == null ? 0 : value;
    }

    private static Path fixture(String dir) throws IOException {
        return new ClassPathResource("dataset-fixtures/" + dir).getFile().toPath();
    }

    private String newAccess() throws Exception {
        String email = "d" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"Matkhau123\",\"fullName\":\"Test\"}".formatted(email)))
            .andExpect(status().isCreated());
        String body = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"Matkhau123\"}".formatted(email)))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.accessToken");
    }
}
