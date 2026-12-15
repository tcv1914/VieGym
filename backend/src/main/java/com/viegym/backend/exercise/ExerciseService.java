package com.viegym.backend.exercise;

import com.viegym.backend.catalog.CatalogEquipment;
import com.viegym.backend.catalog.CatalogEquipmentRepository;
import com.viegym.backend.catalog.CatalogMuscleGroup;
import com.viegym.backend.catalog.CatalogMuscleGroupRepository;
import com.viegym.backend.catalog.CatalogParams;
import com.viegym.backend.catalog.ExerciseEquipmentLink;
import com.viegym.backend.catalog.ExerciseEquipmentLinkRepository;
import com.viegym.backend.catalog.ExerciseMuscleLink;
import com.viegym.backend.catalog.ExerciseMuscleLinkRepository;
import com.viegym.backend.catalog.FavoriteExerciseRepository;
import com.viegym.backend.catalog.UserEquipmentPreference;
import com.viegym.backend.catalog.UserEquipmentPreferenceRepository;
import com.viegym.backend.common.exception.ApiException;
import com.viegym.backend.common.web.PageResponse;
import com.viegym.backend.exercise.dto.ExerciseDetail;
import com.viegym.backend.exercise.dto.ExerciseFilters;
import com.viegym.backend.exercise.dto.ExerciseSummary;
import com.viegym.backend.exercise.dto.ExerciseSummary.EquipmentRef;
import com.viegym.backend.exercise.dto.ExerciseSummary.MuscleRef;
import com.viegym.backend.exercise.entity.Difficulty;
import com.viegym.backend.exercise.entity.Equipment;
import com.viegym.backend.exercise.entity.Exercise;
import com.viegym.backend.exercise.entity.MuscleGroup;
import com.viegym.backend.exercise.repository.ExerciseRepository;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Thư viện bài tập (docs/50 §4). Chỉ bài PUBLIC chưa xóa mềm; bài ẩn trả 404 như không tồn tại.
 * Quan hệ nhóm cơ/thiết bị và yêu thích nạp theo lô: mỗi quan hệ một truy vấn cho cả trang.
 */
@Service
public class ExerciseService {
    public static final int MAX_PAGE_SIZE = CatalogParams.MAX_PAGE_SIZE;
    public static final int DEFAULT_ALTERNATIVES = 5;
    public static final int MAX_ALTERNATIVES = 20;
    private static final String BODYWEIGHT = "BODYWEIGHT";

    /** Tham số GET /exercises; {@code keyword}, {@code muscleGroup}, {@code equipment} (enum) là alias cũ. */
    public record ListParams(String q, String keyword, MuscleGroup muscleGroup, Equipment equipment,
                             Difficulty difficulty, UUID muscleGroupId, UUID equipmentId, boolean compatible,
                             String sort, int page, int size) {
    }

    private final ExerciseRepository repository;
    private final MediaUrlResolver mediaUrls;
    private final CatalogMuscleGroupRepository muscleCatalog;
    private final CatalogEquipmentRepository equipmentCatalog;
    private final ExerciseMuscleLinkRepository muscleLinks;
    private final ExerciseEquipmentLinkRepository equipmentLinks;
    private final UserEquipmentPreferenceRepository userEquipment;
    private final FavoriteExerciseRepository favorites;
    private final com.viegym.backend.media.CatalogMedia media;

    public ExerciseService(ExerciseRepository repository, MediaUrlResolver mediaUrls,
                           CatalogMuscleGroupRepository muscleCatalog, CatalogEquipmentRepository equipmentCatalog,
                           ExerciseMuscleLinkRepository muscleLinks, ExerciseEquipmentLinkRepository equipmentLinks,
                           UserEquipmentPreferenceRepository userEquipment, FavoriteExerciseRepository favorites,
                           com.viegym.backend.media.CatalogMedia media) {
        this.media = media;
        this.repository = repository;
        this.mediaUrls = mediaUrls;
        this.muscleCatalog = muscleCatalog;
        this.equipmentCatalog = equipmentCatalog;
        this.muscleLinks = muscleLinks;
        this.equipmentLinks = equipmentLinks;
        this.userEquipment = userEquipment;
        this.favorites = favorites;
    }

    /** @param userId null khi ẩn danh */
    @Transactional(readOnly = true)
    public PageResponse<ExerciseSummary> search(UUID userId, ListParams p) {
        CatalogParams.checkPage(p.page(), p.size());
        String text = CatalogParams.searchText(p.q(), p.keyword());
        Sort.Direction direction = CatalogParams.nameSortDirection(p.sort());
        var filter = new ExerciseSpecifications.Filter(text, p.muscleGroupId(), p.equipmentId(), p.difficulty(),
            p.muscleGroup(), p.equipment(), null);
        boolean needsAllowed = p.compatible() || (userId != null && direction == null);
        Set<UUID> allowed = needsAllowed ? allowedEquipment(userId) : Set.of();
        // Có JWT và không chọn sort: bài tương thích thiết bị xếp trước (spec §5.4/§5.5).
        boolean compatibleFirst = userId != null && direction == null;
        var spec = ExerciseSpecifications.listing(filter, allowed, p.compatible(), compatibleFirst,
            direction == null ? Sort.Direction.ASC : direction);
        return page(repository.findAll(spec, PageRequest.of(p.page(), p.size())), userId);
    }

    @Transactional(readOnly = true)
    public PageResponse<ExerciseSummary> favorites(UUID userId, String q, int page, int size) {
        CatalogParams.checkPage(page, size);
        var filter = new ExerciseSpecifications.Filter(CatalogParams.searchText(q, null), null, null, null, null,
            null, userId);
        var spec = ExerciseSpecifications.listing(filter, Set.of(), false, false, Sort.Direction.ASC);
        return page(repository.findAll(spec, PageRequest.of(page, size)), userId);
    }

    @Transactional(readOnly = true)
    public ExerciseDetail get(UUID userId, UUID id) {
        Exercise e = visible(id);
        Map<UUID, CatalogMuscleGroup> muscles = muscleCatalogById();
        Map<UUID, CatalogEquipment> equipment = equipmentCatalogById();
        List<ExerciseDetail.MuscleDetail> muscleGroups = muscleLinks.findByIdExerciseId(id).stream()
            .filter(l -> muscles.containsKey(l.getMuscleGroupId()))
            .sorted(Comparator.comparing((ExerciseMuscleLink l) -> !ExerciseMuscleLink.PRIMARY.equals(l.getRole()))
                .thenComparing(l -> muscles.get(l.getMuscleGroupId()).getSortOrder()))
            .map(l -> {
                CatalogMuscleGroup m = muscles.get(l.getMuscleGroupId());
                return new ExerciseDetail.MuscleDetail(m.getId(), m.getCode(), m.getNameVi(), l.getRole());
            }).toList();
        List<EquipmentRef> equipmentRefs = equipmentRefs(equipmentLinks.findByIdExerciseId(id), equipment);
        boolean favorite = userId != null && !favorites.findFavoriteIds(userId, List.of(id)).isEmpty();
        var files = media.page("EXERCISE", List.of(id), false).getOrDefault(id, List.of());
        return new ExerciseDetail(e.getId(), e.getName(), e.getNameVi(), e.getSlug(), e.getDifficulty(),
            e.getMovementPattern(), e.getDescription(), e.getInstructionSteps(), e.getCommonMistakeSteps(),
            e.getSafetyNotes(), muscleGroups, equipmentRefs, favorite, List.copyOf(files), e.getMuscleGroup(),
            e.getEquipment(), com.viegym.backend.media.CatalogMedia.image(files, mediaUrls.resolve(e.getThumbnailUrl())),
            e.getInstructions(), e.getCommonMistakes(),
            e.getMediaType(), mediaUrls.resolve(e.getMediaUrl()), e.getContentSource(), e.getMediaLicense());
    }

    @Transactional(readOnly = true)
    public List<ExerciseSummary> alternatives(UUID userId, UUID id, Integer limit) {
        int max = limit == null ? DEFAULT_ALTERNATIVES : limit;
        if (max < 1 || max > MAX_ALTERNATIVES) {
            throw ApiException.validation("limit", "limit phải từ 1 đến " + MAX_ALTERNATIVES);
        }
        // Nguồn có thể đã bị ẩn (giáo án còn giữ bài đó): vẫn gợi ý thay; bài gợi ý luôn là bài đang dùng được.
        Exercise source = repository.findById(id).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND,
            "EXERCISE_NOT_FOUND", "Bài tập không tồn tại"));
        Set<UUID> primary = muscleLinks.findByIdExerciseId(id).stream()
            .filter(l -> ExerciseMuscleLink.PRIMARY.equals(l.getRole()))
            .map(ExerciseMuscleLink::getMuscleGroupId).collect(Collectors.toSet());
        if (primary.isEmpty()) {
            return List.of();
        }
        var spec = ExerciseSpecifications.alternatives(id, primary, source.getMovementPattern(),
            allowedEquipment(userId));
        return toSummaries(repository.findAll(spec, PageRequest.of(0, max)).getContent(), userId);
    }

    /** Idempotent; bài ẩn/không tồn tại → 404. */
    @Transactional
    public void addFavorite(UUID userId, UUID exerciseId) {
        visible(exerciseId);
        favorites.insertIgnore(userId, exerciseId);
    }

    @Transactional
    public void removeFavorite(UUID userId, UUID exerciseId) {
        favorites.remove(userId, exerciseId);
    }

    public ExerciseFilters filters() {
        return new ExerciseFilters(ExerciseFilters.options(MuscleGroup.class),
            ExerciseFilters.options(Equipment.class), ExerciseFilters.options(Difficulty.class));
    }

    /** Bài ẩn cũng trả 404 như bài không tồn tại (docs/05 §5, BR-G07). */
    private Exercise visible(UUID id) {
        return repository.findById(id).filter(Exercise::isAvailable).orElseThrow(() -> new ApiException(
            HttpStatus.NOT_FOUND, "EXERCISE_NOT_FOUND", "Bài tập không tồn tại hoặc đã ngừng hiển thị"));
    }

    /** Thiết bị user đã chọn cộng BODYWEIGHT; ẩn danh hoặc chưa chọn → chỉ BODYWEIGHT. */
    private Set<UUID> allowedEquipment(UUID userId) {
        Set<UUID> allowed = new HashSet<>();
        equipmentCatalog.findByCode(BODYWEIGHT).ifPresent(e -> allowed.add(e.getId()));
        if (userId != null) {
            userEquipment.findByIdUserId(userId).stream().map(UserEquipmentPreference::getEquipmentId)
                .forEach(allowed::add);
        }
        return allowed;
    }

    private PageResponse<ExerciseSummary> page(Page<Exercise> page, UUID userId) {
        List<ExerciseSummary> items = toSummaries(page.getContent(), userId);
        return new PageResponse<>(items, page.getNumber(), page.getSize(), page.getTotalElements(),
            page.getTotalPages(), page.hasNext());
    }

    private List<ExerciseSummary> toSummaries(List<Exercise> exercises, UUID userId) {
        if (exercises.isEmpty()) {
            return List.of();
        }
        List<UUID> ids = exercises.stream().map(Exercise::getId).toList();
        Map<UUID, CatalogMuscleGroup> muscles = muscleCatalogById();
        Map<UUID, CatalogEquipment> equipment = equipmentCatalogById();
        Map<UUID, List<ExerciseMuscleLink>> muscleByExercise = muscleLinks.findByIdExerciseIdIn(ids).stream()
            .filter(l -> ExerciseMuscleLink.PRIMARY.equals(l.getRole()))
            .collect(Collectors.groupingBy(ExerciseMuscleLink::getExerciseId));
        Map<UUID, List<ExerciseEquipmentLink>> equipmentByExercise = equipmentLinks.findByIdExerciseIdIn(ids).stream()
            .collect(Collectors.groupingBy(ExerciseEquipmentLink::getExerciseId));
        Set<UUID> favorite = userId == null ? Set.of() : new HashSet<>(favorites.findFavoriteIds(userId, ids));
        List<ExerciseSummary> out = new ArrayList<>(exercises.size());
        var byOwner = media.page("EXERCISE", ids, false);
        for (Exercise e : exercises) {
            var files = byOwner.getOrDefault(e.getId(), List.of());
            List<MuscleRef> primary = muscleByExercise.getOrDefault(e.getId(), List.of()).stream()
                .filter(l -> muscles.containsKey(l.getMuscleGroupId()))
                .map(l -> muscles.get(l.getMuscleGroupId()))
                .sorted(Comparator.comparing(CatalogMuscleGroup::getSortOrder))
                .map(m -> new MuscleRef(m.getId(), m.getCode(), m.getNameVi())).toList();
            out.add(new ExerciseSummary(e.getId(), e.getName(), e.getNameVi(), e.getSlug(), e.getDifficulty(),
                e.getMovementPattern(), primary,
                equipmentRefs(equipmentByExercise.getOrDefault(e.getId(), List.of()), equipment),
                favorite.contains(e.getId()), List.copyOf(files), e.getMuscleGroup(), e.getEquipment(),
                com.viegym.backend.media.CatalogMedia.image(files, mediaUrls.resolve(e.getThumbnailUrl()))));
        }
        return out;
    }

    /** Thiết bị bắt buộc trước, rồi theo sort_order của danh mục. */
    private static List<EquipmentRef> equipmentRefs(Collection<ExerciseEquipmentLink> links,
                                                    Map<UUID, CatalogEquipment> catalog) {
        return links.stream().filter(l -> catalog.containsKey(l.getEquipmentId()))
            .sorted(Comparator.comparing((ExerciseEquipmentLink l) -> !l.isRequired())
                .thenComparing(l -> catalog.get(l.getEquipmentId()).getSortOrder()))
            .map(l -> {
                CatalogEquipment q = catalog.get(l.getEquipmentId());
                return new EquipmentRef(q.getId(), q.getCode(), q.getNameVi(), l.isRequired());
            }).toList();
    }

    private Map<UUID, CatalogMuscleGroup> muscleCatalogById() {
        Map<UUID, CatalogMuscleGroup> map = new LinkedHashMap<>();
        muscleCatalog.findAllByOrderBySortOrderAsc().forEach(m -> map.put(m.getId(), m));
        return map;
    }

    private Map<UUID, CatalogEquipment> equipmentCatalogById() {
        Map<UUID, CatalogEquipment> map = new LinkedHashMap<>();
        equipmentCatalog.findAll().forEach(q -> map.put(q.getId(), q));
        return map;
    }
}
