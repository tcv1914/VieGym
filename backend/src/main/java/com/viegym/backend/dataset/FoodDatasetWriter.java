package com.viegym.backend.dataset;

import com.viegym.backend.exercise.SearchText;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/**
 * Nhập món ăn từ viegym_foods_v*.json, insert-only theo (source, source_external_id) qua food_import_registry
 * (docs/49 §11 D9). Lần nhập thành công đầu tiên: món seed V10 có code = sourceExternalId được nhận lại
 * (giữ UUID, meal_entries vẫn trỏ đúng, snapshot không đổi); món seed không được nhận → HIDDEN. Không xóa.
 */
final class FoodDatasetWriter {
    private static final List<String> VISIBILITIES = List.of("PUBLIC", "HIDDEN");
    private static final Set<String> REGIONS = Set.of("VPF", "HAN", "HAP", "SFF");

    /** Cột importer ghi; thứ tự khớp {@link #parse}. */
    private static final List<String> CONTENT = List.of("name", "name_en", "search_name", "category_id", "category",
        "region", "serving_amount", "serving_unit", "serving_description", "calories_per_serving",
        "protein_g_per_serving", "carbs_g_per_serving", "fat_g_per_serving", "data_quality", "is_estimated",
        "grams_per_serving", "data_source", "source_note", "slug", "visibility", "is_active", "image_url");

    private final JdbcTemplate jdbc;
    private final UUID batchId;
    private final boolean firstImport;

    FoodDatasetWriter(JdbcTemplate jdbc, UUID batchId, boolean firstImport) {
        this.jdbc = jdbc;
        this.batchId = batchId;
        this.firstImport = firstImport;
    }

    private record Category(UUID id, String name) {
    }

    void write(List<JsonNode> items, ImportReport report) {
        Map<String, Category> categories = new HashMap<>();
        jdbc.query("select id, code, name from food_categories", rs -> {
            categories.put(rs.getString("code"), new Category(rs.getObject("id", UUID.class), rs.getString("name")));
        });
        Integer maxSort = jdbc.queryForObject("select coalesce(max(sort_order), 0) from food_categories", Integer.class);
        int nextSort = maxSort == null ? 1 : maxSort + 1;
        int categoriesInserted = 0;
        int categoriesRenamed = 0;

        Map<String, String> registry = new HashMap<>();
        Set<UUID> registered = new HashSet<>();
        jdbc.query("select source, source_external_id, food_id, record_checksum from food_import_registry", rs -> {
            registry.put(key(rs.getString(1), rs.getString(2)), rs.getString(4));
            registered.add(rs.getObject(3, UUID.class));
        });
        Map<String, UUID> byCode = new HashMap<>();
        Map<String, UUID> bySlug = new HashMap<>();
        jdbc.query("select id, code, slug from foods", rs -> {
            byCode.put(rs.getString("code"), rs.getObject("id", UUID.class));
            bySlug.put(rs.getString("slug"), rs.getObject("id", UUID.class));
        });

        Set<String> importKeys = new HashSet<>();
        Set<String> fileSlugs = new HashSet<>();
        List<String> changedSinceImport = new ArrayList<>();
        for (JsonNode item : items) {
            String importKey = item.hasNonNull("importKey") ? item.get("importKey").asString() : null;
            try {
                importKey = Fields.reqStr(item, "importKey", 200);
                String source = Fields.reqStr(item, "source", 40);
                String externalId = Fields.reqStr(item, "sourceExternalId", 30);
                String sourceVersion = Fields.reqStr(item, "sourceVersion", 100);
                String dataSource = Fields.reqStr(item, "dataSource", 255);
                String categoryCode = Fields.reqStr(item, "category", 80);
                String categoryName = Fields.reqStr(item, "categoryName", 100);
                List<Object> values = parse(item, dataSource, categoryName);
                String slug = (String) values.get(CONTENT.indexOf("slug"));
                if (!importKeys.add(importKey)) {
                    throw new Fields.Rejected("importKey trùng trong file");
                }
                if (!fileSlugs.add(slug)) {
                    throw new Fields.Rejected("slug trùng trong file: " + slug);
                }
                String checksum = DatasetImportService.sha256(item.toString());
                String registryKey = key(source, externalId);
                if (registry.containsKey(registryKey)) {
                    if (!checksum.equals(registry.get(registryKey))) {
                        changedSinceImport.add(importKey);
                    }
                    report.skipped++;
                    continue;
                }
                UUID existing = byCode.get(externalId);
                UUID legacyId = null;
                if (existing != null) {
                    if (!firstImport || registered.contains(existing)) {
                        throw new Fields.Rejected("code " + externalId + " đã tồn tại và không nhận lại được");
                    }
                    legacyId = existing;
                }
                UUID slugOwner = bySlug.get(slug);
                if (slugOwner != null && !slugOwner.equals(legacyId)) {
                    throw new Fields.Rejected("slug " + slug + " đã thuộc món khác trong DB");
                }

                Category category = categories.get(categoryCode);
                if (category == null) {
                    UUID categoryId = UUID.randomUUID();
                    jdbc.update("insert into food_categories (id, code, name, sort_order) values (?, ?, ?, ?)",
                        categoryId, categoryCode, categoryName, nextSort++);
                    category = new Category(categoryId, categoryName);
                    categories.put(categoryCode, category);
                    categoriesInserted++;
                } else if (!category.name().equals(categoryName)) {
                    jdbc.update("update food_categories set name = ? where id = ?", categoryName, category.id());
                    category = new Category(category.id(), categoryName);
                    categories.put(categoryCode, category);
                    categoriesRenamed++;
                }
                values.set(CONTENT.indexOf("category_id"), category.id());

                UUID id;
                if (legacyId != null) {
                    id = legacyId;
                    adopt(id, values);
                    bySlug.values().remove(id);
                    report.adopted++;
                } else {
                    id = UUID.randomUUID();
                    insert(id, externalId, Fields.truncate(dataSource, 200), values);
                    byCode.put(externalId, id);
                    report.inserted++;
                }
                bySlug.put(slug, id);
                registered.add(id);
                registry.put(registryKey, checksum);
                jdbc.update("insert into food_import_registry (source, source_external_id, food_id, source_version, "
                    + "record_checksum, last_import_batch_id) values (?, ?, ?, ?, ?, ?)",
                    source, externalId, id, sourceVersion, checksum, batchId);
            } catch (Fields.Rejected ex) {
                report.reject(importKey, ex.getMessage());
            }
        }
        report.note("categoriesInserted", categoriesInserted);
        report.note("categoriesRenamed", categoriesRenamed);
        if (!changedSinceImport.isEmpty()) {
            report.noteList("changedSinceImport", changedSinceImport);
        }
        report.note("firstImport", firstImport);
        if (firstImport) {
            // Món seed V10 không có trong export: ẩn, snapshot thực đơn cũ không đổi. Món admin tạo (ADM-) giữ nguyên.
            report.hidden += jdbc.update("""
                update foods f set visibility = 'HIDDEN', is_active = false, revision = revision + 1, updated_at = now()
                where (f.is_active or f.visibility <> 'HIDDEN') and f.code not like 'ADM-%'
                  and not exists (select 1 from food_import_registry r where r.food_id = f.id)
                """);
        }
    }

    private List<Object> parse(JsonNode item, String dataSource, String categoryName) {
        String name = Fields.reqStr(item, "name", 180);
        String nameEn = Fields.optStr(item, "nameEn", 200);
        String searchName = Fields.reqStr(item, "searchName", 2000);
        String slug = Fields.reqStr(item, "slug", 200);
        String region = Fields.optStr(item, "region", 10);
        String servingDescription = Fields.reqStr(item, "servingDescription", 100);
        BigDecimal servingAmount = Fields.optDecimal(item, "servingAmount");
        if (servingAmount == null) {
            servingAmount = BigDecimal.ONE;
        }
        servingAmount = servingAmount.setScale(2, RoundingMode.HALF_UP);
        Fields.checkAmount("servingAmount", servingAmount, 8);
        if (servingAmount.signum() == 0) {
            throw new Fields.Rejected("servingAmount phải > 0");
        }
        String servingUnit = Fields.optStr(item, "servingUnit", 30);
        BigDecimal kcal = Fields.reqAmount(item, "caloriesPerServing", 8);
        BigDecimal protein = Fields.reqAmount(item, "proteinGPerServing", 7);
        BigDecimal carbs = Fields.reqAmount(item, "carbsGPerServing", 7);
        BigDecimal fat = Fields.reqAmount(item, "fatGPerServing", 7);
        BigDecimal grams = Fields.optDecimal(item, "gramsPerServing");
        if (grams != null) {
            grams = grams.setScale(2, RoundingMode.HALF_UP);
            Fields.checkAmount("gramsPerServing", grams, 8);
            if (grams.signum() == 0) {
                throw new Fields.Rejected("gramsPerServing phải > 0");
            }
        }
        boolean estimated = Fields.optBool(item, "estimated", true);
        String sourceNote = Fields.optStr(item, "sourceNote", 5000);
        String visibility = Fields.reqEnum(item, "visibility", VISIBILITIES);

        List<Object> values = new ArrayList<>(CONTENT.size());
        values.add(name);
        values.add(nameEn);
        values.add(SearchText.fit(SearchText.normalize(searchName), SearchText.MAX_LENGTH));
        values.add(null); // category_id, điền sau khi upsert danh mục
        values.add(categoryName);
        values.add(region != null && REGIONS.contains(region) ? region : null);
        values.add(servingAmount);
        values.add(servingUnit == null ? "phần" : servingUnit);
        values.add(servingDescription);
        values.add(kcal);
        values.add(protein);
        values.add(carbs);
        values.add(fat);
        values.add(estimated ? "ESTIMATED" : "SOURCED");
        values.add(estimated);
        values.add(grams);
        values.add(dataSource);
        values.add(sourceNote);
        values.add(slug);
        values.add(visibility);
        values.add(visibility.equals("PUBLIC"));
        // Ảnh của nguồn không dùng (docs/49 D5).
        values.add(null);
        return values;
    }

    private void insert(UUID id, String code, String source, List<Object> values) {
        String placeholders = String.join(", ", java.util.Collections.nCopies(CONTENT.size(), "?"));
        Object[] args = new Object[values.size() + 3];
        args[0] = id;
        args[1] = code;
        args[2] = source;
        for (int i = 0; i < values.size(); i++) {
            args[i + 3] = values.get(i);
        }
        jdbc.update("insert into foods (id, code, source, revision, " + String.join(", ", CONTENT)
            + ") values (?, ?, ?, 1, " + placeholders + ")", args);
    }

    /** Nhận lại món seed cũ: ghi nội dung từ export đúng một lần, giữ id, code và chú thích nguồn. */
    private void adopt(UUID id, List<Object> values) {
        String assignments = String.join(", ", CONTENT.stream().map(c -> c + " = ?").toList());
        Object[] args = new Object[values.size() + 1];
        for (int i = 0; i < values.size(); i++) {
            args[i] = values.get(i);
        }
        args[values.size()] = id;
        jdbc.update("update foods set " + assignments + ", revision = revision + 1, updated_at = now() where id = ?",
            args);
    }

    private static String key(String source, String externalId) {
        return source + '\u0000' + externalId;
    }
}
