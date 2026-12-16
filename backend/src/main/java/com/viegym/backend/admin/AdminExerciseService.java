package com.viegym.backend.admin;

import com.viegym.backend.admin.AdminDtos.AdminExerciseDetail;
import com.viegym.backend.admin.AdminDtos.AdminExerciseItem;
import com.viegym.backend.admin.AdminDtos.CatalogRef;
import com.viegym.backend.admin.AdminDtos.EquipmentLine;
import com.viegym.backend.admin.AdminDtos.EquipmentRef;
import com.viegym.backend.admin.AdminDtos.ExerciseRequest;
import com.viegym.backend.admin.AdminDtos.MuscleGroupLine;
import com.viegym.backend.admin.AdminDtos.MuscleGroupRef;
import com.viegym.backend.admin.audit.AdminAudit;
import com.viegym.backend.admin.audit.AdminAudit.Action;
import com.viegym.backend.admin.audit.AdminAudit.EntityType;
import com.viegym.backend.catalog.CatalogEquipment;
import com.viegym.backend.catalog.CatalogEquipmentRepository;
import com.viegym.backend.catalog.CatalogMuscleGroup;
import com.viegym.backend.catalog.CatalogMuscleGroupRepository;
import com.viegym.backend.catalog.ExerciseEquipmentLink;
import com.viegym.backend.catalog.ExerciseEquipmentLinkRepository;
import com.viegym.backend.catalog.ExerciseMuscleLink;
import com.viegym.backend.catalog.ExerciseMuscleLinkRepository;
import com.viegym.backend.common.exception.ApiException;
import com.viegym.backend.common.web.PageResponse;
import com.viegym.backend.dataset.ExerciseDatasetWriter;
import com.viegym.backend.exercise.SearchText;
import com.viegym.backend.exercise.entity.Difficulty;
import com.viegym.backend.exercise.entity.Equipment;
import com.viegym.backend.exercise.entity.Exercise;
import com.viegym.backend.exercise.entity.ExerciseValues;
import com.viegym.backend.exercise.entity.MuscleGroup;
import com.viegym.backend.exercise.repository.ExerciseRepository;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Admin quản lý bài tập (docs/31 §3, API_specs Admin Exercise CRUD). Xóa = xóa mềm ({@code deleted_at} +
 * HIDDEN): giáo án/lịch/nhật ký giữ khóa ngoại và vẫn đọc được bài ẩn, chỉ không thêm mới được.
 */
@Service
public class AdminExerciseService {
    private static final Sort ORDER = Sort.by("nameSearch", "id");
    private static final Set<String> MOVEMENT_PATTERNS = Set.of("HORIZONTAL_PUSH", "VERTICAL_PUSH",
        "HORIZONTAL_PULL", "VERTICAL_PULL", "SQUAT", "HINGE", "LUNGE", "CARRY", "ROTATION", "ANTI_ROTATION",
        "ISOLATION_UPPER", "ISOLATION_LOWER", "CORE_FLEXION", "CARDIO", "MOBILITY");
    private static final int MAX_ITEM_LENGTH = 1000;

    private final ExerciseRepository repository;
    private final ExerciseMuscleLinkRepository muscleLinks;
    private final ExerciseEquipmentLinkRepository equipmentLinks;
    private final CatalogMuscleGroupRepository muscleCatalog;
    private final CatalogEquipmentRepository equipmentCatalog;
    private final AdminAudit audit;
    private final Clock clock;

    public AdminExerciseService(ExerciseRepository repository, ExerciseMuscleLinkRepository muscleLinks,
                                ExerciseEquipmentLinkRepository equipmentLinks,
                                CatalogMuscleGroupRepository muscleCatalog,
                                CatalogEquipmentRepository equipmentCatalog, AdminAudit audit, Clock clock) {
        this.repository = repository;
        this.muscleLinks = muscleLinks;
        this.equipmentLinks = equipmentLinks;
        this.muscleCatalog = muscleCatalog;
        this.equipmentCatalog = equipmentCatalog;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PageResponse<AdminExerciseItem> search(String q, String visibility, UUID muscleGroupId, UUID equipmentId,
                                                  Difficulty difficulty, boolean includeDeleted, int page,
                                                  int size) {
        AdminSupport.checkPage(page, size);
        String normalized = AdminSupport.normalizedKeyword(q);
        if (visibility != null && !visibility.equals("PUBLIC") && !visibility.equals("HIDDEN")) {
            throw ApiException.validation("visibility", "Trạng thái là PUBLIC hoặc HIDDEN");
        }
        Specification<Exercise> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (!includeDeleted) {
                predicates.add(cb.isNull(root.get("deletedAt")));
            }
            if (!normalized.isEmpty()) {
                String pattern = "%" + SearchText.escapeLike(normalized) + "%";
                predicates.add(cb.or(
                    cb.like(root.get("nameSearch"), pattern, SearchText.LIKE_ESCAPE),
                    cb.like(cb.lower(root.get("slug")), pattern, SearchText.LIKE_ESCAPE)));
            }
            if (visibility != null) {
                predicates.add(cb.equal(root.get("visibility"), visibility));
            }
            if (difficulty != null) {
                predicates.add(cb.equal(root.get("difficulty"), difficulty));
            }
            if (muscleGroupId != null) {
                Subquery<Integer> sq = query.subquery(Integer.class);
                Root<ExerciseMuscleLink> link = sq.from(ExerciseMuscleLink.class);
                sq.select(cb.literal(1)).where(
                    cb.equal(link.get("id").get("exerciseId"), root.get("id")),
                    cb.equal(link.get("id").get("muscleGroupId"), muscleGroupId));
                predicates.add(cb.exists(sq));
            }
            if (equipmentId != null) {
                Subquery<Integer> sq = query.subquery(Integer.class);
                Root<ExerciseEquipmentLink> link = sq.from(ExerciseEquipmentLink.class);
                sq.select(cb.literal(1)).where(
                    cb.equal(link.get("id").get("exerciseId"), root.get("id")),
                    cb.equal(link.get("id").get("equipmentId"), equipmentId));
                predicates.add(cb.exists(sq));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
        var result = repository.findAll(spec, PageRequest.of(page, size, ORDER));
        List<UUID> ids = result.getContent().stream().map(Exercise::getId).toList();
        Map<UUID, List<ExerciseMuscleLink>> primaryByExercise = ids.isEmpty() ? Map.of()
            : muscleLinks.findByIdExerciseIdIn(ids).stream()
                .filter(l -> ExerciseMuscleLink.PRIMARY.equals(l.getRole()))
                .collect(Collectors.groupingBy(ExerciseMuscleLink::getExerciseId));
        Map<UUID, CatalogMuscleGroup> catalog = muscleCatalogById(primaryByExercise.values().stream()
            .flatMap(Collection::stream).map(ExerciseMuscleLink::getMuscleGroupId).collect(Collectors.toSet()));
        return PageResponse.of(result, e -> new AdminExerciseItem(e.getId(), e.getCode(), e.getName(),
            e.getNameVi(), e.getSlug(), e.getDifficulty(), e.getVisibility(), e.getMovementPattern(),
            primaryByExercise.getOrDefault(e.getId(), List.of()).stream()
                .map(l -> catalog.get(l.getMuscleGroupId())).filter(java.util.Objects::nonNull)
                .map(m -> new CatalogRef(m.getId(), m.getCode(), m.getNameVi())).toList(),
            e.isDeleted(), e.getRevision()));
    }

    @Transactional(readOnly = true)
    public AdminExerciseDetail get(UUID id) {
        return toDetail(repository.findById(id).orElseThrow(AdminExerciseService::notFound));
    }

    @Transactional
    public AdminExerciseDetail create(UUID actorId, ExerciseRequest request) {
        AdminSupport.checkRevisionPresence(request.revision(), true);
        Prepared prepared = prepare(request, null, null, null);
        Exercise exercise;
        try {
            exercise = repository.saveAndFlush(new Exercise(AdminSupport.newCode("admin-"), prepared.values,
                clock.instant()));
        } catch (DataIntegrityViolationException ex) {
            // Hai admin cùng đặt một slug: UNIQUE slug chặn bản sau.
            throw slugTaken();
        }
        syncLinks(exercise.getId(), prepared);
        audit.recordCreate(actorId, EntityType.EXERCISE, exercise.getId(), request);
        return toDetail(exercise);
    }

    @Transactional
    public AdminExerciseDetail update(UUID actorId, UUID id, ExerciseRequest request) {
        AdminSupport.checkRevisionPresence(request.revision(), false);
        Exercise exercise = repository.findForUpdate(id).orElseThrow(AdminExerciseService::notFound);
        if (exercise.isDeleted()) {
            throw notFound();
        }
        if (request.revision() != exercise.getRevision()) {
            throw AdminSupport.revisionConflict(exercise.getRevision());
        }
        Prepared prepared = prepare(request, id, exercise.getSlug(), exercise.getYoutubeUrl());
        List<String> changed = new ArrayList<>(AdminAudit.diff(exercise.values(), prepared.values));
        // Cột enum cũ chỉ là hệ quả của quan hệ nhóm cơ/dụng cụ (được ghi riêng bên dưới).
        changed.removeIf(f -> f.startsWith("legacy"));
        if (!currentMuscleKeys(id).equals(muscleKeys(prepared.muscles))) {
            changed.add("muscleGroups");
        }
        if (!currentEquipmentKeys(id).equals(equipmentKeys(prepared.equipment))) {
            changed.add("equipment");
        }
        if (changed.isEmpty()) {
            return toDetail(exercise);
        }
        exercise.update(prepared.values, clock.instant());
        try {
            repository.saveAndFlush(exercise);
        } catch (DataIntegrityViolationException ex) {
            throw slugTaken();
        }
        syncLinks(id, prepared);
        audit.record(actorId, AdminFoodService.action(changed, "PUBLIC".equals(prepared.values.visibility())),
            EntityType.EXERCISE, id, null, changed);
        return toDetail(exercise);
    }

    /** Xóa mềm; gọi lại trên bài đã xóa là no-op (idempotent). */
    @Transactional
    public void delete(UUID actorId, UUID id) {
        Exercise exercise = repository.findForUpdate(id).orElseThrow(AdminExerciseService::notFound);
        if (exercise.isDeleted()) {
            return;
        }
        exercise.softDelete(clock.instant());
        repository.saveAndFlush(exercise);
        audit.record(actorId, Action.DEACTIVATE, EntityType.EXERCISE, id, null, List.of("deleted"));
    }

    // ---------- Chuẩn bị & kiểm tra ----------

    private record Prepared(ExerciseValues values, List<MuscleGroupRef> muscles, List<EquipmentRef> equipment) {
    }

    private Prepared prepare(ExerciseRequest r, UUID currentId, String currentSlug, String currentYoutubeUrl) {
        boolean nameTaken = currentId == null ? repository.existsLiveByName(r.name())
            : repository.existsLiveByNameAndIdNot(r.name(), currentId);
        if (nameTaken) {
            throw nameTaken();
        }
        String slug;
        if (r.slug() != null) {
            boolean slugTaken = currentId == null ? repository.existsBySlug(r.slug())
                : repository.existsBySlugAndIdNot(r.slug(), currentId);
            if (slugTaken) {
                throw slugTaken();
            }
            slug = r.slug();
        } else if (currentSlug != null) {
            slug = currentSlug;
        } else {
            slug = AdminSupport.uniqueSlug(AdminSupport.slugify(r.name()), repository::existsBySlug);
        }

        Map<String, String> errors = new LinkedHashMap<>();
        if (r.movementPattern() != null && !MOVEMENT_PATTERNS.contains(r.movementPattern())) {
            errors.put("movementPattern", "Mẫu vận động không hợp lệ");
        }
        checkItems("instructionSteps", r.instructionSteps(), errors);
        checkItems("commonMistakes", r.commonMistakes(), errors);
        checkItems("safetyNotes", r.safetyNotes(), errors);

        Map<UUID, CatalogMuscleGroup> muscles = muscleCatalogById(r.muscleGroups().stream()
            .map(MuscleGroupRef::muscleGroupId).collect(Collectors.toSet()));
        Set<UUID> seenMuscles = new HashSet<>();
        CatalogMuscleGroup primary = null;
        for (MuscleGroupRef ref : r.muscleGroups()) {
            CatalogMuscleGroup group = muscles.get(ref.muscleGroupId());
            if (group == null || !group.isActive()) {
                errors.put("muscleGroups", "Nhóm cơ không tồn tại hoặc đã tắt");
            } else if (!seenMuscles.add(ref.muscleGroupId())) {
                errors.put("muscleGroups", "Một nhóm cơ chỉ chọn một lần");
            } else if (primary == null && ExerciseMuscleLink.PRIMARY.equals(ref.role())) {
                primary = group;
            }
        }
        Map<UUID, CatalogEquipment> equipmentById = equipmentCatalogById(r.equipment().stream()
            .map(EquipmentRef::equipmentId).collect(Collectors.toSet()));
        Set<UUID> seenEquipment = new HashSet<>();
        List<String> requiredCodes = new ArrayList<>();
        List<String> allCodes = new ArrayList<>();
        for (EquipmentRef ref : r.equipment()) {
            CatalogEquipment item = equipmentById.get(ref.equipmentId());
            if (item == null || !item.isActive()) {
                errors.put("equipment", "Dụng cụ không tồn tại hoặc đã tắt");
            } else if (!seenEquipment.add(ref.equipmentId())) {
                errors.put("equipment", "Một dụng cụ chỉ chọn một lần");
            } else {
                allCodes.add(item.getCode());
                if (ref.required()) {
                    requiredCodes.add(item.getCode());
                }
            }
        }

        // Xuất bản: đủ nội dung tối thiểu (API_specs: "publish chỉ khi required content hợp lệ"); bản nháp HIDDEN thì không.
        if ("PUBLIC".equals(r.visibility())) {
            if (r.description().isBlank()) {
                errors.put("description", "Cần mô tả để xuất bản");
            }
            if (r.instructionSteps().isEmpty()) {
                errors.put("instructionSteps", "Cần ít nhất 1 bước hướng dẫn để xuất bản");
            }
            if (primary == null && !errors.containsKey("muscleGroups")) {
                errors.put("muscleGroups", "Cần ít nhất 1 nhóm cơ chính (PRIMARY) để xuất bản");
            }
            if (r.equipment().isEmpty()) {
                errors.put("equipment", "Cần ít nhất 1 dụng cụ để xuất bản");
            }
        }
        if (!errors.isEmpty()) {
            throw AdminSupport.validation(errors);
        }

        MuscleGroup legacyMuscle = primary == null ? null : legacyMuscle(primary);
        List<String> legacyCodes = requiredCodes.isEmpty() ? allCodes : requiredCodes;
        Equipment legacyEquipment = legacyCodes.isEmpty() ? null
            : Equipment.valueOf(ExerciseDatasetWriter.legacyEquipment(legacyCodes));
        ExerciseValues values = new ExerciseValues(r.name(), r.nameVi(), slug, r.difficulty(), r.description(),
            r.instructionSteps(), r.commonMistakes(), r.safetyNotes(), r.movementPattern(), r.visibility(),
            legacyMuscle, legacyEquipment,
            r.youtubeUrl() == null ? currentYoutubeUrl : YouTubeLink.normalize(r.youtubeUrl()));
        return new Prepared(values, r.muscleGroups(), r.equipment());
    }

    private static void checkItems(String field, List<String> items, Map<String, String> errors) {
        if (items.stream().anyMatch(i -> i.length() > MAX_ITEM_LENGTH)) {
            errors.put(field, "Mỗi mục tối đa " + MAX_ITEM_LENGTH + " ký tự");
        }
    }

    /** Giống importer: GLUTES giữ riêng, còn lại lấy vùng của nhóm cơ chính. */
    private static MuscleGroup legacyMuscle(CatalogMuscleGroup primary) {
        String key = "GLUTES".equals(primary.getCode()) ? "GLUTES" : primary.getRegion();
        try {
            return MuscleGroup.valueOf(key);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    // ---------- Quan hệ ----------

    private Set<String> currentMuscleKeys(UUID id) {
        return muscleLinks.findByIdExerciseId(id).stream()
            .map(l -> l.getMuscleGroupId() + ":" + l.getRole()).collect(Collectors.toSet());
    }

    private Set<String> currentEquipmentKeys(UUID id) {
        return equipmentLinks.findByIdExerciseId(id).stream()
            .map(l -> l.getEquipmentId() + ":" + l.isRequired()).collect(Collectors.toSet());
    }

    private static Set<String> muscleKeys(List<MuscleGroupRef> refs) {
        return refs.stream().map(r -> r.muscleGroupId() + ":" + r.role()).collect(Collectors.toSet());
    }

    private static Set<String> equipmentKeys(List<EquipmentRef> refs) {
        return refs.stream().map(r -> r.equipmentId() + ":" + r.required()).collect(Collectors.toSet());
    }

    /** Ghi quan hệ theo diff (không xóa rồi chèn lại cùng khóa trong một flush). */
    private void syncLinks(UUID exerciseId, Prepared p) {
        Set<String> wantedMuscles = muscleKeys(p.muscles);
        List<ExerciseMuscleLink> existingMuscles = muscleLinks.findByIdExerciseId(exerciseId);
        Set<String> haveMuscles = new HashSet<>();
        List<ExerciseMuscleLink> staleMuscles = new ArrayList<>();
        for (ExerciseMuscleLink l : existingMuscles) {
            String key = l.getMuscleGroupId() + ":" + l.getRole();
            if (wantedMuscles.contains(key)) {
                haveMuscles.add(key);
            } else {
                staleMuscles.add(l);
            }
        }
        muscleLinks.deleteAll(staleMuscles);
        for (MuscleGroupRef ref : p.muscles) {
            if (!haveMuscles.contains(ref.muscleGroupId() + ":" + ref.role())) {
                muscleLinks.save(new ExerciseMuscleLink(exerciseId, ref.muscleGroupId(), ref.role()));
            }
        }

        Map<UUID, EquipmentRef> wanted = new HashMap<>();
        p.equipment.forEach(ref -> wanted.put(ref.equipmentId(), ref));
        Set<UUID> haveEquipment = new HashSet<>();
        List<ExerciseEquipmentLink> staleEquipment = new ArrayList<>();
        for (ExerciseEquipmentLink l : equipmentLinks.findByIdExerciseId(exerciseId)) {
            EquipmentRef ref = wanted.get(l.getEquipmentId());
            if (ref == null) {
                staleEquipment.add(l);
            } else {
                l.setRequired(ref.required());
                haveEquipment.add(l.getEquipmentId());
            }
        }
        equipmentLinks.deleteAll(staleEquipment);
        for (EquipmentRef ref : p.equipment) {
            if (!haveEquipment.contains(ref.equipmentId())) {
                equipmentLinks.save(new ExerciseEquipmentLink(exerciseId, ref.equipmentId(), ref.required()));
            }
        }
        muscleLinks.flush();
        equipmentLinks.flush();
    }

    private Map<UUID, CatalogMuscleGroup> muscleCatalogById(Collection<UUID> ids) {
        return muscleCatalog.findAllById(ids).stream()
            .collect(Collectors.toMap(CatalogMuscleGroup::getId, m -> m));
    }

    private Map<UUID, CatalogEquipment> equipmentCatalogById(Collection<UUID> ids) {
        return equipmentCatalog.findAllById(ids).stream()
            .collect(Collectors.toMap(CatalogEquipment::getId, m -> m));
    }

    private AdminExerciseDetail toDetail(Exercise e) {
        List<ExerciseMuscleLink> muscles = muscleLinks.findByIdExerciseId(e.getId());
        Map<UUID, CatalogMuscleGroup> muscleById = muscleCatalogById(muscles.stream()
            .map(ExerciseMuscleLink::getMuscleGroupId).collect(Collectors.toSet()));
        List<MuscleGroupLine> muscleLines = muscles.stream()
            .filter(l -> muscleById.containsKey(l.getMuscleGroupId()))
            // PRIMARY trước SECONDARY, rồi theo thứ tự danh mục.
            .sorted(java.util.Comparator
                .comparing((ExerciseMuscleLink l) -> !ExerciseMuscleLink.PRIMARY.equals(l.getRole()))
                .thenComparing(l -> muscleById.get(l.getMuscleGroupId()).getSortOrder()))
            .map(l -> {
                CatalogMuscleGroup m = muscleById.get(l.getMuscleGroupId());
                return new MuscleGroupLine(m.getId(), m.getCode(), m.getNameVi(), l.getRole());
            }).toList();
        List<ExerciseEquipmentLink> equipment = equipmentLinks.findByIdExerciseId(e.getId());
        Map<UUID, CatalogEquipment> equipmentById = equipmentCatalogById(equipment.stream()
            .map(ExerciseEquipmentLink::getEquipmentId).collect(Collectors.toSet()));
        List<EquipmentLine> equipmentLines = equipment.stream()
            .filter(l -> equipmentById.containsKey(l.getEquipmentId()))
            .sorted(java.util.Comparator.comparing(
                (ExerciseEquipmentLink l) -> equipmentById.get(l.getEquipmentId()).getSortOrder()))
            .map(l -> {
                CatalogEquipment q = equipmentById.get(l.getEquipmentId());
                return new EquipmentLine(q.getId(), q.getCode(), q.getNameVi(), l.isRequired());
            }).toList();
        return new AdminExerciseDetail(e.getId(), e.getCode(), e.getName(), e.getNameVi(), e.getSlug(),
            e.getDifficulty(), e.getDescription(), e.getInstructionSteps(), e.getCommonMistakeSteps(),
            e.getSafetyNotes(), e.getVisibility(), e.getMovementPattern(), muscleLines, equipmentLines,
            e.isDeleted(), e.getRevision(), e.getYoutubeUrl());
    }

    private static ApiException nameTaken() {
        return new ApiException(HttpStatus.CONFLICT, "EXERCISE_NAME_TAKEN", "Tên bài tập đã tồn tại",
            Map.of("name", "Đã có bài tập cùng tên"));
    }

    private static ApiException slugTaken() {
        return new ApiException(HttpStatus.CONFLICT, "EXERCISE_SLUG_TAKEN", "Slug bài tập đã tồn tại",
            Map.of("slug", "Đã có bài tập cùng slug"));
    }

    private static ApiException notFound() {
        return AdminSupport.notFound("Bài tập không tồn tại");
    }
}
