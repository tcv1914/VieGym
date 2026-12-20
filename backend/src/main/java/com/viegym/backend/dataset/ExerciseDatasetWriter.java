package com.viegym.backend.dataset;

import com.viegym.backend.exercise.SearchText;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/**
 * Nhập bài tập từ viegym_exercises_v*.json, insert-only theo (source, source_external_id)
 * (database.md §6.1, docs/49 §11 D9).
 * <ul>
 *   <li>Key đã có trong exercise_import_registry → skipped, không ghi đè (Admin có thể đã sửa).</li>
 *   <li>Lần nhập thành công đầu tiên: bản ghi có {@code legacyCode} = exercises.code của seed cũ → nhận lại
 *       (adopt) dòng đó, ghi nội dung từ export một lần, giữ UUID để giáo án/nhật ký không gãy; seed cũ không
 *       được nhận → HIDDEN. Không bao giờ xóa.</li>
 *   <li>Quan hệ dụng cụ/nhóm cơ khi adopt được cập nhật bằng diff (link đã đúng giữ nguyên dòng).</li>
 * </ul>
 */
public final class ExerciseDatasetWriter {
    private static final List<String> DIFFICULTIES = List.of("BEGINNER", "INTERMEDIATE", "ADVANCED");
    private static final List<String> VISIBILITIES = List.of("PUBLIC", "HIDDEN");
    private static final List<String> ROLES = List.of("PRIMARY", "SECONDARY");
    private static final Set<String> MOVEMENT_PATTERNS = Set.of("HORIZONTAL_PUSH", "VERTICAL_PUSH",
        "HORIZONTAL_PULL", "VERTICAL_PULL", "SQUAT", "HINGE", "LUNGE", "CARRY", "ROTATION", "ANTI_ROTATION",
        "ISOLATION_UPPER", "ISOLATION_LOWER", "CORE_FLEXION", "CARDIO", "MOBILITY");

    /** Cột enum cũ exercises.equipment (deprecated, API/mobile còn dùng đến đợt 2). */
    private static final Map<String, String> LEGACY_EQUIPMENT = Map.ofEntries(
        Map.entry("BODYWEIGHT", "NONE"), Map.entry("PULL_UP_BAR", "NONE"), Map.entry("DIP_STATION", "NONE"),
        Map.entry("DUMBBELL", "DUMBBELL"),
        Map.entry("BARBELL", "BARBELL"), Map.entry("EZ_BAR", "BARBELL"),
        Map.entry("CABLE_MACHINE", "CABLE"),
        Map.entry("RESISTANCE_BAND", "BAND"),
        Map.entry("MACHINE", "MACHINE"), Map.entry("SMITH_MACHINE", "MACHINE"), Map.entry("LEG_PRESS", "MACHINE"),
        Map.entry("TREADMILL", "MACHINE"), Map.entry("EXERCISE_BIKE", "MACHINE"),
        Map.entry("ROWING_MACHINE", "MACHINE"));
    /** Dụng cụ "chung" — khi bài có nhiều dụng cụ, cột cũ lấy dụng cụ đặc trưng hơn. */
    private static final Set<String> GENERIC_EQUIPMENT = Set.of("BENCH", "ADJUSTABLE_BENCH", "BODYWEIGHT");

    /** Cột nội dung importer ghi; thứ tự khớp {@link #parse}. JSONB truyền dạng chuỗi rồi ép kiểu. */
    private static final List<String> CONTENT = List.of("name", "name_vi", "search_name", "slug", "difficulty",
        "description", "instruction_steps", "common_mistakes", "safety_notes", "movement_pattern", "visibility",
        "is_active", "thumbnail_url", "media_url", "media_type", "media_license", "content_source",
        "muscle_group", "equipment");
    private static final Set<String> JSONB = Set.of("instruction_steps", "common_mistakes", "safety_notes");

    private final JdbcTemplate jdbc;
    private final UUID batchId;
    private final boolean firstImport;

    ExerciseDatasetWriter(JdbcTemplate jdbc, UUID batchId, boolean firstImport) {
        this.jdbc = jdbc;
        this.batchId = batchId;
        this.firstImport = firstImport;
    }

    /** Một link quan hệ: dụng cụ (value = is_required) hoặc nhóm cơ (value = role). */
    private record Link(UUID targetId, String value) {
    }

    private record Parsed(String importKey, String source, String externalId, String sourceVersion,
                          String legacyCode, String slug, Set<Link> equipment, Set<Link> muscles,
                          List<Object> values) {
    }

    void write(List<JsonNode> items, ImportReport report) {
        Map<String, UUID> equipmentIds = new HashMap<>();
        Map<String, UUID> muscleIds = new HashMap<>();
        Map<String, String> muscleRegions = new HashMap<>();
        jdbc.query("select id, code from equipment",
            rs -> { equipmentIds.put(rs.getString("code"), rs.getObject("id", UUID.class)); });
        jdbc.query("select id, code, region from muscle_groups", rs -> {
            muscleIds.put(rs.getString("code"), rs.getObject("id", UUID.class));
            muscleRegions.put(rs.getString("code"), rs.getString("region"));
        });
        Map<String, String> registry = new HashMap<>();
        Set<UUID> registered = new HashSet<>();
        jdbc.query("select source, source_external_id, exercise_id, record_checksum from exercise_import_registry",
            rs -> {
                registry.put(key(rs.getString(1), rs.getString(2)), rs.getString(4));
                registered.add(rs.getObject(3, UUID.class));
            });
        Map<String, UUID> byCode = new HashMap<>();
        Map<String, UUID> bySlug = new HashMap<>();
        jdbc.query("select id, code, slug from exercises", rs -> {
            byCode.put(rs.getString("code"), rs.getObject("id", UUID.class));
            bySlug.put(rs.getString("slug"), rs.getObject("id", UUID.class));
        });

        Set<String> importKeys = new HashSet<>();
        Set<String> fileSlugs = new HashSet<>();
        List<String> changedSinceImport = new ArrayList<>();
        List<String> legacyNotFound = new ArrayList<>();
        int mediaDropped = 0;
        for (JsonNode item : items) {
            String importKey = item.hasNonNull("importKey") ? item.get("importKey").asString() : null;
            try {
                Parsed p = parse(item, equipmentIds, muscleIds, muscleRegions);
                if (!importKeys.add(p.importKey)) {
                    throw new Fields.Rejected("importKey trùng trong file");
                }
                if (!fileSlugs.add(p.slug)) {
                    throw new Fields.Rejected("slug trùng trong file: " + p.slug);
                }
                String checksum = DatasetImportService.sha256(item.toString());
                String registryKey = key(p.source, p.externalId);
                if (registry.containsKey(registryKey)) {
                    if (!checksum.equals(registry.get(registryKey))) {
                        changedSinceImport.add(p.importKey);
                    }
                    report.skipped++;
                    continue;
                }
                JsonNode media = item.get("media");
                if (media != null && media.isArray() && !media.isEmpty()) {
                    mediaDropped++;
                }

                UUID legacyId = null;
                // Không chỉ lần đầu: bản ghi bị loại ở lần đầu (không vào registry) vẫn được nhận lại ở lần sau.
                if (p.legacyCode != null) {
                    legacyId = byCode.get(p.legacyCode);
                    if (legacyId == null) {
                        if (firstImport) {
                            legacyNotFound.add(p.importKey + " → " + p.legacyCode);
                        }
                    } else if (registered.contains(legacyId)) {
                        throw new Fields.Rejected("legacyCode " + p.legacyCode + " đã được nhận bởi bản ghi khác");
                    }
                }
                UUID slugOwner = bySlug.get(p.slug);
                if (slugOwner != null && !slugOwner.equals(legacyId)) {
                    throw new Fields.Rejected("slug " + p.slug + " đã thuộc bài khác trong DB");
                }

                UUID id;
                if (legacyId != null) {
                    id = legacyId;
                    adopt(id, p.values);
                    diffLinks(id, p.equipment, p.muscles);
                    bySlug.values().remove(id);
                    report.adopted++;
                } else {
                    id = UUID.randomUUID();
                    String code = p.slug.length() <= 100 && !byCode.containsKey(p.slug) ? p.slug : null;
                    if (code == null) {
                        code = "ds2-" + DatasetImportService.sha256(registryKey).substring(0, 16);
                    }
                    insert(id, code, p.values);
                    for (Link l : p.equipment) {
                        insertEquipment(id, l);
                    }
                    for (Link l : p.muscles) {
                        insertMuscle(id, l);
                    }
                    byCode.put(code, id);
                    report.inserted++;
                }
                bySlug.put(p.slug, id);
                registered.add(id);
                registry.put(registryKey, checksum);
                jdbc.update("insert into exercise_import_registry (source, source_external_id, exercise_id, "
                    + "source_version, record_checksum, last_import_batch_id) values (?, ?, ?, ?, ?, ?)",
                    p.source, p.externalId, id, p.sourceVersion, checksum, batchId);
            } catch (Fields.Rejected ex) {
                report.reject(importKey, ex.getMessage());
            }
        }
        if (mediaDropped > 0) {
            report.note("mediaDropped", mediaDropped);
        }
        if (!changedSinceImport.isEmpty()) {
            // Insert-only: thay đổi từ nguồn cần workflow review riêng (database.md §6.1).
            report.noteList("changedSinceImport", changedSinceImport);
        }
        if (!legacyNotFound.isEmpty()) {
            report.noteList("legacyCodeNotFound", legacyNotFound);
        }
        report.note("firstImport", firstImport);
        if (firstImport) {
            // Seed cũ (V5/V16) không được nhận: ẩn, giữ dòng cho lịch sử. Bài admin tạo không bị đụng.
            report.hidden += jdbc.update("""
                update exercises e set visibility = 'HIDDEN', is_active = false, revision = revision + 1,
                       updated_at = now()
                where (e.is_active or e.visibility <> 'HIDDEN') and e.code not like 'admin-%'
                  and e.created_by is null
                  and not exists (select 1 from exercise_import_registry r where r.exercise_id = e.id)
                """);
        }
    }

    private Parsed parse(JsonNode item, Map<String, UUID> equipmentIds, Map<String, UUID> muscleIds,
                         Map<String, String> muscleRegions) {
        String importKey = Fields.reqStr(item, "importKey", 200);
        String source = Fields.reqStr(item, "source", 40);
        String externalId = Fields.reqStr(item, "sourceExternalId", 120);
        String sourceVersion = Fields.reqStr(item, "sourceVersion", 100);
        String legacyCode = Fields.optStr(item, "legacyCode", 100);
        String nameEn = Fields.reqStr(item, "nameEn", 180);
        String nameVi = Fields.optStr(item, "nameVi", 200);
        String searchName = Fields.reqStr(item, "searchName", 2000);
        String slug = Fields.reqStr(item, "slug", 200);
        String difficulty = Fields.reqEnum(item, "difficulty", DIFFICULTIES);
        String visibility = Fields.reqEnum(item, "visibility", VISIBILITIES);
        String movementPattern = Fields.optStr(item, "movementPattern", 20);
        if (movementPattern != null && !MOVEMENT_PATTERNS.contains(movementPattern)) {
            throw new Fields.Rejected("movementPattern không hợp lệ: " + movementPattern);
        }
        String description = Fields.optStr(item, "description", 20000);

        Set<Link> equipment = new LinkedHashSet<>();
        Set<UUID> equipmentSeen = new HashSet<>();
        List<String> requiredCodes = new ArrayList<>();
        List<String> allCodes = new ArrayList<>();
        for (JsonNode e : Fields.objList(item, "equipment")) {
            String code = Fields.reqStr(e, "code", 50);
            UUID equipmentId = equipmentIds.get(code);
            if (equipmentId == null) {
                throw new DatasetImportException("Mã equipment chưa có trong danh mục DB: " + code + " (" + importKey + ")");
            }
            boolean required = Fields.optBool(e, "required", true);
            if (!equipmentSeen.add(equipmentId)) {
                throw new Fields.Rejected("equipment trùng: " + code);
            }
            equipment.add(new Link(equipmentId, Boolean.toString(required)));
            allCodes.add(code);
            if (required) {
                requiredCodes.add(code);
            }
        }
        if (equipment.isEmpty()) {
            throw new Fields.Rejected("thiếu equipment");
        }
        Set<Link> muscles = new LinkedHashSet<>();
        Set<UUID> muscleSeen = new HashSet<>();
        String primary = null;
        for (JsonNode m : Fields.objList(item, "muscleGroups")) {
            String code = Fields.reqStr(m, "code", 50);
            UUID muscleId = muscleIds.get(code);
            if (muscleId == null) {
                throw new DatasetImportException("Mã muscle group chưa có trong danh mục DB: " + code + " (" + importKey + ")");
            }
            String role = Fields.reqEnum(m, "role", ROLES);
            if (!muscleSeen.add(muscleId)) {
                throw new Fields.Rejected("muscle group trùng: " + code);
            }
            muscles.add(new Link(muscleId, role));
            if (primary == null && role.equals("PRIMARY")) {
                primary = code;
            }
        }
        if (primary == null) {
            throw new Fields.Rejected("thiếu muscle group PRIMARY");
        }

        boolean hidden = visibility.equals("HIDDEN");
        List<Object> values = new ArrayList<>(CONTENT.size());
        values.add(nameEn);
        values.add(nameVi);
        values.add(SearchText.fit(SearchText.normalize(searchName), SearchText.MAX_LENGTH));
        values.add(slug);
        values.add(difficulty);
        values.add(description == null ? "" : description);
        values.add(DatasetImportService.toJson(Fields.strList(item, "instructionSteps")));
        values.add(DatasetImportService.toJson(Fields.strList(item, "commonMistakes")));
        values.add(DatasetImportService.toJson(Fields.strList(item, "safetyNotes")));
        values.add(movementPattern);
        values.add(visibility);
        values.add(!hidden);
        // Media Gym Visual bị bỏ (docs/49 D2): luôn NULL.
        values.add(null);
        values.add(null);
        values.add(null);
        values.add(null);
        values.add(Fields.truncate("Dataset " + source + " (" + sourceVersion + "), mã " + externalId, 500));
        values.add(primary.equals("GLUTES") ? "GLUTES" : muscleRegions.get(primary));
        values.add(legacyEquipment(requiredCodes.isEmpty() ? allCodes : requiredCodes));
        return new Parsed(importKey, source, externalId, sourceVersion, legacyCode, slug, equipment, muscles, values);
    }

    public static String legacyEquipment(List<String> codes) {
        String pick = codes.stream().filter(c -> !GENERIC_EQUIPMENT.contains(c)).findFirst().orElse(codes.get(0));
        return LEGACY_EQUIPMENT.getOrDefault(pick, "OTHER");
    }

    private static String placeholder(String column) {
        return JSONB.contains(column) ? "?::jsonb" : "?";
    }

    private void insert(UUID id, String code, List<Object> values) {
        String placeholders = String.join(", ", CONTENT.stream().map(ExerciseDatasetWriter::placeholder).toList());
        Object[] args = new Object[values.size() + 2];
        args[0] = id;
        args[1] = code;
        for (int i = 0; i < values.size(); i++) {
            args[i + 2] = values.get(i);
        }
        jdbc.update("insert into exercises (id, code, revision, " + String.join(", ", CONTENT)
            + ") values (?, ?, 1, " + placeholders + ")", args);
    }

    /** Nhận lại bài seed cũ: ghi nội dung từ export đúng một lần, giữ id và code. */
    private void adopt(UUID id, List<Object> values) {
        String assignments = String.join(", ", CONTENT.stream().map(c -> c + " = " + placeholder(c)).toList());
        Object[] args = new Object[values.size() + 1];
        for (int i = 0; i < values.size(); i++) {
            args[i] = values.get(i);
        }
        args[values.size()] = id;
        jdbc.update("update exercises set " + assignments + ", revision = revision + 1, updated_at = now() where id = ?",
            args);
    }

    /** Thêm link thiếu, sửa is_required, xóa link không còn trong export; link đã đúng giữ nguyên. */
    private void diffLinks(UUID exerciseId, Set<Link> equipment, Set<Link> muscles) {
        Set<Link> currentEquipment = new HashSet<>();
        jdbc.query("select equipment_id, is_required from exercise_equipment where exercise_id = ?",
            rs -> { currentEquipment.add(new Link(rs.getObject(1, UUID.class), Boolean.toString(rs.getBoolean(2)))); },
            exerciseId);
        Map<UUID, Link> currentById = new HashMap<>();
        currentEquipment.forEach(l -> currentById.put(l.targetId(), l));
        Set<UUID> desiredIds = new HashSet<>();
        for (Link l : equipment) {
            desiredIds.add(l.targetId());
            Link now = currentById.get(l.targetId());
            if (now == null) {
                insertEquipment(exerciseId, l);
            } else if (!now.equals(l)) {
                jdbc.update("update exercise_equipment set is_required = ? where exercise_id = ? and equipment_id = ?",
                    Boolean.parseBoolean(l.value()), exerciseId, l.targetId());
            }
        }
        for (UUID equipmentId : currentById.keySet()) {
            if (!desiredIds.contains(equipmentId)) {
                jdbc.update("delete from exercise_equipment where exercise_id = ? and equipment_id = ?",
                    exerciseId, equipmentId);
            }
        }
        Set<Link> currentMuscles = new HashSet<>();
        jdbc.query("select muscle_group_id, role from exercise_muscle_groups where exercise_id = ?",
            rs -> { currentMuscles.add(new Link(rs.getObject(1, UUID.class), rs.getString(2))); }, exerciseId);
        for (Link l : muscles) {
            if (!currentMuscles.contains(l)) {
                insertMuscle(exerciseId, l);
            }
        }
        for (Link l : currentMuscles) {
            if (!muscles.contains(l)) {
                jdbc.update("delete from exercise_muscle_groups where exercise_id = ? and muscle_group_id = ? "
                    + "and role = ?", exerciseId, l.targetId(), l.value());
            }
        }
    }

    private void insertEquipment(UUID exerciseId, Link l) {
        jdbc.update("insert into exercise_equipment (exercise_id, equipment_id, is_required) values (?, ?, ?)",
            exerciseId, l.targetId(), Boolean.parseBoolean(l.value()));
    }

    private void insertMuscle(UUID exerciseId, Link l) {
        jdbc.update("insert into exercise_muscle_groups (exercise_id, muscle_group_id, role) values (?, ?, ?)",
            exerciseId, l.targetId(), l.value());
    }

    private static String key(String source, String externalId) {
        return source + '\u0000' + externalId;
    }
}
